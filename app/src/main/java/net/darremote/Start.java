package net.darremote;

import android.content.*;
import android.os.Bundle;
import android.widget.*;

public final class Start extends Common {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        android.content.pm.PackageManager pm=getPackageManager();
        ComponentName controls=new ComponentName(this,net.darremote.tv.Keys.class);
        boolean tvDevice=pm.hasSystemFeature("android.software.leanback")||pm.hasSystemFeature("android.hardware.type.television");
        int stateNeeded=tvDevice?android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT:android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
        if(pm.getComponentEnabledSetting(controls)!=stateNeeded)
            pm.setComponentEnabledSetting(controls,stateNeeded,android.content.pm.PackageManager.DONT_KILL_APP);
        SharedPreferences saved=getPreferences(0);
        boolean selected=saved.getBoolean("television",getPackageManager().hasSystemFeature("android.software.leanback"));
        if(saved.contains("television") && !getIntent().getBooleanExtra("changeRole",false)){
            open(selected);
            return;
        }
        screen("Dr Remote");
        msg(net.darremote.Lang.t("اختار استخدام الجهاز ده. تقدر تغيّره في أي وقت.","Choose a mode. You can switch at any time."));
        gap(36);
        LinearLayout panel=card();
        title(panel,net.darremote.Lang.t("هتستخدم الجهاز إزاي؟","How will you use this device?"),24);
        Button tv=button(panel,net.darremote.Lang.t("شاشة   ·   استقبال وتحكّم","TV   ·   Receive and control"),()->open(true));
        Button mobile=button(panel,net.darremote.Lang.t("موبايل   ·   ريموت وبث","Phone   ·   Remote and cast"),()->open(false));
        gap(10);
        label(Lang.t("وصّل الجهازين بنفس الشبكة، وافتح وضع شاشة على التلفزيون ثم امسح الرمز بالموبايل.","Join the same network. Open TV mode first, then scan its QR code with your phone."),16);
        button(page,Lang.t("دليل البداية","Quick start"),()->Guide.help(this));
        button(page,Lang.t("الخصوصية والأذونات","Privacy and permissions"),()->Guide.privacy(this));
        label(Lang.t("دكتور ريموت   •   تطوير د سيد غانم","Dr Remote   •   Developed by Dr Sayed Ghanem"),13).setTextColor(LILAC);
        (selected?tv:mobile).requestFocus();
    }

    private void open(boolean television) {
        getPreferences(0).edit().putBoolean("television",television).apply();
        if(television)stopService(new Intent(this,net.darremote.mobile.Cast.class));
        else {net.darremote.tv.AutoReceive.enabled(this,false);stopService(new Intent(this,net.darremote.tv.Hub.class));}
        startActivity(new Intent(this,television?net.darremote.tv.Main.class:net.darremote.mobile.Main.class)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }
}
