package net.darremote;
import android.app.*;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.text.*;
import android.text.style.ImageSpan;
import android.widget.Button;
import android.view.Gravity;

public final class IconButton extends Button {
    private boolean initialized;
    private Glyph settingsIcon;
    @Override protected void onDraw(Canvas canvas){
        if(settingsIcon==null){super.onDraw(canvas);return;}
        canvas.save();
        canvas.translate((getWidth()-settingsIcon.getBounds().width())*.5f,
                         (getHeight()-settingsIcon.getBounds().height())*.5f);
        settingsIcon.draw(canvas);
        canvas.restore();
    }
    public IconButton(Context context){
        super(context);
        setAllCaps(false);setGravity(Gravity.CENTER);
        setTextDirection(Lang.ar()?TEXT_DIRECTION_RTL:TEXT_DIRECTION_LTR);
        setMaxLines(1);setMinWidth(0);setMinimumWidth(0);
        initialized=true;
    }
    private float preferredSp=15;
    public void preferred(float sp){preferredSp=sp;requestLayout();}
    @Override protected void onMeasure(int w,int h){
        if(initialized && MeasureSpec.getMode(w)!=MeasureSpec.UNSPECIFIED && getText().length()>0){
            int room=MeasureSpec.getSize(w)-getCompoundPaddingLeft()-getCompoundPaddingRight()-4;
            if(room>0){
                android.util.DisplayMetrics metrics=getResources().getDisplayMetrics();
                TextPaint sample=new TextPaint(getPaint());
                float max=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,preferredSp,metrics);
                int limit=MeasureSpec.getSize(h)-getCompoundPaddingTop()-getCompoundPaddingBottom();
                if(MeasureSpec.getMode(h)!=MeasureSpec.UNSPECIFIED&&limit>0)max=Math.min(max,limit*.66f);
                int px=Math.max(1,(int)max);
                for(;px>1;px--){
                    sample.setTextSize(px);
                    if(Layout.getDesiredWidth(getText(),sample)<=room)break;
                }
                if(getTextSize()!=px)super.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,px);
            }
        }
        super.onMeasure(w,h);
    }
    @Override public void setText(CharSequence text,BufferType type){
        settingsIcon=null;
        if(!initialized||text==null||text.length()==0){super.setText(text,type);return;}
        String label=text.toString();
        String kind=kind(label.trim());
        boolean gear=label.equals("⚙");
        if(gear){
            super.setText("",BufferType.NORMAL);
            setContentDescription(Lang.t("الإعدادات","Settings"));
            settingsIcon=new Glyph(this,"gear",26);
            invalidate();return;
        }
        int size=label.length()>13?17:18;
        setContentDescription(label);
        super.setText(decorate(this,label,kind,size),BufferType.SPANNABLE);
    }
    static CharSequence decorate(Button target,String label,String kind,int size){
        Glyph icon=new Glyph(target,kind,size);
        SpannableStringBuilder s=new SpannableStringBuilder("\ufffc");
        if(!label.isEmpty())s.append("\u00a0").append(label);
        s.setSpan(new ImageSpan(icon,ImageSpan.ALIGN_BOTTOM){
            @Override public void draw(Canvas canvas,CharSequence text,int start,int end,float x,int top,int y,int bottom,Paint p){
                canvas.save();canvas.translate(x,y+(p.ascent()+p.descent()-icon.getBounds().height())/2);
                icon.draw(canvas);canvas.restore();
            }
        },0,1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }
    public static final class Dialog extends AlertDialog.Builder {
        public Dialog(Context context){super(context);}
        @Override public AlertDialog create(){
            AlertDialog d=super.create();
            d.setOnShowListener(ignore->{
                for(int id:new int[]{-1,-2,-3}){
                    Button b=d.getButton(id);
                    if(b==null||b.getText().length()==0)continue;
                    String label=b.getText().toString();
                    b.setAllCaps(false);
                    b.setMaxLines(1);
                    b.setAutoSizeTextTypeUniformWithConfiguration(9,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
                    b.setContentDescription(label);
                    b.setText(decorate(b,label,kind(label.trim()),16));
                }
            });
            return d;
        }
    }
    static String kind(String label){
        switch(label){
            case "ميديا":case "Media":case "تشغيل / إيقاف مؤقت":case "Play / Pause":return "play";
            case "إيقاف الميديا":case "Stop media":case "إيقاف عرض الشاشة":case "Stop sharing":return "stop";
            case "السابق":case "Previous":return "prev";
            case "التالي":case "Next":return "next";
            case "تقديم":case "Fast forward":return "ff";
            case "ترجيع":case "Rewind":return "rew";
            case "عرض شاشة التلفزيون":case "View TV screen":return "tv";
            case "مشاركة شاشة الموبايل":case "Mirror phone screen":return "cast";
            case "تشغيل فيديو أو صوت":case "Play video or audio":return "play";
            case "خيارات البث":case "Cast options":return "gear";
            case "⚙":return "gear";
            case "القائمة":case "Menu":return "menu";
            case "إيقاف كلي":case "Shut down":case "قائمة الإيقاف":case "Power menu":case "الطاقة":case "Power":return "power";
            case "Samsung Tizen  /  LG webOS":case "المصدر":case "Source":return "tv";
            case "الرئيسية":case "Home":return "home";
            case "رجوع":case "Back":return "back";
            case "ربط زر الباور مع Android TV":case "Pair Android TV power button":case "تشغيل":case "Wake":case "إيقاف التشغيل":case "Power off":case "محاولة الإيقاظ":case "Attempting to wake":return "power";
            case "تغيير الوضع":case "Switch mode":case "تبديل البث":case "Switch cast":return "switch";
            case "الريموت":case "Remote":return "remote";
            case "الملفات":case "Files":case "الملفات المستلمة":case "Received files":case "سجل الاستلام":case "Received history":case "فتح التنزيلات":case "Open downloads":case "فتح المجلد":case "Open folder":case "التنزيلات":case "Downloads":return "files";
            case "البث":case "Cast":case "عرض شاشة الموبايل على تطبيق التلفزيون":case "Mirror to Dr Remote on TV":case "عرض شاشة الموبايل عبر DLNA":case "Mirror via DLNA":case "إرسال ملف وسائط عبر DLNA":case "Send media via DLNA":case "العرض على تطبيق الشاشة":case "Use TV app":return "cast";
            case "الاتصال":case "Connect":case "الاتصال بعنوان IP":case "Connect by IP":case "إعداد عنوان MAC للإيقاظ":case "Set wake MAC address":case "اتصال":case "ربط":case "Pair":return "connect";
            case "مسح كود QR":case "Scan QR code":return "qr";
            case "بحث جديد":case "Search again":return "search";
            case "رقم الشاشة":case "TV number":return "hash";
            case "صوت −":case "Vol −":return "minus";
            case "كتم":case "Mute":case "صورة فقط":case "Video only":return "mute";
            case "صوت +":case "Vol +":case "مشاركة الصوت":case "Share audio":return "plus";
            case "كتابة":case "Type":case "لوحة المفاتيح":case "Keyboard":return "keyboard";
            case "إرسال ملفات":case "Send files":case "إرسال ملفات  ●":case "Send files  ●":return "send";
            case "استقبال ملفات":case "Receive files":case "استقبال ملفات  ●":case "Receive files  ●":return "receive";
            case "استئناف":case "Resume":case "تشغيل فيديو أو صوت على التلفزيون فقط":case "Play video or audio on TV only":case "البث بدون إشعار":case "Cast without notification":return "play";
            case "إيقاف البث":case "Stop casting":case "إيقاف الاستقبال والخروج":case "Stop receiving and exit":return "stop";
            case "جارٍ الإيقاف":case "Stopping":case "إيقاف مؤقت":case "Pause":return "pause";
            case "إعدادات إشعارات البث":case "Cast notification settings":case "تفعيل إشعارات البث":case "Enable cast notifications":case "طلب السماح":case "Ask for permission":return "bell";
            case "إمكانية الوصول   ·   مفعّلة":case "Accessibility   ·   On":case "إعدادات إمكانية الوصول":case "Accessibility settings":case "إمكانية الوصول":case "Accessibility":return "access";
            case "الأسهم":case "Arrows":case "تحريك المحتوى":case "Move content":case "تحريك الاختيار":case "Move selection":return "move";
            case "Touch":case "Swipe":return "hand";
            case "ماوس":case "Mouse":return "mouse";
            case "شاشة   ·   استقبال وتحكّم":case "TV   ·   Receive and control":case "إدارة الشاشات المحفوظة":case "Manage saved TVs":return "tv";
            case "موبايل   ·   ريموت وبث":case "Phone   ·   Remote and cast":return "phone";
            case "الأجهزة المسموح لها":case "Allowed devices":case "السماح مرة واحدة":case "Allow once":case "السماح دائمًا":case "Always allow":case "الخصوصية والأذونات":case "Privacy and permissions":case "Ad privacy":case "خصوصية الإعلانات":return "privacy";
            case "دليل البداية":case "Quick start":return "info";
            case "نعم":case "Yes":case "موافق":case "OK":case "أوافق":case "I agree":case "تمام":case "Done":return "ok";
            case "لا":case "No":case "إلغاء النقل":case "Cancel transfer":case "إلغاء":case "Cancel":case "إغلاق":case "Close":case "رفض":case "Decline":case "إلغاء السماح":case "Revoke":case "إلغاء انتظار النقل":case "Cancel waiting":case "نسيان الشاشة":case "Forget TV":return "close";
            default:
                if(label.startsWith("سرعة الماوس")||label.startsWith("Mouse speed"))return "speed";
                if(label.startsWith("السرعة")||label.startsWith("Speed"))return "speed";
                if(label.contains(" · ")||label.contains("  ·  "))return "tv";
                return "arrow";
        }
    }
    private static final class Glyph extends Drawable {
        private static Path makeGear(){
            Path outline=new Path();
            // Six rounded teeth. Each sector ends at the next sector's start.
            outline.moveTo(10,2.8f);
            float[] points={10,2.8f,10,1.7f,11.1f,1.7f,12.9f,1.7f,14,1.7f,14,2.8f,14,5.4f,16.7157f,6.968f,18.9674f,5.66795f};
            Matrix spin=new Matrix();
            for(int i=0;i<6;i++){
                spin.setRotate(i*60,12,12);
                float[] v=points.clone();spin.mapPoints(v);
                outline.quadTo(v[2],v[3],v[4],v[5]);outline.lineTo(v[6],v[7]);
                outline.quadTo(v[8],v[9],v[10],v[11]);
                outline.cubicTo(v[12],v[13],v[14],v[15],v[16],v[17]);
            }
            outline.close();return outline;
        }
        private static final Path gearOutline=makeGear();
        final Button owner;
        final String type;
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Glyph(Button owner,String type,int size){
            this.owner=owner;this.type=type;
            int px=Math.round(owner.getResources().getDisplayMetrics().density*size);
            setBounds(0,0,px,px);
            p.setStrokeWidth(1.95f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setStyle(Paint.Style.STROKE);
        }
        private void line(Canvas c,int... v){
            for(int i=2;i<v.length;i+=2)c.drawLine(v[i-2],v[i-1],v[i],v[i+1],p);
        }
        private void rect(Canvas c,int x,int y,int r,int b){c.drawRoundRect(x,y,r,b,2,2,p);}
        public void draw(Canvas c){
            c.save();c.scale(getBounds().width()/24f,getBounds().height()/24f);
            p.setColor(owner.getCurrentTextColor());
            switch(type){
            case "home":line(c,2,11,12,3,22,11);line(c,5,9,5,21,10,21,10,15,14,15,14,21,19,21,19,9);break;
            case "back":line(c,10,5,3,12,10,19);line(c,3,12,21,12);break;
            case "ok":line(c,4,12,9,17,20,6);break;
            case "close":line(c,5,5,19,19);line(c,5,19,19,5);break;
            case "power":c.drawArc(3,3,21,21,-52,284,false,p);line(c,12,2,12,11);break;
            case "prev":case "next":case "ff":case "rew":
                if(type.equals("prev")||type.equals("rew"))c.scale(-1,1,12,12);
                if(type.equals("prev")||type.equals("next")){line(c,4,5,16,12,4,19,4,5);line(c,19,5,19,19);}
                else{line(c,3,5,12,12,3,19,3,5);line(c,12,5,21,12,12,19,12,5);}break;
            case "play":line(c,6,3,20,12,6,21,6,3);break;
            case "pause":line(c,8,4,8,20);line(c,16,4,16,20);break;
            case "stop":rect(c,4,4,20,20);break;
            case "phone":rect(c,6,2,18,22);line(c,11,18,13,18);break;
            case "remote":rect(c,6,2,18,22);c.drawCircle(12,9,3,p);line(c,10,16,14,16);break;
            case "tv":rect(c,2,4,22,18);line(c,8,21,16,21);break;
            case "cast":line(c,2,9,2,4,22,4,22,19,15,19);for(int i:new int[]{2,6,10})c.drawArc(2-i,20-i,2+i,20+i,-90,90,false,p);break;
            case "connect":c.drawCircle(12,12,3,p);for(int i:new int[]{7,10}){c.drawArc(12-i,12-i,12+i,12+i,-43,86,false,p);c.drawArc(12-i,12-i,12+i,12+i,137,86,false,p);}break;
            case "files":line(c,2,5,9,5,12,8,22,8,22,20,2,20,2,5);break;
            case "search":c.drawCircle(10,10,7,p);line(c,15,15,21,21);break;
            case "qr":rect(c,3,3,9,9);rect(c,15,3,21,9);rect(c,3,15,9,21);line(c,15,15,18,15,18,18,21,18,21,21);line(c,15,20,15,21);break;
            case "hash":line(c,10,3,6,21);line(c,18,3,14,21);line(c,4,9,21,9);line(c,3,15,20,15);break;
            case "keyboard":rect(c,2,5,22,19);for(int i=5;i<=19;i+=4)for(int j=9;j<=12;j+=3)c.drawPoint(i,j,p);line(c,8,16,16,16);break;
            case "send":case "receive":
                line(c,3,16,3,21,21,21,21,16);line(c,12,3,12,16);
                if(type.equals("send"))line(c,6,9,12,3,18,9);else line(c,6,10,12,16,18,10);break;
            case "minus":case "plus":case "mute":
                line(c,2,9,6,9,12,4,12,20,6,15,2,15,2,9);
                if(type.equals("mute")){line(c,16,9,22,15);line(c,22,9,16,15);}
                else{line(c,16,12,22,12);if(type.equals("plus"))line(c,19,9,19,15);}break;
            case "mouse":rect(c,5,2,19,22);line(c,12,2,12,10);line(c,5,10,19,10);break;
            case "hand":line(c,3,13,5,12,9,16,9,4,11,2,13,4,13,10,16,9,21,12,20,21,10,21,3,13);break;
            case "move":line(c,12,2,12,22);line(c,2,12,22,12);line(c,9,5,12,2,15,5);line(c,9,19,12,22,15,19);line(c,5,9,2,12,5,15);line(c,19,9,22,12,19,15);break;
            case "bell":line(c,3,18,6,14,6,9,8,5,12,3,16,5,18,9,18,14,21,18,3,18);line(c,11,21,13,21);break;
            case "info":c.drawCircle(12,12,9,p);line(c,12,11,12,17);c.drawPoint(12,7,p);break;
            case "privacy":line(c,12,2,21,6,19,16,12,22,5,16,3,6,12,2);line(c,8,11,11,14,16,9);break;
            case "access":c.drawCircle(12,4,2,p);line(c,3,8,12,10,21,8);line(c,12,10,12,14,7,22);line(c,12,14,17,22);break;
            case "switch":line(c,3,8,21,8,16,3);line(c,21,16,3,16,8,21);break;
            case "speed":c.drawArc(2,5,22,25,180,180,false,p);line(c,12,16,17,10);line(c,5,19,19,19);break;
            case "menu":line(c,4,6,20,6);line(c,4,12,20,12);line(c,4,18,20,18);break;
            case "gear":
                p.setStrokeWidth(1.8f);
                c.drawPath(gearOutline,p);
                c.drawCircle(12,12,3.25f,p);break;

            default:line(c,5,12,19,12);line(c,13,6,19,12,13,18);
            }
            c.restore();
        }
        public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        public void setAlpha(int alpha){p.setAlpha(alpha);}
        public void setColorFilter(ColorFilter filter){p.setColorFilter(filter);}
    }
}

