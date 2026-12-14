package net.darremote.mobile;

import java.io.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

/** Readers can disconnect after probing and rejoin the same projection. */
final class LiveFeed extends ByteArrayOutputStream {
    private final CopyOnWriteArrayList<BlockingQueue<byte[]>> readers=new CopyOnWriteArrayList<>();
    private final byte[] end=new byte[0];
    private volatile boolean closed;

    BlockingQueue<byte[]> subscribe() {
        BlockingQueue<byte[]> q=new ArrayBlockingQueue<>(32);
        readers.add(q);
        if(closed)q.offer(end);
        return q;
    }
    void unsubscribe(BlockingQueue<byte[]> q){readers.remove(q);}
    public void flush(){
        if(size()==0)return;
        byte[] chunk=toByteArray();reset();
        for(BlockingQueue<byte[]> q:readers)if(!q.offer(chunk)){
            readers.remove(q);q.clear();q.offer(end);
        }
    }
    void stream(BlockingQueue<byte[]> q,OutputStream out,BooleanSupplier active,Runnable sent) throws Exception {
        while(active.getAsBoolean()&&!closed){
            byte[] chunk=q.poll(2,TimeUnit.SECONDS);
            if(chunk==null)continue;
            if(chunk==end)return;
            out.write(chunk);out.flush();sent.run();
        }
    }
    void finish(){
        closed=true;
        for(BlockingQueue<byte[]> q:readers){q.clear();q.offer(end);}
    }
}
