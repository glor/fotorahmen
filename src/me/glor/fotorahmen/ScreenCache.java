package me.glor.fotorahmen;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Screen-resolution copies of the photos (EXIF rotation baked in), so stepping through
 * photos only decodes ~1 MP instead of the original. Invalidated by the source file's
 * mtime, which changes whenever the sync re-downloads a photo whose WebDAV etag changed.
 */
final class ScreenCache {
    static File dir(Context c) {
        File d = new File(c.getExternalCacheDir() != null ? c.getExternalCacheDir() : c.getCacheDir(), "screen");
        d.mkdirs();
        return d;
    }

    static File fileFor(Context c, File src) {
        return new File(dir(c), src.getName() + ".jpg");
    }

    static boolean fresh(File cached, File src) {
        return cached.exists() && cached.lastModified() >= src.lastModified();
    }

    /** Long and short screen edge in pixels. */
    static int[] screen(Context c) {
        DisplayMetrics m = new DisplayMetrics();
        ((WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(m);
        return new int[]{Math.max(m.widthPixels, m.heightPixels), Math.min(m.widthPixels, m.heightPixels)};
    }

    /** Returns the cached screen copy, creating it if missing or stale; null if the source is unreadable. */
    static File ensure(Context c, File src) {
        File out = fileFor(c, src);
        if (fresh(out, src)) return out;
        Bitmap b = null;
        try {
            int[] s = screen(c);
            int rot = FrameActivity.rotation(src);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(src.getPath(), o);
            if (o.outWidth <= 0) return null;
            int w = rot % 180 == 0 ? o.outWidth : o.outHeight, h = rot % 180 == 0 ? o.outHeight : o.outWidth;
            // target: covers the screen in its own orientation (works for both fit and fill)
            boolean landscape = w >= h;
            int tw = landscape ? s[0] : s[1], th = landscape ? s[1] : s[0];
            float scale = Math.max((float) tw / w, (float) th / h);
            if (scale >= 1f) scale = 1f;
            int sample = 1;
            while (w / (sample * 2) >= w * scale && h / (sample * 2) >= h * scale) sample *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            b = BitmapFactory.decodeFile(src.getPath(), o);
            if (b == null) return null;
            float fs = (w * scale) / (rot % 180 == 0 ? b.getWidth() : b.getHeight());
            Matrix m = new Matrix();
            m.postRotate(rot);
            if (fs < 0.999f) m.postScale(fs, fs);
            Bitmap t = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            if (t != b) b.recycle();
            b = t;
            File tmp = new File(out.getPath() + ".part");
            FileOutputStream fo = new FileOutputStream(tmp);
            try {
                b.compress(Bitmap.CompressFormat.JPEG, 90, fo);
            } finally {
                fo.close();
            }
            tmp.renameTo(out);
            return out;
        } catch (Throwable e) {
            return null;
        } finally {
            if (b != null) b.recycle();
        }
    }

    /** Drop copies whose source photo no longer exists. */
    static void prune(Context c, File photoDir) {
        File[] fs = dir(c).listFiles();
        if (fs == null) return;
        for (File f : fs) {
            String n = f.getName();
            if (!n.endsWith(".jpg") || !new File(photoDir, n.substring(0, n.length() - 4)).exists()) f.delete();
        }
    }

    static void clear(Context c) {
        File[] fs = dir(c).listFiles();
        if (fs != null) for (File f : fs) f.delete();
    }
}
