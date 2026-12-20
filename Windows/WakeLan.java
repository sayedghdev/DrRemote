package net.darremote.mobile;

import java.io.IOException;
import java.net.*;
import java.util.*;

final class WakeLan {
    static byte[] packet(String mac){
        if(!mac.matches("(?i)[A-F0-9]{12}"))throw new IllegalArgumentException();
        byte[] data=new byte[102];
        Arrays.fill(data,0,6,(byte)255);
        for(int j=6;j<data.length;j++){
            int k=((j-6)%6)*2;
            data[j]=(byte)Integer.parseInt(mac.substring(k,k+2),16);
        }
        return data;
    }
    static boolean sameSubnet(InetAddress src,InetAddress tv,int prefix){
        if(!(src instanceof Inet4Address)||!(tv instanceof Inet4Address)||prefix<1||prefix>30)return false;
        int a=java.nio.ByteBuffer.wrap(src.getAddress()).getInt();
        int b=java.nio.ByteBuffer.wrap(tv.getAddress()).getInt();
        return net.darremote.RustCore.subnet(a,b,prefix)!=0;
    }
    static int send(String host,String mac)throws Exception{
        byte[] data=packet(mac);
        InetAddress tv=TvLink.local(host)?InetAddress.getByName(host):null;
        List<InterfaceAddress> routes=new ArrayList<>();
        for(NetworkInterface nic:Collections.list(NetworkInterface.getNetworkInterfaces())){
            for(InterfaceAddress link:nic.getInterfaceAddresses()){
                if(link.getBroadcast()!=null&&sameSubnet(link.getAddress(),tv,link.getNetworkPrefixLength()))routes.add(link);
            }
        }
        int sent=0;
        for(int i=0;i<3;i++){
            for(InterfaceAddress link:routes){
                try(DatagramSocket socket=new DatagramSocket(0,link.getAddress())){
                    socket.setBroadcast(true);
                    for(InetAddress dst:new InetAddress[]{link.getBroadcast(),tv}){
                        for(int port:new int[]{9,7}){
                            try{socket.send(new DatagramPacket(data,data.length,dst,port));sent++;}
                            catch(IOException ignored){}
                        }
                    }
                }catch(IOException ignored){}
            }
            if(routes.isEmpty()||sent==0){
                try(DatagramSocket socket=new DatagramSocket()){
                    socket.setBroadcast(true);
                    socket.send(new DatagramPacket(data,data.length,InetAddress.getByName("255.255.255.255"),9));sent++;
                }catch(IOException ignored){}
            }
            if(i<2)Thread.sleep(350);
        }
        return sent;
    }
}
