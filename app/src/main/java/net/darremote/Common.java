package net.darremote;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.*;

public class Common extends Activity {
    @Override protected void attachBaseContext(Context base){
        String language=Lang.choice();
        if(!language.isEmpty()){
            android.content.res.Configuration config=new android.content.res.Configuration(base.getResources().getConfiguration());
            config.setLocale(new Locale(language));
            base=base.createConfigurationContext(config);
        }
        super.attachBaseContext(base);
    }
    public static final String TYPE = "_darremote._tcp.";
    public LinearLayout page;
    public TextView status;
    
    public static final int INK=0xff0b1020, PANEL=0xff171e34, SOFT=0xff252f4b, ICE=0xff70ecd7, LILAC=0xffc4bdff;
    public LinearLayout body;
    public ScrollView scroll;
    public void screen(String heading) {
        getWindow().setStatusBarColor(INK);
        getWindow().setNavigationBarColor(INK);
        scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        if(this instanceof net.darremote.mobile.Main||this instanceof net.darremote.mobile.DirectTv||this instanceof net.darremote.mobile.WebPanel)SafeArea.apply(getWindow(),scroll);
        else if(android.os.Build.VERSION.SDK_INT>=35){
            scroll.setOnApplyWindowInsetsListener((v,insets)->{
                android.graphics.Insets safe=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(safe.left,safe.top,safe.right,safe.bottom);
                return insets;
            });
        }
        scroll.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff20254b,INK,0xff0b1e29}));
        body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int x=dp(this instanceof net.darremote.mobile.Main?13:getResources().getConfiguration().screenWidthDp>700?38:17);
        body.setPadding(x,dp(18),x,dp(20));
        scroll.addView(body);
        setContentView(scroll);
        page=body;
        LinearLayout bar=row();
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        ImageView logo=new ImageView(this);
        logo.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
        bar.addView(logo,dp(34),dp(34));
        TextView brand=title(bar,heading,getResources().getConfiguration().screenWidthDp<390?17:22);
        brand.setSingleLine();brand.setAutoSizeTextTypeUniformWithConfiguration(12,22,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        brand.setPadding(dp(9),0,0,0);
        brand.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);
        brand.setLayoutParams(new LinearLayout.LayoutParams(0,dp(48),1));
        Button settings=button(bar,"⚙",()->Guide.settings(this));
        settings.setPadding(0,0,0,0);
        settings.setContentDescription(Lang.t("الإعدادات","Settings"));
        settings.setLayoutParams(new LinearLayout.LayoutParams(dp(48),dp(48)));
        if(!(this instanceof Start)){
            Button role=button(bar,net.darremote.Lang.t("تغيير الوضع","Switch mode"),this::chooseRole);
            role.setTextSize(13);
            role.setMaxLines(1);
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(dp(getResources().getConfiguration().screenWidthDp>=500?136:104),dp(46));
            rp.leftMargin=dp(6);role.setLayoutParams(rp);
        }
        status=label("",14);status.setTextColor(ICE);
        status.setGravity(Lang.ar()?Gravity.RIGHT:Gravity.LEFT);
        status.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_RTL);
    }
    public void chooseRole(){
        startActivity(new Intent(this,Start.class).putExtra("changeRole",true)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
        finish();
    }
    public int dp(int v){return Math.round(getResources().getDisplayMetrics().density*v);}
    public GradientDrawable box(int color,int radius,int border){
        GradientDrawable g=new GradientDrawable();
        g.setCornerRadius(dp(radius));g.setColor(color);
        if(border!=0)g.setStroke(dp(1),border);
        return g;
    }
    public void gap(int height){page.addView(new View(this),-1,dp(height));}
    public LinearLayout card(){
        LinearLayout c=new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16),dp(14),dp(16),dp(14));
        c.setBackground(box(PANEL,24,0xff303955));
        page.addView(c,new LinearLayout.LayoutParams(-1,-2));
        return c;
    }
    public TextView title(LinearLayout parent,String text,int size){
        TextView t=new TextView(this);
        t.setText(text);t.setTextSize(size);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
        t.setTextColor(0xfff5f6ff);
        t.setGravity((Lang.ar()?Gravity.RIGHT:Gravity.LEFT)|Gravity.CENTER_VERTICAL);
        t.setPadding(dp(4),dp(5),dp(4),dp(6));
        parent.addView(t);
        return t;
    }
    public TextView label(String text,int size){return title(page,text,size);}
    public LinearLayout row(){
        LinearLayout r=new LinearLayout(this);
        r.setGravity(Gravity.CENTER);r.setLayoutDirection(Lang.ar()?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);
        page.addView(r,new LinearLayout.LayoutParams(-1,-2));return r;
    }
    public Button button(LinearLayout parent,String text,Runnable action){
        Button b=new IconButton(this);
        b.setText(text);b.setAllCaps(false);b.setTextSize(15);
        b.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
        b.setOnClickListener(v->{v.performHapticFeedback(1);action.run();});
        style(b,SOFT);
        LinearLayout.LayoutParams lp=parent.getOrientation()==LinearLayout.VERTICAL?
            new LinearLayout.LayoutParams(-1,dp(51)):new LinearLayout.LayoutParams(0,dp(51),1);
        lp.setMargins(dp(4),dp(4),dp(4),dp(4));
        parent.addView(b,lp);return b;
    }
    public void style(Button b,int color){style(b,color,15);}
    public void style(Button b,int color,int radius){
        android.graphics.drawable.StateListDrawable bg=new android.graphics.drawable.StateListDrawable();
        int[][] states={{android.R.attr.state_pressed},{android.R.attr.state_focused},{}};
        bg.addState(states[0],box(ICE,radius,0));
        GradientDrawable focused=box(0xffe4e0ff,radius,0);
        focused.setStroke(dp(3),0xffa99cfe);
        bg.addState(states[1],focused);
        bg.addState(states[2],box(color,radius,color==SOFT?0xff394665:0));
        b.setBackgroundTintList(null);b.setStateListAnimator(null);b.setBackground(bg);
        b.setTextColor(new android.content.res.ColorStateList(states,new int[]{INK,INK,color==ICE||color==LILAC?INK:0xfff6f7ff}));
        b.setPadding(dp(5),0,dp(5),0);
        b.setMaxLines(1);
    }

    public void msg(String s) {
        runOnUiThread(()->status.setText(s));
    }
    
    public static void foreground(Service s, String title) {
        NotificationManager nm = s.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("active", net.darremote.Lang.t("الاتصال","Connect"), 2));
        s.startForeground(1, new Notification.Builder(s, "active").setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle(title).setOngoing(true).build());
    }
    
    public static String ip() throws Exception {
        for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) for (InetAddress a : Collections.list(n.getInetAddresses())) if (a instanceof Inet4Address && !a.isLoopbackAddress() && a.isSiteLocalAddress()) return a.getHostAddress();
        throw new IOException(net.darremote.Lang.t("اتصل بالشبكة المحلية","Connect to a local network"));
    }
    
    public static void send(InputStream src, DataOutputStream dst, TransferMeter meter) throws IOException {
        byte[] b = new byte[65536];
        int n;
        while ((n = src.read(b)) != -1) {
            dst.writeInt(n);
            dst.write(b, 0, n);
            meter.add(n);
        }
        dst.writeInt(0);
        dst.flush();
    }
    
    public static void receive(DataInputStream src, OutputStream dst, TransferMeter meter) throws IOException {
        byte[] b = new byte[65536];
        int n;
        while ((n = src.readInt()) != 0) {
            if (n < 0 || n > b.length) throw new IOException("Invalid block");
            src.readFully(b, 0, n);
            dst.write(b, 0, n);
            meter.add(n);
        }
    }
    
    public static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte v : b) s.append(String.format(Locale.US, "%02X", v));
        return s.toString();
    }
    
    public static String name(Context c, android.net.Uri u) {
        try (final android.database.Cursor cur = c.getContentResolver().query(u, new String[]{"_display_name"}, null, null, null);) {
            if (cur != null && cur.moveToFirst()) return cur.getString(0);
        }
        return "file";
    }
}