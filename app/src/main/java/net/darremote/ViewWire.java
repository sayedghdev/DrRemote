package net.darremote;

public final class ViewWire {
    public static final int MAX=1600000;
    public static String direction(float dx,float dy,boolean reverse){
        if(dx==0&&dy==0)return "";
        int key=Math.abs(dx)>Math.abs(dy)?(dx>0?HandSteps.RIGHT:HandSteps.LEFT):(dy>0?HandSteps.DOWN:HandSteps.UP);
        return HandSteps.key(reverse?HandSteps.opposite(key):key);
    }
    public static int media(String key){
        switch(key){
            case "PREV":return 88;case "NEXT":return 87;case "TOGGLE":return 85;
            case "REW":return 89;case "FF":return 90;case "STOP":return 86;
            default:return -1;
        }
    }
    public static boolean point(float x,float y){return x>=0&&x<=1&&y>=0&&y<=1;}
    public static float[] map(float x,float y,int w,int h,int iw,int ih){
        if(w<=0||h<=0||iw<=0||ih<=0)return null;
        float scale=Math.min((float)w/iw,(float)h/ih);
        float u=.5f+(x-w*.5f)/(iw*scale),v=.5f+(y-h*.5f)/(ih*scale);
        return point(u,v)?new float[]{u,v}:null;
    }
}
