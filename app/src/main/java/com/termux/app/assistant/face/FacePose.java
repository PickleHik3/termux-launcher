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
 * Where the parts of the face are, "Soft" (ADR 0092): two upright eyes with round ends and a small smile, or three
 * dots in its place while it works. Twelve muscles, a blink, a look and how far it works go in; what comes out is in
 * the cells of {@link BotRaster}'s grid, which lights them, and {@link FieldFaceView} draws the same shapes with
 * smooth edges. Nothing in it switches: a smile lifts the lower lid instead of turning the eye into an arc, the
 * upper lid falls to leave the eye's lower edge as a curve, a brow fades in by how much it says, and the mouth is
 * one line that thickens as it opens. Kindalive draws a brow's inner end at the outer side, which makes its sad
 * brows look angry; here they are the right way round. Pure.
 */
final class FacePose {
    /** The face's middle across, and its eyes' down. */
    static final float CX = 18f, EYE_Y = 12.4f;
    static final float EYE_DX = 4f;
    static final float MOUTH_Y = EYE_Y + 8.7f;
    private static final float EYE_HALF_WIDTH = 2.05f;
    /** An eye's half height with the lids together, and what fully open lids add. */
    private static final float EYE_LEAST = 2.3f, EYE_OPENS = 3.6f;
    /** A shut eye: how deep its curve is, and how far it lies under the open eye's middle. */
    private static final float SHUT_DEPTH = 2.1f, SHUT_DOWN = 0.9f;
    private static final float BROW_HALF_WIDTH = 2f, BROW_UP = 6.2f;
    static final float BROW_HALF_THICKNESS = 0.62f;
    private static final float MOUTH_HALF_WIDTH = 5.25f, MOUTH_HALF_THICKNESS = 1.05f;
    /** How far the ends of a smile go up, and the point it is bent to down. */
    private static final float ENDS_UP = 1.45f, BENT_DOWN = 2.95f;
    /** Its smile when nothing pulls at its mouth, how much a pull up and one down add, and the most of it either way. */
    private static final float SMILES = 0.35f, SMILE_GAIN = 1.7f, SORRY_GAIN = 5.2f, MOST_SMILE = 1.2f, MOST_SORRY = -0.8f;
    /** An open mouth is a round one: how far it opens, and what is left of its half width then. */
    private static final float MOST_OPEN = 2.4f, OPEN_HALF_WIDTH = 4f;
    static final float DOT_DX = 4.4f, DOT_RADIUS = 1.6f, DOTS_DOWN = 0.8f;
    static final int DOTS = 3;
    /** The faintest of the three. */
    private static final float DOT_LEAST = 0.35f;

    /** Both eyes: their middles across, and the rest that is the same for both. */
    final float[] eyeX = new float[2];
    float eyeY, eyeHalfWidth, eyeHalfHeight;
    /** How far each eye leans, radians. */
    final float[] eyeTurn = new float[2];
    /** The lower lid: nothing of an eye shows below this. */
    float lidY;
    /** The upper lid at an eye's middle, and how much lower that is at the eye's sides. */
    float topY, topSag;
    /** The brows, each from its inner end to its outer, and how much of them shows. */
    final float[] brows = new float[8];
    float browStrength;
    /** The mouth from one end to the other, bent to a point; how thick it is, and how much of it shows. */
    float mouthX0, mouthX1, mouthX2, mouthY0, mouthY1, mouthHalfThickness, mouthStrength;
    /** The three dots in the mouth's place. */
    final float[] dotX = new float[DOTS], dotStrength = new float[DOTS];
    float dotY;

    /**
     * @param m the twelve muscles in {@code MoodProjection} order
     * @param blink 0 open .. 1 shut
     * @param gx eye (and brow) offset in cells, sideways; the mouth follows by most of it
     * @param gy eye offset in cells, down; the brows and the mouth follow by most of it
     * @param works 0 its mouth .. 1 the dots
     * @param round which of the dots is lit: 0 to 1, once over all three
     */
    void set(float[] m, float blink, float gx, float gy, float works, float round) {
        float smile = m[LIP_CORNER_PULL];
        float openK = Math.max(0.10f, Math.min(1.2f,
                0.52f + 0.55f * m[EYELID_UPPER_RAISE] - 0.55f * m[EYELID_LOWER_TIGHTEN]));
        eyeHalfWidth = EYE_HALF_WIDTH * (1f + 0.12f * blink);
        eyeHalfHeight = mix(EYE_LEAST + EYE_OPENS * openK, SHUT_DEPTH, blink);
        eyeY = EYE_Y + gy + SHUT_DOWN * blink;
        // The upper lid starts clear of the eye and falls to a curve just inside its lower edge.
        topY = eyeY + eyeHalfHeight * mix(-1.35f, 0.38f, blink);
        topSag = eyeHalfHeight * mix(0.35f, -0.95f, blink * blink);
        float lid = Math.max(0f, smile - 0.45f) * 0.8f * (1f - blink);
        lidY = lid > 0f ? eyeY + eyeHalfHeight * (1f - lid) : Float.MAX_VALUE;
        float said = Math.max(m[BROW_LOWER], Math.max(m[BROW_INNER_RAISE], 0.8f * m[BROW_OUTER_RAISE]));
        browStrength = Math.max(0f, Math.min(1f, (said - 0.22f) / 0.12f)) * (1f - 0.6f * blink);
        for (int i = 0; i < 2; i++) {
            int side = 2 * i - 1;
            eyeX[i] = CX + side * EYE_DX + gx;
            eyeTurn[i] = -side * m[BROW_LOWER] * 0.4f;
            float by = EYE_Y - BROW_UP + 0.7f * gy;
            brows[4 * i] = eyeX[i] - side * BROW_HALF_WIDTH;
            brows[4 * i + 1] = by + 1.7f * m[BROW_LOWER] - 1.7f * m[BROW_INNER_RAISE];
            brows[4 * i + 2] = eyeX[i] + side * BROW_HALF_WIDTH;
            brows[4 * i + 3] = by - 0.9f * m[BROW_OUTER_RAISE] + 0.5f * m[BROW_INNER_RAISE];
        }
        // It opens downwards to a round mouth, and draws in and loses its curve as it does.
        float open = Math.max(0f, Math.min(1f, (m[JAW_OPEN] - 0.04f) / 0.4f));
        mouthHalfThickness = mix(MOUTH_HALF_THICKNESS, MOST_OPEN, open);
        float halfWidth = mix(MOUTH_HALF_WIDTH, OPEN_HALF_WIDTH, open) * (1f - 0.3f * m[LIP_PUCKER]) - mouthHalfThickness;
        float pull = smile - m[LIP_CORNER_DEPRESS];
        float curve = Math.max(MOST_SORRY, Math.min(MOST_SMILE, SMILES + (pull > 0f ? SMILE_GAIN : SORRY_GAIN) * pull))
            * Math.max(0f, 1f - 1.8f * open);
        float down = 0.5f * open;
        float mx = CX + 0.8f * gx, my = MOUTH_Y + 0.75f * gy;
        mouthX0 = mx - halfWidth;
        mouthX1 = mx;
        mouthX2 = mx + halfWidth;
        mouthY0 = my + down - ENDS_UP * curve;
        mouthY1 = my + down + BENT_DOWN * curve;
        mouthStrength = 1f - works;
        dotY = my + DOTS_DOWN;
        for (int i = 0; i < DOTS; i++) {
            dotX[i] = mx + (i - 1) * DOT_DX;
            // Lit as the light comes by, and slowly out after it.
            float since = round - i / (float) DOTS;
            since -= (float) Math.floor(since);
            float lit = since < 0.12f ? since / 0.12f : Math.max(0f, 1f - (since - 0.12f) / 0.6f);
            dotStrength[i] = works * mix(DOT_LEAST, 1f, lit * lit * (3f - 2f * lit));
        }
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
