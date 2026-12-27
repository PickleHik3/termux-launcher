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
 * {@code float[1080]} of 0..1 per cell come out (row-major). The muscles are Kindalive's; the face is
 * small and close together, on a soft round head ({@link #head}), so it reads as one face and not as
 * parts laid out over the grid. Nothing in it switches: a smile lifts the lower lid instead of turning
 * the eye into an arc, the upper lid falls to leave the eye's lower edge as a curve, a brow fades in by
 * how much it says, and the mouth is one line that thickens as it opens. Kindalive draws a brow's inner
 * end at the outer side, which makes its sad brows look angry; here they are the right way round.
 * Coverage is sampled on a 4 x 4 lattice per cell against the shapes. One instance owns all its
 * scratch; a render allocates nothing. Pure Java.
 */
public final class BotRaster {

    public static final int COLS = 36;
    public static final int ROWS = 30;
    public static final int CELLS = COLS * ROWS;

    static final float EYE_Y = 12.9f;
    static final float EYE_DX = 4.9f;
    static final float MOUTH_Y = 19.3f;
    static final float CX = COLS / 2f;
    private static final float EYE_HALF_WIDTH = 2.3f;
    /** An eye's half height with the lids together, and what fully open lids add. */
    private static final float EYE_LEAST = 1.75f, EYE_OPENS = 2.2f;
    /** A shut eye: how deep its curve is, and how far it lies under the open eye's middle. */
    private static final float SHUT_DEPTH = 2.1f, SHUT_DOWN = 0.9f;
    private static final float BROW_HALF_WIDTH = 2.1f, BROW_HALF_THICKNESS = 0.62f;
    /** The brow's middle over the eye's, for an eye about half open. */
    private static final float BROW_UP = 4.4f;
    private static final float MOUTH_HALF_WIDTH = 2.7f, MOUTH_HALF_THICKNESS = 0.72f;
    /** The head: half its size, how far out it begins to fade and over how much, and its share of a look. */
    private static final float HEAD_RX = 12.2f, HEAD_RY = 11.6f, HEAD_FULL = 0.62f, HEAD_FADE = 0.5f;
    private static final float HEAD_DOWN = 0.4f, HEAD_LOOKS = 0.6f;
    private static final int LATTICE = 4;
    private static final float[] SUB = {0.125f, 0.375f, 0.625f, 0.875f};
    private static final int MOUTH_SEGMENTS = 16;
    private static final int MAX_SHAPES = 5;
    private static final int MAX_POINTS = 2 * 2 + (MOUTH_SEGMENTS + 1);

    private static final int ELLIPSE = 0;
    private static final int CHAIN = 1;

    // One shape per slot: bounds, kind, and either an ellipse or a run of chain points.
    private final int[] kind = new int[MAX_SHAPES];
    private final float[] minX = new float[MAX_SHAPES], minY = new float[MAX_SHAPES];
    private final float[] maxX = new float[MAX_SHAPES], maxY = new float[MAX_SHAPES];
    private final float[] ecx = new float[MAX_SHAPES], ecy = new float[MAX_SHAPES];
    private final float[] erx = new float[MAX_SHAPES], ery = new float[MAX_SHAPES];
    private final float[] ecos = new float[MAX_SHAPES], esin = new float[MAX_SHAPES];
    /** An ellipse's lower lid: nothing of it is drawn below this y (curved up a little to the middle). */
    private final float[] lidY = new float[MAX_SHAPES];
    /** Its upper lid at the middle, and how much lower that is at the eye's sides. */
    private final float[] topY = new float[MAX_SHAPES], topSag = new float[MAX_SHAPES];
    /** How strongly each shape shows; the strongest at a sample counts. */
    private final float[] strength = new float[MAX_SHAPES];
    private final int[] chainStart = new int[MAX_SHAPES], chainCount = new int[MAX_SHAPES];
    private final float[] chainHalfW = new float[MAX_SHAPES];
    private final float[] pts = new float[2 * MAX_POINTS];
    private int shapes;
    private int points;

    // The last render's choices, read by tests.
    float eyeHalfHeight;
    float browStrength;
    float mouthHalfThickness;
    float mouthHalfWidth;
    int mouthStart;

    /**
     * Fills {@code out[0 .. 1080)} with the coverage of the face.
     *
     * @param m the twelve muscles in {@code MoodProjection} order
     * @param blink 0 open .. 1 shut
     * @param gx eye (and brow) offset in cells, sideways; the mouth follows by most of it
     * @param gy eye offset in cells, down; the brows and the mouth follow by most of it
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

    /**
     * Fills {@code out[0 .. 1080)} with the head: how far each cell is part of it, 1 in the middle and
     * fading to 0 at its rim, which has no edge. It turns after a look.
     */
    public static void head(float lookX, float lookY, float[] out) {
        for (int row = 0; row < ROWS; row++) {
            float dy = (row + 0.5f - ROWS / 2f - HEAD_LOOKS * lookY - HEAD_DOWN) / HEAD_RY;
            for (int col = 0; col < COLS; col++) {
                float dx = (col + 0.5f - CX - HEAD_LOOKS * lookX) / HEAD_RX;
                float k = 1f - ((float) Math.sqrt(dx * dx + dy * dy) - HEAD_FULL) / HEAD_FADE;
                k = k < 0f ? 0f : (k > 1f ? 1f : k);
                out[row * COLS + col] = k * k * (3f - 2f * k);
            }
        }
    }

    private float coverage(int col, int row, int mask) {
        float hits = 0f;
        for (int sy = 0; sy < LATTICE; sy++) {
            float py = row + SUB[sy];
            for (int sx = 0; sx < LATTICE; sx++) {
                float px = col + SUB[sx];
                float best = 0f;
                for (int i = 0; i < shapes; i++) {
                    if ((mask & (1 << i)) != 0 && strength[i] > best && inside(i, px, py)) best = strength[i];
                }
                hits += best;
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
            return u * u + v * v <= 1f && py <= lidY[i] + 0.05f * dx * dx && py >= topY[i] + topSag[i] * u * u;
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
        float smile = m[LIP_CORNER_PULL];
        float s = smile - m[LIP_CORNER_DEPRESS];
        float openK = Math.max(0.10f, Math.min(1.2f,
                0.52f + 0.55f * m[EYELID_UPPER_RAISE] - 0.55f * m[EYELID_LOWER_TIGHTEN]));
        eyeHalfHeight = mix(EYE_LEAST + EYE_OPENS * openK, SHUT_DEPTH, blink);
        float eyeY = EYE_Y + gy + SHUT_DOWN * blink;
        // The upper lid starts clear of the eye and falls to a curve just inside its lower edge.
        float top = eyeY + eyeHalfHeight * mix(-1.35f, 0.38f, blink);
        float sag = eyeHalfHeight * mix(0.5f, -0.95f, blink * blink);
        float lid = Math.max(0f, smile - 0.3f) * 0.9f * (1f - blink);
        float said = Math.max(m[BROW_LOWER], Math.max(m[BROW_INNER_RAISE], 0.8f * m[BROW_OUTER_RAISE]));
        browStrength = Math.max(0f, Math.min(1f, (said - 0.07f) / 0.16f)) * (1f - 0.6f * blink);
        for (int side = -1; side <= 1; side += 2) {
            float ex = CX + side * EYE_DX + gx;
            double rot = -side * m[BROW_LOWER] * 0.4;
            addEllipse(ex, eyeY, EYE_HALF_WIDTH * (1f + 0.12f * blink), eyeHalfHeight,
                    (float) Math.cos(rot), (float) Math.sin(rot),
                    lid > 0f ? eyeY + eyeHalfHeight * (1f - lid) : Float.MAX_VALUE, top, sag);
            if (browStrength > 0f) {
                int start = points;
                float by = EYE_Y - BROW_UP + 0.7f * gy;
                addPoint(ex - side * BROW_HALF_WIDTH, by + 1.7f * m[BROW_LOWER] - 1.7f * m[BROW_INNER_RAISE]);
                addPoint(ex + side * BROW_HALF_WIDTH, by - 0.9f * m[BROW_OUTER_RAISE] + 0.5f * m[BROW_INNER_RAISE]);
                addChain(start, 2, BROW_HALF_THICKNESS, browStrength);
            }
        }
        float jaw = m[JAW_OPEN];
        float opening = Math.max(0f, Math.min(1f, (jaw - 0.04f) / 0.12f));
        // It opens downwards, and draws in and loses its curve as it does.
        float open = Math.min(0.45f, opening * jaw);
        mouthHalfWidth = MOUTH_HALF_WIDTH * (1f - 0.3f * m[LIP_PUCKER]) * (1f - 1.1f * open);
        mouthHalfThickness = MOUTH_HALF_THICKNESS * (1f + opening * (0.4f + 4.6f * jaw));
        int start = points;
        mouthStart = start;
        float mx = CX + 0.8f * gx, my = MOUTH_Y + 0.75f * gy + 2.2f * open;
        float x0 = mx - mouthHalfWidth, x2 = mx + mouthHalfWidth, curve = s * (1f - 2f * open);
        float y0 = my - 1.2f * curve, yc = my + 4.4f * curve;
        for (int k = 0; k <= MOUTH_SEGMENTS; k++) {
            float t = k / (float) MOUTH_SEGMENTS;
            float u = 1f - t;
            addPoint(u * u * x0 + 2f * u * t * mx + t * t * x2,
                    u * u * y0 + 2f * u * t * yc + t * t * y0);
        }
        addChain(start, MOUTH_SEGMENTS + 1, mouthHalfThickness, 1f);
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private void addPoint(float x, float y) {
        pts[2 * points] = x;
        pts[2 * points + 1] = y;
        points++;
    }

    private void addEllipse(float cx, float cy, float rx, float ry, float cos, float sin, float lid, float top, float sag) {
        int i = shapes++;
        kind[i] = ELLIPSE;
        lidY[i] = lid;
        topY[i] = top;
        topSag[i] = sag;
        strength[i] = 1f;
        ecx[i] = cx; ecy[i] = cy; erx[i] = rx; ery[i] = ry; ecos[i] = cos; esin[i] = sin;
        float r = Math.max(rx, ry);
        minX[i] = cx - r; maxX[i] = cx + r; minY[i] = cy - r; maxY[i] = cy + r;
    }

    private void addChain(int start, int count, float halfW, float shown) {
        int i = shapes++;
        kind[i] = CHAIN;
        strength[i] = shown;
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
