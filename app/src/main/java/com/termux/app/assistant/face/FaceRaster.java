package com.termux.app.assistant.face;

import static com.termux.app.assistant.face.FaceMorph.clamp;
import static com.termux.app.assistant.face.FaceMorph.ease;
import static com.termux.app.assistant.face.FaceMorph.window;

/**
 * Draws a {@link FaceParams} as LED coverage (the generator's {@code render}). Every cell is an
 * 8 x 8 lattice of samples; the eyes, mouth and extras are rasterized onto it as accent and white
 * layers, white wins over accent, and each cell averages its samples. The result is the
 * instantaneous coverage before {@link FaceLeds} persistence.
 *
 * <p>One instance serves one grid width. Scratch is allocated once here; {@link #render} allocates
 * nothing. Hero and mini differences (single-column eyes, two-dot thinking mouth, three meter
 * peaks, one thinking light) stay behind {@code width == 9}, as in the generator.
 */
public final class FaceRaster {
    /** Samples per cell axis. */
    public static final int SS = 8;
    private static final double TAU = 2 * Math.PI;

    public final int width;
    public final int height;
    /** Cells in an output array: {@code width * height}, row-major. */
    public final int cells;
    private final int cw;
    private final int ch;
    private final float[] xs;
    private final float[] ys;
    private final float[] acc;
    private final float[] wht;
    // Per-column terms of the mouth, the pleased-arc step and the eye curve.
    private final float[] colA;
    private final float[] colB;
    private final float[] colC;
    private final float[] colD;
    private final boolean[] colCap;
    private final double[] sparkPos = new double[2];

    public FaceRaster(int width) {
        this.width = width;
        this.height = FaceParams.heightOf(width);
        this.cells = width * height;
        cw = width * SS;
        ch = height * SS;
        xs = new float[cw];
        ys = new float[ch];
        for (int i = 0; i < cw; i++) xs[i] = (float) ((i + .5f) / SS - .5f);
        for (int i = 0; i < ch; i++) ys[i] = (float) ((i + .5f) / SS - .5f);
        acc = new float[cw * ch];
        wht = new float[cw * ch];
        colA = new float[cw];
        colB = new float[cw];
        colC = new float[cw];
        colD = new float[cw];
        colCap = new boolean[cw];
    }

    private static float edge(float distance) {
        float v = .5f - SS * distance;
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static double pulse(double age, double attack, double release) {
        if (age < attack) return ease(age / attack);
        return 1 - ease((age - attack) / release);
    }

    private void sparkPosition(double t) {
        double u = TAU * t / FacePoses.period(FaceState.THINKING);
        sparkPos[0] = .32 * Math.sin(u) + .13 * Math.sin(3 * u + FaceTimeline.PHASE[4]);
        sparkPos[1] = .22 + .22 * Math.sin(2 * u + FaceTimeline.PHASE[5]);
    }

    /**
     * Renders {@code p} at time {@code t} into {@code accent} and {@code white}, each
     * {@link #cells} long, row-major. {@code p.width} must equal this raster's width.
     */
    public void render(FaceParams p, double t, float[] accent, float[] white) {
        final boolean mini = width == FaceParams.MINI;
        java.util.Arrays.fill(acc, 0f);
        java.util.Arrays.fill(wht, 0f);
        double sleepPeriod = FacePoses.period(FaceState.ASLEEP);
        double sleepT = (t - p.sleepEpoch) / sleepPeriod;
        double breath = .5 - .5 * Math.cos(TAU * sleepT);
        double flutter = p.sleep * (mini ? .03 : .071)
                * pulse(FaceTimeline.mod(sleepT * sleepPeriod - 2.91, sleepPeriod), .10, .26);
        double energy = clamp(p.energy);
        double pleasedLid = 1 - Math.pow(1 - p.happy, 4);
        for (int j = 0; j < 2; j++) {
            double lid = j == 0 ? p.lidL : p.lidR;
            double aperture = (1 - lid) * (1 - pleasedLid);
            double openness = aperture * ease(energy / .38);
            double cx, cy, rx, ry, flat, pupil;
            if (mini) {
                cx = (j == 0 ? 2. : 6.) + .94 * p.followX + (j == 0 ? .43 : -.43) * lid;
                cy = 2.07 - .57 * openness;
                rx = 1.07 - .55 * openness;
                ry = .36 + openness * (.45 + .34 * energy);
                flat = .67 * (1 - openness);
                pupil = 0.;
            } else {
                cx = (j == 0 ? 4.5 : 11.5) + .17 * p.followX + (j == 0 ? -.5 : .5) * pleasedLid;
                cy = 6. - 1.5 * openness + .88 * p.followY;
                rx = 2.01 - .06 * openness + .34 * p.happy + .36 * lid;
                ry = .45 + .08 * lid + aperture * Math.max(0., 2.6 * energy - .45) + flutter * (1 - .22 * j);
                flat = (rx - .48) * (1 - openness);
                pupil = aperture * window(energy, .30, .60);
            }
            double px = cx - .49 + .70 * p.gazeX;
            double py = cy - .50 + .92 * p.gazeY;
            eye(cx, cy, rx, ry, flat, pleasedLid, p.happy, pupil, px, py);
        }

        double half, mcx, base, bend, radius, depth;
        if (mini) {
            half = .56 + (p.mouthWidth - 2.2) * 1.12;
            half = Math.max(.44, half - .46 * p.voice);
            mcx = 4 + (p.mouthX - 8) * .5;
            base = 4.55 + .43 * (p.mouthX - 8) - .44 * p.voice;
            bend = 1.57 * p.mood * (1 - .8 * p.voice);
            radius = .46;
            depth = 1.22 * p.jaw;
        } else {
            half = p.mouthWidth;
            mcx = p.mouthX;
            base = 9.53;
            bend = 1.6 * p.mood;
            radius = .51;
            depth = 2.16 * p.jaw;
        }
        if (p.meter < 1) mouth(1 - p.meter, mcx, base, half, bend, p.skew, depth, radius);
        if (p.meter > 0) {
            if (mini) {
                capsule(acc, p.meter, 1, 6, 7, 6, .48);
                for (int i = 1; i <= 5; i += 2) {
                    double peak = .24 + .55 * Math.max(0., p.bars[i] - .85);
                    capsule(acc, p.meter, i + 1, 6 - peak, i + 1, 6, .47);
                }
            } else {
                for (int i = 0; i < FaceParams.BAR_COUNT; i++) {
                    double length = Math.max(0., (p.bars[i] - .86) / 2);
                    double bx = 2 + 2 * i;
                    capsule(acc, p.meter, bx, 10 - length, bx, 10 + length, .50);
                }
            }
        }
        if (p.cheek != 0) {
            capsule(acc, .46 * p.cheek, 0, 8, 1, 8, .5);
            capsule(acc, .46 * p.cheek, 15, 8, 16, 8, .5);
        }
        if (p.brow != 0) {
            capsule(acc, p.brow, 10, 1.12, 11.7, .76, .45);
            capsule(acc, p.brow, 11.7, .76, 13, .9, .45);
        }
        if (p.spark != 0) {
            double clock = t - p.sparkEpoch;
            sparkPosition(clock);
            double dx = sparkPos[0];
            double dy = sparkPos[1];
            double u = TAU * clock / FacePoses.period(FaceState.THINKING);
            double twinkle = .76 + .15 * Math.cos(3 * u + FaceTimeline.PHASE[6])
                    + .09 * Math.cos(7 * u + FaceTimeline.PHASE[7]);
            if (mini) {
                ellipse(wht, p.spark * twinkle, 7 + .17 * dx, .08 + .15 * dy, .54, .48);
            } else {
                ellipse(wht, p.spark * twinkle, 15 + dx, dy, .62, .61);
                // Three lobes trail the light by 120 to 250 ms.
                lobe(p, clock, u, -1, 1, .12, .40);
                lobe(p, clock, u, 1, 1, .17, .34);
                lobe(p, clock, u, 0, 2, .25, .31);
            }
        }
        if (p.sleep != 0) {
            double g = p.sleep * (.78 + .22 * breath);
            capsule(acc, g, 13, 0, 15, 0, .43);
            capsule(acc, g, 15, 0, 13, 2, .43);
            capsule(acc, g, 13, 2, 15, 2, .43);
        }
        integrate(p.sleep, accent, white);
    }

    private void lobe(FaceParams p, double clock, double u, double ox, double oy, double lag, double gain) {
        sparkPosition(clock - lag);
        ellipse(acc, p.spark * gain * (.79 + .21 * Math.cos(3 * u - lag * 5)),
                15 + ox + sparkPos[0], oy + sparkPos[1], .53, .48);
    }

    /** White takes part of an eye, then each cell averages its samples; sleep dims and cools. */
    private void integrate(double sleep, float[] accent, float[] white) {
        float luminance = (float) (1 - sleep * .54);
        float coolness = (float) (.31 * sleep);
        float scale = 1f / (SS * SS);
        for (int cy = 0; cy < height; cy++) {
            for (int cx = 0; cx < width; cx++) {
                float sa = 0f;
                float sw = 0f;
                for (int sy = 0; sy < SS; sy++) {
                    int row = (cy * SS + sy) * cw + cx * SS;
                    for (int sx = 0; sx < SS; sx++) {
                        float w = wht[row + sx];
                        float a = acc[row + sx] - w;
                        if (a < 0f) a = 0f;
                        float neutral = coolness * a;
                        sa += (a - neutral) * luminance;
                        sw += (w + neutral) * luminance;
                    }
                }
                accent[cy * width + cx] = sa * scale;
                white[cy * width + cx] = sw * scale;
            }
        }
    }

    /** Eye ellipse into accent, and the white pupil glint where it overlaps the eye. */
    private void eye(double cx, double cy, double rx, double ry, double flat,
                     double pleasedLid, double happy, double pupil, double px, double py) {
        float fcx = (float) cx, fcy = (float) cy, frx = (float) rx, fry = (float) ry, fflat = (float) flat;
        float span = frx - fflat;
        float scale = Math.min(span, fry);
        boolean arc = pleasedLid != 0;
        for (int i = 0; i < cw; i++) {
            float x = xs[i];
            float adx = Math.abs(x - fcx);
            colA[i] = Math.max(0f, adx - fflat) / span;
            if (arc) {
                double steps = .5 * Math.tanh(24 * (adx - .5)) + .5 * Math.tanh(24 * (adx - 1.5));
                colB[i] = (float) (pleasedLid * (steps - 1.75) - .25 * happy);
            } else {
                colB[i] = 0f;
            }
        }
        float gcx = (float) px, gcy = (float) py;
        float gr = .61f;
        for (int sy = 0; sy < ch; sy++) {
            float y = ys[sy];
            int row = sy * cw;
            for (int sx = 0; sx < cw; sx++) {
                float ey = y - colB[sx];
                float dy = (ey - fcy) / fry;
                float dx = colA[sx];
                float e = edge((float) (Math.sqrt(dx * dx + dy * dy) - 1) * scale);
                if (e > acc[row + sx]) acc[row + sx] = e;
                if (pupil > 0.) {
                    float gx = (xs[sx] - gcx) / gr;
                    float gy = (y - gcy) / gr;
                    float g = edge((float) (Math.sqrt(gx * gx + gy * gy) - 1) * gr);
                    float v = (float) pupil * Math.min(e, g);
                    if (v > wht[row + sx]) wht[row + sx] = v;
                }
            }
        }
    }

    /** {@code dst = max(dst, gain * ellipse)} on the lattice. */
    private void ellipse(float[] dst, double gain, double cx, double cy, double rx, double ry) {
        float fcx = (float) cx, fcy = (float) cy, frx = (float) rx, fry = (float) ry;
        float scale = Math.min(frx, fry);
        float g = (float) gain;
        for (int sy = 0; sy < ch; sy++) {
            float dy = (ys[sy] - fcy) / fry;
            int row = sy * cw;
            for (int sx = 0; sx < cw; sx++) {
                float dx = Math.abs(xs[sx] - fcx) / frx;
                float v = g * edge((float) (Math.sqrt(dx * dx + dy * dy) - 1) * scale);
                if (v > dst[row + sx]) dst[row + sx] = v;
            }
        }
    }

    /** {@code dst = max(dst, gain * capsule)}: a round-ended segment of the given radius. */
    private void capsule(float[] dst, double gain, double ax, double ay, double bx, double by, double radius) {
        float fax = (float) ax, fay = (float) ay, fdx = (float) (bx - ax), fdy = (float) (by - ay);
        float inv = 1f / Math.max(fdx * fdx + fdy * fdy, 1e-8f);
        float r = (float) radius;
        float g = (float) gain;
        for (int sy = 0; sy < ch; sy++) {
            float y = ys[sy];
            int row = sy * cw;
            for (int sx = 0; sx < cw; sx++) {
                float x = xs[sx];
                float u = ((x - fax) * fdx + (y - fay) * fdy) * inv;
                u = u < 0f ? 0f : (u > 1f ? 1f : u);
                float ex = x - fax - u * fdx;
                float ey = y - fay - u * fdy;
                float v = g * edge((float) Math.sqrt(ex * ex + ey * ey) - r);
                if (v > dst[row + sx]) dst[row + sx] = v;
            }
        }
    }

    /** A filled strip between two parabolas with round end caps. */
    private void mouth(double gain, double cx, double base, double half, double bend, double skew,
                       double depth, double radius) {
        // colA top edge, colB bottom edge, colC 1/|top normal|, colD 1/|bottom normal|.
        for (int i = 0; i < cw; i++) {
            double x = xs[i];
            double t = Math.max(-1., Math.min(1., (x - cx) / half));
            double top = base + bend * (.5 - t * t) + skew * t;
            double s = Math.max(0., 1 - t * t);
            double bottom = top + depth * Math.pow(s, 1.18);
            double topSlope = (skew - 2 * bend * t) / half;
            double botSlope = topSlope - 2.36 * depth * t * Math.pow(s, .18) / half;
            colA[i] = (float) top;
            colB[i] = (float) bottom;
            colC[i] = (float) (1 / Math.sqrt(1 + topSlope * topSlope));
            colD[i] = (float) (1 / Math.sqrt(1 + botSlope * botSlope));
            colCap[i] = Math.abs(x - cx) > half;
        }
        float fcx = (float) cx, fhalf = (float) half, r = (float) radius, g = (float) gain;
        for (int sy = 0; sy < ch; sy++) {
            float y = ys[sy];
            int row = sy * cw;
            for (int sx = 0; sx < cw; sx++) {
                float d;
                if (colCap[sx]) {
                    float ex = Math.max(0f, Math.abs(xs[sx] - fcx) - fhalf);
                    float ey = y - colA[sx];
                    d = (float) Math.sqrt(ex * ex + ey * ey);
                } else {
                    d = Math.max((colA[sx] - y) * colC[sx], (y - colB[sx]) * colD[sx]);
                }
                float v = g * edge(d - r);
                if (v > acc[row + sx]) acc[row + sx] = v;
            }
        }
    }
}
