package net.darremote.mobile;

import java.io.*;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.math.BigInteger;
import java.util.*;

/** Small bounded codec for the pairing and power subset of Android TV Remote v2. */
final class PowerWire {
    private static void put(OutputStream out,int n)throws IOException{
        while((n&~127)!=0){out.write((n&127)|128);n>>>=7;}out.write(n);
    }
    private static int get(InputStream in)throws IOException{
        int n=0;
        for(int shift=0;shift<=28;shift+=7){
            int next=in.read();if(next<0)throw new EOFException();
            n|=(next&127)<<shift;
            if(next<128)return n;
        }
        throw new IOException("Invalid message");
    }
    static byte[] msg(Object... fields)throws IOException{
        ByteArrayOutputStream b=new ByteArrayOutputStream();
        for(int i=0;i<fields.length;i+=2){
            int key=(Integer)fields[i];Object value=fields[i+1];
            if(value instanceof Integer){put(b,key<<3);put(b,(Integer)value);}
            else{
                byte[] bytes=value instanceof byte[]?(byte[])value:value.toString().getBytes("UTF-8");
                put(b,(key<<3)|2);put(b,bytes.length);b.write(bytes);
            }
        }
        return b.toByteArray();
    }
    static void send(OutputStream out,byte[] payload)throws IOException{
        put(out,payload.length);out.write(payload);out.flush();
    }
    private static byte[] bytes(InputStream in)throws IOException{
        int n=get(in);if(n<0||n>262144)throw new IOException("Invalid length");
        byte[] data=new byte[n];new DataInputStream(in).readFully(data);return data;
    }
    static Map<Integer,Object> read(InputStream in)throws IOException{return parse(bytes(in));}
    static Map<Integer,Object> parse(byte[] data)throws IOException{
        ByteArrayInputStream in=new ByteArrayInputStream(data);
        Map<Integer,Object> fields=new HashMap<>();
        while(in.available()>0){
            int tag=get(in);
            switch(tag&7){
                case 0:fields.put(tag>>>3,get(in));break;
                case 2:fields.put(tag>>>3,bytes(in));break;
                case 1:if(in.skip(8)!=8)throw new EOFException();break;
                case 5:if(in.skip(4)!=4)throw new EOFException();break;
                default:throw new IOException("Unexpected message");
            }
        }
        return fields;
    }
    static void pair(InputStream in,OutputStream out,int field,byte[] payload,int reply)throws Exception{
        send(out,msg(1,2,2,200,field,payload));
        Map<Integer,Object> answer=read(in);
        if(!Integer.valueOf(200).equals(answer.get(2))||!answer.containsKey(reply))throw new IOException(net.darremote.Lang.t("رفض التلفزيون الاقتران","TV rejected pairing"));
    }
    static void begin(InputStream in,OutputStream out)throws Exception{
        pair(in,out,10,msg(1,"atvremote",2,"Dr Remote"),11);
        byte[] encoding=msg(1,3,2,6);
        pair(in,out,20,msg(1,encoding,3,1),20);
        pair(in,out,30,msg(1,encoding,2,1),31);
    }
    static byte[] proof(RSAPublicKey phone,RSAPublicKey tv,String pin)throws Exception{
        if(!pin.matches("(?i)[0-9a-f]{6}"))throw new IOException(net.darremote.Lang.t("أدخل الكود المكوّن من 6 خانات","Enter the six-character code"));
        MessageDigest hash=MessageDigest.getInstance("SHA-256");
        for(RSAPublicKey k:new RSAPublicKey[]{phone,tv}){
            for(BigInteger n:new BigInteger[]{k.getModulus(),k.getPublicExponent()}){
                byte[] bytes=n.toByteArray();int skip=bytes[0]==0?1:0;hash.update(bytes,skip,bytes.length-skip);
            }
        }
        for(int i=2;i<6;i+=2)hash.update((byte)Integer.parseInt(pin.substring(i,i+2),16));
        byte[] result=hash.digest();
        if((result[0]&255)!=Integer.parseInt(pin.substring(0,2),16))throw new IOException(net.darremote.Lang.t("الكود غير صحيح","Incorrect code"));
        return result;
    }
    static void ready(InputStream in,OutputStream out)throws Exception{ready(in,out,false);}
    static void ready(InputStream in,OutputStream out,boolean forWake)throws Exception{
        int features=0;
        for(int n=0;n<40;n++){
            Map<Integer,Object> fields=read(in);
            if(fields.containsKey(3))throw new IOException(net.darremote.Lang.t("لم يقبل التلفزيون أمر الريموت","TV rejected the remote command"));
            if(fields.containsKey(1)){
                features=35&(Integer)parse((byte[])fields.get(1)).getOrDefault(1,0);
                if((features&2)==0)throw new IOException(net.darremote.Lang.t("خدمة الريموت لا تدعم الأزرار","Remote service does not support buttons"));
                send(out,msg(1,msg(1,features,2,msg(3,1,4,"1",5,"net.darremote.tv",6,"2.1.13"))));
            }
            if(fields.containsKey(2))send(out,msg(2,msg(1,features)));
            if(fields.containsKey(8))send(out,msg(9,msg(1,parse((byte[])fields.get(8)).getOrDefault(1,0))));
            if(fields.containsKey(40)&&features!=0){
                if(!forWake&&!Integer.valueOf(1).equals(parse((byte[])fields.get(40)).get(1)))throw new IOException(net.darremote.Lang.t("الشاشة غير نشطة","TV inactive"));
                return;
            }
        }
        throw new IOException(net.darremote.Lang.t("خدمة الريموت غير جاهزة","Remote service not ready"));
    }
    static int sourceCode(int slot){
        if(slot<0||slot>4)throw new IllegalArgumentException("Unknown input");
        return slot==0?178:242+slot;
    }
    static int navigationCode(String key){
        switch(key){
            case "MENU":return 82;
            case "LEFT":return 21;
            case "RIGHT":return 22;
            case "UP":return 19;
            case "DOWN":return 20;
            case "OK":return 23;
            case "BACK":return 4;
            case "HOME":return 3;
            default:return -1;
        }
    }
    static void navigation(OutputStream out,String key)throws IOException{
        int code=navigationCode(key);
        if(code<0)throw new IOException("Unsupported navigation key");
        send(out,msg(10,msg(1,code,2,3)));
    }
    static void menu(OutputStream out)throws IOException{navigation(out,"MENU");}
    static void sleep(OutputStream out,PowerState state,String model)throws IOException{
        if(state!=PowerState.ON)return;
        // This Sharp firmware ignores KEYCODE_SLEEP. Fast standby must be enabled on the TV.
        boolean sharp="SWTV-20AE-PRO".equalsIgnoreCase(model.replace('_','-'));
        send(out,msg(10,msg(1,sharp?26:223,2,3)));
    }
    static boolean sharpWake(OutputStream out,String model,PowerState before,PowerState now)throws IOException{
        if(!"SWTV-20AE-PRO".equalsIgnoreCase(model.replace('_','-'))||
                before!=PowerState.STANDBY||now!=PowerState.STANDBY)return false;
        send(out,msg(10,msg(1,26,2,3)));
        return true;
    }
    static void wake(OutputStream out)throws IOException{
        send(out,msg(10,msg(1,224,2,3)));
    }
    static void input(OutputStream out,int slot)throws IOException{
        send(out,msg(10,msg(1,sourceCode(slot),2,3)));
    }
}
