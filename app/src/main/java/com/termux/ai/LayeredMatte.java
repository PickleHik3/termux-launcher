package com.termux.ai;

import androidx.annotation.NonNull;

/**
 * The front of a Layered photo as it is drawn: the mask a model, a depth cut or the taps gave
 * (small, its edge where the model's coarse grid put it) refined against the photo itself, so the
 * edge lies on the photo's own edges at the photo's own resolution. Pure array maths, no Android.
 *
 * <p>The refinement is a guided filter with the photo's colour as the guide (He, Sun and Tang,
 * "Guided Image Filtering", 2013), run on a coarse grid and carried up to the picture (He and Sun,
 * "Fast Guided Filter", 2015): in every window the mask is taken to be a linear function of the
 * colour, {@code q = a . I + b}; the coefficients are found where the mask is reliable on average,
 * so across an edge the mask follows the colour step, and in a flat region it stays the mask. The
 * coefficients are smooth, so they are found on a grid {@link #gridStep} times coarser than the
 * picture and sampled back up; only the last step, {@code a . I + b}, runs at full size. A last
 * curve ({@link #FLOOR}, {@link #CEILING}) drops the faint haze a window leaves around the
 * subject and makes its inside solid, keeping the edge's own ramp.</p>
 *
 * <p>The refinement may only move the edge, never invent or erase a region: at each pixel the
 * matte is held between the least and the most the given front holds within {@link #reachPx} of
 * it. Deep inside the front both are solid and the matte is solid; far outside both are zero; only
 * in the band round the given edge does the photo decide. So the grain of a busy subject or a
 * colour it shares with the sky beyond the band cannot thin it out.</p>
 *
 * <p>Where a window holds no colour edge to follow (a dark coat on a dark sky), the filter can only
 * blur the front it was given into a wide feather. There the front's own edge is kept instead: each
 * window's trust in the photo is its colour variance against {@link #TRUST_VARIANCE}, and the matte
 * is the filter's answer and the given front mixed by that trust.</p>
 *
 * <p>Cost for a picture of {@code n} pixels on a grid of {@code m = n / step^2}: about 21 grid planes
 * of floats (84 bytes a grid pixel, about 10 MB for a 2048 x 922 picture on a 512 x 231 grid), two
 * planes of the front's size for its near least and most, and the output {@code byte[n]}; each
 * grid plane is visited a constant number of times (box sums are running sums), each front pixel
 * {@code 2 (2r + 1)} times for the least and most, and each picture pixel once, in the last of the
 * {@link #PASSES} passes; the earlier ones stay on the grid. Everything but the
 * output is released when {@link #refine} returns.</p>
 */
public final class LayeredMatte {
    /** The grid's longer side the coefficients are found on, at most. */
    static final int GRID_SIDE = 512;
    /** The window's radius on the grid, in grid pixels (on a 2048 picture, about 16 picture pixels). */
    static final int RADIUS = 4;
    /**
     * The guided filter's regulariser, on colours as 0..1: how much colour variation a window needs
     * before the mask follows it. Small, so a soft edge between two close colours still steers the
     * mask, and large enough that the grain of a flat sky does not.
     */
    static final float EPSILON = 2.5e-4f;
    /** The refined front at or below this share of full scale becomes 0: the haze round the subject. */
    static final float FLOOR = 0.12f;
    /** At or above this share it becomes 255: the subject's inside is solid. */
    static final float CEILING = 0.88f;
    /**
     * How far the photo may move the given edge, as a share of the picture's longer side (about 16
     * pixels on a 2048 picture): a model's edge on its coarse grid is off by a few of its own cells.
     */
    static final float REACH_SHARE = 0.008f;
    /**
     * The colour variance (summed over the three channels, colours 0..1) at which a window trusts
     * the photo and the given front equally; more trusts the photo, less the front. Four times
     * {@link #EPSILON} summed over the channels: an edge the filter follows well is trusted.
     */
    static final float TRUST_VARIANCE = 3f * 4f * EPSILON;
    /** ...and never less than this many of the front's own pixels, for a front far coarser than the picture. */
    static final int REACH_FRONT_PX = 2;

    private LayeredMatte() {}

    /**
     * How far, in the front's own pixels, the matte may stand from the edge of a {@code fw x fh}
     * front over a {@code w x h} picture: {@link #REACH_SHARE} of the picture, at least
     * {@link #REACH_FRONT_PX}.
     */
    static int reachPx(int w, int h, int fw, int fh) {
        float scale = Math.max((float) fw / w, (float) fh / h);
        int reach = (int) Math.ceil(REACH_SHARE * Math.max(w, h) * scale);
        return Math.max(REACH_FRONT_PX, reach);
    }

    /** How much coarser than a {@code w x h} picture the grid is: the least step that keeps it within {@link #GRID_SIDE}. */
    static int gridStep(int w, int h) {
        int longer = Math.max(w, h);
        return Math.max(1, (longer + GRID_SIDE - 1) / GRID_SIDE);
    }

    /**
     * How many times the filter runs: the first pass's matte, on the grid alone, is the second's
     * front. A model's edge off by a few of its cells leaves the first pass halfway between the
     * edge it was given and the photo's; the second starts from there and lands on the photo's.
     */
    static final int PASSES = 2;

    /**
     * The matte of {@code front} ({@code fw x fh}, 0..255, white = front, any size of the photo's
     * shape) over the photo {@code argb} ({@code w x h}, packed ARGB): a new {@code w x h} plane,
     * 0..255. A front with nothing in it comes back all zero, without running the filter; the
     * filter runs only over {@link #regionOf} the front, since past it the matte is zero anyway.
     */
    @NonNull
    public static byte[] refine(@NonNull int[] argb, int w, int h, @NonNull byte[] front, int fw, int fh) {
        int n = w * h;
        check(w, h, fw, fh, front);
        if (argb.length < n) throw new IllegalArgumentException("photo shorter than " + w + "x" + h);
        byte[] out = new byte[n];
        int[] box = new int[4];
        if (!regionOf(front, fw, fh, w, h, box)) return out;
        int rw = box[2] - box[0];
        int rh = box[3] - box[1];
        int[] region = argb;
        if (rw != w || rh != h) {
            region = new int[rw * rh];
            for (int y = 0; y < rh; y++) System.arraycopy(argb, (box[1] + y) * w + box[0], region, y * rw, rw);
        }
        byte[] matte = refineRegion(region, rw, rh, box[0], box[1], w, h, front, fw, fh);
        for (int y = 0; y < rh; y++) System.arraycopy(matte, y * rw, out, (box[1] + y) * w + box[0], rw);
        return out;
    }

    /**
     * Where in a {@code w x h} picture the matte of {@code front} ({@code fw x fh}) can hold
     * anything, with the room the filter's windows read around it: {@code out} gets left, top,
     * right, bottom in picture pixels (right and bottom past the last). False, and {@code out}
     * untouched, when nothing is in front.
     */
    public static boolean regionOf(@NonNull byte[] front, int fw, int fh, int w, int h, @NonNull int[] out) {
        check(w, h, fw, fh, front);
        int left = fw, top = fh, right = 0, bottom = 0;
        for (int y = 0; y < fh; y++) {
            int base = y * fw;
            for (int x = 0; x < fw; x++) {
                if (front[base + x] == 0) continue;
                if (x < left) left = x;
                if (x >= right) right = x + 1;
                if (y < top) top = y;
                if (y >= bottom) bottom = y + 1;
            }
        }
        if (right <= left || bottom <= top) return false;
        int reach = reachPx(w, h, fw, fh) + 1;
        float sx = (float) w / fw;
        float sy = (float) h / fh;
        // Two window sums deep (the coefficients, then their average), and a cell for the sampling.
        int step = gridStep(w, h);
        int room = (2 * RADIUS + 1) * step;
        out[0] = Math.max(0, (int) Math.floor((left - reach) * sx) - room);
        out[1] = Math.max(0, (int) Math.floor((top - reach) * sy) - room);
        out[2] = Math.min(w, (int) Math.ceil((right + reach) * sx) + room);
        out[3] = Math.min(h, (int) Math.ceil((bottom + reach) * sy) + room);
        return out[2] > out[0] && out[3] > out[1];
    }

    /**
     * {@link #refine} over one region of the picture only: {@code region} ({@code rw x rh},
     * packed ARGB) is the part of a {@code w x h} picture whose top left is ({@code left},
     * {@code top}), and the answer is the matte over that part, {@code rw x rh}. The windows are
     * sized by the whole picture, so a region holding the room {@link #regionOf} leaves gets the
     * whole picture's matte but for where the grid's cells fall. Edit mode refines a front it
     * has just cut this way, over a photo decoded no larger than the screen shows it.
     */
    @NonNull
    public static byte[] refineRegion(@NonNull int[] region, int rw, int rh, int left, int top, int w, int h,
                                      @NonNull byte[] front, int fw, int fh) {
        check(w, h, fw, fh, front);
        if (rw <= 0 || rh <= 0 || left < 0 || top < 0 || left + rw > w || top + rh > h) {
            throw new IllegalArgumentException("region outside the picture");
        }
        if (region.length < rw * rh) throw new IllegalArgumentException("region shorter than " + rw + "x" + rh);
        byte[] out = new byte[rw * rh];
        if (!any(front, fw * fh)) return out;
        Grid grid = new Grid(region, rw, rh, gridStep(w, h));
        // What the front holds near each of its pixels: the matte stays between the two.
        int reach = reachPx(w, h, fw, fh);
        Band band = new Band(front, extreme(front, fw, fh, reach, false), extreme(front, fw, fh, reach, true), fw, fh,
            w, h, left, top);
        float[] p = grid.sampleFront(band);
        for (int pass = 1; pass < PASSES; pass++) p = grid.onGrid(grid.coefficients(p), band);
        grid.onPicture(grid.coefficients(p), region, band, out);
        return out;
    }

    private static void check(int w, int h, int fw, int fh, @NonNull byte[] front) {
        if (w <= 0 || h <= 0 || fw <= 0 || fh <= 0) throw new IllegalArgumentException("empty picture");
        if (front.length < fw * fh) throw new IllegalArgumentException("front shorter than " + fw + "x" + fh);
    }

    /** The finishing curve: {@link #FLOOR} and below to 0, {@link #CEILING} and above to 1. */
    private static float finish(float q) {
        float v = (q - FLOOR) / (CEILING - FLOOR);
        return v <= 0f ? 0f : Math.min(v, 1f);
    }

    /** The given front's least and most near each of its pixels, and how a picture pixel maps onto them. */
    private static final class Band {
        @NonNull final byte[] front;
        @NonNull final byte[] least;
        @NonNull final byte[] most;
        final int fw;
        final int fh;
        final float sx;
        final float sy;
        /** The region's top left in the picture: a region point plus these is a picture point. */
        final int left;
        final int top;

        Band(@NonNull byte[] front, @NonNull byte[] least, @NonNull byte[] most, int fw, int fh, int w, int h,
             int left, int top) {
            this.front = front;
            this.least = least;
            this.most = most;
            this.fw = fw;
            this.fh = fh;
            this.sx = (float) fw / w;
            this.sy = (float) fh / h;
            this.left = left;
            this.top = top;
        }

        /** The given front (0..1) at the region point ({@code x}, {@code y}), pixel centres at .5. */
        float frontAt(float x, float y) {
            float fx = Math.max(0f, Math.min((x + left) * sx - 0.5f, fw - 1));
            float fy = Math.max(0f, Math.min((y + top) * sy - 0.5f, fh - 1));
            int x0 = (int) fx;
            int y0 = (int) fy;
            return bilinear(front, fw, x0, Math.min(x0 + 1, fw - 1), y0, Math.min(y0 + 1, fh - 1), fx - x0, fy - y0);
        }

        /**
         * The matte at the region point ({@code x}, {@code y}) (pixel centres at .5): the filter's
         * {@code v} and the given front mixed by {@code trust}, held between the least and the most.
         */
        float hold(float v, float trust, float x, float y) {
            float fx = Math.max(0f, Math.min((x + left) * sx - 0.5f, fw - 1));
            float fy = Math.max(0f, Math.min((y + top) * sy - 0.5f, fh - 1));
            int x0 = (int) fx;
            int y0 = (int) fy;
            int x1 = Math.min(x0 + 1, fw - 1);
            int y1 = Math.min(y0 + 1, fh - 1);
            float wx = fx - x0;
            float wy = fy - y0;
            if (trust < 1f) v = v * trust + bilinear(front, fw, x0, x1, y0, y1, wx, wy) * (1f - trust);
            float lo = bilinear(least, fw, x0, x1, y0, y1, wx, wy);
            float hi = bilinear(most, fw, x0, x1, y0, y1, wx, wy);
            return v < lo ? lo : Math.min(v, hi);
        }
    }

    /**
     * The guide on the coarse grid, with what of the filter depends on the guide alone: each
     * window's mean colour and its regularised colour covariance, inverted. Made once per picture
     * and used by every pass.
     */
    private static final class Grid {
        final int w;
        final int h;
        final int step;
        final int gw;
        final int gh;
        @NonNull final float[] red;
        @NonNull final float[] green;
        @NonNull final float[] blue;
        @NonNull final float[] meanR;
        @NonNull final float[] meanG;
        @NonNull final float[] meanB;
        /** The inverse covariance's six distinct terms: 00, 01, 02, 11, 12, 22. */
        @NonNull final float[] i00;
        @NonNull final float[] i01;
        @NonNull final float[] i02;
        @NonNull final float[] i11;
        @NonNull final float[] i12;
        @NonNull final float[] i22;
        /** Each window's trust in the photo, 0..1 ({@link #TRUST_VARIANCE}). */
        @NonNull final float[] trust;
        @NonNull final float[] scratch;

        /** The guide is {@code argb}, {@code w x h}, on a grid {@code step} times coarser. */
        Grid(@NonNull int[] argb, int w, int h, int step) {
            this.w = w;
            this.h = h;
            this.step = step;
            gw = (w + step - 1) / step;
            gh = (h + step - 1) / step;
            int m = gw * gh;
            red = new float[m];
            green = new float[m];
            blue = new float[m];
            shrinkGuide(argb, w, h, step, gw, gh, red, green, blue);
            scratch = new float[Math.max(gw, gh)];
            meanR = box(red.clone(), gw, gh, scratch);
            meanG = box(green.clone(), gw, gh, scratch);
            meanB = box(blue.clone(), gw, gh, scratch);
            // The products' window means become the inverse's terms in place.
            i00 = box(product(red, red), gw, gh, scratch);
            i01 = box(product(red, green), gw, gh, scratch);
            i02 = box(product(red, blue), gw, gh, scratch);
            i11 = box(product(green, green), gw, gh, scratch);
            i12 = box(product(green, blue), gw, gh, scratch);
            i22 = box(product(blue, blue), gw, gh, scratch);
            trust = new float[m];
            for (int i = 0; i < m; i++) {
                float mr = meanR[i];
                float mg = meanG[i];
                float mb = meanB[i];
                float s00 = i00[i] - mr * mr + EPSILON;
                float s01 = i01[i] - mr * mg;
                float s02 = i02[i] - mr * mb;
                float s11 = i11[i] - mg * mg + EPSILON;
                float s12 = i12[i] - mg * mb;
                float s22 = i22[i] - mb * mb + EPSILON;
                float variance = Math.max(0f, s00 + s11 + s22 - 3f * EPSILON);
                trust[i] = variance / (variance + TRUST_VARIANCE);
                float c00 = s11 * s22 - s12 * s12;
                float c01 = s02 * s12 - s01 * s22;
                float c02 = s01 * s12 - s02 * s11;
                float det = s00 * c00 + s01 * c01 + s02 * c02;
                if (det > 1e-15f) {
                    float inv = 1f / det;
                    i00[i] = c00 * inv;
                    i01[i] = c01 * inv;
                    i02[i] = c02 * inv;
                    i11[i] = (s00 * s22 - s02 * s02) * inv;
                    i12[i] = (s01 * s02 - s00 * s12) * inv;
                    i22[i] = (s00 * s11 - s01 * s01) * inv;
                } else {
                    // A window with no colour to follow: the front passes through as it is.
                    i00[i] = i01[i] = i02[i] = i11[i] = i12[i] = i22[i] = 0f;
                }
            }
        }

        /** The front (0..1) at each cell's centre, from the band's front plane. */
        @NonNull
        float[] sampleFront(@NonNull Band band) {
            float[] p = new float[gw * gh];
            for (int gy = 0; gy < gh; gy++) {
                float cy = Math.min(h, gy * step + step * 0.5f);
                for (int gx = 0; gx < gw; gx++) {
                    float cx = Math.min(w, gx * step + step * 0.5f);
                    p[gy * gw + gx] = band.frontAt(cx, cy);
                }
            }
            return p;
        }

        /**
         * The window-averaged coefficients for front {@code p} on the grid: {@code a} (three
         * planes) and {@code b}, so that {@code q = a . I + b}. Spends {@code p}.
         */
        @NonNull
        float[][] coefficients(@NonNull float[] p) {
            int m = gw * gh;
            float[] rp = box(product(red, p), gw, gh, scratch);
            float[] gp = box(product(green, p), gw, gh, scratch);
            float[] bp = box(product(blue, p), gw, gh, scratch);
            float[] meanP = box(p, gw, gh, scratch);
            for (int i = 0; i < m; i++) {
                float mr = meanR[i];
                float mg = meanG[i];
                float mb = meanB[i];
                float mp = meanP[i];
                float c0 = rp[i] - mr * mp;
                float c1 = gp[i] - mg * mp;
                float c2 = bp[i] - mb * mp;
                float a0 = i00[i] * c0 + i01[i] * c1 + i02[i] * c2;
                float a1 = i01[i] * c0 + i11[i] * c1 + i12[i] * c2;
                float a2 = i02[i] * c0 + i12[i] * c1 + i22[i] * c2;
                rp[i] = a0;
                gp[i] = a1;
                bp[i] = a2;
                meanP[i] = mp - a0 * mr - a1 * mg - a2 * mb;
            }
            return new float[][] {box(rp, gw, gh, scratch), box(gp, gw, gh, scratch), box(bp, gw, gh, scratch),
                box(meanP, gw, gh, scratch)};
        }

        /** The matte on the grid itself, from each cell's mean colour, held and finished: the next pass's front. */
        @NonNull
        float[] onGrid(@NonNull float[][] ab, @NonNull Band band) {
            float[] a0 = ab[0];
            float[] a1 = ab[1];
            float[] a2 = ab[2];
            float[] b = ab[3];
            float[] q = new float[gw * gh];
            for (int gy = 0; gy < gh; gy++) {
                float cy = Math.min(h, gy * step + step * 0.5f);
                for (int gx = 0; gx < gw; gx++) {
                    int i = gy * gw + gx;
                    float cx = Math.min(w, gx * step + step * 0.5f);
                    float v = finish(a0[i] * red[i] + a1[i] * green[i] + a2[i] * blue[i] + b[i]);
                    q[i] = band.hold(v, trust[i], cx, cy);
                }
            }
            return q;
        }

        /** The matte at the picture's size: {@code a} and {@code b} sampled bilinearly between cell centres, held and finished. */
        void onPicture(@NonNull float[][] ab, @NonNull int[] argb, @NonNull Band band, @NonNull byte[] out) {
            float[] a0 = ab[0];
            float[] a1 = ab[1];
            float[] a2 = ab[2];
            float[] b = ab[3];
            float inv255 = 1f / 255f;
            for (int y = 0; y < h; y++) {
                float fy = Math.max(0f, Math.min((y + 0.5f) / step - 0.5f, gh - 1));
                int y0 = (int) fy;
                int y1 = Math.min(y0 + 1, gh - 1);
                float wy = fy - y0;
                int row0 = y0 * gw;
                int row1 = y1 * gw;
                int base = y * w;
                for (int x = 0; x < w; x++) {
                    float fx = Math.max(0f, Math.min((x + 0.5f) / step - 0.5f, gw - 1));
                    int x0 = (int) fx;
                    int x1 = Math.min(x0 + 1, gw - 1);
                    float wx = fx - x0;
                    float w00 = (1f - wx) * (1f - wy);
                    float w01 = wx * (1f - wy);
                    float w10 = (1f - wx) * wy;
                    float w11 = wx * wy;
                    int c00 = row0 + x0;
                    int c01 = row0 + x1;
                    int c10 = row1 + x0;
                    int c11 = row1 + x1;
                    int c = argb[base + x];
                    float q = (a0[c00] * w00 + a0[c01] * w01 + a0[c10] * w10 + a0[c11] * w11) * ((c >> 16) & 0xFF) * inv255
                        + (a1[c00] * w00 + a1[c01] * w01 + a1[c10] * w10 + a1[c11] * w11) * ((c >> 8) & 0xFF) * inv255
                        + (a2[c00] * w00 + a2[c01] * w01 + a2[c10] * w10 + a2[c11] * w11) * (c & 0xFF) * inv255
                        + b[c00] * w00 + b[c01] * w01 + b[c10] * w10 + b[c11] * w11;
                    float t = trust[c00] * w00 + trust[c01] * w01 + trust[c10] * w10 + trust[c11] * w11;
                    float v = band.hold(finish(q), t, x + 0.5f, y + 0.5f);
                    out[base + x] = (byte) Math.round(v * 255f);
                }
            }
        }
    }

    /** The front plane's value at a point between four of its pixels, 0..1. */
    private static float bilinear(@NonNull byte[] plane, int fw, int x0, int x1, int y0, int y1, float wx,
                                  float wy) {
        float top = (plane[y0 * fw + x0] & 0xFF) * (1f - wx) + (plane[y0 * fw + x1] & 0xFF) * wx;
        float bottom = (plane[y1 * fw + x0] & 0xFF) * (1f - wx) + (plane[y1 * fw + x1] & 0xFF) * wx;
        return (top * (1f - wy) + bottom * wy) / 255f;
    }

    /**
     * Each pixel of {@code plane} ({@code w x h}) replaced by the least ({@code most} false) or the
     * most of the square of radius {@code r} round it: rows then columns. A new plane.
     */
    @NonNull
    static byte[] extreme(@NonNull byte[] plane, int w, int h, int r, boolean most) {
        byte[] rows = new byte[w * h];
        for (int y = 0; y < h; y++) {
            int base = y * w;
            for (int x = 0; x < w; x++) {
                int best = most ? 0 : 255;
                int to = Math.min(w - 1, x + r);
                for (int i = Math.max(0, x - r); i <= to; i++) {
                    int v = plane[base + i] & 0xFF;
                    best = most ? Math.max(best, v) : Math.min(best, v);
                }
                rows[base + x] = (byte) best;
            }
        }
        byte[] out = new byte[w * h];
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                int best = most ? 0 : 255;
                int to = Math.min(h - 1, y + r);
                for (int j = Math.max(0, y - r); j <= to; j++) {
                    int v = rows[j * w + x] & 0xFF;
                    best = most ? Math.max(best, v) : Math.min(best, v);
                }
                out[y * w + x] = (byte) best;
            }
        }
        return out;
    }

    /** True when any of the first {@code n} values is not zero. */
    private static boolean any(@NonNull byte[] plane, int n) {
        for (int i = 0; i < n; i++) {
            if (plane[i] != 0) return true;
        }
        return false;
    }

    /** The mean colour (0..1 each) of the {@code step x step} picture pixels under each grid cell. */
    private static void shrinkGuide(@NonNull int[] argb, int w, int h, int step, int gw, int gh,
                                    @NonNull float[] red, @NonNull float[] green, @NonNull float[] blue) {
        float[] count = new float[gw * gh];
        for (int y = 0; y < h; y++) {
            int row = (y / step) * gw;
            int base = y * w;
            for (int x = 0; x < w; x++) {
                int cell = row + x / step;
                int c = argb[base + x];
                red[cell] += (c >> 16) & 0xFF;
                green[cell] += (c >> 8) & 0xFF;
                blue[cell] += c & 0xFF;
                count[cell] += 1f;
            }
        }
        for (int i = 0; i < count.length; i++) {
            float scale = count[i] > 0f ? 1f / (255f * count[i]) : 0f;
            red[i] *= scale;
            green[i] *= scale;
            blue[i] *= scale;
        }
    }

    @NonNull
    private static float[] product(@NonNull float[] one, @NonNull float[] other) {
        float[] out = new float[one.length];
        for (int i = 0; i < out.length; i++) out[i] = one[i] * other[i];
        return out;
    }

    /**
     * {@code plane} ({@code w x h}) replaced, in place, by the mean of the {@code 2r+1} square
     * window round each pixel ({@link #RADIUS}), the window cut at the picture's edge and the mean
     * taken over what is left of it. Rows then columns, as running sums over {@code scratch}.
     * Returns {@code plane}.
     */
    @NonNull
    static float[] box(@NonNull float[] plane, int w, int h, @NonNull float[] scratch) {
        int r = RADIUS;
        for (int y = 0; y < h; y++) {
            int base = y * w;
            System.arraycopy(plane, base, scratch, 0, w);
            float sum = 0f;
            int hi = Math.min(w - 1, r);
            for (int x = 0; x <= hi; x++) sum += scratch[x];
            for (int x = 0; x < w; x++) {
                int lo = x - r;
                int top = x + r;
                int count = Math.min(w - 1, top) - Math.max(0, lo) + 1;
                plane[base + x] = sum / count;
                if (top + 1 < w) sum += scratch[top + 1];
                if (lo >= 0) sum -= scratch[lo];
            }
        }
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) scratch[y] = plane[y * w + x];
            float sum = 0f;
            int hi = Math.min(h - 1, r);
            for (int y = 0; y <= hi; y++) sum += scratch[y];
            for (int y = 0; y < h; y++) {
                int lo = y - r;
                int top = y + r;
                int count = Math.min(h - 1, top) - Math.max(0, lo) + 1;
                plane[y * w + x] = sum / count;
                if (top + 1 < h) sum += scratch[top + 1];
                if (lo >= 0) sum -= scratch[lo];
            }
        }
        return plane;
    }
}
