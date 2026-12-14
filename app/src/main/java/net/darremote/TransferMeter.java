package net.darremote;

import java.util.Locale;

/** One file at a time. Sample the current rate separately from the byte counter. */
public final class TransferMeter {
    public final static TransferMeter phone=new TransferMeter(),tv=new TransferMeter();
    private String file="",status="";
    private long total=-1,bytes,sampleBytes,sampleTime,start,end;
    private double rate;private long base=-1;
    private boolean complete,active;
    public synchronized void begin(String title,long size){
        base=-1;file=title;status="";total=size;bytes=sampleBytes=0;rate=0;
        start=sampleTime=System.nanoTime();end=0;complete=false;active=true;
    }
    public synchronized void add(int n){bytes+=n;if(total>=0&&bytes>total)total=-1;}
    public synchronized void position(long n){
        if(base<0){base=sampleBytes=n;start=sampleTime=System.nanoTime();}
        bytes=n;
    }
    public synchronized long count(){return bytes;}
    public synchronized void finish(boolean ok){
        if(!active)return;
        active=false;complete=ok;end=System.nanoTime();status=ok?net.darremote.Lang.t("اكتمل","Done"):net.darremote.Lang.t("توقّف","Stopped");
    }
    public synchronized ViewState state(){
        long now=active?System.nanoTime():end;
        if(active && now-sampleTime>=400000000L){
            rate=(bytes-sampleBytes)*1.0e9/(now-sampleTime);sampleBytes=bytes;sampleTime=now;
        }else if(!active && end>start)rate=(bytes-Math.max(0,base))*1.0e9/(end-start);
        int percent=complete?100:total<0?-1:total==0?0:(int)Math.min(99,100.0*bytes/total);
        String label=file.isEmpty()?"":file+"  ·  "+(status.isEmpty()?"":status+"  ·  ")+(percent>=0?percent+"%  ·  ":"")+
            units(bytes)+(total>=0?" / "+units(total):"")+"  ·  "+units(rate)+"/s";
        return new ViewState(label,percent);
    }
    private static String units(double n){
        if(n>=1000000000)return String.format(Locale.US,"%.2f GB",n/1000000000);
        if(n>=1000000)return String.format(Locale.US,"%.1f MB",n/1000000);
        if(n>=1000)return String.format(Locale.US,"%.0f KB",n/1000);
        return String.format(Locale.US,"%.0f B",n);
    }
    public static final class ViewState{
        public final String label; public final int percent;
        ViewState(String label,int percent){this.label=label;this.percent=percent;}
    }
}
