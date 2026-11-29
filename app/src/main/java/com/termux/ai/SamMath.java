package com.termux.ai;

import androidx.annotation.NonNull;

/**
 * The pure half of tap-to-choose (SAM 2.1 Tiny): the point a tap becomes for the mask decoder,
 * the choice among the decoder's three masks, and the half floats the encoder's features are kept
 * in between taps ({@link SamEmbedding}).
 *
 * <p>The decoder takes the tap as a {@code [1, 2, 256]} prompt encoded here rather than in the
 * graph: the model's constants file ({@code prompt_encode_const.bin}, 768 little-endian floats)
 * holds the positional matrix {@code [2, 128]}, the positive point's embedding {@code [256]} and
 * the padding point's {@code [256]}, in that order. The encoder sees the whole photo resized to
 * 1024 x 1024 (a stretch, not a letterbox: the model card's preprocessing and SAM 2's own), so a
 * tap at {@code (u, v)} (0..1 of the photo) is {@code (1024 u, 1024 v)} in model space. As the
 * model card and SAM 2's prompt encoder do, the point moves to its pixel's centre:
 * {@code c = 2 ((1024 (u, v) + 0.5) / 1024) - 1}; the token is {@code sin, cos} of
 * {@code 2 pi c . posmat} plus the positive embedding, and the second token is the padding point
 * (SAM 2 zeroes a padding point's positional part and adds its "not a point" embedding).</p>
 */
public final class SamMath {
    /** The side of the square the encoder sees the photo at, and the tap's model space. */
    public static final int MODEL_SIDE = 1024;
    /** Floats in the decoder's constants file. */
    public static final int PROMPT_CONSTANTS = 768;
    /** Floats in one prompt token. */
    public static final int TOKEN = 256;
    private static final int HALF_TOKEN = TOKEN / 2;
    /** The prompt the decoder takes: two tokens. */
    public static final int PROMPT_FLOATS = 2 * TOKEN;

    private SamMath() {}

    /**
     * The decoder's sparse prompt for one positive tap at {@code (u, v)}, each 0..1 across the
     * photo (clamped).
     */
    @NonNull
    public static float[] sparsePrompt(@NonNull float[] constants, float u, float v) {
        if (constants.length != PROMPT_CONSTANTS) {
            throw new IllegalArgumentException("prompt constants: " + constants.length);
        }
        float cx = centred(u);
        float cy = centred(v);
        float[] out = new float[PROMPT_FLOATS];
        int positive = 2 * HALF_TOKEN;
        int padding = positive + TOKEN;
        for (int j = 0; j < HALF_TOKEN; j++) {
            double coord = 2.0 * Math.PI * (cx * constants[j] + cy * constants[HALF_TOKEN + j]);
            out[j] = (float) Math.sin(coord) + constants[positive + j];
            out[HALF_TOKEN + j] = (float) Math.cos(coord) + constants[positive + HALF_TOKEN + j];
        }
        System.arraycopy(constants, padding, out, TOKEN, TOKEN);
        return out;
    }

    /** The index of the highest score among the first {@code count} (the first on a tie; 0 for none). */
    public static int best(@NonNull float[] scores, int count) {
        int best = 0;
        for (int i = 1; i < Math.min(count, scores.length); i++) {
            if (scores[i] > scores[best]) best = i;
        }
        return best;
    }

    /**
     * The mask {@code index} of the decoder's {@code [n, side, side]} logits as a grey plane:
     * 255 where the logit is above 0, else 0.
     */
    @NonNull
    public static byte[] mask(@NonNull float[] logits, int index, int side) {
        int plane = side * side;
        int at = index * plane;
        if (index < 0 || at + plane > logits.length) throw new IllegalArgumentException("mask " + index);
        byte[] out = new byte[plane];
        for (int i = 0; i < plane; i++) out[i] = logits[at + i] > 0f ? (byte) 255 : 0;
        return out;
    }

    /** How many pixels of {@code mask} are set. */
    public static int covered(@NonNull byte[] mask) {
        int n = 0;
        for (byte b : mask) if (b != 0) n++;
        return n;
    }

    /** {@code u} (0..1 of the photo, clamped) as the prompt encoder's -1..1 coordinate, at its pixel's centre. */
    static float centred(float u) {
        return 2f * ((unit(u) * MODEL_SIDE + 0.5f) / MODEL_SIDE) - 1f;
    }

    private static float unit(float value) {
        if (Float.isNaN(value)) return 0.5f;
        return Math.max(0f, Math.min(1f, value));
    }

    // ---- Half floats --------------------------------------------------------------------------

    /** {@code value} as an IEEE half float, rounded to nearest even; overflow is infinity. */
    public static short toHalf(float value) {
        int bits = Float.floatToRawIntBits(value);
        int sign = (bits >>> 16) & 0x8000;
        int exp = (bits >>> 23) & 0xFF;
        int mant = bits & 0x7FFFFF;
        if (exp == 0xFF) return (short) (sign | 0x7C00 | (mant != 0 ? 0x200 : 0));
        int e = exp - 127 + 15;
        if (e >= 0x1F) return (short) (sign | 0x7C00);
        if (e <= 0) {
            if (e < -10) return (short) sign;
            mant |= 0x800000;
            int shift = 14 - e;
            int half = mant >> shift;
            int rem = mant & ((1 << shift) - 1);
            int mid = 1 << (shift - 1);
            if (rem > mid || (rem == mid && (half & 1) != 0)) half++;
            return (short) (sign | half);
        }
        int half = (e << 10) | (mant >> 13);
        int rem = mant & 0x1FFF;
        // A carry out of the mantissa moves the exponent up, as rounding should.
        if (rem > 0x1000 || (rem == 0x1000 && (half & 1) != 0)) half++;
        return (short) (sign | half);
    }

    /** The float an IEEE half float holds. */
    public static float toFloat(short half) {
        int bits = half & 0xFFFF;
        int sign = (bits & 0x8000) << 16;
        int exp = (bits >>> 10) & 0x1F;
        int mant = bits & 0x3FF;
        if (exp == 0) {
            if (mant == 0) return Float.intBitsToFloat(sign);
            float v = mant * (1f / (1 << 24));
            return sign != 0 ? -v : v;
        }
        if (exp == 0x1F) return Float.intBitsToFloat(sign | 0x7F800000 | (mant << 13));
        return Float.intBitsToFloat(sign | ((exp - 15 + 127) << 23) | (mant << 13));
    }
}
