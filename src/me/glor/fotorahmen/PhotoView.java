package me.glor.fotorahmen;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Draws one bitmap fitted/filled to the view, with EXIF rotation, pinch zoom and pan. */
public class PhotoView extends View {
    private Bitmap bmp;
    private int rotation;
    private boolean fill;
    private final Matrix base = new Matrix(), user = new Matrix(), draw = new Matrix();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF();

    public PhotoView(Context c) {
        super(c);
    }

    /** Returns the previous bitmap so the caller can recycle it once it is no longer drawn. */
    public Bitmap setPhoto(Bitmap b, int rot, boolean fill) {
        Bitmap old = bmp;
        bmp = b;
        rotation = rot;
        this.fill = fill;
        user.reset();
        computeBase();
        invalidate();
        return old;
    }

    public Bitmap bitmap() { return bmp; }

    /** Replace the bitmap with a higher-resolution one of the same photo, keeping the current zoom/pan. */
    public void upgrade(Bitmap b, int rot) {
        bmp = b;
        rotation = rot;
        computeBase();
        clamp();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        computeBase();
        clamp();
    }

    private void computeBase() {
        base.reset();
        if (bmp == null || getWidth() == 0) return;
        float bw = bmp.getWidth(), bh = bmp.getHeight();
        boolean swap = rotation % 180 != 0;
        float rw = swap ? bh : bw, rh = swap ? bw : bh;
        float sx = getWidth() / rw, sy = getHeight() / rh;
        float s = fill ? Math.max(sx, sy) : Math.min(sx, sy);
        base.postTranslate(-bw / 2f, -bh / 2f);
        base.postRotate(rotation);
        base.postScale(s, s);
        base.postTranslate(getWidth() / 2f, getHeight() / 2f);
    }

    public float zoom() {
        float[] v = new float[9];
        user.getValues(v);
        return v[Matrix.MSCALE_X];
    }

    public boolean isZoomed() { return zoom() > 1.01f; }

    public void zoomBy(float f, float fx, float fy) {
        float z = zoom();
        float nz = Math.max(1f, Math.min(8f, z * f));
        f = nz / z;
        user.postScale(f, f, fx, fy);
        clamp();
        invalidate();
    }

    public void panBy(float dx, float dy) {
        user.postTranslate(-dx, -dy);
        clamp();
        invalidate();
    }

    public void resetZoom() {
        user.reset();
        invalidate();
    }

    private void clamp() {
        if (bmp == null) return;
        draw.set(base);
        draw.postConcat(user);
        tmp.set(0, 0, bmp.getWidth(), bmp.getHeight());
        draw.mapRect(tmp);
        float w = getWidth(), h = getHeight(), dx = 0, dy = 0;
        if (tmp.width() <= w) dx = w / 2f - tmp.centerX();
        else if (tmp.left > 0) dx = -tmp.left;
        else if (tmp.right < w) dx = w - tmp.right;
        if (tmp.height() <= h) dy = h / 2f - tmp.centerY();
        else if (tmp.top > 0) dy = -tmp.top;
        else if (tmp.bottom < h) dy = h - tmp.bottom;
        user.postTranslate(dx, dy);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (bmp == null || bmp.isRecycled()) return;
        draw.set(base);
        draw.postConcat(user);
        c.drawBitmap(bmp, draw, paint);
    }
}
