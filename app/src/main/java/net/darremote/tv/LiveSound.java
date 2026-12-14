package net.darremote.tv;

import android.media.*;
import android.os.Process;
import android.os.SystemClock;
import java.io.*;
import java.net.*;
import net.darremote.PcmQueue;

/** Playback is independent of the H.264 decoder and its surface queue. */
final class LiveSound implements AutoCloseable {
    final LiveScreen screen;
    final boolean separate;
    final PcmQueue queue=new PcmQueue();
    volatile boolean closed;
    volatile HttpURLConnection link;
    final Thread player;
    volatile int generation;
    LiveSound(LiveScreen screen,boolean separate){
        this.screen=screen;this.separate=separate;
        player=new Thread(this::play,"DrRemote-PCM-out");
        player.start();
        if(separate)new Thread(this::read,"DrRemote-PCM-net").start();
    }
    boolean active(){return !closed&&!screen.closed;}
    public void close(){
        closed=true;player.interrupt();
        HttpURLConnection c=link;
        if(c!=null)new Thread(c::disconnect,"DrRemote-PCM-close").start();
    }
    void read(){
        int retries=0;
        while(active()){
            HttpURLConnection c=null;
            try{
                c=CastLink.open(screen.url+"/pcm");link=c;
                c.setConnectTimeout(3000);c.setReadTimeout(3500);
                c.setInstanceFollowRedirects(false);c.setUseCaches(false);
                if(!active())return;
                if(c.getResponseCode()!=200)throw new IOException("No sound channel");
                try(DataInputStream in=new DataInputStream(new BufferedInputStream(c.getInputStream(),8192))){
                    byte[] block=new byte[PcmQueue.BYTES];
                    generation++;
                    while(active()){
                        in.readFully(block);queue.push(block,block.length);retries=0;
                    }
                }
            }catch(Exception e){
                if(!active())return;
                if(++retries>=3){
                    screen.post(()->{if(active())android.widget.Toast.makeText(screen.getContext(),net.darremote.Lang.t("تعذّر استقبال الصوت. أعد البث وتأكد من إذن الصوت على الموبايل","Cannot receive audio. Restart casting and check phone audio permission."),1).show();});
                    return;
                }
                SystemClock.sleep(450);
            }finally{if(c!=null)c.disconnect();link=null;}
        }
    }
    private AudioTrack open()throws IOException{
        int min=AudioTrack.getMinBufferSize(48000,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT);
        AudioTrack track=new AudioTrack.Builder()
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
            .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(Math.max(min,PcmQueue.BYTES*6)).setTransferMode(AudioTrack.MODE_STREAM).build();
        if(track.getState()!=AudioTrack.STATE_INITIALIZED){track.release();throw new IOException("AudioTrack init");}
        return track;
    }
    void play(){
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
        int errors=0,ack=-1;
        while(active()){
            AudioTrack speaker=null;
            try{
                speaker=open();
                int queued=0,underruns=0;
                boolean playing=false;
                long logTime=SystemClock.elapsedRealtime();
                while(active()){
                    byte[] frame=queue.next(300);
                    if(frame==null){
                        if(playing){speaker.pause();speaker.flush();queued=0;playing=false;}
                        continue;
                    }
                    int offset=0;
                    while(active()&&offset<frame.length){
                        int n=speaker.write(frame,offset,frame.length-offset,AudioTrack.WRITE_BLOCKING);
                        if(n<=0)throw new IOException("AudioTrack write "+n);
                        offset+=n;queued+=n;
                    }
                    if(!active())return;
                    if(!playing&&queued>=PcmQueue.BYTES*5){
                        speaker.play();playing=true;errors=0;
                    }
                    if(playing&&ack!=generation){ack=generation;screen.acknowledgeAudio();}
                    if(SystemClock.elapsedRealtime()-logTime>=10000){
                        int current=speaker.getUnderrunCount();
                        android.util.Log.i("DrRemotePCM","separate="+separate+" underruns10s="+(current-underruns)+" droppedTotal="+queue.dropped);
                        underruns=current;logTime=SystemClock.elapsedRealtime();
                    }
                }
            }catch(Exception e){
                if(!active())return;
                if(++errors>=3){screen.post(()->{if(active())screen.failure.show(net.darremote.Lang.t("تعذّر تشغيل صوت الشاشة. أعد البث","Cannot play audio. Restart casting."));});return;}
                SystemClock.sleep(200);
            }finally{if(speaker!=null)speaker.release();}
        }
    }
}
