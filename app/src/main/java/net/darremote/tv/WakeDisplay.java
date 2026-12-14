package net.darremote.tv;
import android.app.Activity;
import android.os.*;
import android.view.*;
import android.widget.TextView;

// A short-lived activity in a separate task leaves the user's TV app in place.
public final class WakeDisplay extends Activity {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Runnable end=()->{if(!isFinishing())finishAndRemoveTask();};
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        long age=SystemClock.elapsedRealtime()-getIntent().getLongExtra("requested",-10000L);
        if(age<0||age>4000||b!=null||getSystemService(PowerManager.class).isInteractive()){
            finishAndRemoveTask();return;
        }
        if(Build.VERSION.SDK_INT>=27){setShowWhenLocked(true);setTurnScreenOn(true);}
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON|
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        TextView label=new TextView(this);
        label.setText("Dr Remote");label.setGravity(Gravity.CENTER);label.setTextColor(0xff70ecd7);
        label.setBackgroundColor(0x990a1320);
        setContentView(label);
        ui.postDelayed(end,2300);
    }
    @Override protected void onResume(){
        super.onResume();
        ui.postDelayed(end,1100);
    }
    @Override protected void onDestroy(){ui.removeCallbacks(end);super.onDestroy();}
}
