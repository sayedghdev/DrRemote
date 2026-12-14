package net.darremote.mobile;

import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.util.Collections;

public final class ZoomReader {
    public static String read(byte[] y,int w,int h,float extra)throws Exception{
        int cw=Math.min(w,Math.round(w/extra)),ch=Math.min(h,Math.round(h/extra));
        PlanarYUVLuminanceSource frame=new PlanarYUVLuminanceSource(y,w,h,(w-cw)/2,(h-ch)/2,cw,ch,false);
        String text=new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(frame)),
            Collections.singletonMap(DecodeHintType.TRY_HARDER,Boolean.TRUE)).getText();
        return text.matches("DR18:[0-9.]{7,15}:[A-F0-9]{64}")||text.matches("DRTV1:[a-f0-9]{32}")?text:null;
    }
}
