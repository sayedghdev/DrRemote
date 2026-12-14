package net.darremote.mobile;

final class ArrowZone {
    static String at(float dx,float dy,float radius,float center){
        float r2=dx*dx+dy*dy;
        if(r2>radius*radius)return null;
        if(r2<=center*center)return "OK";
        if(Math.abs(dx)>Math.abs(dy))return dx<0?"LEFT":"RIGHT";
        return dy<0?"UP":"DOWN";
    }
}
