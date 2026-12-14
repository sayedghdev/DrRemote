package net.darremote.mobile;
import net.darremote.*;
import javax.net.ssl.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

final class Remote {
    static final Path home=Path.of(System.getenv("LOCALAPPDATA"),"DrRemote");
    static final Path files=Path.of(System.getProperty("user.home"),"Downloads","Dr Remote");
    final String host,code;
    final String key;
    volatile TvLink link;
    Remote(String ip,String secret){
        if(!TvLink.local(ip))throw new IllegalArgumentException("اكتب عنوان IP محلي صحيح");
        host=ip;code=secret;key=secret.length()>=64?secret.substring(0,64):ip;
    }
    static synchronized void save(String name,String value)throws Exception{
        Files.createDirectories(home);
        Path f=home.resolve(name);
        if(value.isEmpty()){Files.deleteIfExists(f);return;}
        Path temp=Files.createTempFile(home,"save",".tmp");
        try{Files.write(temp,protect(value.getBytes("UTF-8"),false));Files.move(temp,f,StandardCopyOption.REPLACE_EXISTING);}
        finally{Files.deleteIfExists(temp);}
    }
    static synchronized String load(String name)throws Exception{
        Path f=home.resolve(name);
        return Files.isRegularFile(f)?new String(protect(Files.readAllBytes(f),true),"UTF-8"):"";
    }
    private static byte[] protect(byte[] src,boolean decrypt)throws Exception{
        String ps="Add-Type -AssemblyName System.Security; $b=[Convert]::FromBase64String([Console]::ReadLine()); [Console]::Write([Convert]::ToBase64String([Security.Cryptography.ProtectedData]::"+(decrypt?"Unprotect":"Protect")+"($b,$null,[Security.Cryptography.DataProtectionScope]::CurrentUser)))";
        Process p=new ProcessBuilder(System.getenv("SystemRoot")+"\\System32\\WindowsPowerShell\\v1.0\\powershell.exe","-NoProfile","-NonInteractive","-WindowStyle","Hidden","-Command",ps).start();
        try(var o=p.outputWriter()){o.write(Base64.getEncoder().encodeToString(src)+"\n");}
        byte[] bytes=p.getInputStream().readAllBytes();
        if(p.waitFor()!=0||bytes.length==0)throw new IOException("تعذر فتح بيانات الاقتران بحساب ويندوز");
        return Base64.getDecoder().decode(bytes);
    }
    static void discover(BiConsumer<String,String> hit)throws Exception{
        Set<String> seen=ConcurrentHashMap.newKeySet();
        List<CompletableFuture<Void>> tasks=new ArrayList<>();
        for(NetworkInterface nic:Collections.list(NetworkInterface.getNetworkInterfaces()))if(nic.isUp()&&!nic.isLoopback()){
            for(InterfaceAddress a:nic.getInterfaceAddresses()){
                if(!(a.getAddress() instanceof Inet4Address)||!a.getAddress().isSiteLocalAddress()||a.getBroadcast()==null)continue;
                tasks.add(CompletableFuture.runAsync(()->{
                    try(DatagramSocket s=new DatagramSocket(0,a.getAddress())){
                        s.setSoTimeout(240);s.setBroadcast(true);
                        for(int round=0;round<3;round++){
                            byte[] req="DarRemote discover v2".getBytes("UTF-8");
                            for(InetAddress dst:new InetAddress[]{a.getBroadcast(),InetAddress.getByName("255.255.255.255")})
                                try{s.send(new DatagramPacket(req,req.length,dst,48218));}catch(IOException ignored){}
                            long until=System.nanoTime()+760000000L;
                            while(System.nanoTime()<until){
                                DatagramPacket p=new DatagramPacket(new byte[256],256);
                                try{s.receive(p);}catch(SocketTimeoutException timeout){continue;}
                                String str=new String(p.getData(),0,p.getLength(),"UTF-8"),ip=p.getAddress().getHostAddress();
                                if(str.startsWith("DarRemote TV v2 ")&&TvLink.local(ip)&&seen.add(ip))
                                    hit.accept(ip,str.substring(16).replaceAll("[^a-zA-Z0-9 ._-]",""));
                            }
                        }
                    }catch(Exception ignored){}
                }));
            }
        }
        CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new)).get(6,TimeUnit.SECONDS);
    }
    Peer peer(String cmd,String arg)throws Exception{return new Peer(host,code,cmd,arg);}
    String request(String cmd,String arg)throws Exception{
        try(Peer p=peer(cmd,arg)){p.ok();return cmd.equals("PING")?p.in.readUTF():"";}
    }
    record State(String mode,String ticket,String name,int power){}
    State state(String job)throws Exception{
        try(Peer p=peer("STATE",job)){
            p.socket.setSoTimeout(3500);p.ok();String m=p.in.readUTF(),id=p.in.readUTF(),name=p.in.readUTF();
            p.in.readBoolean();p.in.readUTF();int power=p.in.read();
            return new State(m,id,name,power);
        }
    }
    Map<String,String> inputs()throws Exception{
        try(Peer p=peer("INPUTS1","")){
            p.ok();int n=p.in.readInt();if(n<0||n>128)throw new IOException();
            Map<String,String> result=new LinkedHashMap<>();
            while(n-->0)result.put(p.in.readUTF(),p.in.readUTF());
            return result;
        }
    }
    static final Map<String,String> direct=Map.ofEntries(Map.entry("BACK","RETURN"),Map.entry("OK","ENTER"),Map.entry("TV_PANEL1","SOURCE"),Map.entry("VOL+","VOLUP"),Map.entry("VOL-","VOLDOWN"),Map.entry("TOGGLE","PLAY"),Map.entry("FF","FF"),Map.entry("REW","REWIND"),Map.entry("TV_SETTINGS1","MENU"));
    void key(String cmd,String arg)throws Exception{
        if(link!=null){String k=cmd.equals("MEDIA1")?arg:cmd;link.press(direct.getOrDefault(k,k));return;}
        if(PowerWire.navigationCode(cmd)>=0&&paired()){
            try{nativeKey(cmd);return;}catch(IOException e){closeKeys();}
        }
        request(cmd,arg);
    }
    private static KeyStore store; private static String password;
    static synchronized void initKeys()throws Exception{
        if(store!=null)return;
        Files.createDirectories(home);
        Path ks=home.resolve("identity.p12");
        String pass=load("identity.bin");
        if(!Files.exists(ks)){
            pass=UUID.randomUUID().toString();save("identity.bin",pass);
            Path tool=Path.of(System.getProperty("java.home"),"bin","keytool.exe");
            ProcessBuilder cfg=new ProcessBuilder(tool.toString(),"-genkeypair","-alias","pc","-dname","CN=Dr Remote Windows","-keyalg","RSA","-keysize","2048","-validity","3650","-storetype","PKCS12","-keystore",ks.toString(),"-storepass:env","DRKEY","-noprompt");
            cfg.environment().put("DRKEY",pass);
            if(cfg.start().waitFor()!=0)throw new IOException("تعذّر تجهيز شهادة الكمبيوتر");
        }
        KeyStore tmp=KeyStore.getInstance("PKCS12");
        try(InputStream in=Files.newInputStream(ks)){tmp.load(in,pass.toCharArray());}
        store=tmp;password=pass;
    }
    boolean paired(){return Files.exists(home.resolve(key+".power"));}
    private SSLSocket system(boolean pairing)throws Exception{
        initKeys();KeyManagerFactory km=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());km.init(store,password.toCharArray());
        String pin=pairing?null:Files.readString(home.resolve(key+".power")).trim();
        SSLContext ctx=SSLContext.getInstance("TLS");
        ctx.init(km.getKeyManagers(),new TrustManager[]{new X509TrustManager(){
            public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
            public void checkClientTrusted(X509Certificate[] c,String a)throws java.security.cert.CertificateException{throw new java.security.cert.CertificateException();}
            public void checkServerTrusted(X509Certificate[] c,String a)throws java.security.cert.CertificateException{
                try{if(pin!=null&&!pin.equals(Common.hex(Pairing.hash(c[0].getPublicKey().getEncoded()))))throw new GeneralSecurityException();}
                catch(Exception e){throw new java.security.cert.CertificateException(e);}
            }
        }},null);
        SSLSocket socket=(SSLSocket)ctx.getSocketFactory().createSocket();
        try{socket.setSoTimeout(6000);socket.connect(new InetSocketAddress(host,pairing?6467:6466),4000);socket.startHandshake();return socket;}
        catch(Exception ex){socket.close();throw ex;}
    }
    void pairPower(Callable<String> prompt)throws Exception{
        request("PING","");closeKeys();
        try(SSLSocket s=system(true)){
            PowerWire.begin(s.getInputStream(),s.getOutputStream());
            String entered=prompt.call();if(entered==null)throw new IOException("تم الإلغاء");
            RSAPublicKey tv=(RSAPublicKey)s.getSession().getPeerCertificates()[0].getPublicKey();
            byte[] proof=PowerWire.proof((RSAPublicKey)store.getCertificate("pc").getPublicKey(),tv,entered.trim());
            PowerWire.pair(s.getInputStream(),s.getOutputStream(),40,PowerWire.msg(1,proof),41);
            Files.writeString(home.resolve(key+".power"),Common.hex(Pairing.hash(tv.getEncoded())));
        }
    }
    private SSLSocket nav;
    private long last;
    synchronized void closeKeys(){try{if(nav!=null)nav.close();}catch(Exception ignored){}nav=null;}
    synchronized void nativeKey(String cmd)throws Exception{
        if(nav==null||System.nanoTime()-last>3000000000L){
            closeKeys();request("PING","");
            SSLSocket s=system(false);
            try{PowerWire.ready(s.getInputStream(),s.getOutputStream());nav=s;}catch(Exception ex){s.close();throw ex;}
        }
        PowerWire.navigation(nav.getOutputStream(),cmd);last=System.nanoTime();
    }
    void sleep()throws Exception{
        if(link!=null){link.press("POWER");return;}
        if(!paired())throw new IOException("اربط ريموت النظام من الاتصال أولًا");
        String model=request("PING","");closeKeys();
        try(SSLSocket s=system(false)){
            PowerWire.ready(s.getInputStream(),s.getOutputStream());
            if(state("").power()!=1)throw new IOException("لم يتأكد أن الشاشة تعمل");
            PowerWire.sleep(s.getOutputStream(),PowerState.ON,model);
        }
    }
    void wake(String mac)throws Exception{
        if(mac.matches("(?i)[a-f0-9]{12}"))CompletableFuture.runAsync(()->{try{WakeLan.send(host,mac);}catch(Exception ignored){}});
        if(link!=null)return;
        CompletableFuture.runAsync(()->{try{request("WAKE1","");}catch(Exception ignored){}});
        if(!paired())return;
        closeKeys();
        try(SSLSocket s=system(false)){
            PowerWire.ready(s.getInputStream(),s.getOutputStream(),true);PowerWire.wake(s.getOutputStream());
            Thread.sleep(3700);String model=request("PING","");
            PowerState a=PowerState.fromWire(state("").power());
            if(a!=PowerState.STANDBY)return;
            Thread.sleep(650);long before=System.nanoTime();PowerState b=PowerState.fromWire(state("").power());
            if(System.nanoTime()-before<1200000000L)PowerWire.sharpWake(s.getOutputStream(),model,a,b);
        }
    }
}
