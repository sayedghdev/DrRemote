package net.darremote;

public final class HandMotion {
    public final int x,y,endX,endY,duration,steps;
    public final String key;
    public HandMotion(int a,int b,int c,int d,int ms){
        x=limit(a);y=limit(b);endX=limit(c);endY=limit(d);
        duration=Math.min(700,Math.max(90,ms));
        int dx=endX-x,dy=endY-y;
        int length=Math.max(Math.abs(dx),Math.abs(dy));
        if(length<35)throw new IllegalArgumentException("Swipe too short");
        key=Math.abs(dx)>Math.abs(dy)?(dx>0?"RIGHT":"LEFT"):(dy>0?"DOWN":"UP");
        steps=Math.min(4,1+length/260);
    }
    static int limit(int n){return Math.min(960,Math.max(40,n));}
    public String encode(){return x+","+y+","+endX+","+endY+","+duration;}
    public static HandMotion decode(String message){
        if(!message.matches("[0-9]{1,3}(,[0-9]{1,3}){4}"))throw new IllegalArgumentException("Invalid swipe");
        String[] f=message.split(",");
        return new HandMotion(Integer.parseInt(f[0]),Integer.parseInt(f[1]),Integer.parseInt(f[2]),Integer.parseInt(f[3]),Integer.parseInt(f[4]));
    }
}
