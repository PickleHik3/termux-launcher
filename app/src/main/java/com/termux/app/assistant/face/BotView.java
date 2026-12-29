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
 * {@link BotDirector}'s coverage: a lit dot is larger and in the accent, over a soft glow. Behind them
 * the head: its dots are a little larger and brighter than the sheet's and take some of the accent,
 * fading into the sheet at its rim. The dots stand still in their rows; only the light moves.
 *
 * <p>It covers the page down to just under the face and redraws alone, and only when the director delivers a frame or the sheet
 * moves. Lit dots and the head's are each drawn by strength in {@link #STEPS} runs of points;
 * {@link #onDraw} allocates nothing.
 */
final class BotView extends View implements BotDirector.Sink {

    static final float LIT_MIN = 0.06f;
    static final int STEPS = 8;
    /** A dot less than this much of the head is the sheet's; how bright the sheet is about there. */
    private static final float HEAD_MIN = 0.02f, SHEET_HERE = 1.5f;
    /** A lit dot's radius in cells, from faint to full, and its glow's as a multiple of it. */
    static final float LIT_RADIUS = 0.42f;
    static final float GLOW_RADIUS = 2.1f;
    static final float GLOW_ALPHA = 0.16f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DotSheetView sheet;
    private final float[] points = new float[2 * BotRaster.CELLS];
    /** The dots of the head in {@link #STEPS} steps, then the lit ones: where each step ends in {@link #points}. */
    private final int[] stepEnd = new int[2 * STEPS];
    /** Each dot's step, -1 for one like the sheet's. */
    private final byte[] stepOf = new byte[BotRaster.CELLS];
    @Nullable private float[] coverage, head;
    /** Where the small face's head has turned after its eyes, cells. */
    private float headX, headY;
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
    }

    /** Square for the TFT's cells, else round. */
    void setCap(Paint.Cap cap) {
        paint.setStrokeCap(cap);
        invalidate();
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
    public void onBotFrame(@NonNull float[] lit, @NonNull float[] round) {
        coverage = lit;
        head = round;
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
        java.util.Arrays.fill(stepEnd, 0);
        for (int c = 0; c < BotRaster.CELLS; c++) {
            float v = of(coverage, c), h = of(head, c);
            int step = v > LIT_MIN ? STEPS + step(v) : h > HEAD_MIN ? step(h) : -1;
            stepOf[c] = (byte) step;
            if (step >= 0) stepEnd[step]++;
        }
        sheet.drawPlain(canvas, dots, stepOf);
        int n = 0;
        for (int s = 0; s < stepEnd.length; s++) {
            int size = stepEnd[s];
            stepEnd[s] = n;
            n += size;
        }
        for (int c = 0; c < BotRaster.CELLS; c++) {
            if (stepOf[c] < 0) continue;
            int k = stepEnd[stepOf[c]]++;
            points[2 * k] = dots.x(c, at);
            points[2 * k + 1] = dots.y(c, at);
        }
        drawHead(canvas, at.cell);
        // A flat panel's cell has no beam to glow.
        if (!sheet.isSquare()) drawLit(canvas, at.cell, true);
        drawLit(canvas, at.cell, false);
    }

    /** A cell of one of the director's arrays as bright as the face is now. */
    private float of(@Nullable float[] cells, int c) {
        return cells == null ? 0f : cells[c] * light * shade;
    }

    private static int step(float v) {
        return Math.min(STEPS - 1, (int) (v * STEPS));
    }

    /** The dots that go with the face, wherever the water has them: large on the sheet, small in the window's corner. */
    private void drawInWater(Canvas canvas, DotSheet.Dots dots, DotWater water) {
        DotBatch out = sheet.batch();
        out.start(2 * BotRaster.CELLS);
        float between = sheet.between(), density = getResources().getDisplayMetrics().density;
        float home = sheet.place().cell, away = sheet.smallPlace().cell, still = away / (2.55f * density);
        boolean moving = water.moving();
        for (int c = 0; c < BotRaster.CELLS; c++) {
            if (!water.goes[c]) continue;
            float look = Math.max(0f, Math.min(1f, DotSheetView.mix(water.wasLook[c], water.look[c], between)));
            float x = DotSheetView.mix(water.wasX[c], water.x[c], between);
            float y = DotSheetView.mix(water.wasY[c], water.y[c], between);
            float cell = DotSheetView.mix(home, away, look), fast = moving ? water.speed(c) : 0f;
            // The small head turns a little after the eyes, and leans with the turn.
            float turn = headX * .011f * look;
            float rx = dots.gx[c] * cell, ry = dots.gy[c] * cell;
            x += headX * .9f * look * density * still - ry * turn;
            y += headY * 1.1f * look * density * still + rx * turn;
            float v = of(coverage, c), h = of(head, c);
            if (v > LIT_MIN) {
                v = (step(v) + .5f) / STEPS;
                float radius = LIT_RADIUS * cell * (0.72f + 0.42f * v) * (1f + .32f * look);
                if (!sheet.isSquare()) out.add(x, y, GLOW_RADIUS * radius, GLOW_ALPHA * v * (1f - .6f * fast), true);
                out.add(x, y, radius, (0.3f + 0.7f * v) * (1f - .3f * fast), true);
            } else {
                float alpha = DotSheetView.mix(sheet.restAlpha(dots, c), DotSheetView.smallAlpha(dots.gx[c], dots.gy[c]) * shade * light, look);
                float radius = DotSheetView.mix(sheet.restRadius(dots, c), .62f * density * still, look);
                DotSheetView.addUnlit(out, x, y, DotSheetView.mix(radius, DotSheetView.headRadius(cell), h),
                    DotSheetView.mix(alpha, DotSheetView.headAlpha(sheet.offColor()), h) + .1f * fast, h);
            }
        }
        out.draw(canvas, sheet.offColor(), accent);
    }

    /** The head's dots, each step between the sheet's own look and that of the head's middle. */
    private void drawHead(Canvas canvas, float cell) {
        int off = sheet.offColor(), from = 0;
        float plain = sheet.nearRadius(), alpha = (off >>> 24) / 255f * SHEET_HERE;
        for (int s = 0; s < STEPS; s++) {
            int end = stepEnd[s];
            if (end > from) {
                float h = (s + .5f) / STEPS;
                paint.setColor(androidx.core.graphics.ColorUtils.blendARGB(off | 0xFF000000, accent | 0xFF000000, DotSheetView.headTint(h)));
                paint.setAlpha(Math.round(255f * DotSheetView.mix(alpha, DotSheetView.headAlpha(off), h)));
                paint.setStrokeWidth(2f * DotSheetView.mix(plain, DotSheetView.headRadius(cell), h));
                canvas.drawPoints(points, 2 * from, 2 * (end - from), paint);
            }
            from = end;
        }
    }

    /** Every lit dot's glow, or every lit dot; a step starts where the one before ends. */
    private void drawLit(Canvas canvas, float cell, boolean glow) {
        int from = stepEnd[STEPS - 1];
        for (int s = 0; s < STEPS; s++) {
            int end = stepEnd[STEPS + s];
            if (end > from) {
                float v = (s + .5f) / STEPS;
                float radius = LIT_RADIUS * cell * (0.72f + 0.42f * v) * (glow ? GLOW_RADIUS : 1f);
                paint.setColor(accent);
                paint.setAlpha(Math.round(255f * (glow ? GLOW_ALPHA * v : 0.3f + 0.7f * v)));
                paint.setStrokeWidth(2f * radius);
                canvas.drawPoints(points, 2 * from, 2 * (end - from), paint);
            }
            from = end;
        }
    }
}
