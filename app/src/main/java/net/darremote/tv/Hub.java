package net.darremote.tv;

import android.app.*;
import android.content.*;
import android.media.*;
import android.net.nsd.*;
import android.os.*;
import net.darremote.*;
import java.nio.charset.StandardCharsets;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.*;

public class Hub extends Service {
    static volatile String playUrl;
    static final int PORT = 48217;
    static volatile String state = "";
    static String connectionLabel(){
        int count=Grants.activeCount();
        if(count==0)return state;
        return count==1?Lang.t("متصل بموبايل واحد","1 phone connected"):
            Lang.t("الموبايلات المتصلة • ","Connected phones • ")+count;
    }
    volatile boolean running;
    volatile DatagramSocket discoverySocket;
    ServerSocket listener;
    NsdManager nsd;
    NsdManager.RegistrationListener registration;
    ExecutorService pool = Executors.newFixedThreadPool(10);
    
    public IBinder onBind(Intent i) {
        return null;
    }
    
    public int onStartCommand(Intent i, int f, int id) {
        if (!running) {
            running = true;
            Common.foreground(this, net.darremote.Lang.t("Dr Remote • استقبال","Dr Remote • Receiving"));
            new Thread(this::listen).start();
        }
        return START_STICKY;
    }
    
    void listen() {
        Transfer.clean(this);
        try (final ServerSocket s = Identity.tls(this).context.getServerSocketFactory().createServerSocket(PORT);) {
            listener = s;
            nsd = getSystemService(NsdManager.class);
            NsdServiceInfo info = new NsdServiceInfo();
            info.setServiceName("Dr Remote • " + Build.MODEL);
            info.setServiceType(Common.TYPE);
            info.setPort(PORT);
            registration = new NsdManager.RegistrationListener(){
                
                public void onServiceRegistered(NsdServiceInfo i) {
                }
                
                public void onServiceUnregistered(NsdServiceInfo i) {
                }
                
                public void onRegistrationFailed(NsdServiceInfo i, int e) {
                }
                
                public void onUnregistrationFailed(NsdServiceInfo i, int e) {
                }
            };
            try { nsd.registerService(info, 1, registration); } catch (RuntimeException ignored) { }
            new Thread(this::answerDiscovery).start();
            state = net.darremote.Lang.t("جاهز للاتصال","Ready to connect");
            while (running) {
                Socket c = s.accept();
                c.setSoTimeout(30000);
                pool.submit(()->handle(c));
            }
        } catch (Exception e) {
            if (running) {
                state = e.toString();
                stopSelf();
            }
        }
    }
    
    void answerDiscovery() {
        try (DatagramSocket socket = new DatagramSocket(Lan.PORT)) {
            discoverySocket = socket;
            while (running) {
                DatagramPacket request = new DatagramPacket(new byte[128],128);
                socket.receive(request);
                String query = new String(request.getData(),0,request.getLength(),StandardCharsets.UTF_8);
                if (query.equals(Lan.QUERY)) {
                    byte[] answer = (Lan.REPLY + Build.MODEL).getBytes(StandardCharsets.UTF_8);
                    socket.send(new DatagramPacket(answer,answer.length,request.getSocketAddress()));
                }
            }
        } catch (IOException ignored) { }
    }

    void enroll(DataInputStream in, DataOutputStream out,String address) throws Exception {
        byte[] fingerprint = Identity.tls(this).fingerprint;
        byte[] commitment = Pairing.read32(in);
        byte[] challenge = Pairing.nonce();
        out.writeUTF(Pairing.REQUEST); out.write(challenge); out.flush();
        byte[] phone = Pairing.read32(in);
        if (!java.security.MessageDigest.isEqual(commitment, Pairing.hash(fingerprint,phone)))
            throw new IOException(net.darremote.Lang.t("تعذّر التحقق من طلب الاقتران","Unable to verify pairing"));
        String model=in.readUTF().replaceAll("[^a-zA-Z0-9 _.-]","").trim();
        if(model.length()>40)model=model.substring(0,40);
        String label=(model.isEmpty()?net.darremote.Lang.t("موبايل","Phone"):model)+" · "+address;
        int decision=Approval.confirm(Pairing.display(fingerprint,phone,challenge),label);
        if(decision==0)throw new IOException(net.darremote.Lang.t("رُفض طلب الاتصال","Connection denied"));
        String token=Grants.issue(this,label,decision==2);
        out.writeUTF("OK");out.writeUTF(token);out.writeBoolean(decision==2);
    }

    private long lastWake=-10000L;
    private synchronized void wakeDisplay() throws IOException {
        PowerManager pm=getSystemService(PowerManager.class);
        if(pm==null)throw new IOException("Power service unavailable");
        long now=SystemClock.elapsedRealtime();
        if(pm.isInteractive()||now-lastWake<4500)return;
        lastWake=now;
        startActivity(new Intent(this,WakeDisplay.class).putExtra("requested",now)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_NO_ANIMATION));
    }
    void handle(Socket socket) {
        try (final Socket s = socket;
             ) {
                    SSLSocket tls = (SSLSocket)s;
                    tls.setUseClientMode(false);
                    tls.startHandshake();
                    DataInputStream in = new DataInputStream(new BufferedInputStream(tls.getInputStream()));
                    DataOutputStream out = new DataOutputStream(new BufferedOutputStream(tls.getOutputStream()));
                    String auth = in.readUTF();
                    if (auth.equals(Pairing.REQUEST)) {
                        try { enroll(in,out,s.getInetAddress().getHostAddress()); } catch (Exception e) { out.writeUTF(e.getMessage() == null ? net.darremote.Lang.t("تعذّر الاقتران","Pairing failed") : e.getMessage()); }
                        out.flush();
                        return;
                    }
                    if (!Grants.accept(this,auth)) {
                        out.writeUTF("AUTH_REQUIRED");
                        out.flush();
                        return;
                    }
                    String cmd = in.readUTF();
                    String arg = in.readUTF();

                    try {
                        if(TvShare.awaiting()&&!Arrays.asList("FEATURES","PING","STATE").contains(cmd))
                            throw new IOException(Lang.t("أكّد أو ارفض مشاركة الشاشة بالريموت الأصلي","Accept or decline sharing with the TV remote"));
                        switch (cmd) {
                        case "SHUTDOWN1":
                            if(!"CONFIRM_POWER_OFF".equals(arg))throw new IOException("Confirmation required");
                            PowerOff.execute(this,auth);out.writeUTF("OK");break;
                        case "WAKE1": wakeDisplay();out.writeUTF("OK");break;
                        case "DESK1": DesktopScreen.serve(this,auth,s,in,out,"");return;
                        case "DESK2": DesktopScreen.serve(this,auth,s,in,out,arg);return;
                        case "PCM2": DesktopScreen.listen(this,auth,s,in,out,arg);return;
                        case "VIEWAV2": TvShare.serve(this,auth,s,in,out,false,true,arg.startsWith("F")?1920:arg.startsWith("H")?1280:960,arg.substring(1));return;
                        case "TVPCM2": TvShare.sound(this,auth,s,out,arg);return;
                        case "TV_PANEL1": InputPanel.showOnTv(this);out.writeUTF("OK");break;
                        case "TV_SETTINGS1":
                            startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                            out.writeUTF("OK");break;
                        case "VIEWHD1": TvShare.serve(this,auth,s,in,out,false,true,"FULL".equals(arg)?1920:1280,"");return;
                        case "VIEW1": TvShare.serve(this,auth,s,in,out,"NAV1".equals(arg)||"NAV1 TEXT1".equals(arg),"TEXT1".equals(arg)||"NAV1 TEXT1".equals(arg),960,"");return;
                        case "MEDIA1":
                            int key=net.darremote.ViewWire.media(arg);
                            if(key<0)throw new IOException("Invalid media key");
                            AudioManager audio=getSystemService(AudioManager.class);
                            long now=SystemClock.uptimeMillis();
                            audio.dispatchMediaKeyEvent(new android.view.KeyEvent(now,now,0,key,0));
                            audio.dispatchMediaKeyEvent(new android.view.KeyEvent(now,SystemClock.uptimeMillis(),1,key,0));
                            out.writeUTF("OK");break;
                        case "INPUTS1": InputSources.send(this,out);break;
                        case "SELECT_INPUT1": InputSources.open(this,arg);out.writeUTF("OK");break;
                        case "HAND2": Hand.serve(this,auth,s,in,out,"NAV1".equals(arg));return;
                        case "MOUSE1":
                            Mouse.serve(this,auth,s,in,out,"STREAM2".equals(arg));return;
                        case "FEATURES":
                            out.writeUTF("OK");out.writeUTF("LIVE1 RESUME3 LIVETLS1 INPUTS1 TV_PANEL1 TV_SETTINGS1 VIEW1 VIEWHD1 MEDIA1 TEXT1 POWER_DIALOG1 WAKE1 SHUTDOWN1 DESK1 DESK2 VIEWAV2 TAP2");break;
                        case "PING":
                            out.writeUTF("OK");
                            out.writeUTF(Build.MODEL);
                            break;
                        
                        case "STATE":
                            Transfer.status(out,arg);
                            // Optional trailer. Older controllers stop after the transfer state.
                            int power=0;
                            try{
                                android.view.Display display=getSystemService(android.hardware.display.DisplayManager.class)
                                    .getDisplay(android.view.Display.DEFAULT_DISPLAY);
                                int state=display==null?android.view.Display.STATE_UNKNOWN:display.getState();
                                if(state==android.view.Display.STATE_OFF||state==android.view.Display.STATE_DOZE||
                                   state==android.view.Display.STATE_DOZE_SUSPEND)power=2;
                                else if(state==android.view.Display.STATE_ON)power=1;
                                else if(!getSystemService(PowerManager.class).isInteractive())power=2;
                            }catch(RuntimeException ignored){}
                            out.writeByte(power);
                            int boots=-1;
                            try{boots=android.provider.Settings.Global.getInt(getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,-1);}
                            catch(RuntimeException ignored){}
                            out.writeInt(boots);
                            out.writeLong(android.os.SystemClock.elapsedRealtime());
                            break;
                        
                        case "PUT3":case "GET3":
                            s.setSoTimeout(180000);
                            Transfer.run(this,cmd.equals("PUT3"),arg,in,out);
                            break;
                        case "VOL+":
                        
                        case "VOL-":
                        
                        case "MUTE":
                            getSystemService(AudioManager.class).adjustStreamVolume(AudioManager.STREAM_MUSIC, cmd.equals("MUTE") ? AudioManager.ADJUST_TOGGLE_MUTE : cmd.equals("VOL+") ? 1 : -1, AudioManager.FLAG_SHOW_UI);
                            out.writeUTF("OK");
                            break;
                        
                        case "PLAY":
                            URL url = new URL(arg);
                            if (!CastLink.valid(url,s.getInetAddress())) throw new IOException(net.darremote.Lang.t("عنوان بث غير صالح","Invalid cast address"));
                            playUrl = arg;
                            startActivity(new Intent(this, Main.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("play", arg));
                            out.writeUTF("OK");
                            break;
                        
                        default:
                            if (!Arrays.asList("POWER_DIALOG1", "SWIPE", "HOME", "BACK", "TEXT", "UP", "DOWN", "LEFT", "RIGHT", "OK").contains(cmd)) throw new IOException("أمر غير معروف");
                            if(!cmd.equals("POWER_DIALOG1")&&InputPanel.handle(cmd)){out.writeUTF("OK");break;}
                            Keys k = Keys.active;
                            if (k == null || !AccessPage.allowed(k)) throw new IOException(net.darremote.Lang.t("فعّل خدمة Dr Remote من إمكانية الوصول بالشاشة","Enable Dr Remote in TV Accessibility settings"));
                            FutureTask<Boolean> task = new FutureTask<>(()->k.press(cmd, arg));
                            new Handler(Looper.getMainLooper()).post(task);
                            if (!task.get(3, TimeUnit.SECONDS)) throw new IOException(net.darremote.Lang.t("التطبيق المفتوح لم يستجب للزر","Active app did not respond"));
                            out.writeUTF("OK");
                        
                        }
                    } catch (Exception e) {
                        out.writeUTF(e.getMessage() == null ? net.darremote.Lang.t("تعذّر التنفيذ","Action failed") : e.getMessage());
                    }
                    out.flush();
                } catch (Exception e) {
                    android.util.Log.w("DrRemoteTLS","Receiver connection failed",e);
                }
            }
            
            public void onDestroy() {
                running = false; TvShare.end(); Grants.stop();Mouse.UI.post(Mouse::clear);
                if (discoverySocket != null) discoverySocket.close();
                try {
                    listener.close();
                } catch (Exception ignored) {
                }
                try {
                    nsd.unregisterService(registration);
                } catch (Exception ignored) {
                }
                pool.shutdownNow();
                super.onDestroy();
            }
        }

