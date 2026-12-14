package net.darremote.mobile;
import net.darremote.ViewWire;

final class Viewport {
    float w,h,baseW,baseH,left,top,zoom=1;
    float width(){return baseW*zoom;}
    float height(){return baseH*zoom;}
    void fit(int vw,int vh,int iw,int ih){
        if(vw<=0||vh<=0||iw<=0||ih<=0)return;
        w=vw;h=vh;
        float scale=Math.min(w/iw,h/ih);
        baseW=iw*scale;baseH=ih*scale;reset();
    }
    void reset(){zoom=1;left=(w-baseW)/2;top=(h-baseH)/2;}
    private float bound(float start,float span,float view){
        return span<=view?(view-span)/2:Math.min(0,Math.max(view-span,start));
    }
    void pan(float x,float y){
        left=bound(left+x,width(),w);top=bound(top+y,height(),h);
    }
    void scale(float factor,float x,float y){
        float was=zoom;
        zoom=Math.max(1,Math.min(6,zoom*factor));
        if(zoom<1.015f){reset();return;}
        left=x-(x-left)*zoom/was;top=y-(y-top)*zoom/was;
        pan(0,0);
    }
    float[] map(float x,float y){
        float u=(x-left)/width(),v=(y-top)/height();
        return ViewWire.point(u,v)?new float[]{u,v}:null;
    }
}
