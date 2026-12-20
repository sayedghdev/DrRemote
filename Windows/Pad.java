package net.darremote.mobile;
import java.awt.*;
import java.awt.event.*;
import java.util.concurrent.*;
import javax.swing.*;
import java.io.*;

final class Pad extends JPanel {
    final net.darremote.HandSteps steps=new net.darremote.HandSteps();
    final Desk d;volatile int mode,session;Point last;boolean moved;volatile Peer channel;
    final CardLayout cards=new CardLayout();
    final JLabel hint=Desk.text("",20,Desk.MINT);
    final BlockingQueue<int[]> ops=new LinkedBlockingQueue<>(48);
    Pad(Desk desk){
        d=desk;setLayout(cards);setOpaque(false);
        JPanel p=new JPanel(new GridLayout(3,3,6,6));p.setOpaque(false);
        for(String a:new String[]{"","▲:UP","","◀:LEFT","OK:OK","▶:RIGHT","","▼:DOWN",""}){
            if(a.isEmpty()){p.add(new JLabel());continue;}
            String[] parts=a.split(":");Desk.Btn button=d.k(parts[0],parts[1]);button.setFont(Desk.FONT.deriveFont(Font.BOLD,22f));
            if(parts[0].equals("OK")){button.base=Desk.MINT;button.setForeground(Desk.BG);}
            p.add(button);
        }
        add(p,"0");Desk.Panel touch=new Desk.Panel(Desk.PANEL,new BorderLayout());hint.setHorizontalAlignment(0);touch.add(hint);add(touch,"1");
        MouseAdapter listener=new MouseAdapter(){
            public void mousePressed(MouseEvent e){last=e.getPoint();steps.begin(last.x,last.y);moved=false;}
            public void mouseDragged(MouseEvent e){
                if(last==null)return;int x=e.getX()-last.x,y=e.getY()-last.y;
                if(mode==1){if(x==0&&y==0)return;ops.offer(new int[]{1,x*15,y*30});}
                else{
                    int motion=steps.update(e.getX(),e.getY(),2,false);
                    if(motion==0)return;
                    ops.offer(new int[]{motion%10,motion/10});
                }
                moved=true;last=e.getPoint();
            }
            public void mouseReleased(MouseEvent e){if(!moved)ops.offer(new int[]{mode==1?2:5,1});last=null;}
        };
        hint.addMouseListener(listener);hint.addMouseMotionListener(listener);
    }
    void close(){session++;ops.clear();Peer old=channel;if(old!=null)Desk.io.execute(()->{try{old.close();}catch(Exception ignored){}});mode=0;cards.show(this,"0");}
    void mode(int next){
        close();if(next==0)return;
        int gen=session;mode=next;cards.show(this,"1");hint.setText(next==1?"اسحب لتحريك المؤشر • انقر للاختيار":"اسحب في اتجاه الحركة • انقر للاختيار");
        d.task(()->{try(Peer p=d.android().peer(next==1?"MOUSE1":"HAND2",next==1?"STREAM2":"")){
            if(gen!=session)return;channel=p;p.socket.setTcpNoDelay(true);
            String a=p.in.readUTF();if(!a.equals(next==1?"STREAM2":"OK"))throw new IOException(a);
            while(gen==session){
                int[] op=ops.poll(2,TimeUnit.SECONDS);if(gen!=session)return;
                if(op==null)op=new int[]{next==1?3:6};p.out.writeByte(op[0]);
                if(next==1&&op[0]==1){p.out.writeShort(op[1]);p.out.writeShort(op[2]);p.out.flush();continue;}
                if(next==2&&op.length>1)p.out.writeByte(op[1]);
                p.out.flush();p.ok();
            }
        }catch(Exception ex){if(gen==session){Desk.ui(()->{if(gen==session)close();});throw ex;}}});
    }
}
