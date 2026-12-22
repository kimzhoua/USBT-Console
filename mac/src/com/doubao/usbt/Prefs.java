package com.doubao.usbt;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Properties;

/** 替代 Android SharedPreferences：配置存在本机 ~/Library/Application Support/USBT Console/prefs.properties */
public final class Prefs {

    private Prefs() {}

    public static File dataDir() {
        String home = System.getProperty("user.home");
        File d = new File(new File(home, "Library/Application Support"), "USBT Console");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static File file() {
        return new File(dataDir(), "prefs.properties");
    }

    private static Properties props() {
        Properties p = new Properties();
        try {
            File f = file();
            if (f.exists()) p.load(new FileInputStream(f));
        } catch (Throwable ignored) {
        }
        return p;
    }

    public static String getString(String k, String def) {
        return props().getProperty(k, def);
    }

    public static boolean getBoolean(String k, boolean def) {
        return Boolean.parseBoolean(props().getProperty(k, String.valueOf(def)));
    }

    public static int getInt(String k, int def) {
        try {
            return Integer.parseInt(props().getProperty(k, String.valueOf(def)));
        } catch (Throwable e) {
            return def;
        }
    }

    public static synchronized void set(String k, String v) {
        Properties p = props();
        if (v == null) p.remove(k);
        else p.setProperty(k, v);
        save(p);
    }

    public static void setBool(String k, boolean v) {
        set(k, String.valueOf(v));
    }

    public static void setInt(String k, int v) {
        set(k, String.valueOf(v));
    }

    private static void save(Properties p) {
        try {
            FileOutputStream fo = new FileOutputStream(file());
            p.store(fo, "USBT Console preferences");
            fo.close();
        } catch (Throwable ignored) {
        }
    }
}
