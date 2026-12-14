package net.darremote.tv;

import android.accessibilityservice.GestureDescription;
import android.graphics.*;
import android.os.*;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import net.darremote.HandMotion;
import net.darremote.HandSteps;
import java.util.Locale;
import java.io.*;
import java.net.Socket;
import java.util.concurrent.*;

final class Hand {
    private static final Handler ui=new Handler(Looper.getMainLooper());
    private static int generation;
    private static String app(Keys service){
        AccessibilityNodeInfo root=service.getRootInActiveWindow();
        return root==null?"":String.valueOf(root.getPackageName()).toLowerCase(Locale.ROOT);
    }
    static boolean needsArrows(Keys k){
        if(k==null)return false;
        String pkg=app(k);
        return video(pkg.isEmpty()?k.lastWindow:pkg);
    }
    private static boolean video(String pkg){return pkg.contains("youtube")||pkg.contains("smarttube");}
    private static boolean drag(Keys service,float x,float y,float endX,float endY,long ms){
        Point size=new Point();
        service.getSystemService(WindowManager.class).getDefaultDisplay().getRealSize(size);
        Path path=new Path();
        path.moveTo(size.x*x,size.y*y);path.lineTo(size.x*endX,size.y*endY);
        return service.dispatchGesture(new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(path,0,ms)).build(),null,null);
    }
    // Previous controller versions send the entire path after finger-up.
    static boolean swipe(Keys service,String encoded){
        HandMotion m=HandMotion.decode(encoded);
        String pkg=app(service);
        int token=++generation;
        if(video(pkg)){
            String key=m.key.equals("UP")?"DOWN":m.key.equals("DOWN")?"UP":m.key.equals("LEFT")?"RIGHT":"LEFT";
            if(!service.press(key,""))return false;
            for(int i=1;i<m.steps;i++)ui.postDelayed(()->{
                if(token==generation&&service==Keys.active&&AccessPage.allowed(service)&&pkg.equals(app(service)))service.press(key,"");
            },i*58L);
            return true;
        }
        return drag(service,m.endX/1000f,m.endY/1000f,m.x/1000f,m.y/1000f,Math.min(140,m.duration));
    }
    private static boolean step(Keys keys,int direction){
        if(direction==HandSteps.OK||needsArrows(keys))return keys.press(HandSteps.key(direction),"");
        float dx=direction==HandSteps.LEFT?-.12f:direction==HandSteps.RIGHT?.12f:0;
        float dy=direction==HandSteps.UP?-.12f:direction==HandSteps.DOWN?.12f:0;
        return drag(keys,.5f-dx,.5f-dy,.5f+dx,.5f+dy,46);
    }
    static void serve(Hub hub,String auth,Socket socket,DataInputStream in,DataOutputStream out,boolean nativeKeys)throws Exception{
        Keys keys=Keys.active;
        if(keys==null||!AccessPage.allowed(keys))throw new IOException(net.darremote.Lang.t("فعّل Dr Remote من تسهيل الاستخدام","Enable Dr Remote under Accessibility"));
        socket.setTcpNoDelay(true);socket.setSoTimeout(16000);
        out.writeUTF("OK");out.flush();
        long next=0;
        while(hub.running){
            int direction=in.readUnsignedByte();
            if(direction==0)return;
            if(direction>6||!Grants.accept(hub,auth))throw new IOException(net.darremote.Lang.t("انتهى السماح","Permission expired"));
            if(direction!=6){
                int count=in.readUnsignedByte();
                if(count<1||count>5||(direction==HandSteps.OK&&count!=1))throw new IOException(net.darremote.Lang.t("حركة غير صالحة","Invalid gesture"));
                if(nativeKeys&&needsArrows(keys)){
                    out.writeUTF("DPAD");out.flush();continue;
                }
                for(int i=0;i<count;i++){
                    long wait=next-SystemClock.uptimeMillis();
                    if(wait>0)Thread.sleep(wait);
                    FutureTask<Boolean> task=new FutureTask<>(()->keys==Keys.active&&hub.running&&AccessPage.allowed(keys)&&step(keys,direction));
                    ui.post(task);
                    if(!task.get(2,TimeUnit.SECONDS))break;
                    next=SystemClock.uptimeMillis()+55;
                }
            }
            out.writeUTF("OK");out.flush();
        }
    }
}
