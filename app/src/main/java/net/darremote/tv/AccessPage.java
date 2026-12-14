package net.darremote.tv;

import android.content.*;
import android.os.*;
import android.provider.Settings;

import android.widget.Toast;

/** Open system settings on a user click. Never select a service or change a setting. */
final class AccessPage {
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static int session;
    private static long returnUntil;
    static boolean allowed(Context c){
        return c.getSharedPreferences("control",0).getBoolean("access_consent",false);
    }
    static void open(Main activity) {
        if(allowed(activity)&&Keys.active!=null){settings(activity);return;}
        new net.darremote.IconButton.Dialog(activity)
            .setTitle(net.darremote.Lang.t("السماح بالتحكم في التلفزيون؟","Allow control of your TV?"))
            .setMessage(net.darremote.Lang.t("تتيح خدمة إمكانية الوصول لـ Dr Remote قراءة عناصر الشاشة ونصوصها محليًا لتحديد العنصر المختار وتنفيذ التنقل والسحب وتحريك مؤشر الماوس والنقر والكتابة والرجوع بأوامر من الجهاز المقترن. لا تُحفظ محتويات الشاشة التي تقرؤها الخدمة ولا تُرسل للموبايل.\n\nالخدمة اختيارية. يمكنك استخدام نقل الملفات والبث بدونها وإيقافها من إعدادات إمكانية الوصول في أي وقت.","Dr Remote uses Accessibility to read on-screen elements and text locally to identify focus, navigate, swipe, move the pointer, click, type and go back at the paired device’s request. It does not save or send the content it reads to the phone.\n\nOptional. Files and casting work without this service. Disable it in Accessibility settings at any time."))
            .setNegativeButton(net.darremote.Lang.t("رفض","Decline"),(d,w)->activity.getSharedPreferences("control",0).edit().putBoolean("access_consent",false).apply())
            .setPositiveButton(net.darremote.Lang.t("أوافق","I agree"),(d,w)->{
                activity.getSharedPreferences("control",0).edit().putBoolean("access_consent",true).apply();
                if(Keys.active==null)settings(activity);
                else Toast.makeText(activity,net.darremote.Lang.t("تم تفعيل التحكم","Controls enabled"),0).show();
            }).show();
    }
    private static void settings(Main activity) {
        Intent standard=new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
        ComponentName target=standard.resolveActivity(activity.getPackageManager());
        if(Keys.active==null)returnUntil=SystemClock.elapsedRealtime()+180000;
        if(target!=null && !target.getClassName().toLowerCase(java.util.Locale.US).contains("stub")){
            try{activity.startActivity(standard);return;}catch(RuntimeException ignored){}
        }
        try{
            activity.startActivity(new Intent(Settings.ACTION_SETTINGS));
            guide(activity);
        }catch(RuntimeException e){
            returnUntil=0;
            guide(activity);
        }
    }
    private static void guide(Context c){
        Toast.makeText(c,net.darremote.Lang.t("إعدادات الجهاز ← تسهيل الاستخدام ← Dr Remote","Device settings → Accessibility → Dr Remote"),Toast.LENGTH_LONG).show();
    }
    static void resumed(){returnUntil=0;session++;}
    static void connected(Keys service){
        if(returnUntil==0||SystemClock.elapsedRealtime()>returnUntil)return;
        returnUntil=0;
        main.postDelayed(()->{
            if(Keys.active!=service)return;
            android.view.accessibility.AccessibilityNodeInfo root=service.getRootInActiveWindow();
            if(root!=null && !"com.android.tv.settings".contentEquals(String.valueOf(root.getPackageName())) && !"com.android.settings".contentEquals(String.valueOf(root.getPackageName())))return;
            try{service.startActivity(new Intent(service,Main.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));}
            catch(RuntimeException ignored){Toast.makeText(service,net.darremote.Lang.t("تم التفعيل. اضغط رجوع للعودة للتطبيق","Enabled. Press Back to return."),1).show();}
        },450);
    }
}

