package net.darremote;

/** Keeps paired-device motion independent of packet timing. */
public final class PointerMotion {
    private PointerMotion(){}
    public static int delta(float pixels,int dimension,int speed){
        return RustCore.delta(pixels,dimension,speed);
    }
    public static final class Batch{
        private int x,y;
        private boolean pending;
        public synchronized boolean add(int dx,int dy){
            x=Math.max(-10000,Math.min(10000,x+dx));
            y=Math.max(-10000,Math.min(10000,y+dy));
            if(pending)return false;
            pending=true;return true;
        }
        public synchronized int[] take(){
            if(!pending)return null;
            int[] result={x,y};x=0;y=0;pending=false;return result;
        }
    }
}
