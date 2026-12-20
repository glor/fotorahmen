package me.glor.fotorahmen;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.File;

/**
 * Settings. Credentials are local only; display settings can be overridden
 * remotely via settings.json in the WebDAV folder (remote values win).
 */
public final class Config {
    public static final String UPDATE_URL = "https://glor.github.io/fotorahmen/version.json";

    private final SharedPreferences p;
    private final JSONObject remote;

    public Config(Context c) {
        p = c.getSharedPreferences("cfg", Context.MODE_PRIVATE);
        JSONObject r;
        try {
            r = new JSONObject(p.getString("remote", "{}"));
        } catch (Exception e) {
            r = new JSONObject();
        }
        remote = r;
    }

    public SharedPreferences prefs() { return p; }

    public String url() { return p.getString("url", ""); }
    public String user() { return p.getString("user", ""); }
    public String pass() { return p.getString("pass", ""); }
    public boolean configured() { return !pass().isEmpty() && !url().isEmpty(); }

    private int i(String k, int d) { return remote.optInt(k, p.getInt(k, d)); }
    private boolean b(String k, boolean d) { return remote.optBoolean(k, p.getBoolean(k, d)); }
    private String s(String k, String d) { return remote.optString(k, p.getString(k, d)); }

    /** Seconds each photo is shown. */
    public int intervalSec() { return Math.max(3, i("intervalSec", 20)); }
    /** Minutes between WebDAV polls. */
    public int syncMinutes() { return Math.max(1, i("syncMinutes", 10)); }
    public int transitionMs() { return Math.max(0, i("transitionMs", 1200)); }
    public boolean shuffle() { return b("shuffle", true); }
    public boolean showClock() { return b("showClock", true); }
    /** "fit" (whole photo) or "fill" (crop to screen). */
    public String fit() { return s("fit", "fit"); }
    /** "HH:MM" or empty = no night mode. */
    public String nightStart() { return s("nightStart", "22:30"); }
    public String nightEnd() { return s("nightEnd", "07:00"); }
    /** Daytime screen brightness 1-100 %, or 0 = system setting. */
    public int brightness() { return Math.max(0, Math.min(100, i("brightness", 0))); }
    /** Pre-scaled screen-resolution copies for fast photo switching. */
    public boolean screenCache() { return b("screenCache", true); }
    /** Keep previous and next photo decoded in memory. */
    public boolean preload() { return b("preload", true); }
    public boolean autoUpdate() { return b("autoUpdate", true); }

    public static boolean isRemoteKey(JSONObject remote, String k) { return remote.has(k); }
    public boolean remoteHas(String k) { return remote.has(k); }

    public static File photoDir(Context c) {
        File base = c.getExternalFilesDir(null);
        if (base == null) base = c.getFilesDir();
        File d = new File(base, "photos");
        d.mkdirs();
        return d;
    }

    /** Minutes since midnight for "HH:MM", or -1. */
    public static int minutes(String hhmm) {
        try {
            String[] a = hhmm.trim().split(":");
            return Integer.parseInt(a[0]) * 60 + Integer.parseInt(a[1]);
        } catch (Exception e) {
            return -1;
        }
    }

    public boolean isNight(int nowMin) {
        int s = minutes(nightStart()), e = minutes(nightEnd());
        if (s < 0 || e < 0 || s == e) return false;
        return s < e ? (nowMin >= s && nowMin < e) : (nowMin >= s || nowMin < e);
    }
}
