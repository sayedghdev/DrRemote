package net.darremote.mobile;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Standard open ring and vertical power stroke, independent of font coverage. */
final class PowerSymbol extends Drawable {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    PowerSymbol(int px){
        setBounds(0,0,px,px);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(2.5f);paint.setColor(0xffffeeee);
    }
    public void draw(Canvas c){
        Rect b=getBounds();int save=c.save();
        c.translate(b.left,b.top);c.scale(b.width()/24f,b.height()/24f);
        c.drawArc(3,3.5f,21,21.5f,-53,286,false,paint);
        c.drawLine(12,1.8f,12,11,paint);c.restoreToCount(save);
    }
    public void setAlpha(int v){paint.setAlpha(v);invalidateSelf();}
    public void setColorFilter(ColorFilter f){paint.setColorFilter(f);invalidateSelf();}
    public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
