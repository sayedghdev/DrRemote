package net.darremote.mobile;

import android.content.*;
import android.media.AudioManager;

/** Restore only volume changes made by the current cast, respecting manual changes. */
public final class CastVolume {
    private static final String SAVED="restoreMediaVolume";
    public static synchronized void restore(Context c){
        SharedPreferences prefs=c.getSharedPreferences("remote",0);
        if(!prefs.contains(SAVED))return;
        AudioManager audio=c.getSystemService(AudioManager.class);
        try{
            if(audio.getStreamVolume(AudioManager.STREAM_MUSIC)==0)
                audio.setStreamVolume(AudioManager.STREAM_MUSIC,prefs.getInt(SAVED,0),0);
            prefs.edit().remove(SAVED).commit();
        }catch(RuntimeException ignored){}
    }
    public static synchronized void mute(Context c){
        SharedPreferences prefs=c.getSharedPreferences("remote",0);
        if(!prefs.getBoolean("quietCast",true)||prefs.contains(SAVED))return;
        AudioManager audio=c.getSystemService(AudioManager.class);
        try{
            int old=audio.getStreamVolume(AudioManager.STREAM_MUSIC);
            if(old==0||audio.isVolumeFixed())return;
            if(!prefs.edit().putInt(SAVED,old).commit())return;
            audio.setStreamVolume(AudioManager.STREAM_MUSIC,0,0);
        }catch(RuntimeException ignored){prefs.edit().remove(SAVED).apply();}
    }
}
