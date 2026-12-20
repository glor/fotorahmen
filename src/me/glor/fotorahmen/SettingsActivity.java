package me.glor.fotorahmen;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.AsyncTask;
import android.os.Bundle;
import android.text.InputType;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** Local setup: WebDAV access plus defaults (values from settings.json win and are shown locked). */
public class SettingsActivity extends Activity {
    private Config cfg;
    private LinearLayout col;
    private TextView info;
    private EditText brightness, url, user, pass, interval, sync, transition, nightStart, nightEnd;
    private Switch shuffle, clock, fill, autoUpdate, screenCache, preload;

    private final BroadcastReceiver changed = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            cfg = new Config(SettingsActivity.this);
            updateInfo();
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        cfg = new Config(this);
        getWindow().setStatusBarColor(0xFF15171E);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF15171E);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(28);
        col.setPadding(pad, pad, pad, pad);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setGravity(Gravity.CENTER_HORIZONTAL);
        wrap.addView(col, new LinearLayout.LayoutParams(Math.min(dp(640), getResources().getDisplayMetrics().widthPixels), -2));
        sv.addView(wrap);
        setContentView(sv);

        TextView title = new TextView(this);
        title.setText("Fotorahmen");
        title.setTextSize(30);
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        title.setTextColor(0xFFFFFFFF);
        col.addView(title);
        info = new TextView(this);
        info.setTextColor(0xFF9AA0B4);
        info.setPadding(0, dp(4), 0, dp(8));
        col.addView(info);

        SharedPreferences p = cfg.prefs();
        header("WebDAV-Zugang");
        url = field("Ordner-URL", cfg.url(), InputType.TYPE_TEXT_VARIATION_URI, null);
        user = field("Benutzer", cfg.user(), InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, null);
        pass = field("Passwort", cfg.pass(), InputType.TYPE_TEXT_VARIATION_PASSWORD, null);
        Switch show = toggle("Passwort anzeigen", false, null);
        show.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                int sel = pass.getSelectionEnd();
                pass.setInputType(InputType.TYPE_CLASS_TEXT | (on
                        ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD : InputType.TYPE_TEXT_VARIATION_PASSWORD));
                pass.setTypeface(Typeface.DEFAULT);
                pass.setSelection(Math.max(0, sel));
            }
        });

        header("Anzeige");
        interval = field("Sekunden pro Foto", "" + cfg.intervalSec(), InputType.TYPE_CLASS_NUMBER, "intervalSec");
        transition = field("Überblendung (ms)", "" + cfg.transitionMs(), InputType.TYPE_CLASS_NUMBER, "transitionMs");
        brightness = field("Helligkeit in % (0 = System)", "" + cfg.brightness(), InputType.TYPE_CLASS_NUMBER, "brightness");
        shuffle = toggle("Zufällige Reihenfolge", cfg.shuffle(), "shuffle");
        clock = toggle("Uhr anzeigen", cfg.showClock(), "showClock");
        fill = toggle("Bildschirm füllen (zuschneiden)", "fill".equals(cfg.fit()), "fit");

        header("Nachtruhe (leer = aus)");
        nightStart = field("Bildschirm aus ab (HH:MM)", cfg.nightStart(), InputType.TYPE_CLASS_DATETIME, "nightStart");
        nightEnd = field("Wieder an um (HH:MM)", cfg.nightEnd(), InputType.TYPE_CLASS_DATETIME, "nightEnd");

        header("Abgleich & Updates");
        sync = field("Neue Fotos suchen alle … Minuten", "" + cfg.syncMinutes(), InputType.TYPE_CLASS_NUMBER, "syncMinutes");
        autoUpdate = toggle("Automatische Updates", cfg.autoUpdate(), "autoUpdate");

        header("Leistung");
        screenCache = toggle("Bildschirm-Vorschauen (schneller Bildwechsel)", cfg.screenCache(), "screenCache");
        preload = toggle("Vorheriges und nächstes Foto vorladen", cfg.preload(), "preload");
        TextView perfHint = new TextView(this);
        perfHint.setTextColor(0xFF6E7488);
        perfHint.setTextSize(13);
        perfHint.setText("Volle Auflösung wird beim Zoomen nachgeladen.");
        col.addView(perfHint);
        Button clearCache = button("Vorschau-Cache leeren", false, new View.OnClickListener() {
            public void onClick(View v) {
                ScreenCache.clear(SettingsActivity.this);
                info.setText("Vorschau-Cache geleert – wird beim nächsten Abgleich neu erstellt");
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, dp(44));
        clp.topMargin = dp(10);
        clearCache.setLayoutParams(clp);
        clearCache.setPadding(dp(20), 0, dp(20), 0);
        col.addView(clearCache);

        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, dp(24), 0, 0);
        row.addView(button("Speichern", true, new View.OnClickListener() {
            public void onClick(View v) {
                save();
                SyncService.start(SettingsActivity.this, false);
                finish();
            }
        }));
        row.addView(button("Jetzt abgleichen", false, new View.OnClickListener() {
            public void onClick(View v) {
                save();
                info.setText("Abgleich läuft …");
                SyncService.start(SettingsActivity.this, false);
            }
        }));
        row.addView(button("Update suchen", false, new View.OnClickListener() {
            public void onClick(View v) {
                info.setText("Suche Update …");
                new AsyncTask<Void, Void, String>() {
                    protected String doInBackground(Void... a) { return Updater.check(SettingsActivity.this); }
                    protected void onPostExecute(String r) { info.setText(r); }
                }.execute();
            }
        }));
        col.addView(row);

        TextView hint = new TextView(this);
        hint.setTextColor(0xFF6E7488);
        hint.setTextSize(13);
        hint.setPadding(0, dp(20), 0, 0);
        hint.setText("Gesperrte Felder werden über settings.json im WebDAV-Ordner gesteuert. "
                + "Der Rahmen schreibt seinen Zustand nach status.json.");
        col.addView(hint);
        updateInfo();
    }

    @Override
    protected void onResume() {
        super.onResume();
        registerReceiver(changed, new IntentFilter(SyncService.ACTION_CHANGED));
    }

    @Override
    protected void onPause() {
        super.onPause();
        unregisterReceiver(changed);
    }

    private void updateInfo() {
        long last = cfg.prefs().getLong("lastSync", 0);
        String err = cfg.prefs().getString("lastError", "");
        String[] n = Config.photoDir(this).list();
        info.setText("Version " + BuildInfo.versionName(this) + "  ·  " + (n == null ? 0 : n.length) + " Fotos"
                + (last > 0 ? "  ·  letzter Abgleich " + DateFormat.format("dd.MM. HH:mm", last) : "")
                + (err.isEmpty() ? "" : "\n⚠ " + err));
    }

    private void save() {
        SharedPreferences.Editor e = cfg.prefs().edit();
        e.putString("url", url.getText().toString().trim());
        e.putString("user", user.getText().toString().trim());
        e.putString("pass", pass.getText().toString());
        e.putInt("intervalSec", num(interval, 20));
        e.putInt("transitionMs", num(transition, 1200));
        e.putInt("syncMinutes", num(sync, 10));
        e.putString("nightStart", nightStart.getText().toString().trim());
        e.putString("nightEnd", nightEnd.getText().toString().trim());
        e.putBoolean("shuffle", shuffle.isChecked());
        e.putBoolean("showClock", clock.isChecked());
        e.putString("fit", fill.isChecked() ? "fill" : "fit");
        e.putBoolean("autoUpdate", autoUpdate.isChecked());
        e.putInt("brightness", Math.max(0, Math.min(100, num(brightness, 0))));
        e.putBoolean("screenCache", screenCache.isChecked());
        e.putBoolean("preload", preload.isChecked());
        e.apply();
    }

    private static int num(EditText t, int d) {
        try {
            return Integer.parseInt(t.getText().toString().trim());
        } catch (Exception e) {
            return d;
        }
    }

    private int dp(float v) { return Ui.dp(this, v); }

    private void header(String s) {
        TextView t = new TextView(this);
        t.setText(s.toUpperCase());
        t.setTextSize(12);
        t.setLetterSpacing(0.1f);
        t.setTextColor(0xFF7FB3D5);
        t.setPadding(0, dp(24), 0, dp(6));
        col.addView(t);
    }

    private EditText field(String label, String value, int type, String remoteKey) {
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(0xFFC8CCD8);
        l.setTextSize(14);
        l.setPadding(0, dp(8), 0, 0);
        col.addView(l);
        EditText e = new EditText(this);
        e.setText(value);
        e.setSingleLine(true);
        int cls = (type & InputType.TYPE_MASK_CLASS) == 0 ? InputType.TYPE_CLASS_TEXT : 0;
        e.setInputType(cls | type);
        e.setTextColor(0xFFFFFFFF);
        lock(e, remoteKey);
        col.addView(e);
        return e;
    }

    private Switch toggle(String label, boolean v, String remoteKey) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextColor(0xFFC8CCD8);
        s.setTextSize(15);
        s.setChecked(v);
        s.setPadding(0, dp(12), 0, dp(12));
        lock(s, remoteKey);
        col.addView(s);
        return s;
    }

    private void lock(View v, String remoteKey) {
        if (remoteKey != null && cfg.remoteHas(remoteKey)) {
            v.setEnabled(false);
            v.setAlpha(0.5f);
        }
    }

    private Button button(String text, boolean primary, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(primary ? 0xFF15171E : 0xFFFFFFFF);
        b.setBackground(Ui.pill(primary ? 0xFF7FB3D5 : 0xFF2A2E3B, dp(24)));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1);
        lp.rightMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }
}
