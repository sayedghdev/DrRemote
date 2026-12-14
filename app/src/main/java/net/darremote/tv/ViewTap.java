package net.darremote.tv;
import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

// Some TV list items expose click actions only on a focusable parent.
final class ViewTap {
    static boolean click(AccessibilityNodeInfo root,int x,int y){
        return find(root,x,y,0,new int[]{260});
    }
    private static boolean find(AccessibilityNodeInfo n,int x,int y,int depth,int[] remaining){
        if(depth>36||--remaining[0]<0)return false;
        Rect box=new Rect();n.getBoundsInScreen(box);
        boolean inside=box.contains(x,y);
        if(depth>0&&!inside&&!box.isEmpty())return false;
        for(int i=n.getChildCount()-1;i>=0&&remaining[0]>0;i--){
            AccessibilityNodeInfo child=n.getChild(i);
            if(child==null)continue;
            try{if(find(child,x,y,depth+1,remaining))return true;}finally{child.recycle();}
        }
        if(!inside||!n.isVisibleToUser()||!n.isEnabled())return false;
        if("android.widget.SeekBar".contentEquals(String.valueOf(n.getClassName())))return false;
        boolean canClick=n.isClickable()||n.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
        if(!canClick&&!n.isFocusable())return false;
        if(n.isFocusable()&&!n.isFocused()&&String.valueOf(n.getPackageName()).startsWith("com.mxtech.videoplayer")){
            n.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        }
        return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }
}
