package net.darremote;

import java.io.*;
import java.net.*;
import java.security.*;
import java.util.Locale;

public final class Pairing {
    public static final String REQUEST = "PAIR/3";
    public static final int PORT = 48217;
    private static final SecureRandom RANDOM = new SecureRandom();

    public static byte[] nonce() {
        byte[] value = new byte[32];
        RANDOM.nextBytes(value);
        return value;
    }

    public static byte[] hash(byte[]... parts) throws GeneralSecurityException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        for (byte[] part : parts) digest.update(part);
        return digest.digest();
    }

    public static String display(byte[] fingerprint, byte[] phone, byte[] tv) throws GeneralSecurityException {
        byte[] h = hash(fingerprint, phone, tv);
        int n = ((h[0] & 255) << 16) | ((h[1] & 255) << 8) | (h[2] & 255);
        return String.format(Locale.US, "%06d", n % 1000000);
    }

    public static byte[] read32(DataInputStream in) throws IOException {
        byte[] bytes = new byte[32];
        in.readFully(bytes);
        return bytes;
    }

    // The short number identifies a receiver among known IPv4 addresses.
    public static String number(Inet4Address address) {
        byte[] a = address.getAddress();
        return Integer.toString(((a[2] & 255) << 8) | (a[3] & 255));
    }

    public static java.util.List<String> matching(String number, Iterable<String> known) throws IOException {
        if (!number.matches("[\\p{Nd}]{1,5}") || Integer.parseInt(number) > 65535)
            throw new IOException(net.darremote.Lang.t("اكتب رقم الشاشة الظاهر على التلفزيون","Enter the TV number"));
        int suffix = Integer.parseInt(number);
        java.util.Set<String> matches = new java.util.LinkedHashSet<>();
        for (String host : known) {
            String[] parts = host.split("\\.", -1);
            if (parts.length != 4) continue;
            int value = 0;
            boolean valid = true;
            for (String part : parts) {
                if (!part.matches("[0-9]{1,3}") || Integer.parseInt(part) > 255) { valid = false; break; }
                value = ((value << 8) | Integer.parseInt(part)) & 65535;
            }
            if (valid && value == suffix) matches.add(host);
        }
        return new java.util.ArrayList<>(matches);
    }
}
