package net.darremote;
import java.util.Locale;
public final class Lang {
    private static volatile String selected="";
    public static void select(String language){selected=("en".equals(language)||"ar".equals(language))?language:"";}
    public static String choice(){return selected;}
    public static boolean ar(){String lang=selected;return "ar".equals(lang.isEmpty()?Locale.getDefault().getLanguage():lang);}
    public static String t(String arabic,String english){return ar()?arabic:english;}
}
