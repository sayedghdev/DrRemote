package net.darremote;

/** Convert travel in dp into bounded live navigation steps, including mid-swipe reversals. */
public final class HandSteps {
    public static final int UP=1,DOWN=2,LEFT=3,RIGHT=4,OK=5;
    private float x,y;
    private boolean moved;
    private int last;
    public void begin(float x,float y){this.x=x;this.y=y;moved=false;last=0;}
    public boolean moved(){return moved;}
    public int update(float nx,float ny,int speed,boolean reverse){
        long packed=RustCore.swipe(nx-x,ny-y,speed,last);
        if(packed==0)return 0;
        int motion=(int)packed,used=(int)(packed>>32);
        last=motion%10;
        if(last>=LEFT){x+=used;y=ny;}else{x=nx;y+=used;}
        moved=true;
        return reverse?motion-last+opposite(last):motion;
    }
    public static int opposite(int d){
        switch(d){case UP:return DOWN;case DOWN:return UP;case LEFT:return RIGHT;case RIGHT:return LEFT;default:return d;}
    }
    public static String key(int direction){
        switch(direction){case UP:return "UP";case DOWN:return "DOWN";case LEFT:return "LEFT";case RIGHT:return "RIGHT";case OK:return "OK";default:throw new IllegalArgumentException();}
    }
}
