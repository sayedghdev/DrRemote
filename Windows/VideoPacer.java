package net.darremote.mobile;
import java.io.*;
import java.util.concurrent.locks.LockSupport;

// Bound video bursts so small audio packets can pass on a shared Wi-Fi connection.
final class VideoPacer {
    int delay,drops,stable;
    int bytesPerMs=6000;
    void feedback(int cumulative){
        long packed=net.darremote.RustCore.pace(bytesPerMs,delay,stable,cumulative>drops?1:0);
        bytesPerMs=(int)(packed>>>32);
        delay=(int)(packed>>>16)&65535;
        stable=(int)packed&65535;
        drops=cumulative;
    }
    void write(DataOutputStream out,byte[] jpeg)throws IOException{
        out.writeByte(1);out.writeInt(jpeg.length);
        long deadline=System.nanoTime();
        for(int off=0;off<jpeg.length;){
            int n=Math.min(16384,jpeg.length-off);
            out.write(jpeg,off,n);out.flush();off+=n;
            if(off==jpeg.length)break;
            deadline=Math.max(deadline,System.nanoTime()-1000000L)+n*1000000L/bytesPerMs;
            long remain=deadline-System.nanoTime();
            if(remain>0)LockSupport.parkNanos(remain);
        }
    }
}
