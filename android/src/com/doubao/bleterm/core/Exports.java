package com.doubao.bleterm.core;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.OutputStream;

/**
 * 日志导出：默认落成「下载/USBT Console/xxx.txt」，
 * 返回的 content:// 地址可以直接当文件分享出去，收到的人拿到的是 .txt 而不是一段聊天文本。
 */
public class Exports {

    /** 把日志标题收拾成合法的 txt 文件名 */
    public static String safeName(String title) {
        String s = title == null ? "" : title.trim();
        s = s.replaceAll("[\\\\/:*?\"<>|\\s]+", "_");
        while (s.startsWith("_")) s = s.substring(1);
        while (s.endsWith("_")) s = s.substring(0, s.length() - 1);
        if (s.length() == 0) s = "log";
        if (s.length() > 60) s = s.substring(0, 60);
        return s.toLowerCase().endsWith(".txt") ? s : s + ".txt";
    }

    /** 文件名里显示给用户看的相对位置 */
    public static String where(String fileName) {
        return "下载/USBT Console/" + fileName;
    }

    /**
     * 写进系统下载目录（Android 10 及以上走 MediaStore，不需要存储权限），
     * 返回 content:// 地址；系统太老或写入失败返回 null，调用方退回分享文本。
     */
    public static Uri saveTxt(Context c, String fileName, String text) {
        if (c == null || text == null) return null;
        if (Build.VERSION.SDK_INT < 29) return null;
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
            v.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/USBT Console");
            Uri uri = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) return null;
            OutputStream os = c.getContentResolver().openOutputStream(uri);
            if (os == null) return null;
            os.write(text.getBytes("UTF-8"));
            os.flush();
            os.close();
            return uri;
        } catch (Throwable e) {
            return null;
        }
    }
}
