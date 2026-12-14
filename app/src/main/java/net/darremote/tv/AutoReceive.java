package net.darremote.tv;
import android.content.*;
public final class AutoReceive extends BroadcastReceiver {
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("tv-receiver",0);}
    public static void enabled(Context c,boolean on){prefs(c).edit().putBoolean("enabled",on).apply();}
    static boolean auto(Context c){return prefs(c).getBoolean("auto",true);}
    @Override public void onReceive(Context c,Intent intent){
        if(!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())&&!Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction()))return;
        if(!auto(c)||!prefs(c).getBoolean("enabled",false))return;
        try{c.startForegroundService(new Intent(c,Hub.class));}
        catch(RuntimeException blocked){android.util.Log.w("DrRemote","Receiver startup unavailable",blocked);}
    }
}
