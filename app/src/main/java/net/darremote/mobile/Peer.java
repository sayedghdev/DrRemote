package net.darremote.mobile;

import java.io.*;
import java.net.*;
import java.security.*;
import java.security.cert.*;
import javax.net.ssl.*;
import net.darremote.Common;
import net.darremote.Pairing;

class Peer implements Closeable {
    final SSLSocket socket;
    final DataOutputStream out;
    final DataInputStream in;
    static SSLSocket open(String host, String expected) throws Exception {
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, new TrustManager[]{new X509TrustManager() {
            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
            public void checkClientTrusted(X509Certificate[] c, String a) throws CertificateException { throw new CertificateException(); }
            public void checkServerTrusted(X509Certificate[] c, String a) throws CertificateException {
                try {
                    String fingerprint = Common.hex(Pairing.hash(c[0].getEncoded()));
                    if (expected != null && !fingerprint.startsWith(expected)) throw new CertificateException(net.darremote.Lang.t("هوية الشاشة اتغيّرت. اعمل اقتران من جديد.","TV identity changed. Pair again."));
                } catch (GeneralSecurityException e) { throw new CertificateException(e); }
            }
        }}, null);
        SSLSocket socket = (SSLSocket)ctx.getSocketFactory().createSocket();
        try {
            socket.connect(new InetSocketAddress(host, Pairing.PORT), 4000);
            socket.setSoTimeout(30000);
            socket.startHandshake();
            return socket;
        } catch (Exception e) { socket.close(); throw e; }
    }
    Peer(String host, String code, String command, String arg) throws Exception {
        String[] parts = code.split("-");
        if (parts.length != 2 || !parts[0].matches("[0-9A-F]{64}") || !parts[1].matches("[0-9A-F]{64}"))
            throw new IOException(net.darremote.Lang.t("اختار الشاشة أو اضغط على رقم الشاشة للاتصال","Select a TV or tap TV number to connect"));
        socket = open(host, parts[0]);
        try {
            out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
            in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            out.writeUTF(parts[1]); out.writeUTF(command); out.writeUTF(arg); out.flush();
        } catch (Exception e) { socket.close(); throw e; }
    }
    interface Compare { void show(String digits); }
    static String enroll(String host,String pin, Compare compare) throws Exception {
        // No credential is sent on this provisional channel. The television owner
        // authenticates the channel by comparing the two independently computed numbers.
        try (SSLSocket s = open(host, pin)) {
            s.setSoTimeout(65000);
            DataInputStream in = new DataInputStream(s.getInputStream());
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            byte[] cert = Pairing.hash(s.getSession().getPeerCertificates()[0].getEncoded());
            byte[] mine = Pairing.nonce();
            out.writeUTF(Pairing.REQUEST); out.write(Pairing.hash(cert,mine)); out.flush();
            String hello = in.readUTF();
            if (!Pairing.REQUEST.equals(hello)) throw new IOException(net.darremote.Lang.t("حدّث التطبيق على الشاشة وافتح وضع شاشة","Update the TV app and open TV mode"));
            byte[] theirs = Pairing.read32(in);
            out.write(mine); out.writeUTF(android.os.Build.MODEL); out.flush();
            compare.show(Pairing.display(cert,mine,theirs));
            String result = in.readUTF();
            if (!"OK".equals(result)) throw new IOException(result);
            String secret = in.readUTF();
            if (!secret.matches("[0-9A-F]{64}")) throw new IOException(net.darremote.Lang.t("رد اقتران غير صالح","Invalid pairing reply"));
            return (in.readBoolean()?"P":"T")+Common.hex(cert) + "-" + secret;
        }
    }
    static boolean supports(String host,String code,String feature){
        try(Peer p=new Peer(host,code,"FEATURES","")){
            p.ok();return java.util.Arrays.asList(p.in.readUTF().split(" ")).contains(feature);
        }catch(Exception unavailable){return false;}
    }
    void ok() throws IOException { String result = in.readUTF(); if("AUTH_REQUIRED".equals(result))throw new Denied();if (!"OK".equals(result)) throw new IOException(result); }
    static class Denied extends IOException{Denied(){super(net.darremote.Lang.t("انتهى السماح. اختر الشاشة من الاتصال مرة أخرى","Access expired. Select your TV again under Connect."));}}
    public void close() throws IOException { socket.close(); }
}
