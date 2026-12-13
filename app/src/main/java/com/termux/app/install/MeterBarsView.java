package com.termux.app.install;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;

/**
 * A meter's last minute as thin bars, newest on the right, each as tall as its share of
 * {@link #setValues}' {@code max}. Redrawn only when a reading arrives (once a second while the
 * install screen shows); a draw allocates nothing.
 */
final class MeterBarsView extends View {
    private final float[] values = new float[InstallMeters.HISTORY];
    private int count;
    private float max = 1;
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float gap;
    private final float radius;
    private final float floor;

    MeterBarsView(@NonNull Context context, @ColorInt int color) {
        super(context);
        float density = context.getResources().getDisplayMetrics().density;
        gap = density;
        radius = density;
        floor = 2 * density;
        bar.setColor(color);
    }

    void setColor(@ColorInt int color) {
        if (bar.getColor() == color) return;
        bar.setColor(color);
        invalidate();
    }

    /** The samples, oldest first, and the value a full bar stands for. */
    void setValues(@NonNull InstallMeters.History history, float max) {
        count = history.copyTo(values);
        this.max = max > 0 ? max : 1;
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;
        int slots = InstallMeters.HISTORY / 2;
        float barWidth = (w - gap * (slots - 1)) / slots;
        int shown = Math.min(count, slots);
        for (int i = 0; i < shown; i++) {
            float v = values[count - shown + i];
            float bh = Math.max(floor, Math.min(1f, v / max) * h);
            float left = w - (shown - i) * (barWidth + gap) + gap;
            rect.set(left, h - bh, left + barWidth, h);
            canvas.drawRoundRect(rect, radius, radius, bar);
        }
    }
}
