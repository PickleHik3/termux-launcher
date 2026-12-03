package com.termux.app.assistant.face;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;

/**
 * The control bar's mini face: 9 x 7 dots drawn as circles into a rect, no bitmap, no allocation
 * per call. The frame is one light value per cell (63 floats), the director's
 * {@link FaceDirector#barFrame()} or {@link #READY} when parked. Main thread only.
 */
public final class FaceMark {
    public static final int COLS = FaceParams.MINI;
    public static final int ROWS = FaceParams.heightOf(FaceParams.MINI);
    /** Dot to gap is 10:3. */
    private static final float GAP_PER_DOT = .3f;
    /** Resting dots show at this share of the ink. */
    private static final float OFF_ALPHA = .2f;

    /** The parked ready face: the mini READY frame, accent plus white clamped to 1. */
    public static final float[] READY = new float[COLS * ROWS];

    static {
        FaceParams p = new FaceParams();
        FacePoses.fill(FaceState.READY, FaceParams.MINI, p);
        FaceRaster raster = new FaceRaster(FaceParams.MINI);
        float[] a = new float[raster.cells];
        float[] w = new float[raster.cells];
        raster.render(p, 0., a, w);
        for (int i = 0; i < READY.length; i++) READY[i] = Math.min(1f, a[i] + w[i]);
    }

    private static final Paint PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);

    private FaceMark() {
    }

    /** Pixel size of the whole mark for a dot of {@code dotPx}. */
    public static float widthFor(float dotPx) {
        return COLS * dotPx + (COLS - 1) * dotPx * GAP_PER_DOT;
    }

    public static float heightFor(float dotPx) {
        return ROWS * dotPx + (ROWS - 1) * dotPx * GAP_PER_DOT;
    }

    /**
     * Draws {@code frame} centred in {@code rect}, scaled to fit at 10:3. Resting dots are
     * {@code color} at 20%; lit dots blend toward {@code accentColor}, which the caller sets to the
     * same ink or the ink that reads on the accent.
     */
    public static void draw(Canvas canvas, RectF rect, float[] frame, int color, int accentColor) {
        draw(canvas, rect, frame, color, accentColor, null);
    }

    /**
     * Whether a dot of radius {@code r} centred at ({@code cx}, {@code cy}) lies wholly inside the
     * stadium {@code s} (its rect, corners rounded to half its height). Pure; allocates nothing.
     */
    public static boolean insideStadium(float cx, float cy, float r, RectF s) {
        float big = Math.min(s.height(), s.width()) / 2f;
        float segLeft = s.left + big;
        float segRight = s.right - big;
        float nearX = Math.max(segLeft, Math.min(segRight, cx));
        float dx = cx - nearX;
        float dy = cy - s.centerY();
        float reach = big - r;
        return reach >= 0f && dx * dx + dy * dy <= reach * reach;
    }

    /** As {@link #draw(Canvas, RectF, float[], int, int)}, skipping every dot not wholly inside {@code stadium} when it is given. */
    public static void draw(Canvas canvas, RectF rect, float[] frame, int color, int accentColor,
                            RectF stadium) {
        float dot = Math.min(rect.width() / widthFor(1f), rect.height() / heightFor(1f));
        if (dot <= 0f) return;
        float pitch = dot * (1f + GAP_PER_DOT);
        float radius = dot / 2f;
        float x0 = rect.centerX() - widthFor(dot) / 2f + radius;
        float y0 = rect.centerY() - heightFor(dot) / 2f + radius;
        int offAlpha = (int) (Color.alpha(color) * OFF_ALPHA + .5f);
        int i = 0;
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < COLS; col++, i++) {
                float cx = x0 + col * pitch;
                float cy = y0 + row * pitch;
                if (stadium != null && !insideStadium(cx, cy, radius, stadium)) continue;
                float v = frame[i];
                if (v < 0f) v = 0f; else if (v > 1f) v = 1f;
                int off = Color.argb(offAlpha, Color.red(color), Color.green(color), Color.blue(color));
                PAINT.setColor(v <= 0f ? off : blend(off, accentColor, v));
                canvas.drawCircle(cx, cy, radius, PAINT);
            }
        }
    }

    private static int blend(int from, int to, float t) {
        return Color.argb(
                (int) (Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * t + .5f),
                (int) (Color.red(from) + (Color.red(to) - Color.red(from)) * t + .5f),
                (int) (Color.green(from) + (Color.green(to) - Color.green(from)) * t + .5f),
                (int) (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t + .5f));
    }
}
