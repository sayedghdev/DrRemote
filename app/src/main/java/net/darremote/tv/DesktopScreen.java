package net.darremote.tv;
import android.app.Activity;
import android.content.Intent;
import android.graphics.*;
import android.media.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.Socket;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import net.darremote.Lang;

public final class DesktopScreen extends Activity {
    static final class Session {
        final Socket socket;
        volatile DesktopScreen display;
        final CountDownLatch started=new CountDownLatch(1);
        final String auth,tag;
        final AtomicReference<Socket> sound=new AtomicReference<>();
        volatile int drops;
        Session(Socket s,String a,String key){socket=s;auth=a;tag=key;}
    }
    private static final AtomicReference<Session> current=new AtomicReference<>();
    private Session own;
    private ImageView image;
    public void onCreate(Bundle state){
        super.onCreate(state);own=current.get();
        if(own==null){finish();return;}
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        image=new ImageView(this);image.setBackgroundColor(Color.BLACK);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        setContentView(image);own.display=this;own.started.countDown();
        Toast.makeText(this,Lang.t("مشاركة الكمبيوتر • رجوع للإيقاف","PC sharing • Back to stop"),Toast.LENGTH_SHORT).show();
    }
    public void onDestroy(){
        if(own!=null&&own.display==this)try{own.socket.close();}catch(Exception ignored){}
        super.onDestroy();
    }
    static class Player {
        AudioTrack track;
        int filled;
        void write(byte[] bytes,int n)throws IOException{
            if(track==null){
                int min=AudioTrack.getMinBufferSize(48000,AudioFormat.CHANNEL_OUT_STEREO,AudioFormat.ENCODING_PCM_16BIT);
                if(min<=0)throw new IOException("Audio unavailable");
                track=new AudioTrack(AudioManager.STREAM_MUSIC,48000,AudioFormat.CHANNEL_OUT_STEREO,AudioFormat.ENCODING_PCM_16BIT,Math.max(26880,min),AudioTrack.MODE_STREAM);
                if(track.getState()!=AudioTrack.STATE_INITIALIZED)throw new IOException("Audio unavailable");
            }
            for(int off=0;off<n;){
                int len=filled<23040?Math.min(n-off,23040-filled):n-off;
                int done=track.write(bytes,off,len,AudioTrack.WRITE_BLOCKING);
                if(done<=0)throw new IOException("Audio write failed");
                off+=done;
                if(filled<23040){filled+=done;if(filled>=23040)track.play();}
            }
        }
        void release(){if(track!=null)track.release();}
    }
    static void listen(Hub hub,String auth,Socket socket,DataInputStream in,DataOutputStream out,String tag)throws Exception{
        Session s=current.get();
        if(s==null||tag.length()!=36||!s.auth.equals(auth)||!s.tag.equals(tag)||!s.sound.compareAndSet(null,socket))throw new IOException("Session unavailable");
        Player player=new Player();
        try{
            if(current.get()!=s)return;
            socket.setSoTimeout(0);socket.setTcpNoDelay(true);
            out.writeUTF("OK");out.flush();
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
            byte[] data=new byte[3840];
            while(hub.running&&current.get()==s){
                in.readFully(data);
                if(current.get()!=s||!Grants.accept(hub,auth))return;
                player.write(data,data.length);
                s.drops=player.track.getUnderrunCount();
            }
        }finally{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT);
            player.release();s.sound.compareAndSet(socket,null);
        }
    }
    static void serve(Hub hub,String auth,Socket socket,DataInputStream in,DataOutputStream out,String tag)throws Exception{
        if(!tag.isEmpty()&&tag.length()!=36)throw new IOException("Invalid session");
        Session session=new Session(socket,auth,tag);
        if(!current.compareAndSet(null,session))throw new IOException("Display busy");
        Player audio=new Player();
        try{
            socket.setSoTimeout(12000);socket.setTcpNoDelay(true);
            hub.startActivity(new Intent(hub,DesktopScreen.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            if(!session.started.await(6,TimeUnit.SECONDS))throw new IOException("Open Dr Remote on TV");
            out.writeUTF("OK");out.flush();
            while(hub.running){
                int type=in.readUnsignedByte();if(type==0)return;
                int n=in.readInt();
                if(n<1||n>2000000||!Grants.accept(hub,auth))return;
                byte[] bytes=new byte[n];in.readFully(bytes);
                if(type==2){
                    if(n>65536||n%4!=0)return;
                    if(!tag.isEmpty())return;
                    audio.write(bytes,n);
                }else if(type==1){
                    BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
                    BitmapFactory.decodeByteArray(bytes,0,n,o);
                    if(o.outWidth<1||o.outHeight<1||o.outWidth>1920||o.outHeight>1920)return;
                    Bitmap frame=BitmapFactory.decodeByteArray(bytes,0,n);if(frame==null)return;
                    DesktopScreen view=session.display;
                    CountDownLatch shown=new CountDownLatch(1);
                    view.runOnUiThread(()->{view.image.setImageBitmap(frame);shown.countDown();});
                    if(!shown.await(2,TimeUnit.SECONDS))return;
                    out.writeByte(1);if(!tag.isEmpty())out.writeInt(session.drops);out.flush();
                }else return;
            }
        }finally{
            audio.release();
            current.compareAndSet(session,null);
            Socket stream=session.sound.getAndSet(null);
            if(stream!=null)try{stream.close();}catch(Exception ignored){}
            DesktopScreen view=session.display;if(view!=null)view.runOnUiThread(view::finish);
        }
    }
}
