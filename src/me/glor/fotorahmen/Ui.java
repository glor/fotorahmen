package me.glor.fotorahmen;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;

/** Small UI helpers: dp conversion, pill backgrounds, vector-drawn icon buttons. */
final class Ui {
    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    static GradientDrawable pill(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    static final int PREV = 0, PLAY = 1, PAUSE = 2, NEXT = 3, SETTINGS = 4;

    /** Round translucent button with a simple drawn glyph. */
    static final class IconButton extends View {
        int icon;
        private final Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        IconButton(Context c, int icon) {
            super(c);
            this.icon = icon;
            fg.setColor(0xFFFFFFFF);
            fg.setStrokeCap(Paint.Cap.ROUND);
            setBackground(pill(0x66000000, dp(c, 40)));
            setClickable(true);
            setFocusable(true);
        }

        void setIcon(int i) {
            icon = i;
            invalidate();
        }

        @Override
        public void setPressed(boolean p) {
            super.setPressed(p);
            setAlpha(p ? 0.6f : 1f);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2, u = Math.min(w, h) / 10f;
            path.reset();
            fg.setStyle(Paint.Style.FILL);
            switch (icon) {
                case PLAY:
                    path.moveTo(cx - 1.4f * u, cy - 2f * u);
                    path.lineTo(cx + 2f * u, cy);
                    path.lineTo(cx - 1.4f * u, cy + 2f * u);
                    path.close();
                    c.drawPath(path, fg);
                    break;
                case PAUSE:
                    c.drawRoundRect(cx - 1.6f * u, cy - 2f * u, cx - 0.5f * u, cy + 2f * u, u / 3, u / 3, fg);
                    c.drawRoundRect(cx + 0.5f * u, cy - 2f * u, cx + 1.6f * u, cy + 2f * u, u / 3, u / 3, fg);
                    break;
                case PREV:
                case NEXT:
                    float d = icon == NEXT ? 1 : -1;
                    fg.setStyle(Paint.Style.STROKE);
                    fg.setStrokeWidth(0.8f * u);
                    fg.setStrokeJoin(Paint.Join.ROUND);
                    path.moveTo(cx - 0.8f * u * d, cy - 2f * u);
                    path.lineTo(cx + 1.2f * u * d, cy);
                    path.lineTo(cx - 0.8f * u * d, cy + 2f * u);
                    c.drawPath(path, fg);
                    break;
                case SETTINGS: // sliders
                    fg.setStyle(Paint.Style.STROKE);
                    fg.setStrokeWidth(0.5f * u);
                    for (int k = -1; k <= 1; k++) {
                        float y = cy + k * 1.5f * u;
                        c.drawLine(cx - 2.2f * u, y, cx + 2.2f * u, y, fg);
                    }
                    fg.setStyle(Paint.Style.FILL);
                    c.drawCircle(cx + 0.9f * u, cy - 1.5f * u, 0.7f * u, fg);
                    c.drawCircle(cx - 1.0f * u, cy, 0.7f * u, fg);
                    c.drawCircle(cx + 0.3f * u, cy + 1.5f * u, 0.7f * u, fg);
                    break;
            }
        }
    }
}
