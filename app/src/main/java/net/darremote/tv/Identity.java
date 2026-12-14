package net.darremote.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.AtomicFile;
import java.io.*;
import java.security.KeyStore;
import java.security.SecureRandom;
import net.darremote.Common;

final class Identity {
    private static ReceiverTls current;

    static synchronized ReceiverTls tls(Context c) throws Exception {
        if (current != null) return current;
        char[] password = secret(c,"keystore-password",32).toCharArray();
        AtomicFile file = new AtomicFile(new File(c.getNoBackupFilesDir(),"receiver.p12"));
        KeyStore keys;
        try (InputStream in = file.openRead()) {
            keys = KeyStore.getInstance("PKCS12");
            keys.load(in,password);
        } catch (FileNotFoundException firstRun) {
            keys = ReceiverTls.generate(password);
            FileOutputStream out = file.startWrite();
            try {
                keys.store(out,password);
                file.finishWrite(out);
            } catch (Exception e) {
                file.failWrite(out);
                throw e;
            }
        }
        current = new ReceiverTls(keys,password);
        java.util.Arrays.fill(password,'\0');
        return current;
    }

    static synchronized String password(Context c) throws IOException {
        return secret(c,"pass",6);
    }

    private static String secret(Context c,String name,int length) throws IOException {
        SharedPreferences prefs = c.getSharedPreferences("hub",0);
        String value = prefs.getString(name,null);
        if (value != null) return value;
        byte[] random = new byte[length];
        new SecureRandom().nextBytes(random);
        value = Common.hex(random);
        if (!prefs.edit().putString(name,value).commit()) throw new IOException("Could not save receiver identity");
        return value;
    }
}
