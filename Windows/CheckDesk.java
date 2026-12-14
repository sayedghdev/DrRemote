package net.darremote.mobile;
import net.darremote.*;
import java.io.*;
import java.nio.file.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.security.*;
import javax.net.ssl.*;
import java.awt.image.*;
import javax.imageio.*;
import javax.swing.*;
public class CheckDesk {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
  System.setProperty("user.home",Path.of("trial").toAbsolutePath().toString());
  try{
    for(int width:new int[]{1920,1280,960}){
      BufferedImage test=new BufferedImage(width,width*9/16,BufferedImage.TYPE_INT_RGB);
      Random rand=new Random(1);
      for(int y=0;y<test.getHeight();y++)for(int x=0;x<width;x++)test.setRGB(x,y,rand.nextInt());
      ByteArrayOutputStream buf=new ByteArrayOutputStream();
      ViewPanel.encode(test,buf,width==1920?0:width==1280?1:2);
      check(buf.size()<=2000000&&ImageIO.read(new ByteArrayInputStream(buf.toByteArray())).getWidth()==width);
      System.out.println("PASS jpeg "+width+" "+buf.size());
    }
    Remote.save("sample","مفتاح تجريبي");check(Remote.load("sample").equals("مفتاح تجريبي"));Remote.save("sample","");
    Remote.initKeys();System.out.println("PASS DPAPI and local system remote identity");
    File file=Remote.home.resolve("identity.p12").toFile();char[] password=Remote.load("identity.bin").toCharArray();
    KeyStore ks=KeyStore.getInstance(file,password);
    KeyManagerFactory km=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());km.init(ks,password);
    SSLContext sc=SSLContext.getInstance("TLS");sc.init(km.getKeyManagers(),null,null);
    String ip="127.0.0.1";String token=Common.hex(Pairing.nonce());
    byte[] finger=Pairing.hash(ks.getCertificate("pc").getEncoded());String[] digits={""};
    var srv=(SSLServerSocket)sc.getServerSocketFactory().createServerSocket(48217,4,InetAddress.getByName(ip));
    byte[] bytes=new byte[512000];new Random().nextBytes(bytes);
    var worker=CompletableFuture.runAsync(()->{
     try{
      for(int n=0;n<5;n++)try(Socket s=srv.accept()){
       DataInputStream in=new DataInputStream(s.getInputStream());
       DataOutputStream out=new DataOutputStream(s.getOutputStream());
       String first=in.readUTF();
       if(n==0){
        check(first.equals(Pairing.REQUEST));byte[] hash=Pairing.read32(in),challenge=Pairing.nonce();
        out.writeUTF(Pairing.REQUEST);out.write(challenge);out.flush();
        byte[] client=Pairing.read32(in);check(in.readUTF().equals("Windows PC")&&Arrays.equals(hash,Pairing.hash(finger,client)));
        digits[0]=Pairing.display(finger,client,challenge);out.writeUTF("OK");out.writeUTF(token);out.writeBoolean(true);
       }else{
        check(first.equals(token));String cmd=in.readUTF(),arg=in.readUTF();
        if(n==1){check(cmd.equals("PING"));out.writeUTF("OK");out.writeUTF("Test TV");}
        if(n==2){check(cmd.equals("HOME"));out.writeUTF("OK");}
        if(n==3){check(cmd.equals("PUT3"));in.readUTF();in.readUTF();in.readUTF();in.readBoolean();check(in.readLong()==bytes.length);
          out.writeUTF("OK");out.writeLong(bytes.length);out.flush();File part=new File("trial/incoming");part.getParentFile().mkdirs();Files.write(part.toPath(),Arrays.copyOf(bytes,12000));ResumeWire.receive(part,bytes.length,in,out,()->false,x->{});check(Arrays.equals(bytes,Files.readAllBytes(part.toPath())));out.writeUTF("OK");}
        if(n==4){check(cmd.equals("GET3"));in.readUTF();in.readUTF();out.writeUTF("OK");out.writeLong(bytes.length);out.flush();ResumeWire.send(new ByteArrayInputStream(bytes),bytes.length,in,out,()->false,x->{});check(in.readUTF().equals("SAVED"));out.writeUTF("OK");}
       }out.flush();
      }
     }catch(Exception e){e.printStackTrace();throw new RuntimeException(e);}
    });
    String[] mine={""};String saved=Peer.enroll(ip,null,s->mine[0]=s);
    check(mine[0].equals(digits[0])&&saved.equals("P"+Common.hex(finger)+"-"+token));
    String code=saved.substring(1);
    try(Peer p=new Peer(ip,code,"PING","")){p.ok();check(p.in.readUTF().equals("Test TV"));}
    try(Peer p=new Peer(ip,code,"HOME","")){p.ok();}
    System.out.println("PASS TLS pairing, confirmation, remote command");
    for(boolean up:new boolean[]{true,false})try(Peer p=new Peer(ip,code,up?"PUT3":"GET3","1")){
      p.out.writeUTF("job");p.out.writeUTF("item");
      if(up){p.out.writeUTF("file");p.out.writeBoolean(false);p.out.writeLong(bytes.length);}p.out.flush();p.ok();long len=p.in.readLong();
      if(up)ResumeWire.send(new ByteArrayInputStream(bytes),len,p.in,p.out,()->false,x->{});
      else{File part=new File("trial/out");Files.write(part.toPath(),new byte[0]);ResumeWire.receive(part,len,p.in,p.out,()->false,x->{});check(Arrays.equals(bytes,Files.readAllBytes(part.toPath())));p.out.writeUTF("SAVED");p.out.flush();}
      p.ok();
    }
    worker.get(3,TimeUnit.SECONDS);
    for(int width:new int[]{1920,1280,960}){
      String tag=UUID.randomUUID().toString();
      int len=width*width/3;
      byte[] jpeg=new byte[len];new Random(width).nextBytes(jpeg);
      var recv=CompletableFuture.runAsync(()->{
        try(Socket v=srv.accept()){
          DataInputStream video=new DataInputStream(v.getInputStream());
          check(video.readUTF().equals(token)&&video.readUTF().equals("DESK2")&&video.readUTF().equals(tag));
          DataOutputStream vo=new DataOutputStream(v.getOutputStream());vo.writeUTF("OK");vo.flush();
          try(Socket a=srv.accept()){
            DataInputStream audio=new DataInputStream(a.getInputStream());
            check(audio.readUTF().equals(token)&&audio.readUTF().equals("PCM2")&&audio.readUTF().equals(tag));
            DataOutputStream ao=new DataOutputStream(a.getOutputStream());ao.writeUTF("OK");ao.flush();
            var audioTask=CompletableFuture.runAsync(()->{
              try{
                byte[] pcm=new byte[3840];
                for(int j=0;j<48;j++){audio.readFully(pcm);for(byte b:pcm)check(b==(byte)j);}
                ao.writeInt(48);ao.flush();
              }catch(Exception e){throw new RuntimeException(e);}
            });
            for(int j=0;j<3;j++){
              check(video.readUnsignedByte()==1&&video.readInt()==len);Thread.sleep(95);
              check(Arrays.equals(video.readNBytes(len),jpeg));
              vo.writeByte(1);vo.writeInt(1);vo.flush();
            }
            audioTask.get(5,TimeUnit.SECONDS);
          }
        }catch(Exception e){throw new RuntimeException(e);}
      });
      try(Peer v=new Peer(ip,code,"DESK2",tag)){
        v.ok();
        try(Peer a=new Peer(ip,code,"PCM2",tag)){
          a.ok();a.socket.setTcpNoDelay(true);
          var send=CompletableFuture.runAsync(()->{
            try{byte[] pcm=new byte[3840];for(int j=0;j<48;j++){Arrays.fill(pcm,(byte)j);a.out.write(pcm);a.out.flush();Thread.sleep(20);}}
            catch(Exception e){throw new RuntimeException(e);}
          });
          VideoPacer pacer=new VideoPacer();
          for(int j=0;j<3;j++){pacer.write(v.out,jpeg);check(v.in.readUnsignedByte()==1);pacer.feedback(v.in.readInt());}
          check(pacer.delay>0&&pacer.bytesPerMs<6000);send.get(5,TimeUnit.SECONDS);check(a.in.readInt()==48);
        }
      }
      recv.get(6,TimeUnit.SECONDS);System.out.println("PASS separate TLS audio 48/48 and paced video "+width);
    }
    srv.close();System.out.println("PASS file send, receive and verified partial prefix");
    check(TvLink.samsung("LEFT").contains("KEY_LEFT"));check(TvLink.register("").contains("PROMPT"));
    SwingUtilities.invokeAndWait(()->{try{
      Desk desk=new Desk();desk.addNotify();desk.validate();
      for(String name:new String[]{"الاتصال","الريموت","الملفات","عرض التلفزيون","بث الكمبيوتر"}){
       desk.page(name);desk.validate();
       BufferedImage out=new BufferedImage(1010,760,BufferedImage.TYPE_INT_RGB);desk.getContentPane().printAll(out.createGraphics());
       ImageIO.write(out,"png",new File("trial/desk"+desk.nav.stream().map(AbstractButton::getText).toList().indexOf(name)+".png"));
      }
      desk.page("عرض التلفزيون");desk.validate();ViewPanel vp=desk.view;
      vp.viewing=true;vp.directTap.setEnabled(true);
      for(int scale:new int[]{1,2}){
        int width=640*scale,height=360*scale;
        vp.image.setSize(width+80,height+40);
        vp.image.setIcon(new ViewPanel.Picture(new BufferedImage(32,18,BufferedImage.TYPE_INT_RGB),width,height));
        vp.directTap.setSelected(scale==2);
        for(int mode:new int[]{501,502})vp.image.dispatchEvent(new java.awt.event.MouseEvent(vp.image,mode,10,0,40+width/4,20+height/2,1,false,1));
        float[] pos=(float[])vp.pending.poll();check(pos!=null&&Math.abs(pos[0]-.25)<.003&&Math.abs(pos[1]-.5)<.003&&pos[5]==(scale==2?4:1));
        for(int mode:new int[]{501,502})vp.image.dispatchEvent(new java.awt.event.MouseEvent(vp.image,mode,10,0,12,12,1,false,1));
        check(vp.pending.isEmpty());
      }
      vp.viewing=false;System.out.println("PASS click, zoom, direct touch and black margins");
      desk.dispose();
    }catch(Exception e){throw new RuntimeException(e);}});
    System.out.println("PASS renderer 5 pages");System.exit(0);
  }catch(Throwable x){x.printStackTrace();System.exit(1);}
 }
}