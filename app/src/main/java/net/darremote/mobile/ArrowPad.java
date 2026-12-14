package net.darremote.mobile;

import android.content.Context;
import android.view.*;
import android.widget.FrameLayout;

/** The whole visible ring is usable, with independent child buttons for keyboard and accessibility. */
final class ArrowPad extends FrameLayout {
    private View pressed;
    private float x,y;
    private final int slop;
    ArrowPad(Context context){
        super(context);
        slop=ViewConfiguration.get(context).getScaledTouchSlop();
    }
    private void clearPress(){
        if(pressed!=null)pressed.setPressed(false);
        pressed=null;
    }
    @Override public boolean onInterceptTouchEvent(MotionEvent e){return true;}
    @Override public boolean onTouchEvent(MotionEvent e){
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                clearPress();
                x=e.getX();y=e.getY();
                View ok=findViewWithTag("OK");
                String key=ArrowZone.at(x-getWidth()/2f,y-getHeight()/2f,
                        Math.min(getWidth(),getHeight())/2f,ok.getWidth()/2f);
                if(key==null)return false;
                pressed=findViewWithTag(key);
                pressed.setPressed(true);
                return true;
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_UP:
                if(Math.hypot(x-e.getX(),y-e.getY())>2*slop)clearPress();
                if(e.getActionMasked()==MotionEvent.ACTION_UP&&pressed!=null){
                    View target=pressed;clearPress();target.performClick();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_POINTER_DOWN:clearPress();return true;
            default:return true;
        }
    }
    @Override protected void onDetachedFromWindow(){clearPress();super.onDetachedFromWindow();}
}
