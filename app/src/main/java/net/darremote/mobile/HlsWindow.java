package net.darremote.mobile;
import java.io.*;
import java.util.*;

// Rotate the transport stream before the PAT for each new video keyframe.
final class HlsWindow extends OutputStream {
    final String id=UUID.randomUUID().toString();
    private final ByteArrayOutputStream segment=new ByteArrayOutputStream();
    private final LinkedHashMap<Integer,byte[]> chunks=new LinkedHashMap<>();
    private final Map<Integer,Double> lengths=new HashMap<>();
    private long start=-1;
    private int number;
    volatile long lastRead;
    volatile boolean closed;
    public void write(int v)throws IOException{if(start>=0)segment.write(v);}
    public void write(byte[] b,int off,int len)throws IOException{
        if(start<0)return;
        if(segment.size()+len>6*1024*1024)throw new IOException("No video keyframe");
        segment.write(b,off,len);
    }
    synchronized void key(long us){
        if(start<0){start=us;return;}
        if(us-start<500000 || segment.size()==0)return;
        if(chunks.size()>=7){int first=chunks.keySet().iterator().next();chunks.remove(first);lengths.remove(first);}
        chunks.put(number,segment.toByteArray());lengths.put(number++,(us-start)/1e6);
        segment.reset();start=us;notifyAll();
    }
    synchronized byte[] read(String name)throws Exception{
        if(closed)return null;
        if(name.equals("stream.m3u8")){
            long end=System.nanoTime()+7000000000L;
            while(chunks.size()<2&&!closed&&System.nanoTime()<end)wait(200);
            if(closed||chunks.isEmpty())return null;
            StringBuilder s=new StringBuilder("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:"+chunks.keySet().iterator().next()+"\n");
            for(int n:chunks.keySet())s.append(String.format(Locale.US,"#EXTINF:%.3f,\n%d.ts\n",lengths.get(n),n));
            lastRead=System.nanoTime();
            return s.toString().getBytes("US-ASCII");
        }
        if(!name.matches("[0-9]{1,8}[.]ts"))return null;
        byte[] data=chunks.get(Integer.parseInt(name.substring(0,name.length()-3)));
        if(data!=null)lastRead=System.nanoTime();
        return data;
    }
    public synchronized void close(){closed=true;chunks.clear();notifyAll();}
}
