package net.darremote.tv;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.widget.*;
import net.darremote.*;

public class Main extends Common {
    boolean playing;
    Button stopSharing;
    int shareRequest,audioRequest;
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results){
        super.onRequestPermissionsResult(code,names,results);
        if(code==4951&&audioRequest!=0){
            int id=audioRequest;audioRequest=0;TvShare.permission(this,id);
        }
    }
    VideoView video;
    LiveScreen live;
    TextView transferStatus;
    final Handler handler = new Handler(Looper.getMainLooper());
    final Runnable refresh = new Runnable(){
        
        public void run() {
            if (!playing && transferStatus != null) {
                transferStatus.setText(Transfer.message);
                String action=Transfer.control();
                transferControl.setText(action);
                transferControl.setVisibility(action.isEmpty()?8:0);

                if(stopSharing!=null)stopSharing.setVisibility(TvShare.active()?0:8);
                msg(TvShare.active()?Lang.t("عرض الشاشة على الموبايل نشط","Sharing TV screen"):Hub.connectionLabel());
                if(accessButton!=null)accessButton.setText(Keys.active!=null&&AccessPage.allowed(Main.this)?net.darremote.Lang.t("إمكانية الوصول   ·   مفعّلة","Accessibility   ·   On"):net.darremote.Lang.t("إعدادات إمكانية الوصول","Accessibility settings"));
            }
            handler.postDelayed(this, 700);
        }
    };
    
    public void onCreate(Bundle b) {
        super.onCreate(b);
        AutoReceive.enabled(this,true);
        startForegroundService(new Intent(this, Hub.class));
        home();
        onNewIntent(getIntent());
    }
    
    protected void onResume() {
        super.onResume();
        AccessPage.resumed();
        Approval.visible(this);
        handler.post(refresh);
    }
    
    protected void onPause() {
        Approval.hidden(this);
        handler.removeCallbacks(refresh);
        super.onPause();
    }
    
    private void stopPlayer(){
        if(live!=null){live.close();live=null;}
        if(video!=null){VideoView old=video;video=null;old.setOnCompletionListener(null);old.setOnErrorListener(null);old.stopPlayback();}
    }
    @Override public void onDestroy(){stopPlayer();super.onDestroy();}
    Button accessButton,transferControl;

    void home() {
        stopPlayer();
        playing=false;
        screen("Dr Remote");
        stopSharing=button(page,Lang.t("إيقاف عرض الشاشة","Stop sharing"),TvShare::end);
        stopSharing.setVisibility(TvShare.active()?0:8);
        LinearLayout columns=row();
        boolean wide=getResources().getConfiguration().screenWidthDp>=700;
        if(!wide)columns.setOrientation(LinearLayout.VERTICAL);
        LinearLayout pairing=tvCard(columns,wide);
        page=pairing;
        TextView model=label(Build.MODEL,17);model.setTextColor(LILAC);
        gap(2);
        
        try{
            java.net.Inet4Address address=Lan.address(this);
            LinearLayout details=row();
            ImageView qr=new ImageView(this);details.addView(qr,dp(136),dp(136));
            qr.setContentDescription(net.darremote.Lang.t("رمز اتصال الموبايل","Phone pairing code"));
            LinearLayout numbers=new LinearLayout(this);numbers.setOrientation(1);numbers.setGravity(17);
            details.addView(numbers,new LinearLayout.LayoutParams(0,dp(136),1));
            TextView digits=title(numbers,Pairing.number(address),32);
            digits.setTextColor(ICE);digits.setGravity(17);
            title(numbers,address.getHostAddress(),14).setGravity(17);
            title(numbers,net.darremote.Lang.t("امسح QR من الاتصال","Scan QR under Connect"),13).setGravity(17);
            new Thread(()->{
                try{
                    String data="DR18:"+address.getHostAddress()+":"+Common.hex(Identity.tls(this).fingerprint);
                    com.google.zxing.common.BitMatrix bits=new com.google.zxing.qrcode.QRCodeWriter().encode(data,com.google.zxing.BarcodeFormat.QR_CODE,410,410);
                    int[] pixels=new int[410*410];
                    for(int y=0;y<410;y++)for(int x=0;x<410;x++)pixels[y*410+x]=bits.get(x,y)?0xff000000:0xffffffff;
                    android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(pixels,410,410,android.graphics.Bitmap.Config.ARGB_8888);
                    runOnUiThread(()->qr.setImageBitmap(bitmap));
                }catch(Exception ignored){runOnUiThread(()->qr.setVisibility(8));}
            }).start();
        }catch(Exception e){label(net.darremote.Lang.t("اتصل بشبكة محلية","Connect to a local network"),17);}
        label(net.darremote.Lang.t("لإضافة موبايل آخر امسح نفس الكود وطابق رقم التأكيد لكل جهاز.","Scan the same QR on each phone and match its confirmation code."),15);
        if((getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_TYPE_MASK)==android.content.res.Configuration.UI_MODE_TYPE_TELEVISION) accessButton=button(page,Lang.t("إمكانية الوصول","Accessibility"),()->AccessPage.open(this));
        if(accessButton!=null)accessButton.setOnLongClickListener(v->Mouse.preview(this));
        button(page,net.darremote.Lang.t("إيقاف الاستقبال والخروج","Stop receiving and exit"),()->{
            try{Transfer.arm("IDLE",null,"");}catch(Exception ignored){}
            AutoReceive.enabled(this,false);stopService(new Intent(this,Hub.class));finish();
        }).setTextSize(14);
        page=tvCard(columns,wide);
        label(net.darremote.Lang.t("نقل الملفات","File transfer"),24);
        transferStatus=label(Transfer.message,15);
        transferStatus.setTextColor(LILAC);
        LinearLayout actions=row();
        Button receive=button(actions,net.darremote.Lang.t("استقبال ملفات","Receive files"),()->{
            try {
                if(Build.VERSION.SDK_INT>=29)Transfer.arm("RECEIVE",null,"");
                else startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,"received-file"),2);
            }catch(Exception e){Transfer.message=e.getMessage();}
        });
        style(receive,ICE);
        button(actions,net.darremote.Lang.t("إرسال ملفات","Send files"),()->{
            try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),1);}
            catch(Exception e){Transfer.message=net.darremote.Lang.t("تحتاج منتقي ملفات على الشاشة","A file picker is needed on TV");}
        });
        page.addView(new ProgressPanel(this,TransferMeter.tv));
        transferControl=button(page,net.darremote.Lang.t("استئناف","Resume"),Transfer::toggle);
        transferControl.setVisibility(8);
        button(page,net.darremote.Lang.t("الملفات المستلمة","Received files"),()->Receipts.show(this));
        button(page,net.darremote.Lang.t("إلغاء انتظار النقل","Cancel waiting"),()->{
            try{Transfer.arm("IDLE",null,"");}catch(Exception e){Transfer.message=e.getMessage();}
        });
        gap(8);
        button(page,net.darremote.Lang.t("الأجهزة المسموح لها","Allowed devices"),()->Grants.show(this));
        Button autoStart=button(page,"",()->{});
        Runnable showAuto=()->autoStart.setText(AutoReceive.auto(this)?Lang.t("✓ استقبال تلقائي مع تشغيل التلفزيون","✓ Start receiver on boot"):Lang.t("استقبال تلقائي • متوقف","Auto-start • Off"));
        autoStart.setOnClickListener(v->{AutoReceive.prefs(this).edit().putBoolean("auto",!AutoReceive.auto(this)).apply();showAuto.run();});
        showAuto.run();
        receive.requestFocus();
    }
    LinearLayout tvCard(LinearLayout parent,boolean wide){
        LinearLayout col=new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16),dp(12),dp(16),dp(12));
        col.setBackground(box(PANEL,24,0xff3d476c));
        LinearLayout.LayoutParams lp=wide?new LinearLayout.LayoutParams(0,-2,1):new LinearLayout.LayoutParams(-1,-2);
        lp.setMargins(dp(7),dp(8),dp(7),dp(8));
        lp.gravity=android.view.Gravity.TOP;
        parent.addView(col,lp);
        return col;
    }

    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        String url = i.getStringExtra("play");
        if (url == null || !url.equals(Hub.playUrl)) return;
        Hub.playUrl = null;
        stopPlayer();
        playing = true;
        if(url.endsWith(".drlive")){
            FrameLayout stage=new FrameLayout(this);stage.setBackgroundColor(android.graphics.Color.BLACK);
            live=new LiveScreen(this,url,reason->{home();android.widget.Toast.makeText(this,net.darremote.Lang.t("تعذّر البث المباشر • ","Live cast failed • ")+reason,1).show();});
            stage.addView(live,new FrameLayout.LayoutParams(-1,-1,android.view.Gravity.CENTER));
            setContentView(stage);return;
        }
        video = new VideoView(this);
        FrameLayout canvas = new FrameLayout(this);
        canvas.setBackgroundColor(android.graphics.Color.BLACK);
        canvas.addView(video,new FrameLayout.LayoutParams(-1,-1,android.view.Gravity.CENTER));
        setContentView(canvas);
        video.setOnErrorListener((m,a,b)->{
            home();
            android.widget.Toast.makeText(this, net.darremote.Lang.t("المشغل لم يدعم البث","Player does not support this stream"), 1).show();
            return true;
        });
        video.setOnCompletionListener((m)->home());
        video.setVideoURI(Uri.parse(url));
        video.start();
    }
    
    public void onBackPressed() {
        if (playing) {
            home();
        } else super.onBackPressed();
    }
    
    protected void onActivityResult(int r, int c, Intent data) {
        super.onActivityResult(r, c, data);
        if(r==shareRequest&&r!=0){shareRequest=0;TvShare.result(this,r,c,data);return;}
        if(r==Receipts.BROWSE){if(c==RESULT_OK&&data!=null&&data.getData()!=null)Receipts.open(this,data.getData(),name(this,data.getData()));return;}
        if (c != RESULT_OK || data == null || data.getData() == null) return;
        try {
            Uri u = data.getData();
            if(r==2)Receipts.keep(this,u);
            Transfer.arm(r == 1 ? "SEND" : "RECEIVE", u, r == 1 ? name(this, u) : "");
        } catch (Exception e) {
            Transfer.message = e.getMessage();
        }
    }
}