/*
 * Adapted from Kindalive (https://github.com/smithandrewjohn/kindalive),
 * expression/web_assets/face3d.js (dot drawing).
 * Copyright (c) 2026 Andrew Smith. MIT License.
 */
package com.termux.app.assistant.face;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The dots of the sheet that make the face ({@link DotSheet#face}), drawn from a
 * {@link BotDirector}'s coverage: a lit dot is larger and in the accent, over a soft glow; the rest
 * look like the sheet round them. The dots move too: they lean the way the face looks and draw
 * together in a blink, so the face is the sheet's own and not a picture on it.
 *
 * <p>It covers the page down to just under the face and redraws alone, and only when the director delivers a frame or the sheet
 * moves. Lit dots are drawn by strength in {@link #STEPS} runs of points; {@link #onDraw}
 * allocates nothing.
 */
final class BotView extends View implements BotDirector.Sink {

    static final float LIT_MIN = 0.06f;
    static final int STEPS = 8;
    /** A lit dot's radius in cells, from faint to full, and its glow's as a multiple of it. */
    static final float LIT_RADIUS = 0.42f;
    static final float GLOW_RADIUS = 2.1f;
    static final float GLOW_ALPHA = 0.16f;
    /** The share of a look the dots carry; the rest moves over them ({@link BotDirector}). */
    static final float LEAN = 0.45f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DotSheetView sheet;
    private final float[] lit = new float[2 * BotRaster.CELLS];
    private final int[] stepEnd = new int[STEPS];
    private final byte[] stepOf = new byte[BotRaster.CELLS];
    private final float[] xs = new float[BotRaster.CELLS], ys = new float[BotRaster.CELLS];
    /** How much each dot follows a look, and a lid. */
    private final float[] near = new float[BotRaster.CELLS], lid = new float[BotRaster.CELLS];
    @Nullable private float[] coverage;
    /** Where the small face's head has turned after its eyes, cells. */
    private float headX, headY;
    private float leanX, leanY, blink;
    /** 1 with the face lit, 0 with its dots like any other's. */
    private float light = 1f;
    /** The same for a place with no room for a face ({@link DotSheetView#standAt}). */
    private float shade = 1f;
    private int accent = 0xFF8FD3FF;
    @Nullable private BotDirector director;

    BotView(@NonNull Context context, @NonNull DotSheetView sheet) {
        super(context);
        this.sheet = sheet;
        paint.setStrokeCap(Paint.Cap.ROUND);
        weigh(near, lid);
    }

    /** How much each dot of a face follows a look, and a lid. */
    static void weigh(@NonNull float[] near, @NonNull float[] lid) {
        for (int c = 0; c < BotRaster.CELLS; c++) {
            float gx = c % BotRaster.COLS + .5f - BotRaster.COLS / 2f;
            float gy = c / BotRaster.COLS + .5f - BotRaster.ROWS / 2f;
            double e2 = gx * gx / (16.5 * 16.5) + gy * gy / (14.6 * 14.6);
            near[c] = (float) Math.exp(-1.1 * e2);
            double ex = (gx - Math.signum(gx) * BotRaster.EYE_DX) / 4.4;
            double ey = (gy + BotRaster.ROWS / 2f - BotRaster.EYE_Y) / 4.4;
            lid[c] = (float) Math.exp(-ex * ex - ey * ey);
        }
    }

    void setAccent(int color) {
        accent = color;
        invalidate();
    }

    float light() { return light; }

    void setLight(float l) {
        light = l;
        invalidate();
    }

    @androidx.annotation.VisibleForTesting
    float shade() { return shade; }

    void setShade(float s) {
        if (shade == s) return;
        shade = s;
        invalidate();
    }

    void bind(@Nullable BotDirector d) {
        if (director == d) return;
        if (director != null) director.setSink(null);
        director = d;
        if (d != null) d.setSink(this);
    }

    @Override
    public void onBotFrame(@NonNull float[] cov, float lookX, float lookY, float shut) {
        coverage = cov;
        leanX = LEAN * lookX;
        leanY = LEAN * lookY;
        blink = shut;
        if (shade > 0f) invalidate();
    }

    @Override
    public void onBotHead(float x, float y) {
        headX = x;
        headY = y;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        DotSheet.Dots dots = sheet.faceDots();
        DotSheet.Place at = sheet.place();
        if (dots == null || !sheet.hasFace()) return;
        DotWater water = sheet.water();
        if (water != null) {
            drawInWater(canvas, dots, water);
            return;
        }
        float[] cov = coverage;
        float eyeRow = BotRaster.EYE_Y - BotRaster.ROWS / 2f;
        java.util.Arrays.fill(stepEnd, 0);
        for (int c = 0; c < BotRaster.CELLS; c++) {
            float dx = leanX * near[c];
            float dy = leanY * near[c] - (dots.gy[c] - eyeRow) * 0.4f * lid[c] * blink;
            xs[c] = dots.x(c, at) + dx * at.cell;
            ys[c] = dots.y(c, at) + dy * at.cell;
            float v = cov == null ? 0f : cov[c] * light * shade;
            int step = v > LIT_MIN ? Math.min(STEPS - 1, (int) (v * STEPS)) : -1;
            stepOf[c] = (byte) step;
            if (step >= 0) stepEnd[step]++;
        }
        sheet.drawUnlit(canvas, dots, xs, ys, stepOf);
        int n = 0;
        for (int s = 0; s < STEPS; s++) {
            int size = stepEnd[s];
            stepEnd[s] = n;
            n += size;
        }
        for (int c = 0; c < BotRaster.CELLS; c++) {
            if (stepOf[c] < 0) continue;
            int k = stepEnd[stepOf[c]]++;
            lit[2 * k] = xs[c];
            lit[2 * k + 1] = ys[c];
        }
        drawLit(canvas, at.cell, true);
        drawLit(canvas, at.cell, false);
    }

    /** The dots that go with the face, wherever the water has them: large on the sheet, small in the window's corner. */
    private void drawInWater(Canvas canvas, DotSheet.Dots dots, DotWater water) {
        DotBatch out = sheet.batch();
        out.start(2 * BotRaster.CELLS);
        float between = sheet.between(), density = getResources().getDisplayMetrics().density;
        float home = sheet.place().cell, away = sheet.smallPlace().cell, still = away / (2.55f * density);
        float eyeRow = BotRaster.EYE_Y - BotRaster.ROWS / 2f;
        boolean moving = water.moving();
        for (int c = 0; c < BotRaster.CELLS; c++) {
            if (!water.goes[c]) continue;
            float look = Math.max(0f, Math.min(1f, DotSheetView.mix(water.wasLook[c], water.look[c], between)));
            float x = DotSheetView.mix(water.wasX[c], water.x[c], between);
            float y = DotSheetView.mix(water.wasY[c], water.y[c], between);
            float cell = DotSheetView.mix(home, away, look), fast = moving ? water.speed(c) : 0f;
            x += leanX * near[c] * cell;
            y += (leanY * near[c] - (dots.gy[c] - eyeRow) * 0.4f * lid[c] * blink) * cell;
            // The small head turns a little after the eyes, and leans with the turn.
            float turn = headX * .011f * look;
            float rx = dots.gx[c] * cell, ry = dots.gy[c] * cell;
            x += headX * .9f * look * density * still - ry * turn;
            y += headY * 1.1f * look * density * still + rx * turn;
            float v = coverage == null ? 0f : coverage[c] * light * shade;
            if (v > LIT_MIN) {
                v = (Math.min(STEPS - 1, (int) (v * STEPS)) + .5f) / STEPS;
                float radius = LIT_RADIUS * cell * (0.72f + 0.42f * v) * (1f + .32f * look);
                out.add(x, y, GLOW_RADIUS * radius, GLOW_ALPHA * v * (1f - .6f * fast), true);
                out.add(x, y, radius, (0.3f + 0.7f * v) * (1f - .3f * fast), true);
            } else {
                float alpha = DotSheetView.mix(sheet.restAlpha(dots, c), DotSheetView.smallAlpha(dots.gx[c], dots.gy[c]) * shade * light, look);
                out.add(x, y, DotSheetView.mix(sheet.restRadius(dots, c), .62f * density * still, look), alpha + .1f * fast, false);
            }
        }
        out.draw(canvas, sheet.offColor(), accent);
    }

    /** Every lit dot's glow, or every lit dot; after the fill above a run starts where the one before ends. */
    private void drawLit(Canvas canvas, float cell, boolean glow) {
        int from = 0;
        for (int s = 0; s < STEPS; s++) {
            int end = stepEnd[s];
            if (end > from) {
                float v = (s + .5f) / STEPS;
                float radius = LIT_RADIUS * cell * (0.72f + 0.42f * v) * (glow ? GLOW_RADIUS : 1f);
                paint.setColor(accent);
                paint.setAlpha(Math.round(255f * (glow ? GLOW_ALPHA * v : 0.3f + 0.7f * v)));
                paint.setStrokeWidth(2f * radius);
                canvas.drawPoints(lit, 2 * from, 2 * (end - from), paint);
            }
            from = end;
        }
    }
}
