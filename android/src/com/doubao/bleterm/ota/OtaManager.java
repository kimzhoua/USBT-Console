package com.doubao.bleterm.ota;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Base64;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 应用内在线更新（照防火墙翻译那套做的）：
 * 清单是单文件自包含签名 {"payload":"...","sig":"<RSA-SHA256>"}，验签不过不认；
 * 安装包下完再核 sha256，对不上直接删掉不装；
 * 下载多源轮询（GitHub API → raw → jsDelivr 及其备用节点 → 国内镜像），一个源挂了换下一个。
 */
public class OtaManager {

    private static final String MANIFEST_URL =
            "https://cdn.jsdelivr.net/gh/kimzhoua/USBT-Console@main/dist/update.json";

    private static final String MANIFEST_PUBKEY =
            "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA5m3l00ljb2iHDhEJH2v520K4KmsbllUEYPpoC2v0yfmnnGK5F3Y2E+FfvG0Lxoz7QOmOauM4HGXzS6jmJp7dcuacqGUhJSQarzjjnDhTPG+dDP32fa/f2BRo3LFwLujj0gSSFzU941y5gyVtOi36NitFCONyb52gP8xfhskvCPEJdC0hQZPmRIXSMjmW3pMoYYdZLV8IPAYqNnlsaM0ShOdP852wZtURA3mhWkvELIpAlj4uCTxatmIzdfessGcyU7xyplsLHp+RkbrAHjM5RJ84JdJLRUc2sgqfiLuj5tBsDAvP7+0uxSkMasMydO10dXOSR73Sgv29inqISBNiFQIDAQAB";

    public static final String APP_LABEL = "USBT-Console";

    public static final class Info {
        public int code;
        public String name = "";
        public String apkUrl = "";
        public String notes = "";
        public String sha256 = "";
    }

    /** 回调都在主线程 */
    public interface Listener {
        void onNewVersion(Info info);

        void onUpToDate(String current);

        void onFail(String why);

        void onProgress(int pct, long done, long total);

        /** ok=true 时已经调起安装器 */
        void onDone(boolean ok, String why);
    }

    private final Activity activity;
    private final Handler ui = new Handler(Looper.getMainLooper());

    public OtaManager(Activity a) {
        this.activity = a;
    }

    // 下载状态挂在静态上：切页面、重进 App 也能把进度接回来
    private static volatile boolean downloading;
    private static volatile boolean cancelRequested;
    private static volatile int dlPct;
    private static volatile long dlDone;
    private static volatile long dlTotal;
    private static volatile String dlVersionName = "";
    private static volatile File dlFile;
    private static volatile String dlSha256 = "";
    private static volatile HttpURLConnection dlConn;

    public static boolean isDownloading() {
        return downloading;
    }

    public static int progressPercent() {
        return dlPct;
    }

    public static String downloadingVersion() {
        return dlVersionName;
    }

    public void cancel() {
        cancelRequested = true;
        try {
            if (dlConn != null) dlConn.disconnect();
        } catch (Throwable ignore) {
        }
    }

    // ==================== 检查更新 ====================

    public void checkUpdate(final boolean manual, final Listener l) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String[] err = {"网络异常"};
                String payload = null;
                for (String candidate : candidates(MANIFEST_URL)) {
                    boolean viaApi = candidate.startsWith("https://api.github.com/");
                    String wrapper = httpGet(candidate,
                            viaApi ? "application/vnd.github.raw,*/*" : "application/json,*/*");
                    if (wrapper == null) {
                        err[0] = lastHttp != null ? lastHttp : "网络异常";
                        continue;
                    }
                    if (!wrapper.contains("payload")) {
                        err[0] = "清单格式异常";
                        continue;
                    }
                    String body;
                    String sig;
                    try {
                        JSONObject w = new JSONObject(wrapper);
                        body = w.optString("payload", "");
                        sig = w.optString("sig", "");
                    } catch (Exception e) {
                        continue;
                    }
                    if (body.length() == 0) {
                        err[0] = "清单为空";
                        continue;
                    }
                    if (!verify(body, sig)) {
                        err[0] = "清单签名校验未通过";
                        continue;
                    }
                    payload = body;
                    break;
                }
                if (payload == null) {
                    final String why = err[0];
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            if (l != null && manual) l.onFail(why);
                        }
                    });
                    return;
                }
                final Info info = new Info();
                try {
                    JSONObject o = new JSONObject(payload);
                    info.code = o.optInt("versionCode", 0);
                    info.name = o.optString("versionName", "");
                    info.apkUrl = o.optString("apkUrl", "");
                    info.notes = o.optString("notes", "");
                    info.sha256 = o.optString("sha256", "");
                } catch (Exception e) {
                    return;
                }
                final int cur = installedVersionCode();
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (info.code > cur && info.apkUrl.length() > 0) {
                            if (l != null) l.onNewVersion(info);
                        } else if (l != null && manual) {
                            l.onUpToDate(installedVersionName());
                        }
                    }
                });
            }
        }).start();
    }

    // ==================== 下载 ====================

    public void download(final String apkUrl, final String versionName,
                         final String sha256, final Listener l) {
        if (downloading) {
            ui.post(new Runnable() {
                @Override
                public void run() {
                    if (l != null) l.onDone(false, "已有下载在进行中");
                }
            });
            return;
        }
        downloading = true;
        cancelRequested = false;
        dlPct = 0;
        dlDone = 0;
        dlTotal = 0;
        dlVersionName = versionName;
        dlSha256 = sha256 == null ? "" : sha256;

        final List<String> sources = buildSources(apkUrl);

        final File dir = updateDir();
        dlFile = new File(dir, APP_LABEL + "-v" + versionName + ".apk");

        new Thread(new Runnable() {
            @Override
            public void run() {
                String lastErr = "网络异常";
                List<String> fails = new ArrayList<String>();
                String okHost = null;
                for (String src : sources) {
                    if (cancelRequested) break;
                    try {
                        if (fetchToFile(src)) {
                            lastErr = null;
                            okHost = hostOf(src);
                            break;
                        }
                    } catch (Throwable t) {
                        String why = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                        fails.add(hostOf(src) + " " + why);
                        lastErr = why;
                    }
                    dlPct = 0;
                    dlDone = 0;
                    postProgress(l);
                }
                if (lastErr != null && !fails.isEmpty()) {
                    StringBuilder sb = new StringBuilder();
                    int n = Math.min(fails.size(), 3);
                    for (int i = 0; i < n; i++) {
                        if (i > 0) sb.append("；");
                        sb.append(fails.get(i));
                    }
                    if (fails.size() > n) sb.append("；其余 ").append(fails.size() - n).append(" 个源也失败");
                    lastErr = sb.toString();
                }

                if (cancelRequested) {
                    if (dlFile != null && dlFile.exists()) dlFile.delete();
                    recordDownload(versionName, 0, "已取消");
                    downloading = false;
                    final String why = "已取消下载";
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            if (l != null) l.onDone(false, why);
                        }
                    });
                    return;
                }
                if (lastErr != null) {
                    recordDownload(versionName, 0, "失败：" + lastErr);
                    downloading = false;
                    final String why = lastErr;
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            if (l != null) l.onDone(false, "下载失败：" + why);
                        }
                    });
                    return;
                }

                final boolean ok = sha256OfFile(dlFile).equalsIgnoreCase(dlSha256);
                final String host = okHost;
                final long size = dlFile != null ? dlFile.length() : 0;
                recordDownload(versionName, size, ok ? ("已校验（源 " + (host == null ? "未知" : host) + "）") : "校验失败");
                downloading = false;
                if (!ok) {
                    if (dlFile != null && dlFile.exists()) dlFile.delete();
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            if (l != null) l.onDone(false, "安装包校验失败，已删除，重新下一遍");
                        }
                    });
                    return;
                }
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!canInstall()) {
                            if (l != null) l.onDone(false, "需要先允许本应用安装未知来源的应用");
                            return;
                        }
                        boolean started = install(dlFile);
                        if (l != null) {
                            l.onDone(started, started ? "已调起安装器（源 " + (host == null ? "未知" : host) + "）"
                                    : "打不开系统安装器");
                        }
                    }
                });
            }
        }).start();
    }

    private void postProgress(final Listener l) {
        if (l == null) return;
        final int pct = dlPct;
        final long done = dlDone;
        final long total = dlTotal;
        ui.post(new Runnable() {
            @Override
            public void run() {
                l.onProgress(pct, done, total);
            }
        });
    }

    /** 多源顺序：GitHub API → raw（带时间戳破缓存）→ jsDelivr 主站/备用节点 → 国内镜像 → 原地址 */
    private List<String> buildSources(String apkUrl) {
        List<String> sources = new ArrayList<String>();
        String ts = String.valueOf(System.currentTimeMillis());
        String raw = toRawUrl(apkUrl);
        String jsd = toJsDelivr(apkUrl);

        String api = toApiUrl(jsd);
        if (api != null) sources.add(api);

        String latest = raw == null ? null : raw.replaceAll("app-[^/]*[.]apk$", "app-latest.apk");
        if (latest != null) {
            sources.add(withTs(toJsDelivr(latest), ts));   // 新版文件 CDN 可能还没回源，先试 latest 镜像
        }
        if (jsd != null) {
            sources.add(withTs(jsd, ts));
            for (String host : new String[]{"fastly.jsdelivr.net", "gcore.jsdelivr.net",
                    "testingcf.jsdelivr.net"}) {
                sources.add(withTs(jsd.replace("cdn.jsdelivr.net", host), ts));
            }
        }
        if (raw != null) {
            String rawTs = withTs(raw, ts);
            sources.add(rawTs);
            for (String mirror : new String[]{"https://ghproxy.net/", "https://gh-proxy.com/",
                    "https://ghfast.top/", "https://mirror.ghproxy.com/", "https://ghp.ci/"}) {
                sources.add(mirror + rawTs);
            }
        }
        sources.add(withTs(apkUrl, ts));
        sources.add(apkUrl);
        return sources;
    }

    private boolean fetchToFile(String src) throws Exception {
        FileOutputStream fos = null;
        InputStream in = null;
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(src).openConnection();
            dlConn = c;
            c.setConnectTimeout(6000);
            c.setReadTimeout(15000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) USBT-Console");
            c.setRequestProperty("Accept",
                    src.startsWith("https://api.github.com/")
                            ? "application/vnd.github.raw" : "*/*");
            c.setRequestProperty("Accept-Encoding", "identity");
            int code = c.getResponseCode();
            if (code != 200) throw new java.io.IOException("HTTP " + code);

            dlTotal = c.getContentLength();
            in = c.getInputStream();
            fos = new FileOutputStream(dlFile, false);
            byte[] buf = new byte[8192];
            long done = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                if (cancelRequested) break;
                fos.write(buf, 0, n);
                done += n;
                dlDone = done;
                if (dlTotal > 0) {
                    int p = (int) (done * 100 / dlTotal);
                    if (p != dlPct) {
                        dlPct = p;
                        postProgress(null);
                    }
                }
            }
            fos.close();
            fos = null;
            in.close();
            in = null;
            c.disconnect();
            dlConn = null;
            if (cancelRequested) return false;
            if (dlTotal > 0 && done < dlTotal) throw new java.io.IOException("下载不完整");
            return dlFile.length() > 0;
        } finally {
            try {
                if (fos != null) fos.close();
            } catch (Exception ignore) {
            }
            try {
                if (in != null) in.close();
            } catch (Exception ignore) {
            }
            try {
                if (dlConn != null) dlConn.disconnect();
            } catch (Exception ignore) {
            }
            dlConn = null;
        }
    }

    // ==================== 下载记录 ====================

    public File updateDir() {
        File d = new File(activity.getFilesDir(), "update");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public void recordDownload(String version, long size, String status) {
        try {
            FileWriter w = new FileWriter(new File(updateDir(), "history.txt"), true);
            String t = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date());
            w.write(t + "\t" + version + "\t" + size + "\t" + status + "\n");
            w.close();
        } catch (Exception ignore) {
        }
    }

    public List<String[]> readRecords() {
        List<String[]> list = new ArrayList<String[]>();
        File f = new File(updateDir(), "history.txt");
        if (!f.exists()) return list;
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(
                    new FileInputStream(f), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.split("\t");
                if (p.length >= 4) list.add(p);
            }
            r.close();
        } catch (Exception ignore) {
        }
        Collections.reverse(list);
        return list;
    }

    public void rewriteRecords(List<String[]> keep) {
        try {
            FileWriter w = new FileWriter(new File(updateDir(), "history.txt"), false);
            for (int i = keep.size() - 1; i >= 0; i--) {
                String[] p = keep.get(i);
                w.write(p[0] + "\t" + p[1] + "\t" + p[2] + "\t" + p[3] + "\n");
            }
            w.close();
        } catch (Exception ignore) {
        }
    }

    public File apkOfVersion(String version) {
        return new File(updateDir(), APP_LABEL + "-v" + version + ".apk");
    }

    public void clearAll() {
        File[] fs = updateDir().listFiles();
        if (fs != null) for (File f : fs) f.delete();
    }

    public long apkBytes() {
        long sum = 0;
        File[] fs = updateDir().listFiles();
        if (fs != null) {
            for (File f : fs) {
                if (f.getName().endsWith(".apk")) sum += f.length();
            }
        }
        return sum;
    }

    public int apkCount() {
        int n = 0;
        File[] fs = updateDir().listFiles();
        if (fs != null) {
            for (File f : fs) if (f.getName().endsWith(".apk")) n++;
        }
        return n;
    }

    // ==================== 安装 ====================

    public boolean canInstall() {
        if (Build.VERSION.SDK_INT < 26) return true;
        try {
            return activity.getPackageManager().canRequestPackageInstalls();
        } catch (Throwable e) {
            return true;
        }
    }

    public void askInstallPermission() {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName())));
        } catch (Throwable ignore) {
        }
    }

    public boolean install(File apk) {
        try {
            Intent it = new Intent(Intent.ACTION_VIEW);
            it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            it.setDataAndType(ApkProvider.uriFor(apk.getName()),
                    "application/vnd.android.package-archive");
            activity.startActivity(it);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    public int installedVersionCode() {
        try {
            PackageInfo pi = activity.getPackageManager().getPackageInfo(
                    activity.getPackageName(), 0);
            return pi.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    public String installedVersionName() {
        try {
            PackageInfo pi = activity.getPackageManager().getPackageInfo(
                    activity.getPackageName(), 0);
            return pi.versionName == null ? "" : pi.versionName;
        } catch (Exception e) {
            return "";
        }
    }

    // ==================== 工具 ====================

    public static String sha256OfFile(File f) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            FileInputStream in = new FileInputStream(f);
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) != -1) md.update(buf, 0, len);
            in.close();
            byte[] d = md.digest();
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private boolean verify(String body, String sigBase64) {
        if (sigBase64 == null || sigBase64.trim().length() == 0) return false;
        try {
            byte[] der = Base64.decode(MANIFEST_PUBKEY, Base64.DEFAULT);
            PublicKey pub = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
            Signature sig = Signature.getInstance("SHA256withRSA");
            sig.initVerify(pub);
            sig.update(body.getBytes("UTF-8"));
            return sig.verify(Base64.decode(sigBase64.trim(), Base64.DEFAULT));
        } catch (Exception e) {
            return false;
        }
    }

    private static volatile String lastHttp;

    private static String httpGet(String address, String accept) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(address);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(18000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) USBT-Console");
            conn.setRequestProperty("Accept", accept);
            conn.setRequestProperty("Accept-Encoding", "identity");
            int code = conn.getResponseCode();
            if (code != 200) {
                lastHttp = "HTTP " + code;
                return null;
            }
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) sb.append(line).append('\n');
            reader.close();
            return sb.toString();
        } catch (Exception e) {
            lastHttp = "连接失败（" + e.getClass().getSimpleName() + "）";
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String hostOf(String url) {
        try {
            return new URL(url).getHost();
        } catch (Exception e) {
            return "源";
        }
    }

    /** 取源顺序：API → raw+时间戳 → jsDelivr+时间戳 → 其余条目 */
    private static String[] candidates(String url) {
        String ts = String.valueOf(System.currentTimeMillis());
        String api = toApiUrl(url);
        String raw = toRawUrl(url);
        String busted = withTs(url, ts);
        String fastly = url.replace("cdn.jsdelivr.net", "fastly.jsdelivr.net");
        String gcore = url.replace("cdn.jsdelivr.net", "gcore.jsdelivr.net");
        boolean jsd = url.contains("cdn.jsdelivr.net");
        if (api != null && raw != null) {
            return new String[]{api, withTs(raw, ts), busted, url};
        }
        if (api != null) return new String[]{api, busted, url};
        if (raw != null) return new String[]{withTs(raw, ts), busted, url};
        if (jsd) {
            return new String[]{withTs(fastly, ts), withTs(gcore, ts), busted, url};
        }
        return new String[]{busted, url};
    }

    private static String toJsDelivr(String url) {
        String marker = "raw.githubusercontent.com/";
        int i = url.indexOf(marker);
        if (i < 0) return null;
        String rest = url.substring(i + marker.length());
        int s1 = rest.indexOf('/');
        if (s1 < 0) return null;
        int s2 = rest.indexOf('/', s1 + 1);
        if (s2 < 0) return null;
        String userRepo = rest.substring(0, s1) + "/" + rest.substring(s1 + 1, s2);
        String branchAndPath = rest.substring(s2 + 1);
        int q = branchAndPath.indexOf('?');
        if (q >= 0) branchAndPath = branchAndPath.substring(0, q);
        return "https://cdn.jsdelivr.net/gh/" + userRepo + "@main/" + branchAndPath;
    }

    private static String withTs(String url, String ts) {
        return url + (url.contains("?") ? "&" : "?") + "_=" + ts;
    }

    private static String toApiUrl(String url) {
        if (url == null) return null;
        String marker = "cdn.jsdelivr.net/gh/";
        int i = url.indexOf(marker);
        if (i < 0) return null;
        String rest = url.substring(i + marker.length());
        int at = rest.indexOf('@');
        if (at < 0) return null;
        String userRepo = rest.substring(0, at);
        String branchAndPath = rest.substring(at + 1);
        int slash = branchAndPath.indexOf('/');
        if (slash < 0) return null;
        String branch = branchAndPath.substring(0, slash);
        String path = branchAndPath.substring(slash + 1);
        int q = path.indexOf('?');
        if (q >= 0) path = path.substring(0, q);
        return "https://api.github.com/repos/" + userRepo + "/contents/" + path + "?ref=" + branch;
    }

    private static String toRawUrl(String url) {
        if (url == null) return null;
        if (url.startsWith("https://raw.githubusercontent.com/")) {
            int q = url.indexOf('?');
            return q >= 0 ? url.substring(0, q) : url;
        }
        String marker = "cdn.jsdelivr.net/gh/";
        int i = url.indexOf(marker);
        if (i < 0) return null;
        String rest = url.substring(i + marker.length());
        int at = rest.indexOf('@');
        int slash = rest.indexOf('/', at < 0 ? 0 : at);
        if (at < 0 || slash < 0) return null;
        String userRepo = rest.substring(0, at);
        String branch = rest.substring(at + 1, slash);
        String path = rest.substring(slash + 1);
        int q = path.indexOf('?');
        if (q >= 0) path = path.substring(0, q);
        return "https://raw.githubusercontent.com/" + userRepo + "/" + branch + "/" + path;
    }
}
