package net.darremote.mobile;

import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static net.darremote.Lang.t;

final class TvLink {
    interface Events {
        void status(String text);
        void paired(String pin,String key);
        void ended(String why);
    }
    final String ip;
    final boolean lg,secure;
    final Events events;
    private final TvSocket main=new TvSocket(),pointer=new TvSocket();
    private final ExecutorService writer=Executors.newSingleThreadExecutor();
    private final AtomicInteger sequence=new AtomicInteger();
    private volatile boolean stopped,pointing;
    TvLink(String host,boolean webos,boolean tls,Events cb){
        ip=host;lg=webos;secure=tls;events=cb;
    }
    static boolean local(String host){
        String[] a=host.split("\\.",-1);
        if(a.length!=4)return false;
        for(String s:a)if(!s.matches("0|[1-9][0-9]{0,2}")||Integer.parseInt(s)>255)return false;
        int b=Integer.parseInt(a[1]);
        return a[0].equals("10")||(a[0].equals("172")&&b>=16&&b<=31)||(a[0].equals("192")&&b==168);
    }
    static String brand(String response){
        String h=response.toLowerCase(Locale.ROOT);
        if(!h.startsWith("http/1.1 200"))return "";
        if(h.contains("samsung"))return "Samsung";
        if(h.contains("webos")||h.contains("lge-com")||h.contains("lg smart tv"))return "LG";
        return "";
    }
    static JSONObject obj(Object... args)throws JSONException{
        JSONObject o=new JSONObject();
        for(int i=0;i<args.length;i+=2)o.put((String)args[i],args[i+1]);
        return o;
    }
    static String register(String key)throws Exception{
        JSONArray permissions=new JSONArray();
        for(String p:"CONTROL_AUDIO CONTROL_INPUT_MEDIA_PLAYBACK CONTROL_INPUT_TV CONTROL_POWER CONTROL_INPUT_TEXT CONTROL_MOUSE_AND_KEYBOARD".split(" "))permissions.put(p);
        JSONObject payload=obj("forcePairing",false,"pairingType","PROMPT","manifest",obj("manifestVersion",1,"appVersion","2.1.13","permissions",permissions));
        if(!key.isEmpty())payload.put("client-key",key);
        return obj("type","register","id","reg","payload",payload).toString();
    }
    static String samsung(String key)throws JSONException{
        return obj("method","ms.remote.control","params",obj("Cmd","Click","DataOfCmd","KEY_"+key,"Option","false","TypeOfRemote","SendRemoteKey")).toString();
    }
    void connect(String pin,String key){
        new Thread(()->{
            boolean paired=false;
            try{
                if(!local(ip)||(secure&&!key.isEmpty()&&pin.isEmpty()))throw new IOException();
                int port=(lg?3000:8001)+(secure?1:0);
                String path=lg?"/":"/api/v2/channels/samsung.remote.control?name=RHIgUmVtb3Rl"+(key.isEmpty()?"":"&token="+URLEncoder.encode(key,"UTF-8"));
                main.open(ip,port,secure,pin,path);
                if(lg)main.send(register(key));
                events.status(t("وافق على طلب التحكم على التلفزيون لو ظهر","Allow control on the TV if prompted"));
                while(!stopped){
                    JSONObject o=new JSONObject(main.read());
                    String kind=o.optString(lg?"type":"event");
                    JSONObject data=o.optJSONObject(lg?"payload":"data");
                    if(!paired){
                        if(kind.equals(lg?"registered":"ms.channel.connect")){
                            paired=true;
                            main.ready();
                            events.paired(main.fingerprint,data==null?key:data.optString(lg?"client-key":"token",key));
                            if(lg)main.send(obj("type","request","id","ptr","uri","ssap://com.webos.service.networkinput/getPointerInputSocket").toString());
                        }else if(kind.equals("error")||kind.contains("unauthorized")||kind.contains("timeOut")){
                            finish(t("لم تتم الموافقة. راجع أجهزة التحكم المسموح بها على الشاشة وأعد الربط","Pairing declined. Check allowed devices on TV and pair again"));return;
                        }
                    }else if(lg&&"ptr".equals(o.optString("id"))){
                        String url=data==null?"":data.optString("socketPath");
                        new Thread(()->pointerLoop(url,port)).start();
                    }else if(kind.equals("error")||kind.equals("ms.error")||(data!=null&&!data.optBoolean("returnValue",true)))unsupported();
                }
            }catch(TvSocket.Changed e){finish(t("شهادة الشاشة اتغيرت. تأكد من الجهاز قبل حذف الربط","TV certificate changed. Verify the TV before forgetting it"));}
            catch(Exception e){finish(paired?t("انقطع الاتصال. اختار الشاشة لإعادة الاتصال","Disconnected. Select TV to reconnect"):t("تعذّر الربط. تأكد من الشبكة وموافقة الشاشة ودعم التحكم بالموبايل","Pairing failed. Check network, TV approval and mobile control support"));}
        }).start();
    }
    void pointerLoop(String path,int port){
        try{
            URI uri=new URI(path);
            if(!ip.equals(uri.getHost())||uri.getPort()!=port||!(secure?"wss":"ws").equals(uri.getScheme())||uri.getRawUserInfo()!=null||uri.getFragment()!=null)throw new IOException();
            pointer.open(ip,port,secure,main.fingerprint,uri.getRawPath()+(uri.getRawQuery()==null?"":"?"+uri.getRawQuery()));
            pointer.ready();pointing=true;
            events.status(t("الريموت متصل","Remote connected"));
            while(!stopped)pointer.read();
        }catch(Exception e){
            pointing=false;pointer.close();
            if(!stopped)events.status(t("أزرار التنقل غير متاحة. جرّب الصوت والقنوات","Navigation unavailable. Try volume and channels"));
        }
    }
    void unsupported(){events.status(t("الشاشة لم تقبل الأمر","TV did not accept this command"));}
    void press(String key){
        if(stopped)return;
        try{writer.execute(()->{
            try{
                if(!lg){main.send(samsung(key));return;}
                String endpoint;
                switch(key){
                    case "VOLUP":endpoint="audio/volumeUp";break;
                    case "VOLDOWN":endpoint="audio/volumeDown";break;
                    case "CHUP":endpoint="tv/channelUp";break;
                    case "CHDOWN":endpoint="tv/channelDown";break;
                    case "PLAY":endpoint="media.controls/play";break;
                    case "PAUSE":endpoint="media.controls/pause";break;
                    case "STOP":endpoint="media.controls/stop";break;
                    case "POWER":endpoint="system/turnOff";break;
                    default:
                        if(!pointing){unsupported();return;}
                        String name=key.equals("RETURN")?"BACK":key.equals("SOURCE")?"INPUT_HUB":key;
                        pointer.send("type:button\nname:"+name+"\n\n");return;
                }
                main.send(obj("type","request","id","k"+sequence.incrementAndGet(),"uri","ssap://"+endpoint).toString());
            }catch(Exception e){finish(t("انقطع الاتصال","Disconnected"));}
        });}catch(RejectedExecutionException ignored){}
    }
    synchronized void finish(String why){
        if(stopped)return;
        stopped=true;writer.shutdownNow();
        if(why!=null)events.ended(why);
        new Thread(()->{main.close();pointer.close();}).start();
    }
}
