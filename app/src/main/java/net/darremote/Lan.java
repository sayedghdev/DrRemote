package net.darremote;

import android.content.Context;
import android.net.*;
import java.net.*;
import java.util.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public final class Lan {
    public static final int PORT = 48218;
    public static final String QUERY = "DarRemote discover v2";
    public static final String REPLY = "DarRemote TV v2 ";
    public static Inet4Address address(Context context) throws Exception {
        ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
        for (Network net : cm.getAllNetworks()) {
            NetworkCapabilities caps = cm.getNetworkCapabilities(net);
            if (caps == null || !(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) continue;
            LinkProperties props = cm.getLinkProperties(net);
            if (props != null) for (LinkAddress link : props.getLinkAddresses())
                if (link.getAddress() instanceof Inet4Address) return (Inet4Address)link.getAddress();
        }
        return (Inet4Address)InetAddress.getByName(Common.ip());
    }
    public interface Found { void accept(String host, String model); }
    public static void search(Context c, Found found) throws Exception {
        Inet4Address local = address(c);
        Set<InetAddress> targets = new HashSet<>();
        targets.add(InetAddress.getByName("255.255.255.255"));
        NetworkInterface nic = NetworkInterface.getByInetAddress(local);
        if (nic != null) for (InterfaceAddress link : nic.getInterfaceAddresses())
            if (link.getBroadcast() != null) targets.add(link.getBroadcast());
        byte[] bytes = QUERY.getBytes(StandardCharsets.UTF_8);
        try (DatagramSocket socket = new DatagramSocket(0, local)) {
            socket.setBroadcast(true);
            for (int round = 0; round < 3; round++) {
                for (InetAddress target : targets) {
                    try { socket.send(new DatagramPacket(bytes, bytes.length, target, PORT)); }
                    catch (IOException ignored) { }
                }
                long until = android.os.SystemClock.elapsedRealtime() + 700;
                while (android.os.SystemClock.elapsedRealtime() < until) {
                    socket.setSoTimeout((int)Math.max(1, until - android.os.SystemClock.elapsedRealtime()));
                    DatagramPacket reply = new DatagramPacket(new byte[256], 256);
                    try { socket.receive(reply); } catch (SocketTimeoutException stop) { break; }
                    String text = new String(reply.getData(), 0, reply.getLength(), StandardCharsets.UTF_8);
                    if (text.startsWith(REPLY)) found.accept(reply.getAddress().getHostAddress(), text.substring(REPLY.length()));
                }
            }
        }
    }
}
