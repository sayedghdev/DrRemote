package net.darremote.tv;
import android.content.*;
import android.net.Uri;
import android.os.Build;
import java.io.*;
import java.util.UUID;
import net.darremote.*;

final class Transfer {
    private static String mode="IDLE",ticket="",name="",owner="",current="",last="",resume="";
    private static Uri selected;
    private static File partial;
    static volatile String message=net.darremote.Lang.t("اختار إرسال أو استقبال ملفات","Choose send or receive");
    static volatile boolean busy,pause;
    static synchronized void clean(Context c){
        File[] stale=c.getNoBackupFilesDir().listFiles((dir,n)->n.matches("incoming-[0-9a-f-]{36}[.]part"));
        if(stale!=null)for(File f:stale)if(!f.equals(partial))f.delete();
    }
    static synchronized void arm(String next,Uri uri,String title)throws IOException{
        if(busy)throw new IOException(net.darremote.Lang.t("يوجد نقل قيد التنفيذ","Transfer in progress"));
        if(!owner.isEmpty()&&!next.equals("IDLE"))throw new IOException(net.darremote.Lang.t("استأنف النقل السابق أو ألغِه أولًا","Resume or cancel the previous transfer first"));
        if(partial!=null)partial.delete();
        partial=null;owner=current=last=resume="";pause=false;
        selected=uri;mode=next;ticket=UUID.randomUUID().toString();name=title==null?"":title;
        message=next.equals("SEND")?net.darremote.Lang.t("جاهز للإرسال · ","Ready to send · ")+name:next.equals("RECEIVE")?net.darremote.Lang.t("جاهز للاستقبال","Ready to receive"):net.darremote.Lang.t("تم إلغاء الانتظار","Waiting cancelled");
    }
    static synchronized void status(DataOutputStream out,String job)throws IOException{
        boolean own=owner.isEmpty()||owner.equals(job);
        out.writeUTF("OK");out.writeUTF(busy||!own?"BUSY":mode);
        out.writeUTF(own?ticket:"");out.writeUTF(own?name:"");
        out.writeBoolean(Build.VERSION.SDK_INT>=29);
        out.writeUTF(own?resume:"");
    }
    static synchronized String control(){
        return owner.isEmpty()?"":busy?(pause?net.darremote.Lang.t("جارٍ الإيقاف","Stopping"):net.darremote.Lang.t("إيقاف مؤقت","Pause")):net.darremote.Lang.t("استئناف","Resume");
    }
    static synchronized void toggle(){
        if(busy)pause=true;
        else if(!owner.isEmpty()){resume=UUID.randomUUID().toString();message=net.darremote.Lang.t("في انتظار الموبايل للاستئناف","Waiting for phone to resume");}
    }
    static synchronized boolean claim(String direction,String id,String job,String item)throws Exception{
        if(busy||!ticket.equals(id)||!job.matches("[a-f0-9-]{36}")||!item.matches("[a-f0-9-]{36}")||
            (!owner.isEmpty()&&!owner.equals(job)))throw new IOException(net.darremote.Lang.t("انتهت جلسة النقل أو مشغولة","Session expired or busy"));
        if(last.equals(item))return false;
        if(!mode.equals(direction)||(!current.isEmpty()&&!current.equals(item)))throw new IOException(net.darremote.Lang.t("جلسة ملف مختلفة","Different file session"));
        busy=true;pause=false;resume="";owner=job;current=item;message=net.darremote.Lang.t("جارٍ نقل الملف","Transferring file");return true;
    }
    static synchronized void finish(boolean success,boolean more){
        busy=false;TransferMeter.tv.finish(success);
        if(success){
            last=current;current="";partial=null;
            if(!more){owner="";mode="IDLE";selected=null;name="";}
            message=more?net.darremote.Lang.t("جاهز للملف التالي","Ready for next file"):net.darremote.Lang.t("تم النقل","Transferred");
        }else message=net.darremote.Lang.t("متوقف مؤقتًا · اضغط استئناف","Paused · Tap Resume");
    }
    static void run(Context c,boolean upload,String id,DataInputStream in,DataOutputStream out)throws Exception{
        String job=in.readUTF(),item=in.readUTF();
        String title=upload?in.readUTF():name;
        boolean more=upload&&in.readBoolean();
        long size=upload?in.readLong():-1;
        if(!claim(upload?"RECEIVE":"SEND",id,job,item)){out.writeUTF("DONE");return;}
        boolean ok=false;
        try{
            if(title.isEmpty()||title.startsWith(".")||!title.equals(new File(title).getName()))throw new IOException(net.darremote.Lang.t("اسم ملف غير صالح","Invalid file name"));
            if(!upload)size=Receipts.size(c,selected);
            TransferMeter.tv.begin(title,size);
            out.writeUTF("OK");out.writeLong(size);out.flush();
            if(upload){
                partial=new File(c.getNoBackupFilesDir(),"incoming-"+item+".part");
                ResumeWire.receive(partial,size,in,out,()->pause,TransferMeter.tv::position);
                Receipts.complete(c,partial,selected,title);
            }else{
                try(InputStream file=c.getContentResolver().openInputStream(selected)){
                    ResumeWire.send(file,size,in,out,()->pause,TransferMeter.tv::position);
                }
                if(!"SAVED".equals(in.readUTF()))throw new IOException(net.darremote.Lang.t("لم يؤكد الموبايل الحفظ","Phone did not confirm saving"));
            }
            ok=true;
        }finally{finish(ok,more);}
        out.writeUTF("OK");
    }
}
