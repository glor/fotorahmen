package me.glor.fotorahmen;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * Self-update from GitHub Pages: version.json {versionCode, versionName, apk, sha256}.
 * Installs silently via root (pm install -r); falls back to the system installer.
 */
final class Updater {
    static String check(Context c) {
        try {
            JSONObject v = new JSONObject(get(Config.UPDATE_URL));
            int code = v.getInt("versionCode");
            if (code <= BuildInfo.versionCode(c)) return "Aktuell (" + BuildInfo.versionName(c) + ")";
            URL apkUrl = new URL(new URL(Config.UPDATE_URL), v.optString("apk", "fotorahmen.apk"));
            File dir = c.getExternalCacheDir() != null ? c.getExternalCacheDir() : c.getCacheDir();
            File apk = new File(dir, "update.apk");
            download(apkUrl, apk);
            String want = v.optString("sha256", "");
            if (!want.isEmpty() && !want.equalsIgnoreCase(sha256(apk))) {
                apk.delete();
                return "Update: Prüfsumme falsch";
            }
            apk.setReadable(true, false);
            if (rootInstall(apk)) return "Update installiert";
            c.startActivity(new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(Uri.fromFile(apk), "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return "Update bereit";
        } catch (Exception e) {
            return "Update-Fehler: " + e.getMessage();
        }
    }

    private static boolean rootInstall(File apk) {
        try {
            // pm runs in the su daemon, so it survives our process being killed during the replace.
            // MY_PACKAGE_REPLACED then restarts the app.
            Process p = Runtime.getRuntime().exec(new String[]{"su", "-c",
                    "cat '" + apk.getPath() + "' > /data/local/tmp/fotorahmen.apk && "
                            + "pm install -r /data/local/tmp/fotorahmen.apk; rm -f /data/local/tmp/fotorahmen.apk"});
            return p.waitFor() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url + "?t=" + System.currentTimeMillis()).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        c.setUseCaches(false);
        try {
            if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
            return Dav.readAll(c.getInputStream());
        } finally {
            c.disconnect();
        }
    }

    private static void download(URL url, File dest) throws Exception {
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(60000);
        try {
            if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
            InputStream in = c.getInputStream();
            OutputStream o = new FileOutputStream(dest);
            byte[] b = new byte[65536];
            int r;
            try {
                while ((r = in.read(b)) > 0) o.write(b, 0, r);
            } finally {
                o.close();
                in.close();
            }
        } finally {
            c.disconnect();
        }
    }

    private static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        InputStream in = new FileInputStream(f);
        byte[] b = new byte[65536];
        int r;
        try {
            while ((r = in.read(b)) > 0) md.update(b, 0, r);
        } finally {
            in.close();
        }
        StringBuilder sb = new StringBuilder();
        for (byte x : md.digest()) sb.append(String.format("%02x", x));
        return sb.toString();
    }
}
