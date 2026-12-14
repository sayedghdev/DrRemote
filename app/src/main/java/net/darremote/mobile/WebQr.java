package net.darremote.mobile;
import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import java.io.*;
import java.util.zip.*;

final class WebQr {
    static void chunk(DataOutputStream out,String type,byte[] data)throws IOException{
        byte[] name=type.getBytes("US-ASCII");
        CRC32 crc=new CRC32();crc.update(name);crc.update(data);
        out.writeInt(data.length);out.write(name);out.write(data);out.writeInt((int)crc.getValue());
    }
    static byte[] image(String value)throws Exception{
        int side=370;
        BitMatrix qr=new QRCodeWriter().encode(value,BarcodeFormat.QR_CODE,side,side);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream(),raw=new ByteArrayOutputStream();
        DataOutputStream out=new DataOutputStream(bytes),header=new DataOutputStream(raw);
        out.writeLong(0x89504e470d0a1a0aL);
        header.writeInt(side);header.writeInt(side);header.writeByte(8);header.writeInt(0);
        chunk(out,"IHDR",raw.toByteArray());raw.reset();
        try(DeflaterOutputStream zip=new DeflaterOutputStream(raw)){
            byte[] row=new byte[side+1];
            for(int y=0;y<side;y++){
                for(int x=0;x<side;x++)row[x+1]=(byte)(qr.get(x,y)?0:255);
                zip.write(row);
            }
        }
        chunk(out,"IDAT",raw.toByteArray());chunk(out,"IEND",new byte[0]);return bytes.toByteArray();
    }
}
