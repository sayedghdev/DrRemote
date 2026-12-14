package net.darremote.tv;

import java.io.*;
import java.nio.*;

// Decoder for the single-frame RIFF/ACON cursor bundled with this app.
final class TvCursor {
    final int size, hotX, hotY;
    final int[] pixels;
    TvCursor(InputStream asset, int height) throws IOException {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        byte[] block=new byte[4096];
        for(int n;(n=asset.read(block))!=-1;)bytes.write(block,0,n);
        ByteBuffer b=ByteBuffer.wrap(bytes.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        int base=0;
        for(int i=12;i+8<b.limit();i+=2){
            if(b.getInt(i)==0x6e6f6369){base=i+8;break;} // icon
        }
        if(base==0||b.getShort(base+2)!=2)throw new IOException("Invalid cursor");
        int best=-1, distance=Integer.MAX_VALUE;
        for(int i=0;i<b.getShort(base+4);i++){
            int entry=base+6+i*16;
            int diff=Math.abs((b.get(entry)&255)*22-height);
            if(diff<distance){best=entry;distance=diff;}
        }
        if(best<0)throw new IOException("Empty cursor");
        size=b.get(best)&255;
        hotX=b.getShort(best+4);hotY=b.getShort(best+6);
        int dib=base+b.getInt(best+12);
        if(b.getInt(dib)!=40||b.getInt(dib+4)!=size||b.getInt(dib+8)!=2*size||
           b.getShort(dib+14)!=32||b.getInt(dib+16)!=0)throw new IOException("Unsupported cursor bitmap");
        pixels=new int[size*size];
        // Little-endian BGRA maps directly to ARGB integers. DIB rows start at the bottom.
        for(int y=0;y<size;y++)for(int x=0;x<size;x++)
            pixels[y*size+x]=b.getInt(dib+40+4*((size-1-y)*size+x));
    }
}
