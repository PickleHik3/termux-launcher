package com.termux.app.page;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

/**
 * The mark before the model's name, in the Dock and in the field: a dot when it can answer, hollow while it
 * loads or is not loaded, and a ring that fills with the chat where that is known. All stand in one square,
 * so the name does not move when one becomes another.
 */
public final class ModelMark extends Drawable {
    /** The square's side, dp. */
    public static final float SIDE_DP = 14f;
    /** No ring: how full the chat is is not known, or there is none. */
    public static final int NO_RING = -1;
    private static final float DOT_DP = 7f, HOLLOW_DP = 1.5f, RING_DP = 2.4f;
    private static final int QUIET = 178, TRACK = 64;
    /** The least of the ring that is lit, so that a chat just begun reads as one. */
    private static final int LEAST_PERCENT = 4;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    @NonNull private PageDock.Model state = PageDock.Model.NONE;
    private int percent = NO_RING, ink, accent;

    public ModelMark(@NonNull Context context) {
        density = context.getResources().getDisplayMetrics().density;
    }

    public void set(@NonNull PageDock.Model state, int percent, int ink, int accent) {
        this.state = state;
        this.percent = percent;
        this.ink = ink;
        this.accent = accent;
        invalidateSelf();
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        draw(canvas, paint, getBounds().exactCenterX(), getBounds().exactCenterY(), density, state, percent, ink, accent);
    }

    /** Draws it around ({@code x}, {@code y}) with {@code paint}, which is left to fill. */
    public static void draw(@NonNull Canvas canvas, @NonNull Paint paint, float x, float y, float density, @NonNull PageDock.Model state,
                            int percent, int ink, int accent) {
        if (state == PageDock.Model.NONE) return;
        if (state == PageDock.Model.READY && percent >= 0) {
            float wide = RING_DP * density, r = (SIDE_DP * density - wide) / 2f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(wide);
            paint.setColor(ColorUtils.setAlphaComponent(ink, TRACK));
            canvas.drawCircle(x, y, r, paint);
            Paint.Cap cap = paint.getStrokeCap();
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(accent);
            canvas.drawArc(x - r, y - r, x + r, y + r, -90f, 3.6f * Math.max(LEAST_PERCENT, Math.min(100, percent)), false, paint);
            paint.setStrokeCap(cap);
        } else {
            boolean ready = state == PageDock.Model.READY;
            float side = DOT_DP * density, line = HOLLOW_DP * density;
            paint.setStyle(ready ? Paint.Style.FILL : Paint.Style.STROKE);
            paint.setStrokeWidth(line);
            paint.setColor(state == PageDock.Model.IDLE ? ColorUtils.setAlphaComponent(ink, QUIET) : accent);
            canvas.drawCircle(x, y, ready ? side / 2f : (side - line) / 2f, paint);
        }
        paint.setStyle(Paint.Style.FILL);
    }

    @Override public int getIntrinsicWidth() { return Math.round(SIDE_DP * density); }
    @Override public int getIntrinsicHeight() { return Math.round(SIDE_DP * density); }
    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(@Nullable ColorFilter filter) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
