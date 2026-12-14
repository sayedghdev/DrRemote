package net.darremote.tv;
import android.os.*;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;
import java.io.IOException;
import java.util.concurrent.*;
import net.darremote.Lang;

final class PowerOff {
    private static final Handler ui=new Handler(Looper.getMainLooper());
    private static final String LIST="android:id/select_dialog_listview";
    private static long last=-10000;
    private static boolean running;
    private static final class Menu {
        final List<AccessibilityNodeInfo> rows=new ArrayList<>();
        final List<String> labels=new ArrayList<>();
        int selected=-1;
    }
    private static Menu inspect(Keys service){
        AccessibilityNodeInfo root=service.getRootInActiveWindow();
        if(root==null||!"android".contentEquals(String.valueOf(root.getPackageName())))return null;
        List<AccessibilityNodeInfo> lists=root.findAccessibilityNodeInfosByViewId(LIST);
        if(lists.size()!=1)return null;
        AccessibilityNodeInfo list=lists.get(0);
        if(!list.isVisibleToUser()||list.getChildCount()>16)return null;
        Menu menu=new Menu();
        for(int i=0;i<list.getChildCount();i++){
            AccessibilityNodeInfo row=list.getChild(i);
            if(row==null||!"android".equals(String.valueOf(row.getPackageName())))continue;
            List<AccessibilityNodeInfo> names=row.findAccessibilityNodeInfosByViewId("android:id/message");
            if(names.size()!=1||names.get(0).getText()==null)continue;
            menu.labels.add(names.get(0).getText().toString());
            menu.rows.add(row);
        }
        menu.selected=PowerChoice.select(String.valueOf(list.getPackageName()),list.getViewIdResourceName(),menu.labels);
        return menu;
    }
    static void execute(Hub hub,String auth)throws Exception{
        synchronized(PowerOff.class){
            if(running||SystemClock.elapsedRealtime()-last<6000)
                throw new IOException(Lang.t("طلب الإيقاف قيد التنفيذ","Shutdown request in progress"));
            running=true;last=SystemClock.elapsedRealtime();
        }
        try{
            Keys k=Keys.active;
            if(k==null||!AccessPage.allowed(k))throw new IOException(Lang.t("فعّل إمكانية الوصول لدكتور ريموت على الشاشة","Enable Dr Remote accessibility on TV"));
            long deadline=SystemClock.elapsedRealtime()+3600;
            for(int n=0;n<23&&SystemClock.elapsedRealtime()<deadline;n++){
                final boolean first=n==0;
                FutureTask<Integer> task=new FutureTask<>(()->{
                    if(SystemClock.elapsedRealtime()>=deadline||Keys.active!=k||!AccessPage.allowed(k)||
                       !hub.running||!Grants.accept(hub,auth)||TvShare.awaiting())return -1;
                    Menu current=inspect(k);
                    if(current==null){
                        if(first&&!k.press("POWER_DIALOG1",""))return -1;
                        return 0;
                    }
                    if(current.selected<0)return 0;
                    AccessibilityNodeInfo row=current.rows.get(current.selected);
                    if(!row.isVisibleToUser()||!row.isClickable()||!row.isEnabled())return 0;
                    return row.performAction(AccessibilityNodeInfo.ACTION_CLICK)?1:-1;
                });
                ui.post(task);
                int result;
                try{result=task.get(900,TimeUnit.MILLISECONDS);}
                finally{task.cancel(false);}
                if(result==1)return;
                if(result<0)break;
                Thread.sleep(140);
            }
            throw new IOException(Lang.t("تعذّر تحديد إيقاف التشغيل بأمان. استخدم قائمة الإيقاف","Could not identify Power off safely. Use the power menu"));
        }finally{synchronized(PowerOff.class){running=false;}}
    }
}
