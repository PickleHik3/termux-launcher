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
 * {@link #setValues}' {@code max}; or, after {@link #setLevel}, a level: rising bars with the
 * first few lit. Redrawn only when a reading arrives (once a second while the screen shows); a
 * draw allocates nothing.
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
    /** Lit bars of {@link #levels}; {@code levels} 0 draws the history instead. */
    private int lit;
    private int levels;
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);

    MeterBarsView(@NonNull Context context, @ColorInt int color) {
        super(context);
        float density = context.getResources().getDisplayMetrics().density;
        gap = density;
        radius = density;
        floor = 2 * density;
        bar.setColor(color);
        track.setColor(com.termux.app.material.M3.surfaceContainerHigh(context));
    }

    void setColor(@ColorInt int color) {
        if (bar.getColor() == color) return;
        bar.setColor(color);
        invalidate();
    }

    /** {@code lit} of {@code of} rising bars, as a level: heat, battery. */
    void setLevel(int lit, int of) {
        int clamped = Math.max(0, Math.min(of, lit));
        if (levels == of && this.lit == clamped) return;
        levels = Math.max(1, of);
        this.lit = clamped;
        invalidate();
    }

    /** The samples, oldest first, and the value a full bar stands for. */
    void setValues(@NonNull InstallMeters.History history, float max) {
        levels = 0;
        count = history.copyTo(values);
        this.max = max > 0 ? max : 1;
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (levels > 0) {
            // As wide as a history bar pair, so a level meter beside a history one looks kin.
            float width = Math.min((w - gap * 2 * (levels - 1)) / levels, h / 3f);
            for (int i = 0; i < levels; i++) {
                float bh = h * (0.3f + 0.7f * i / Math.max(1, levels - 1));
                float left = i * (width + 2 * gap);
                rect.set(left, h - bh, left + width, h);
                canvas.drawRoundRect(rect, radius, radius, i < lit ? bar : track);
            }
            return;
        }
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
