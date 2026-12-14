package net.darremote;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.webkit.MimeTypeMap;
import android.widget.Toast;
import java.text.DateFormat;
import java.util.*;

public final class Receipts extends SQLiteOpenHelper {
    public static final int BROWSE=7071;
    private static Receipts instance;
    private Receipts(Context c){super(c.getApplicationContext(),"received-files.db",null,1);}
    private static synchronized Receipts db(Context c){
        if(instance==null)instance=new Receipts(c);
        return instance;
    }
    public void onCreate(SQLiteDatabase db){db.execSQL("CREATE TABLE received(uri TEXT PRIMARY KEY,name TEXT NOT NULL,size INTEGER NOT NULL,received INTEGER NOT NULL)");}
    public void onUpgrade(SQLiteDatabase db,int from,int to){}
    public static void remember(Context c,Uri uri,String name,long size){
        try{
            ContentValues v=new ContentValues();
            v.put("uri",uri.toString());v.put("name",name);v.put("size",size);v.put("received",System.currentTimeMillis());
            db(c).getWritableDatabase().insertWithOnConflict("received",null,v,SQLiteDatabase.CONFLICT_REPLACE);
        }catch(RuntimeException e){android.util.Log.w("DrRemote","Could not record received file",e);}
    }
    public static void keep(Context c,Uri u){
        try{c.getContentResolver().takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(SecurityException ignored){}
    }
    public static long size(Context c,Uri u){
        try(Cursor cur=c.getContentResolver().query(u,new String[]{"_size"},null,null,null)){
            if(cur!=null&&cur.moveToFirst()&&!cur.isNull(0))return cur.getLong(0);
        }catch(RuntimeException ignored){}
        return -1;
    }
    private static final String FOLDER="Download/Dr Remote/";
    public static Uri create(Context c,String name)throws java.io.IOException{
        if(name==null||name.trim().isEmpty()||name.startsWith(".")||name.contains("/")||name.contains("\\"))throw new java.io.IOException(net.darremote.Lang.t("اسم الملف غير صالح","Invalid file name"));
        ContentValues values=new ContentValues();
        values.put("_display_name",name);
        int dot=name.lastIndexOf('.');
        String type=dot<0?null:MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substring(dot+1).toLowerCase(Locale.ROOT));
        values.put("mime_type",type==null?"application/octet-stream":type);
        values.put("relative_path",FOLDER);
        values.put("is_pending",1);
        Uri u=c.getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
        if(u==null)throw new java.io.IOException(net.darremote.Lang.t("تعذّر إنشاء ملف في التنزيلات","Cannot create file in Downloads"));
        return u;
    }
    public static void publish(Context c,Uri u)throws java.io.IOException{
        ContentValues values=new ContentValues();
        values.put("is_pending",0);
        if(c.getContentResolver().update(u,values,null,null)!=1)throw new java.io.IOException(net.darremote.Lang.t("تعذّر حفظ الملف","Cannot save file"));
    }
    public static void complete(Context c,java.io.File part,Uri existing,String title)throws Exception{
        Uri dest=existing==null?create(c,title):existing;
        try{
            try(java.io.InputStream in=new java.io.FileInputStream(part);java.io.OutputStream out=c.getContentResolver().openOutputStream(dest,"wt")){
                if(out==null)throw new java.io.IOException(net.darremote.Lang.t("تعذر فتح الوجهة","Cannot open destination"));
                byte[] buffer=new byte[131072];int n;
                while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
            }
            if(existing==null)publish(c,dest);
            remember(c,dest,title,part.length());part.delete();
        }catch(Exception e){
            if(existing==null)c.getContentResolver().delete(dest,null,null);
            throw e;
        }
    }
    public static void show(Activity a){
        if(android.os.Build.VERSION.SDK_INT<29){history(a);return;}
        new Thread(()->{
            ArrayList<String> names=new ArrayList<>(),labels=new ArrayList<>();
            ArrayList<Uri> uris=new ArrayList<>();
            Uri collection=android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI;
            try(Cursor rows=a.getContentResolver().query(collection,new String[]{"_id","_display_name","_size","date_modified"},
                    "relative_path=? AND is_pending=0",new String[]{FOLDER},"date_modified DESC")){
                if(rows==null)throw new IllegalStateException();
                DateFormat format=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT);
                while(rows.moveToNext()){
                    uris.add(ContentUris.withAppendedId(collection,rows.getLong(0)));
                    names.add(rows.getString(1));
                    labels.add(rows.getString(1)+"\n"+android.text.format.Formatter.formatFileSize(a,rows.getLong(2))+"   ·   "+format.format(new Date(1000L*rows.getLong(3))));
                }
            }catch(RuntimeException e){a.runOnUiThread(()->{if(!a.isDestroyed())history(a);});return;}
            final boolean newFolderEmpty=names.isEmpty();
            // Earlier versions wrote to Download directly. Only include our own entries.
            try(Cursor rows=a.getContentResolver().query(collection,new String[]{"_id","_display_name","_size","date_modified"},
                    "relative_path=? AND owner_package_name=? AND is_pending=0",new String[]{"Download/",a.getPackageName()},"date_modified DESC")){
                DateFormat format=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT);
                while(rows!=null&&rows.moveToNext()){
                    uris.add(ContentUris.withAppendedId(collection,rows.getLong(0)));
                    names.add(rows.getString(1));
                    labels.add("Download / "+rows.getString(1)+"\n"+android.text.format.Formatter.formatFileSize(a,rows.getLong(2))+"   ·   "+format.format(new Date(1000L*rows.getLong(3))));
                }
            }catch(RuntimeException ignored){}
            a.runOnUiThread(()->{
                if(a.isFinishing()||a.isDestroyed())return;
                AlertDialog.Builder d=new net.darremote.IconButton.Dialog(a).setTitle(net.darremote.Lang.t("الملفات المستلمة\nDownload / Dr Remote","Received files\nDownload / Dr Remote"))
                    .setNegativeButton(net.darremote.Lang.t("إغلاق","Close"),null).setNeutralButton(net.darremote.Lang.t("سجل الاستلام","Received history"),(v,w)->history(a));
                if(!names.isEmpty())d.setPositiveButton(newFolderEmpty?net.darremote.Lang.t("فتح التنزيلات","Open downloads"):net.darremote.Lang.t("فتح المجلد","Open folder"),(v,w)->openFolder(a,newFolderEmpty));
                if(names.isEmpty())d.setMessage(net.darremote.Lang.t("المجلد فاضي. الملفات السابقة متاحة من سجل الاستلام أو التنزيلات.","Folder empty. Check history or downloads for older files."));
                else d.setItems(labels.toArray(new String[0]),(v,w)->open(a,uris.get(w),names.get(w)));
                d.show();
            });
        },"DrRemote-folder").start();
    }
    private static void openFolder(Activity a,boolean empty){
        String dir=empty?"Download":FOLDER.substring(0,FOLDER.length()-1);
        Uri folder=DocumentsContract.buildDocumentUri("com.android.externalstorage.documents","primary:"+dir);
        Intent view=new Intent(Intent.ACTION_VIEW).setDataAndType(folder,DocumentsContract.Document.MIME_TYPE_DIR);
        try{
            a.startActivity(new Intent(view).setClassName("me.zhanghai.android.files","me.zhanghai.android.files.filelist.FileListActivity"));
            return;
        }catch(RuntimeException ignored){}
        try{a.startActivity(view);}
        catch(RuntimeException ex){Toast.makeText(a,net.darremote.Lang.t("مدير الملفات لا يدعم فتح المجلد مباشرة","File manager cannot open this folder directly."),1).show();show(a);}
    }
    private static void history(Activity a){

        new Thread(()->{
            ArrayList<String> labels=new ArrayList<>(),names=new ArrayList<>();ArrayList<Uri> uris=new ArrayList<>();
            try(Cursor rows=db(a).getReadableDatabase().rawQuery("SELECT uri,name,size,received FROM received ORDER BY received DESC,rowid DESC",null)){
                DateFormat fmt=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT);
                while(rows.moveToNext()){
                    String name=rows.getString(1);long size=rows.getLong(2);
                    labels.add(name+"\n"+fmt.format(new Date(rows.getLong(3)))+(size>=0?"   ·   "+android.text.format.Formatter.formatFileSize(a,size):""));
                    names.add(name);uris.add(Uri.parse(rows.getString(0)));
                }
            }catch(RuntimeException e){a.runOnUiThread(()->Toast.makeText(a,net.darremote.Lang.t("تعذّر فتح سجل الملفات","Cannot open file history"),1).show());return;}
            a.runOnUiThread(()->{
                if(a.isFinishing()||a.isDestroyed())return;
                AlertDialog.Builder dialog=new net.darremote.IconButton.Dialog(a).setTitle(net.darremote.Lang.t("الملفات المستلمة","Received files"))
                    .setNegativeButton(net.darremote.Lang.t("إغلاق","Close"),null).setNeutralButton(net.darremote.Lang.t("التنزيلات","Downloads"),(d,w)->openFolder(a,true));
                if(labels.isEmpty())dialog.setMessage(net.darremote.Lang.t("الملفات اللي تستلمها من الإصدار ده هتظهر هنا. تقدر تتصفح ملفاتك القديمة.","New downloads will appear here. Browse for older files."));
                else dialog.setItems(labels.toArray(new String[0]),(d,i)->open(a,uris.get(i),names.get(i)));
                dialog.show();
            });
        },"DrRemote-receipts").start();
    }
    public static void open(Activity a,Uri uri,String name){
        try{
            String mime=a.getContentResolver().getType(uri);
            if(mime==null||mime.equals("application/octet-stream")){
                int dot=name.lastIndexOf('.');
                if(dot>=0)mime=MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substring(dot+1).toLowerCase(Locale.ROOT));
            }
            a.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,mime==null?"*/*":mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        }catch(ActivityNotFoundException e){Toast.makeText(a,net.darremote.Lang.t("مفيش تطبيق مثبت يفتح نوع الملف ده","No app can open this file type."),1).show();}
        catch(RuntimeException e){Toast.makeText(a,net.darremote.Lang.t("تعذّر فتح الملف. ممكن يكون اتنقل أو اتمسح.","File could not open. It may have moved or been deleted."),1).show();}
    }
}
