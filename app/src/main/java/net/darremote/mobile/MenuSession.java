package net.darremote.mobile;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.SSLSocket;
import android.os.SystemClock;
import net.darremote.Lang;

/** Reuse one pinned system remote while the paired controller is foregrounded. */
final class MenuSession {
    private final Main a;
    private final ExecutorService queue;
    private volatile Link link;
    private volatile int generation;
    private volatile long verified;
    private String host="",identity="",pin;
    private long menuUntil,nextWarm;
    private boolean warming;
    MenuSession(Main a,ExecutorService queue){this.a=a;this.queue=queue;}
    private static long now(){return SystemClock.elapsedRealtime();}
    private boolean target(){
        if(!a.visible||a.selectedPanel!=0||a.host.isEmpty()||a.code.length()<64)return false;
        String saved=a.prefs.getString("power.v3."+a.code.substring(0,64),null);
        if(!host.equals(a.host)||!identity.equals(a.code)||!Objects.equals(saved,pin)){
            stop();host=a.host;identity=a.code;pin=saved;
        }
        return pin!=null;
    }
    void stop(){
        generation++;menuUntil=verified=nextWarm=0;
        Link old=link;link=null;
        if(old!=null)new Thread(old::close,"MenuClose").start();
    }
    void warm(){
        if(!target())return;
        verified=now();
        if(warming||link!=null||now()<nextWarm)return;
        warming=true;nextWarm=now()+20000;
        final int token=generation;
        final String address=host,trust=pin;
        queue.execute(()->{
            try{open(token,address,trust);}
            catch(Exception ignored){}finally{a.runOnUiThread(()->warming=false);}
        });
    }
    boolean paired(){return target();}
    boolean direction(String key,int count){return sendKey(key,true,Math.min(4,Math.max(1,count)));}
    boolean press(String key){return sendKey(key,false,1);}
    private boolean sendKey(String key,boolean touch,int count){
        if(PowerWire.navigationCode(key)<0||!target())return false;
        boolean menu="MENU".equals(key);
        if(!touch&&!menu&&now()>=menuUntil)return false;
        if(!touch)menuUntil="HOME".equals(key)?0:now()+30000;
        final int token=generation;
        final String address=host,id=identity,trust=pin;
        final long tapped=now();
        if(menu&&link==null)a.msg(Lang.t("جارٍ فتح القائمة…","Opening menu…"));
        queue.execute(()->{
            if(!valid(token))return;
            Link channel=null;
            try{
                if(verified==0||now()-verified>4000){
                    try(Peer check=new Peer(address,id,"PING","")){check.ok();check.in.readUTF();}
                }
                channel=open(token,address,trust);
                if(!valid(token)||(!menu&&now()-tapped>2200))return;
                for(int step=0;step<count;step++){
                    if(step>0)Thread.sleep(65);
                    if(!valid(token)||(touch&&now()-tapped>1600))break;
                    channel.send(key);
                }
                if(menu)a.msg(Lang.t("القائمة • اضغط مطولًا لإعدادات التلفزيون","Menu • Hold for TV settings"));
            }catch(Exception ex){
                if(channel!=null)channel.close();
                a.runOnUiThread(()->{
                    if(!valid(token))return;
                    stop();
                    if(touch){a.msg(Lang.t("تعذّر إرسال السهم. راجع ربط ريموت النظام","Check system remote pairing for arrows"));return;}
                    a.msg(Lang.t("تعذّر الاتصال بريموت النظام. اضغط مطولًا على القائمة للخيارات","System remote unavailable. Hold Menu for options."));
                });
            }
        });
        return true;
    }
    private boolean valid(int token){return token==generation&&a.visible&&a.selectedPanel==0;}
    private Link open(int token,String address,String trust)throws Exception{
        if(!valid(token))throw new IOException();
        Link current=link;
        if(current!=null&&!current.socket.isClosed())return current;
        SSLSocket socket=PowerClient.load(a).connect(address,trust);
        try{
            socket.setTcpNoDelay(true);
            Link fresh=new Link(socket);
            PowerWire.ready(fresh.in,fresh.out);
            socket.setSoTimeout(60000);
            if(!valid(token))throw new IOException();
            link=fresh;
            if(!valid(token)){fresh.close();throw new IOException();}
            new Thread(fresh::listen,"MenuKeepAlive").start();
            return fresh;
        }catch(Exception e){socket.close();throw e;}
    }
    private final class Link {
        final SSLSocket socket;
        final InputStream in;
        final OutputStream out;
        Link(SSLSocket socket)throws IOException{
            this.socket=socket;in=new BufferedInputStream(socket.getInputStream());
            out=new BufferedOutputStream(socket.getOutputStream());
        }
        synchronized void send(String key)throws IOException{PowerWire.navigation(out,key);}
        void listen(){
            try{
                while(!socket.isClosed()){
                    Map<Integer,Object> packet=PowerWire.read(in);
                    if(packet.containsKey(3))break;
                    if(packet.containsKey(8)){
                        Object id=PowerWire.parse((byte[])packet.get(8)).getOrDefault(1,0);
                        synchronized(this){PowerWire.send(out,PowerWire.msg(9,PowerWire.msg(1,id)));}
                    }
                }
            }catch(Exception ignored){}finally{close();}
        }
        void close(){
            try{socket.close();}catch(IOException ignored){}
            if(link==this)link=null;
        }
    }
}
