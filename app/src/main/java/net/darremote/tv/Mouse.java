package net.darremote.tv;

import android.accessibilityservice.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import java.io.*;
import java.net.Socket;
import java.util.concurrent.*;

/** A visible, non-touchable pointer. Every click originates from the paired controller. */
final class Mouse {
    static final Handler UI=new Handler(Looper.getMainLooper());
    private static Mouse live;
    private final Keys service;
    private final WindowManager wm;
    private final WindowManager.LayoutParams params;
    private final View icon;
    private final Point bounds=new Point();
    private float x,y;
    private final int hotX, hotY;
    private final net.darremote.PointerMotion.Batch motion=new net.darremote.PointerMotion.Batch();
    private final Runnable frame=this::applyFrame;
    private void applyFrame(){
        if(live==this&&service==Keys.active&&AccessPage.allowed(service))flushMotion();
    }
    private void flushMotion(){
        int[] delta=motion.take();
        if(delta!=null)move(delta[0],delta[1]);
    }
    private final Runnable hide=this::hideIcon;
    private void hideIcon(){if(iconVisible())icon.setVisibility(View.INVISIBLE);}
    private boolean iconVisible(){return icon!=null&&icon.getVisibility()==View.VISIBLE;}
    private Mouse(Keys keys){
        service=keys;
        wm=keys.getSystemService(WindowManager.class);
        wm.getDefaultDisplay().getRealSize(bounds);
        x=bounds.x/2f;y=bounds.y/2f;
        TvCursor cursor;
        try(InputStream file=keys.getAssets().open("pointer.cur")){
            cursor=new TvCursor(file,bounds.y);
        }catch(IOException ex){throw new IllegalStateException(ex);}
        int size=cursor.size;
        hotX=cursor.hotX;hotY=cursor.hotY;
        Bitmap bitmap=Bitmap.createBitmap(cursor.pixels,size,size,Bitmap.Config.ARGB_8888);
        bitmap.setDensity(Bitmap.DENSITY_NONE);
        icon=new View(keys){
            protected void onDraw(Canvas c){c.drawBitmap(bitmap,0f,0f,null);}
        };
        params=new WindowManager.LayoutParams(size,size,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,PixelFormat.TRANSLUCENT);
        params.gravity=Gravity.TOP|Gravity.LEFT;
        params.x=Math.round(x)-hotX;params.y=Math.round(y)-hotY;
        wm.addView(icon,params);
        move(0,0);
    }
    private void move(int dx,int dy){
        x=Math.max(1,Math.min(bounds.x-2,x+dx*bounds.x/10000f));
        y=Math.max(1,Math.min(bounds.y-2,y+dy*bounds.y/10000f));
        params.x=Math.round(x)-hotX;params.y=Math.round(y)-hotY;
        icon.setVisibility(View.VISIBLE);wm.updateViewLayout(icon,params);
        UI.removeCallbacks(hide);UI.postDelayed(hide,8000);
    }
    private boolean click(){
        move(0,0);
        AccessibilityNodeInfo root=service.getRootInActiveWindow();
        if(root!=null&&hit(root,0,x,y))return true;
        Path point=new Path();point.moveTo(x,y);
        return service.dispatchGesture(new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(point,0,65)).build(),null,null);
    }
    static boolean hit(AccessibilityNodeInfo n,int depth,float x,float y){
        if(depth>30||!n.isVisibleToUser())return false;
        Rect area=new Rect();n.getBoundsInScreen(area);
        if(!area.contains((int)x,(int)y))return false;
        for(int i=n.getChildCount()-1;i>=0;i--){
            AccessibilityNodeInfo child=n.getChild(i);
            if(child!=null&&hit(child,depth+1,x,y))return true;
        }
        return n.isEnabled()&&n.isClickable()&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }
    static boolean preview(Main screen){
        if(live!=null)return true;
        if(Keys.active==null||!AccessPage.allowed(screen)){
            android.widget.Toast.makeText(screen,net.darremote.Lang.t("فعّل إمكانية الوصول لتجربة الماوس","Enable Accessibility to test the mouse"),0).show();return true;
        }
        try{
            Mouse m=new Mouse(Keys.active);live=m;
            for(int n=1;n<=30;n++){
                UI.postDelayed(()->{if(live==m)m.move(60,-50);},n*25L);
            }
            UI.postDelayed(()->{if(live==m)clear();},5500);
        }catch(RuntimeException e){android.widget.Toast.makeText(screen,net.darremote.Lang.t("تعذّر عرض مؤشر الماوس","Cannot show the pointer"),0).show();}
        return true;
    }
    static void clear(){
        Mouse m=live;live=null;
        if(m!=null){UI.removeCallbacks(m.hide);m.icon.removeCallbacks(m.frame);try{m.wm.removeViewImmediate(m.icon);}catch(RuntimeException ignored){}}
    }
    static void serve(Hub hub,String auth,Socket socket,DataInputStream in,DataOutputStream out,boolean stream)throws Exception{
        final String grantId=Grants.id(auth);
        Keys keys=Keys.active;
        if(keys==null||!AccessPage.allowed(keys))throw new IOException(net.darremote.Lang.t("فعّل Dr Remote في تسهيل الاستخدام على الشاشة ووافق داخل التطبيق","Enable Dr Remote in TV Accessibility and agree in the app."));
        socket.setTcpNoDelay(true);socket.setSoTimeout(18000);
        FutureTask<Mouse> open=new FutureTask<>(()->{
            if(live!=null)throw new IOException(net.darremote.Lang.t("الماوس مستخدم على موبايل آخر","Another phone is using the mouse"));
            if(keys!=Keys.active||!hub.running)throw new IOException(net.darremote.Lang.t("الخدمة غير متاحة","Service unavailable"));
            return live=new Mouse(keys);
        });
        UI.post(open);
        Mouse m;
        try{m=open.get(3,TimeUnit.SECONDS);}catch(Exception e){
            open.cancel(false);throw new IOException(net.darremote.Lang.t("تعذّر عرض المؤشر. تأكد أن الماوس غير مستخدم على موبايل آخر","Cannot show pointer. Check whether another phone is using it."));
        }
        try{
            out.writeUTF(stream?"STREAM2":"OK");out.flush();
            while(hub.running){
                int op=in.readUnsignedByte();if(op==0)return;
                if(op>3||!Grants.acceptId(hub,grantId))throw new IOException(net.darremote.Lang.t("توقّف اتصال الماوس","Mouse disconnected"));
                int dx=op==1?in.readShort():0,dy=op==1?in.readShort():0;
                if(stream&&op==1){
                    if(keys!=Keys.active||!AccessPage.allowed(keys))throw new IOException("Mouse unavailable");
                    if(m.motion.add(dx,dy))m.icon.postOnAnimation(m.frame);
                    continue;
                }
                FutureTask<Boolean> action=new FutureTask<>(()->{
                    if(m!=live||keys!=Keys.active||!hub.running||!AccessPage.allowed(keys))return false;
                    if(stream&&op==2)m.flushMotion();
                    if(op==1)m.move(dx,dy);
                    return op!=2||m.click();
                });
                UI.post(action);
                if(!action.get(2,TimeUnit.SECONDS))throw new IOException(net.darremote.Lang.t("تعذّر تنفيذ أمر الماوس","Mouse command failed"));
                out.writeUTF("OK");out.flush();
            }
        }finally{UI.post(()->{if(live==m)clear();});}
    }
}

