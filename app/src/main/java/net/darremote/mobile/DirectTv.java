package net.darremote.mobile;

import android.app.AlertDialog;
import android.content.*;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import net.darremote.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static net.darremote.Lang.t;

public final class DirectTv extends Common {
    private SharedPreferences saved;
    private LinearLayout devices,remote,chooser;
    private Button recent,forget;
    private TvLink link;
    private volatile int scan;
    
    public void onCreate(Bundle b){
        super.onCreate(b);screen("Dr Remote");
        saved=getSharedPreferences("direct_tv",MODE_PRIVATE);
        chooser=page=card();
        label("Samsung Tizen  /  LG webOS",19).setTextColor(LILAC);
        label(t("وصّل الموبايل والتلفزيون بنفس الشبكة. اختار الشاشة ووافق بالريموت لو ظهر طلب. مش محتاج تثبّت حاجة على التلفزيون.","Use the same network. Select your TV and approve on TV if asked. No TV app needed."),15);
        recent=button(page,"",()->{
            String id=saved.getString("recent","");
            String[] a=id.split("/");
            if(a.length==3)start(a[0],a[1],a[2].equals("tls"));
        });
        forget=button(page,t("نسيان شاشة","Forget a TV"),()->{
            List<String> ids=new ArrayList<>();
            for(String k:saved.getAll().keySet())if(k.endsWith("pin"))ids.add(k.substring(0,k.length()-3));
            String[] names=new String[ids.size()];
            for(int i=0;i<names.length;i++)names[i]=ids.get(i).replace("/tls","").replace("/legacy"," • "+t("غير مشفّر","Unencrypted")).replace("/"," • ");
            new AlertDialog.Builder(this).setTitle(t("حذف الربط من الموبايل","Remove pairing from phone"))
                .setItems(names,(dialog,i)->{
                    String id=ids.get(i);
                    SharedPreferences.Editor edit=saved.edit().remove(id+"pin").remove(id+"key");
                    if(id.equals(saved.getString("recent","")))edit.remove("recent");
                    edit.apply();refresh();msg(t("تم حذف الربط من الموبايل","Pairing removed from phone"));
                }).setNegativeButton(t("إلغاء","Cancel"),null).show();
        });
        devices=new LinearLayout(this);devices.setOrientation(LinearLayout.VERTICAL);page.addView(devices);
        LinearLayout r=row();
        style(button(r,t("بحث جديد","Search again"),this::discover),ICE);
        button(r,t("عنوان IP","Enter IP"),this::manual);
        page=body;gap(8);remote=page=card();remote.setVisibility(View.GONE);
        keys(new String[]{t("رجوع","Back"),"▲",t("الرئيسية","Home")},"RETURN UP HOME");
        keys(new String[]{"◀","OK","▶"},"LEFT ENTER RIGHT");
        keys(new String[]{t("المصدر","Input"),"▼",t("كتم","Mute")},"SOURCE DOWN MUTE");
        keys(new String[]{t("صوت −","Vol −"),t("صوت +","Vol +")},"VOLDOWN VOLUP");
        keys(new String[]{t("قناة −","CH −"),t("قناة +","CH +")},"CHDOWN CHUP");
        keys(new String[]{t("تشغيل","Play"),t("مؤقت","Pause"),t("إيقاف","Stop")},"PLAY PAUSE STOP");
        button(page,t("⏻  إطفاء الشاشة","⏻  TV power"),()->new AlertDialog.Builder(this)
            .setMessage(t("إرسال أمر الباور للتلفزيون؟","Send the TV power command?"))
            .setPositiveButton(t("نعم","Yes"),(x,i)->press("POWER")).setNegativeButton(t("لا","No"),null).show());
        button(page,t("تغيير الشاشة","Switch TV"),()->{reset();discover();});
        page=body;gap(8);page=card();
        button(page,t("مشغّل الملفات والبث","Files & casting player"),()->startActivity(new Intent(this,WebPanel.class)));
        label(t("المشغّل فقط يحتاج تطبيق Dr Remote على التلفزيون.","Only the player requires Dr Remote on the TV."),13);
    }
    private void keys(String[] labels,String keys){
        LinearLayout r=row();r.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        int i=0;
        for(String k:keys.split(" ")){
            Button b=button(r,labels[i++],()->press(k));
            if(k.equals("ENTER"))style(b,ICE);
        }
    }
    private void press(String k){if(link!=null)link.press(k);}
    private void refresh(){
        String id=saved.getString("recent","");
        int v=id.isEmpty()?View.GONE:View.VISIBLE;
        recent.setVisibility(v);forget.setVisibility(saved.getAll().isEmpty()?View.GONE:View.VISIBLE);
        recent.setText(id.replace("/tls","").replace("/legacy"," • "+t("غير مشفّر","Unencrypted")).replace("/"," • "));
    }
    private void reset(){
        scan++;
        TvLink old=link;link=null;
        if(old!=null)old.finish(null);
        chooser.setVisibility(View.VISIBLE);remote.setVisibility(View.GONE);refresh();
    }
    protected void onStart(){super.onStart();refresh();discover();}
    protected void onStop(){reset();super.onStop();}
    private void manual(){
        EditText address=new EditText(this);address.setHint("192.168.1.10");address.setSingleLine();address.setTextDirection(3);
        CheckBox legacy=new CheckBox(this);legacy.setText(t("موديل قديم • اتصال غير مشفّر","Older model • unencrypted"));
        LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(16),0,dp(16),0);
        box.addView(address);box.addView(legacy);
        new AlertDialog.Builder(this).setTitle(t("اكتب عنوان التلفزيون واختار النوع","Enter TV IP and choose brand")).setView(box)
            .setPositiveButton("LG",(x,i)->start("LG",address.getText().toString().trim(),!legacy.isChecked()))
            .setNegativeButton("Samsung",(x,i)->start("Samsung",address.getText().toString().trim(),!legacy.isChecked())).show();
    }
    private void start(String brand,String ip,boolean tls){
        if(!TvLink.local(ip)){msg(t("اكتب عنوان IPv4 محلي صحيح","Enter a valid private IPv4 address"));return;}
        if(tls)connect(brand,ip,true);
        else new AlertDialog.Builder(this).setMessage(t("الأوامر وبيانات الربط هتتبعت من غير تشفير. استخدم شبكة خاصة موثوق فيها فقط. تكمّل؟","Commands and pairing data will be unencrypted. Only use a trusted private network. Continue?"))
           .setPositiveButton(t("نعم","Yes"),(x,i)->connect(brand,ip,false)).setNegativeButton(t("لا","No"),null).show();
    }
    private void connect(String brand,String ip,boolean tls){
        reset();String id=brand+"/"+ip+(tls?"/tls":"/legacy");
        
        msg(t("جاري الاتصال بـ ","Connecting to ")+ip);
        link=new TvLink(ip,brand.equals("LG"),tls,new TvLink.Events(){
            void post(Runnable r){runOnUiThread(()->{if(link!=null&&link.events==this)r.run();});}
            public void status(String s){post(()->msg(s));}
            public void paired(String pin,String key){post(()->{
                saved.edit().putString("recent",id).putString(id+"pin",pin).putString(id+"key",key).apply();
                chooser.setVisibility(View.GONE);remote.setVisibility(View.VISIBLE);
                msg(brand+" • "+ip+" • "+t("متصل","Connected"));
            });}
            public void ended(String s){post(()->{reset();msg(s);});}
        });
        link.connect(saved.getString(id+"pin",""),saved.getString(id+"key",""));
    }
    private void discover(){
        reset();int ticket=scan;devices.removeAllViews();
        msg(t("بدور على الشاشات…","Searching for TVs…"));
        new Thread(()->{
            Set<String> found=new HashSet<>();
            WifiManager.MulticastLock lock=null;
            try(DatagramSocket s=new DatagramSocket()){
                WifiManager wifi=(WifiManager)getApplicationContext().getSystemService(WIFI_SERVICE);
                if(wifi!=null){lock=wifi.createMulticastLock("DrRemote");lock.acquire();}
                s.setSoTimeout(350);
                for(String st:new String[]{"urn:lge-com:service:webos-second-screen:1","urn:samsung.com:service:MainTVAgent2:1","urn:samsung.com:device:RemoteControlReceiver:1","urn:schemas-upnp-org:device:MediaRenderer:1"}){
                    byte[] req=("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: "+st+"\r\n\r\n").getBytes(StandardCharsets.US_ASCII);
                    s.send(new DatagramPacket(req,req.length,InetAddress.getByName("239.255.255.250"),1900));
                }
                long end=System.nanoTime()+3500000000L;
                byte[] buf=new byte[4096];
                while(ticket==scan&&System.nanoTime()<end&&found.size()<32){
                    DatagramPacket p=new DatagramPacket(buf,buf.length);
                    try{s.receive(p);}catch(SocketTimeoutException wait){continue;}
                    String host=p.getAddress().getHostAddress(),brand=TvLink.brand(new String(buf,0,p.getLength(),StandardCharsets.US_ASCII));
                    if(brand.isEmpty()||!TvLink.local(host)||!found.add(host))continue;
                    runOnUiThread(()->{if(scan==ticket)style(button(devices,brand+" • "+host,()->start(brand,host,true)),ICE);});
                }
            }catch(Exception ignored){}finally{if(lock!=null&&lock.isHeld())lock.release();}
            runOnUiThread(()->{if(ticket==scan)msg(found.isEmpty()?t("مفيش شاشة ظهرت. جرّب عنوان IP","No TVs found. Try entering IP"):t("اختار شاشتك","Select your TV"));});
        }).start();
    }
}
