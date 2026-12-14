package net.darremote.mobile;

import android.app.Dialog;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.atomic.*;
import net.darremote.*;
import static net.darremote.Lang.t;

final class TvViewer {
    final Main a;
    final String host,id;
    final Dialog dialog;
    final TextView status;
    final Picture screen;
    final Button zoomLabel,typeButton;
    android.app.AlertDialog editor;
    EditText field;
    int activeEditor,editing;
    boolean sending;
    final AtomicReference<TextRequest> textRequest=new AtomicReference<>();
    static final class TextRequest {
        final int target;final boolean submit;final String value;
        TextRequest(int target,boolean submit,String value){this.target=target;this.submit=submit;this.value=value;}
    }
    final boolean nativeKeys,reverse;
    boolean arrows;
    final AtomicReference<float[]> gesture=new AtomicReference<>();
    volatile Peer peer;
    volatile boolean closed;
    boolean enabled,shown;
    int width,height;
    TvViewer(Main a){
        this.a=a;host=a.host;id=a.code;nativeKeys=a.pairedNavigation();reverse=a.prefs.getBoolean("hand.reversed",true);
        dialog=new Dialog(a,android.R.style.Theme_Material_NoActionBar_Fullscreen);
        LinearLayout body=new LinearLayout(a);body.setOrientation(LinearLayout.VERTICAL);
        body.setBackgroundColor(0xff10182b);
        status=new TextView(a);status.setGravity(Gravity.CENTER);status.setTextColor(Common.ICE);status.setPadding(8,10,8,10);
        status.setText(t("افتح Dr Remote على التلفزيون ووافق على المشاركة","Open Dr Remote on TV and approve sharing"));
        body.addView(status,-1,-2);
        screen=new Picture(a);
        screen.setBackgroundColor(Color.BLACK);
        body.addView(screen,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout tools=new LinearLayout(a);
        tools.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        tools.setGravity(Gravity.CENTER);
        zoomButton(tools,"−",t("تصغير","Zoom out"),()->screen.zoom(.6666667f));
        zoomLabel=zoomButton(tools,"1×",t("إعادة ضبط التكبير","Reset zoom"),()->screen.zoom(0));
        zoomButton(tools,"+",t("تكبير","Zoom in"),()->screen.zoom(1.5f));
        Button nav=new Button(a);
        nav.setText(t("أسهم","D-pad"));nav.setTextSize(14);nav.setAllCaps(false);a.style(nav,Common.SOFT);
        nav.setOnClickListener(v->{
            arrows=!arrows;nav.setSelected(arrows);a.style(nav,arrows?Common.ICE:Common.SOFT);
            if(shown)hint();
        });
        tools.addView(nav,new LinearLayout.LayoutParams(a.dp(64),a.dp(48)));
        body.addView(tools,-1,-2);
        LinearLayout bar=new LinearLayout(a);
        bar.setPadding(a.dp(6),0,a.dp(6),a.dp(8));
        a.button(bar,t("رجوع","Back"),()->{if(shown)a.press("BACK");});
        a.button(bar,t("الرئيسية","Home"),()->{if(shown)a.press("HOME");});
        typeButton=a.button(bar,t("كتابة","Type"),()->openEditor());
        typeButton.setEnabled(false);
        Button stop=a.button(bar,t("إيقاف","Stop"),this::close);
        stop.setContentDescription(t("إيقاف عرض الشاشة","Stop sharing"));
        a.style(stop,0xff8c344b);body.addView(bar,-1,-2);
        SafeArea.apply(dialog.getWindow(),body);
        dialog.setContentView(body);
        dialog.setOnDismissListener(d->close());
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON|WindowManager.LayoutParams.FLAG_SECURE);
    }
    void hint(){
        if(arrows)status.setText(t("اسحب باتجاه السهم المطلوب • المس لاختيار الأيقونة","Swipe in the arrow direction • Tap an icon to select"));
        else status.setText(enabled?t("المس للاختيار • اسحب للتنقل أو حرّك الصورة المكبّرة","Tap to select • Swipe to navigate or pan when zoomed"):t("للمس فعّل إمكانية الوصول على التلفزيون","Enable TV Accessibility for touch control"));
    }
    private void openEditor(){
        if(closed||editor!=null||!shown||sending)return;
        editing=activeEditor;
        EditText input=new EditText(a);
        input.setSingleLine(true);input.setHint(t("اكتب هنا","Type here"));
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(1024)});
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH|
                android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        field=input;
        android.app.AlertDialog popup=new IconButton.Dialog(a)
            .setTitle(t("كتابة على التلفزيون","Type on TV"))
            .setView(input).setNegativeButton(t("إلغاء","Cancel"),null)
            .setPositiveButton(t("بحث","Search"),null).setNeutralButton(t("إرسال","Send"),null).create();
        editor=popup;
        popup.setOnDismissListener(d->{if(editor==popup){editor=null;field=null;}});
        popup.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        popup.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE|WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        input.setOnEditorActionListener((v,action,event)->{
            if(action==android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH||action==android.view.inputmethod.EditorInfo.IME_ACTION_DONE||
              (event!=null&&event.getKeyCode()==KeyEvent.KEYCODE_ENTER&&event.getAction()==KeyEvent.ACTION_DOWN)){
                sendText(true);return true;
            }return false;
        });
        input.requestFocus();popup.show();
        popup.getButton(-1).setOnClickListener(v->sendText(true));
        popup.getButton(-3).setOnClickListener(v->sendText(false));
        input.post(()->{if(editor==popup)a.getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(input,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);});
    }
    private void sendText(boolean submit){
        if(closed||field==null||sending)return;
        if(activeEditor!=editing){
            field.setError(t("اختار خانة الكتابة على التلفزيون وافتح كتابة من جديد","Select a text field on TV and reopen Type"));return;
        }
        sending=true;
        textRequest.set(new TextRequest(editing,submit,field.getText().toString()));
    }
    private void editorState(int current,int reply,TextRequest request){
        boolean arrived=current!=0&&current!=activeEditor;
        activeEditor=current;
        if(editor!=null&&editing==0&&current!=0)editing=current;
        typeButton.setEnabled(shown);
        a.style(typeButton,current!=0?Common.ICE:Common.SOFT);
        if(request!=null){
            sending=false;
            if((reply&16)!=0){
                if(field!=null)field.setError(t("تعذّرت الكتابة. اختار خانة البحث على الشاشة","Select the search field on TV and retry"));
            }else{
                if(editor!=null)editor.dismiss();
                if(request.submit&&(reply&32)==0)
                    Toast.makeText(a,t("تم إرسال النص. أكّد البحث على التلفزيون لو لزم","Text sent. Confirm search on TV if needed."),Toast.LENGTH_SHORT).show();
            }
        }else if(arrived&&shown&&editor==null)openEditor();
    }
    void show(){
        a.prepareViewer();
        dialog.show();
        dialog.getWindow().setLayout(-1,-1);
        new Thread(this::read,"TVViewer").start();
    }
    Button zoomButton(LinearLayout row,String text,String description,Runnable action){
        Button b=new Button(a);b.setText(text);b.setAllCaps(false);b.setContentDescription(description);
        b.setTextSize(19);a.style(b,Common.SOFT);b.setOnClickListener(v->action.run());
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(a.dp(64),a.dp(48));
        lp.setMargins(a.dp(4),a.dp(4),a.dp(4),a.dp(4));row.addView(b,lp);return b;
    }
    final class Picture extends View {
        Bitmap bitmap;
        final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
        final RectF dest=new RectF();
        final Viewport vp=new Viewport();
        final ScaleGestureDetector pinch;
        final int slop;
        float x0,y0,lastX,lastY;
        long start;
        boolean multi,moved;
        float[] down;
        Picture(Main context){
            super(context);
            slop=ViewConfiguration.get(context).getScaledTouchSlop();
            pinch=new ScaleGestureDetector(context,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
                @Override public boolean onScale(ScaleGestureDetector detector){
                    vp.scale(detector.getScaleFactor(),detector.getFocusX(),detector.getFocusY());
                    refresh();return true;
                }
            });
            pinch.setQuickScaleEnabled(false);
        }
        void zoom(float factor){
            if(bitmap==null)return;
            if(factor==0)vp.reset();else vp.scale(factor,getWidth()*.5f,getHeight()*.5f);
            refresh();
        }
        void refresh(){
            zoomLabel.setText(vp.zoom==1?"1×":String.format(java.util.Locale.US,"%.1f×",vp.zoom));
            invalidate();
        }
        void setFrame(Bitmap frame){
            if(frame!=null&&(bitmap==null||bitmap.getWidth()!=frame.getWidth()||bitmap.getHeight()!=frame.getHeight())){
                vp.fit(getWidth(),getHeight(),frame.getWidth(),frame.getHeight());refresh();
            }
            bitmap=frame;invalidate();
        }
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
            if(bitmap!=null){vp.fit(w,h,bitmap.getWidth(),bitmap.getHeight());refresh();}
        }
        @Override protected void onDraw(Canvas canvas){
            if(bitmap==null)return;
            dest.set(vp.left,vp.top,vp.left+vp.width(),vp.top+vp.height());
            canvas.drawBitmap(bitmap,null,dest,paint);
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            if(closed||bitmap==null)return false;
            pinch.onTouchEvent(e);
            float x=e.getX(),y=e.getY();
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    multi=moved=false;x0=lastX=x;y0=lastY=y;
                    down=vp.map(x,y);start=e.getEventTime();break;
                case MotionEvent.ACTION_CANCEL:
                case MotionEvent.ACTION_POINTER_DOWN:
                case MotionEvent.ACTION_POINTER_UP:
                    multi=true;down=null;break;
                case MotionEvent.ACTION_MOVE:
                    if(multi||e.getPointerCount()>1)break;
                    if(Math.hypot(x-x0,y-y0)>slop)moved=true;
                    if(moved&&vp.zoom>1&&!arrows){vp.pan(x-lastX,y-lastY);invalidate();}
                    lastX=x;lastY=y;break;
                case MotionEvent.ACTION_UP:
                    if((!enabled&&!arrows)||multi||down==null)break;
                    float[] end=vp.map(x,y);
                    if((moved||Math.hypot(x-x0,y-y0)>slop)&&arrows){
                        String key=ViewWire.direction(x-x0,y-y0,false);
                        if(!key.isEmpty())a.navigateTouch(key,1);
                        down=null;break;
                    }
                    if(end==null&&moved)end=vp.map(Math.max(vp.left,Math.min(vp.left+vp.width()-.01f,x)),Math.max(vp.top,Math.min(vp.top+vp.height()-.01f,y)));
                    if(end==null||!enabled)break;
                    if(!moved&&Math.hypot(x-x0,y-y0)<=slop){
                        gesture.set(new float[]{down[0],down[1],down[0],down[1],0});
                        performClick();
                    }else if(vp.zoom==1){
                        gesture.set(new float[]{down[0],down[1],end[0],end[1],Math.max(100,Math.min(750,e.getEventTime()-start))});
                    }
                    down=null;break;
            }
            return true;
        }
        @Override public boolean performClick(){super.performClick();return true;}
    }
    void close(){
        if(closed)return;
        closed=true;textRequest.set(null);if(editor!=null)editor.dismiss();dialog.dismiss();screen.setFrame(null);
        Peer channel=peer;
        if(channel!=null)new Thread(()->{try{channel.close();}catch(Exception ignored){}}).start();
    }
    void read(){
        try{
            if(!Peer.supports(host,id,"TEXT1"))throw new IOException(t("تأكد من الاتصال وحدّث تطبيق التلفزيون إلى 2.0.10","Check connection and update the TV app to 2.0.10"));
            if(closed)return;
            try(Peer p=new Peer(host,id,"VIEW1",nativeKeys?"NAV1 TEXT1":"TEXT1")){
                peer=p;if(closed)return;
                p.socket.setTcpNoDelay(true);p.socket.setSoTimeout(68000);p.ok();
                p.socket.setSoTimeout(9000);
                long start=SystemClock.elapsedRealtime();boolean received=false;
                while(!closed){
                    TextRequest request=textRequest.getAndSet(null);
                    float[] g=request==null?gesture.getAndSet(null):null;
                    p.out.writeByte(request!=null?3:g==null?0:1);
                    if(request!=null){p.out.writeInt(request.target);p.out.writeBoolean(request.submit);p.out.writeUTF(request.value);}
                    if(g!=null){for(int j=0;j<4;j++)p.out.writeFloat(g[j]);p.out.writeShort((int)g[4]);}
                    p.out.flush();
                    int result=p.in.readUnsignedByte();int current=p.in.readInt();boolean control=(result&3)!=0;
                    if(result==2&&g!=null&&g[4]>0&&nativeKeys){
                        a.runOnUiThread(()->{
                            if(closed||!id.equals(a.code)||!host.equals(a.host))return;
                            String key=ViewWire.direction((g[2]-g[0])*width,(g[3]-g[1])*height,reverse);
                            if(!key.isEmpty())a.navigateTouch(key,1);
                        });
                    }
                    int size=p.in.readInt();
                    if(size<0||size>ViewWire.MAX)throw new IOException();
                    byte[] bytes=new byte[size];p.in.readFully(bytes);
                    Bitmap image=null;
                    if(size>0){
                        BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;
                        BitmapFactory.decodeByteArray(bytes,0,size,opts);
                        if(opts.outWidth<1||opts.outHeight<1||opts.outWidth>1024||opts.outHeight>1024)throw new IOException();
                        image=BitmapFactory.decodeByteArray(bytes,0,size);
                        if(image==null)throw new IOException();
                        received=true;
                    }
                    if(!received&&SystemClock.elapsedRealtime()-start>9000)throw new IOException(t("لم تصل صورة من التلفزيون","TV sent no picture"));
                    final Bitmap frame=image;
                    a.runOnUiThread(()->{
                        if(closed)return;
                        if(!host.equals(a.host)||!id.equals(a.code)){close();return;}
                        if(frame!=null){width=frame.getWidth();height=frame.getHeight();screen.setFrame(frame);}
                        if(width>0&&(!shown||enabled!=control)){
                            shown=true;enabled=control;
                            hint();
                        }
                        if(shown&&(!typeButton.isEnabled()||current!=activeEditor||request!=null))editorState(current,result,request);
                    });
                }
            }
        }catch(Exception ex){
            a.runOnUiThread(()->{
                if(closed)return;
                close();
                if(ex instanceof EOFException||ex instanceof java.net.SocketException)a.msg(t("انتهى عرض التلفزيون","TV viewing ended"));else a.fail(ex);
            });
        }
    }
}
