package net.darremote;

/** Convert travel in dp into bounded live navigation steps, including mid-swipe reversals. */
public final class HandSteps {
    public static final int UP=1,DOWN=2,LEFT=3,RIGHT=4,OK=5;
    private static final float[] STRIDE={62f,40f,28f};
    private float x,y;
    private boolean moved;
    private int last;
    public void begin(float x,float y){this.x=x;this.y=y;moved=false;last=0;}
    public boolean moved(){return moved;}
    public int update(float nx,float ny,int speed,boolean reverse){
        float dx=nx-x,dy=ny-y;
        boolean horizontal=Math.abs(dx)>Math.abs(dy);
        float distance=horizontal?dx:dy;
        int direction=horizontal?(distance>0?RIGHT:LEFT):(distance>0?DOWN:UP);
        float stride=STRIDE[Math.max(0,Math.min(2,speed))];
        float threshold=!moved?10f:direction!=last?16f:stride;
        if(Math.abs(distance)<threshold)return 0;
        int steps=Math.min(5,1+(int)((Math.abs(distance)-threshold)/stride));
        float used=Math.copySign(threshold+(steps-1)*stride,distance);
        x=horizontal?x+used:nx;y=horizontal?ny:y+used;
        moved=true;last=direction;
        return steps*10+(reverse?opposite(direction):direction);
    }
    public static int opposite(int d){
        switch(d){case UP:return DOWN;case DOWN:return UP;case LEFT:return RIGHT;case RIGHT:return LEFT;default:return d;}
    }
    public static String key(int direction){
        switch(direction){case UP:return "UP";case DOWN:return "DOWN";case LEFT:return "LEFT";case RIGHT:return "RIGHT";case OK:return "OK";default:throw new IllegalArgumentException();}
    }
}
