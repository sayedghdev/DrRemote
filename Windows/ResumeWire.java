package net.darremote;
import java.io.*;
import java.security.*;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;

/** Receiver advertises its durable prefix. No tail is appended until its hash matches. */
public final class ResumeWire {
    private static final int CHUNK=128*1024;
    private static void check(BooleanSupplier pause)throws IOException{
        if(pause.getAsBoolean())throw new InterruptedIOException(net.darremote.Lang.t("نقل متوقف مؤقتًا","Transfer paused"));
    }
    static byte[] prefix(InputStream src,long len,MessageDigest whole,BooleanSupplier pause)throws Exception{
        MessageDigest hash=MessageDigest.getInstance("SHA-256");
        byte[] buf=new byte[CHUNK];
        while(len>0){
            check(pause);
            int n=src.read(buf,0,(int)Math.min(len,buf.length));
            if(n<0)throw new EOFException(net.darremote.Lang.t("تغيّر الملف الأصلي","Source file changed"));
            hash.update(buf,0,n);whole.update(buf,0,n);len-=n;
        }
        return hash.digest();
    }
    public static void send(InputStream file,long size,DataInputStream in,DataOutputStream out,
            BooleanSupplier pause,LongConsumer progress)throws Exception{
        MessageDigest whole=MessageDigest.getInstance("SHA-256");
        long pos=in.readLong();
        if(RustCore.chunk(pos,size,0)==0)throw new IOException(net.darremote.Lang.t("حجم الجزء المحفوظ غير صحيح","Invalid partial file size"));
        byte[] proof=new byte[32];in.readFully(proof);
        if(!MessageDigest.isEqual(proof,prefix(file,pos,whole,pause)))throw new IOException(net.darremote.Lang.t("الملف تغيّر. ألغِ النقل وابدأ من جديد","File changed. Cancel and start again."));
        progress.accept(pos);
        byte[] buf=new byte[CHUNK];
        for(;;){
            check(pause);
            int n=file.read(buf);
            if(n<0)break;
            if(n==0)continue;
            if(RustCore.chunk(pos,size,n)==0)throw new IOException("Invalid source length");
            whole.update(buf,0,n);out.writeInt(n);out.write(buf,0,n);pos+=n;progress.accept(pos);
        }
        if(size>=0&&pos!=size)throw new IOException(net.darremote.Lang.t("حجم الملف تغيّر","File size changed"));
        out.writeInt(0);out.write(whole.digest());out.flush();
    }
    public static void receive(File part,long size,DataInputStream in,DataOutputStream out,
            BooleanSupplier pause,LongConsumer progress)throws Exception{
        MessageDigest whole=MessageDigest.getInstance("SHA-256");
        long pos=part.length();
        if(RustCore.chunk(pos,size,0)==0)throw new IOException(net.darremote.Lang.t("الملف تغيّر","File changed"));
        progress.accept(pos);
        try(RandomAccessFile dst=new RandomAccessFile(part,"rw")){
            try(InputStream old=new FileInputStream(part)){
                byte[] hash=prefix(old,pos,whole,pause);out.writeLong(pos);out.write(hash);out.flush();
            }
            dst.seek(pos);
            byte[] buf=new byte[CHUNK];
            for(;;){
                check(pause);
                int n=in.readInt();
                if(n==0)break;
                if(RustCore.chunk(pos,size,n)==0)throw new IOException(net.darremote.Lang.t("جزء غير صالح","Invalid chunk"));
                in.readFully(buf,0,n);dst.write(buf,0,n);whole.update(buf,0,n);
                pos+=n;progress.accept(pos);
            }
            byte[] proof=new byte[32];in.readFully(proof);
            if((size>=0&&pos!=size)||!MessageDigest.isEqual(proof,whole.digest()))throw new IOException(net.darremote.Lang.t("فشل التحقق من الملف","File verification failed"));
            dst.getFD().sync();
        }
    }
}
