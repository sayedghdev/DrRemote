package net.darremote.tv;

import android.content.Context;
import android.graphics.Color;
import android.media.*;
import android.os.Build;
import android.view.*;
import android.widget.FrameLayout;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.util.Arrays;
import net.darremote.LiveFrames;

/** Decode the paired live stream without the file player's network read-ahead. */
final class LiveScreen extends SurfaceView implements SurfaceHolder.Callback {
    interface Failure {void show(String message);}
    final String url;
    final Failure failure;
    volatile boolean closed;
    volatile HttpURLConnection connection;
    int width=16,height=9;
    LiveScreen(Context context,String url,Failure failure){
        super(context);this.url=url;this.failure=failure;getHolder().addCallback(this);
    }
    protected void onMeasure(int ws,int hs){
        int w=MeasureSpec.getSize(ws),h=MeasureSpec.getSize(hs);
        double scale=Math.min((double)w/width,(double)h/height);
        setMeasuredDimension(Math.max(1,(int)(width*scale)),Math.max(1,(int)(height*scale)));
    }
    public void surfaceCreated(SurfaceHolder holder){
        new Thread(()->play(holder.getSurface()),"DrRemote-live-player").start();
    }
    public void surfaceChanged(SurfaceHolder holder,int fmt,int w,int h){}
    public void surfaceDestroyed(SurfaceHolder holder){close();}
    void close(){
        closed=true;
        HttpURLConnection h=connection;
        if(h!=null)new Thread(h::disconnect,"DrRemote-close").start();
    }
    void acknowledgeAudio(){
        new Thread(()->{
            HttpURLConnection c=null;
            try{c=CastLink.open(url+"/audio-started");
                c.setConnectTimeout(2000);c.setReadTimeout(2000);c.getResponseCode();}
            catch(IOException ignored){}finally{if(c!=null)c.disconnect();}
        },"DrRemote-audio-ready").start();
    }
    private void play(Surface surface){
        MediaCodec decoder=null;LiveSound speaker=null;
        try{
            HttpURLConnection c=CastLink.open(url);
            c.setRequestProperty("X-Dr-Audio","pcm1");
            connection=c;c.setConnectTimeout(4000);c.setReadTimeout(6000);
            if(closed)return;
            try(DataInputStream in=new DataInputStream(new BufferedInputStream(c.getInputStream(),16384))){
                if(in.readInt()!=LiveFrames.MAGIC)throw new IOException("Invalid stream");
                int w=in.readUnsignedShort(),h=in.readUnsignedShort();boolean sound=in.readBoolean();
                if(w<16||h<16||w>4096||h>4096)throw new IOException("Invalid video size");
                post(()->{width=w;height=h;requestLayout();});
                boolean separate="pcm1".equalsIgnoreCase(c.getHeaderField("X-Dr-Audio"))&&!sound;
                if(sound||separate)speaker=new LiveSound(this,separate);
                long delay=speaker==null?40000000L:125000000L;
                long anchor=-1;
                MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
                while(!closed){
                    LiveFrames.Packet packet=new LiveFrames.Packet(in);
                    long now=System.nanoTime(),pts=packet.us*1000;
                    if(anchor<0)anchor=now-pts;
                    // Reset the presentation clock after a network stall.
                    if(now-anchor-pts>250000000L)anchor=now-pts;
                    if(packet.kind==LiveFrames.PCM){
                        if(sound&&speaker!=null)speaker.queue.push(packet.data,packet.data.length);
                    }else{
                        if(decoder==null){
                            if(packet.kind!=LiveFrames.KEY)continue;
                            MediaFormat f=MediaFormat.createVideoFormat("video/avc",w,h);
                            byte[] sps=parameter(packet.data,7),pps=parameter(packet.data,8);
                            if(sps==null||pps==null)continue;
                            f.setByteBuffer("csd-0",ByteBuffer.wrap(sps));f.setByteBuffer("csd-1",ByteBuffer.wrap(pps));
                            f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,Math.max(512*1024,w*h));
                            if(Build.VERSION.SDK_INT>=30)f.setInteger(MediaFormat.KEY_LOW_LATENCY,1);
                            decoder=MediaCodec.createDecoderByType("video/avc");
                            try{decoder.configure(f,surface,null,0);}
                            catch(IllegalArgumentException e){decoder.reset();f.setInteger("low-latency",0);decoder.configure(f,surface,null,0);}
                            decoder.start();
                        }
                        int slot;
                        do{drain(decoder,info,anchor,delay);slot=decoder.dequeueInputBuffer(4000);}while(slot<0&&!closed);
                        if(closed)break;
                        ByteBuffer b=decoder.getInputBuffer(slot);b.clear();b.put(packet.data);
                        decoder.queueInputBuffer(slot,0,packet.data.length,packet.us,0);
                    }
                    if(decoder!=null)drain(decoder,info,anchor,delay);
                }
            }
        }catch(Exception e){if(!closed)post(()->{if(!closed)failure.show(e.getMessage());});}
        finally{
            if(decoder!=null)try{decoder.release();}catch(Exception ignored){}
            if(speaker!=null)speaker.close();
            if(connection!=null)connection.disconnect();
        }
    }
    static void drain(MediaCodec decoder,MediaCodec.BufferInfo info,long anchor,long delay){
        for(;;){
            int ix=decoder.dequeueOutputBuffer(info,0);
            if(ix==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED||ix==MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED)continue;
            if(ix<0)return;
            long now=System.nanoTime(),when=anchor+info.presentationTimeUs*1000+delay;
            if(when<now-180000000L)decoder.releaseOutputBuffer(ix,false);
            else decoder.releaseOutputBuffer(ix,Math.max(now,Math.min(when,now+delay+30000000L)));
        }
    }
    private static int prefix(byte[] a,int i){
        if(i+3>a.length||a[i]!=0||a[i+1]!=0)return 0;
        if(a[i+2]==1)return 3;
        return i+3<a.length&&a[i+2]==0&&a[i+3]==1?4:0;
    }
    static byte[] parameter(byte[] a,int type){
        for(int i=0;i<a.length-3;i++){
            int n=prefix(a,i);
            if(n==0||i+n>=a.length)continue;
            if((a[i+n]&31)==type){
                int end=i+n+1;
                while(end<a.length&&prefix(a,end)==0)end++;
                return Arrays.copyOfRange(a,i,end);
            }
            i+=n-1;
        }
        return null;
    }
}
