package net.darremote.tv;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.util.Arrays;
import javax.net.ssl.*;
import javax.security.auth.x500.X500Principal;

/** Each receiver owns its own key. The pairing comparison authenticates its certificate. */
public final class ReceiverTls {
    public final SSLContext context;
    public final byte[] fingerprint;

    public ReceiverTls(KeyStore store, char[] pass) throws Exception {
        KeyManagerFactory managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        managers.init(store, pass);
        context = SSLContext.getInstance("TLS");
        context.init(managers.getKeyManagers(), null, null);
        fingerprint = MessageDigest.getInstance("SHA-256").digest(store.getCertificate("receiver").getEncoded());
    }

    public static KeyStore generate(char[] pass) throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
        gen.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair pair = gen.generateKeyPair();
        // ASN.1 AlgorithmIdentifier for ecdsa-with-SHA256 (RFC 5758).
        byte[] algorithm = {0x30, 0x0a, 0x06, 0x08, 0x2a, (byte)0x86, 0x48, (byte)0xce, 0x3d, 0x04, 0x03, 0x02};
        byte[] name = new X500Principal("CN=Dr Remote").getEncoded();
        byte[] validity = der(0x30, time("200101000000Z"), time("491231235959Z"));
        byte[] serial = new BigInteger(128, new SecureRandom()).setBit(0).toByteArray();
        byte[] body = der(0x30, der(2, serial), algorithm, name, validity, name, pair.getPublic().getEncoded());
        Signature signer = Signature.getInstance("SHA256withECDSA");
        signer.initSign(pair.getPrivate());
        signer.update(body);
        byte[] cert = der(0x30, body, algorithm, der(3, new byte[]{0}, signer.sign()));
        X509Certificate certificate = (X509Certificate)CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(cert));
        certificate.verify(pair.getPublic());
        KeyStore store = KeyStore.getInstance("PKCS12");
        store.load(null, pass);
        store.setKeyEntry("receiver", pair.getPrivate(), pass, new java.security.cert.Certificate[]{certificate});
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
