package me.glor.fotorahmen;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.media.ExifInterface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateFormat;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class FrameActivity extends Activity {
    private static final long IDLE_RESUME_MS = 60000, OVERLAY_MS = 12000, NIGHT_TOUCH_MS = 5 * 60000;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private Config cfg;

    private PhotoView front, back;
    private TextView clockTime, clockDate, status, empty;
    private View clock, overlay, nightCover;
    private Ui.IconButton playBtn;

    private final List<File> photos = new ArrayList<>();
    private int index = -1;
    private boolean paused, night, visible;
    private long nightTouchUntil;
    private int loadSeq;

    private GestureDetector gestures;
    private ScaleGestureDetector scaler;

    private final Runnable advance = new Runnable() {
        public void run() {
            show(index + 1);
        }
    };
    private final Runnable idleResume = new Runnable() {
        public void run() {
            front.resetZoom();
            if (paused) setPaused(false);
            else schedule();
        }
    };
    private final Runnable hideOverlay = new Runnable() {
        public void run() {
            overlay.animate().alpha(0).setDuration(300).withEndAction(new Runnable() {
                public void run() {
                    overlay.setVisibility(View.GONE);
                }
            });
        }
    };
    private final Runnable minuteTick = new Runnable() {
        public void run() {
            updateClock();
            checkNight();
            Calendar c = Calendar.getInstance();
            h.postDelayed(this, 60000 - c.get(Calendar.SECOND) * 1000 - c.get(Calendar.MILLISECOND) + 50);
        }
    };
    private final BroadcastReceiver changed = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            cfg = new Config(FrameActivity.this);
            updateStatus();
            if (!i.getBooleanExtra("statusOnly", false)) reloadList(false);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        cfg = new Config(this);
        buildUi();
        gestures = new GestureDetector(this, new Gestures());
        scaler = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            public boolean onScaleBegin(ScaleGestureDetector d) {
                ensureFull();
                return true;
            }

            public boolean onScale(ScaleGestureDetector d) {
                front.zoomBy(d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        SyncService.start(this, false);
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        front = new PhotoView(this);
        back = new PhotoView(this);
        back.setAlpha(0);
        root.addView(back, -1, -1);
        root.addView(front, -1, -1);

        // clock, bottom left
        LinearLayout cl = new LinearLayout(this);
        cl.setOrientation(LinearLayout.VERTICAL);
        cl.setPadding(dp(32), 0, 0, dp(24));
        clockTime = text(64, "sans-serif-thin");
        clockDate = text(20, "sans-serif-light");
        cl.addView(clockTime);
        cl.addView(clockDate);
        clock = cl;
        root.addView(cl, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START));

        empty = text(22, "sans-serif-light");
        empty.setGravity(Gravity.CENTER);
        empty.setShadowLayer(0, 0, 0, 0);
        empty.setAlpha(0.8f);
        root.addView(empty, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        nightCover = new View(this);
        nightCover.setBackgroundColor(0xFF000000);
        nightCover.setVisibility(View.GONE);
        root.addView(nightCover, -1, -1);

        // overlay: status pill on top, controls at the bottom
        FrameLayout ov = new FrameLayout(this);
        ov.setVisibility(View.GONE);
        status = text(15, "sans-serif");
        status.setShadowLayer(0, 0, 0, 0);
        status.setBackground(Ui.pill(0x88000000, dp(20)));
        status.setPadding(dp(16), dp(8), dp(16), dp(8));
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        sp.topMargin = dp(24);
        ov.addView(status, sp);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER);
        bar.addView(button(Ui.PREV, new View.OnClickListener() {
            public void onClick(View v) { step(-1); }
        }));
        playBtn = button(Ui.PAUSE, new View.OnClickListener() {
            public void onClick(View v) { setPaused(!paused); }
        });
        bar.addView(playBtn);
        bar.addView(button(Ui.NEXT, new View.OnClickListener() {
            public void onClick(View v) { step(1); }
        }));
        bar.addView(button(Ui.SETTINGS, new View.OnClickListener() {
            public void onClick(View v) { startActivity(new Intent(FrameActivity.this, SettingsActivity.class)); }
        }));
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        bp.bottomMargin = dp(32);
        ov.addView(bar, bp);
        overlay = ov;
        root.addView(ov, -1, -1);

        setContentView(root);
    }

    private Ui.IconButton button(int icon, View.OnClickListener l) {
        Ui.IconButton b = new Ui.IconButton(this, icon);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(72), dp(72));
        lp.leftMargin = lp.rightMargin = dp(12);
        b.setLayoutParams(lp);
        return b;
    }

    private TextView text(int sp, String family) {
        TextView t = new TextView(this);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(sp);
        t.setTypeface(Typeface.create(family, Typeface.NORMAL));
        t.setShadowLayer(dp(6), 0, dp(1), 0xCC000000);
        return t;
    }

    private int dp(float v) { return Ui.dp(this, v); }

    @Override
    protected void onResume() {
        super.onResume();
        visible = true;
        cfg = new Config(this);
        hideSystemUi();
        registerReceiver(changed, new IntentFilter(SyncService.ACTION_CHANGED));
        AlarmReceiver.scheduleWake(this);
        h.post(minuteTick);
        updateStatus();
        reloadList(true);
        if (!cfg.configured()) startActivity(new Intent(this, SettingsActivity.class));
    }

    @Override
    protected void onPause() {
        super.onPause();
        visible = false;
        unregisterReceiver(changed);
        h.removeCallbacksAndMessages(null);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        loader.shutdownNow();
    }

    @Override
    public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) hideSystemUi();
    }

    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    // ---------- slideshow ----------

    private void reloadList(boolean resumeOnly) {
        File[] fs = Config.photoDir(this).listFiles();
        List<File> n = new ArrayList<>();
        if (fs != null) for (File f : fs) if (SyncService.isImage(f.getName())) n.add(f);
        File current = index >= 0 && index < photos.size() ? photos.get(index) : null;
        if (resumeOnly && !photos.isEmpty() && n.size() == photos.size() && new java.util.HashSet<>(n).equals(new java.util.HashSet<>(photos))) {
            schedule();
            return;
        }
        if (cfg.shuffle()) Collections.shuffle(n);
        else Collections.sort(n);
        photos.clear();
        photos.addAll(n);
        ready.clear();
        if (photos.isEmpty()) {
            index = -1;
            front.setPhoto(null, 0, false);
            String err = cfg.prefs().getString("lastError", "");
            empty.setText(cfg.configured() ? "Noch keine Fotos" + (err.isEmpty() ? "" : "\n" + err)
                    : "Bitte einrichten – auf den Bildschirm tippen");
            empty.setVisibility(View.VISIBLE);
            return;
        }
        empty.setVisibility(View.GONE);
        int at = current == null ? -1 : photos.indexOf(current);
        if (at >= 0) {
            // keep showing the current photo; put it first so new photos come next
            Collections.swap(photos, 0, at);
            index = 0;
            schedule();
        } else show(0);
    }

    private void step(int d) {
        front.resetZoom();
        show(index + d, false);
        if (overlay.getVisibility() == View.VISIBLE) showOverlay();
    }

    private void show(int i) {
        show(i, true);
    }

    /** Decoded display bitmaps for previous/current/next photo; rot is baked in when from the screen cache. */
    private static final class Slot {
        final Bitmap bmp;
        final int rot;
        Slot(Bitmap b, int r) { bmp = b; rot = r; }
    }

    private final java.util.Map<File, Slot> ready = new java.util.HashMap<>();
    private final java.util.Set<File> pending = new java.util.HashSet<>();
    private File fullLoaded;

    /** Loader thread: screen copy (fast) or, with the cache off, the downsampled original. */
    private Slot loadSlot(File f) {
        if (cfg.screenCache()) {
            File sc = ScreenCache.ensure(this, f);
            if (sc != null) {
                Bitmap b = BitmapFactory.decodeFile(sc.getPath());
                if (b != null) return new Slot(b, 0);
            }
        }
        int w = Math.max(front.getWidth(), 1280), hh = Math.max(front.getHeight(), 800);
        Bitmap b = decode(f, w, hh);
        return b == null ? null : new Slot(b, rotation(f));
    }

    private File at(int i) {
        int n = photos.size();
        return photos.get(((i % n) + n) % n);
    }

    /** Keep only prev/current/next decoded and start loading the missing neighbours. */
    private void preload() {
        if (photos.isEmpty()) return;
        java.util.Set<File> want = new java.util.HashSet<>();
        want.add(at(index));
        if (cfg.preload()) {
            want.add(at(index + 1));
            want.add(at(index - 1));
        }
        ready.keySet().retainAll(want);
        for (final File f : want) {
            if (ready.containsKey(f) || pending.contains(f)) continue;
            pending.add(f);
            loader.execute(new Runnable() {
                public void run() {
                    final Slot s = loadSlot(f);
                    h.post(new Runnable() {
                        public void run() {
                            pending.remove(f);
                            if (s != null && photos.contains(f)) ready.put(f, s);
                        }
                    });
                }
            });
        }
    }

    /** animate=false for manual steps: switch instantly, no crossfade. */
    private void show(int i, final boolean animate) {
        h.removeCallbacks(advance);
        if (photos.isEmpty()) return;
        final int n = photos.size();
        final int target = ((i % n) + n) % n;
        if (cfg.shuffle() && i >= n && target == 0) {
            Collections.shuffle(photos);
            ready.clear();
        }
        final File f = photos.get(target);
        final int seq = ++loadSeq;
        Slot s = ready.get(f);
        if (s != null) {
            display(target, s, animate);
            return;
        }
        loader.execute(new Runnable() {
            public void run() {
                final Slot s = loadSlot(f);
                h.post(new Runnable() {
                    public void run() {
                        if (seq != loadSeq || isFinishing()) return;
                        if (s == null) { // unreadable: skip
                            photos.remove(f);
                            if (!photos.isEmpty()) show(target, animate);
                            return;
                        }
                        ready.put(f, s);
                        display(target, s, animate);
                    }
                });
            }
        });
    }

    private void display(int target, Slot s, boolean animate) {
        index = target;
        fullLoaded = null;
        crossfade(s.bmp, s.rot, animate);
        schedule();
        preload();
    }

    /** Swap in the full-resolution original when the user starts zooming. */
    private void ensureFull() {
        if (photos.isEmpty() || index < 0) return;
        final File f = photos.get(index);
        if (f.equals(fullLoaded)) return;
        fullLoaded = f;
        final PhotoView v = front;
        final int w = Math.max(front.getWidth(), 1280), hh = Math.max(front.getHeight(), 800);
        loader.execute(new Runnable() {
            public void run() {
                final Bitmap b = decode(f, w, hh);
                final int rot = rotation(f);
                h.post(new Runnable() {
                    public void run() {
                        if (b != null && v == front && f.equals(fullLoaded)) v.upgrade(b, rot);
                    }
                });
            }
        });
    }

    private void crossfade(Bitmap bmp, int rot, boolean animate) {
        final PhotoView in = back, out = front;
        in.setPhoto(bmp, rot, "fill".equals(cfg.fit()));
        front = in;
        back = out;
        in.bringToFront();
        clock.bringToFront();
        empty.bringToFront();
        nightCover.bringToFront();
        overlay.bringToFront();
        int ms = animate ? cfg.transitionMs() : 0;
        in.animate().cancel();
        out.animate().cancel();
        in.setAlpha(ms == 0 ? 1 : 0);
        out.setAlpha(1);
        in.animate().alpha(1).setDuration(ms).withLayer().withEndAction(new Runnable() {
            public void run() {
                out.setAlpha(0);
                out.resetZoom();
            }
        });
    }

    private void schedule() {
        h.removeCallbacks(advance);
        if (!paused && !night && photos.size() > 1 && !front.isZoomed() && visible)
            h.postDelayed(advance, cfg.intervalSec() * 1000L);
    }

    private void setPaused(boolean p) {
        paused = p;
        playBtn.setIcon(p ? Ui.PLAY : Ui.PAUSE);
        schedule();
        updateStatus();
    }

    /** Decode at the smallest power-of-two sample that still covers the screen (keeps zoom sharp-ish, memory low). */
    static Bitmap decode(File f, int w, int h) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            if (o.outWidth <= 0) return null;
            int rot = rotation(f);
            int bw = rot % 180 == 0 ? o.outWidth : o.outHeight, bh = rot % 180 == 0 ? o.outHeight : o.outWidth;
            // allow up to 2x screen so a moderate zoom stays crisp
            int s = 1;
            while (bw / (s * 2) >= w * 2 && bh / (s * 2) >= h * 2) s *= 2;
            while ((long) (o.outWidth / s) * (o.outHeight / s) > 12_000_000L) s *= 2; // hard cap ~48 MB
            o = new BitmapFactory.Options();
            o.inSampleSize = s;
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeFile(f.getPath(), o);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    static int rotation(File f) {
        try {
            switch (new ExifInterface(f.getPath()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                case ExifInterface.ORIENTATION_ROTATE_90: return 90;
                case ExifInterface.ORIENTATION_ROTATE_180: return 180;
                case ExifInterface.ORIENTATION_ROTATE_270: return 270;
                default: return 0;
            }
        } catch (Exception e) {
            return 0;
        }
    }

    // ---------- clock, status, night ----------

    private void updateClock() {
        clock.setVisibility(cfg.showClock() && !night ? View.VISIBLE : View.GONE);
        Calendar c = Calendar.getInstance();
        clockTime.setText(DateFormat.format("HH:mm", c));
        clockDate.setText(DateFormat.format("EEEE, d. MMMM", c));
    }

    private void updateStatus() {
        long last = cfg.prefs().getLong("lastSync", 0);
        String err = cfg.prefs().getString("lastError", "");
        StringBuilder sb = new StringBuilder();
        sb.append(photos.size()).append(photos.size() == 1 ? " Foto" : " Fotos");
        if (last > 0) sb.append("  ·  Abgleich ").append(DateFormat.format("HH:mm", last));
        if (paused) sb.append("  ·  angehalten");
        if (!err.isEmpty()) sb.append("\n").append(err);
        status.setText(sb);
        status.setTextColor(err.isEmpty() ? 0xFFFFFFFF : 0xFFFFB4A8);
    }

    private void checkNight() {
        Calendar c = Calendar.getInstance();
        boolean n = cfg.isNight(c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE))
                && System.currentTimeMillis() > nightTouchUntil;
        if (n == night && getWindow() != null) {
            applyKeepOn();
            return;
        }
        night = n;
        nightCover.animate().cancel();
        if (n) {
            nightCover.setAlpha(0);
            nightCover.setVisibility(View.VISIBLE);
            nightCover.animate().alpha(1).setDuration(2000);
        } else {
            nightCover.setVisibility(View.GONE);
        }
        applyKeepOn();
        updateClock();
        schedule();
    }

    private void applyKeepOn() {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        if (night) {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            lp.screenBrightness = 0.01f; // dim until the system screen timeout turns it off
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            int br = cfg.brightness();
            lp.screenBrightness = br == 0 ? WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE : br / 100f;
        }
        getWindow().setAttributes(lp);
    }

    // ---------- touch ----------

    private void showOverlay() {
        updateStatus();
        h.removeCallbacks(hideOverlay);
        overlay.animate().cancel();
        overlay.setVisibility(View.VISIBLE);
        overlay.animate().alpha(1).setDuration(200);
        h.postDelayed(hideOverlay, OVERLAY_MS);
    }

    private void interacted() {
        h.removeCallbacks(idleResume);
        h.postDelayed(idleResume, IDLE_RESUME_MS);
        if (night) {
            nightTouchUntil = System.currentTimeMillis() + NIGHT_TOUCH_MS;
            checkNight();
        }
    }

    private boolean buttonGesture, multiTouch;
    private float downX, downY;

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        interacted();
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN)
            buttonGesture = overlay.getVisibility() == View.VISIBLE && super.dispatchTouchEvent(e);
        else if (buttonGesture) super.dispatchTouchEvent(e);
        if (buttonGesture) {
            showOverlay();
            return true;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            multiTouch = false;
        } else if (e.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN) multiTouch = true;
        else if (e.getActionMasked() == MotionEvent.ACTION_UP && !multiTouch && !front.isZoomed()) {
            float dx = e.getX() - downX, dy = e.getY() - downY;
            if (Math.abs(dx) > dp(60) && Math.abs(dx) > 1.5f * Math.abs(dy)) {
                step(dx < 0 ? 1 : -1);
                gestures.onTouchEvent(MotionEvent.obtain(e.getDownTime(), e.getEventTime(), MotionEvent.ACTION_CANCEL, e.getX(), e.getY(), 0));
                return true;
            }
        }
        scaler.onTouchEvent(e);
        if (!scaler.isInProgress()) gestures.onTouchEvent(e);
        if (front.isZoomed()) h.removeCallbacks(advance);
        else if (e.getActionMasked() == MotionEvent.ACTION_UP) schedule();
        return true;
    }

    private class Gestures extends GestureDetector.SimpleOnGestureListener {
        @Override
        public boolean onDown(MotionEvent e) { return true; }

        @Override
        public boolean onSingleTapConfirmed(MotionEvent e) {
            if (!cfg.configured() && photos.isEmpty()) {
                startActivity(new Intent(FrameActivity.this, SettingsActivity.class));
            } else if (overlay.getVisibility() == View.VISIBLE) h.post(hideOverlay);
            else showOverlay();
            return true;
        }

        @Override
        public boolean onDoubleTap(MotionEvent e) {
            if (front.isZoomed()) front.resetZoom();
            else {
                ensureFull();
                front.zoomBy(2.5f, e.getX(), e.getY());
            }
            return true;
        }

        @Override
        public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
            if (front.isZoomed()) front.panBy(dx, dy);
            return true;
        }
    }

}
