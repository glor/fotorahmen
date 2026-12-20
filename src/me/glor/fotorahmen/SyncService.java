package me.glor.fotorahmen;

import android.app.AlarmManager;
import android.app.IntentService;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.PowerManager;
import android.os.StatFs;
import android.os.SystemClock;

import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Polls the WebDAV folder, mirrors photos, reads settings.json, writes status.json, checks updates. */
public class SyncService extends IntentService {
    public static final String ACTION_CHANGED = "me.glor.fotorahmen.CHANGED";
    public static final String EXTRA_UPDATE_NOW = "updateNow";

    public SyncService() {
        super("sync");
    }

    public static void start(Context c, boolean forceUpdateCheck) {
        c.startService(new Intent(c, SyncService.class).putExtra(EXTRA_UPDATE_NOW, forceUpdateCheck));
    }

    /** Schedules the next poll; uses a wakeup alarm so it also runs with the screen off. */
    public static void schedule(Context c) {
        Config cfg = new Config(c);
        AlarmManager am = (AlarmManager) c.getSystemService(ALARM_SERVICE);
        PendingIntent pi = PendingIntent.getBroadcast(c, 1,
                new Intent(c, AlarmReceiver.class).setAction("sync"), PendingIntent.FLAG_UPDATE_CURRENT);
        am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + cfg.syncMinutes() * 60000L, pi);
    }

    public static boolean isImage(String n) {
        String l = n.toLowerCase(Locale.ROOT);
        return !l.startsWith(".") && (l.endsWith(".jpg") || l.endsWith(".jpeg") || l.endsWith(".png")
                || l.endsWith(".webp") || l.endsWith(".gif"));
    }

    /** Local file name for a remote one (keeps the extension, avoids odd characters). */
    static String localName(String n) {
        return n.replaceAll("[^\\p{L}\\p{N}._ -]", "_");
    }

    @Override
    protected void onHandleIntent(Intent intent) {
        PowerManager.WakeLock wl = ((PowerManager) getSystemService(POWER_SERVICE))
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fotorahmen:sync");
        wl.acquire(10 * 60000L);
        Config cfg = new Config(this);
        SharedPreferences p = cfg.prefs();
        String error = "";
        int added = 0, removed = 0;
        try {
            if (!cfg.configured()) throw new Exception("Nicht eingerichtet");
            Dav dav = new Dav(cfg.url(), cfg.user(), cfg.pass());

            // remote settings first, so a changed syncMinutes takes effect right away
            try {
                String s = dav.getText("settings.json");
                String norm = s == null ? "{}" : new JSONObject(s).toString();
                if (!norm.equals(p.getString("remote", "{}"))) {
                    p.edit().putString("remote", norm).apply();
                    added = -1; // force UI refresh
                }
            } catch (org.json.JSONException je) {
                error = "settings.json ungültig: " + je.getMessage();
            }

            List<Dav.Entry> entries = dav.list();
            File dir = Config.photoDir(this);
            SharedPreferences idx = getSharedPreferences("etags", MODE_PRIVATE);
            SharedPreferences.Editor ed = idx.edit();
            Set<String> keep = new HashSet<>();
            for (Dav.Entry e : entries) {
                if (!isImage(e.name)) continue;
                String ln = localName(e.name);
                keep.add(ln);
                File f = new File(dir, ln);
                if (f.exists() && e.etag.equals(idx.getString(ln, null))) continue;
                if (getFreeMb(dir) < 200) throw new Exception("Speicher fast voll");
                dav.download(e.name, f);
                ed.putString(ln, e.etag).apply();
                added = Math.max(added, 0) + 1;
            }
            File[] local = dir.listFiles();
            if (local != null) for (File f : local) {
                if (!keep.contains(f.getName())) {
                    f.delete();
                    ed.remove(f.getName());
                    removed++;
                }
            }
            ed.apply();
            ScreenCache.prune(this, dir);
            if (cfg.screenCache()) for (String ln : keep) ScreenCache.ensure(this, new File(dir, ln));
            p.edit().putLong("lastSync", System.currentTimeMillis()).putString("lastError", error).apply();

            writeStatus(dav, cfg, keep.size(), error);
        } catch (Exception e) {
            error = e.getMessage() == null ? e.toString() : e.getMessage();
            p.edit().putString("lastError", error).apply();
        }
        if (added != 0 || removed != 0) sendBroadcast(new Intent(ACTION_CHANGED).setPackage(getPackageName()));
        else sendBroadcast(new Intent(ACTION_CHANGED).setPackage(getPackageName()).putExtra("statusOnly", true));

        boolean force = intent != null && intent.getBooleanExtra(EXTRA_UPDATE_NOW, false);
        long lastCheck = p.getLong("lastUpdateCheck", 0);
        if (force || (cfg.autoUpdate() && System.currentTimeMillis() - lastCheck > 3600000L)) {
            p.edit().putLong("lastUpdateCheck", System.currentTimeMillis()).apply();
            Updater.check(this);
        }
        schedule(this);
        wl.release();
    }

    private void writeStatus(Dav dav, Config cfg, int photos, String error) {
        try {
            JSONObject s = new JSONObject();
            s.put("updated", new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.ROOT).format(new Date()));
            s.put("version", BuildInfo.versionName(this));
            s.put("versionCode", BuildInfo.versionCode(this));
            s.put("photos", photos);
            s.put("syncMinutes", cfg.syncMinutes());
            s.put("intervalSec", cfg.intervalSec());
            s.put("night", cfg.nightStart() + "-" + cfg.nightEnd());
            s.put("freeMb", getFreeMb(Config.photoDir(this)));
            s.put("uptimeH", SystemClock.elapsedRealtime() / 3600000L);
            Intent bat = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (bat != null) {
                s.put("battery", bat.getIntExtra(BatteryManager.EXTRA_LEVEL, -1));
                s.put("charging", bat.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0);
            }
            if (!error.isEmpty()) s.put("error", error);
            dav.putText("status.json", s.toString(2));
        } catch (Exception ignored) {
        }
    }

    static long getFreeMb(File dir) {
        StatFs st = new StatFs(dir.getPath());
        return st.getAvailableBytes() / (1024 * 1024);
    }
}
