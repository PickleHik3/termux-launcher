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

    /** Mask values at or below this share of full scale become 0 (faint haze: below a third, so it all vanishes). */
    static final float HARDEN_LOW = 0.34f;
    /**
     * Mask values at or above this share become 255. Half, not two thirds: the model's out-of-focus
     * parts come out mid-grey (0.5 to 0.8) and must be solid, while an antialiased edge pixel (anything
     * between the two levels) still comes out partly transparent, so the edge stays one or two pixels.
     */
    static final float HARDEN_HIGH = 0.50f;
    /** The mask value {@link #HARDEN_LOW} stands for (of 255, rounded): a hardened mask above it is the subject. */
    static final int HARDEN_LOW_VALUE = Math.round(HARDEN_LOW * 255f);
    /** A region of the hardened mask, or a hole in it, smaller than this share of the picture is dropped or closed. */
    static final float SPECK_FRACTION = 0.002f;
    /**
     * A region of the front smaller than this share of its largest goes behind: the main subject
     * keeps a peer of its size (two people, a rider and the horse apart), and the floating
     * particles, sparks and bokeh round it stay with the background (spec
     * {@code depth-redesign-2026-12-19}: they smeared the front of busy photos).
     */
    static final float MAIN_SHARE = 0.25f;
    /**
     * A subject model's mask is undecided when hardening would leave more than this share of the
     * picture partly transparent ({@link #undecidedShare}): the model found no subject it is sure
     * of, and its hardened mask is a patchwork the wallpaper clock shows through. Measured on pong,
     * 2026-12-11, over 13 masks: the model's good ones leave at most 0.052, its bad ones 0.109 or more.
     */
    static final float UNDECIDED_FRACTION = 0.08f;

    private static final int SPECKS = 0;
    private static final int HOLES = 1;

    private LayeredMath() {}

    /**
     * A decisive copy of a soft mask: 0 up to {@link #HARDEN_LOW}, 255 from {@link #HARDEN_HIGH}, a
     * straight ramp between, then the specks removed (regions of non-zero mask smaller than
     * {@link #SPECK_FRACTION} of the picture become 0) and the small holes closed (regions of
     * not-solid mask smaller than that share and not touching the picture's edge become 255), and
     * only the main subject left in front ({@link #MAIN_SHARE}). An all-zero result is an empty
     * front. Cost: linear, each pixel is visited a constant number of times (flood fills over an
     * {@code int[n]} queue); memory beyond the input is the output {@code byte[n]}, a {@code byte[n]}
     * of visited flags and the queue, 9 bytes per pixel.
     */
    @NonNull
    static byte[] harden(@NonNull byte[] mask, int w, int h) {
        int n = w * h;
        if (mask.length < n) throw new IllegalArgumentException("plane shorter than " + w + "x" + h);
        byte[] out = new byte[n];
        float span = HARDEN_HIGH - HARDEN_LOW;
        for (int i = 0; i < n; i++) {
            float m = ((mask[i] & 0xFF) / 255f - HARDEN_LOW) / span;
            out[i] = (byte) Math.round((m <= 0f ? 0f : Math.min(m, 1f)) * 255f);
        }
        int limit = Math.max(1, Math.round(SPECK_FRACTION * n));
        int[] queue = new int[n];
        regions(out, w, h, SPECKS, limit, queue);
        regions(out, w, h, HOLES, limit, queue);
        keepMainSubject(out, w, h, queue);
        return out;
    }

    /**
     * Leaves in front of {@code m} only the regions (4-connected, non-zero) at least
     * {@link #MAIN_SHARE} the size of the largest; the rest become 0. Two flood-fill passes in the
     * same scan order: the first measures each region, the second clears the small ones.
     */
    static void keepMainSubject(@NonNull byte[] m, int w, int h, @NonNull int[] queue) {
        int[] sizes = new int[16];
        int count = 0;
        int largest = 0;
        byte[] seen = new byte[m.length];
        for (int start = 0; start < m.length; start++) {
            if (seen[start] != 0 || !inRegion(m[start], SPECKS)) continue;
            int size = fill(m, w, h, start, seen, queue);
            if (count == sizes.length) sizes = java.util.Arrays.copyOf(sizes, count * 2);
            sizes[count++] = size;
            largest = Math.max(largest, size);
        }
        if (count < 2) return;
        float keep = MAIN_SHARE * largest;
        java.util.Arrays.fill(seen, (byte) 0);
        int region = 0;
        for (int start = 0; start < m.length; start++) {
            if (seen[start] != 0 || !inRegion(m[start], SPECKS)) continue;
            int size = fill(m, w, h, start, seen, queue);
            if (sizes[region++] < keep) {
                for (int q = 0; q < size; q++) m[queue[q]] = 0;
            }
        }
    }

    /** Flood-fills the non-zero region of {@code m} from {@code start} into {@code queue}; returns its size. */
    private static int fill(byte[] m, int w, int h, int start, byte[] seen, int[] queue) {
        int head = 0;
        int tail = 0;
        queue[tail++] = start;
        seen[start] = 1;
        while (head < tail) {
            int i = queue[head++];
            int x = i % w;
            int y = i / w;
            if (x > 0) tail = push(m, seen, queue, tail, i - 1, SPECKS);
            if (x < w - 1) tail = push(m, seen, queue, tail, i + 1, SPECKS);
            if (y > 0) tail = push(m, seen, queue, tail, i - w, SPECKS);
            if (y < h - 1) tail = push(m, seen, queue, tail, i + w, SPECKS);
        }
        return tail;
    }

    /**
     * The share of a soft mask's pixels that lie strictly between {@link #HARDEN_LOW} and
     * {@link #HARDEN_HIGH}: the ones {@link #harden}'s ramp leaves partly transparent. A decided
     * mask has them only along its subject's edge.
     */
    static float undecidedShare(@NonNull byte[] mask) {
        if (mask.length == 0) return 0f;
        int between = 0;
        for (byte b : mask) {
            float m = (b & 0xFF) / 255f;
            if (m > HARDEN_LOW && m < HARDEN_HIGH) between++;
        }
        return (float) between / mask.length;
    }

    /** True when the subject model that made {@code mask} found no subject it is sure of ({@link #UNDECIDED_FRACTION}). */
    static boolean isUndecided(@NonNull byte[] mask) {
        return undecidedShare(mask) > UNDECIDED_FRACTION;
    }

    /**
     * One pass of 4-connected flood fills over the pixels of one kind: for {@code SPECKS} those with a
     * non-zero value, which become 0 when the region is smaller than {@code limit}; for {@code HOLES}
     * those below 255, which become 255 when the region is smaller and does not touch the picture's edge.
     */
    private static void regions(byte[] m, int w, int h, int kind, int limit, int[] queue) {
        byte[] seen = new byte[m.length];
        for (int start = 0; start < m.length; start++) {
            if (seen[start] != 0 || !inRegion(m[start], kind)) continue;
            int head = 0;
            int tail = 0;
            queue[tail++] = start;
            seen[start] = 1;
            boolean edge = false;
            while (head < tail) {
                int i = queue[head++];
                int x = i % w;
                int y = i / w;
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) edge = true;
                if (x > 0) tail = push(m, seen, queue, tail, i - 1, kind);
                if (x < w - 1) tail = push(m, seen, queue, tail, i + 1, kind);
                if (y > 0) tail = push(m, seen, queue, tail, i - w, kind);
                if (y < h - 1) tail = push(m, seen, queue, tail, i + w, kind);
            }
            if (tail >= limit) continue;
            if (kind == SPECKS) {
                for (int q = 0; q < tail; q++) m[queue[q]] = 0;
            } else if (!edge) {
                for (int q = 0; q < tail; q++) m[queue[q]] = (byte) 255;
            }
        }
    }

    private static boolean inRegion(byte value, int kind) {
        int v = value & 0xFF;
        return kind == SPECKS ? v != 0 : v != 255;
    }

    private static int push(byte[] m, byte[] seen, int[] queue, int tail, int at, int kind) {
        if (seen[at] != 0 || !inRegion(m[at], kind)) return tail;
        seen[at] = 1;
        queue[tail] = at;
        return tail + 1;
    }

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
