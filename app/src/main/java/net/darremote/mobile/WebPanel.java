package net.darremote.mobile;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.widget.*;
import android.media.projection.MediaProjectionManager;
import java.io.*;
import java.net.*;
import java.util.*;
import net.darremote.*;
import static net.darremote.Lang.t;

public final class WebPanel extends Common {
    static volatile WebRoom active;
    private WebRoom room;
    private TextView details;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Runnable update=new Runnable(){
        public void run(){
            if(room!=null&&room.listener.isClosed())stopRoom();
            if(room!=null&&room.peer!=null&&System.nanoTime()-room.seen>120000000000L)stopRoom();
            if(room!=null){
                boolean expired=room.expired();
                details.setText(room.origin+"\n"+(room.peer==null?(expired?t("انتهى الكود، جدّد الجلسة","Code expired. Restart session"):t("الكود   ","PIN   ")+room.pin):room.peer.getHostAddress()+"   •   "+(room.online()?t("متصل","Connected"):t("في انتظار الشاشة","Waiting for TV"))));
                if(room.progress.equals("OK")){room.progress="";msg(t("تم حفظ الملف","File saved"));}
                if(room.progress.equals("ERROR")){room.progress="";msg(t("تعذّر حفظ الملف","Save failed"));}
            }
            ui.postDelayed(this,1000);
        }
    };
    public void onCreate(Bundle b){
        super.onCreate(b);
        screen("Dr Remote");
        page=card();
        label("LG webOS  /  Samsung Tizen",19).setTextColor(LILAC);
        label(t("على شبكة خاصة فقط. افتح تطبيق Dr Remote على التلفزيون وأدخل عنوان الموبايل أول مرة. امسح QR من هنا أو اكتب الكود على التلفزيون. الاتصال محلي غير مشفّر. التحكم داخل المشغّل فقط.","Private networks only. Open Dr Remote on TV. Enter this phone address once, then scan the TV QR or type the PIN on TV. Local HTTP is unencrypted. Controls work inside the player."),14);
        details=label("",19);details.setTextColor(ICE);details.setGravity(17);details.setTextDirection(3);
        LinearLayout session=row();
        style(button(session,t("بدء جلسة","Start session"),this::begin),ICE);
        button(session,t("قطع الاتصال","Disconnect"),this::stopRoom);
        style(button(page,t("مسح QR من التلفزيون","Scan TV QR"),this::scanTv),ICE);
        page=body;gap(9);page=card();
        label(t("المحتوى","Content"),18).setTextColor(LILAC);
        button(page,t("اختيار ملف للشاشة","Choose file for TV"),()->{
            if(ready())try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),51);}catch(Exception ex){msg(t("تعذّر فتح مدير الملفات","Could not open file picker"));}
        });
        button(page,t("استقبال ملف من الشاشة","Receive a file from TV"),()->{
            if(ready())try{startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,"TV-file"),52);}catch(Exception ex){msg(t("تعذّر فتح مدير الملفات","Could not open file picker"));}
        });
        button(page,t("مشاركة شاشة الموبايل","Mirror phone screen"),this::mirror);
        button(page,t("إيقاف البث","Stop casting"),this::stopMirror);
        label(t("الملفات المحفوظة على الشاشة بحد ٣٢ ميجابايت للملف. تشغيل الوسائط مباشرة يدعم ملفات أكبر. المشاركة المباشرة تتطلب HLS وقد تتأخر عدة ثوانٍ.","Saving and returning files supports 32 MiB each. Stream larger media directly. Screen sharing needs HLS and can lag by several seconds."),13);
        label(t("ريموت المشغّل","Player remote"),18).setTextColor(LILAC);
        LinearLayout a=row();key(a,"⌂","HOME");key(a,"▲","UP");key(a,"↩","BACK");
        a=row();key(a,"◀","LEFT");key(a,"OK","OK");key(a,"▶","RIGHT");
        a=row();key(a,"−10 s","PREV");key(a,"▼","DOWN");key(a,"+10 s","NEXT");
        a=row();key(a,t("صوت −","Vol −"),"MINUS");key(a,t("كتم","Mute"),"MUTE");key(a,t("صوت +","Vol +"),"PLUS");
        LinearLayout playback=row();
        button(playback,t("تشغيل / إيقاف مؤقت","Play / Pause"),()->command("PLAY"));
        button(playback,t("إيقاف","Stop"),()->command("STOP"));
        button(page,t("إيقاظ عبر الشبكة","Wake on LAN"),this::wake);
        button(page,t("رجوع","Back"),this::finish);
        room=active;
        ui.post(update);
    }
    private void key(LinearLayout r,String label,String code){
        Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextSize(17);style(b,code.equals("OK")?ICE:SOFT);
        b.setContentDescription(code);b.setOnClickListener(v->command(code));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(50),1);lp.setMargins(dp(3),dp(3),dp(3),dp(3));r.addView(b,lp);
    }
    private boolean ready(){
        if(room!=null&&room.online())return true;
        msg(t("ابدأ جلسة واربط الشاشة أولًا","Start a session and connect the TV first"));return false;
    }
    private void command(String key){if(ready())room.event("KEY "+key);}
    private void begin(){
        if(room!=null&&room.expired())stopRoom();
        if(room!=null){msg(t("اقطع الاتصال أولًا","Disconnect first"));return;}
        try{
            ArrayList<InetAddress> list=new ArrayList<>();
            for(NetworkInterface n:Collections.list(NetworkInterface.getNetworkInterfaces()))
                for(InetAddress ip:Collections.list(n.getInetAddresses()))
                    if(ip instanceof Inet4Address&&ip.isSiteLocalAddress()&&n.isUp())list.add(ip);
            if(list.size()==0)throw new IOException();
            if(list.size()==1){listen(list.get(0));return;}
            String[] labels=new String[list.size()];
            for(int i=0;i<labels.length;i++)labels[i]=list.get(i).getHostAddress();
            new IconButton.Dialog(this).setTitle(t("اختار شبكة التلفزيون","Choose the TV network")).setItems(labels,(d,i)->listen(list.get(i))).show();
        }catch(Exception e){msg(t("اتصل بشبكة محلية","Join a private network"));}
    }
    private void listen(InetAddress ip){
        new Thread(()->{
            try{
                WebRoom opened=new WebRoom(ip,WebRoom.PORT,n->getApplicationContext().getAssets().open("receiver/"+n));
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing()||room!=null){opened.close();return;}
                    active=room=opened;msg(t("الكود صالح لخمس دقائق ولشاشة واحدة","PIN valid for five minutes and one TV"));
                });
            }catch(Exception e){msg(t("تعذر فتح الجلسة","Cannot open session"));}
        }).start();
    }
    private void stopMirror(){
        if(room!=null&&room.live!=null)stopService(new Intent(this,Cast.class));
    }
    private void stopRoom(){
        if(room==null)return;
        stopMirror();
        if(active==room)active=null;
        room.close();room=null;details.setText("");msg(t("انتهت الجلسة","Session ended"));
    }
    protected void onDestroy(){
        ui.removeCallbacks(update);if(!isChangingConfigurations())stopRoom();
        super.onDestroy();
    }
    private void mirror(){
        if(!ready())return;
        if(Cast.running){msg(t("أوقف البث الحالي أولًا","Stop the current cast first"));return;}
        if(Build.VERSION.SDK_INT>=29&&checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=0){
            new IconButton.Dialog(this).setMessage(t("مشاركة صوت الوسائط المسموح بها مع الشاشة؟","Share permitted playback audio with the TV?"))
             .setNegativeButton(t("صورة فقط","Video only"),(d,i)->project())
             .setPositiveButton(t("مشاركة الصوت","Share audio"),(d,i)->requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},54)).show();
        }else project();
    }
    private void project(){startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(),53);}
    private void scanTv(){
        if(room==null||room.expired()){msg(t("ابدأ جلسة جديدة أولًا","Start a new session first"));return;}
        if(room.peer!=null){msg(t("الشاشة مرتبطة بالفعل","TV already paired"));return;}
        if(checkSelfPermission(android.Manifest.permission.CAMERA)!=0)
            requestPermissions(new String[]{android.Manifest.permission.CAMERA},55);
        else startActivityForResult(new Intent(this,Scan.class),56);
    }
    public void onRequestPermissionsResult(int r,String[] p,int[] v){
        super.onRequestPermissionsResult(r,p,v);
        if(r==54)project();
        if(r==55){if(v.length>0&&v[0]==0)scanTv();else msg(t("استخدم الكود بدل الكاميرا","Use the PIN instead"));}
    }
    protected void onActivityResult(int r,int result,Intent data){
        super.onActivityResult(r,result,data);
        if(result!=RESULT_OK||data==null||room==null||room.listener.isClosed())return;
        final WebRoom session=room;
        if(r==56){
            msg(session.scan(data.getStringExtra("qr"))?t("تم قبول الشاشة","TV approved"):t("الكود منتهي أو يخص جلسة أخرى","QR expired or from another session"));return;
        }
        if(r==53){
            startForegroundService(new Intent(this,Cast.class).putExtra("grant",data).putExtra("renderer","WEB").putExtra("room",session.token));
            return;
        }
        Uri uri=data.getData();if(uri==null)return;
        if(r==51)new Thread(()->{
            try{
                long size=Receipts.size(this,uri);
                if(size<=0)throw new IOException();
                String label=name(this,uri);
                session.share(new WebRoom.Offer(label==null?"Media":label,getContentResolver().getType(uri),size,k->getContentResolver().openInputStream(uri)));
                msg(t("اختار التشغيل أو الحفظ على الشاشة","Choose Play or Save on TV"));
            }catch(Exception e){msg(t("تعذر فتح الملف أو تحديد حجمه","Cannot read file or determine size"));}
        }).start();
        if(r==52){
            session.upload=(in,size)->{
                try(OutputStream o=getContentResolver().openOutputStream(uri,"wt")){WebRoom.copy(in,o,size);}
                Receipts.remember(this,uri,name(this,uri),size);
            };
            session.event("READY");msg(t("اختار ملفًا على الشاشة واضغط إرسال","Choose a file on TV and press Send"));
        }
    }
    private void wake(){
        SharedPreferences pref=getSharedPreferences("webtv",0);
        EditText input=new EditText(this);input.setHint("AA:BB:CC:DD:EE:FF");input.setText(pref.getString("mac",""));
        new IconButton.Dialog(this).setTitle("Wake on LAN • MAC").setView(input).setPositiveButton(t("إيقاظ","Wake"),(d,w)->{
            String mac=input.getText().toString().replace(":","").replace("-","").trim();
            if(!mac.matches("[a-fA-F0-9]{12}")){msg(t("عنوان MAC غير صحيح","Invalid MAC address"));return;}
            pref.edit().putString("mac",mac).apply();
            new Thread(()->{try(DatagramSocket sock=new DatagramSocket()){
                byte[] data=new byte[102];Arrays.fill(data,0,6,(byte)255);
                for(int i=6;i<102;i++){int j=(i%6)*2;data[i]=(byte)Integer.parseInt(mac.substring(j,j+2),16);}
                sock.setBroadcast(true);
                sock.send(new DatagramPacket(data,data.length,InetAddress.getByName("255.255.255.255"),9));
                msg(t("أُرسل طلب الإيقاظ","Wake request sent"));
            }catch(Exception e){msg(t("تعذر إرسال الطلب","Wake failed"));}}).start();
        }).show();
    }
}
