package net.darremote.tv;

import android.content.Context;
import android.content.Intent;
import android.media.tv.TvInputManager;
import android.media.tv.TvInputInfo;
import android.media.tv.TvContract;
import java.io.*;
import java.util.*;
import net.darremote.Lang;

/** Only switch to an actual local passthrough input. Never accept a URI from the peer. */
final class InputSources {
    static LinkedHashMap<String,String> list(Context c){
        LinkedHashMap<String,String> result=new LinkedHashMap<>();
        TvInputManager tv=c.getSystemService(TvInputManager.class);
        if(tv!=null)for(TvInputInfo i:tv.getTvInputList()){
            if(!i.isPassthroughInput()||i.isHidden(c))continue;
            CharSequence title=i.loadCustomLabel(c);
            if(title==null||title.length()==0)title=i.loadLabel(c);
            if(title==null||title.length()==0)title=Lang.t("مدخل","Input")+" "+(result.size()+1);
            String name=title.toString();
            if(tv.getInputState(i.getId())==TvInputManager.INPUT_STATE_DISCONNECTED)
                name+=Lang.t(" • غير متصل"," • Disconnected");
            result.put(i.getId(),name);
            if(result.size()==48)break;
        }
        return result;
    }
    static void send(Context c,DataOutputStream out)throws IOException{
        LinkedHashMap<String,String> options=list(c);
        out.writeUTF("OK");out.writeInt(options.size());
        for(Map.Entry<String,String> item:options.entrySet()){
            out.writeUTF(item.getKey());out.writeUTF(item.getValue());
        }
    }
    static void open(Context c,String id)throws IOException{
        if(!list(c).containsKey(id))throw new IOException(Lang.t("المدخل غير متاح","Input unavailable"));
        Intent request=new Intent(Intent.ACTION_VIEW,TvContract.buildChannelUriForPassthroughInput(id));
        request.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try{c.startActivity(request);}
        catch(RuntimeException e){throw new IOException(Lang.t("جرّب زر المصدر من ريموت النظام","Try the system remote input list"));}
    }
}
