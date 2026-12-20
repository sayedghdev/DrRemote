package net.darremote;

/** Native functions use primitive values only. See native/core.rs. */
public final class RustCore {
    static {
        if ("Dalvik".equals(System.getProperty("java.vm.name"))) {
            System.loadLibrary("drremote");
        } else {
            try {
                java.io.File origin = new java.io.File(RustCore.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI());
                System.load(new java.io.File(origin.isDirectory()?origin:origin.getParentFile(),
                        "drremote.dll").getAbsolutePath());
            } catch (java.net.URISyntaxException ex) { throw new ExceptionInInitializerError(ex); }
        }
    }
    private RustCore() {}
    public static native int arrow(float x,float y,float radius,float center);
    public static native long swipe(float x,float y,int speed,int last);
    public static native int delta(float pixels,int dimension,int speed);
    private static native long map(float x,float y,float w,float h);
    public static native int subnet(int a,int b,int prefix);
    public static native int power(int state,int configured);
    public static native int chunk(long pos,long size,int count);
    public static native long pace(int rate,int delay,int stable,int loss);
    public static float[] point(float x,float y,float w,float h){
        long result=map(x,y,w,h);
        if(result==-1)return null;
        return new float[]{Float.intBitsToFloat((int)(result>>>32)),Float.intBitsToFloat((int)result)};
    }
}
