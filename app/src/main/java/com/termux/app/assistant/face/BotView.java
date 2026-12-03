/*
 * Adapted from Kindalive (https://github.com/smithandrewjohn/kindalive),
 * expression/web_assets/face3d.js (dot drawing).
 * Copyright (c) 2026 Andrew Smith. MIT License.
 */
package com.termux.app.assistant.face;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

/**
 * Draws a {@link BotDirector}'s coverage as dots on the 36 x 30 grid: lit dots (coverage above
 * 0.06) are circles in the accent, radius {@code 0.42 cell * (0.72 + 0.42 lit)}, alpha from
 * coverage and glow; every other dot is one point of a single {@code drawPoints} in the faint off
 * colour, radius {@code 0.21 cell}. No glow shadow and no bitmap; {@link #onDraw} allocates
 * nothing and the view redraws only when the director delivers a frame. The caller sets the pitch
 * with {@link #setCellDp} (from {@link BotBand}), which lays out only when it changed.
 */
public final class BotView extends View implements BotDirector.Sink {

    static final float LIT_MIN = 0.06f;
    private static final float LIT_RADIUS = 0.42f;
    private static final float UNLIT_RADIUS = 0.21f;

    private final Paint litPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint unlitPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] unlit = new float[2 * BotRaster.CELLS];
    private final float density;
    private float cellPx;
    private int accentAlpha = 255;
    private float[] coverage;
    private float glow = 0.55f;
    private BotDirector director;

    public BotView(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        unlitPaint.setStrokeCap(Paint.Cap.ROUND);
        setColors(0x14FFFFFF, 0xFF8FD3FF);
    }

    /** Off and accent colours (ARGB) from the page's palette: onSurface at 8%, and primary. */
    public void setColors(int off, int accent) {
        unlitPaint.setColor(off);
        litPaint.setColor(accent | 0xFF000000);
        accentAlpha = Color.alpha(accent);
        invalidate();
    }

    /** The dot pitch in dp; a layout is requested only when it differs from the last one. */
    public void setCellDp(float cellDp) {
        float px = cellDp * density;
        if (px == cellPx) return;
        cellPx = px;
        requestLayout();
        invalidate();
    }

    /** Takes frames from {@code d}; null unbinds. */
    public void bind(BotDirector d) {
        if (director == d) return;
        if (director != null) director.setSink(null);
        director = d;
        if (d != null) d.setSink(this);
    }

    @Override
    public void onBotFrame(float[] cov, float intensity) {
        coverage = cov;
        glow = 0.55f + 0.6f * intensity;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = (int) Math.ceil(BotRaster.COLS * cellPx);
        int h = (int) Math.ceil(BotRaster.ROWS * cellPx);
        setMeasuredDimension(resolveSize(w, widthSpec), resolveSize(h, heightSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float cell = cellPx;
        if (cell <= 0f) return;
        float[] cov = coverage;
        float x0 = (getWidth() - BotRaster.COLS * cell) / 2f + cell / 2f;
        float y0 = (getHeight() - BotRaster.ROWS * cell) / 2f + cell / 2f;
        float[] pts = unlit;
        int n = 0;
        for (int row = 0; row < BotRaster.ROWS; row++) {
            float cy = y0 + row * cell;
            for (int col = 0; col < BotRaster.COLS; col++) {
                float lit = cov == null ? 0f : cov[row * BotRaster.COLS + col];
                if (lit > LIT_MIN) continue;
                pts[n++] = x0 + col * cell;
                pts[n++] = cy;
            }
        }
        float strokeW = 2f * UNLIT_RADIUS * cell;
        if (unlitPaint.getStrokeWidth() != strokeW) unlitPaint.setStrokeWidth(strokeW);
        canvas.drawPoints(pts, 0, n, unlitPaint);
        if (cov == null) return;
        float r = LIT_RADIUS * cell;
        for (int row = 0; row < BotRaster.ROWS; row++) {
            float cy = y0 + row * cell;
            for (int col = 0; col < BotRaster.COLS; col++) {
                float lit = cov[row * BotRaster.COLS + col];
                if (!(lit > LIT_MIN)) continue;
                float a = 0.22f + 0.78f * Math.min(1f, lit) * glow;
                litPaint.setAlpha((int) (Math.min(1f, a) * accentAlpha + 0.5f));
                canvas.drawCircle(x0 + col * cell, cy, r * (0.72f + 0.42f * lit), litPaint);
            }
        }
    }
}
