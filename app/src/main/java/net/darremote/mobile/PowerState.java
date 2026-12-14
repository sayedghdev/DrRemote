package net.darremote.mobile;

/** UNKNOWN means there is no fresh answer, including network loss. */
public enum PowerState {
    CHECKING, ON, STANDBY, UNKNOWN, LEGACY;
    public boolean mayShutDown(){return this==ON||this==LEGACY;}
    public boolean mayWake(boolean configured){
        return configured&&(this==STANDBY||this==UNKNOWN);
    }
    public static PowerState fromWire(int value){
        return value==1?ON:value==2?STANDBY:value==-1?LEGACY:UNKNOWN;
    }
}
