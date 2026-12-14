package net.darremote;

import java.io.*;

public final class LiveFrames {
    public static final int MAGIC=0x44524c31, VIDEO=1, KEY=2, PCM=3;
    private static final int MAX=4*1024*1024;
    private final DataOutputStream out;
    public LiveFrames(OutputStream stream,int width,int height,boolean sound)throws IOException{
        out=new DataOutputStream(stream);out.writeInt(MAGIC);out.writeShort(width);out.writeShort(height);out.writeBoolean(sound);out.flush();
    }
    public void write(int kind,long us,byte[] bytes)throws IOException{
        out.writeByte(kind);out.writeLong(us);out.writeInt(bytes.length);out.write(bytes);out.flush();
    }
    public static final class Packet {
        public final int kind;
        public final long us;
        public final byte[] data;
        public Packet(DataInputStream in)throws IOException{
            kind=in.readUnsignedByte();us=in.readLong();int n=in.readInt();
            if(kind<VIDEO||kind>PCM||us<0||n<=0||n>MAX||(kind==PCM && (n>16384||(n&1)!=0)))throw new IOException("Invalid live frame");
            data=new byte[n];in.readFully(data);
        }
    }
}
