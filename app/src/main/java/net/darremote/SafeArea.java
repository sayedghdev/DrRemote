package net.darremote;
import android.os.Build;
import android.view.*;

public final class SafeArea {
    private SafeArea(){}
    public static void apply(Window window,View root){
        if(Build.VERSION.SDK_INT<30){root.setFitsSystemWindows(true);return;}
        window.setDecorFitsSystemWindows(false);
        final int left=root.getPaddingLeft(),top=root.getPaddingTop(),right=root.getPaddingRight(),bottom=root.getPaddingBottom();
        root.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets stable=insets.getInsetsIgnoringVisibility(
                WindowInsets.Type.navigationBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.mandatorySystemGestures());
            android.graphics.Insets visible=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime());
            v.setPadding(left+Math.max(stable.left,visible.left),top+Math.max(stable.top,visible.top),
                right+Math.max(stable.right,visible.right),bottom+Math.max(stable.bottom,visible.bottom));
            return insets;
        });
        root.post(root::requestApplyInsets);
    }
}
