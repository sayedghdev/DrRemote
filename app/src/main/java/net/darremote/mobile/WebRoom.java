package net.darremote.mobile;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;

final class WebRoom implements Closeable {
    static final int PORT=48339,MAX=32*1024*1024;
    interface Asset{InputStream open(String name)throws Exception;}
    interface Upload{void save(InputStream in,int size)throws Exception;}
    static final class Offer{
        final String id=UUID.randomUUID().toString(),name,type;
        final long size; final Asset file;
        Offer(String name,String mime,long size,Asset file){
            this.name=name;this.size=size;this.file=file;
            type=mime!=null&&mime.matches("(audio|video)/[a-zA-Z0-9.+-]+|image/(jpeg|png|webp|gif)")?mime:"application/octet-stream";
        }
    }
    final String pin=String.format(Locale.US,"%06d",new SecureRandom().nextInt(1000000));
    final String token=UUID.randomUUID().toString();
    final String origin;
    final ServerSocket listener;
    final Asset assets;
    final ThreadPoolExecutor pool=new ThreadPoolExecutor(6,6,0,TimeUnit.SECONDS,new ArrayBlockingQueue<Runnable>(8));
    final Set<Socket> sockets=ConcurrentHashMap.newKeySet();
    private final LinkedHashMap<Long,String> events=new LinkedHashMap<>();
    private long seq;
    private int failures;
    private final LinkedHashMap<String,InetAddress> pending=new LinkedHashMap<>();
    private String approved;
    synchronized String challenge(InetAddress ip){
        if(peer!=null||expired())return "";
        pending.values().removeIf(v->ip.equals(v));
        if(pending.size()>=8)pending.remove(pending.keySet().iterator().next());
        String id=UUID.randomUUID().toString().replace("-","");
        pending.put(id,ip);return id;
    }
    synchronized boolean scan(String qr){
        if(qr==null||!qr.matches("DRTV1:[a-f0-9]{32}")||expired()||listener.isClosed()||peer!=null)return false;
        String key=qr.substring(6);
        InetAddress address=pending.get(key);if(address==null)return false;
        approved=key;peer=address;seen=System.nanoTime();notifyAll();return true;
    }
    synchronized String claim(InetAddress address,String key){
        if(expired()||!address.equals(pending.get(key)))return "expired";
        if(peer==null)return "waiting";
        if(!key.equals(approved)||!address.equals(peer))return "expired";
        pending.clear();approved=null;return token;
    }
    synchronized boolean hasChallenge(InetAddress ip,String id){return !expired()&&ip.equals(pending.get(id));}

    final long created=System.nanoTime();
    volatile InetAddress peer;
    volatile Offer offer;
    volatile Upload upload;
    volatile HlsWindow live;
    volatile long seen;
    volatile String progress="";
    WebRoom(InetAddress address,int port,Asset assets)throws Exception{
        if(!(address instanceof Inet4Address)||(!address.isSiteLocalAddress()&&!address.isLoopbackAddress()))throw new IOException("Private network required");
        this.assets=assets;
        listener=new ServerSocket();listener.setReuseAddress(true);
        listener.bind(new InetSocketAddress(address,port),8);
        origin="http://"+address.getHostAddress()+":"+listener.getLocalPort();
        new Thread(this::accept,"DrRemote-TV").start();
    }
    private void accept(){
        while(!listener.isClosed())try{
            Socket s=listener.accept();sockets.add(s);
            try{pool.execute(()->serve(s));}catch(RejectedExecutionException full){sockets.remove(s);s.close();}
        }catch(IOException e){break;}
    }
    public synchronized void close(){
        try{listener.close();}catch(IOException ignored){}
        for(Socket s:sockets)try{s.close();}catch(IOException ignored){}
        pool.shutdownNow();if(live!=null)live.close();upload=null;offer=null;notifyAll();
    }
    synchronized void event(String command){
        if(events.size()>=48)events.remove(events.keySet().iterator().next());
        events.put(++seq,command);notifyAll();
    }
    synchronized String poll(long after)throws Exception{
        if(after==seq)wait(1500);
        StringBuilder b=new StringBuilder();
        for(Map.Entry<Long,String> e:events.entrySet())if(e.getKey()>after)b.append(e.getKey()).append(' ').append(e.getValue()).append('\n');
        return b.toString();
    }
    synchronized boolean join(InetAddress address,String code){
        if(peer!=null||failures>=6||System.nanoTime()-created>300000000000L)return false;
        if(!pin.equals(code)){failures++;return false;}
        peer=address;seen=System.nanoTime();return true;
    }
    boolean expired(){return peer==null&&(failures>=6||System.nanoTime()-created>300000000000L);}
    boolean online(){return peer!=null&&System.nanoTime()-seen<12000000000L;}
    synchronized void share(Offer o)throws Exception{
        offer=o;event("OFFER "+o.id+" "+o.type+" "+o.size+" "+URLEncoder.encode(o.name,"UTF-8").replace("+","%20"));
    }
    private static String line(InputStream s)throws IOException{
        StringBuilder b=new StringBuilder();
        for(int i=0;i<4096;i++){int n=s.read();if(n<0)throw new EOFException();if(n==10)return b.toString();if(n!=13)b.append((char)n);}
        throw new IOException();
    }
    private static void header(OutputStream out,int code,String mime,long size,String extra)throws Exception{
        String h="HTTP/1.1 "+code+" "+(code==200?"OK":code==206?"Partial Content":"Error")+"\r\nConnection: close\r\nCache-Control: no-store\r\nAccess-Control-Allow-Origin: *\r\nAccess-Control-Allow-Methods: GET,HEAD,OPTIONS,POST\r\nAccess-Control-Allow-Headers: Range,Content-Type\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\nContent-Security-Policy: default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; media-src 'self' blob:; img-src 'self' blob:; frame-ancestors 'none'\r\nContent-Type: "+mime+"\r\nContent-Length: "+size+"\r\n"+extra+"\r\n";
        out.write(h.getBytes("US-ASCII"));
    }
    private static void send(OutputStream o,int code,String txt)throws Exception{
        byte[] b=txt.getBytes("UTF-8");header(o,code,"text/plain; charset=utf-8",b.length,"");o.write(b);
    }
    static void copy(InputStream in,OutputStream out,long remaining)throws IOException{
        byte[] buf=new byte[32768];
        while(remaining>0){int n=in.read(buf,0,(int)Math.min(remaining,buf.length));if(n<0)throw new EOFException();out.write(buf,0,n);remaining-=n;}
    }
    private synchronized Upload takeUpload(){Upload u=upload;upload=null;return u;}
    private void serve(Socket s){
        try(Socket socket=s){
            s.setSoTimeout(12000);s.setTcpNoDelay(true);
            InputStream in=new BufferedInputStream(s.getInputStream());
            OutputStream out=s.getOutputStream();
            String[] first=line(in).split(" ");
            if(first.length!=3)return;
            String method=first[0],path=first[1],range="",host="",client="";
            int length=-1;
            for(int i=0;i<48;i++){
                String h=line(in);if(h.isEmpty())break;if(i==47)return;
                int split=h.indexOf(':');if(split<0)return;
                String k=h.substring(0,split),v=h.substring(split+1).trim();
                if(k.equalsIgnoreCase("Content-Length"))length=Integer.parseInt(v);
                if(k.equalsIgnoreCase("Range"))range=v;
                if(k.equalsIgnoreCase("Host"))host=v;
                if(k.equalsIgnoreCase("Origin"))client=v;
                if(k.equalsIgnoreCase("Transfer-Encoding"))return;
            }
            if(!origin.equals("http://"+host)){send(out,403,"host");return;}
            if(!client.isEmpty()&&!client.equals("null")&&!client.equals(origin)&&!client.startsWith("file://")&&!client.startsWith("app://")){send(out,403,"origin");return;}
            if(method.equals("OPTIONS")){send(out,200,"");return;}
            if(method.equals("GET")&&Arrays.asList("/","/index.html","/tv.js","/tv.css","/icon.png").contains(path)){
                String file=path.equals("/")?"index.html":path.substring(1);
                try(InputStream asset=assets.open(file);ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
                    byte[] buf=new byte[8192];int n;while((n=asset.read(buf))!=-1)bytes.write(buf,0,n);
                    header(out,200,file.endsWith(".js")?"application/javascript":file.endsWith("css")?"text/css":file.endsWith("png")?"image/png":"text/html; charset=utf-8",bytes.size(),"");bytes.writeTo(out);
                }return;
            }
            if(method.equals("GET")&&path.equals("/challenge")){
                send(out,200,challenge(s.getInetAddress()));return;
            }
            if(method.equals("GET")&&path.matches("/qr/[a-f0-9]{32}")){
                String key=path.substring(4);
                if(!hasChallenge(s.getInetAddress(),key)){send(out,403,"expired");return;}
                byte[] png=WebQr.image("DRTV1:"+key);header(out,200,"image/png",png.length,"");out.write(png);return;
            }
            if(method.equals("GET")&&path.matches("/claim/[a-f0-9]{32}")){
                send(out,200,claim(s.getInetAddress(),path.substring(7)));return;
            }
            if(method.equals("POST")&&path.equals("/join")&&length==6){
                byte[] d=new byte[6];new DataInputStream(in).readFully(d);
                if(join(s.getInetAddress(),new String(d,"US-ASCII")))send(out,200,token);else send(out,403,"denied");return;
            }
            String prefix="/"+token+"/";
            if(!s.getInetAddress().equals(peer)||!path.startsWith(prefix)){send(out,403,"denied");return;}
            path=path.substring(prefix.length());
            if(method.equals("POST")&&path.equals("leave")){
                send(out,200,"OK");close();return;
            }
            if(method.equals("POST")&&path.equals("upload")&&length>0&&length<=MAX){
                Upload dest=takeUpload();if(dest==null){send(out,409,"not ready");return;}
                try{s.setSoTimeout(30000);dest.save(in,length);progress="OK";send(out,200,"OK");}
                catch(Exception e){progress="ERROR";send(out,500,"failed");}return;
            }
            if(!method.equals("GET")&&!method.equals("HEAD")){send(out,405,"method");return;}
            if(path.matches("events/[0-9]{1,14}")){
                seen=System.nanoTime();send(out,200,poll(Long.parseLong(path.substring(7))));return;
            }
            HlsWindow window=live;
            if(window!=null&&path.startsWith(window.id+"/")){
                byte[] data=window.read(path.substring(window.id.length()+1));
                if(data==null){send(out,404,"expired");return;}
                header(out,200,path.endsWith(".ts")?"video/mp2t":"application/vnd.apple.mpegurl",data.length,"");
                if(!method.equals("HEAD"))out.write(data);return;
            }
            Offer file=offer;
            if(file==null||!path.equals(file.id)){send(out,404,"missing");return;}
            long from=0,to=file.size-1;
            if(!range.isEmpty()){
                if(!range.matches("bytes=[0-9]{1,16}-[0-9]{0,16}")){send(out,416,"range");return;}
                String[] pair=range.substring(6).split("-", -1);from=Long.parseLong(pair[0]);
                if(pair[1].length()>0)to=Math.min(to,Long.parseLong(pair[1]));
                if(from>to){send(out,416,"range");return;}
            }
            header(out,range.isEmpty()?200:206,file.type,to-from+1,"Accept-Ranges: bytes\r\n"+(range.isEmpty()?"":"Content-Range: bytes "+from+"-"+to+"/"+file.size+"\r\n"));
            if(method.equals("HEAD"))return;
            try(InputStream f=file.file.open("")){
                while(from>0){long skip=f.skip(from);if(skip==0){if(f.read()<0)throw new EOFException();skip=1;}from-=skip;}
                copy(f,out,to-(range.isEmpty()?0:Long.parseLong(range.substring(6,range.indexOf('-'))))+1);
            }
        }catch(Exception ignored){}finally{sockets.remove(s);}
    }
}
