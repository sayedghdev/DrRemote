package net.darremote.tv;

import android.content.Context;
import android.media.*;
import java.io.*;
import java.net.Socket;

final class TvAudio {
    static void send(Context c,TvShare.Session s,Socket socket,DataOutputStream out)throws Exception{
        AudioPlaybackCaptureConfiguration cfg=new AudioPlaybackCaptureConfiguration.Builder(s.projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build();
        AudioFormat fmt=new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build();
        int min=AudioRecord.getMinBufferSize(48000,AudioFormat.CHANNEL_IN_STEREO,AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord rec=new AudioRecord.Builder().setAudioFormat(fmt).setAudioPlaybackCaptureConfig(cfg)
            .setBufferSizeInBytes(Math.max(30720,min*2)).build();
        boolean ready=false;
        try{
            socket.setTcpNoDelay(true);
            rec.startRecording();
            if(rec.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException("Unsupported capture");
            out.writeUTF("OK");out.flush();ready=true;
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
            byte[] data=new byte[3840];
            while(s.running&&Grants.accept(c,s.auth)){
                int n=rec.read(data,0,data.length,AudioRecord.READ_BLOCKING);
                if(n<=0||!s.running)return;
                out.write(data,0,n);out.flush();
            }
        }catch(Exception e){if(!ready)throw e;}
        finally{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT);
            rec.release();
        }
    }
}
