package net.darremote.tv;
import java.util.*;
final class PowerChoice {
    static String clean(String label){
        return label.trim().replace("ـ","").replaceAll("[ً-ٟ]","").toLowerCase(Locale.ROOT);
    }
    static int select(String owner,String listId,List<String> labels){
        if(!"android".equals(owner)||!"android:id/select_dialog_listview".equals(listId))return -1;
        boolean restart=false;
        int found=-1;
        for(int i=0;i<labels.size();i++){
            String label=clean(labels.get(i));
            if(label.equals("إعادة التشغيل")||label.equals("restart")||label.equals("reboot"))restart=true;
            if(label.equals("إيقاف التشغيل")||label.equals("power off")||label.equals("shut down")){
                if(found!=-1)return -1;
                found=i;
            }
        }
        return restart?found:-1;
    }
}
