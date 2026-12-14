package net.darremote.tv;

import android.app.AlertDialog;
import android.content.*;
import android.os.SystemClock;
import net.darremote.*;
import java.util.*;
import java.io.IOException;

final class Grants {
    private static final Map<String,Long> last=new HashMap<>();
    private static final Map<String,String> temporary=new HashMap<>();
    static SharedPreferences store(Context c){return c.getSharedPreferences("trusted-v3",0);}
    static String id(String token)throws Exception{
        return Common.hex(Pairing.hash(token.getBytes("US-ASCII")));
    }
    static synchronized String issue(Context c,String label,boolean permanent)throws Exception{
        String token=Common.hex(Pairing.nonce()),key=id(token);
        if(permanent){
            if(!store(c).edit().putString(key,label).commit())throw new IOException(net.darremote.Lang.t("تعذّر حفظ الجهاز","Could not save device"));
        }else temporary.put(key,label);
        last.put(key,SystemClock.elapsedRealtime());
        return token;
    }
    static synchronized void expire(){
        long now=SystemClock.elapsedRealtime();
        for(String k:new ArrayList<>(last.keySet()))if(now-last.get(k)>120000){temporary.remove(k);last.remove(k);}
    }
    static synchronized boolean accept(Context c,String token)throws Exception{
        if(!token.matches("[0-9A-F]{64}"))return false;
        return acceptId(c,id(token));
    }
    static synchronized boolean acceptId(Context c,String key){
        expire();
        if(!temporary.containsKey(key)&&!store(c).contains(key))return false;
        last.put(key,SystemClock.elapsedRealtime());
        return true;
    }
    static synchronized int activeCount(){
        long now=SystemClock.elapsedRealtime();
        int count=0;
        for(long time:last.values())if(now-time<12000)count++;
        return count;
    }
    static synchronized void stop(){temporary.clear();last.clear();}
    private static SharedPreferences shares(Context c){return c.getSharedPreferences("allowed-view-v1",0);}
    static synchronized boolean always(Context c,String key){
        return store(c).contains(key)&&shares(c).getBoolean(key,false);
    }
    static synchronized void remember(Context c,String key){
        if(store(c).contains(key))shares(c).edit().putBoolean(key,true).apply();
    }
    static synchronized void forgetShare(Context c,String key){
        shares(c).edit().remove(key).apply();
        TvShare.revoke(key);
    }
    static synchronized void remove(Context c,String k){
        forgetShare(c,k);
        store(c).edit().remove(k).apply();temporary.remove(k);last.remove(k);
    }
    static synchronized void show(Main a){
        expire();
        List<String> keys=new ArrayList<>(store(a).getAll().keySet());
        keys.addAll(temporary.keySet());
        String[] names=new String[keys.size()];
        for(int i=0;i<names.length;i++){
            String k=keys.get(i);
            names[i]=store(a).getString(k,temporary.get(k))+"  ·  "+(temporary.containsKey(k)?net.darremote.Lang.t("مؤقت","Temporary"):net.darremote.Lang.t("دائم","Permanent"))+
                (always(a,k)?Lang.t("  ·  عرض دائم","  ·  Screen allowed"):"")+
                (SystemClock.elapsedRealtime()-last.getOrDefault(k,-60000L)<12000?net.darremote.Lang.t("  ·  نشط","  ·  Active"):"");
        }
        AlertDialog.Builder b=new net.darremote.IconButton.Dialog(a).setTitle(net.darremote.Lang.t("الأجهزة المسموح لها","Allowed devices")).setNegativeButton(net.darremote.Lang.t("رجوع","Back"),null);
        if(keys.isEmpty())b.setMessage(net.darremote.Lang.t("لم تسمح لأي موبايل بعد.","No phones allowed yet."));
        else b.setItems(names,(d,i)->{
            String key=keys.get(i);
            AlertDialog.Builder options=new IconButton.Dialog(a).setTitle(Lang.t("إدارة السماح","Manage access")).setMessage(names[i])
                .setNegativeButton(Lang.t("رجوع","Back"),null)
                .setPositiveButton(Lang.t("إلغاء الاقتران","Unpair"),(v,w)->{remove(a,key);show(a);});
            if(always(a,key))options.setNeutralButton(Lang.t("إلغاء العرض الدائم","Ask before sharing"),(v,w)->{forgetShare(a,key);show(a);});
            options.show();
        });
        b.show();
    }
}
