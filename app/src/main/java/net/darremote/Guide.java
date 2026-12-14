package net.darremote;
import android.app.*;
import android.content.*;
import android.widget.*;
import android.view.*;
import static net.darremote.Lang.t;

public final class Guide {
    static final String BRAND="Dr Remote  •  2.1.13";
    static void settings(Common a){
        AlertDialog.Builder b=new net.darremote.IconButton.Dialog(a).setTitle(t("الإعدادات","Settings"));
        b.setItems(new String[]{t("دليل البداية","Quick start"),t("الخصوصية والأذونات","Privacy and permissions"),
            t("إعدادات التطبيق على الجهاز","System app settings"),t("عن دكتور ريموت","About Dr Remote"),t("اللغة • Language","Language • اللغة")}, (d,i)->{
            if(i==4)language(a);
            if(i==0)help(a);
            if(i==1)privacy(a);
            if(i==2)try{a.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.parse("package:"+a.getPackageName())));}catch(ActivityNotFoundException e){a.msg(t("افتح التطبيقات من إعدادات الجهاز","Open Apps in system settings"));}
            if(i==3)info(a,BRAND,t("دكتور ريموت\nتطوير د سيد غانم\n\nتطبيق مجاني للموبايل وAndroid TV. يستخدم ZXing لقراءة رموز QR.","Dr Remote\nDeveloped by Dr Sayed Ghanem\n\nFree for phones and Android TV. QR scanning uses ZXing.")+"\n\nZXing • Apache License 2.0\nhttps://www.apache.org/licenses/LICENSE-2.0");
        }).setNegativeButton(t("إغلاق","Close"),null).show();
    }
    private static void language(Common a){
        String[] values={"","ar","en"};
        new IconButton.Dialog(a).setTitle(t("لغة التطبيق","App language"))
            .setSingleChoiceItems(new String[]{t("حسب لغة الجهاز","System default"),"العربية","English"},
                java.util.Arrays.asList(values).indexOf(Lang.choice()),(d,i)->{
                    d.dismiss();
                    if(values[i].equals(Lang.choice()))return;
                    a.getSharedPreferences("appearance",0).edit().putString("language",values[i]).apply();
                    Lang.select(values[i]);
                    a.recreate();
                }).setNegativeButton(t("إلغاء","Cancel"),null).show();
    }
    static void info(Common a,String title,String body){
        new net.darremote.IconButton.Dialog(a).setTitle(title).setMessage(body)
            .setPositiveButton(t("تمام","Done"),null).show();
    }
    public static void help(Common a){
        info(a,t("ابدأ في ٣ خطوات","Get started in 3 steps"),
            t("١   وصّل الجهازين بنفس الشبكة وافتح وضع شاشة على التلفزيون.\n\n٢   من الاتصال على الموبايل امسح رمز QR أو اختار اتصال يدوي ثم رقم الشاشة. طابق الرقم على الجهازين قبل السماح.\n\n٣   جرّب الصوت، ثم فعّل إمكانية الوصول على التلفزيون لو عايز التنقّل والماوس. لنقل ملف اختار استقبال على جهاز وإرسال على التاني.\n\nلإيقاف مشاركة الشاشة افتح إشعار البث. الإيقاظ محتاج تلفزيون يدعم Wake-on-LAN في الاستعداد.",
            "1   Join the same network and open TV mode on the television.\n\n2   Under Connect on your phone, scan the QR code or choose Manual connection then TV number. Compare the codes before allowing access.\n\n3   Try volume. Enable Accessibility on TV for navigation and mouse controls. To transfer a file, choose Receive on one device and Send on the other.\n\nUse the notification to stop casting. Wake requires a TV with Wake-on-LAN enabled in standby."));
    }
    public static void privacy(Common a){
        String notice=t("دكتور ريموت • د سيد غانم\n\nجلسات مشغّل LG وسامسونج تستخدم HTTP غير مشفّر على شبكة خاصة. يمكن تذكّر موافقة التطبيق لعرض الشاشة لكل جهاز مقترن دائمًا. يطلب أندرويد إذن المشاركة لكل جلسة. تُنقل الصورة عبر اتصال محلي مشفّر ولا نحفظ تسجيلات. بدون حساب أو خادم للمطور. نستخدم الشبكة لاكتشاف الأجهزة وإرسال الأوامر والنصوص والملفات والوسائط التي تختارها للمستقبل المحدد. استخدم شبكة موثوقة. بث الملفات وDLNA والتوافق مع الإصدارات القديمة قد يستخدم HTTP غير المشفّر.\n\nالكاميرا لمسح QR محليًا. مشاركة الشاشة تبدأ بموافقة النظام وقد تعرض إشعاراتك. إذن الصوت اختياري لالتقاط صوت التطبيقات المسموح بها. أوقف البث من التطبيق أو الإشعار.\n\nعلى التلفزيون تقرأ خدمة إمكانية الوصول الاختيارية العناصر والنصوص محليًا لتنفيذ أوامر الهاتف. لا نحفظ هذه المحتويات ولا نرسلها للهاتف. عطّلها من إعدادات الجهاز.\n\nتُحفظ التفضيلات وهويات الأجهزة وعناوينها واقتراناتها وسجل الاستلام محليًا. احذف الاقتران على الجهازين أو امسح بيانات التطبيق. احذف الملفات المستلمة بنفسك من مكان حفظها.",
        "Dr Remote • Dr Sayed Ghanem\n\nLG and Samsung player sessions use unencrypted HTTP on a private network. TV viewing uses an encrypted local connection. Dr Remote can remember approval per paired phone. Android requests consent for each session. No recordings are saved. Local connections. No developer account or server required. Network access discovers devices and sends commands, typed text, selected files and media to your chosen receiver. Use a trusted network. Media playback, DLNA and legacy casting may use unencrypted HTTP.\n\nCamera scans QR codes locally. Screen sharing requires system approval and may show notifications. Optional audio permission captures permitted playback. Stop from Cast or the notification.\n\nOptional TV Accessibility reads elements and text locally to carry out phone commands. That content is neither stored nor sent to the phone. Disable it in system settings.\n\nPreferences, device identity and addresses, pairing records and receipt history stay locally. Forget access on both devices or clear app data. Delete received files separately where you saved them.");
        info(a,t("سياسة الخصوصية","Privacy policy"),notice+"\n\n"+BannerInfo.disclosure());
    }
}
