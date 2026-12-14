package net.darremote;
public final class RemoteApp extends android.app.Application {
    @Override public void onCreate(){
        super.onCreate();
        Lang.select(getSharedPreferences("appearance",0).getString("language",""));
    }
}
