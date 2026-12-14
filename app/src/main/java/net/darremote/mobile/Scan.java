package net.darremote.mobile;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.hardware.Camera;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.util.*;

@SuppressWarnings("deprecation")
public class Scan extends Activity implements TextureView.SurfaceTextureListener {
    private Camera camera;
    private TextureView preview;
    private SeekBar slider;
    private Button ratio,minus,plus;
    private boolean scanning,active;
    private float zoom=1,hardware=1,aspect=1;
    private List<Integer> steps;
    private int index;
    private final java.util.concurrent.ExecutorService worker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private Button control(LinearLayout row,String text,String desc,Runnable action,int width){
        Button b=width==96?new net.darremote.IconButton(this):new Button(this);b.setText(text);b.setContentDescription(desc);b.setTextSize(17);
        b.setPadding(0,0,0,0);b.setTextColor(0xff70ecd7);b.setBackgroundResource(android.R.drawable.list_selector_background);
        b.setOnClickListener(v->action.run());row.addView(b,dp(width),dp(48));return b;
    }
    public void onCreate(Bundle b){
        super.onCreate(b);
        if(b!=null)zoom=b.getFloat("zoom",1);
        LinearLayout layout=new LinearLayout(this);layout.setOrientation(1);layout.setGravity(Gravity.CENTER);
        layout.setBackgroundColor(0xff0b1020);net.darremote.SafeArea.apply(getWindow(),layout);
        TextView label=new TextView(this);
        label.setText(net.darremote.Lang.t("وسّط كود الشاشة وكبّر بإصبعين أو بالشريط","Center the QR code. Pinch or use the slider to zoom."));
        label.setTextSize(16);label.setTextColor(0xfff5f6ff);label.setGravity(17);label.setPadding(dp(8),dp(10),dp(8),dp(10));
        layout.addView(label);
        preview=new TextureView(this);preview.setSurfaceTextureListener(this);
        layout.addView(preview,new LinearLayout.LayoutParams(-1,0,1));
        ScaleGestureDetector pinch=new ScaleGestureDetector(this,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
            public boolean onScale(ScaleGestureDetector g){adjust(zoom*g.getScaleFactor());return true;}
        });
        preview.setOnTouchListener((v,event)->{pinch.onTouchEvent(event);return true;});
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER);bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        minus=control(bar,"−",net.darremote.Lang.t("تصغير","Zoom out"),()->adjust(zoom-.5f),48);
        slider=new SeekBar(this);slider.setMax(100);slider.setContentDescription(net.darremote.Lang.t("درجة التكبير","Zoom level"));
        slider.setProgressTintList(android.content.res.ColorStateList.valueOf(0xff70ecd7));
        slider.setThumbTintList(android.content.res.ColorStateList.valueOf(0xff70ecd7));
        bar.addView(slider,new LinearLayout.LayoutParams(0,dp(48),1));
        plus=control(bar,"+",net.darremote.Lang.t("تكبير","Zoom in"),()->adjust(zoom+.5f),48);
        ratio=control(bar,"1×",net.darremote.Lang.t("إعادة التكبير للوضع الطبيعي","Reset zoom"),()->adjust(1),62);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int p,boolean user){if(user)adjust(1+p/20f);}
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
        });
        layout.addView(bar,-1,-2);
        control(layout,net.darremote.Lang.t("رجوع","Back"),net.darremote.Lang.t("رجوع","Back"),this::finish,96);
        setContentView(layout);adjust(zoom);
    }
    protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putFloat("zoom",zoom);}
    void adjust(float value){
        zoom=Math.max(1f,Math.min(6f,value));
        if(camera!=null&&steps!=null){
            int next=0;
            while(next+1<steps.size()&&steps.get(next+1)<=Math.round(zoom*100))next++;
            if(index!=next)try{
                Camera.Parameters p=camera.getParameters();p.setZoom(next);camera.setParameters(p);
                index=next;hardware=steps.get(next)/100f;
            }catch(RuntimeException ignored){steps=null;}
        }
        ratio.setText(String.format(Locale.US,"%.1f×",zoom));
        slider.setProgress(Math.round((zoom-1)*20));
        minus.setEnabled(zoom>1f);plus.setEnabled(zoom<6f);
        transform();
    }
    void transform(){
        int w=preview.getWidth(),h=preview.getHeight();if(w==0||h==0)return;
        float fill=aspect*h/w,extra=zoom/hardware;
        Matrix m=new Matrix();
        m.setScale(Math.max(1f,fill)*extra,Math.max(1f,1f/fill)*extra,w/2f,h/2f);
        preview.setTransform(m);
    }
    public void onSurfaceTextureAvailable(SurfaceTexture t,int w,int h){start();}
    public void onSurfaceTextureSizeChanged(SurfaceTexture t,int w,int h){transform();}
    public void onSurfaceTextureUpdated(SurfaceTexture t){}
    public boolean onSurfaceTextureDestroyed(SurfaceTexture t){stop();return true;}
    public void onResume(){super.onResume();active=true;start();}
    public void onPause(){active=false;stop();super.onPause();}
    public void onDestroy(){worker.shutdownNow();super.onDestroy();}
    void stop(){Camera c=camera;camera=null;steps=null;hardware=1;index=0;if(c!=null){c.setPreviewCallback(null);c.release();}}
    void start(){
        if(!active||!preview.isAvailable()||camera!=null)return;
        try{
            Camera.CameraInfo info=new Camera.CameraInfo();
            int lens=0;
            for(int i=0;i<Camera.getNumberOfCameras();i++){Camera.getCameraInfo(i,info);if(info.facing==0){lens=i;break;}}
            Camera.getCameraInfo(lens,info);
            camera=Camera.open(lens);
            int rotation=getWindowManager().getDefaultDisplay().getRotation()*90;
            int orientation=info.facing==0?(info.orientation-rotation+360)%360:(360-(info.orientation+rotation)%360)%360;
            camera.setDisplayOrientation(orientation);
            Camera.Parameters p=camera.getParameters();
            if(p.getSupportedFocusModes().contains("continuous-picture"))p.setFocusMode("continuous-picture");
            for(Camera.Size s:p.getSupportedPreviewSizes())if(s.width==1280&&s.height==720)p.setPreviewSize(1280,720);
            camera.setParameters(p);
            Camera.Size size=camera.getParameters().getPreviewSize();
            aspect=orientation%180==0?size.width/(float)size.height:size.height/(float)size.width;
            if(p.isZoomSupported()){steps=p.getZoomRatios();index=p.getZoom();if(steps!=null)hardware=steps.get(index)/100f;}
            camera.setPreviewTexture(preview.getSurfaceTexture());
            camera.setPreviewCallback((bytes,c)->{
                if(bytes==null||scanning||c!=camera)return;
                scanning=true;
                byte[] y=Arrays.copyOf(bytes,size.width*size.height);
                float extra=zoom/hardware;
                worker.execute(()->{
                    String result=null;
                    try{result=ZoomReader.read(y,size.width,size.height,extra);}catch(Exception ignored){}
                    final String qr=result;
                    runOnUiThread(()->{
                        scanning=false;
                        if(qr==null||c!=camera||isFinishing())return;
                        setResult(RESULT_OK,new Intent().putExtra("qr",qr));finish();
                    });
                });
            });
            camera.startPreview();adjust(zoom);
        }catch(Exception e){stop();Toast.makeText(this,net.darremote.Lang.t("تعذّر فتح الكاميرا. استخدم رقم الشاشة","Could not open camera. Use the TV number."),1).show();finish();}
    }
}
