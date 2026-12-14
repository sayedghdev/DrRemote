package net.darremote.mobile;

import android.media.AudioRecord;
import android.os.Process;
import java.io.*;
import java.util.function.BooleanSupplier;
import net.darremote.PcmQueue;

final class AudioSender {
    private final PcmQueue packets=new PcmQueue();
    private volatile boolean closed;
    private volatile Exception failure;
    void stream(AudioRecord record,OutputStream out,BooleanSupplier active)throws Exception{
        Thread capture=new Thread(()->{
            try{
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
                byte[] frame=new byte[PcmQueue.BYTES];
                while(!closed&&active.getAsBoolean()){
                    int n=record.read(frame,0,frame.length,AudioRecord.READ_BLOCKING);
                    if(n<=0)throw new IOException("AudioRecord "+n);
                    packets.push(frame,n);
                }
            }catch(Exception e){failure=e;}
        },"DrRemote-PCM-in");
        capture.start();
        try{
            while(active.getAsBoolean()){
                byte[] block=packets.next(500);
                if(failure!=null)throw failure;
                if(block!=null){out.write(block);out.flush();}
            }
        }finally{
            closed=true;
            try{record.stop();}catch(RuntimeException ignored){}
            capture.join(800);
        }
    }
}
