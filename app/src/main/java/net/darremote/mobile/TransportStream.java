package net.darremote.mobile;

import java.io.*;
import java.util.Arrays;

/** Single-program MPEG-TS with H.264, optional AAC-LC, and a 90 kHz video clock. */
final class TransportStream {
    private static final int PMT = 0x1000, VIDEO = 0x100, AUDIO = 0x101;
    private final int[] continuity = new int[8192];
    private final OutputStream out;
    private final boolean audio;
    private long lastTables = -1;

    TransportStream(OutputStream out, boolean audio) {
        this.out = out;
        this.audio = audio;
    }

    private void section(int pid, byte[] bytes) throws IOException {
        int crc = -1;
        for (byte b : bytes) {
            crc ^= (b & 255) << 24;
            for (int i = 0; i < 8; i++) crc = (crc << 1) ^ (crc < 0 ? 0x04c11db7 : 0);
        }
        byte[] packet = header(pid, true, false);
        packet[4] = 0;
        System.arraycopy(bytes, 0, packet, 5, bytes.length);
        for (int i=0;i<4;i++) packet[5+bytes.length+i]=(byte)(crc >>> (24-8*i));
        out.write(packet);
    }

    private byte[] header(int pid, boolean first, boolean adaptation) {
        byte[] packet = new byte[188];
        Arrays.fill(packet, (byte)255);
        packet[0]=0x47; packet[1]=(byte)((first ? 0x40 : 0) | (pid >>> 8)); packet[2]=(byte)pid;
        packet[3]=(byte)((adaptation ? 0x30 : 0x10) | (continuity[pid]++ & 15));
        return packet;
    }

    private void tables() throws IOException {
        section(0,new byte[]{0,(byte)0xb0,13,0,1,(byte)0xc1,0,0,0,1,(byte)0xf0,0});
        byte[] pmt={2,(byte)0xb0,(byte)(audio?23:18),0,1,(byte)0xc1,0,0,(byte)0xe1,0,(byte)0xf0,0,
            0x1b,(byte)0xe1,0,(byte)0xf0,0,0x0f,(byte)0xe1,1,(byte)0xf0,0};
        section(PMT,audio?pmt:Arrays.copyOf(pmt,17));
    }

    void write(boolean video, boolean key, long micros, byte[] data) throws IOException {
        if(video && key && out instanceof HlsWindow)((HlsWindow)out).key(micros);
        if (lastTables < 0 || key || micros-lastTables >= 250000) {
            tables(); lastTables=micros;
        }
        long pts = (micros*9/100 + 9000) & 0x1ffffffffL;
        int length = data.length+8;
        byte[] pes = new byte[14+data.length];
        pes[2]=1; pes[3]=(byte)(video?0xe0:0xc0);
        if (!video) { pes[4]=(byte)(length>>>8); pes[5]=(byte)length; }
        pes[6]=(byte)0x80; pes[7]=(byte)0x80; pes[8]=5;
        pes[9]=(byte)(0x21|((pts>>>29)&14)); pes[10]=(byte)(pts>>>22);
        pes[11]=(byte)(1|((pts>>>14)&254)); pes[12]=(byte)(pts>>>7); pes[13]=(byte)(1|(pts<<1));
        System.arraycopy(data,0,pes,14,data.length);
        for (int pos=0;pos<pes.length;) {
            boolean first=pos==0, pcr=first&&video;
            int count=Math.min(pes.length-pos,pcr?176:184);
            int extra=184-count;
            byte[] packet=header(video?VIDEO:AUDIO,first,extra>0);
            if(extra>0) packet[4]=(byte)(extra-1);
            if(extra>1) packet[5]=(byte)(pcr?(key?0x50:0x10):0);
            if(pcr) {
                long clock=(pts-9000)&0x1ffffffffL;
                packet[6]=(byte)(clock>>>25);packet[7]=(byte)(clock>>>17);packet[8]=(byte)(clock>>>9);
                packet[9]=(byte)(clock>>>1);packet[10]=(byte)((clock<<7)|0x7e);packet[11]=0;
            }
            System.arraycopy(pes,pos,packet,4+extra,count);
            out.write(packet); pos+=count;
        }
    }

    static byte[] adts(byte[] payload) {
        int n=payload.length+7;
        byte[] result=new byte[n];
        result[0]=(byte)0xff;result[1]=(byte)0xf1;
        result[2]=0x4c; // AAC-LC, 48 kHz
        result[3]=(byte)(0x40|(n>>>11)); // mono
        result[4]=(byte)(n>>>3);result[5]=(byte)((n<<5)|0x1f);result[6]=(byte)0xfc;
        System.arraycopy(payload,0,result,7,payload.length);
        return result;
    }
}
