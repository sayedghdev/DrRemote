package net.darremote.mobile;

import android.content.Context;
import android.net.wifi.WifiManager;
import java.net.*;
import java.io.*;
import java.util.*;
import javax.xml.parsers.*;
import org.w3c.dom.*;
import java.nio.charset.StandardCharsets;

class Dlna {
    
    static Map<String, String> discover(Context c, String pairedHost) throws Exception {
        WifiManager.MulticastLock lock = c.getApplicationContext().getSystemService(WifiManager.class).createMulticastLock("renderers");
        Map<String, String> out = new LinkedHashMap<>();
        Set<String> locations = new LinkedHashSet<>();

        InetAddress paired=null;
        try { if(pairedHost!=null && pairedHost.matches("[0-9.]+"))paired=InetAddress.getByName(pairedHost); }
        catch(Exception ignored){}
        InetAddress local=net.darremote.Lan.address(c);
        if(paired!=null)try(DatagramSocket route=new DatagramSocket()){
            route.connect(paired,1900);
            if(!route.getLocalAddress().isAnyLocalAddress())local=route.getLocalAddress();
        }
        try (final DatagramSocket socket = new DatagramSocket(0,local);) {
            lock.acquire();
            byte[] query = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n").getBytes("US-ASCII");
            socket.send(new DatagramPacket(query, query.length, InetAddress.getByName("239.255.255.250"), 1900));
            if(paired!=null)socket.send(new DatagramPacket(query,query.length,paired,1900));
            long end = android.os.SystemClock.elapsedRealtime() + 3100;
            while (!Thread.currentThread().isInterrupted() && android.os.SystemClock.elapsedRealtime() < end) {
                socket.setSoTimeout((int)Math.max(1, end - android.os.SystemClock.elapsedRealtime()));
                DatagramPacket p = new DatagramPacket(new byte[8192], 8192);
                try {
                    socket.receive(p);
                } catch (SocketTimeoutException e) {
                    break;
                }
                for (String line : new String(p.getData(), 0, p.getLength(), "UTF-8").split("\r?\n")) if (line.toLowerCase(Locale.US).startsWith("location:")) {
                    String url = line.substring(9).trim();
                    try {
                        URL u = new URL(url);
                        if (u.getProtocol().equals("http") && InetAddress.getByName(u.getHost()).equals(p.getAddress())) { if(locations.size()<8)locations.add(url); }
                    } catch (Exception ignored) {
                    }
                }
            }
        } finally {
            if(lock.isHeld())lock.release();
        }
        java.util.concurrent.ExecutorService workers=java.util.concurrent.Executors.newFixedThreadPool(4);
        java.util.concurrent.CompletionService<Map<String,String>> results=new java.util.concurrent.ExecutorCompletionService<>(workers);
        try {
            for(String location:locations)results.submit(()->{
                Map<String,String> device=new LinkedHashMap<>();
                HttpURLConnection h=connect(new URL(location));
                try(InputStream in=h.getInputStream()){readDescription(in,new URL(location),device);}
                finally{h.disconnect();}
                return device;
            });
            long until=android.os.SystemClock.elapsedRealtime()+6200;
            for(int i=0;i<locations.size();i++){
                java.util.concurrent.Future<Map<String,String>> result=results.poll(Math.max(0,until-android.os.SystemClock.elapsedRealtime()),java.util.concurrent.TimeUnit.MILLISECONDS);
                if(result==null)break;
                try{out.putAll(result.get());}catch(java.util.concurrent.ExecutionException ignored){}
            }
        }finally{workers.shutdownNow();}
        return out;
    }
    
    static HttpURLConnection connect(URL url) throws Exception {
        HttpURLConnection h = (HttpURLConnection)url.openConnection();
        h.setInstanceFollowRedirects(false);
        h.setConnectTimeout(2500);
        h.setReadTimeout(4000);
        return h;
    }
    
    static void readDescription(InputStream in, URL location, Map<String, String> devices) throws Exception {
        org.xmlpull.v1.XmlPullParser xml = android.util.Xml.newPullParser();
        xml.setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_DOCDECL, false);
        xml.setInput(in, null);
        String name = "";
        String base = "";
        String type = "";
        String control = "";
        List<String[]> transports = new ArrayList<>();
        boolean service = false;
        int events = 0;
        for (int event = xml.next(); event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT; event = xml.next()) {
            if (++events > 20000) throw new IOException("Device description too large");
            if (event == org.xmlpull.v1.XmlPullParser.START_TAG) {
                String tag = xml.getName();
                if (tag.equals("service")) {
                    service = true;
                    type = "";
                    control = "";
                } else if (tag.equals("friendlyName") && name.isEmpty()) name = xml.nextText().trim(); else if (tag.equals("URLBase")) base = xml.nextText().trim(); else if (service && tag.equals("serviceType")) type = xml.nextText().trim(); else if (service && tag.equals("controlURL")) control = xml.nextText().trim();
            } else if (event == org.xmlpull.v1.XmlPullParser.END_TAG && xml.getName().equals("service")) {
                if (type.matches("urn:schemas-upnp-org:service:AVTransport:[0-9]+") && !control.isEmpty()) transports.add(new String[]{type, control});
                service = false;
            }
        }
        for (String[] item : transports) {
            URL target = new URL(base.isEmpty() ? location : new URL(base), item[1]);
            if (target.getProtocol().equals("http") && target.getHost().equalsIgnoreCase(location.getHost())) {
                devices.put(name + " • " + target.getHost(), target + "\n" + item[0]);
                return;
            }
        }
    }
    
    static void play(String target, String url, String mime) throws Exception {
        String[] p = target.split("\n");
        String item = "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\"><item id=\"1\" parentID=\"0\" restricted=\"1\"><dc:title>Dr Remote</dc:title><upnp:class>object.item." + (mime.startsWith("audio/") ? "audioItem" : mime.startsWith("image/") ? "imageItem" : "videoItem") + "</upnp:class><res protocolInfo=\"http-get:*:" + mime + ":*\">" + url + "</res></item></DIDL-Lite>";
        action(p, "SetAVTransportURI", "<CurrentURI>" + url + "</CurrentURI><CurrentURIMetaData>" + android.text.TextUtils.htmlEncode(item) + "</CurrentURIMetaData>");
        action(p, "Play", "<Speed>1</Speed>");
    }
    
    static void action(String[] p, String cmd, String args) throws Exception {
        HttpURLConnection h = connect(new URL(p[0]));
        try {
            h.setRequestMethod("POST");
            h.setDoOutput(true);
            h.setRequestProperty("Content-Type", "text/xml; charset=utf-8");
            h.setRequestProperty("SOAPAction", "\"" + p[1] + "#" + cmd + "\"");
            String body = "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:" + cmd + " xmlns:u=\"" + p[1] + "\"><InstanceID>0</InstanceID>" + args + "</u:" + cmd + "></s:Body></s:Envelope>";
            try (final OutputStream out = h.getOutputStream();) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
            if (h.getResponseCode() / 100 != 2) throw new IOException("DLNA " + cmd + " • " + h.getResponseCode());
        } finally {
            h.disconnect();
        }
    }
}