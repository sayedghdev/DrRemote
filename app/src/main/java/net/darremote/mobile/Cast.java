package net.darremote.mobile;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.*;
import android.net.Uri;
import android.os.*;
import android.util.DisplayMetrics;
import android.view.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public class Cast extends Service {
    volatile ServerSocket listener;
    volatile boolean alive;
    MediaProjection projection;
    static volatile boolean running;
    static volatile String status = "";
    final LiveFeed feed = new LiveFeed();
    final java.util.concurrent.atomic.AtomicInteger subscribers = new java.util.concurrent.atomic.AtomicInteger();
    volatile long lastReader;
    volatile boolean requested;
    volatile boolean direct;
    volatile InetAddress splitReceiver;
    final AtomicBoolean pcmActive=new AtomicBoolean();
    volatile long lastPayload;
    final ScheduledExecutorService watchdog = Executors.newSingleThreadScheduledExecutor();
    private WebRoom web;
    private volatile HlsWindow window;
    Uri media;
    String mime;
    String path;
    long length = -1;
    final Set<Socket> clients = Collections.synchronizedSet(new HashSet<>());
    final ExecutorService workers = Executors.newFixedThreadPool(3);
    final AtomicBoolean liveReader = new AtomicBoolean();
    
    public IBinder onBind(Intent i) {
        return null;
    }
    
    public int onStartCommand(Intent i, int f, int id) {
        if (i == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (alive) {
            android.widget.Toast.makeText(this, net.darremote.Lang.t("أوقف البث الحالي أولاً","Stop the current cast first"), 0).show();
            return START_NOT_STICKY;
        }
        Intent grant = i.getParcelableExtra("grant");
        media = i.getData();
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("cast", net.darremote.Lang.t("مشاركة الشاشة","Screen sharing"), 2));
        screenCast = grant != null;
        started = System.currentTimeMillis();
        current = this;
        Notification n = notification();
        if (Build.VERSION.SDK_INT >= 29) startForeground(2, n, grant == null ? ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE : ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION); else startForeground(2, n);
        alive = true;
        running = true;
        status = net.darremote.Lang.t("جاري توصيل البث بالشاشة…","Connecting to the TV…");
        lastReader = SystemClock.elapsedRealtime();
        try {
            if (grant != null) {
                mime = i.getStringExtra("renderer").isEmpty() ? "video/mp2t" : "video/mpeg";
                projection = getSystemService(MediaProjectionManager.class).getMediaProjection(Activity.RESULT_OK, grant);
                projection.registerCallback(new MediaProjection.Callback(){
                    
                    public void onStop() {
                        stopSelf();
                    }
                }, new Handler(Looper.getMainLooper()));

            }
            new Thread(()->{
                try {
                    if (grant == null) {
                        mime=getContentResolver().getType(media);
                        if(mime==null)mime="application/octet-stream";
                        try(android.content.res.AssetFileDescriptor fd=getContentResolver().openAssetFileDescriptor(media,"r")){
                            if(fd!=null)length=fd.getLength();
                        }
                    }
                    if("WEB".equals(i.getStringExtra("renderer"))){
                        web=WebPanel.active;
                        if(web==null||!web.token.equals(i.getStringExtra("room"))||web.listener.isClosed())throw new IOException("TV disconnected");
                        HlsWindow stream=new HlsWindow();
                        window=stream; status=net.darremote.Lang.t("مشاركة الشاشة مع مشغّل التلفزيون","Sharing with TV player");web.live=stream; web.event("LIVE "+stream.id);
                        try(ScreenEncoder encoder=new ScreenEncoder(this,projection)){
                            encoder.run(stream,false,()->alive&&!stream.closed,notice->status=notice,()->{});
                        }finally{stopSelf();}
                    }else serve(i);
                } catch(Exception e){if(alive)error(e);}
            },"DrRemote-HTTP").start();
            watchdog.scheduleAtFixedRate(()->{
                if(window!=null){
                    long last=window.lastRead;
                    if(window.closed||!web.online()||(last!=0&&System.nanoTime()-last>18000000000L)||(last==0&&SystemClock.elapsedRealtime()-lastReader>30000)){
                        if(alive)error(new IOException("TV stream unavailable"));
                    }
                    return;
                }
                if(alive && media==null && subscribers.get()>0 && SystemClock.elapsedRealtime()-lastPayload>30000){
                    error(new IOException(net.darremote.Lang.t("توقفت الشاشة عن قراءة البث. جرّب الاتصال مرة تانية.","TV stopped reading the stream. Reconnect.")));return;
                }
                if(alive && subscribers.get()==0 && SystemClock.elapsedRealtime()-lastReader>20000){
                    error(new IOException(requested?net.darremote.Lang.t("انقطع اتصال المشغّل بالبث","Player disconnected"):net.darremote.Lang.t("المشغّل لم يطلب البث خلال 20 ثانية. جرّب العرض على تطبيق الشاشة.","Player did not respond in 20 seconds. Try the TV app.")));
                }
            },2,2,TimeUnit.SECONDS);
        } catch (Exception e) {
            error(e);
        }
        return START_NOT_STICKY;
    }
    
    // Service lifecycle and explicit broadcasts run on the main thread.
    private static Cast current;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private long started;
    private boolean screenCast, confirming;
    private String token = UUID.randomUUID().toString();
    private final Runnable timeout = () -> {
        if (current == this && alive && confirming) refresh(false);
    };

    private PendingIntent command(String action) {
        Intent i = new Intent(this, Action.class).setAction(action)
            .setData(Uri.parse("drremote://cast/" + token));
        return PendingIntent.getBroadcast(this, 0, i, PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification notification() {
        String title = screenCast ? net.darremote.Lang.t("بث الشاشة شغّال","Sharing your screen") : net.darremote.Lang.t("بث الوسائط شغّال","Casting media");
        Notification.Builder b = new Notification.Builder(this, "cast")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setCategory(Notification.CATEGORY_SERVICE).setOngoing(true).setOnlyAlertOnce(true)
            .setWhen(started).setShowWhen(true).setUsesChronometer(true)
            .setContentTitle(confirming ? net.darremote.Lang.t("هل تريد إيقاف البث؟","Stop casting?") : title)
            .setContentText(confirming ? title + net.darremote.Lang.t(" • وسّع الإشعار للاختيار"," • Expand to choose") : net.darremote.Lang.t("اضغط هنا للتحكم في البث","Tap to manage casting"));
        if (Build.VERSION.SDK_INT >= 31)
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        if (confirming) {
            b.addAction(0, net.darremote.Lang.t("نعم","Yes"), command("yes")).addAction(0, net.darremote.Lang.t("لا","No"), command("no"));
        } else {
            PendingIntent ask = command("ask");
            b.setContentIntent(ask).addAction(0, net.darremote.Lang.t("إيقاف البث","Stop casting"), ask);
        }
        return b.build();
    }

    private void refresh(boolean ask) {
        ui.removeCallbacks(timeout);
        confirming = ask;
        token = UUID.randomUUID().toString();
        getSystemService(NotificationManager.class).notify(2, notification());
        if (ask) ui.postDelayed(timeout, 15000);
    }

    public static class Action extends BroadcastReceiver {
        public void onReceive(Context context, Intent intent) {
            Cast c = current;
            if (c == null || !c.alive || intent.getData() == null ||
                !c.token.equals(intent.getData().getLastPathSegment())) return;
            String action = intent.getAction();
            if (!c.confirming && "ask".equals(action)) c.refresh(true);
            else if (c.confirming && "no".equals(action)) c.refresh(false);
            else if (c.confirming && "yes".equals(action)) {
                current = null;
                status = net.darremote.Lang.t("تم إيقاف البث","Casting stopped");
                c.stopSelf();
            }
        }
    }

    void startEncoder() {
        if(!liveReader.compareAndSet(false,true))return;
        new Thread(()->{
            try(ScreenEncoder encoder=new ScreenEncoder(this,projection)){
                encoder.run(feed,false,()->alive,notice->{status=notice;new Handler(Looper.getMainLooper()).post(()->android.widget.Toast.makeText(this,notice,1).show());},this::quietPhone);
            }catch(Exception e){if(alive)error(e);}
            finally{feed.finish();}
        },"DrRemote-encoder").start();
    }

    void serve(Intent i) {
        try {

            if (!alive) return;
            String renderer = i.getStringExtra("renderer");
            String host = i.getStringExtra("host");
            if (!renderer.isEmpty()) host = new URL(renderer.split("\n")[0]).getHost();
            String local;
            try (final DatagramSocket route = new DatagramSocket();) {
                route.connect(InetAddress.getByName(host), 9);
                local = route.getLocalAddress().getHostAddress();
            }
            direct=media==null && renderer.isEmpty() && Peer.supports(host,i.getStringExtra("code"),"LIVE1");
            boolean encrypted=direct && Peer.supports(host,i.getStringExtra("code"),"LIVETLS1");
            InetAddress receiver=InetAddress.getByName(host);
            net.darremote.tv.ReceiverTls tls=null;
            if(encrypted){
                char[] pwd=UUID.randomUUID().toString().toCharArray();
                tls=new net.darremote.tv.ReceiverTls(net.darremote.tv.ReceiverTls.generate(pwd),pwd);
                Arrays.fill(pwd,(char)0);
            }
            try(ServerSocket s=(encrypted?tls.context.getServerSocketFactory():javax.net.ServerSocketFactory.getDefault()).createServerSocket(0,8,InetAddress.getByName(local))){
            listener=s;
            if(!alive)return;
            path = (encrypted?"/"+net.darremote.Common.hex(tls.fingerprint):"") + "/" + UUID.randomUUID() + (direct?".drlive":"") + (media==null && !renderer.isEmpty()?".ts":"");
            String url = (encrypted?"https://":"http://") + local + ":" + s.getLocalPort() + path;
            new Thread(()->{
                try {
                    if (!renderer.isEmpty()) Dlna.play(renderer, url, mime); else {
                        try (final Peer p = new Peer(i.getStringExtra("host"), i.getStringExtra("code"), "PLAY", url);) {
                            p.ok();
                        }
                    }
                } catch (Exception e) {
                    if (alive) error(e);
                }
            }).start();
            while (alive) {
                Socket client = s.accept();
                if(!alive || !receiver.equals(client.getInetAddress()) || clients.size()>=8){client.close();continue;}
                clients.add(client);
                try{workers.execute(()->http(client));}
                catch(RejectedExecutionException e){clients.remove(client);client.close();}
            }
            }
        } catch (Exception e) {
            if (alive) error(e);
        }
    }
    
    void http(Socket client) {
        boolean counted = false;
        try (final Socket s = client;) {
            s.setTcpNoDelay(true);
            if(direct)s.setSendBufferSize(65536);
            s.setSoTimeout(6000);
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream()));
            String request = r.readLine();
            if (request == null) return;
            String[] parts = request.split(" ");
            if(direct && parts.length==3 && "GET".equals(parts[0]) && parts[1].equals(path+"/pcm")
                    && s.getInetAddress().equals(splitReceiver) && subscribers.get()>0 && pcmActive.compareAndSet(false,true)){
                try(ScreenEncoder capture=new ScreenEncoder(this,projection)){
                    for(int i=0;i<80;i++){String h=r.readLine();if(h==null||h.isEmpty())break;}
                    s.setSendBufferSize(12288);
                    capture.startPlaybackAudio(true);
                    OutputStream audioOut=s.getOutputStream();
                    audioOut.write("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nConnection: close\r\n\r\n".getBytes("US-ASCII"));
                    audioOut.flush();
                    new AudioSender().stream(capture.record,audioOut,()->alive&&subscribers.get()>0);
                }finally{pcmActive.set(false);restorePhone();}
                return;
            }
            if(direct && parts.length==3 && parts[0].equals("GET") && parts[1].equals(path+"/audio-started") && subscribers.get()>0 && (splitReceiver==null || (pcmActive.get()&&s.getInetAddress().equals(splitReceiver)))){
                quietPhone();s.getOutputStream().write("HTTP/1.1 204 No Content\r\nConnection: close\r\n\r\n".getBytes("US-ASCII"));return;
            }
            if (parts.length != 3 || !parts[1].equals(path) || !(parts[0].equals("GET") || parts[0].equals("HEAD"))) return;
            String line;
            String range = "";
            boolean requestedPcm=false;
            for(int k=0;k<80&&(line=r.readLine())!=null&&!line.isEmpty();k++){
                if(line.toLowerCase(Locale.US).startsWith("range:"))range=line.substring(6).trim();
                if(line.trim().equalsIgnoreCase("X-Dr-Audio: pcm1"))requestedPcm=true;
            }
            boolean split=direct&&requestedPcm&&parts[0].equals("GET")&&Build.VERSION.SDK_INT>=29
                && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED;
            OutputStream out = s.getOutputStream();
            long start = 0;
            long end = length - 1;
            boolean partial = media != null && length > 0 && range.matches("bytes=[0-9]+-[0-9]*");
            if (partial) {
                String[] bounds = range.substring(6).split("-", -1);
                start = Long.parseLong(bounds[0]);
                if (!bounds[1].isEmpty()) end = Math.min(end, Long.parseLong(bounds[1]));
                if (start > end) {
                    out.write(("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */" + length + "\r\n\r\n").getBytes("US-ASCII"));
                    return;
                }
            }
            String head = "HTTP/1.1 " + (partial ? "206 Partial Content" : "200 OK") + "\r\nContent-Type: " + (direct?"application/octet-stream":mime) + "\r\nConnection: close\r\ntransferMode.dlna.org: Streaming\r\n" + (partial ? "Content-Range: bytes " + start + "-" + end + "/" + length + "\r\n" : "") + (length >= 0 ? "Accept-Ranges: bytes\r\nContent-Length: " + (end - start + 1) + "\r\n" : "") + "\r\n";
            if(split)head=head.substring(0,head.length()-2)+"X-Dr-Audio: pcm1\r\n\r\n";
            out.write(head.getBytes("US-ASCII"));
            out.flush();
            if (parts[0].equals("HEAD")) return;
            requested=true;lastReader=SystemClock.elapsedRealtime();lastPayload=lastReader;subscribers.incrementAndGet();counted=true;
            status=net.darremote.Lang.t("الشاشة متصلة بالبث","TV connected");
            if (media == null) {
                if(direct){
                    if(!liveReader.compareAndSet(false,true))return;
                    if(split)splitReceiver=s.getInetAddress();
                    try(ScreenEncoder encoder=new ScreenEncoder(this,projection)){
                        encoder.splitSound=split;
                        BufferedOutputStream wire=new BufferedOutputStream(out,16384){
                            @Override public void flush()throws IOException{super.flush();lastPayload=SystemClock.elapsedRealtime();}
                        };
                        encoder.run(wire,true,()->alive,note->status=note,()->{});
                    }finally{stopSelf();}
                    return;
                }
                BlockingQueue<byte[]> q=feed.subscribe();
                try{startEncoder();feed.stream(q,out,()->alive,()->lastPayload=SystemClock.elapsedRealtime());}
                finally{feed.unsubscribe(q);}
                return;
            }
            try (InputStream in=getContentResolver().openInputStream(media)) {
                long skip = start;
                while (skip > 0) {
                    long n = in.skip(skip);
                    if (n == 0) {
                        if (in.read() == -1) return;
                        n = 1;
                    }
                    skip -= n;
                }
                byte[] b = new byte[32768];
                long left = length < 0 ? Long.MAX_VALUE : end - start + 1;
                while (alive && left > 0) {
                    int n = in.read(b, 0, (int)Math.min(left, b.length));
                    if (n < 0) break;
                    out.write(b, 0, n);
                    left -= n;
                }
            }
        } catch (Exception e) {
            android.util.Log.d("DrRemoteCast","Media reader disconnected: "+e.getClass().getSimpleName());
        } finally {
            clients.remove(client);
            if(counted){lastReader=SystemClock.elapsedRealtime();if(subscribers.decrementAndGet()==0)restorePhone();}
        }
    }

    private synchronized void quietPhone(){
        if(alive && media==null && subscribers.get()>0)CastVolume.mute(this);
    }
    private synchronized void restorePhone(){CastVolume.restore(this);}
    void error(Exception e) {
        status=net.darremote.Lang.t("تعذّر البث • ","Cast failed • ")+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());
        String message=status;
        new Handler(Looper.getMainLooper()).post(()->android.widget.Toast.makeText(this,message,1).show());
        stopSelf();
    }

    public void onDestroy(){
        if (current == this) current = null;
        ui.removeCallbacks(timeout);
        stopForeground(STOP_FOREGROUND_REMOVE);
        alive=false;running=false;restorePhone();
        watchdog.shutdownNow();
        if(window!=null){window.close();if(web!=null&&web.live==window){web.live=null;web.event("END");}}
        feed.finish();
        try{if(listener!=null)listener.close();}catch(IOException ignored){}
        synchronized(clients){for(Socket socket:clients)try{socket.close();}catch(IOException ignored){}}
        workers.shutdownNow();
        if(projection!=null)projection.stop();
        super.onDestroy();
    }
}
