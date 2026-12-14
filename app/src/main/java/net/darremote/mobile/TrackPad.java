package net.darremote.mobile;

import android.view.*;
import android.widget.*;
import java.util.ArrayDeque;
import java.util.concurrent.*;
import net.darremote.Common;
import net.darremote.Lang;
import net.darremote.PointerMotion;
import net.darremote.HandSteps;

final class TrackPad {
    final Main a;
    final FrameLayout arrows;
    final TextView surface;
    final Button[] modes=new Button[4];
    final LinearLayout media;
    private int mode;
    private final Button mouseRate;
    private int mouseSpeed;
    private long previousTime;
    private boolean multiple;
    private boolean cancelled;
    private final HandSteps steps=new HandSteps();
    private boolean reversed;
    private int speed;
    private final LinearLayout settings;
    private final Button direction,rate;
    private HandSession handLink;
    private CharSequence mouseHelp;
    private Session current;
    private float lastX,lastY,startX,startY;
    private long lastTap;
    private float tapX,tapY;
    private boolean moved;
    TrackPad(Main activity,FrameLayout pad,int size){
        a=activity;arrows=pad;
        surface=new TextView(a);
        surface.setText(net.darremote.Lang.t("لوحة اللمس\n\nاسحب لتحريك المؤشر\nالمس مرتين للاختيار","Touchpad\n\nSwipe to move the pointer\nDouble tap to select"));
        surface.setTextSize(17);surface.setGravity(Gravity.CENTER);
        surface.setTextColor(Common.ICE);surface.setBackground(a.box(0xff142d39,25,Common.ICE));
        surface.setVisibility(View.GONE);surface.setOnTouchListener(this::touch);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,a.dp(size));
        lp.setMargins(a.dp(5),a.dp(10),a.dp(5),a.dp(3));a.page.addView(surface,lp);
        media=new LinearLayout(a);media.setOrientation(LinearLayout.VERTICAL);media.setGravity(Gravity.CENTER);
        media.setBackground(a.box(0xff161e37,24,0xff536285));
        a.page.addView(media,new LinearLayout.LayoutParams(-1,a.dp(size)));
        LinearLayout transport=mediaRow();
        mediaButton(transport,"PREV","السابق","Previous");
        mediaButton(transport,"TOGGLE","تشغيل / إيقاف مؤقت","Play / Pause");
        mediaButton(transport,"NEXT","التالي","Next");
        LinearLayout seek=mediaRow();
        mediaButton(seek,"REW","ترجيع","Rewind");
        mediaButton(seek,"STOP","إيقاف الميديا","Stop media");
        mediaButton(seek,"FF","تقديم","Fast forward");
        LinearLayout bar=a.row();bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        mouseHelp=surface.getText();
        String[] names={net.darremote.Lang.t("الأسهم","Arrows"),net.darremote.Lang.t("Touch","Touch"),net.darremote.Lang.t("ماوس","Mouse"),net.darremote.Lang.t("ميديا","Media")};
        for(int i=0;i<modes.length;i++){
            final int n=i;
            Button b=modes[i]=a.button(bar,names[i],()->select(n));
            b.setTextSize(13);b.setPadding(0,0,0,0);b.setMaxLines(1);((net.darremote.IconButton)b).preferred(14);
            LinearLayout.LayoutParams t=new LinearLayout.LayoutParams(0,a.dp(44),1);
            t.setMargins(a.dp(3),a.dp(3),a.dp(3),a.dp(2));b.setLayoutParams(t);
        }
        reversed=a.prefs.getBoolean("hand.reversed",true);
        speed=Math.max(0,Math.min(2,a.prefs.getInt("hand.speed",1)));
        settings=a.row();
        direction=a.button(settings,"",()->{
            reversed=!reversed;a.prefs.edit().putBoolean("hand.reversed",reversed).apply();options();
        });
        rate=a.button(settings,"",()->{
            speed=(speed+1)%3;a.prefs.edit().putInt("hand.speed",speed).apply();options();
        });
        for(Button b:new Button[]{direction,rate}){
            b.setTextSize(13);b.getLayoutParams().height=a.dp(40);
        }
        mouseSpeed=Math.max(0,Math.min(2,a.prefs.getInt("mouse.speed",1)));
        mouseRate=a.button(a.page,"",()->{
            mouseSpeed=(mouseSpeed+1)%3;
            a.prefs.edit().putInt("mouse.speed",mouseSpeed).apply();
            mouseOptions();
        });
        mouseRate.getLayoutParams().height=a.dp(44);
        mouseOptions();options();paintMode();
    }
    private void mouseOptions(){
        mouseRate.setText(Lang.t("سرعة الماوس · ","Mouse speed · ")+new String[]{
            Lang.t("عادية","Normal"),Lang.t("سريعة","Fast"),Lang.t("سريعة جدًا","Very fast")}[mouseSpeed]);
    }
    private void options(){
        direction.setText(reversed?net.darremote.Lang.t("تحريك المحتوى","Move content"):net.darremote.Lang.t("تحريك الاختيار","Move selection"));
        rate.setText(net.darremote.Lang.t("السرعة · ","Speed · ")+new String[]{net.darremote.Lang.t("هادئة","Slow"),net.darremote.Lang.t("سريعة","Fast"),net.darremote.Lang.t("أسرع","Faster")}[speed]);
    }
    private LinearLayout mediaRow(){
        LinearLayout r=new LinearLayout(a);r.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        media.addView(r,new LinearLayout.LayoutParams(-1,-2));return r;
    }
    private void mediaButton(LinearLayout r,String key,String ar,String en){
        Button b=a.button(r,net.darremote.Lang.t(ar,en),()->a.request("MEDIA1",key));
        if("TOGGLE".equals(key))a.style(b,Common.ICE);
        LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)b.getLayoutParams();
        lp.height=a.dp(75);lp.weight="TOGGLE".equals(key)?1.45f:1f;
    }
    private void paintMode(){
        for(int i=0;i<modes.length;i++){
            a.style(modes[i],mode==i?Common.ICE:Common.SOFT);
            modes[i].setSelected(mode==i);
        }
        settings.setVisibility(mode==1?0:8);mouseRate.setVisibility(mode==2?0:8);
        arrows.setVisibility(mode==0?0:8);surface.setVisibility(mode==1||mode==2?0:8);media.setVisibility(mode==3?0:8);
        surface.setText(mode==1?net.darremote.Lang.t("Touch\n\nاسحب لأعلى أو لأسفل أو للجانبين\nلمسة واحدة لاختيار العنصر المحدد","Touch\n\nSwipe in any direction\nTap to select the focused item"):mouseHelp);
        surface.setBackground(a.box(mode==1?0xff252445:0xff142d39,25,mode==1?Common.LILAC:Common.ICE));
        surface.setTextColor(mode==1?Common.LILAC:Common.ICE);
    }
    private void select(int next){
        if(mode==next||(next!=0&&!a.connected()))return;
        stop();mode=next;lastTap=0;paintMode();
        if(mode==2){
            current=new Session(a.host,a.code);
            a.msg(net.darremote.Lang.t("جارٍ توصيل الماوس","Connecting mouse"));
            new Thread(current,"DrRemote-pointer").start();
        }else if(mode==1){
            handLink=new HandSession(a.host,a.code);
            new Thread(handLink,"DrRemote-Hand").start();
            a.msg(net.darremote.Lang.t("Touch · جارٍ الاتصال","Touch · Connecting"));
        }
    }
    void stop(){
        if(mode==0)return;
        Session old=current;current=null;if(old!=null)old.end();
        HandSession prior=handLink;handLink=null;if(prior!=null)prior.end();
        mode=0;surface.setAlpha(1);paintMode();a.msg(a.host);
    }
    private boolean hand(View v,MotionEvent e){
        int event=e.getActionMasked();
        float density=v.getResources().getDisplayMetrics().density;
        if(event==MotionEvent.ACTION_DOWN){
            v.getParent().requestDisallowInterceptTouchEvent(true);
            steps.begin(e.getX()/density,e.getY()/density);
            cancelled=false;v.setAlpha(.80f);
        }else if(event==MotionEvent.ACTION_POINTER_DOWN)cancelled=true;
        else if(event==MotionEvent.ACTION_MOVE||event==MotionEvent.ACTION_UP||event==MotionEvent.ACTION_CANCEL){
            if(!cancelled&&event!=MotionEvent.ACTION_CANCEL&&handLink!=null){
                boolean first=!steps.moved();
                int motion=steps.update(e.getX()/density,e.getY()/density,speed,reversed);
                if(motion!=0){
                    handLink.enqueue(motion%10,motion/10);
                    if(first)v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                }else if(event==MotionEvent.ACTION_UP&&first&&e.getEventTime()-e.getDownTime()<320)
                    handLink.enqueue(HandSteps.OK,1);
            }
            if(event!=MotionEvent.ACTION_MOVE){
                v.getParent().requestDisallowInterceptTouchEvent(false);v.setAlpha(1);
            }
        }
        return true;
    }
    private final class HandSession implements Runnable{
        final String host,secret;
        final boolean nativeKeys=a.pairedNavigation();
        boolean ended;
        final ArrayDeque<int[]> queue=new ArrayDeque<>();
        HandSession(String h,String s){host=h;secret=s;}
        synchronized void end(){ended=true;queue.clear();notifyAll();}
        synchronized void enqueue(int key,int amount){
            if(ended)return;
            int[] tail=queue.peekLast();
            if(key!=HandSteps.OK&&tail!=null&&tail[0]!=HandSteps.OK){
                if(tail[0]==key)tail[1]=Math.min(4,tail[1]+amount);
                else{tail[0]=key;tail[1]=amount;}
            }else if(queue.size()<4)queue.add(new int[]{key,amount});
            notifyAll();
        }
        synchronized int[] next()throws InterruptedException{
            if(!ended&&queue.isEmpty())wait(4500);
            if(ended)return new int[]{0};
            return queue.isEmpty()?new int[]{6}:queue.removeFirst();
        }
        private void legacy()throws Exception{
            a.runOnUiThread(()->{if(handLink==this)a.msg(net.darremote.Lang.t("Touch · وضع التوافق","Touch · Compatibility mode"));});
            while(true){
                int[] op=next();int key=op[0];
                if(key==0)return;
                if(key==6)continue;
                String command="OK",arg="";
                if(key!=HandSteps.OK){
                    int length=Math.min(880,130+260*(op[1]-1));
                    int dx=key==HandSteps.RIGHT?length:key==HandSteps.LEFT?-length:0;
                    int dy=key==HandSteps.DOWN?length:key==HandSteps.UP?-length:0;
                    command="SWIPE";
                    arg=new net.darremote.HandMotion(500-dx/2,500-dy/2,500+dx/2,500+dy/2,90).encode();
                }
                try(Peer peer=new Peer(host,secret,command,arg)){peer.ok();}
            }
        }
        public void run(){
            try(Peer peer=new Peer(host,secret,"HAND2",nativeKeys?"NAV1":"")){
                peer.socket.setTcpNoDelay(true);peer.socket.setSoTimeout(6000);
                String reply=peer.in.readUTF();
                if(!"OK".equals(reply)){
                    if("أمر غير معروف".equals(reply)){legacy();return;}
                    throw new java.io.IOException(reply);
                }
                a.runOnUiThread(()->{if(handLink==this)a.msg(net.darremote.Lang.t("Touch · اسحب للتنقل","Swipe to navigate"));});
                for(;;){
                    int[] op=next();peer.out.writeByte(op[0]);if(op.length>1)peer.out.writeByte(op[1]);
                    peer.out.flush();if(op[0]==0)return;
                    String answer=peer.in.readUTF();
                    if(nativeKeys&&"DPAD".equals(answer)&&op[0]>=1&&op[0]<=5){
                        a.runOnUiThread(()->{if(handLink==this&&host.equals(a.host)&&secret.equals(a.code))a.navigateTouch(HandSteps.key(op[0]),op[1]);});
                    }else if(!"OK".equals(answer))throw new java.io.IOException(answer);
                }
            }catch(Exception e){
                a.runOnUiThread(()->{if(handLink==this){stop();a.fail(e);}});
            }
        }
    }
    private boolean touch(View v,MotionEvent event){
        if(mode==1)return hand(v,event);
        Session session=current;if(session==null)return false;
        int op=event.getActionMasked();float x=event.getX(),y=event.getY();
        if(op==MotionEvent.ACTION_DOWN){
            v.getParent().requestDisallowInterceptTouchEvent(true);
            multiple=false;moved=false;previousTime=event.getEventTime();startX=lastX=x;startY=lastY=y;
        }else if(op==MotionEvent.ACTION_POINTER_DOWN){multiple=true;moved=true;lastTap=0;}
        else if(op==MotionEvent.ACTION_MOVE||op==MotionEvent.ACTION_UP||op==MotionEvent.ACTION_CANCEL){
            long now=event.getEventTime();
            if(!multiple&&op!=MotionEvent.ACTION_CANCEL){
                if(!moved && Math.hypot(x-startX,y-startY)>a.dp(3))moved=true;
                if(moved){
                    float dx=x-lastX,dy=y-lastY;
                    float velocity=(float)Math.hypot(dx,dy)/(a.getResources().getDisplayMetrics().density*Math.max(1L,now-previousTime));
                    float gain=.67f+.33f*Math.min(1f,velocity/.45f);
                    session.move(PointerMotion.delta(dx*gain,v.getWidth(),mouseSpeed),PointerMotion.delta(dy*gain,v.getHeight(),mouseSpeed));
                    lastX=x;lastY=y;lastTap=0;
                }
                previousTime=now;
            }
            if(op==MotionEvent.ACTION_MOVE)return true;
            v.getParent().requestDisallowInterceptTouchEvent(false);
            if(op==MotionEvent.ACTION_UP&&!moved&&now-event.getDownTime()<260){
                if(lastTap>0&&now-lastTap<=ViewConfiguration.getDoubleTapTimeout()+65&&Math.hypot(x-tapX,y-tapY)<=a.dp(34)){
                    session.click();v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);lastTap=0;
                }else{lastTap=now;tapX=x;tapY=y;}
            }else lastTap=0;
        }
        return true;
    }
    private final class Session implements Runnable {
        final String host,secret;
        boolean ended,ready;
        final ArrayDeque<int[]> queue=new ArrayDeque<>();
        Session(String h,String s){host=h;secret=s;}
        synchronized void end(){ended=true;queue.clear();notifyAll();}
        synchronized void move(int x,int y){
            if(ended||!ready||(x==0&&y==0))return;
            int[] last=queue.peekLast();
            if(last==null||last[0]!=1){last=new int[]{1,0,0};queue.add(last);}
            last[1]=Math.max(-10000,Math.min(10000,last[1]+x));
            last[2]=Math.max(-10000,Math.min(10000,last[2]+y));notifyAll();
        }
        synchronized void click(){if(ready&&!ended&&queue.size()<8){queue.add(new int[]{2});notifyAll();}}
        synchronized int[] next()throws Exception{
            if(!ended&&queue.isEmpty())wait(5000);
            if(ended)return new int[]{0};
            return queue.isEmpty()?new int[]{3}:queue.removeFirst();
        }
        public void run(){
            try(Peer peer=new Peer(host,secret,"MOUSE1","STREAM2")){
                peer.socket.setSoTimeout(6000);peer.socket.setTcpNoDelay(true);
                String ack=peer.in.readUTF();
                boolean stream="STREAM2".equals(ack);
                if(!stream&&!"OK".equals(ack))throw new java.io.IOException(ack);
                synchronized(this){ready=true;}
                a.runOnUiThread(()->{if(current==this)a.msg(net.darremote.Lang.t("الماوس متصل","Mouse connected"));});
                while(true){
                    int[] command=next();
                    peer.out.writeByte(command[0]);
                    if(command[0]==1){peer.out.writeShort(command[1]);peer.out.writeShort(command[2]);}
                    peer.out.flush();if(command[0]==0)return;if(!stream||command[0]!=1)peer.ok();
                }
            }catch(Exception e){
                a.runOnUiThread(()->{if(current==this){stop();a.fail(e);}});
            }
        }
    }
}
