package net.darremote.tv;

import java.io.IOException;
import java.net.*;
import java.security.*;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import javax.net.ssl.*;

final class CastLink {
    // The control channel authenticates the peer and transports this one-session pin.
    static boolean valid(URL u, InetAddress sender) {
        if(!sender.getHostAddress().equals(u.getHost()) || u.getUserInfo()!=null || u.getPort()<1 ||
            u.getPort()>65535 || u.getQuery()!=null || u.getRef()!=null)return false;
        if("https".equals(u.getProtocol()))return u.getPath().matches("/[A-F0-9]{64}/[a-f0-9-]{36}[.]drlive");
        return "http".equals(u.getProtocol()) && u.getPath().matches("/[a-f0-9-]{36}([.]drlive)?");
    }
    static HttpURLConnection open(String address) throws IOException {
        URL u=new URL(address);
        HttpURLConnection c=(HttpURLConnection)u.openConnection();
        c.setInstanceFollowRedirects(false);
        if(c instanceof HttpsURLConnection){
            String pin=u.getPath().split("/")[1];
            if(!pin.matches("[A-F0-9]{64}"))throw new IOException("Invalid stream identity");
            try{
                SSLContext ctx=SSLContext.getInstance("TLS");
                ctx.init(null,new TrustManager[]{new X509TrustManager(){
                    public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
                    public void checkClientTrusted(X509Certificate[] certs,String type)throws CertificateException{throw new CertificateException();}
                    public void checkServerTrusted(X509Certificate[] certs,String type)throws CertificateException{
                        try{
                            byte[] actual=MessageDigest.getInstance("SHA-256").digest(certs[0].getEncoded());
                            for(int i=0;i<actual.length;i++)
                                if((actual[i]&255)!=Integer.parseInt(pin.substring(i*2,i*2+2),16))
                                    throw new CertificateException("Cast certificate mismatch");
                        }catch(NoSuchAlgorithmException e){throw new CertificateException(e);}
                    }
                }},null);
                HttpsURLConnection secure=(HttpsURLConnection)c;
                secure.setSSLSocketFactory(ctx.getSocketFactory());
                secure.setHostnameVerifier((host,session)->u.getHost().equals(host));
            }catch(GeneralSecurityException e){throw new IOException(e);}
        }
        return c;
    }
}
