package net.darremote.mobile;

import android.content.*;
import android.content.pm.PackageManager;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.MediaProjection;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.function.BooleanSupplier;

final class ScreenEncoder implements AutoCloseable {
    final Context context;
    final MediaProjection projection;
    boolean splitSound;
    MediaCodec video, audio;
    AudioRecord record;
    Surface surface;
    VirtualDisplay display;
    byte[] config = new byte[0];
    int audioSlot = -1;
    long samples, videoBase = -1, videoDelay;
    interface Notice { void show(String text); }

    ScreenEncoder(Context context, MediaProjection projection) {
        this.context=context; this.projection=projection;
    }

    void run(OutputStream destination, boolean direct, BooleanSupplier active, Notice notice, Runnable onAudio) throws Exception {
        DisplayMetrics m=new DisplayMetrics();
        context.getSystemService(WindowManager.class).getDefaultDisplay().getRealMetrics(m);
        float scale=Math.min(1f,1280f/Math.max(m.widthPixels,m.heightPixels));
        int w=Math.max(16,(int)(m.widthPixels*scale)/16*16);
        int h=Math.max(16,(int)(m.heightPixels*scale)/16*16);
        MediaFormat format=MediaFormat.createVideoFormat("video/avc",w,h);
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        format.setInteger(MediaFormat.KEY_BIT_RATE,direct?1600000:2500000);
        if(direct&&Build.VERSION.SDK_INT>=29)format.setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER,24f);
        format.setInteger(MediaFormat.KEY_FRAME_RATE,24);
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1);
        format.setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER,100000);
        if(Build.VERSION.SDK_INT>=29)format.setInteger(MediaFormat.KEY_MAX_B_FRAMES,0);
        video=MediaCodec.createEncoderByType("video/avc");
        video.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);
        surface=video.createInputSurface();
        video.start();
        if(!splitSound && Build.VERSION.SDK_INT>=29 && context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) {
            try { startPlaybackAudio(direct); }
            catch(Exception e) { releaseAudio(); notice.show(net.darremote.Lang.t("تعذّر التقاط صوت الوسائط. البث مستمر بالصورة.","Audio capture failed. Continuing with video.")); }
        }
        if(!active.getAsBoolean()) return;
        display=projection.createVirtualDisplay("Dr Remote",w,h,m.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,surface,null,null);
        TransportStream mux=new TransportStream(destination,audio!=null);
        net.darremote.LiveFrames frames=direct?new net.darremote.LiveFrames(destination,w,h,record!=null):null;
        byte[] pcm=new byte[1920];
        boolean announced=false;
        long start=System.nanoTime()/1000;
        MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
        while(active.getAsBoolean()) {
            if(direct && record!=null){
                int n=record.read(pcm,0,pcm.length,AudioRecord.READ_NON_BLOCKING);
                if(n<0)throw new IOException("Audio capture stopped ("+n+")");
                if(n>0){frames.write(net.darremote.LiveFrames.PCM,samples*1000000L/48000,java.util.Arrays.copyOf(pcm,n));samples+=n/2;}
            }
            if(audio!=null) {
                feedAudio();
                drain(audio,false,info,mux,null,start);
                if(samples>0 && !announced){announced=true;onAudio.run();}
            }
            drain(video,true,info,mux,frames,start);
            destination.flush();
        }
    }

    void startPlaybackAudio(boolean direct) throws Exception {
        AudioFormat fmt=new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build();
        AudioPlaybackCaptureConfiguration cfg=new AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build();
        int min=AudioRecord.getMinBufferSize(48000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        record=new AudioRecord.Builder().setAudioFormat(fmt).setAudioPlaybackCaptureConfig(cfg)
            .setBufferSizeInBytes(Math.max(16384,min*2)).build();
        if(!direct){
        MediaFormat af=MediaFormat.createAudioFormat("audio/mp4a-latm",48000,1);
        af.setInteger(MediaFormat.KEY_AAC_PROFILE,MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        af.setInteger(MediaFormat.KEY_BIT_RATE,96000);
        audio=MediaCodec.createEncoderByType("audio/mp4a-latm");
        audio.configure(af,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);
        audio.start();
        }
        record.startRecording();
        if(record.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException("Audio capture unavailable");
    }

    private void feedAudio() throws IOException {
        if(audioSlot<0)audioSlot=audio.dequeueInputBuffer(0);
        if(audioSlot<0)return;
        ByteBuffer buf=audio.getInputBuffer(audioSlot);
        buf.clear();
        int count=record.read(buf,Math.min(buf.remaining(),4096),AudioRecord.READ_NON_BLOCKING);
        if(count<0)throw new IOException(net.darremote.Lang.t("توقف التقاط الصوت (","Audio capture stopped (")+count+")");
        if(count==0)return;
        audio.queueInputBuffer(audioSlot,0,count,samples*1000000L/48000,0);
        samples+=count/2; audioSlot=-1;
    }

    private void drain(MediaCodec codec, boolean picture, MediaCodec.BufferInfo info, TransportStream mux,net.darremote.LiveFrames frames,long start) throws IOException {
        for(int k=0;k<12;k++) {
            int ix=codec.dequeueOutputBuffer(info,k==0 && picture?5000:0);
            if(ix==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if(picture) {
                    MediaFormat f=codec.getOutputFormat();
                    config=join(bytes(f.getByteBuffer("csd-0")),bytes(f.getByteBuffer("csd-1")));
                }
                continue;
            }
            if(ix<0)return;
            try {
                if(info.size==0)continue;
                ByteBuffer buffer=codec.getOutputBuffer(ix).duplicate();
                buffer.position(info.offset);buffer.limit(info.offset+info.size);
                byte[] sample=bytes(buffer);
                if((info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)!=0){
                    if(picture && config.length==0)config=sample;
                    continue;
                }
                boolean key=picture && (info.flags&MediaCodec.BUFFER_FLAG_KEY_FRAME)!=0;
                long pts=info.presentationTimeUs;
                if(picture) {
                    if(videoBase<0){videoBase=pts;videoDelay=System.nanoTime()/1000-start;}
                    pts=Math.max(0,pts-videoBase+videoDelay);
                    sample=annexB(sample);
                    if(key)sample=join(config,sample);
                } else sample=TransportStream.adts(sample);
                if(frames!=null)frames.write(key?net.darremote.LiveFrames.KEY:net.darremote.LiveFrames.VIDEO,Math.max(0,pts),sample);
                else mux.write(picture,key,Math.max(0,pts),sample);
            } finally { codec.releaseOutputBuffer(ix,false); }
        }
    }
    private static byte[] bytes(ByteBuffer b){
        if(b==null)return new byte[0];
        ByteBuffer view=b.duplicate();byte[] result=new byte[view.remaining()];view.get(result);return result;
    }
    private static byte[] join(byte[] a,byte[] b){
        byte[] out=java.util.Arrays.copyOf(a,a.length+b.length);
        System.arraycopy(b,0,out,a.length,b.length);return out;
    }
    private static byte[] annexB(byte[] src) throws IOException {
        if(src.length>=4 && src[0]==0 && src[1]==0 && (src[2]==1 || (src[2]==0&&src[3]==1)))return src;
        int i=0;
        while(i<src.length){
            if(src.length-i<4)throw new IOException("Invalid AVC unit");
            int n=ByteBuffer.wrap(src,i,4).getInt();
            if(n<=0 || n>src.length-i-4)throw new IOException("Invalid AVC length");
            src[i]=0;src[i+1]=0;src[i+2]=0;src[i+3]=1;i+=4+n;
        }
        return src;
    }
    private void releaseAudio(){
        if(record!=null){try{record.release();}catch(RuntimeException ignored){}record=null;}
        if(audio!=null){try{audio.release();}catch(RuntimeException ignored){}audio=null;}
    }
    public void close(){
        releaseAudio();
        if(display!=null)display.release();
        if(surface!=null)surface.release();
        if(video!=null)video.release();
    }
}
