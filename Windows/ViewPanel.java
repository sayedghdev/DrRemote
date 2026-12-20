package net.darremote.mobile;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import javax.swing.*;
import javax.imageio.ImageIO;
import javax.sound.sampled.*;
import javax.imageio.*;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import net.darremote.ViewWire;

final class ViewPanel extends JPanel {
    final Desk d;
    static JComboBox<String> quality(){
        JComboBox<String> box=new JComboBox<>(new String[]{"عالية  •  1080p","متوازنة  •  720p","خفيفة  •  540p"});
        box.setFont(Desk.FONT);box.setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);return box;
    }
    final JComboBox<String> tvQuality=quality(),pcQuality=quality();
    static class Picture implements Icon{
        final BufferedImage frame; final int width,height;
        Picture(BufferedImage f,int w,int h){frame=f;width=w;height=h;}
        public int getIconWidth(){return width;}
        public int getIconHeight(){return height;}
        public void paintIcon(Component c,Graphics g,int x,int y){
            Graphics2D p=(Graphics2D)g.create();
            p.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            p.drawImage(frame,x,y,width,height,null);p.dispose();
        }
    }
    
    volatile int viewId,castId;
    volatile Peer viewer,caster,speaker,listener;
    final JCheckBox wantAudio=new JCheckBox("تشغيل صوت التلفزيون على اللابتوب");
    final JLabel audioStatus=Desk.text("اختياري قبل بدء العرض",14,Desk.MUTED);
    void status(int id,String msg){Desk.ui(()->{if(id==viewId)audioStatus.setText(msg);});}
    void listen(Remote remote,int id,String tag){
        Desk.io.execute(()->{
            try(Peer p=remote.peer("TVPCM2",tag)){
                if(viewId!=id)return;listener=p;p.socket.setSoTimeout(8000);
                String answer=p.in.readUTF();
                if(!"OK".equals(answer)){
                    status(id,"NO_PERMISSION".equals(answer)?"السماح بالصوت مطلوب على التلفزيون":"تعذّر التقاط الصوت • العرض مستمر");
                    return;
                }
                AudioFormat fmt=new AudioFormat(48000,16,2,true,false);
                try(SourceDataLine line=AudioSystem.getSourceDataLine(fmt)){
                    line.open(fmt,38400);
                    byte[] data=new byte[3840];
                    int buffered=0,silent=0;boolean heard=false;
                    status(id,"في انتظار صوت الميديا");
                    while(viewId==id){
                        p.in.readFully(data);if(viewId!=id)break;
                        boolean sound=false;
                        for(int i=1;i<data.length;i+=2)if(data[i]!=0&&data[i]!=-1){sound=true;break;}
                        if(sound){silent=0;if(!heard){heard=true;status(id,"صوت التلفزيون شغّال");}}
                        else if(++silent==200){heard=false;status(id,"صمت أو التطبيق لا يسمح بنقل الصوت");}
                        for(int off=0;off<data.length;){
                            int n=line.write(data,off,data.length-off);if(n<=0)throw new IOException();
                            off+=n;
                            if(buffered>=0){buffered+=n;if(buffered>=Math.min(19200,line.getBufferSize()-3840)){line.start();buffered=-1;}}
                        }
                    }
                }
            }catch(Exception e){status(id,"الصوت غير متاح • العرض مستمر");}
        });
    }
    volatile boolean viewing,casting;
    volatile int editor;
    final JCheckBox directTap=new JCheckBox("لمس مباشر");
    final JLabel image=new JLabel("ابدأ العرض ووافق على التلفزيون",SwingConstants.CENTER);
    final JTextField type=Desk.field();
    final BlockingQueue<Object> pending=new ArrayBlockingQueue<>(8);
    final JScrollPane scroll=new JScrollPane(image);
    double zoom=1;
    float[] start;
    long at;
    record Text(int id,String value){}
    ViewPanel(Desk desk){
        super(new BorderLayout(8,9));d=desk;setOpaque(false);
        JPanel controls=new JPanel(new BorderLayout(8,0));controls.setOpaque(false);controls.add(tvQuality,BorderLayout.EAST);controls.add(Desk.row(new Desk.Btn("بدء العرض",Desk.MINT,this::startView),d.b("إيقاف",this::stopView),d.b("−",()->scale(-.25)),d.b("+",()->scale(.25)),d.k("رجوع","BACK"),d.k("الرئيسية","HOME")));JPanel top=new JPanel(new BorderLayout(0,5));top.setOpaque(false);top.add(controls);
        JPanel sound=new JPanel(new BorderLayout(8,0));sound.setOpaque(false);
        wantAudio.setFont(Desk.FONT);wantAudio.setForeground(Desk.INK);wantAudio.setOpaque(false);wantAudio.setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);
        sound.add(wantAudio,BorderLayout.EAST);sound.add(audioStatus,BorderLayout.WEST);
        top.add(sound,BorderLayout.SOUTH);add(top,BorderLayout.NORTH);
        image.setOpaque(true);image.setBackground(Color.BLACK);image.setForeground(Desk.MUTED);image.setPreferredSize(new Dimension(400,280));
        scroll.setBorder(null);scroll.getViewport().setBackground(Color.BLACK);add(scroll);
        JPanel foot=new JPanel(new BorderLayout(8,0));foot.setOpaque(false);foot.add(type);type.addActionListener(e->input());foot.add(d.b("كتابة في الحقل",this::input),BorderLayout.EAST);JPanel bar=new JPanel(new GridLayout(3,1,0,5));bar.setOpaque(false);
        JPanel media=Desk.row(d.k("السابق","PREV"),d.k("ترجيع","REW"),new Desk.Btn("تشغيل / وقف",Desk.MINT,()->d.key("TOGGLE")),d.k("تقديم","FF"),d.k("التالي","NEXT"),d.k("إيقاف","STOP"));
        for(Component c:media.getComponents())((JButton)c).setBorder(BorderFactory.createEmptyBorder(3,1,3,1));
        bar.add(media);
        JPanel nav=Desk.row(d.k("◀","LEFT"),d.k("▲","UP"),d.k("OK","OK"),d.k("▼","DOWN"),d.k("▶","RIGHT"),d.k("صوت −","VOL-"),d.k("كتم","MUTE"),d.k("صوت +","VOL+"));
        for(Component c:nav.getComponents())((JButton)c).setBorder(BorderFactory.createEmptyBorder(2,1,2,1));
        bar.add(nav);
        directTap.setFont(Desk.FONT);directTap.setOpaque(false);directTap.setForeground(Desk.LILAC);
        directTap.setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);directTap.setEnabled(false);
        directTap.setToolTipText("جرّب اللمس المباشر لو المشغّل مش بيستجيب للنقر العادي");
        foot.add(directTap,BorderLayout.WEST);
        bar.add(foot);bar.setPreferredSize(new Dimension(0,118));add(bar,BorderLayout.SOUTH);
        image.setFocusable(true);image.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        MouseAdapter gestures=new MouseAdapter(){
            float[] point(MouseEvent e){
                Icon pic=image.getIcon();if(pic==null)return null;
                int left=(image.getWidth()-pic.getIconWidth())/2,top=(image.getHeight()-pic.getIconHeight())/2;
                int x=e.getX()-left,y=e.getY()-top;
                if(x<0||y<0||x>=pic.getIconWidth()||y>=pic.getIconHeight())return null;
                return net.darremote.RustCore.point(x,y,Math.max(1,pic.getIconWidth()-1),Math.max(1,pic.getIconHeight()-1));
            }
            public void mousePressed(MouseEvent e){
                image.requestFocusInWindow();start=null;
                if(!viewing)return;
                if(SwingUtilities.isRightMouseButton(e)){d.key("BACK");return;}
                if(SwingUtilities.isMiddleMouseButton(e)){d.key("TOGGLE");return;}
                start=point(e);at=System.currentTimeMillis();
            }
            public void mouseReleased(MouseEvent e){
                float[] end=point(e);
                if(viewing&&start!=null&&end!=null){
                    float ms=Math.hypot(start[0]-end[0],start[1]-end[1])<.012?0:Math.max(70,Math.min(900,System.currentTimeMillis()-at));
                    if(!pending.offer(new float[]{start[0],start[1],end[0],end[1],ms,directTap.isSelected()?4:1}))d.msg("في انتظار رد الشاشة");
                }start=null;
            }
            public void mouseWheelMoved(MouseWheelEvent e){scale(-.25*e.getWheelRotation());}
        };
        image.addMouseListener(gestures);image.addMouseWheelListener(gestures);
    }
    void input(){if(!viewing||editor==0){d.msg("اختار حقل الكتابة على الشاشة أولًا");return;}if(type.getText().length()<=1024)pending.offer(new Text(editor,type.getText()));}
    void scale(double by){zoom=Math.max(1,Math.min(4,zoom+by));}
    void stopView(){
        directTap.setSelected(false);directTap.setEnabled(false);tvQuality.setEnabled(true);viewId++;viewing=false;wantAudio.setEnabled(true);close(listener);listener=null;audioStatus.setText("اختياري قبل بدء العرض");editor=0;pending.clear();image.setIcon(null);image.setText("ابدأ العرض ووافق على التلفزيون");
        Peer old=viewer;viewer=null;close(old);
    }
    void close(Peer p){if(p!=null)Desk.io.execute(()->{try{p.close();}catch(Exception ignored){}});}
    void startView(){
        if(viewing)return;
        if(casting){d.msg("أوقف بث الكمبيوتر أولًا");return;}
        boolean audio=wantAudio.isSelected();wantAudio.setEnabled(false);String tag=java.util.UUID.randomUUID().toString();int q=tvQuality.getSelectedIndex();tvQuality.setEnabled(false);int id=++viewId;viewing=true;d.msg("افتح التطبيق ووافق على عرض التلفزيون");
        d.task(()->{
            try{
                Remote remote=d.android();
                boolean modern=Peer.supports(remote.host,remote.code,"TAP2");
                boolean supported=audio&&Peer.supports(remote.host,remote.code,"VIEWAV2");
                if(audio&&!supported)status(id,"حدّث تطبيق التلفزيون لتشغيل الصوت");
                if(id!=viewId)return;
                try(Peer p=remote.peer(supported?"VIEWAV2":q==2?"VIEW1":"VIEWHD1",supported?(q==0?"F":q==1?"H":"L")+tag:q==2?"TEXT1":q==0?"FULL":"HD")){
                if(viewId!=id)return;viewer=p;p.socket.setSoTimeout(75000);p.ok();p.socket.setSoTimeout(9500);if(supported&&viewId==id)listen(remote,id,tag);
                Desk.ui(()->{if(viewId==id)directTap.setEnabled(modern);});
                d.msg("كليك يمين للرجوع  •  ضغطة على العجلة للتشغيل والوقف  •  لفّ العجلة للتكبير");
                int lastReason=-1;
                while(viewId==id){
                    Object op=pending.poll();
                    if(op instanceof Text text){p.out.writeByte(3);p.out.writeInt(text.id());p.out.writeBoolean(false);p.out.writeUTF(text.value());}
                    else if(op instanceof float[] g){p.out.writeByte(modern?(int)g[5]:1);for(int i=0;i<4;i++)p.out.writeFloat(g[i]);p.out.writeShort((int)g[4]);}
                    else p.out.writeByte(0);
                    p.out.flush();
                    int flags=p.in.readUnsignedByte();int active=p.in.readInt();
                    int reason=flags&96;
                    if(reason!=0&&(reason!=lastReason||op!=null))d.msg(reason==32?"فعّل دكتور ريموت من تسهيل الاستخدام على التلفزيون":"افتح إمكانية الوصول داخل تطبيق التلفزيون واضغط أوافق للسماح بالتحكم");
                    else if(reason==0&&op instanceof float[] g){
                        if((flags&3)==0)d.msg(g[5]==4?"الشاشة رفضت اللمس • جرّب الأسهم وOK":"لم تُنفذ النقرة • جرّب لمس مباشر أو الأسهم وOK");
                        else d.msg("تم إرسال "+(g[4]>0?"السحب":"النقرة")+" • لو مفيش استجابة جرّب تغيير وضع اللمس");
                    }
                    lastReason=reason;
                    int size=p.in.readInt();if(size<0||size>ViewWire.MAX)throw new IOException("حجم صورة غير صالح");
                    if(size==0){Thread.sleep(15);continue;}
                    byte[] bytes=new byte[size];p.in.readFully(bytes);
                    BufferedImage frame=ImageIO.read(new ByteArrayInputStream(bytes));if(frame==null)continue;
                    SwingUtilities.invokeAndWait(()->{
                        if(viewId!=id)return;editor=active;
                        Dimension box=scroll.getViewport().getExtentSize();
                        double fit=Math.min(box.width/(double)frame.getWidth(),box.height/(double)frame.getHeight())*zoom;
                        int w=Math.max(1,(int)(fit*frame.getWidth())),h=Math.max(1,(int)(fit*frame.getHeight()));
                        image.setText("");image.setPreferredSize(new Dimension(w,h));image.setIcon(new Picture(frame,w,h));image.revalidate();
                    });
                }
            }}catch(Exception e){if(viewId==id)throw e;}
            finally{Desk.ui(()->{if(viewId==id)stopView();});}
        });
    }
    final JComboBox<String> sources=new JComboBox<>(new String[]{"صوت الكمبيوتر  •  الميديا والتطبيقات","بدون صوت"});
    volatile Process loopback;
    final JLabel castInfo=Desk.text("البث متوقف",18,Desk.MINT);
    JPanel broadcastPanel(){
        JPanel p=Desk.stack();
        Desk.add(p,Desk.text("بث الكمبيوتر إلى التلفزيون",26,Desk.INK),50);
        Desk.add(p,Desk.text("هيظهر سطح المكتب الرئيسي بالكامل على الشاشة، بما فيه الإشعارات.",16,Desk.MUTED),42);
        Desk.add(p,Desk.text("مصدر الصوت",18,Desk.LILAC),36);
        sources.setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);
        Desk.add(p,sources,45);
        Desk.add(p,Desk.text("ينقل صوت الميديا وكل أصوات مخرج ويندوز الافتراضي، بما فيها الإشعارات. الميكروفون مغلق.",15,Desk.MUTED),38);
        Desk.add(p,Desk.text("جودة الصورة",18,Desk.LILAC),36);
        Desk.add(p,pcQuality,45);
        Desk.add(p,Desk.text("لو الصورة بتقطّع، أوقف البث واختار متوازنة أو خفيفة.",15,Desk.MUTED),32);
        Desk.add(p,Desk.row(new Desk.Btn("ابدأ البث",Desk.MINT,this::cast),d.b("إيقاف البث",this::stopCast)),52);
        Desk.add(p,castInfo,48);
        Desk.add(p,Desk.text("استخدم إصدار التلفزيون 2.1.13 أو أحدث. زر الرجوع على التلفزيون يوقف العرض.",14,Desk.MUTED),32);
        return p;
    }
    void stopCast(){castId++;casting=false;close(speaker);speaker=null;pcQuality.setEnabled(true);Process oldAudio=loopback;loopback=null;if(oldAudio!=null)oldAudio.destroyForcibly();Peer old=caster;caster=null;close(old);castInfo.setText("البث متوقف");sources.setEnabled(true);d.setTitle("Dr Remote    •    Windows    2.1.13");}
    static void send(Peer p,int type,byte[] data,int n)throws Exception{
        synchronized(p.out){p.out.writeByte(type);p.out.writeInt(n);p.out.write(data,0,n);p.out.flush();}
    }
    static void encode(BufferedImage frame,ByteArrayOutputStream buffer,int q)throws IOException{
        ImageWriter writer=ImageIO.getImageWritersByFormatName("jpeg").next();
        try{
            ImageWriteParam param=writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            for(int level=q==0?93:q==1?86:74;level>=20;level-=12){
                buffer.reset();
                try(MemoryCacheImageOutputStream out=new MemoryCacheImageOutputStream(buffer)){
                    writer.setOutput(out);param.setCompressionQuality(level/100f);
                    writer.write(null,new IIOImage(frame,null,null),param);
                }
                if(buffer.size()<=2000000)return;
            }
            throw new IOException("حجم الصورة كبير. اختار جودة متوازنة");
        }finally{writer.dispose();}
    }
    void cast(){
        if(casting||viewing||!d.yes("مشاركة سطح المكتب الرئيسي مع التلفزيون؟"))return;
        int index=sources.getSelectedIndex(),q=pcQuality.getSelectedIndex(),id=++castId;pcQuality.setEnabled(false);casting=true;
        sources.setEnabled(false);castInfo.setText("جارٍ الاتصال…");
        d.task(()->{
            Process audio=null;
            try{
                Remote remote=d.android();
                String tag=index==0?java.util.UUID.randomUUID().toString():"";
                if(index==0&&!Peer.supports(remote.host,remote.code,"DESK2"))throw new IOException("راجع اتصال التلفزيون وتأكد من تحديثه إلى 2.1.13 لتشغيل الصوت");
                if(id!=castId)return;
                try(Peer p=remote.peer(index==0?"DESK2":"DESK1",tag)){
                if(id!=castId)return;caster=p;p.socket.setSoTimeout(10000);p.socket.setTcpNoDelay(true);p.ok();
                if(index==0){
                    p.socket.setSendBufferSize(65536);
                    Peer stream=remote.peer("PCM2",tag);
                    if(id!=castId){stream.close();return;}
                    speaker=stream;stream.socket.setTcpNoDelay(true);stream.socket.setSoTimeout(6000);stream.ok();
                    File exe=new File(System.getProperty("java.home")).getParentFile().toPath().resolve("app/Playback.exe").toFile();
                    audio=new ProcessBuilder(exe.getAbsolutePath(),"--stream").redirectError(ProcessBuilder.Redirect.DISCARD).start();
                    if(id!=castId)return;loopback=audio;
                    DataInputStream capture=new DataInputStream(audio.getInputStream());
                    if(capture.read()!=1)throw new IOException("تعذّر فتح صوت الكمبيوتر. راجع جهاز التشغيل الافتراضي في ويندوز أو اختر بدون صوت.");
                    Desk.io.execute(()->{try{
                        byte[] buf=new byte[3840];
                        while(id==castId){
                            capture.readFully(buf);
                            if(id==castId){stream.out.write(buf);stream.out.flush();}
                        }
                    }catch(Exception e){if(id==castId)Desk.ui(()->{if(id==castId){stopCast();d.msg("انقطع صوت الكمبيوتر. راجع مخرج الصوت واتصال الشاشة ثم أعد البث.");}});}});
                }
                GraphicsDevice gd=GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
                Robot robot=new Robot(gd);Rectangle rect=gd.getDefaultConfiguration().getBounds();
                java.awt.geom.AffineTransform deviceScale=gd.getDefaultConfiguration().getDefaultTransform();
                int width=(int)Math.round(rect.width*deviceScale.getScaleX()),height=(int)Math.round(rect.height*deviceScale.getScaleY());
                double limit=q==0?1920:q==1?1280:960;
                double ratio=Math.min(1,limit/Math.max(width,height));
                BufferedImage dst=new BufferedImage((int)(width*ratio),(int)(height*ratio),BufferedImage.TYPE_INT_RGB);
                Desk.ui(()->{if(castId==id){castInfo.setText("●  البث شغّال  •  "+dst.getWidth()+" × "+dst.getHeight());d.setTitle("●  Dr Remote  •  مشاركة سطح المكتب");}});
                ByteArrayOutputStream buffer=new ByteArrayOutputStream(200000);
                VideoPacer pacer=new VideoPacer();
                while(id==castId){
                    long now=System.nanoTime();BufferedImage shot=(BufferedImage)robot.createMultiResolutionScreenCapture(rect).getResolutionVariant(width,height);
                    Graphics2D g=dst.createGraphics();g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    g.drawImage(shot,0,0,dst.getWidth(),dst.getHeight(),null);g.dispose();
                    encode(dst,buffer,q);
                    if(id!=castId)break;
                    if(index==0)pacer.write(p.out,buffer.toByteArray());else send(p,1,buffer.toByteArray(),buffer.size());
                    if(p.in.readUnsignedByte()!=1)break;
                    if(index==0)pacer.feedback(p.in.readInt());
                    Thread.sleep(Math.max(1,(q==2?80:42)+pacer.delay-(System.nanoTime()-now)/1000000));
                }
            }}catch(Exception ex){if(id==castId)throw ex;}
            finally{if(audio!=null){audio.destroyForcibly();if(loopback==audio)loopback=null;}Desk.ui(()->{if(id==castId)stopCast();});}
        });
    }
}
