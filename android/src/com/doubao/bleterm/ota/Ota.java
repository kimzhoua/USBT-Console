package com.doubao.bleterm.ota;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * 在线更新：拉一份 update.json 比版本号，下载新 APK 再交给系统安装。
 * 全部用 framework 自带的东西，不引第三方库。
 */
public final class Ota {

    /** 更新清单：优先 CDN（国内好连），连不上再回落 GitHub 原始地址 */
    public static final String PRIMARY =
            "https://cdn.jsdelivr.net/gh/kimzhoua/USBT-Console@main/android/ota/update.json";
    public static final String FALLBACK =
            "https://raw.githubusercontent.com/kimzhoua/USBT-Console/main/android/ota/update.json";

    private Ota() {
    }

    public static final class Info {
        public int code;
        public String name = "";
        public String url = "";
        public String notes = "";
        public long size;
    }

    public interface OnProgress {
        /** 0~1000 的千分比 */
        void on(int permille);
    }

    public static String fetchJson() {
        String s = get(PRIMARY);
        if (s == null) s = get(FALLBACK);
        return s;
    }

    private static String get(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "USBT-Console");
            c.setRequestProperty("Accept", "application/json");
            if (c.getResponseCode() != 200) return null;
            return readAll(c.getInputStream());
        } catch (Throwable e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String readAll(InputStream in) throws IOException {
        StringBuilder b = new StringBuilder();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) b.append(new String(buf, 0, n, "UTF-8"));
        in.close();
        return b.toString();
    }

    public static Info parse(String json) {
        if (json == null) return null;
        try {
            JSONObject o = new JSONObject(json.trim());
            Info i = new Info();
            i.code = o.optInt("versionCode", 0);
            i.name = o.optString("versionName", "");
            i.url = o.optString("url", "");
            i.notes = o.optString("notes", "");
            i.size = o.optLong("size", 0);
            if (i.code <= 0 || i.url.length() == 0) return null;
            return i;
        } catch (Throwable e) {
            return null;
        }
    }

    /** 下载到 外部私有目录/ota/，文件名带版本号；返回下载好的文件 */
    public static File download(Context c, Info info, OnProgress p) throws IOException {
        File dir = dir(c);
        File tmp = new File(dir, "download.tmp");
        File dst = new File(dir, "USBT-Console-" + info.name + ".apk");
        HttpURLConnection conn = null;
        FileOutputStream out = null;
        try {
            conn = (HttpURLConnection) new URL(info.url).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(15000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "USBT-Console");
            int code = conn.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            long total = conn.getContentLength();
            InputStream in = conn.getInputStream();
            out = new FileOutputStream(tmp);
            byte[] buf = new byte[8192];
            long got = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                got += n;
                if (p != null && total > 0) p.on((int) Math.min(1000, got * 1000 / total));
            }
            in.close();
            out.flush();
            out.close();
            out = null;
            if (got < 1024) throw new IOException("下载到的文件太小");
            if (dst.exists() && !dst.delete()) throw new IOException("旧文件删不掉");
            if (!tmp.renameTo(dst)) throw new IOException("文件改名失败");
            return dst;
        } finally {
            if (out != null) try { out.close(); } catch (Throwable ignore) { }
            if (conn != null) conn.disconnect();
        }
    }

    public static File dir(Context c) {
        File d = new File(c.getExternalFilesDir(null), "ota");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** 校验下载到的安装包：包名要对、版本号要对，免得装上一个坏文件 */
    public static boolean verify(Context c, File apk, Info info) {
        try {
            PackageInfo pi = c.getPackageManager()
                    .getPackageArchiveInfo(apk.getAbsolutePath(), 0);
            if (pi == null) return false;
            if (!c.getPackageName().equals(pi.packageName)) return false;
            if (pi.versionCode < info.code) return false;
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    /** 交给系统安装：必须用 content:// 给权限，file:// 从 7.0 起会被拒 */
    public static void install(Activity act, File apk) {
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(ApkProvider.uriFor(apk.getName()),
                "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        act.startActivity(i);
    }

    /** 8.0 起要先允许「安装未知来源应用」 */
    public static boolean canInstall(Activity act) {
        if (Build.VERSION.SDK_INT < 26) return true;
        try {
            return act.getPackageManager().canRequestPackageInstalls();
        } catch (Throwable e) {
            return true;
        }
    }

    public static void askInstallPermission(Activity act) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES);
            i.setData(Uri.parse("package:" + act.getPackageName()));
            act.startActivity(i);
        } catch (Throwable ignore) {
        }
    }
}
