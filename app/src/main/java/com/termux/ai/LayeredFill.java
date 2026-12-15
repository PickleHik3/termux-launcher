package com.termux.ai;

import androidx.annotation.NonNull;

/**
 * The background of a Layered photo: the photo with the area behind the subject filled by spreading
 * the surrounding pixels inward. No model. A push-pull pyramid: known pixels are averaged down level
 * by level (each cell the mean of the known pixels under it), then on the way back up every cell
 * with no known pixel takes the smooth (bilinear) value of the level above, and the pixels of the
 * hole take it from the first level. The hole is the mask widened by {@link #growPx} first, so no
 * fringe of the subject survives.
 *
 * <p>Cost: linear in pixels (each level is a quarter of the one below). Memory for {@code n}
 * pixels, beyond the input: the output {@code int[n]}, the hole flags {@code byte[n]} and, until
 * the pyramid is built, one more {@code byte[n]} of scratch, then two arrays per level above the
 * first (sums {@code float[3 * m]} and weights {@code float[m]}), 16 bytes per cell, about 5.4
 * bytes per input pixel in all. Peak about 10.4 bytes per pixel beyond the input (about 16 MB
 * for a 1024x1536 picture), and at most {@code 3 + 2 * levels} arrays, {@code levels} being
 * {@code ceil(log2(longer side))}. Everything is released when the call returns.
 */
public final class LayeredFill {
    /**
     * A mask value above this is the subject: the low level the saved (hardened) mask is cut at.
     * Only {@link #fill(int[], byte[], int, int)}, the way before the matte, reads it; a Layered
     * photo is filled behind its matte now ({@link LayeredLayers}).
     */
    static final int MASK_THRESHOLD = LayeredMath.HARDEN_LOW_VALUE;
    /**
     * The least the mask is widened by, in pixels in every direction, before it is filled, the way
     * before the matte: a photo made then still has a background filled this far out, so the
     * pictures' patch keeps reaching it ({@code LayeredPhotoPictures#patchGrowPx}).
     */
    public static final int GROW_PX = 4;
    /** The share of the picture's longer side the mask is widened by when that is more than {@link #GROW_PX}. */
    static final float GROW_FRACTION = 0.004f;

    private LayeredFill() {}

    /** How far the hole is widened for a picture of {@code w x h}: {@link #GROW_FRACTION} of the longer side, at least {@link #GROW_PX}. */
    public static int growPx(int w, int h) {
        return Math.max(GROW_PX, Math.round(GROW_FRACTION * Math.max(w, h)));
    }

    /**
     * Fills the subject's area of {@code argb} ({@code w x h}, packed ARGB). {@code mask} is a grey
     * plane of the same size, white = subject, as {@link LayeredMath#harden} leaves it: the hole is
     * where it is above {@link #MASK_THRESHOLD}, widened by {@link #growPx}, so a pixel is either
     * the input's or filled, never a blend. Pixels outside the widened hole
     * come out unchanged; the rest come out opaque and filled from their surroundings. With nothing
     * masked, or nothing left to spread from, the result is a copy of the input. A new array.
     */
    @NonNull
    static int[] fill(@NonNull int[] argb, @NonNull byte[] mask, int w, int h) {
        int n = w * h;
        if (argb.length < n || mask.length < n) throw new IllegalArgumentException("pictures shorter than " + w + "x" + h);
        byte[] hole = new byte[n];
        int masked = 0;
        for (int i = 0; i < n; i++) {
            if ((mask[i] & 0xFF) > MASK_THRESHOLD) {
                hole[i] = 1;
                masked++;
            }
        }
        if (masked == 0) {
            int[] out = new int[n];
            System.arraycopy(argb, 0, out, 0, n);
            return out;
        }
        grow(hole, w, h, growPx(w, h));
        return fillHole(argb, hole, w, h);
    }

    /**
     * {@code argb} ({@code w x h}) with every pixel whose {@code hole} flag is 1 filled from the
     * pixels around the hole, and every other pixel as it was: the push-pull this class describes.
     * With no hole, or nothing outside it to spread from, a copy. A new array; {@code hole} is
     * only read.
     */
    @NonNull
    static int[] fillHole(@NonNull int[] argb, @NonNull byte[] hole, int w, int h) {
        int n = w * h;
        if (argb.length < n || hole.length < n) throw new IllegalArgumentException("pictures shorter than " + w + "x" + h);
        int[] out = new int[n];
        System.arraycopy(argb, 0, out, 0, n);
        int known = 0;
        for (int i = 0; i < n; i++) {
            if (hole[i] == 0) known++;
        }
        if (known == 0 || known == n) return out;
        // The pyramid: level k (k >= 1) holds the sums and weights of the known pixels under each cell.
        int levels = 0;
        for (int size = Math.max(w, h); size > 1; size = (size + 1) / 2) levels++;
        float[][] sums = new float[levels + 1][];
        float[][] weights = new float[levels + 1][];
        int[] lw = new int[levels + 1];
        int[] lh = new int[levels + 1];
        lw[0] = w;
        lh[0] = h;
        for (int k = 1; k <= levels; k++) {
            lw[k] = (lw[k - 1] + 1) / 2;
            lh[k] = (lh[k - 1] + 1) / 2;
            sums[k] = new float[lw[k] * lh[k] * 3];
            weights[k] = new float[lw[k] * lh[k]];
        }
        pullFirst(argb, hole, w, h, sums[1], weights[1], lw[1]);
        for (int k = 2; k <= levels; k++) {
            pull(sums[k - 1], weights[k - 1], lw[k - 1], lh[k - 1], sums[k], weights[k], lw[k]);
        }
        // Top down: sums become averages; a cell with nothing known takes the level above's.
        average(sums[levels], weights[levels]);
        for (int k = levels - 1; k >= 1; k--) {
            float[] s = sums[k];
            float[] wt = weights[k];
            for (int y = 0; y < lh[k]; y++) {
                for (int x = 0; x < lw[k]; x++) {
                    int c = y * lw[k] + x;
                    if (wt[c] > 0f) {
                        s[c * 3] /= wt[c];
                        s[c * 3 + 1] /= wt[c];
                        s[c * 3 + 2] /= wt[c];
                    } else {
                        sample(sums[k + 1], lw[k + 1], lh[k + 1], x, y, s, c * 3);
                    }
                }
            }
        }
        float[] rgb = new float[3];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                if (hole[i] == 0) continue;
                sample(sums[1], lw[1], lh[1], x, y, rgb, 0);
                out[i] = 0xFF000000 | (clamp(rgb[0]) << 16) | (clamp(rgb[1]) << 8) | clamp(rgb[2]);
            }
        }
        return out;
    }

    private static int clamp(float v) {
        int r = Math.round(v);
        return r < 0 ? 0 : Math.min(r, 255);
    }

    /** Level 1 from the picture: the sums and counts of the known pixels in each 2x2 block. */
    private static void pullFirst(int[] argb, byte[] hole, int w, int h, float[] sums, float[] weights, int cw) {
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                if (hole[i] != 0) continue;
                int c = (y >> 1) * cw + (x >> 1);
                int p = argb[i];
                sums[c * 3] += (p >> 16) & 0xFF;
                sums[c * 3 + 1] += (p >> 8) & 0xFF;
                sums[c * 3 + 2] += p & 0xFF;
                weights[c] += 1f;
            }
        }
    }

    /** Level k from level k-1: each cell the sum of the four below it. */
    private static void pull(float[] lowS, float[] lowW, int lowCols, int lowRows, float[] s, float[] wt, int cols) {
        for (int y = 0; y < lowRows; y++) {
            for (int x = 0; x < lowCols; x++) {
                int low = y * lowCols + x;
                if (lowW[low] <= 0f) continue;
                int c = (y >> 1) * cols + (x >> 1);
                s[c * 3] += lowS[low * 3];
                s[c * 3 + 1] += lowS[low * 3 + 1];
                s[c * 3 + 2] += lowS[low * 3 + 2];
                wt[c] += lowW[low];
            }
        }
    }

    private static void average(float[] s, float[] wt) {
        for (int c = 0; c < wt.length; c++) {
            if (wt[c] > 0f) {
                s[c * 3] /= wt[c];
                s[c * 3 + 1] /= wt[c];
                s[c * 3 + 2] /= wt[c];
            }
        }
    }

    /** The bilinear value at the centre of child pixel ({@code x}, {@code y}) of a parent level of averages. */
    private static void sample(float[] parent, int pw, int ph, int x, int y, float[] out, int at) {
        float fx = Math.max(0f, Math.min(x * 0.5f - 0.25f, pw - 1));
        float fy = Math.max(0f, Math.min(y * 0.5f - 0.25f, ph - 1));
        int x0 = (int) fx;
        int y0 = (int) fy;
        int x1 = Math.min(x0 + 1, pw - 1);
        int y1 = Math.min(y0 + 1, ph - 1);
        float wx = fx - x0;
        float wy = fy - y0;
        for (int ch = 0; ch < 3; ch++) {
            float top = parent[(y0 * pw + x0) * 3 + ch] * (1f - wx) + parent[(y0 * pw + x1) * 3 + ch] * wx;
            float bottom = parent[(y1 * pw + x0) * 3 + ch] * (1f - wx) + parent[(y1 * pw + x1) * 3 + ch] * wx;
            out[at + ch] = top * (1f - wy) + bottom * wy;
        }
    }

    /** Widens the 1s of {@code hole} by {@code radius} pixels each way (a square), in place, in two passes. */
    static void grow(byte[] hole, int w, int h, int radius) {
        byte[] tmp = new byte[hole.length];
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int count = 0;
            for (int x = 0; x < Math.min(radius, w); x++) count += hole[row + x];
            for (int x = 0; x < w; x++) {
                int add = x + radius;
                if (add < w) count += hole[row + add];
                int drop = x - radius - 1;
                if (drop >= 0) count -= hole[row + drop];
                tmp[row + x] = (byte) (count > 0 ? 1 : 0);
            }
        }
        for (int x = 0; x < w; x++) {
            int count = 0;
            for (int y = 0; y < Math.min(radius, h); y++) count += tmp[y * w + x];
            for (int y = 0; y < h; y++) {
                int add = y + radius;
                if (add < h) count += tmp[add * w + x];
                int drop = y - radius - 1;
                if (drop >= 0) count -= tmp[drop * w + x];
                hole[y * w + x] = (byte) (count > 0 ? 1 : 0);
            }
        }
    }
}
