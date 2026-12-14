package net.darremote.tv;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.hardware.display.*;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.*;
import android.os.*;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import android.accessibilityservice.GestureDescription;
import java.io.*;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import net.darremote.*;
import static net.darremote.Lang.t;

public final class TvShare extends Service {
    private static final Handler ui=new Handler(Looper.getMainLooper());
    private static final AtomicReference<Session> current=new AtomicReference<>();
    private static final AtomicInteger counter=new AtomicInteger(5100);
    private Session owned;
    static boolean awaiting(){Session s=current.get();return s!=null&&!s.running&&!s.closed;}
    static boolean active(){Session s=current.get();return s!=null&&s.running;}
    static void revoke(String key){Session s=current.get();if(s!=null&&s.grantId.equals(key))s.finish();}
    static void end(){Session s=current.get();if(s!=null)s.finish();}
    public IBinder onBind(Intent i){return null;}
    static final class Session{
        int limit=960;
        String audioKey="";
        boolean checked;
        final AtomicReference<Socket> sound=new AtomicReference<>();
        final int id=counter.incrementAndGet();
        final CompletableFuture<Boolean> answer=new CompletableFuture<>();
        final Socket socket;
        final String auth,grantId;
        boolean nativeKeys,typing,remember;
        final TvEditor editor=new TvEditor();
        volatile boolean running,closed;
        volatile long lastRequest;
        final Runnable watchdog=new Runnable(){
            public void run(){
                if(!running)return;
                if(SystemClock.elapsedRealtime()-lastRequest>10000){finish();return;}
                ui.postDelayed(this,2000);
            }
        };
        AlertDialog prompt;
        MediaProjection projection;
        ImageReader reader;
        VirtualDisplay display;
        int w,h,width,height;
        TvShare service;
        Session(Socket socket,String auth)throws Exception{this.socket=socket;this.auth=auth;this.grantId=Grants.id(auth);}
        synchronized void finish(){
            if(closed)return;
            closed=true;
            boolean live=running;running=false;answer.complete(false);
            if(live)new Thread(()->{try{socket.close();}catch(Exception ignored){}
                Socket a=sound.getAndSet(null);if(a!=null)try{a.close();}catch(Exception ignored){}}).start();
            ui.post(()->{
                if(prompt!=null&&prompt.isShowing())prompt.dismiss();
                if(display!=null)display.release();
                if(reader!=null)reader.close();
                if(projection!=null)projection.stop();
                if(service!=null){service.stopForeground(true);service.stopSelf();}
                current.compareAndSet(this,null);
            });
        }
        void ask(Main a){
            try{showConsent(a);}catch(RuntimeException e){finish();}
        }
        void showConsent(Main a){
            if(closed||Approval.current()!=a||a.isFinishing()||a.shareRequest!=0){finish();return;}
            if(Grants.always(a,grantId)){requestProjection(a,false);return;}
            boolean saved=Grants.store(a).contains(grantId);
            String peer=Grants.store(a).getString(grantId,"")+"  "+socket.getInetAddress().getHostAddress();
            AlertDialog.Builder choice=new AlertDialog.Builder(a).setTitle(audioKey.isEmpty()?t("مشاركة الشاشة والتحكم؟","Share screen and allow control?"):t("مشاركة الشاشة وصوت الميديا والتحكم؟","Share screen, media audio and control?"))
                .setMessage(peer+"\n"+t("الجهاز ده هيشوف الشاشة ويقدر يتحكم فيها. اقفل أي معلومات خاصة. ","This device can see and control the TV. Close sensitive content. ")+
                    (saved?t("السماح دائمًا يخص Dr Remote فقط. قد يطلب أندرويد التأكيد كل مرة. يمكنك إلغاؤه من الأجهزة المسموح لها.","Always allow skips this app prompt only. Android can still ask. Revoke under Allowed devices."):
                    t("الاقتران مؤقت. للسماح دائمًا اختار الاقتران الدائم أولًا.","Pair permanently to enable Always allow.")))
                .setNegativeButton(t("رفض","Decline"),(d,i)->finish())
                .setPositiveButton(t("مرة واحدة","Just once"),(d,i)->requestProjection(a,false))
                .setOnCancelListener(d->finish());
            if(saved)choice.setNeutralButton(t("السماح دائمًا","Always allow"),(d,i)->requestProjection(a,true));
            prompt=choice.show();prompt.getButton(-2).requestFocus();
        }
        void requestProjection(Main a,boolean save){
            if(closed||!Grants.acceptId(a,grantId)){finish();return;}
            try{
                remember=save;
                if(!audioKey.isEmpty()&&!checked&&Build.VERSION.SDK_INT>=29&&a.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=0){
                    checked=true;a.audioRequest=id;
                    a.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},4951);
                    return;
                }
                a.shareRequest=id;
                a.startActivityForResult(a.getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(),id);
            }catch(Exception ex){a.shareRequest=0;finish();}
        }
        boolean touch(float x,float y,float u,float v,int millis,boolean direct,CompletableFuture<Boolean> done){
            Keys k=Keys.active;
            if(!running||!Grants.acceptId(service,grantId)||k==null||!AccessPage.allowed(k)||!ViewWire.point(x,y)||!ViewWire.point(u,v))return false;
            android.util.DisplayMetrics metrics=new android.util.DisplayMetrics();
            k.getSystemService(WindowManager.class).getDefaultDisplay().getRealMetrics(metrics);
            int width=metrics.widthPixels,height=metrics.heightPixels;
            if(millis==0&&!direct){
                android.view.accessibility.AccessibilityNodeInfo root=k.getRootInActiveWindow();
                if(root!=null){
                    try{
                        if(ViewTap.click(root,Math.round(x*(width-1)),Math.round(y*(height-1)))){
                            done.complete(true);return true;
                        }
                    }finally{root.recycle();}
                }
            }
            Path path=new Path();path.moveTo(x*(width-1),y*(height-1));
            if(millis>0)path.lineTo(u*(width-1),v*(height-1));
            return k.dispatchGesture(new GestureDescription.Builder().addStroke(
                new GestureDescription.StrokeDescription(path,0,millis==0?60:Math.min(750,Math.max(100,millis)))).build(),new android.accessibilityservice.AccessibilityService.GestureResultCallback(){
                    public void onCompleted(GestureDescription gesture){done.complete(true);}
                    public void onCancelled(GestureDescription gesture){done.complete(false);}
                },ui);
        }
        void stream(DataInputStream in,DataOutputStream out)throws Exception{
            socket.setSoTimeout(6000);socket.setTcpNoDelay(true);
            out.writeUTF("OK");out.flush();
            Bitmap padded=null;
            ByteArrayOutputStream jpeg=new ByteArrayOutputStream(150000);
            long next=0;
            try{
                while(running){
                    int cmd=in.readUnsignedByte();lastRequest=SystemClock.elapsedRealtime();
                    if(cmd==2||!Grants.acceptId(service,grantId)||!running)return;
                    boolean control=Keys.active!=null&&AccessPage.allowed(service);
                    boolean useKeys=false;
                    int textStatus=0;
                    if(cmd==1||cmd==4){
                        float x=in.readFloat(),y=in.readFloat(),u=in.readFloat(),v=in.readFloat();
                        int ms=in.readUnsignedShort();
                        if(cmd==1&&ms>0&&control&&ViewWire.point(x,y)&&ViewWire.point(u,v)&&Hand.needsArrows(Keys.active)){
                            if(nativeKeys)useKeys=true;
                            else{
                                String key=ViewWire.direction((u-x)*width,(v-y)*height,true);
                                FutureTask<Boolean> step=new FutureTask<>(()->running&&Keys.active!=null&&!key.isEmpty()&&Keys.active.press(key,""));
                                ui.post(step);control=step.get(1,TimeUnit.SECONDS);
                            }
                        }else{
                            CompletableFuture<Boolean> done=new CompletableFuture<>();
                            FutureTask<Boolean> job=new FutureTask<>(()->touch(x,y,u,v,ms,cmd==4,done));
                            ui.post(job);
                            try{control=job.get(1300,TimeUnit.MILLISECONDS)&&done.get(1250,TimeUnit.MILLISECONDS);}
                            catch(Exception error){job.cancel(false);control=false;}
                        }
                    }else if(cmd==3&&typing){
                        int target=in.readInt();boolean submit=in.readBoolean();String value=in.readUTF();
                        if(value.length()>1024)return;
                        FutureTask<Integer> job=new FutureTask<>(()->running&&Grants.acceptId(service,grantId)?
                            editor.replace(target,value,submit):16);
                        ui.post(job);
                        try{textStatus=job.get(2,TimeUnit.SECONDS);}finally{job.cancel(false);}
                    }else if(cmd!=0)return;
                    long wait=next-SystemClock.elapsedRealtime();if(wait>0)Thread.sleep(wait);
                    next=SystemClock.elapsedRealtime()+(limit>960?50:100);
                    jpeg.reset();
                    try(Image image=reader.acquireLatestImage()){
                        if(image!=null){
                            Image.Plane plane=image.getPlanes()[0];
                            int stride=plane.getRowStride()/4;
                            if(plane.getPixelStride()!=4||stride<w)throw new IOException();
                            if(padded==null)padded=Bitmap.createBitmap(stride,h,Bitmap.Config.ARGB_8888);
                            ByteBuffer buf=plane.getBuffer();
                            if(buf.remaining()<padded.getByteCount()){
                                ByteBuffer aligned=ByteBuffer.allocateDirect(padded.getByteCount());
                                aligned.put(buf);aligned.rewind();buf=aligned;
                            }
                            padded.copyPixelsFromBuffer(buf);
                            Bitmap frame=stride==w?padded:Bitmap.createBitmap(padded,0,0,w,h);
                            for(int quality=limit==1920?92:limit==1280?85:70;quality>=24;quality-=12){
                                jpeg.reset();frame.compress(Bitmap.CompressFormat.JPEG,quality,jpeg);
                                if(jpeg.size()<=ViewWire.MAX)break;
                            }
                            if(frame!=padded)frame.recycle();
                        }
                    }
                    if(!running||jpeg.size()>ViewWire.MAX)return;
                    int field=typing&&control?editor.poll():0;
                    int reason=Keys.active==null?32:!AccessPage.allowed(service)?64:0;
                    out.writeByte((useKeys?2:control?1:0)|textStatus|reason);
                    if(typing)out.writeInt(field);
                    out.writeInt(jpeg.size());jpeg.writeTo(out);out.flush();
                }
            }finally{if(padded!=null)padded.recycle();}
        }
    }
    static void serve(Context c,String auth,Socket socket,DataInputStream in,DataOutputStream out,boolean nativeKeys,boolean typing,int limit,String audioKey)throws Exception{
        Main a=Approval.current();
        if(a==null||a.playing)throw new IOException(t("افتح Dr Remote على التلفزيون أولًا","Open Dr Remote on TV first"));
        Session s=new Session(socket,auth);s.limit=limit;s.audioKey=audioKey;s.nativeKeys=nativeKeys;s.typing=typing;
        if(!current.compareAndSet(null,s))throw new IOException(t("هناك طلب عرض آخر","Another viewer is active"));
        try{
            ui.post(()->s.ask(a));
            // The viewer writes its first frame request only after OK.
            socket.setSoTimeout(300);
            long deadline=SystemClock.elapsedRealtime()+60000;
            while(!s.answer.isDone()&&SystemClock.elapsedRealtime()<deadline){
                try{in.read();return;}catch(java.net.SocketTimeoutException waiting){}
            }
            if(!s.answer.getNow(false)||!s.running||!Grants.accept(c,auth))throw new IOException(t("لم تتم الموافقة على العرض أو تعذّر بدء المشاركة","Sharing was declined, timed out or unavailable"));
            try{s.stream(in,out);}catch(Exception ignored){}
        }finally{s.finish();}
    }
    static void permission(Main a,int id){
        Session s=current.get();
        if(s!=null&&id==s.id&&!s.closed)s.requestProjection(a,s.remember);
    }
    static void sound(Context c,String auth,Socket socket,DataOutputStream out,String tag)throws Exception{
        Session s=current.get();
        if(s==null||!s.running||tag.length()!=36||!s.audioKey.equals(tag)||!s.auth.equals(auth)||!s.sound.compareAndSet(null,socket))throw new IOException("Session unavailable");
        try{
            if(Build.VERSION.SDK_INT<29||c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=0){
                out.writeUTF("NO_PERMISSION");out.flush();return;
            }
            if(s.running)TvAudio.send(c,s,socket,out);
        }finally{s.sound.compareAndSet(socket,null);}
    }
    static void result(Main a,int id,int code,Intent data){
        Session s=current.get();
        if(s==null||s.id!=id||s.closed)return;
        if(code!=Activity.RESULT_OK||data==null){s.finish();return;}
        try{a.startForegroundService(new Intent(a,TvShare.class).putExtra("id",id).putExtra("grant",data));}
        catch(Exception e){s.finish();}
    }
    public int onStartCommand(Intent i,int flags,int startId){
        Session s=current.get();
        if(s==null||i==null||s.closed||s.id!=i.getIntExtra("id",-1)){if(owned==null)stopSelf();return START_NOT_STICKY;}
        if("stop".equals(i.getAction())){s.finish();return START_NOT_STICKY;}
        owned=s;s.service=this;
        try{
            NotificationManager nm=getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("tv_view","TV screen sharing",NotificationManager.IMPORTANCE_LOW));
            PendingIntent stop=PendingIntent.getService(this,s.id,new Intent(this,TvShare.class).setAction("stop").putExtra("id",s.id),PendingIntent.FLAG_IMMUTABLE);
            startForeground(7017,new Notification.Builder(this,"tv_view").setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentTitle(s.audioKey.isEmpty()?t("Dr Remote • مشاركة شاشة التلفزيون","Dr Remote • Sharing TV screen"):t("Dr Remote • مشاركة الشاشة وطلب صوت الميديا","Dr Remote • Screen and media audio requested"))
                .setOngoing(true).addAction(android.R.drawable.ic_media_pause,t("إيقاف","Stop"),stop).build());
            Intent grant=i.getParcelableExtra("grant");
            s.projection=getSystemService(MediaProjectionManager.class).getMediaProjection(Activity.RESULT_OK,grant);
            s.projection.registerCallback(new MediaProjection.Callback(){public void onStop(){s.finish();}},ui);
            DisplayMetrics m=new DisplayMetrics();getSystemService(WindowManager.class).getDefaultDisplay().getRealMetrics(m);
            s.width=m.widthPixels;s.height=m.heightPixels;
            float factor=Math.min(1f,(float)s.limit/Math.max(s.width,s.height));
            s.w=Math.round(s.width*factor);s.h=Math.round(s.height*factor);
            s.reader=ImageReader.newInstance(s.w,s.h,PixelFormat.RGBA_8888,3);
            s.display=s.projection.createVirtualDisplay("Dr Remote TV",s.w,s.h,m.densityDpi,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,s.reader.getSurface(),null,null);
            if(s.display==null||s.closed)throw new IOException();
            if(s.remember&&!s.closed)Grants.remember(this,s.grantId);
            synchronized(s){
                if(s.closed)throw new IOException();
                s.lastRequest=SystemClock.elapsedRealtime();s.running=true;ui.postDelayed(s.watchdog,2000);s.answer.complete(true);
            }
        }catch(Exception e){s.finish();}
        return START_NOT_STICKY;
    }
    public void onDestroy(){if(owned!=null)owned.finish();super.onDestroy();}
}
