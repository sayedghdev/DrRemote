package net.darremote;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Complete 20 ms mono PCM16 packets. Never let a slow reader accumulate seconds of old audio. */
public final class PcmQueue {
    public static final int BYTES=1920;
    private final ArrayBlockingQueue<byte[]> ready=new ArrayBlockingQueue<>(6);
    private byte[] chunk=new byte[BYTES];
    private int used;
    public volatile int dropped;
    public void push(byte[] pcm,int count){
        if(count<0||count>pcm.length||(count&1)!=0)throw new IllegalArgumentException();
        int offset=0;
        while(offset<count){
            int n=Math.min(BYTES-used,count-offset);
            System.arraycopy(pcm,offset,chunk,used,n);offset+=n;used+=n;
            if(used==BYTES){
                if(!ready.offer(chunk)){
                    if(ready.poll()!=null)dropped++;
                    ready.offer(chunk);
                }
                chunk=new byte[BYTES];used=0;
            }
        }
    }
    public byte[] next(long timeout)throws InterruptedException{return ready.poll(timeout,TimeUnit.MILLISECONDS);}
}
