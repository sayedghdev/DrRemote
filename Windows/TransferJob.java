package net.darremote.mobile;
import net.darremote.ResumeWire;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;

final class TransferJob {
    final Remote tv;
    final boolean upload;
    final File[] list;
    final String job=UUID.randomUUID().toString();
    String ticket,item=UUID.randomUUID().toString(),title;
    int index;
    volatile boolean paused;
    Path part,saved;
    TransferJob(Remote tv,File[] files){this.tv=tv;upload=files!=null;list=upload?files:new File[1];}
    void run(BiConsumer<Integer,String> progress)throws Exception{
        while(index<list.length){
            if(paused)throw new InterruptedIOException("متوقف مؤقتًا");
            Remote.State state=tv.state(job);
            if(ticket==null){
                if(!state.mode().equals(upload?"RECEIVE":"SEND"))throw new IOException(upload?"اختار استقبال ملفات على الشاشة أولًا":"اختار إرسال ملفات على الشاشة أولًا");
                ticket=state.ticket();title=upload?list[index].getName():state.name();
            }
            if(!ticket.equals(state.ticket())&&!state.ticket().isEmpty())throw new IOException("جلسة أخرى على الشاشة");
            try(Peer p=tv.peer(upload?"PUT3":"GET3",ticket)){
                p.out.writeUTF(job);p.out.writeUTF(item);
                if(upload){p.out.writeUTF(title);p.out.writeBoolean(index+1<list.length);p.out.writeLong(list[index].length());}
                p.out.flush();
                String status=p.in.readUTF();
                if(!status.equals("DONE")){
                    if(!status.equals("OK"))throw new IOException(status);
                    long size=p.in.readLong();if(size<0)throw new IOException("تعذر تحديد حجم الملف");
                    long[] prev={System.nanoTime(),-1};
                    LongConsumer meter=pos->{
                        long now=System.nanoTime(),dt=now-prev[0];
                        if(prev[1]<0)prev[1]=pos;
                        if(dt<200000000&&pos!=size)return;
                        int pct=(int)(100.0*pos/Math.max(1,size));
                        progress.accept(pct,String.format(Locale.ROOT,"%s   •   %d%%   •   %.2f MB/s",title,pct,(pos-prev[1])*1000.0/Math.max(1,dt)));
                        prev[0]=now;prev[1]=pos;
                    };
                    if(upload){
                        try(InputStream file=new BufferedInputStream(new FileInputStream(list[index]))){
                            ResumeWire.send(file,size,p.in,p.out,()->paused,meter);
                        }
                    }else{
                        Files.createDirectories(Remote.files);
                        if(part==null)part=Remote.files.resolve("."+item+".part");
                        ResumeWire.receive(part.toFile(),size,p.in,p.out,()->paused,meter);
                        String name=title.replaceAll("[\\p{Cntrl}<>:\"/\\\\|?*]","_").strip().replaceAll("[. ]+$","");
                        if(name.isBlank())name="file";
                        if(saved==null){
                            Path dst=Remote.files.resolve(name);
                            for(int i=1;Files.exists(dst);i++)dst=Remote.files.resolve("("+i+") "+name);
                            saved=Files.move(part,dst);
                        }else Files.deleteIfExists(part);
                        p.out.writeUTF("SAVED");p.out.flush();
                    }
                    p.ok();
                }
            }
            index++;item=UUID.randomUUID().toString();
            if(index<list.length)title=list[index].getName();
        }
        progress.accept(100,"اكتمل النقل");
    }
}