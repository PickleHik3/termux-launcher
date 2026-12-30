/*
 * Adapted from Kindalive (https://github.com/smithandrewjohn/kindalive),
 * expression/web_assets/face3d.js (drawMask).
 * Copyright (c) 2026 Andrew Smith. MIT License.
 */
package com.termux.app.assistant.face;

/**
 * The bot's face as coverage on a 36 x 30 LED grid: a {@link FacePose} goes in, {@code float[1080]} of 0..1 per
 * cell comes out (row-major). The face is small and close together, on a soft round head ({@link #head}), so it
 * reads as one face and not as parts laid out over the grid. Coverage is sampled on a 4 x 4 lattice per cell
 * against the shapes. One instance owns all its scratch; a render allocates nothing. Pure Java.
 */
public final class BotRaster {

    public static final int COLS = 36;
    public static final int ROWS = 30;
    public static final int CELLS = COLS * ROWS;

    static final float CX = FacePose.CX;
    /** The head: half its size, how far out it begins to fade and over how much, and its share of a look. */
    private static final float HEAD_RX = 12.2f, HEAD_RY = 11.6f, HEAD_FULL = 0.62f, HEAD_FADE = 0.5f;
    private static final float HEAD_DOWN = 0.4f, HEAD_LOOKS = 0.6f;
    private static final int LATTICE = 4;
    private static final float[] SUB = {0.125f, 0.375f, 0.625f, 0.875f};
    private static final int MOUTH_SEGMENTS = 16;
    private static final int MAX_SHAPES = 5 + FacePose.DOTS;
    private static final int MAX_POINTS = 2 * 2 + (MOUTH_SEGMENTS + 1);

    private static final int UPRIGHT = 0;
    private static final int CHAIN = 1;

    // One shape per slot: bounds, kind, and either an upright shape with round ends or a run of chain points.
    private final int[] kind = new int[MAX_SHAPES];
    private final float[] minX = new float[MAX_SHAPES], minY = new float[MAX_SHAPES];
    private final float[] maxX = new float[MAX_SHAPES], maxY = new float[MAX_SHAPES];
    private final float[] ecx = new float[MAX_SHAPES], ecy = new float[MAX_SHAPES];
    private final float[] erx = new float[MAX_SHAPES], ery = new float[MAX_SHAPES];
    private final float[] ecos = new float[MAX_SHAPES], esin = new float[MAX_SHAPES];
    /** Its lower lid: nothing of it is drawn below this y (curved up a little to the middle). */
    private final float[] lidY = new float[MAX_SHAPES];
    /** Its upper lid at the middle, and how much lower that is at its sides. */
    private final float[] topY = new float[MAX_SHAPES], topSag = new float[MAX_SHAPES];
    /** How strongly each shape shows; the strongest at a sample counts. */
    private final float[] strength = new float[MAX_SHAPES];
    private final int[] chainStart = new int[MAX_SHAPES], chainCount = new int[MAX_SHAPES];
    private final float[] chainHalfW = new float[MAX_SHAPES];
    private final float[] pts = new float[2 * MAX_POINTS];
    private int shapes;
    private int points;

    private int mouthStart;

    /** Fills {@code out[0 .. 1080)} with the coverage of {@code pose}. */
    void render(FacePose pose, float[] out) {
        buildShapes(pose);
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
        if (kind[i] == UPRIGHT) {
            float dx = px - ecx[i];
            float dy = py - ecy[i];
            float across = dx * ecos[i] + dy * esin[i], along = Math.abs(-dx * esin[i] + dy * ecos[i]);
            float u = across / erx[i];
            // Its ends are half circles, or less than that where it is hardly taller than wide.
            float straight = Math.max(0f, ery[i] - erx[i]), v = Math.max(0f, along - straight) / (ery[i] - straight);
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

    private void buildShapes(FacePose pose) {
        shapes = 0;
        points = 0;
        for (int i = 0; i < 2; i++) {
            addUpright(pose.eyeX[i], pose.eyeY, pose.eyeHalfWidth, pose.eyeHalfHeight, (float) Math.cos(pose.eyeTurn[i]),
                (float) Math.sin(pose.eyeTurn[i]), pose.lidY, pose.topY, pose.topSag, 1f);
            if (pose.browStrength <= 0f) continue;
            int start = points;
            addPoint(pose.brows[4 * i], pose.brows[4 * i + 1]);
            addPoint(pose.brows[4 * i + 2], pose.brows[4 * i + 3]);
            addChain(start, 2, FacePose.BROW_HALF_THICKNESS, pose.browStrength);
        }
        int start = points;
        mouthStart = start;
        for (int k = 0; k <= MOUTH_SEGMENTS; k++) {
            float t = k / (float) MOUTH_SEGMENTS;
            float u = 1f - t;
            addPoint(u * u * pose.mouthX0 + 2f * u * t * pose.mouthX1 + t * t * pose.mouthX2,
                    u * u * pose.mouthY0 + 2f * u * t * pose.mouthY1 + t * t * pose.mouthY0);
        }
        if (pose.mouthStrength > 0f) addChain(start, MOUTH_SEGMENTS + 1, pose.mouthHalfThickness, pose.mouthStrength);
        for (int i = 0; i < FacePose.DOTS; i++) {
            if (pose.dotStrength[i] > 0f) addUpright(pose.dotX[i], pose.dotY, FacePose.DOT_RADIUS, FacePose.DOT_RADIUS, 1f, 0f,
                Float.MAX_VALUE, -Float.MAX_VALUE, 0f, pose.dotStrength[i]);
        }
    }

    private void addPoint(float x, float y) {
        pts[2 * points] = x;
        pts[2 * points + 1] = y;
        points++;
    }

    private void addUpright(float cx, float cy, float rx, float ry, float cos, float sin, float lid, float top, float sag, float shown) {
        int i = shapes++;
        kind[i] = UPRIGHT;
        lidY[i] = lid;
        topY[i] = top;
        topSag[i] = sag;
        strength[i] = shown;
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
