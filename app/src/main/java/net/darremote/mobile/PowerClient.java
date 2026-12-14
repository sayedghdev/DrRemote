package net.darremote.mobile;

import android.security.keystore.*;
import android.util.AtomicFile;
import java.io.*;
import java.math.BigInteger;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.*;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.*;
import javax.security.auth.x500.X500Principal;
import net.darremote.*;

/** RSA client identity for TV Remote Service. Only an encrypted store is persisted. */
final class PowerClient {
    private static final String WRAP="dr-power-wrap-v1";
    private final KeyManager[] managers;
    final X509Certificate cert;
    PowerClient(KeyStore store,char[] pass)throws Exception{
        KeyManagerFactory factory=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        factory.init(store,pass);
        managers=factory.getKeyManagers();
        cert=(X509Certificate)store.getCertificate("power");
    }
    static synchronized PowerClient load(android.content.Context context)throws Exception{
        KeyStore vault=KeyStore.getInstance("AndroidKeyStore");vault.load(null);
        if(!vault.containsAlias(WRAP)){
            KeyGenerator generator=KeyGenerator.getInstance("AES","AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(WRAP,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes("GCM").setEncryptionPaddings("NoPadding").build());
            generator.generateKey();
        }
        Key wrap=vault.getKey(WRAP,null);
        AtomicFile file=new AtomicFile(new File(context.getNoBackupFilesDir(),"power-v3.bin"));
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        char[] pass="DrRemote".toCharArray(); // AES-GCM protects the entire PKCS12 container.
        byte[] bytes;
        try{
            byte[] encrypted=file.readFully();
            if(encrypted.length<28)throw new IOException("Invalid key file");
            cipher.init(Cipher.DECRYPT_MODE,wrap,new GCMParameterSpec(128,encrypted,0,12));
            bytes=cipher.doFinal(encrypted,12,encrypted.length-12);
        }catch(FileNotFoundException first){
            ByteArrayOutputStream buf=new ByteArrayOutputStream();
            generate(pass).store(buf,pass);
            bytes=buf.toByteArray();
            cipher.init(Cipher.ENCRYPT_MODE,wrap);
            if(cipher.getIV().length!=12)throw new IOException("Unexpected IV");
            byte[] encrypted=cipher.doFinal(bytes);
            FileOutputStream out=file.startWrite();
            try{out.write(cipher.getIV());out.write(encrypted);file.finishWrite(out);}
            catch(Exception e){file.failWrite(out);throw e;}
        }
        try{return decode(bytes,pass);}finally{Arrays.fill(bytes,(byte)0);}
    }
    static PowerClient decode(byte[] store,char[] pass)throws Exception{
        KeyStore keys=KeyStore.getInstance("PKCS12");
        keys.load(new ByteArrayInputStream(store),pass);
        return new PowerClient(keys,pass);
    }
    SSLSocket connect(String host,String pin)throws Exception{
        SSLContext ctx=SSLContext.getInstance("TLS");
        // A new pairing authenticates both RSA keys through the TV code before trust is saved.
        ctx.init(managers,new TrustManager[]{new X509TrustManager(){
            public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
            public void checkClientTrusted(X509Certificate[] c,String t)throws CertificateException{throw new CertificateException();}
            public void checkServerTrusted(X509Certificate[] c,String t)throws CertificateException{
                if(c.length==0||!(c[0].getPublicKey() instanceof RSAPublicKey))throw new CertificateException();
                try{
                    if(pin!=null&&!pin.equals(Common.hex(Pairing.hash(c[0].getPublicKey().getEncoded()))))throw new CertificateException(net.darremote.Lang.t("تغيّرت هوية الشاشة","TV identity changed"));
                }catch(GeneralSecurityException ex){throw new CertificateException(ex);}
            }
        }},null);
        SSLSocket socket=(SSLSocket)ctx.getSocketFactory().createSocket();
        try{
            // Negotiate modern TLS while keeping the paired public key check.
            socket.setEnabledProtocols(Arrays.asList(socket.getSupportedProtocols()).contains("TLSv1.3") ? new String[]{"TLSv1.3","TLSv1.2"} : new String[]{"TLSv1.2"});
            socket.connect(new InetSocketAddress(host,pin==null?6467:6466),5000);
            socket.setSoTimeout(8000);socket.startHandshake();return socket;
        }catch(Exception e){socket.close();throw e;}
    }
    static KeyStore generate(char[] pass) throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        KeyPair pair = gen.generateKeyPair();
        // sha256WithRSAEncryption
        byte[] algorithm={0x30,0x0d,6,9,0x2a,(byte)0x86,0x48,(byte)0x86,(byte)0xf7,0x0d,1,1,11,5,0};
        byte[] name = new X500Principal("CN=Dr Remote").getEncoded();
        byte[] validity = der(0x30, time("200101000000Z"), time("491231235959Z"));
        byte[] serial = new BigInteger(128, new SecureRandom()).setBit(0).toByteArray();
        byte[] body = der(0x30, der(2, serial), algorithm, name, validity, name, pair.getPublic().getEncoded());
        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(pair.getPrivate());
        signer.update(body);
        byte[] cert = der(0x30, body, algorithm, der(3, new byte[]{0}, signer.sign()));
        X509Certificate certificate = (X509Certificate)CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(cert));
        certificate.verify(pair.getPublic());
        KeyStore store = KeyStore.getInstance("PKCS12");
        store.load(null, pass);
        store.setKeyEntry("power", pair.getPrivate(), pass, new java.security.cert.Certificate[]{certificate});
        return store;
    }

    private static byte[] time(String value) {
        return der(0x17, value.getBytes(StandardCharsets.US_ASCII));
    }

    private static byte[] der(int tag, byte[]... fields) {
        int size = 0;
        for (byte[] f : fields) size += f.length;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(tag);
        if (size < 128) out.write(size);
        else {
            byte[] length = BigInteger.valueOf(size).toByteArray();
            int start = length[0] == 0 ? 1 : 0;
            out.write(0x80 | (length.length - start));
            out.write(length,start,length.length-start);
        }
        for (byte[] f : fields) out.write(f,0,f.length);
        return out.toByteArray();
    }
}
