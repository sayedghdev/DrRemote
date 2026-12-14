package net.darremote.mobile;

import android.app.*;
import android.content.*;
import android.media.projection.*;
import android.net.*;
import android.net.nsd.*;
import android.os.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import net.darremote.*;

public class Main extends Common {
    volatile String host;
    volatile String code;
    String mode = "IDLE";
    String ticket = "";
    String transferName = "";
    String pendingTicket = "";
    String waiting = "";
    TextView transferState;
    Button sendButton;
    Button receiveButton;
    boolean checking;
    volatile boolean visible;
    boolean batchAllowed;
    final Handler timer = new Handler(Looper.getMainLooper());
    final ExecutorService watcher = Executors.newSingleThreadExecutor();
    final Runnable poll = new Runnable(){
        
        public void run() {
            BannerSlot.update(Main.this);
            updateActions();refreshCast();
            checkState();
            if (visible) timer.postDelayed(this, 2000);
        }
    };
    String pendingFile = "";
    String renderer = "";
    BannerSlot banner;
    SharedPreferences prefs;
    NsdManager nsd;
    NsdManager.DiscoveryListener discovery;
    final ExecutorService commands = Executors.newSingleThreadExecutor();
    final ExecutorService files = Executors.newSingleThreadExecutor();
    final ArrayDeque<NsdServiceInfo> queue = new ArrayDeque<>();
    boolean resolving;
    boolean enrolling;
    boolean searching;
    TextView castStatus;
    Button stopCast;
    android.app.ProgressDialog dlnaProgress;
    int dlnaGeneration;
    Future<?> dlnaJob;
    final ExecutorService renderers=Executors.newCachedThreadPool();
    String pendingNumber;
    final Set<String> seen = new HashSet<>();
    final ExecutorService searches = Executors.newSingleThreadExecutor();
    LinearLayout found;
    
    private final TvPower tvPower=new TvPower(this);
    public void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("remote", 0);
        host = prefs.getString("host", "");
        code = prefs.getString("code", "");
        if(!code.matches("[A-F0-9]{64}-[A-F0-9]{64}")){host="";code="";}
        if(b!=null&&temporaryCode!=null){host=temporaryHost;code=temporaryCode;}
        if (b != null) {
            pendingFile = b.getString("file", "");
            pendingTicket = b.getString("ticket", "");
            renderer = b.getString("renderer", "");
        }
        screen("Dr Remote");
        msg(host.isEmpty()?net.darremote.Lang.t("اختار الشاشة للاتصال","Choose a TV to connect"):host);
        LinearLayout navigation=row();
        String[] entries={net.darremote.Lang.t("الريموت","Remote"),net.darremote.Lang.t("الملفات","Files"),net.darremote.Lang.t("البث","Cast"),net.darremote.Lang.t("الاتصال","Connect")};
        for(int i=0;i<entries.length;i++){
            final int index=i;
            tabs[i]=button(navigation,entries[i],()->showPanel(index));
            tabs[i].setMaxLines(1);
            tabs[i].setPadding(dp(1),0,dp(1),0);
            ((IconButton)tabs[i]).preferred(14);
            LinearLayout.LayoutParams tabLp=(LinearLayout.LayoutParams)tabs[i].getLayoutParams();
            android.text.TextPaint measure=new android.text.TextPaint(tabs[i].getPaint());
            measure.setTextSize(dp(14));
            tabLp.weight=android.text.Layout.getDesiredWidth(tabs[i].getText(),measure)+dp(13);
            tabLp.setMargins(dp(2),dp(4),dp(2),dp(4));
            panels[i]=new LinearLayout(this);
            panels[i].setOrientation(LinearLayout.VERTICAL);
            panels[i].setPadding(0,dp(12),0,0);
            body.addView(panels[i],-1,-2);
        }
        page=panels[3];
        label(net.darremote.Lang.t("شاشاتي","My TVs"),23);
        style(button(page,net.darremote.Lang.t("مسح كود QR","Scan QR code"),this::scan),ICE);
        LinearLayout top=row();
        button(top,Lang.t("بحث عن شاشات","Find TVs"),this::discover);
        button(top,Lang.t("اتصال يدوي","Manual connection"),this::manualConnection);
        found=new LinearLayout(this);found.setOrientation(1);page.addView(found);
        button(page,"Samsung Tizen  /  LG webOS",()->startActivity(new Intent(this,DirectTv.class)));
        button(page,Lang.t("إعدادات الاتصال","Connection settings"),this::connectionSettings);
        BannerSlot.attach(this,page);
        page=panels[0];
        LinearLayout power=row();
        wakeButton=button(power,net.darremote.Lang.t("تشغيل","Wake"),this::wake);
        offButton=button(power,Lang.t("الطاقة","Power"),tvPower::powerOptions);


        offButton.setTextSize(14);
        powerStatus=label("",13);powerStatus.setGravity(17);
        bootInfo=label("",12);bootInfo.setGravity(17);bootInfo.setVisibility(8);
        renderPower(PowerState.CHECKING);
        power=row();
        button(power,net.darremote.Lang.t("الرئيسية","Home"),()->press("HOME"));
        Button menuKey=button(power,Lang.t("القائمة","Menu"),tvPower::menu);
        menuKey.setOnLongClickListener(v->{tvPower.options();return true;});
        menuKey.setContentDescription(Lang.t("القائمة، اضغط مطولًا لإعدادات التلفزيون","Menu, hold for TV settings"));
        button(power,net.darremote.Lang.t("رجوع","Back"),()->press("BACK"));
        LinearLayout extras=row();
        button(extras,Lang.t("المصدر","Source"),tvPower::inputs);
        button(extras,Lang.t("عرض شاشة التلفزيون","View TV screen"),this::viewTv);
        drawPad();
        LinearLayout volume=row();
        volume.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_LTR);
        button(volume,net.darremote.Lang.t("صوت −","Vol −"),()->press("VOL-"));
        button(volume,net.darremote.Lang.t("كتم","Mute"),()->press("MUTE"));
        button(volume,net.darremote.Lang.t("صوت +","Vol +"),()->press("VOL+"));
        button(page,net.darremote.Lang.t("لوحة المفاتيح","Keyboard"),()->ask(net.darremote.Lang.t("اكتب النص","Enter text"),"",v->request("TEXT",v)));
        page=panels[1];
        LinearLayout filesPane=card();
        page=filesPane;
        label(net.darremote.Lang.t("نقل الملفات","File transfer"),23);
        transferState=label(net.darremote.Lang.t("اختار إرسال أو استقبال ملفات","Choose send or receive"),15);
        transferState.setTextColor(LILAC);
        LinearLayout r=row();
        sendButton=button(r,net.darremote.Lang.t("إرسال ملفات","Send files"),()->begin("RECEIVE"));
        style(sendButton,ICE);
        receiveButton=button(r,net.darremote.Lang.t("استقبال ملفات","Receive files"),()->begin("SEND"));
        page.addView(new ProgressPanel(this,TransferMeter.phone));
        resumeFiles=button(page,net.darremote.Lang.t("استئناف","Resume"),()->{
            if(FileJob.running)FileJob.paused=true;else FileJob.resume(this);
            updateActions();
        });
        cancelFiles=button(page,net.darremote.Lang.t("إلغاء النقل","Cancel transfer"),()->new net.darremote.IconButton.Dialog(this).setTitle(net.darremote.Lang.t("حذف الجزء المنقول؟","Delete partial file?"))
            .setNegativeButton(net.darremote.Lang.t("رجوع","Back"),null).setPositiveButton(net.darremote.Lang.t("إلغاء النقل","Cancel transfer"),(d,w)->{FileJob.cancel(this);updateActions();}).show());
        updateActions();
        button(page,net.darremote.Lang.t("الملفات المستلمة","Received files"),()->Receipts.show(this));
        page=panels[2];
        page=card();
        label(net.darremote.Lang.t("البث على الشاشة","Cast to TV"),23);

        if(!Cast.running)CastVolume.restore(this);
        castStatus=label(Cast.status,14);
        stopCast=button(page,Lang.t("إيقاف البث","Stop casting"),()->{
            Cast.status=Lang.t("تم إيقاف البث","Casting stopped");
            stopService(new Intent(this,Cast.class));msg(Cast.status);
        });
        style(stopCast,0xff8c344b);
        refreshCast();
        style(button(page,Lang.t("مشاركة شاشة الموبايل","Mirror phone screen"),()->whenReady(()->capture(""))),ICE);
        button(page,Lang.t("تشغيل فيديو أو صوت","Play video or audio"),()->whenReady(()->{
            if(!connected())return;
            renderer="";
            Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"video/*","audio/*"}).addCategory(Intent.CATEGORY_OPENABLE);
            try{startActivityForResult(intent,4);}catch(Exception e){fail(e);}
        }));
        button(page,Lang.t("خيارات البث","Cast options"),this::castOptions);
        showPanel(b==null?(host.isEmpty()?3:FileJob.id(this).isEmpty()?0:1):b.getInt("panel",0));
        if (b==null) offerNotificationsOnLaunch();
        if (host.isEmpty()) discover();
    }
    private void refreshCast(){
        if(castStatus==null||stopCast==null)return;
        castStatus.setText(Cast.status);
        castStatus.setVisibility(Cast.status.isEmpty()?8:0);
        stopCast.setVisibility(Cast.running?0:8);
    }
    private void castOptions(){
        boolean quiet=prefs.getBoolean("quietCast",true);
        String mute=Lang.t("كتم الموبايل أثناء المشاركة","Mute phone while mirroring")
            +(quiet?Lang.t(" · مفعّل"," · On"):Lang.t(" · متوقف"," · Off"));
        new IconButton.Dialog(this).setTitle(Lang.t("خيارات البث","Cast options"))
            .setItems(new String[]{Lang.t("البث عبر DLNA","Cast via DLNA"),mute,Lang.t("إشعارات البث","Cast notifications")},(dialog,index)->{
                if(index==0){
                    new IconButton.Dialog(this).setTitle("DLNA").setItems(new String[]{
                        Lang.t("مشاركة شاشة الموبايل","Mirror phone screen"),Lang.t("تشغيل فيديو أو صوت","Play video or audio")},
                        (d,which)->whenReady(()->dlna(which==0))).setNegativeButton(Lang.t("رجوع","Back"),(d,w)->castOptions()).show();
                }else if(index==1){
                    prefs.edit().putBoolean("quietCast",!quiet).apply();
                    if(quiet)CastVolume.restore(this);
                    castOptions();
                }else if(canAskForNotice()&&shouldShowRequestPermissionRationale(android.Manifest.permission.POST_NOTIFICATIONS))askForNotice();
                else openNoticeSettings();
            }).setNegativeButton(Lang.t("إغلاق","Close"),null).show();
    }
    void manualConnection(){
        new IconButton.Dialog(this).setTitle(Lang.t("اتصال يدوي","Manual connection"))
            .setItems(new String[]{Lang.t("رقم الشاشة","TV number"),Lang.t("عنوان IP","IP address")},(dialog,i)->{
                if(i==0)byNumber();else ask(Lang.t("عنوان الشاشة","TV address"),host,this::pair);
            }).setNegativeButton(Lang.t("إلغاء","Cancel"),null).show();
    }
    void connectionSettings(){
        new IconButton.Dialog(this).setTitle(Lang.t("إعدادات الاتصال","Connection settings"))
            .setItems(new String[]{Lang.t("الشاشات المحفوظة","Saved TVs"),Lang.t("إعداد الإيقاظ (MAC)","Wake settings (MAC)"),
                Lang.t("ربط ريموت النظام للباور","Pair system remote for power"),Lang.t("دليل البداية","Quick start")},(dialog,i)->{
                switch(i){
                    case 0:savedScreens();break;
                    case 1:editMac(false);break;
                    case 2:tvPower.action(true);break;
                    case 3:Guide.help(this);break;
                }
            }).setNegativeButton(Lang.t("إغلاق","Close"),null).show();
    }
    void savedScreens(){
        Map<String,?> all=prefs.getAll();
        List<String> ids=new ArrayList<>(),names=new ArrayList<>(),addresses=new ArrayList<>();
        for(String k:all.keySet()){
            if(!k.matches("tv[.][0-9A-F]{64}"))continue;
            String id=k.substring(3),address=prefs.getString("ip."+id,"");
            if(address.isEmpty())for(String alias:all.keySet())
                if(alias.startsWith("addr.")&&all.get(k).equals(all.get(alias)))address=alias.substring(5);
            ids.add(id);addresses.add(address);
            names.add(prefs.getString("label."+id,"TV "+id.substring(0,6))+"  "+address);
        }
        AlertDialog.Builder b=new net.darremote.IconButton.Dialog(this).setTitle(Lang.t("الشاشات المحفوظة","Saved TVs"))
            .setNegativeButton(Lang.t("إغلاق","Close"),null);
        if(ids.isEmpty())b.setMessage(Lang.t("اختار السماح دائمًا على التلفزيون لحفظه هنا.","Choose Always allow on TV to save it here."));
        else b.setItems(names.toArray(new String[0]),(d,i)->{
            AlertDialog.Builder confirm=new net.darremote.IconButton.Dialog(this).setTitle(names.get(i))
              .setMessage(Lang.t("نسيان الشاشة يمسح الربط وعنوان الإيقاظ من الموبايل. لإلغاء الإذن على التلفزيون اختار الأجهزة المسموح لها هناك.","Forgetting removes pairing and wake details here. Revoke access under Allowed devices on your TV too."))
              .setNegativeButton(Lang.t("رجوع","Back"),null)
              .setNeutralButton(Lang.t("نسيان الشاشة","Forget TV"),(v,w)->forget(ids.get(i)));
            if(!addresses.get(i).isEmpty())confirm.setPositiveButton(Lang.t("اتصال","Connect"),(v,w)->pair(addresses.get(i),ids.get(i)));
            confirm.show();
        });
        b.show();
    }
    void forget(String id){
        if(enrolling||FileJob.running||Cast.running){msg(Lang.t("أنهِ الاتصال أو النقل أو البث الجاري أولًا","Finish pairing, transfer or casting first"));return;}
        SharedPreferences.Editor edit=prefs.edit();
        for(Map.Entry<String,?> e:prefs.getAll().entrySet())
            if(e.getKey().startsWith("addr.")&&String.valueOf(e.getValue()).startsWith(id+"-"))
                edit.remove(e.getKey()).remove("mac."+e.getKey().substring(5));
        for(String prefix:new String[]{"tv.","ip.","label.","power.v3.","mac.tv."})edit.remove(prefix+id);
        if(id.equals(prefs.getString("lastWake","")))edit.remove("lastWake");
        if(prefs.getString("code","").startsWith(id+"-"))edit.remove("code").remove("host");
        if(code.startsWith(id+"-")){
            if(mouse!=null)mouse.stop();
            host="";code="";temporaryCode=null;temporaryHost=null;
            renderPower(PowerState.UNKNOWN);
        }
        edit.apply();
        msg(Lang.t("تم نسيان الشاشة على الموبايل","TV forgotten on this phone"));
    }
    final Button[] tabs=new Button[4];
    final LinearLayout[] panels=new LinearLayout[4];
    volatile int selectedPanel;
    void showPanel(int index){
        if(index!=0&&mouse!=null)mouse.stop();
        selectedPanel=index;
        if(index!=0)tvPower.navigation.stop();
        for(int i=0;i<tabs.length;i++){
            panels[i].setVisibility(i==index?android.view.View.VISIBLE:android.view.View.GONE);
            style(tabs[i],i==index?LILAC:PANEL);
        }
        BannerSlot.update(Main.this);
        scroll.scrollTo(0,0);
    }
    TrackPad mouse;
    void drawPad(){
        int space=Math.max(218,Math.min(290,getResources().getConfiguration().screenWidthDp-48));
        FrameLayout pad=new ArrowPad(this);
        pad.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_LTR);
        android.graphics.drawable.GradientDrawable ring=new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,new int[]{0xff414875,0xff202944,0xff161e37});
        ring.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        ring.setStroke(dp(2),0xff536285);
        pad.setBackground(ring);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(space),dp(space));
        lp.gravity=17;lp.setMargins(0,dp(10),0,dp(3));page.addView(pad,lp);
        mouse=new TrackPad(this,pad,space);
        int n=space/4,mid=(space-n)/2;
        padKey(pad,"▲","UP",mid,4,n);
        padKey(pad,"◀","LEFT",4,mid,n);
        padKey(pad,"▶","RIGHT",space-n-4,mid,n);
        padKey(pad,"▼","DOWN",mid,space-n-4,n);
        int center=space*38/100;
        padKey(pad,"OK","OK",(space-center)/2,(space-center)/2,center);
    }
    void padKey(FrameLayout pad,String label,String key,int x,int y,int size){
        Button b=new Button(this);b.setText(label);b.setContentDescription(key);b.setTag(key);
        b.setTextSize(key.equals("OK")?24:21);
        style(b,key.equals("OK")?ICE:0x00000000,100);
        b.setOnClickListener(v->{v.performHapticFeedback(1);press(key);});
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(size),dp(size));
        lp.leftMargin=dp(x);lp.topMargin=dp(y);pad.addView(b,lp);
    }


    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("panel",selectedPanel);
        b.putString("file", pendingFile);
        b.putString("ticket", pendingTicket);
        b.putString("renderer", renderer);
    }
    
    interface Answer {
        
        void take(String s);
    }
    
    void ask(String title, String value, Answer a) {
        EditText e = new EditText(this);
        e.setSingleLine();
        e.setText(value);
        new net.darremote.IconButton.Dialog(this).setTitle(title).setView(e).setNegativeButton(net.darremote.Lang.t("إلغاء","Cancel"), null).setPositiveButton(net.darremote.Lang.t("موافق","OK"), (d,w)->a.take(e.getText().toString().trim())).show();
    }
    
    void byNumber() {
        EditText field = new EditText(this);
        field.setSingleLine(); field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(5)});
        new net.darremote.IconButton.Dialog(this).setTitle(net.darremote.Lang.t("رقم الشاشة","TV number")).setMessage(net.darremote.Lang.t("هتلاقيه في وضع شاشة على التلفزيون","Shown on the TV in TV mode"))
            .setView(field).setNegativeButton(net.darremote.Lang.t("إلغاء","Cancel"),null).setPositiveButton(net.darremote.Lang.t("اتصال","Connect"),(d,w)->{
                try { findNumber(field.getText().toString().trim(),true); }
                catch (Exception e) { fail(e); }
            }).show();
    }

    void findNumber(String number, boolean retryDiscovery) throws IOException {
        List<String> known = new ArrayList<>(seen);
        if (!host.isEmpty() && !code.isEmpty()) known.add(host);
        List<String> matches = Pairing.matching(number,known);
        if (matches.size() == 1) {
            pair(matches.get(0));
        } else if (matches.size() > 1) {
            String[] options = matches.toArray(new String[0]);
            new net.darremote.IconButton.Dialog(this).setTitle(net.darremote.Lang.t("اختار عنوان الشبكة الظاهر على الشاشة","Choose the address shown on the TV"))
                .setItems(options,(dialog,index)->pair(options[index])).show();
        } else if (retryDiscovery) {
            pendingNumber = number;
            discover();
        } else {
            ask(net.darremote.Lang.t("اكتب عنوان IP الظاهر تحت رقم الشاشة","Enter the IP below the TV number"),"",this::pair);
        }
    }

    static String temporaryCode,temporaryHost;
    void scan(){
        if(checkSelfPermission(android.Manifest.permission.CAMERA)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.CAMERA},81);
        else startActivityForResult(new Intent(this,Scan.class),82);
    }
    void pair(String address){pair(address,null);}
    void pair(String address,String pin) {
        pendingNumber = null;
        if (enrolling || address.isEmpty()) return;
        enrolling = true;
        msg(net.darremote.Lang.t("جاري الاتصال بالشاشة…","Connecting to TV…"));
        commands.execute(()->{
            try {
                String existing=pin==null?prefs.getString("addr."+address,""):prefs.getString("tv."+pin,"");
                if(code!=null&&!code.isEmpty()&&(pin==null?address.equals(host):code.startsWith(pin+"-")))existing=code;
                boolean keep=!existing.equals(temporaryCode);
                if(!existing.isEmpty()){
                    try(Peer probe=new Peer(address,existing,"PING","")){probe.ok();probe.in.readUTF();}
                    catch(Peer.Denied revoked){existing="";}
                    catch(javax.net.ssl.SSLException changed){if(pin!=null)throw changed;existing="";}
                }
                if(existing.isEmpty()){
                    String grant=Peer.enroll(address,pin,digits->msg(net.darremote.Lang.t("طابق الرقم  ","Match code  ")+digits+net.darremote.Lang.t("  واختر السماح على الشاشة","  and allow on TV")));
                    existing=grant.substring(1);keep=grant.startsWith("P");
                }
                final String saved=existing;
                final boolean permanent=keep;
                try (Peer peer = new Peer(address,saved,"PING","")) {
                    peer.ok();
                    String model = peer.in.readUTF();
                    runOnUiThread(()->{
                        if (isDestroyed()) return;
                        host = address; code = saved;renderPower(PowerState.CHECKING);
                        showPanel(FileJob.id(this).isEmpty()?0:1);
                        SharedPreferences.Editor edit=prefs.edit();
                        temporaryCode=permanent?null:saved;temporaryHost=permanent?null:address;
                        String pinId=saved.substring(0,64);
                        String oldMac=prefs.getString("mac."+address,prefs.getString("mac.tv.default",""));
                        if(!oldMac.isEmpty()&&!prefs.contains("mac.tv."+pinId))edit.putString("mac.tv."+pinId,oldMac).remove("mac.tv.default");
                        edit.putString("lastWake",pinId);
                        if(permanent)edit.putString("label."+pinId,model).putString("ip."+pinId,address).putString("host",host).putString("code",code).putString("addr."+address,saved).putString("tv."+saved.substring(0,64),saved);
                        else edit.remove("host").remove("code").remove("addr."+address).remove("tv."+saved.substring(0,64));
                        edit.apply();
                        msg(net.darremote.Lang.t("متصل • ","Connected • ") + model);
                        checkState();
                    });
                }
            } catch (Exception e) { fail(e); }
            finally { runOnUiThread(()->enrolling=false); }
        });
    }

    void addScreen(String address,String model) {
        if (isDestroyed() || !seen.add(address)) return;
        Button entry = new IconButton(this);
        style(entry,SOFT);
        entry.setText(model + "  ·  " + address);
        entry.setOnClickListener(v -> pair(address));
        found.addView(entry);
        if (!enrolling) msg(net.darremote.Lang.t("اختار الشاشة من القائمة","Choose a TV from the list"));
    }

    void discover() {
        if (searching) return;
        searching = true;
        if (!enrolling) msg(net.darremote.Lang.t("جاري البحث عن الشاشات…","Looking for TVs…"));
        searches.execute(()->{
            try { Lan.search(this,(address,model)->runOnUiThread(()->addScreen(address,model))); }
            catch (Exception ignored) { }
            runOnUiThread(()->{
                searching=false;
                String pending = pendingNumber;
                pendingNumber = null;
                if (pending != null && visible && !isDestroyed()) {
                    try { findNumber(pending,false); } catch (IOException error) { fail(error); }
                    return;
                }
                if (!isDestroyed() && !enrolling && seen.isEmpty())
                    msg(net.darremote.Lang.t("مفيش شاشة ظهرت. افتح وضع شاشة على التلفزيون واختار اتصال يدوي ثم رقم الشاشة","No TVs found. Open TV mode on your TV, then choose Manual connection then TV number."));
            });
        });
        if (discovery != null) return;
        nsd = getSystemService(NsdManager.class);
        discovery = new NsdManager.DiscoveryListener(){
            
            public void onDiscoveryStarted(String t) {

            }
            
            public void onDiscoveryStopped(String t) {
            }
            
            public void onStopDiscoveryFailed(String t, int e) {
            }
            
            public void onStartDiscoveryFailed(String t, int e) {
                discovery = null;

            }
            
            public void onServiceLost(NsdServiceInfo i) {
            }
            
            public void onServiceFound(NsdServiceInfo i) {
                runOnUiThread(()->{
                    queue.add(i);
                    resolve();
                });
            }
        };
        try { nsd.discoverServices(TYPE, 1, discovery); } catch (RuntimeException ignored) { discovery=null; }
    }
    
    void resolve() {
        if (resolving || queue.isEmpty() || isDestroyed()) return;
        resolving = true;
        nsd.resolveService(queue.remove(), new NsdManager.ResolveListener(){
            
            public void onResolveFailed(NsdServiceInfo i, int e) {
                runOnUiThread(()->{
                    resolving = false;
                    resolve();
                });
            }
            
            public void onServiceResolved(NsdServiceInfo i) {
                runOnUiThread(()->{
                    if (i.getHost()!=null) addScreen(i.getHost().getHostAddress(),i.getServiceName());
                    resolving = false;
                    resolve();
                });
            }
        });
    }
    
    void press(String k) {
        if(!tvPower.navigation.press(k))request(k, "");
    }
    
    void request(String k, String v) {
        if (!connected()) return;
        commands.execute(()->{
            try (final Peer p = new Peer(host, code, k, v);) {
                p.ok();
                msg(net.darremote.Lang.t("متصل • ","Connected • ") + host);
            } catch (Exception e) {
                fail(e);
            }
        });
    }
    
    void fail(Exception e) {
        msg(net.darremote.Lang.t("تعذّر التنفيذ • ","Could not complete • ") + (e.getMessage() == null ? e.toString() : e.getMessage()));
    }
    
    void pick(int id) {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, id == 1 && batchAllowed).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE), id);
        } catch (Exception e) {
            fail(e);
        }
    }
    
    protected void onResume() {
        super.onResume();
        visible = true;
        BannerSlot.resume(this);
        renderPower(host.isEmpty()?PowerState.UNKNOWN:PowerState.CHECKING);
        timer.post(poll);
    }
    
    void prepareViewer(){mouse.stop();}
    boolean pairedNavigation(){return tvPower.navigation.paired();}
    void navigateTouch(String key,int count){
        if(!tvPower.navigation.direction(key,count))request(key,"");
    }
    private TvViewer viewer;
    private void viewTv(){
        if(!connected())return;
        if(viewer!=null)viewer.close();
        viewer=new TvViewer(this);viewer.show();
    }
    protected void onPause() {
        if(viewer!=null){viewer.close();viewer=null;}
        if(mouse!=null)mouse.stop();
        visible = false;
        waking=false;wakeId++;
        tvPower.navigation.stop();
        BannerSlot.pause(this);
        timer.removeCallbacks(poll);
        super.onPause();
    }
    
    void begin(String direction) {
        if (host.isEmpty()) {
            msg(net.darremote.Lang.t("اقترن بالشاشة الأول","Pair your TV first"));
            return;
        }
        waiting = direction;
        if (mode.equals(direction)) {
            choose();
            return;
        }
        transferState.setText(direction.equals("SEND") ? net.darremote.Lang.t("مستني الشاشة • اختار إرسال ملفات هناك","Waiting • Select Send files on TV") : net.darremote.Lang.t("مستني الشاشة • اختار استقبال ملفات هناك","Waiting • Select Receive files on TV"));
        checkState();
    }
    
    void choose() {
        waiting = "";
        pendingTicket = ticket;
        if (mode.equals("RECEIVE")) pick(1); else if (mode.equals("SEND")) {
            pendingFile = transferName;
            if(Build.VERSION.SDK_INT>=29){
                transferFiles(2,new Intent(),null);
                return;
            }
            try {
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, pendingFile), 2);
            } catch (Exception e) {
                fail(e);
            }
        }
    }
    
    Button wakeButton,offButton;
    TextView powerStatus,bootInfo;
    volatile boolean waking;
    private volatile int wakeId;
    private volatile boolean receiverReached;
    boolean wakePending(int ticket,String address,String identity){
        return ticket==wakeId&&visible&&waking&&address.equals(host)&&identity.equals(code);
    }
    private void updateBoot(String identity,int boots,long uptime){
        if(bootInfo==null||identity.length()<64||uptime<0){if(bootInfo!=null)bootInfo.setVisibility(8);return;}
        String key="boot."+identity.substring(0,64);
        int old=prefs.getInt(key,-1);
        long previous=prefs.getLong(key+".up",-1);
        boolean restarted=boots>=0&&old>=0?boots!=old:uptime<previous;
        if(restarted||previous<0||uptime-previous>30000||old!=boots)
            prefs.edit().putInt(key,boots).putLong(key+".up",uptime).apply();
        if(restarted)new IconButton.Dialog(this).setTitle(Lang.t("التلفزيون أعاد التشغيل","TV reboot detected"))
            .setMessage(Lang.t("النظام بدأ من جديد من آخر اتصال. راجع التشغيل السريع والإيقاظ بالواي فاي في إعدادات الشاشة.","The TV rebooted since the previous connection. Check quick start and wireless wake settings."))
            .setPositiveButton("OK",null).show();
        long minutes=uptime/60000;
        bootInfo.setText(Lang.t("من آخر إقلاع  ","Since boot  ")+String.format(java.util.Locale.US,"%d:%02d:%02d",minutes/60,minutes%60,(uptime/1000)%60));
        bootInfo.setVisibility(0);
    }
    PowerState powerState=PowerState.CHECKING;
    void renderPower(PowerState next){
        powerState=next;
        boolean configured=macValue().matches("(?i)[A-F0-9]{12}");
        if(next==PowerState.ON&&waking){
            waking=false;wakeId++;
            msg(Lang.t("الشاشة شغالة الآن","TV is now on"));
        }
        if(bootInfo!=null&&next!=PowerState.ON&&next!=PowerState.STANDBY)bootInfo.setVisibility(8);
        boolean wake=!waking&&next.mayWake(configured||hasWakePeer()||tvPower.wakePin()!=null),off=next.mayShutDown();
        wakeButton.setEnabled(wake);offButton.setEnabled(off);
        wakeButton.setText(waking?Lang.t("جارٍ الإيقاظ…","Waking…"):next==PowerState.UNKNOWN?Lang.t("محاولة الإيقاظ","Try wake"):net.darremote.Lang.t("تشغيل","Wake"));
        style(wakeButton,wake&&next!=PowerState.LEGACY?ICE:SOFT);
        style(offButton,off?0xff8c344b:SOFT);
        wakeButton.setAlpha(wake?1f:.38f);offButton.setAlpha(off?1f:.38f);
        powerStatus.setTextColor(next==PowerState.ON?ICE:0xffc4cde4);
        switch(next){
            case ON:powerStatus.setText(net.darremote.Lang.t("الشاشة شغّالة","TV is on"));break;
            case CHECKING:powerStatus.setText(net.darremote.Lang.t("جارٍ التحقق من حالة الشاشة","Checking TV power"));break;
            case STANDBY:powerStatus.setText(configured||hasWakePeer()?net.darremote.Lang.t("الشاشة في وضع الاستعداد","TV in standby"):net.darremote.Lang.t("الاستعداد · أضف MAC من إعدادات الاتصال للإيقاظ","Standby · Add a MAC in Connection settings to wake"));break;
            case LEGACY:
                wakeButton.setEnabled(false);wakeButton.setAlpha(.38f);
                powerStatus.setText(net.darremote.Lang.t("متصل · حدّث تطبيق الشاشة لمعرفة حالة الطاقة","Connected · Update the TV app for power status"));break;
            default:powerStatus.setText(configured||hasWakePeer()?net.darremote.Lang.t("حالة الشاشة غير معروفة","TV status unknown"):net.darremote.Lang.t("حالة الشاشة غير معروفة · أضف MAC من إعدادات الاتصال للإيقاظ","Status unknown · Add a MAC in Connection settings to wake"));
        }
    }
    private void updateLink(boolean online,String address){
        String text=status.getText().toString();
        String prefix=Lang.t("متصل • ","Connected • ");
        String lost=Lang.t("الشاشة غير متصلة • ","TV offline • ");
        if(text.equals(address)||text.startsWith(prefix)||text.startsWith(lost)||text.isEmpty()){
            status.setText((online?prefix:lost)+address);
        }
    }
    void checkState() {
        if (checking || host.isEmpty() || enrolling) return;
        checking = true;
        String address = host;
        String secret = code;
        watcher.execute(()->{
            try (final Peer p = new Peer(address, secret, "STATE", FileJob.id(this));) {
                p.socket.setSoTimeout(3000);p.ok();
                String m = p.in.readUTF();
                String id = p.in.readUTF();
                String n = p.in.readUTF();
                boolean batch = p.in.readBoolean();String signal=p.in.readUTF();
                int powerByte;
                try{powerByte=p.in.read();}catch(IOException legacy){powerByte=-1;}
                final PowerState state=PowerState.fromWire(powerByte);
                int count=-1;long elapsed=-1;
                if(powerByte>=0)try{count=p.in.readInt();elapsed=p.in.readLong();}catch(IOException olderTv){}
                final int boots=count;final long uptime=elapsed;
                runOnUiThread(()->{
                    checking = false;
                    if (!visible || !address.equals(host) || !secret.equals(code)) return;
                    updateLink(true,address);
                    renderPower(state);
                    updateBoot(secret,boots,uptime);
                    if(selectedPanel==0&&state==PowerState.ON)tvPower.navigation.warm();
                    else tvPower.navigation.stop();
                    FileJob.requested(this,signal);updateActions();batchAllowed = batch;
                    mode = m;
                    ticket = id;
                    transferName = n;
                    sendButton.setText(m.equals("RECEIVE") ? net.darremote.Lang.t("إرسال ملفات  ●","Send files  ●") : net.darremote.Lang.t("إرسال ملفات","Send files"));
                    receiveButton.setText(m.equals("SEND") ? net.darremote.Lang.t("استقبال ملفات  ●","Receive files  ●") : net.darremote.Lang.t("استقبال ملفات","Receive files"));
                    transferState.setText(m.equals("SEND") ? net.darremote.Lang.t("الشاشة بتعرض ملف • ","TV offers • ") + n : m.equals("RECEIVE") ? net.darremote.Lang.t("الشاشة جاهزة • اضغط إرسال ملفات","TV ready • Tap Send files") : m.equals("BUSY") ? net.darremote.Lang.t("جاري نقل الملف…","Transferring…") : waiting.equals("SEND") ? net.darremote.Lang.t("مستني اختيار إرسال ملفات على الشاشة","Waiting for Send files on TV") : waiting.equals("RECEIVE") ? net.darremote.Lang.t("مستني اختيار استقبال ملفات على الشاشة","Waiting for Receive files on TV") : net.darremote.Lang.t("اختار إرسال أو استقبال ملفات","Choose send or receive"));
                    if (waiting.equals(m)) choose();
                });
            } catch (Exception e) {
                runOnUiThread(()->{
                    checking = false;
                    if(!address.equals(host)||!secret.equals(code))return;
                    tvPower.navigation.stop();
                    updateLink(false,address);
                    renderPower(PowerState.UNKNOWN);
                    mode = "IDLE";
                    if(e instanceof Peer.Denied&&secret.equals(code)){msg(e.getMessage());showPanel(3);code="";host="";prefs.edit().remove("host").remove("code").apply();}
                      if (visible) transferState.setText(net.darremote.Lang.t("الشاشة غير متصلة","TV offline"));
                });
            }
        });
    }
    
    boolean connected() {
        if (!host.isEmpty() && !code.isEmpty()) return true;
        if (!enrolling) msg(net.darremote.Lang.t("اختار الشاشة أو اضغط رقم الشاشة عشان تتصل","Select a TV or tap TV number"));
        return false;
    }

    private boolean canAskForNotice(){
        return Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0;
    }
    private boolean noticesEnabled(){
        NotificationManager nm=getSystemService(NotificationManager.class);
        NotificationChannel channel=nm.getNotificationChannel("cast");
        return nm.areNotificationsEnabled() && (channel==null || channel.getImportance()!=NotificationManager.IMPORTANCE_NONE);
    }
    private void askForNotice(){
        requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},83);
    }
    private void offerNotificationsOnLaunch(){
        if(noticesEnabled() || prefs.getBoolean("noticeLaunchOffered",false))return;
        prefs.edit().putBoolean("noticeLaunchOffered",true).apply();
        if(canAskForNotice())askForNotice();
        else offerNoticeSettings();
    }
    private void offerNoticeSettings(){
        new net.darremote.IconButton.Dialog(this).setTitle(net.darremote.Lang.t("تفعيل إشعارات البث","Enable cast notifications"))
            .setMessage(net.darremote.Lang.t("عشان تعرف مدة البث وتوقفه من الستارة، فعّل إشعارات Dr Remote.","Enable Dr Remote notifications to see elapsed time and stop casting from the notification shade."))
            .setPositiveButton(net.darremote.Lang.t("فتح الإعدادات","Open settings"),(d,w)->openNoticeSettings())
            .setNegativeButton(net.darremote.Lang.t("لاحقًا","Later"),null).show();
    }
    private void openNoticeSettings(){
            NotificationManager nm=getSystemService(NotificationManager.class);
            Intent settings=new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName());
            if(nm.areNotificationsEnabled() && nm.getNotificationChannel("cast")!=null)
                settings.setAction(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID,"cast");
            try{startActivityForResult(settings,84);}catch(ActivityNotFoundException ex){
                pendingCast=null;
                msg(net.darremote.Lang.t("افتح إعدادات الهاتف ثم التطبيقات ثم Dr Remote ثم الإشعارات","Open Settings → Apps → Dr Remote → Notifications"));
            }
    }

    private void requestCastNotice(Runnable next){
        if(noticesEnabled() || prefs.getBoolean("noticeCastOffered",false)){
            next.run();
            return;
        }
        prefs.edit().putBoolean("noticeCastOffered",true).apply();
        boolean retry=canAskForNotice() && shouldShowRequestPermissionRationale(android.Manifest.permission.POST_NOTIFICATIONS);
        new net.darremote.IconButton.Dialog(this).setTitle(net.darremote.Lang.t("تفعيل إشعارات البث","Enable cast notifications"))
            .setMessage(net.darremote.Lang.t("تحب تفعّل الإشعارات عشان تقدر توقف البث من الستارة؟","Enable notifications to stop casting from the notification shade?"))
            .setPositiveButton(retry?net.darremote.Lang.t("طلب السماح","Ask for permission"):net.darremote.Lang.t("فتح الإعدادات","Open settings"),(d,w)->{
                pendingCast=next;
                if(retry)askForNotice();
                else openNoticeSettings();
            }).setNegativeButton(net.darremote.Lang.t("البث بدون إشعار","Cast without notification"),(d,w)->next.run()).show();
    }
    private Runnable pendingCast;
    void whenReady(Runnable requested){
        Runnable next=()->requestCastNotice(requested);
        if(!Cast.running){next.run();return;}
        new net.darremote.IconButton.Dialog(this).setMessage(net.darremote.Lang.t("توقف البث الحالي وتبدأ البث الجديد؟","Stop the current cast and start a new one?"))
            .setNegativeButton(net.darremote.Lang.t("إلغاء","Cancel"),null).setPositiveButton(net.darremote.Lang.t("تبديل البث","Switch cast"),(d,w)->{
                stopService(new Intent(this,Cast.class));
                waitForStop(next,android.os.SystemClock.elapsedRealtime()+4000);
            }).show();
    }
    void waitForStop(Runnable next,long until){
        if(isDestroyed()||!visible)return;
        if(!Cast.running){next.run();return;}
        if(android.os.SystemClock.elapsedRealtime()>=until){msg(net.darremote.Lang.t("البث السابق لسه بيقفل. جرّب تاني.","Still stopping. Try again."));return;}
        timer.postDelayed(()->waitForStop(next,until),100);
    }
    void capture(String target) {
        if (target.isEmpty() && !connected()) return;
        renderer = target;
        if(Build.VERSION.SDK_INT>=29 && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            new net.darremote.IconButton.Dialog(this).setTitle(net.darremote.Lang.t("مشاركة صوت الوسائط","Share media audio"))
                .setMessage(net.darremote.Lang.t("اسمح بصلاحية الصوت لبث صوت التطبيقات اللي تسمح بالمشاركة. تقدر تختار صورة فقط.","Allow audio capture for apps that permit sharing. You can also choose video only."))
                .setNegativeButton(net.darremote.Lang.t("صورة فقط","Video only"),(d,w)->projectionPrompt())
                .setPositiveButton(net.darremote.Lang.t("مشاركة الصوت","Share audio"),(d,w)->requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},30)).show();
        }else projectionPrompt();
    }
    void projectionPrompt(){startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(),3);}
    public void onRequestPermissionsResult(int req,String[] permissions,int[] results){
        super.onRequestPermissionsResult(req,permissions,results);
        if(req==83){
            Runnable next=pendingCast;
            pendingCast=null;
            if(next!=null)next.run();
            else if(results.length>0 && results[0]==0 && !noticesEnabled())offerNoticeSettings();
            return;
        }
        if(req==81){
            if(results.length>0&&results[0]==0)scan();else msg(net.darremote.Lang.t("استخدم رقم الشاشة أو اسمح بالكاميرا للمسح","Enter the TV number or allow camera access to scan."));
            return;
        }
        if(req==30){if(results.length==0||results[0]!=android.content.pm.PackageManager.PERMISSION_GRANTED)
            Toast.makeText(this,net.darremote.Lang.t("هيتم بث الصورة فقط","Casting video only"),Toast.LENGTH_SHORT).show();
            projectionPrompt();}
    }
    void cancelDlna(){
        dlnaGeneration++;
        if(dlnaJob!=null)dlnaJob.cancel(true);
        if(dlnaProgress!=null){dlnaProgress.dismiss();dlnaProgress=null;}
    }
    void dlna(boolean mirror) {
        cancelDlna();
        int generation=dlnaGeneration;
        dlnaProgress=new android.app.ProgressDialog(this);
        dlnaProgress.setMessage(net.darremote.Lang.t("جاري البحث عن مشغلات DLNA…","Looking for DLNA players…"));
        dlnaProgress.setCancelable(true);
        dlnaProgress.setOnCancelListener(d->cancelDlna());
        dlnaProgress.setButton(android.content.DialogInterface.BUTTON_NEGATIVE,net.darremote.Lang.t("إلغاء","Cancel"),(d,w)->cancelDlna());
        dlnaProgress.show();
        timer.postDelayed(()->{
            if(generation!=dlnaGeneration||dlnaProgress==null)return;
            cancelDlna();msg(net.darremote.Lang.t("انتهى وقت البحث عن DLNA. افتح مشغّل الشبكة على التلفزيون أو استخدم تطبيق الشاشة.","DLNA search timed out. Open the network player on your TV or use the TV app."));
        },12000);
        dlnaJob=renderers.submit(()->{
            try {
                Map<String, String> devices = Dlna.discover(this,host);
                runOnUiThread(()->{
                    if(isDestroyed()||generation!=dlnaGeneration)return;
                    cancelDlna();
                    if (devices.isEmpty()) {
                        msg(net.darremote.Lang.t("لم يظهر مشغّل DLNA على الشبكة","No DLNA players found"));
                        if(mirror && !host.isEmpty())new net.darremote.IconButton.Dialog(this)
                            .setMessage(net.darremote.Lang.t("مشغّل DLNA لم يظهر. تقدر تبث للشاشة المقترنة باستخدام Dr Remote.","No DLNA player appeared. Try casting to your paired TV with Dr Remote."))
                            .setPositiveButton(net.darremote.Lang.t("العرض على تطبيق الشاشة","Use TV app"),(d,w)->capture(""))
                            .setNegativeButton(net.darremote.Lang.t("إلغاء","Cancel"),null).show();
                        return;
                    }
                    String[] names = devices.keySet().toArray(new String[0]);
                    new net.darremote.IconButton.Dialog(this).setTitle(net.darremote.Lang.t("اختار مشغل DLNA","Choose a DLNA player")).setItems(names, (d,w)->{
                        renderer = devices.get(names[w]);
                        if (mirror) capture(renderer); else pick(4);
                    }).show();
                });
            } catch (Exception e) {
                runOnUiThread(()->{if(generation==dlnaGeneration){cancelDlna();fail(e);}});
            }
        });
    }
    
    protected void onActivityResult(int r, int c, Intent d) {
        super.onActivityResult(r, c, d);
        if(r==84){
            Runnable next=pendingCast;
            pendingCast=null;
            if(next!=null)next.run();
            return;
        }
        if(r==Receipts.BROWSE){if(c==RESULT_OK&&d!=null&&d.getData()!=null)Receipts.open(this,d.getData(),name(this,d.getData()));return;}
        if (c != RESULT_OK || d == null) return;
        if(r==82){
            try{
                if(d.getStringExtra("qr").startsWith("DRTV1:")){msg(Lang.t("ابدأ جلسة من Samsung / LG وامسح الكود من هناك","Start a Samsung / LG session and scan there"));return;}
                String[] values=d.getStringExtra("qr").split(":");
                if(!android.util.Patterns.IP_ADDRESS.matcher(values[1]).matches()||!InetAddress.getByName(values[1]).isSiteLocalAddress())throw new IOException();
                pair(values[1],values[2]);
            }catch(Exception e){msg(net.darremote.Lang.t("كود غير صالح لشاشة على الشبكة المحلية","Invalid local TV code"));}
            return;
        }
        if (r == 3 || r == 4) {
            Intent i = new Intent(this, Cast.class).putExtra("host", host).putExtra("code", code).putExtra("renderer", renderer);
            if (r == 3) i.putExtra("grant", d); else i.setData(d.getData()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startForegroundService(i);
            msg(net.darremote.Lang.t("بدء البث • تابع الحالة في الإشعار","Starting cast • Check the notification"));
            return;
        }
        Uri u = d.getData();
        transferFiles(r,d,u);
    }

    Button resumeFiles,cancelFiles;
    private void transferFiles(int r,Intent d,Uri u){
        try{FileJob.start(this,r,d,u);}catch(Exception e){fail(e);}
        updateActions();
    }
    void updateActions(){
        boolean active=!FileJob.id(this).isEmpty();
        resumeFiles.setVisibility(active?0:8);cancelFiles.setVisibility(active&&!FileJob.running?0:8);
        resumeFiles.setText(FileJob.running?(FileJob.paused?net.darremote.Lang.t("جارٍ الإيقاف","Stopping"):net.darremote.Lang.t("إيقاف مؤقت","Pause")):net.darremote.Lang.t("استئناف","Resume"));
        sendButton.setEnabled(!active);receiveButton.setEnabled(!active);
    }
        String macKey(){return "mac.tv."+(code.length()>=64?code.substring(0,64):prefs.getString("lastWake","default"));}
        String macValue(){return prefs.getString(macKey(),prefs.getString("mac."+host,"")).replace(":","").replace("-","");}
        private boolean hasWakePeer(){
            return host!=null&&!host.isEmpty()&&code!=null&&code.matches("[0-9A-F]{64}-[0-9A-F]{64}");
        }
        void wake(){
            String value=macValue();
            if(hasWakePeer()||value.matches("(?i)[A-F0-9]{12}")||tvPower.wakePin()!=null)sendWake(value);
            else editMac(true);
        }
        private void wakeReceiver(int ticket,String address,String identity){
            if(!visible||!waking||wakeId!=ticket||!address.equals(host)||!identity.equals(code))return;
            renderers.execute(()->{
                try(Peer peer=new Peer(address,identity,"WAKE1","")){
                    peer.socket.setSoTimeout(2500);
                    peer.ok();
                    runOnUiThread(()->{
                        if(wakeId==ticket&&waking&&visible&&address.equals(host)&&identity.equals(code)){
                            receiverReached=true;
                            msg(Lang.t("جارٍ التحقق من تشغيل الصورة…","Checking whether the display turned on…"));
                            checkState();
                        }
                    });
                }catch(Exception unavailable){/* Keep polling. An unreachable receiver is not proof of shutdown. */}
            });
        }
        void editMac(boolean wakeNow){
            ask(net.darremote.Lang.t("عنوان MAC لاتصال الشاشة الحالي","TV network MAC address"),macValue(),v->{
                String mac=v.trim().replace(":","").replace("-","").replace(" ","").toUpperCase(Locale.US);
                if(!mac.matches("[0-9A-F]{12}")||mac.equals("000000000000")||mac.equals("020000000000")||(Integer.parseInt(mac.substring(0,2),16)&1)!=0){
                    msg(net.darremote.Lang.t("أدخل عنوان MAC صحيحًا من 12 خانة","Enter a valid 12-digit MAC address"));return;
                }
                String key=macKey();
                prefs.edit().putString(key,mac).putString("lastWake",key.substring(7)).apply();
                msg(net.darremote.Lang.t("تم حفظ عنوان الإيقاظ","Wake address saved"));
                renderPower(powerState);if(wakeNow&&wakeButton.isEnabled())sendWake(mac);
            });
        }
        void sendWake(String mac){
            if(waking||powerState==PowerState.ON)return;
            String address=host,identity=code;
            int ticket=++wakeId;
            receiverReached=false;waking=true;
            renderPower(powerState);
            msg(Lang.t("جارٍ محاولة الإيقاظ والتحقق من الشاشة","Trying to wake the TV and verify its status"));
            if(hasWakePeer()){
                wakeReceiver(ticket,address,identity);

            }
            tvPower.requestWake(address,identity,ticket);
            boolean hasMac=mac.matches("(?i)[A-F0-9]{12}");
            if(hasMac)commands.execute(()->{
                int sent=0;
                try{sent=WakeLan.send(address,mac);}catch(Exception ignored){}
                final int count=sent;
                runOnUiThread(()->{
                    if(ticket!=wakeId||!visible||!waking||!address.equals(host)||!identity.equals(code))return;
                    if(count==0)msg(
                        Lang.t("تعذّر إرسال طلب الشبكة، جارٍ التحقق من الشاشة","Network wake send failed. Checking TV"));
                });
            });
            timer.postDelayed(()->{
                if(ticket!=wakeId||!waking)return;
                waking=false;
                renderPower(powerState);
                if(!visible||!address.equals(host)||!identity.equals(code))return;
                if(receiverReached&&powerState==PowerState.STANDBY){
                    msg(Lang.t("وصل الطلب لكن الشاشة لا تزال في السكون. راجع ربط ريموت النظام","TV is still asleep. Check system remote pairing"));return;
                }
                msg(hasMac?Lang.t("لم يتأكد الإيقاظ. راجع اتصال الشاشة بالهوتسبوت وMAC الواي فاي وإعداد WoW","Wake unconfirmed. Check hotspot connection, Wi-Fi MAC and wireless wake"):
                    Lang.t("لم يتأكد الإيقاظ. أضف MAC الواي فاي من إعدادات الاتصال","Wake unconfirmed. Add the Wi-Fi MAC in Connection settings"));
            },15000);
        }
        public void onDestroy() {
            BannerSlot.close(this);
            tvPower.close();
            if (discovery != null) try {
                nsd.stopServiceDiscovery(discovery);
            } catch (Exception ignored) {
            }
            commands.shutdown();
            files.shutdown();
            watcher.shutdown();
              searches.shutdownNow();
              cancelDlna();renderers.shutdownNow();
            super.onDestroy();
        }
    }
