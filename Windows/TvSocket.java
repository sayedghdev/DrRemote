package net.darremote.mobile;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.*;
import java.util.*;
import javax.net.ssl.*;

// One local TV connection. A saved TV's certificate must match before sending credentials.
final class TvSocket implements Closeable {
    private volatile Socket socket;
    private volatile boolean closed;
    private DataInputStream in;
    private OutputStream out;
    private final SecureRandom random=new SecureRandom();
    String fingerprint="";
    static final int LIMIT=262144;
    static class Changed extends IOException {}
    public void close(){
        closed=true;
        try{if(socket!=null)socket.close();}catch(IOException ignored){}
    }
    void open(String host,int port,boolean tls,String pin,String path)throws Exception {
        Socket raw=new Socket();
        socket=raw;
        if(closed){close();throw new IOException();}
        raw.connect(new InetSocketAddress(host,port),4000);
        raw.setTcpNoDelay(true);
        raw.setSoTimeout(6000);
        if(tls){
            SSLContext ctx=SSLContext.getInstance("TLS");
            ctx.init(null,new TrustManager[]{new X509TrustManager(){
                public void checkClientTrusted(X509Certificate[] c,String a)throws CertificateException{throw new CertificateException();}
                public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
                public void checkServerTrusted(X509Certificate[] c,String a)throws CertificateException{
                    if(c==null||c.length==0)throw new CertificateException();
                }
            }},random);
            SSLSocket ssl=(SSLSocket)ctx.getSocketFactory().createSocket(raw,host,port,true);
            socket=ssl;
            ssl.startHandshake();
            fingerprint=Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(ssl.getSession().getPeerCertificates()[0].getEncoded()));
            if(!pin.isEmpty()&&!pin.equals(fingerprint))throw new Changed();
        }
        if(closed||!path.startsWith("/")||path.contains("\r")||path.contains("\n"))throw new IOException();
        in=new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        out=socket.getOutputStream();
        byte[] nonce=new byte[16];random.nextBytes(nonce);
        String key=Base64.getEncoder().encodeToString(nonce);
        String request="GET "+path+" HTTP/1.1\r\nHost: "+host+":"+port+"\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: "+key+"\r\nSec-WebSocket-Version: 13\r\n\r\n";
        out.write(request.getBytes(StandardCharsets.US_ASCII));
        StringBuilder h=new StringBuilder();
        while(h.length()<16384){
            h.append((char)in.readUnsignedByte());
            int n=h.length();
            if(n>=4&&h.substring(n-4).equals("\r\n\r\n"))break;
        }
        String accept=Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key+"258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII)));
        String[] lines=h.toString().split("\r\n");
        boolean ok=false,upgrade=false,connection=false;
        for(String line:lines){
            String[] pair=line.split(":",2);
            if(pair.length!=2)continue;
            String value=pair[1].trim();
            if(pair[0].equalsIgnoreCase("Sec-WebSocket-Accept"))ok=value.equals(accept);
            if(pair[0].equalsIgnoreCase("Upgrade"))upgrade=value.equalsIgnoreCase("websocket");
            if(pair[0].equalsIgnoreCase("Connection"))connection=value.toLowerCase(Locale.ROOT).contains("upgrade");
        }
        if(!lines[0].startsWith("HTTP/1.1 101")||!ok||!upgrade||!connection||h.length()>=16384)throw new IOException();
        socket.setSoTimeout(45000);
    }
    void ready()throws IOException{socket.setSoTimeout(0);}
    void send(String s)throws IOException{frame(1,s.getBytes(StandardCharsets.UTF_8));}
    private synchronized void frame(int op,byte[] b)throws IOException{
        if(b.length>65535)throw new IOException();
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        buf.write(128|op);
        if(b.length<126)buf.write(128|b.length);
        else{buf.write(254);buf.write(b.length>>8);buf.write(b.length);}
        byte[] mask=new byte[4];random.nextBytes(mask);buf.write(mask);
        for(int i=0;i<b.length;i++)buf.write(b[i]^mask[i%4]);
        out.write(buf.toByteArray());
    }
    String read()throws IOException{
        ByteArrayOutputStream msg=new ByteArrayOutputStream();
        boolean started=false;
        while(true){
            int a=in.readUnsignedByte(),b=in.readUnsignedByte(),op=a&15;
            boolean fin=(a&128)!=0;
            long n=b&127;
            if(n==126)n=in.readUnsignedShort();else if(n==127)n=in.readLong();
            if((a&112)!=0||(b&128)!=0||n<0||n>LIMIT-msg.size()||(op>=8&&(!fin||n>125)))throw new IOException();
            byte[] bytes=new byte[(int)n];in.readFully(bytes);
            if(op==8)throw new EOFException();
            if(op==9){frame(10,bytes);continue;}
            if(op==10)continue;
            if(op!=(started?0:1))throw new IOException();
            started=true;msg.write(bytes);
            if(fin)return msg.toString("UTF-8");
        }
    }
}
