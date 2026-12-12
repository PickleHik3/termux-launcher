package com.termux.app.launcher.widget;

import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where the widget edit chrome stands around the selected widget (#506): the accent ring just
 * outside its frame, a short bar on each resizable edge with a 48 dp square to grab it by, the
 * and the size chip. The chip stands above the frame, or below it when there is no room above, and
 * never leaves the bounds it is given. The view only draws and hit-tests what this says.
 *
 * <p>Pure: every length is in pixels, worked out from the dp constants by the caller.
 */
public final class WidgetEditChrome {

    private WidgetEditChrome() {}

    /** How far the accent ring stands outside the widget's frame, dp. */
    public static final float RING_OFFSET_DP = 3f;
    /** A handle drawn as a short bar along its edge: its length and thickness, dp. */
    public static final float HANDLE_LENGTH_DP = 30f;
    public static final float HANDLE_THICKNESS_DP = 7f;
    /** The square a finger can grab a handle by, centred on the bar, dp. */
    public static final float HANDLE_HIT_DP = 48f;
    /** The room between the frame and the chip standing beside it, dp. */
    public static final float CLEARANCE_DP = 6f;
    /** The dock while widgets are being edited: still there, no longer the subject. */
    public static final float DOCK_ALPHA = 0.55f;

    /**
     * The dock to dim while widgets are edited: the dock actually shown, which is the Trmx control
     * bar where it is installed (v1's bars then stand down), else v1's bar.
     */
    @Nullable
    public static <T> T dimmedDock(@Nullable T controlBar, @Nullable T v1Dock) {
        return controlBar != null ? controlBar : v1Dock;
    }

    /** The bar drawn for {@code handle}: {@code lengthPx} along its edge, {@code thicknessPx} across. */
    public static void handleBar(@NonNull WidgetEditPolicy.Handle handle, @NonNull RectF frame,
                                 float lengthPx, float thicknessPx, @NonNull RectF out) {
        float x, y;
        switch (handle) {
            case LEFT: x = frame.left; y = frame.centerY(); break;
            case RIGHT: x = frame.right; y = frame.centerY(); break;
            case TOP: x = frame.centerX(); y = frame.top; break;
            default: x = frame.centerX(); y = frame.bottom; break;
        }
        boolean across = handle == WidgetEditPolicy.Handle.LEFT
            || handle == WidgetEditPolicy.Handle.RIGHT;
        float halfW = (across ? thicknessPx : lengthPx) / 2f;
        float halfH = (across ? lengthPx : thicknessPx) / 2f;
        out.set(x - halfW, y - halfH, x + halfW, y + halfH);
    }

    /**
     * The handle a press at ({@code x}, {@code y}) takes, or null: each resizable edge's handle owns
     * a {@code hitPx} square centred on its bar, however short the bar is drawn. Where two squares
     * overlap (a small widget) the nearer centre wins.
     */
    @Nullable
    public static WidgetEditPolicy.Handle handleAt(@NonNull RectF frame, boolean horizontal,
                                                   boolean vertical, float x, float y, float hitPx) {
        float half = hitPx / 2f;
        WidgetEditPolicy.Handle best = null;
        float bestDistance = Float.MAX_VALUE;
        for (WidgetEditPolicy.Handle handle : WidgetEditPolicy.Handle.values()) {
            boolean across = handle == WidgetEditPolicy.Handle.LEFT
                || handle == WidgetEditPolicy.Handle.RIGHT;
            if (across ? !horizontal : !vertical) continue;
            float cx, cy;
            switch (handle) {
                case LEFT: cx = frame.left; cy = frame.centerY(); break;
                case RIGHT: cx = frame.right; cy = frame.centerY(); break;
                case TOP: cx = frame.centerX(); cy = frame.top; break;
                default: cx = frame.centerX(); cy = frame.bottom; break;
            }
            float dx = Math.abs(x - cx), dy = Math.abs(y - cy);
            if (dx > half || dy > half) continue;
            float distance = dx * dx + dy * dy;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = handle;
            }
        }
        return best;
    }

    /**
     * Places the size chip ({@code chipW} × {@code chipH}) for {@code frame} inside {@code bounds}.
     *
     * <p>The chip stands {@code clearancePx} above the frame's ring, its start on the frame's
     * start; where that leaves the bounds it stands below the frame, and where neither has room it
     * tucks inside the frame's top. It is then clamped into {@code bounds}, so it never leaves the
     * screen.
     */
    public static void place(@NonNull RectF frame, @NonNull RectF bounds, float ringPx,
                             float clearancePx, float chipW, float chipH, @NonNull RectF chipOut) {
        float above = frame.top - ringPx - clearancePx;
        float below = frame.bottom + ringPx + clearancePx;
        int side;
        if (above - chipH >= bounds.top) side = ABOVE;
        else if (below + chipH <= bounds.bottom) side = BELOW;
        else side = INSIDE;
        float chipTop = rowTop(side, frame, above, below, chipH, clearancePx);
        float chipLeft = frame.left - ringPx;
        chipOut.set(chipLeft, chipTop, chipLeft + chipW, chipTop + chipH);
        clamp(chipOut, bounds);
    }

    private static final int ABOVE = 0;
    private static final int BELOW = 1;
    private static final int INSIDE = 2;

    private static float rowTop(int side, RectF frame, float above, float below, float height,
                                float clearancePx) {
        if (side == ABOVE) return above - height;
        if (side == BELOW) return below;
        return frame.top + clearancePx;
    }

    /** Moves {@code rect} into {@code bounds}, start and top winning when it is the larger. */
    static void clamp(@NonNull RectF rect, @NonNull RectF bounds) {
        float dx = 0f, dy = 0f;
        if (rect.right > bounds.right) dx = bounds.right - rect.right;
        if (rect.left + dx < bounds.left) dx = bounds.left - rect.left;
        if (rect.bottom > bounds.bottom) dy = bounds.bottom - rect.bottom;
        if (rect.top + dy < bounds.top) dy = bounds.top - rect.top;
        rect.offset(dx, dy);
    }
}
