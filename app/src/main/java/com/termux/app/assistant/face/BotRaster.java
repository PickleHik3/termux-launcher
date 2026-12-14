/*
 * Adapted from Kindalive (https://github.com/smithandrewjohn/kindalive),
 * expression/web_assets/face3d.js (drawMask).
 * Copyright (c) 2026 Andrew Smith. MIT License.
 */
package com.termux.app.assistant.face;

import static com.termux.app.assistant.mood.MoodProjection.BROW_INNER_RAISE;
import static com.termux.app.assistant.mood.MoodProjection.BROW_LOWER;
import static com.termux.app.assistant.mood.MoodProjection.BROW_OUTER_RAISE;
import static com.termux.app.assistant.mood.MoodProjection.EYELID_LOWER_TIGHTEN;
import static com.termux.app.assistant.mood.MoodProjection.EYELID_UPPER_RAISE;
import static com.termux.app.assistant.mood.MoodProjection.JAW_OPEN;
import static com.termux.app.assistant.mood.MoodProjection.LIP_CORNER_DEPRESS;
import static com.termux.app.assistant.mood.MoodProjection.LIP_CORNER_PULL;
import static com.termux.app.assistant.mood.MoodProjection.LIP_PUCKER;

/**
 * The bot's face as coverage on a 36 x 30 LED grid: twelve muscles, a blink and a gaze offset go in,
 * {@code float[1080]} of 0..1 per cell come out (row-major). The shapes are Kindalive's (eyes,
 * brows, mouth; 10-bot.md "Numbers ported"); coverage is sampled on a 4 x 4 lattice per cell against
 * the shapes instead of reading a canvas's antialiased alpha. One instance owns all its scratch; a
 * render allocates nothing. Pure Java.
 */
public final class BotRaster {

    public static final int COLS = 36;
    public static final int ROWS = 30;
    public static final int CELLS = COLS * ROWS;

    static final float EYE_Y = 10.5f;
    static final float EYE_DX = 7.6f;
    static final float MOUTH_Y = 21.5f;
    static final float CX = COLS / 2f;
    private static final int LATTICE = 4;
    private static final float[] SUB = {0.125f, 0.375f, 0.625f, 0.875f};
    private static final int ARC_SEGMENTS = 8;
    private static final int MOUTH_SEGMENTS = 16;
    private static final int MAX_SHAPES = 5;
    private static final int MAX_POINTS = 2 * (ARC_SEGMENTS + 1) + 2 * 2 + (MOUTH_SEGMENTS + 1);

    private static final int ELLIPSE = 0;
    private static final int CHAIN = 1;

    // One shape per slot: bounds, kind, and either an ellipse or a run of chain points.
    private final int[] kind = new int[MAX_SHAPES];
    private final float[] minX = new float[MAX_SHAPES], minY = new float[MAX_SHAPES];
    private final float[] maxX = new float[MAX_SHAPES], maxY = new float[MAX_SHAPES];
    private final float[] ecx = new float[MAX_SHAPES], ecy = new float[MAX_SHAPES];
    private final float[] erx = new float[MAX_SHAPES], ery = new float[MAX_SHAPES];
    private final float[] ecos = new float[MAX_SHAPES], esin = new float[MAX_SHAPES];
    private final int[] chainStart = new int[MAX_SHAPES], chainCount = new int[MAX_SHAPES];
    private final float[] chainHalfW = new float[MAX_SHAPES];
    private final float[] pts = new float[2 * MAX_POINTS];
    private int shapes;
    private int points;

    // The last render's choices, read by tests.
    float eyeHalfHeight;
    boolean happyEyes;
    boolean browsShown;
    boolean mouthStroked;
    float mouthHalfWidth;
    int mouthStart;

    /**
     * Fills {@code out[0 .. 1080)} with the coverage of the face.
     *
     * @param m the twelve muscles in {@code MoodProjection} order
     * @param blink 0 open .. 1 shut
     * @param gx eye (and brow) offset in cells, sideways
     * @param gy eye offset in cells, down; the brows follow by half
     */
    public void render(float[] m, float blink, float gx, float gy, float[] out) {
        buildShapes(m, blink, gx, gy);
        final int n = shapes;
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < COLS; col++) {
                int mask = 0;
                for (int i = 0; i < n; i++) {
                    if (col + 1 > minX[i] && col < maxX[i] && row + 1 > minY[i] && row < maxY[i]) {
                        mask |= 1 << i;
                    }
                }
                out[row * COLS + col] = mask == 0 ? 0f : coverage(col, row, mask);
            }
        }
    }

    private float coverage(int col, int row, int mask) {
        int hits = 0;
        for (int sy = 0; sy < LATTICE; sy++) {
            float py = row + SUB[sy];
            for (int sx = 0; sx < LATTICE; sx++) {
                float px = col + SUB[sx];
                for (int i = 0; i < shapes; i++) {
                    if ((mask & (1 << i)) != 0 && inside(i, px, py)) {
                        hits++;
                        break;
                    }
                }
            }
        }
        return hits / (float) (LATTICE * LATTICE);
    }

    private boolean inside(int i, float px, float py) {
        if (kind[i] == ELLIPSE) {
            float dx = px - ecx[i];
            float dy = py - ecy[i];
            float u = (dx * ecos[i] + dy * esin[i]) / erx[i];
            float v = (-dx * esin[i] + dy * ecos[i]) / ery[i];
            return u * u + v * v <= 1f;
        }
        float hw2 = chainHalfW[i] * chainHalfW[i];
        int start = chainStart[i];
        int last = start + chainCount[i] - 1;
        for (int p = start; p < last; p++) {
            float x0 = pts[2 * p], y0 = pts[2 * p + 1];
            float sx = pts[2 * p + 2] - x0, sy = pts[2 * p + 3] - y0;
            float len2 = sx * sx + sy * sy;
            float t = len2 > 0f ? ((px - x0) * sx + (py - y0) * sy) / len2 : 0f;
            t = t < 0f ? 0f : (t > 1f ? 1f : t);
            float qx = x0 + t * sx - px;
            float qy = y0 + t * sy - py;
            if (qx * qx + qy * qy <= hw2) return true;
        }
        return false;
    }

    private void buildShapes(float[] m, float blink, float gx, float gy) {
        shapes = 0;
        points = 0;
        float s = m[LIP_CORNER_PULL] - m[LIP_CORNER_DEPRESS];
        float openK = Math.max(0.10f, Math.min(1.2f,
                0.52f + 0.55f * m[EYELID_UPPER_RAISE] - 0.55f * m[EYELID_LOWER_TIGHTEN])) * (1f - blink);
        happyEyes = s > 0.34f && blink < 0.5f;
        browsShown = m[BROW_LOWER] > 0.18f || m[BROW_INNER_RAISE] > 0.28f || m[BROW_OUTER_RAISE] > 0.4f;
        eyeHalfHeight = Math.max(0.7f, 1.0f + 3.6f * openK);
        float eyeY = EYE_Y + gy;
        for (int side = -1; side <= 1; side += 2) {
            float ex = CX + side * EYE_DX + gx;
            if (happyEyes) {
                int start = points;
                float cy = eyeY + 1.8f;
                for (int k = 0; k <= ARC_SEGMENTS; k++) {
                    double a = Math.PI * (1.18 + 0.64 * k / ARC_SEGMENTS);
                    addPoint(ex + 4.0f * (float) Math.cos(a), cy + 4.0f * (float) Math.sin(a));
                }
                addChain(start, points - start, 1.1f);
            } else {
                double rot = side * m[BROW_LOWER] * 0.45;
                addEllipse(ex, eyeY, 3.3f, eyeHalfHeight, (float) Math.cos(rot), (float) Math.sin(rot));
            }
            if (browsShown) {
                int start = points;
                float by = EYE_Y - 5.2f + 0.5f * gy;
                addPoint(ex - side * 4f, by - 1.3f * m[BROW_OUTER_RAISE]);
                addPoint(ex + side * 3f, by + 2.6f * m[BROW_LOWER] - 1.6f * m[BROW_INNER_RAISE]);
                addChain(start, 2, 0.85f);
            }
        }
        float jaw = m[JAW_OPEN];
        mouthHalfWidth = 7.0f * (1f - 0.3f * m[LIP_PUCKER]);
        mouthStroked = !(jaw > 0.10f);
        if (!mouthStroked) {
            addEllipse(CX, MOUTH_Y + 1.6f * s, mouthHalfWidth, 1.4f + 5.6f * jaw, 1f, 0f);
        } else {
            int start = points;
            mouthStart = start;
            float x0 = CX - mouthHalfWidth, x2 = CX + mouthHalfWidth;
            float y0 = MOUTH_Y - 1.6f * s, yc = MOUTH_Y + 5.2f * s;
            for (int k = 0; k <= MOUTH_SEGMENTS; k++) {
                float t = k / (float) MOUTH_SEGMENTS;
                float u = 1f - t;
                addPoint(u * u * x0 + 2f * u * t * CX + t * t * x2,
                        u * u * y0 + 2f * u * t * yc + t * t * y0);
            }
            addChain(start, MOUTH_SEGMENTS + 1, 1.05f);
        }
    }

    private void addPoint(float x, float y) {
        pts[2 * points] = x;
        pts[2 * points + 1] = y;
        points++;
    }

    private void addEllipse(float cx, float cy, float rx, float ry, float cos, float sin) {
        int i = shapes++;
        kind[i] = ELLIPSE;
        ecx[i] = cx; ecy[i] = cy; erx[i] = rx; ery[i] = ry; ecos[i] = cos; esin[i] = sin;
        float r = Math.max(rx, ry);
        minX[i] = cx - r; maxX[i] = cx + r; minY[i] = cy - r; maxY[i] = cy + r;
    }

    private void addChain(int start, int count, float halfW) {
        int i = shapes++;
        kind[i] = CHAIN;
        chainStart[i] = start;
        chainCount[i] = count;
        chainHalfW[i] = halfW;
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (int p = start; p < start + count; p++) {
            x0 = Math.min(x0, pts[2 * p]);
            x1 = Math.max(x1, pts[2 * p]);
            y0 = Math.min(y0, pts[2 * p + 1]);
            y1 = Math.max(y1, pts[2 * p + 1]);
        }
        minX[i] = x0 - halfW; maxX[i] = x1 + halfW; minY[i] = y0 - halfW; maxY[i] = y1 + halfW;
    }

    /** The y of the mouth stroke's point {@code k} (0..16) in the last render; tests only. */
    float mouthPointY(int k) {
        return pts[2 * (mouthStart + k) + 1];
    }
}
