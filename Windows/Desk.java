package net.darremote.mobile;

import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import javax.swing.*;
import javax.swing.border.*;
import javax.imageio.ImageIO;
import net.darremote.*;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.common.HybridBinarizer;

public final class Desk extends JFrame {
    static final Color BG=new Color(12,19,35),PANEL=new Color(24,34,55),BUTTON=new Color(40,54,81),MINT=new Color(104,231,209),LILAC=new Color(191,184,255),INK=new Color(240,245,252),MUTED=new Color(177,194,218);
    static final Font FONT=new Font("Segoe UI",Font.PLAIN,16);
    static final ExecutorService io=Executors.newCachedThreadPool(),keys=Executors.newSingleThreadExecutor();
    static void ui(Runnable r){SwingUtilities.invokeLater(r);}
    static <T>T ask(Callable<T> r)throws Exception{if(SwingUtilities.isEventDispatchThread())return r.call();FutureTask<T> f=new FutureTask<>(r);ui(f);return f.get();}
    interface Work{void run()throws Exception;}
    static class Panel extends JPanel{
        final Color color;
        Panel(Color c,LayoutManager l){super(l);color=c;setOpaque(false);}
        protected void paintComponent(Graphics g){Graphics2D p=(Graphics2D)g.create();p.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);p.setColor(color);p.fillRoundRect(0,0,getWidth(),getHeight(),24,24);p.dispose();super.paintComponent(g);}
    }
    static class Btn extends JButton{
        Color base;
        Btn(String s,Color c,Runnable work){super(s);base=c;
        if(!s.isEmpty() && "▲▶▼◀⏻↶⌂⚙".indexOf(s.charAt(0))>=0){
          int shape="▲▶▼◀⏻↶⌂⚙".indexOf(s.charAt(0));setText(s.substring(1).trim());setIconTextGap(9);
          setIcon(new Icon(){
            public int getIconWidth(){return 22;}public int getIconHeight(){return 22;}
            public void paintIcon(Component c,Graphics g,int x,int y){
              Graphics2D z=(Graphics2D)g.create();z.translate(x+11,y+11);z.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
              z.setColor(c.getForeground());z.setStroke(new BasicStroke(2f,1,1));
              if(shape<4){z.rotate(shape*Math.PI/2);z.fillPolygon(new int[]{-9,0,9},new int[]{6,-9,6},3);}
              else if(shape==4){z.drawArc(-8,-7,16,16,125,290);z.drawLine(0,-9,0,0);}
              else if(shape==5){z.drawPolyline(new int[]{-3,-9,-3},new int[]{-8,-2,4},3);z.drawLine(-9,-2,3,-2);z.drawArc(-2,-2,10,10,90,-180);z.drawLine(3,8,0,8);}
              else if(shape==6)z.drawPolygon(new int[]{-8,0,8,8,2,2,-2,-2,-8},new int[]{-1,-8,-1,8,8,2,2,8,8},9);
              else{z.drawOval(-7,-7,14,14);z.drawOval(-3,-3,6,6);for(int i=0;i<8;i++){z.drawLine(0,-7,0,-9);z.rotate(Math.PI/4);}}
              z.dispose();
            }
          });}
        setContentAreaFilled(false);setBorder(new EmptyBorder(8,10,8,10));setFocusPainted(false);setFont(FONT.deriveFont(Font.BOLD,15f));setForeground(c==MINT||c==LILAC?BG:INK);setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));addActionListener(e->work.run());}
        protected void paintComponent(Graphics g){Graphics2D p=(Graphics2D)g.create();p.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);p.setColor(getModel().isPressed()?base.darker():getModel().isRollover()?base.brighter():base);p.fillRoundRect(0,0,getWidth(),getHeight(),20,20);if(hasFocus()){p.setColor(Color.WHITE);p.drawRoundRect(2,2,getWidth()-5,getHeight()-5,18,18);}p.dispose();super.paintComponent(g);}
    }
    Btn b(String s,Runnable r){return new Btn(s,BUTTON,r);}
    static JLabel text(String s,int size,Color color){JLabel l=new JLabel(s,SwingConstants.RIGHT);l.setFont(FONT.deriveFont((float)size));l.setForeground(color);return l;}
    static JPanel row(Component... cs){JPanel p=new JPanel(new GridLayout(1,cs.length,9,0));p.setOpaque(false);for(Component c:cs)p.add(c);return p;}
    static JPanel stack(){JPanel p=new JPanel();p.setLayout(new BoxLayout(p,BoxLayout.Y_AXIS));p.setOpaque(false);return p;}
    static void add(JPanel p,Component c,int h){c.setMaximumSize(new Dimension(10000,h));c.setPreferredSize(new Dimension(100,h));c.setMinimumSize(new Dimension(0,h));p.add(c);p.add(Box.createVerticalStrut(9));}
    static JTextField field(){JTextField f=new JTextField();f.setFont(FONT);f.setBackground(BG);f.setBorder(new CompoundBorder(new LineBorder(BUTTON,1,true),new EmptyBorder(5,12,5,12)));f.setForeground(INK);f.setCaretColor(MINT);f.setHorizontalAlignment(JTextField.RIGHT);return f;}
    final CardLayout cards=new CardLayout();
    final JPanel center=new JPanel(cards);
    final JLabel status=text("اختار الشاشة من الاتصال",15,MINT),state=text("غير متصل",15,MUTED);
    final JTextField address=field(),typing=field();
    final DefaultListModel<String> devices=new DefaultListModel<>();
    final JList<String> list=new JList<>(devices);
    final List<Btn> nav=new ArrayList<>();
    final Pad pad=new Pad(this);
    final JProgressBar progress=new JProgressBar(0,100);
    final JLabel progressText=text("اختار اتجاه النقل من التلفزيون أولًا",15,MUTED);
    volatile Remote tv;
    volatile TransferJob job;
    volatile boolean transferring,polling;
    volatile String current="الاتصال";
    volatile long generation;
    ViewPanel view;
    Desk()throws Exception{
        super("Dr Remote    •    Windows    2.1.13");
        setDefaultCloseOperation(EXIT_ON_CLOSE);setSize(1010,760);setMinimumSize(new Dimension(836,620));setLocationRelativeTo(null);
        setIconImage(ImageIO.read(Desk.class.getResource("/icon.png")));
        JPanel root=new JPanel(new BorderLayout(16,14));root.setBackground(BG);root.setBorder(new EmptyBorder(18,20,16,20));setContentPane(root);
        Panel side=new Panel(PANEL,new BorderLayout());side.setBorder(new EmptyBorder(18,12,16,12));side.setPreferredSize(new Dimension(198,200));
        JPanel items=stack();JLabel brand=text("Dr Remote",26,INK);brand.setFont(FONT.deriveFont(Font.BOLD,21f));brand.setIcon(new ImageIcon(getIconImage().getScaledInstance(38,38,Image.SCALE_SMOOTH)));brand.setHorizontalAlignment(0);add(items,brand,52);add(items,state,40);
        for(String name:new String[]{"الاتصال","الريموت","الملفات","عرض التلفزيون","بث الكمبيوتر"}){
            Btn button=b(name,()->page(name));nav.add(button);add(items,button,46);
        }
        side.add(items);side.add(text("د. سيد غانم  •  2.1.13",13,MUTED),BorderLayout.SOUTH);
        root.add(side,BorderLayout.EAST);center.setOpaque(false);root.add(center);root.add(status,BorderLayout.SOUTH);
        center.add(connectPage(),"الاتصال");center.add(controlPage(),"الريموت");center.add(filesPage(),"الملفات");
        view=new ViewPanel(this);center.add(view,"عرض التلفزيون");center.add(view.broadcastPanel(),"بث الكمبيوتر");
        page("الاتصال");
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(e->{
            if(!isActive()||e.getID()!=KeyEvent.KEY_PRESSED||e.getComponent() instanceof javax.swing.text.JTextComponent||(!current.equals("الريموت")&&!current.equals("عرض التلفزيون")))return false;
            String k=switch(e.getKeyCode()){case 37->"LEFT";case 38->"UP";case 39->"RIGHT";case 40->"DOWN";case 10->"OK";case 8,27->"BACK";case 36->"HOME";case 32->"TOGGLE";case 107->"VOL+";case 109->"VOL-";default->"";};
            if(k.isEmpty())return false;key(k);return true;
        });
        new javax.swing.Timer(3000,e->poll()).start();
        discover();
    }
    void page(String name){
        if(view!=null&&view.casting&&!name.equals("بث الكمبيوتر"))view.stopCast();
        if(view!=null&&!name.equals("عرض التلفزيون"))view.stopView();
        if(!name.equals("الريموت"))pad.close();
        for(Btn button:nav){boolean on=button.getText().equals(name);button.base=on?LILAC:BUTTON;button.setForeground(on?BG:INK);button.repaint();}
        current=name;cards.show(center,name);center.requestFocusInWindow();
    }
    void msg(String s){ui(()->{status.setText(s);status.setToolTipText(s);});}
    void fail(Exception ex){msg("تعذّر التنفيذ  •  "+(ex.getMessage()==null?ex.getClass().getSimpleName():ex.getMessage()));}
    void task(Work r){io.execute(()->{try{r.run();}catch(Exception ex){fail(ex);}});}
    Remote target()throws IOException{Remote r=tv;if(r==null)throw new IOException("اختار شاشة من الاتصال");return r;}
    Remote android()throws IOException{Remote r=target();if(r.link!=null)throw new IOException("الخاصية دي تحتاج تطبيق الشاشة على Android TV");return r;}
    boolean yes(String title){return JOptionPane.showOptionDialog(this,title,"Dr Remote",JOptionPane.YES_NO_OPTION,JOptionPane.QUESTION_MESSAGE,null,new String[]{"نعم","لا"},"لا")==0;}
    JPanel connectPage(){
        JPanel p=stack();add(p,text("شاشاتي",28,INK),48);
        add(p,text("وصّل الجهازين بنفس الشبكة. افتح دكتور ريموت على التلفزيون أول مرة بس.",16,MUTED),32);
        list.setBackground(PANEL);list.setForeground(INK);list.setSelectionBackground(LILAC);list.setSelectionForeground(BG);list.setFixedCellHeight(36);list.setFont(FONT);list.setBorder(new EmptyBorder(6,10,6,10));
        list.addListSelectionListener(e->{if(list.getSelectedValue()!=null)address.setText(list.getSelectedValue().split(" ")[0]);});
        list.addMouseListener(new MouseAdapter(){public void mouseClicked(MouseEvent e){if(e.getClickCount()==2)connect(null);}});
        JScrollPane scroll=new JScrollPane(list);scroll.setBorder(null);add(p,scroll,142);
        add(p,row(b("بحث جديد",this::discover),b("صورة QR",this::qr),b("رقم الشاشة",this::number)),43);
        add(p,text("عنوان الشاشة  IP",15,MUTED),26);add(p,address,42);
        add(p,row(b("نسيان الشاشة",this::forget),new Btn("اتصال  •  Android TV",MINT,()->connect(null))),46);
        add(p,row(b("Samsung Tizen",()->smart(false)),b("LG webOS",()->smart(true))),43);
        add(p,text("إعدادات الشاشة المتصلة",17,LILAC),34);
        add(p,row(b("عنوان الإيقاظ MAC",this::mac),b("ربط ريموت النظام",this::systemPair)),46);
        add(p,text("اختار «السماح دائمًا» على الشاشة لحفظ الكمبيوتر. اربط ريموت النظام للسكون والقائمة.",14,MUTED),30);
        return p;
    }
    void found(String ip,String model){
        if(!TvLink.local(ip))return;
        for(int i=0;i<devices.size();i++)if(devices.get(i).startsWith(ip+" "))return;
        devices.addElement(ip+"     •     "+model);
    }
    void discover(){
        devices.clear();msg("جارٍ البحث عن شاشات أندرويد…");
        task(()->{
            Files.createDirectories(Remote.home);
            try(var saved=Files.list(Remote.home)){for(Path f:saved.filter(x->x.toString().endsWith(".paired")).toList()){
                String ip=f.getFileName().toString().replace(".paired","");ui(()->found(ip,"محفوظة"));
            }}
            Remote.discover((ip,name)->ui(()->found(ip,name)));
            ui(()->{if(current.equals("الاتصال")&&tv==null&&generation==0)msg(devices.isEmpty()?"لم تظهر شاشة. اكتب عنوان IP أو افتح صورة QR":"اختار شاشة واضغط اتصال");});
        });
    }
    void number(){
        String num=JOptionPane.showInputDialog(this,"رقم الشاشة");if(num==null)return;
        for(int i=0;i<devices.size();i++)try{
            String ip=devices.get(i).split(" ")[0];if(Pairing.number((Inet4Address)InetAddress.getByName(ip)).equals(num.trim())){address.setText(ip);connect(null);return;}
        }catch(Exception ignored){}
        msg("رقم الشاشة مش موجود في نتائج البحث. جرّب عنوان IP.");
    }
    void qr(){
        JFileChooser pick=new JFileChooser();if(pick.showOpenDialog(this)!=0)return;
        task(()->{
            BufferedImage im=ImageIO.read(pick.getSelectedFile());if(im==null)throw new IOException("الصورة غير صالحة");
            int w=im.getWidth(),h=im.getHeight();String raw=new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(w,h,im.getRGB(0,0,w,h,null,0,w))))).getText();
            String[] a=raw.split(":");if(a.length!=3||!a[0].equals("DR18")||!TvLink.local(a[1])||!a[2].matches("[A-F0-9]{64}"))throw new IOException("رمز غير صالح");
            ui(()->{address.setText(a[1]);connect(a[2]);});
        });
    }
    void reset(){
        generation++;Remote old=tv;tv=null;pad.close();view.stopView();view.stopCast();state.setText("غير متصل");
        if(old!=null)io.execute(()->{old.closeKeys();if(old.link!=null)old.link.finish(null);});
    }
    void forget(){
        String ip=address.getText().trim();if(!TvLink.local(ip)||!yes("حذف بيانات الربط من الكمبيوتر؟"))return;
        reset();task(()->{String c=Remote.load(ip+".paired");if(c.length()>=64)Files.deleteIfExists(Remote.home.resolve(c.substring(0,64)+".power"));
            for(String ext:new String[]{".paired",".lg",".sam"})Remote.save(ip+ext,"");ui(this::discover);});
    }
    void connect(String pin){
        String ip=address.getText().trim();if(!TvLink.local(ip)){msg("اكتب عنوان IP محلي صحيح");return;}
        reset();long id=generation;msg("جارٍ الاتصال  •  "+ip);
        task(()->{
            String saved=Remote.load(ip+".paired");boolean fresh=saved.isEmpty()||(pin!=null&&!saved.startsWith(pin));
            if(fresh){
                String result=Peer.enroll(ip,pin,digits->ui(()->{if(id==generation){state.setText("رمز  "+digits);msg("طابق الرقم   "+digits+"   مع التلفزيون ثم وافق بالريموت");}}));
                if(id!=generation)return;
                saved=result.substring(1);if(result.startsWith("P"))Remote.save(ip+".paired",saved);
            }
            Remote r=new Remote(ip,saved);String model;
            try{model=r.request("PING","");}catch(Peer.Denied e){Remote.save(ip+".paired","");throw e;}
            ui(()->{if(id==generation){tv=r;found(ip,model);state.setText("متصل  •  "+ip);msg("متصل  •  "+model);page("الريموت");poll();}});
        });
    }
    void smart(boolean lg){
        String ip=address.getText().trim();if(!TvLink.local(ip)){msg("اكتب عنوان تلفزيون LG أو Samsung");return;}
        reset();long id=generation;String file=ip+(lg?".lg":".sam");msg("وافق على طلب التحكم على التلفزيون");
        task(()->{
            String[] data=(Remote.load(file)+"\n").split("\n",-1);Remote r=new Remote(ip,"");
            r.link=new TvLink(ip,lg,true,new TvLink.Events(){
                public void status(String s){if(id==generation)msg(s);}
                public void paired(String pin,String token){
                    if(id!=generation){r.link.finish(null);return;}
                    task(()->Remote.save(file,pin+"\n"+token));
                    ui(()->{if(id==generation){tv=r;state.setText("متصل • "+ip);msg("ريموت مباشر • "+ip);page("الريموت");}});
                }
                public void ended(String reason){ui(()->{if(id==generation){reset();msg(reason);}});}
            });
            r.link.connect(data[0],data[1]);
        });
    }
    void poll(){
        Remote r=tv;if(r==null||r.link!=null||polling)return;polling=true;
        io.execute(()->{
            try{
                TransferJob j=job;Remote.State s=r.state(j!=null&&j.tv==r?j.job:"");
                ui(()->{if(tv!=r)return;state.setText((s.power()==2?"سكون • ":"متصل • ")+r.host);
                    if(!transferring&&job==null)progressText.setText(s.mode().equals("SEND")?"متاح للاستلام  •  "+s.name():s.mode().equals("RECEIVE")?"الشاشة جاهزة لاستقبال ملفات":"اختار إرسال أو استقبال ملفات على التلفزيون");
                });
            }catch(Exception ex){ui(()->{if(tv==r)state.setText("لا يوجد رد");});}finally{polling=false;}
        });
    }
    void mac(){task(()->{Remote r=target();String f=r.key+".mac",v=Remote.load(f);String q=ask(()->JOptionPane.showInputDialog(this,"MAC • عنوان شبكة التلفزيون",v));if(q==null)return;
        String clean=q.replaceAll("[-: ]","");if(!clean.matches("(?i)[a-f0-9]{12}")||(Integer.parseInt(clean.substring(0,2),16)&1)!=0)throw new IOException("عنوان MAC غير صحيح");
        Remote.save(f,clean);msg("تم الحفظ");});}
    void systemPair(){task(()->{Remote r=android();msg("في انتظار كود ريموت النظام على التلفزيون");r.pairPower(()->ask(()->JOptionPane.showInputDialog(this,"أدخل الكود المكوّن من 6 خانات")));msg("تم ربط ريموت النظام");});}
    void key(String k){
        Remote r=tv;keys.execute(()->{try{
            if(r==null||tv!=r)throw new IOException("اتصل بالشاشة أولًا");
            if(ViewWire.media(k)>=0)r.key("MEDIA1",k);else r.key(k,"");
        }catch(Exception e){fail(e);}});
    }
    Btn k(String label,String code){return b(label,()->key(code));}
    void power(){
        Remote r=tv;if(r==null){msg("اختار شاشة أولًا");return;}
        if(r.link!=null){if(yes("إرسال أمر الباور؟"))task(r::sleep);return;}
        String[] actions={"السكون","إيقاف كلي","قائمة الإيقاف","إلغاء"};
        int pick=JOptionPane.showOptionDialog(this,"اختار أمر الطاقة","Dr Remote",JOptionPane.DEFAULT_OPTION,-1,null,actions,actions[3]);
        if(pick==0&&yes("وضع التلفزيون في السكون؟"))task(()->{r.sleep();msg("تم إرسال الطلب. راجع حالة الشاشة.");});
        if(pick==1&&yes("إيقاف كلي لكل المستخدمين؟ قد تحتاج الريموت الأصلي للتشغيل."))task(()->{r.request("SHUTDOWN1","CONFIRM_POWER_OFF");msg("تم اختيار إيقاف التشغيل");});
        if(pick==2)key("POWER_DIALOG1");
    }
    JPanel controlPage(){
        JPanel p=stack();add(p,row(b("إيقاظ",()->task(()->{Remote r=target();r.wake(Remote.load(r.key+".mac"));msg("راجع حالة التشغيل • "+r.host);})),b("المصدر",this::inputs),b("القائمة",()->task(()->{Remote r=target();if(r.link==null&&r.paired())r.nativeKey("MENU");else r.key("TV_SETTINGS1","");})),new Btn("⏻   الطاقة",new Color(131,55,76),this::power)),47);
        add(p,row(k("↶   رجوع","BACK"),k("⌂   الرئيسية","HOME"),k("⚙   الإعدادات","TV_SETTINGS1")),44);
        add(p,row(b("أسهم",()->pad.mode(0)),b("ماوس",()->pad.mode(1)),b("لمس",()->pad.mode(2))),41);
        add(p,pad,212);
        add(p,row(k("−   صوت","VOL-"),k("كتم","MUTE"),k("+   صوت","VOL+")),45);
        add(p,row(k("السابق","PREV"),k("ترجيع","REW"),k("تشغيل / وقف","TOGGLE"),k("تقديم","FF"),k("التالي","NEXT"),k("إيقاف","STOP")),43);
        JPanel entry=new JPanel(new BorderLayout(8,0));entry.setOpaque(false);entry.add(typing);entry.add(new Btn("إرسال النص",MINT,this::type),BorderLayout.EAST);typing.addActionListener(e->type());add(p,entry,45);
        add(p,text("الأسهم للتنقل  •  Enter للاختيار  •  Esc للرجوع  •  Space للميديا",14,MUTED),28);
        JScrollPane sp=new JScrollPane(p);sp.setBorder(null);sp.getViewport().setBackground(BG);sp.getVerticalScrollBar().setUnitIncrement(24);
        JPanel wrap=new JPanel(new BorderLayout());wrap.setOpaque(false);wrap.add(sp);return wrap;
    }
    void type(){String v=typing.getText();if(v.isEmpty())return;task(()->{android().request("TEXT",v);msg("تم إرسال النص");});}
    void inputs(){
        task(()->{Remote r=target();if(r.link!=null){r.key("TV_PANEL1","");return;}
            Map<String,String> all=r.inputs();List<String> labels=new ArrayList<>(all.values());labels.add(0,"عرض القائمة على التلفزيون");
            String selected=ask(()->(String)JOptionPane.showInputDialog(this,"اختار المصدر","HDMI",-1,null,labels.toArray(),labels.get(0)));
            if(selected==null)return;
            int n=labels.indexOf(selected);if(n==0)r.request("TV_PANEL1","");else r.request("SELECT_INPUT1",new ArrayList<>(all.keySet()).get(n-1));
        });
    }
    JPanel filesPage(){
        JPanel p=stack();add(p,text("نقل الملفات",28,INK),50);
        add(p,text("للإرسال من الكمبيوتر اختار «استقبال ملفات» على التلفزيون، والعكس للاستلام.",16,MUTED),42);
        add(p,row(new Btn("إرسال ملفات",MINT,()->transfer(true)),new Btn("استقبال ملف",LILAC,()->transfer(false))),56);
        add(p,progressText,46);progress.setForeground(MINT);progress.setBackground(PANEL);progress.setBorderPainted(false);add(p,progress,16);
        add(p,row(b("إيقاف مؤقت",()->{if(job!=null)job.paused=true;}),b("استئناف",this::resume),b("إلغاء",()->{
            if(transferring){msg("أوقف النقل مؤقتًا أولًا");return;}
            if(job!=null&&yes("حذف الجزء غير المكتمل؟")){TransferJob old=job;job=null;progress.setValue(0);task(()->{if(old.part!=null)Files.deleteIfExists(old.part);});msg("ألغِ انتظار النقل من الشاشة عند الحاجة");}
        })),46);
        add(p,b("فتح الملفات المستلمة",()->task(()->{Files.createDirectories(Remote.files);Desktop.getDesktop().open(Remote.files.toFile());})),50);
        add(p,text("خلي البرنامج مفتوح أثناء التوقف عشان تقدر تستأنف من نفس المكان.",14,MUTED),36);return p;
    }
    void transfer(boolean up){
        if(job!=null){msg("استأنف النقل الحالي أو ألغِه أولًا");return;}
        try{
            Remote r=android();File[] selected=null;
            if(up){JFileChooser fc=new JFileChooser();fc.setMultiSelectionEnabled(true);if(fc.showOpenDialog(this)!=0)return;selected=fc.getSelectedFiles();if(selected.length==0)return;}
            job=new TransferJob(r,selected);resume();
        }catch(Exception e){fail(e);}
    }
    void resume(){
        TransferJob j=job;if(j==null||transferring)return;
        if(tv==null||!tv.key.equals(j.tv.key)){msg("اتصل بنفس الشاشة أولًا");return;}
        transferring=true;j.paused=false;progressText.setText("بدء النقل…");
        io.execute(()->{
            try{j.run((n,s)->ui(()->{progress.setValue(n);progressText.setText(s);}));job=null;msg("اكتمل نقل الملفات");}
            catch(Exception e){if(j.ticket==null)job=null;ui(()->progressText.setText(j.paused?"متوقف مؤقتًا":"تعذّر استكمال النقل"));if(!j.paused)fail(e);}
            finally{transferring=false;}
        });
    }
    public static void main(String[] args)throws Exception{
        UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
        for(Object key:new ArrayList<>(UIManager.getDefaults().keySet()))if(key.toString().endsWith(".font"))UIManager.put(key,FONT);
        UIManager.put("OptionPane.yesButtonText","نعم");UIManager.put("OptionPane.noButtonText","لا");
        ui(()->{try{new Desk().setVisible(true);}catch(Exception e){JOptionPane.showMessageDialog(null,e.toString());}});
    }
}
