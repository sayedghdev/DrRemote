package net.darremote.mobile;
import net.darremote.*;
import android.content.*;
import android.net.Uri;
import java.io.*;
import java.util.*;
import org.json.*;

/** Keep a local queue and bind resumption to the original TV certificate and invitation. */
final class FileJob {
    static volatile boolean running,paused;
    static volatile String active="";
    static String id(Context c){return c.getSharedPreferences("queue",0).getString("job","");}
    static File part(Context c){return new File(c.getNoBackupFilesDir(),"phone-incoming.part");}
    static void start(Main a,int action,Intent data,Uri uri)throws Exception{
        if(running||!id(a).isEmpty())throw new IOException(net.darremote.Lang.t("استأنف النقل السابق أو ألغِه أولًا","Resume or cancel the previous transfer first"));
        JSONArray list=new JSONArray();
        if(action==1&&data.getClipData()!=null){
            for(int i=0;i<data.getClipData().getItemCount();i++)list.put(data.getClipData().getItemAt(i).getUri().toString());
        }else if(uri!=null||action==2)list.put(uri==null?"":uri.toString());
        if(list.length()==0||a.code.length()<64)throw new IOException(net.darremote.Lang.t("اختر الملف بعد الاتصال","Connect before choosing a file"));
        for(int i=0;i<list.length();i++)if(!list.getString(i).isEmpty())Receipts.keep(a,Uri.parse(list.getString(i)));
        part(a).delete();
        a.getSharedPreferences("queue",0).edit().clear().putString("job",UUID.randomUUID().toString())
            .putString("pin",a.code.substring(0,64)).putString("ticket",a.pendingTicket).putInt("action",action)
            .putString("files",list.toString()).putString("title",a.pendingFile).putString("item",UUID.randomUUID().toString()).apply();
        resume(a);
    }
    static synchronized void cancel(Main a){
        if(running)return;
        a.getSharedPreferences("queue",0).edit().clear().apply();part(a).delete();
        a.msg(net.darremote.Lang.t("أُلغي النقل. ألغِ الانتظار على الشاشة لتحرير الجلسة","Transfer cancelled. Cancel waiting on the TV to free the session."));
    }
    static void requested(Main a,String signal){
        if(signal.isEmpty()||running||id(a).isEmpty())return;
        SharedPreferences q=a.getSharedPreferences("queue",0);
        if(!signal.equals(q.getString("signal",""))){q.edit().putString("signal",signal).apply();resume(a);}
    }
    static synchronized void resume(Main a){
        if(running||id(a).isEmpty())return;
        SharedPreferences q=a.getSharedPreferences("queue",0);
        String code=a.code,host=a.host;
        if(code.isEmpty()||!code.startsWith(q.getString("pin","")+"-")){a.msg(net.darremote.Lang.t("اتصل بنفس الشاشة أولًا","Reconnect to the same TV first"));a.showPanel(3);return;}
        running=true;paused=false;active=id(a);
        a.files.execute(()->{
            try{
                JSONArray list=new JSONArray(q.getString("files","[]"));
                boolean upload=q.getInt("action",0)==1;
                for(int i=q.getInt("index",0);i<list.length();i++){
                    if(paused)throw new InterruptedIOException();
                    Uri uri=list.getString(i).isEmpty()?null:Uri.parse(list.getString(i));
                    String name=upload?Common.name(a,uri):q.getString("title","");
                    a.msg(net.darremote.Lang.t("جارٍ نقل ","Sending ")+(i+1)+" / "+list.length());
                    try(Peer p=new Peer(host,code,upload?"PUT3":"GET3",q.getString("ticket",""))){
                        p.socket.setSoTimeout(180000);
                        p.out.writeUTF(active);p.out.writeUTF(q.getString("item",""));
                        if(upload){p.out.writeUTF(name);p.out.writeBoolean(i+1<list.length());p.out.writeLong(Receipts.size(a,uri));}
                        p.out.flush();
                        String response=p.in.readUTF();
                        if(!"DONE".equals(response)){
                            if(!"OK".equals(response))throw new IOException(response);
                            long size=p.in.readLong();
                            TransferMeter.phone.begin(name,size);
                            if(upload){
                                try(InputStream file=a.getContentResolver().openInputStream(uri)){
                                    ResumeWire.send(file,size,p.in,p.out,()->paused,TransferMeter.phone::position);
                                }
                            }else{
                                ResumeWire.receive(part(a),size,p.in,p.out,()->paused,TransferMeter.phone::position);
                                Receipts.complete(a,part(a),uri,name);
                                q.edit().clear().apply();
                                p.out.writeUTF("SAVED");p.out.flush();
                            }
                            p.ok();
                        }
                    }
                    TransferMeter.phone.finish(true);
                    if(i+1<list.length())q.edit().putInt("index",i+1).putString("item",UUID.randomUUID().toString()).apply();
                }
                q.edit().clear().apply();a.msg(net.darremote.Lang.t("تم نقل الملفات","Transfer complete"));
            }catch(Exception e){
                boolean saved=id(a).isEmpty();TransferMeter.phone.finish(saved);
                a.msg(saved?net.darremote.Lang.t("تم حفظ الملف","File saved"):paused?net.darremote.Lang.t("النقل متوقف مؤقتًا","Transfer paused"):net.darremote.Lang.t("النقل متوقف · أعد الاتصال واضغط استئناف","Transfer interrupted. Reconnect and tap Resume."));
            }finally{running=false;}
        });
    }
}
