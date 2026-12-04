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
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/**
 * Draws a {@link BotDirector}'s coverage as dots on the 36 x 30 grid: lit dots (coverage above
 * 0.06) are circles in the accent, radius {@code 0.42 cell * (0.72 + 0.42 lit)}, alpha from
 * coverage and glow, each over its glow; every other dot is one point of a single
 * {@code drawPoints} in the faint off colour, radius {@code 0.21 cell}.
 *
 * <p>The glow is Kindalive's per-dot canvas shadow (face3d.js:249-251): the dot blurred by a
 * gaussian of sigma {@link #GLOW_SIGMA} cells times the coverage, at the dot's alpha. It is what
 * fuses a feature's dots into one soft lit shape; without it a feature reads as a perforated
 * cluster. Drawn as one radial-gradient circle per lit dot from {@link #GLOW_PROFILES} (the blurred
 * dot's radial profile, four coverage bands), so there is no blur layer and no bitmap.
 * {@link #onDraw} allocates nothing and the view redraws only when the director delivers a frame.
 * The caller sets the pitch with {@link #setCellDp} (from {@link BotBand}), which lays out only
 * when it changed.
 */
public final class BotView extends View implements BotDirector.Sink {

    static final float LIT_MIN = 0.06f;
    private static final float LIT_RADIUS = 0.42f;
    private static final float UNLIT_RADIUS = 0.21f;
    /**
     * The glow's sigma in cells per unit of coverage: Kindalive's {@code shadowBlur} is 7 css px
     * times coverage (sigma half that) on its README stage's 8.4 css px pitch.
     */
    static final float GLOW_SIGMA = 0.42f;
    /** The glow circle reaches the dot's radius plus this many sigmas, where the profile is 0. */
    static final float GLOW_REACH_SIGMAS = 3f;
    private static final float[] GLOW_STOPS = {0f, .1f, .2f, .3f, .4f, .5f, .6f, .7f, .8f, 1f};
    /** Coverage bands of {@link #GLOW_PROFILES}: below 0.25, 0.25 to 0.5, 0.5 to 0.75, above. */
    private static final float[] GLOW_BANDS = {0.25f, 0.5f, 0.75f};
    /**
     * The shadow's alpha at {@link #GLOW_STOPS} of the glow radius, for coverage 0.15, 0.375, 0.625
     * and 0.9: a disc of radius {@code 0.42 (0.72 + 0.42 lit)} blurred by a gaussian of sigma
     * {@code GLOW_SIGMA lit}, sampled numerically. A faint edge dot's shadow is nearly the dot
     * again; a full dot's spreads over its neighbours.
     */
    static final float[][] GLOW_PROFILES = {
        {1.0f, 1.0f, 0.9997f, 0.9956f, 0.965f, 0.8417f, 0.5749f, 0.2658f, 0.0747f, 0f},
        {0.9354f, 0.9095f, 0.8262f, 0.6802f, 0.4889f, 0.296f, 0.1468f, 0.0583f, 0.0183f, 0f},
        {0.7094f, 0.6726f, 0.5711f, 0.4298f, 0.2829f, 0.1607f, 0.0778f, 0.0318f, 0.0108f, 0f},
        {0.5249f, 0.4943f, 0.4122f, 0.3032f, 0.1956f, 0.11f, 0.0536f, 0.0225f, 0.0081f, 0f},
    };

    private final Paint litPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint unlitPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint[] glowPaints = new Paint[GLOW_PROFILES.length];
    private final int[] glowColors = new int[GLOW_STOPS.length];
    private int glowRgb = -1;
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
        for (int i = 0; i < glowPaints.length; i++) glowPaints[i] = new Paint(Paint.ANTI_ALIAS_FLAG);
        setColors(0x14FFFFFF, 0xFF8FD3FF);
    }

    /** Off and accent colours (ARGB) from the page's palette: onSurface at 8%, and primary. */
    public void setColors(int off, int accent) {
        unlitPaint.setColor(off);
        litPaint.setColor(accent | 0xFF000000);
        accentAlpha = Color.alpha(accent);
        setGlowColor(accent & 0x00FFFFFF);
        invalidate();
    }

    /** One unit-radius gradient per coverage band, in the accent; rebuilt only when it changes. */
    private void setGlowColor(int rgb) {
        if (rgb == glowRgb) return;
        glowRgb = rgb;
        for (int b = 0; b < GLOW_PROFILES.length; b++) {
            float[] profile = GLOW_PROFILES[b];
            for (int i = 0; i < glowColors.length; i++) {
                glowColors[i] = ((int) (profile[i] * 255f + 0.5f) << 24) | rgb;
            }
            glowPaints[b].setShader(new RadialGradient(0f, 0f, 1f, glowColors, GLOW_STOPS,
                    Shader.TileMode.CLAMP));
        }
    }

    static int glowBand(float lit) {
        int b = 0;
        while (b < GLOW_BANDS.length && lit >= GLOW_BANDS[b]) b++;
        return b;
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
        float reach = GLOW_REACH_SIGMAS * GLOW_SIGMA * cell;
        for (int row = 0; row < BotRaster.ROWS; row++) {
            float cy = y0 + row * cell;
            for (int col = 0; col < BotRaster.COLS; col++) {
                float lit = cov[row * BotRaster.COLS + col];
                if (!(lit > LIT_MIN)) continue;
                lit = Math.min(1f, lit);
                float a = 0.22f + 0.78f * lit * glow;
                int alpha = (int) (Math.min(1f, a) * accentAlpha + 0.5f);
                float cx = x0 + col * cell;
                float dot = r * (0.72f + 0.42f * lit);
                float halo = dot + reach * lit;
                Paint gp = glowPaints[glowBand(lit)];
                gp.setAlpha(alpha);
                int saved = canvas.save();
                canvas.translate(cx, cy);
                canvas.scale(halo, halo);
                canvas.drawCircle(0f, 0f, 1f, gp);
                canvas.restoreToCount(saved);
                litPaint.setAlpha(alpha);
                canvas.drawCircle(cx, cy, dot, litPaint);
            }
        }
    }
}
