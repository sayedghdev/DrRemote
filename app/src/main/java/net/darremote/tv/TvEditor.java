package net.darremote.tv;

import android.os.*;
import android.view.accessibility.AccessibilityNodeInfo;

/** Identify the active editor without reading or transmitting its contents. */
final class TvEditor {
    private int identity;
    private volatile int serial;
    private long next;
    private long lastScan;
    private boolean submitting;
    private AccessibilityNodeInfo focus(){
        Keys k=Keys.active;
        if(k==null||!AccessPage.allowed(k))return null;
        AccessibilityNodeInfo node=k.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if(usable(node))return node;
        if(node!=null&&node.isPassword())return null;
        AccessibilityNodeInfo root=k.getRootInActiveWindow();
        if(root==null)return null;
        node=root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if(usable(node))return node;
        if(node!=null&&node.isPassword())return null;
        // A TV keyboard can take focus while the sole search editor remains visible.
        String pkg=String.valueOf(root.getPackageName());
        if(!pkg.startsWith("org.smarttube.")&&!pkg.equals("com.google.android.youtube.tv"))return null;
        if(!submitting&&serial==0&&SystemClock.elapsedRealtime()-lastScan<1500)return null;
        lastScan=SystemClock.elapsedRealtime();
        java.util.ArrayDeque<AccessibilityNodeInfo> todo=new java.util.ArrayDeque<>();
        todo.add(root);
        AccessibilityNodeInfo only=null;
        int budget=90;
        while(!todo.isEmpty()&&budget-->0){
            AccessibilityNodeInfo item=todo.removeFirst();
            if(item.isPassword())return null;
            if(usable(item)){
                if(only!=null)return null;
                only=item;
            }
            if(item.getChildCount()+todo.size()>90)return null;
            for(int j=0;j<item.getChildCount();j++){
                AccessibilityNodeInfo child=item.getChild(j);if(child!=null)todo.add(child);
            }
        }
        return todo.isEmpty()?only:null;
    }
    private static boolean usable(AccessibilityNodeInfo node){
        return node!=null&&!node.isPassword()&&node.isEnabled()&&node.isVisibleToUser()
            &&(node.isEditable()||node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT));
    }
    private int update(AccessibilityNodeInfo node){
        if(node==null){identity=0;serial=0;return 0;}
        int current=31*node.getWindowId()+node.hashCode();
        if(serial==0||identity!=current){identity=current;serial=++sequence;}
        return serial;
    }
    private int sequence;
    synchronized int poll(){
        long now=SystemClock.elapsedRealtime();
        if(now>=next){
            next=now+350;
            try{update(focus());}catch(RuntimeException e){update(null);}
        }
        return serial;
    }
    synchronized int replace(int expected,String value,boolean submit){
        try{
            submitting=true;
            AccessibilityNodeInfo n=focus();
            int field=update(n);
            if(field==0||expected!=field)return 16;
            Bundle args=new Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value);
            if(!n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args))return 16;
            if(submit&&Build.VERSION.SDK_INT>=30){
                if(n.refresh()&&n.isFocused()&&!n.isPassword()&&n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId()))return 32;
            }
            return 8;
        }catch(RuntimeException e){return 16;}finally{submitting=false;}
    }
}
