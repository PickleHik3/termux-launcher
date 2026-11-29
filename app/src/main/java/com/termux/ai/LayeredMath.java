package com.termux.ai;

import androidx.annotation.NonNull;

/**
 * The array maths of a Layered photo's front, on 8-bit grey planes (white = near for a depth map,
 * white = front for a mask) so it runs and tests without Android: the depth cut, the default level
 * for it, whether a mask is empty, and a plane resampled to the picture's size. Nothing here keeps
 * a reference to its inputs.
 */
final class LayeredMath {
    /** The depth cut's edge is a ramp this wide in nearness (0..1): short, so the edge is soft and not a step. */
    static final float SOFT_BAND = 0.06f;
    /** A mask that covers less than this share of the picture is empty: there is no usable front. */
    static final float EMPTY_FRACTION = 0.005f;
    /** Below this gap between the means of the far and near classes the depth plane has no front to cut. */
    static final float MIN_SEPARATION = 0.15f;
    /** The level that cuts nothing: every nearness is at or below it. */
    static final float NO_FRONT_LEVEL = 1f;

    private LayeredMath() {}

    /**
     * The mask of the pixels nearer than {@code level} (0..1; 1 cuts nothing): 0 up to the level,
     * 1 from {@link #SOFT_BAND} above it, a straight ramp between. Returns a new plane, 0..255.
     */
    @NonNull
    static byte[] depthCut(@NonNull byte[] depth, float level) {
        float start = level < 0f ? 0f : Math.min(level, 1f);
        byte[] mask = new byte[depth.length];
        for (int i = 0; i < depth.length; i++) {
            float near = (depth[i] & 0xFF) / 255f;
            float m = (near - start) / SOFT_BAND;
            mask[i] = (byte) Math.round((m <= 0f ? 0f : Math.min(m, 1f)) * 255f);
        }
        return mask;
    }

    /**
     * The level a depth plane is cut at when the user has not moved it: the threshold that best
     * splits its 256-bin histogram of nearness into a far and a near class (Otsu's), the middle of
     * the gap when the classes are separated by one. A plane whose two classes differ by less than
     * {@link #MIN_SEPARATION} in mean nearness has no front: {@link #NO_FRONT_LEVEL}.
     */
    static float defaultLevel(@NonNull byte[] depth) {
        long[] histogram = new long[256];
        for (byte b : depth) histogram[b & 0xFF]++;
        long total = depth.length;
        double sum = 0.0;
        for (int t = 0; t < 256; t++) sum += (double) t * histogram[t];
        double[] between = new double[255];
        double[] gaps = new double[255];
        double best = -1.0;
        long below = 0L;
        double sumBelow = 0.0;
        for (int t = 0; t < 255; t++) {
            below += histogram[t];
            sumBelow += (double) t * histogram[t];
            long above = total - below;
            if (below == 0L || above == 0L) {
                between[t] = -1.0;
                continue;
            }
            double far = sumBelow / below;
            double near = (sum - sumBelow) / above;
            between[t] = (double) below * above * (near - far) * (near - far);
            gaps[t] = (near - far) / 255.0;
            if (between[t] > best) best = between[t];
        }
        if (best <= 0.0) return NO_FRONT_LEVEL;
        int first = -1;
        int last = -1;
        double gap = 0.0;
        for (int t = 0; t < 255; t++) {
            if (between[t] >= best * (1.0 - 1e-9)) {
                if (first < 0) first = t;
                last = t;
                gap = gaps[t];
            }
        }
        if (gap < MIN_SEPARATION) return NO_FRONT_LEVEL;
        return (first + last) / 2f / 255f;
    }

    /** The share of the picture a mask covers, 0..1 (a soft mask counts by its values). */
    static float coverage(@NonNull byte[] mask) {
        if (mask.length == 0) return 0f;
        long sum = 0L;
        for (byte b : mask) sum += b & 0xFF;
        return (float) ((double) sum / (255.0 * mask.length));
    }

    /** True when the mask covers less than {@link #EMPTY_FRACTION} of the picture. */
    static boolean isEmpty(@NonNull byte[] mask) {
        return coverage(mask) < EMPTY_FRACTION;
    }

    /** A grey plane resampled bilinearly (pixel centres aligned) to another size; a new plane. */
    @NonNull
    static byte[] resizePlane(@NonNull byte[] src, int srcW, int srcH, int dstW, int dstH) {
        if (src.length < srcW * srcH) throw new IllegalArgumentException("plane shorter than " + srcW + "x" + srcH);
        byte[] out = new byte[dstW * dstH];
        float sx = (float) srcW / dstW;
        float sy = (float) srcH / dstH;
        for (int y = 0; y < dstH; y++) {
            float fy = Math.max(0f, Math.min((y + 0.5f) * sy - 0.5f, srcH - 1));
            int y0 = (int) fy;
            int y1 = Math.min(y0 + 1, srcH - 1);
            float wy = fy - y0;
            for (int x = 0; x < dstW; x++) {
                float fx = Math.max(0f, Math.min((x + 0.5f) * sx - 0.5f, srcW - 1));
                int x0 = (int) fx;
                int x1 = Math.min(x0 + 1, srcW - 1);
                float wx = fx - x0;
                float top = (src[y0 * srcW + x0] & 0xFF) * (1f - wx) + (src[y0 * srcW + x1] & 0xFF) * wx;
                float bottom = (src[y1 * srcW + x0] & 0xFF) * (1f - wx) + (src[y1 * srcW + x1] & 0xFF) * wx;
                out[y * dstW + x] = (byte) Math.round(top * (1f - wy) + bottom * wy);
            }
        }
        return out;
    }
}
