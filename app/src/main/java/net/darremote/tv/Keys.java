package net.darremote.tv;

import android.accessibilityservice.*;
import android.view.*;
import android.view.accessibility.*;
import android.os.*;

public class Keys extends AccessibilityService {
    static volatile Keys active;
    
    volatile String lastWindow="";
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if(e.getEventType()==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED&&e.getPackageName()!=null)
            lastWindow=e.getPackageName().toString().toLowerCase(java.util.Locale.ROOT);
    }
    
    public void onInterrupt() {
    }
    
    protected void onServiceConnected() {
        active = this;
        AccessPage.connected(this);
    }
    
    public void onDestroy() {
        Mouse.clear();active = null;
        super.onDestroy();
    }
    
    boolean press(String key, String text) {
        if (!AccessPage.allowed(this)) return false;

        if(key.equals("POWER_DIALOG1"))return performGlobalAction(GLOBAL_ACTION_POWER_DIALOG);
        if(key.equals("SWIPE"))return Hand.swipe(this,text);
        if (key.equals("HOME")) return performGlobalAction(GLOBAL_ACTION_HOME);
        if (key.equals("BACK")) return performGlobalAction(GLOBAL_ACTION_BACK);
        int d = key.equals("UP") ? View.FOCUS_UP : key.equals("DOWN") ? View.FOCUS_DOWN : key.equals("LEFT") ? View.FOCUS_LEFT : View.FOCUS_RIGHT;
        if (Build.VERSION.SDK_INT >= 33 && !key.equals("TEXT")) {
            int action = key.equals("OK") ? GLOBAL_ACTION_DPAD_CENTER : key.equals("UP") ? GLOBAL_ACTION_DPAD_UP : key.equals("DOWN") ? GLOBAL_ACTION_DPAD_DOWN : key.equals("LEFT") ? GLOBAL_ACTION_DPAD_LEFT : GLOBAL_ACTION_DPAD_RIGHT;
            if (performGlobalAction(action)) return true;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        AccessibilityNodeInfo focus = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (key.equals("TEXT")) {
            Bundle args = new Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
            return focus != null && focus.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        }
        if (key.equals("OK")) {
            while (focus != null) {
                if (focus.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                focus = focus.getParent();
            }
            return false;
        }
        AccessibilityNodeInfo next = (focus == null ? root : focus).focusSearch(d);
        return next != null && next.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
    }
}