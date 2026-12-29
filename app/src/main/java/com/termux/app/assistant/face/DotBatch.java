package com.termux.app.assistant.face;

import android.graphics.Canvas;
import android.graphics.Paint;

import java.util.Arrays;

/**
 * Dots of any size and faintness drawn in few calls: each goes to the nearest of a set of sizes and
 * faintnesses, too close together to tell apart, and every such group is one run of points. Larger
 * groups are drawn first, so a dot's glow lies under every dot. Allocates only to grow.
 */
final class DotBatch {
    private static final int RADII = 30, ALPHAS = 40;
    private static final float RADIUS_LEAST_DP = .45f, ALPHA_LEAST = .012f;
    private static final float RADIUS_STEP = 1.105f;
    private static final float ALPHA_STEP = (float) Math.pow(1.0 / ALPHA_LEAST, 1.0 / (ALPHAS - 1));
    private static final double RADIUS_LOG = Math.log(RADIUS_STEP), ALPHA_LOG = Math.log(ALPHA_STEP);

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private final int[] ends = new int[2 * RADII * ALPHAS];
    private float[] xs = new float[0], ys = new float[0], points = new float[0];
    private short[] groups = new short[0];
    private int count;

    DotBatch(float density) {
        this.density = density;
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    void setCap(Paint.Cap cap) {
        paint.setStrokeCap(cap);
    }

    void start(int most) {
        count = 0;
        if (xs.length >= most) return;
        xs = new float[most];
        ys = new float[most];
        points = new float[2 * most];
        groups = new short[most];
    }

    /** A dot {@code radius} px large; one too faint to see is left out. */
    void add(float x, float y, float radius, float alpha, boolean accent) {
        if (alpha < ALPHA_LEAST || radius <= 0f) return;
        int r = (int) Math.round(Math.log(radius / (RADIUS_LEAST_DP * density)) / RADIUS_LOG);
        int a = (int) Math.round(Math.log(Math.min(1f, alpha) / ALPHA_LEAST) / ALPHA_LOG);
        r = Math.max(0, Math.min(RADII - 1, r));
        xs[count] = x;
        ys[count] = y;
        groups[count++] = (short) (((RADII - 1 - r) * ALPHAS + Math.min(ALPHAS - 1, a)) * 2 + (accent ? 1 : 0));
    }

    /** Draws what was added, in these two colours; their own alphas do not count. */
    void draw(Canvas canvas, int plain, int accent) {
        Arrays.fill(ends, 0);
        for (int i = 0; i < count; i++) ends[groups[i]]++;
        int n = 0;
        for (int g = 0; g < ends.length; g++) {
            int size = ends[g];
            ends[g] = n;
            n += size;
        }
        for (int i = 0; i < count; i++) {
            int k = ends[groups[i]]++;
            points[2 * k] = xs[i];
            points[2 * k + 1] = ys[i];
        }
        int from = 0;
        for (int g = 0; g < ends.length; g++) {
            if (ends[g] == from) continue;
            int level = g / 2;
            float radius = RADIUS_LEAST_DP * density * (float) Math.pow(RADIUS_STEP, RADII - 1 - level / ALPHAS);
            paint.setStrokeWidth(2f * radius * (paint.getStrokeCap() == Paint.Cap.SQUARE ? DotSheetView.SQUARE_SIZE : 1f));
            paint.setColor((g & 1) == 1 ? accent : plain);
            paint.setAlpha(Math.round(255f * ALPHA_LEAST * (float) Math.pow(ALPHA_STEP, level % ALPHAS)));
            canvas.drawPoints(points, 2 * from, 2 * (ends[g] - from), paint);
            from = ends[g];
        }
    }
}
