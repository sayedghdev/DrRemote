package net.darremote.mobile;

final class ArrowZone {
    static String at(float dx,float dy,float radius,float center){
        int key=net.darremote.RustCore.arrow(dx,dy,radius,center);
        return key==0?null:net.darremote.HandSteps.key(key);
    }
}
