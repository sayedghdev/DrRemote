package net.darremote.mobile;

/** UNKNOWN means there is no fresh answer, including network loss. */
public enum PowerState {
    CHECKING(-2), ON(1), STANDBY(2), UNKNOWN(0), LEGACY(-1);
    private final int code;
    PowerState(int code){this.code=code;}
    public boolean mayShutDown(){return net.darremote.RustCore.power(code,0)==1;}
    public boolean mayWake(boolean configured){return net.darremote.RustCore.power(code,configured?1:0)==2;}
    public static PowerState fromWire(int value){
        return value==1?ON:value==2?STANDBY:value==-1?LEGACY:UNKNOWN;
    }
}
