package com.termux.app.controlbar;

import android.graphics.RectF;

import androidx.annotation.NonNull;

/**
 * Where a name under a Dock icon stands so that it keeps inside the rounded shapes it is drawn on,
 * pure. The names are the widest thing in their cells and stand near the bottom, where a disc or a
 * capsule's end has already curved in. Asked while drawing, as a bar's corner changes with no new
 * layout: it allocates nothing.
 */
final class NameFit {

    /**
     * The smallest a name's letters are drawn, dp: under it they say nothing. A size, not a share of
     * the name's own, so larger text never cuts a name short that smaller text shows whole.
     */
    static final float MIN_DP = 6f;

    /** The name's middle and size, answered by {@link #place}. */
    float centre;
    float scale;
    private float mFrom;
    private float mTo;

    /** Starts on {@code cell}, whose sides are straight. */
    void begin(@NonNull RectF cell) {
        mFrom = cell.left;
        mTo = cell.right;
    }

    /** Keeps inside {@code shape} too, whose corners are {@code corner}, for letters standing on {@code baseline}. */
    void keepIn(@NonNull RectF shape, float corner, float baseline, float air) {
        float in = insetPx(corner, shape.bottom - baseline) + air;
        mFrom = Math.max(mFrom, shape.left + in);
        mTo = Math.min(mTo, shape.right - in);
    }

    /** A name {@code width} wide, at {@code minScale} at the least: about {@code middle}, moved in by what it lacks there, and smaller only then. */
    void place(float middle, float width, float minScale) {
        float room = Math.max(0f, mTo - mFrom);
        scale = width <= room || width <= 0f ? 1f : Math.max(minScale, room / width);
        float half = width * scale / 2f;
        centre = mTo - mFrom < 2f * half ? (mFrom + mTo) / 2f
            : Math.max(mFrom + half, Math.min(mTo - half, middle));
    }

    /** The widest a name may be and still go in, at {@code minScale}: past it the name is cut short. */
    float widest(float minScale) {
        return Math.max(0f, mTo - mFrom) / minScale;
    }

    /** The least scale of a name written {@code textSizePx} tall, whose smallest is {@code minPx}. */
    static float minScale(float textSizePx, float minPx) {
        return textSizePx <= minPx ? 1f : minPx / textSizePx;
    }

    /** How far a corner of {@code corner} has curved in from the side, {@code depth} from the end. */
    static float insetPx(float corner, float depth) {
        if (depth >= corner) return 0f;
        float up = corner - Math.max(0f, depth);
        return corner - (float) Math.sqrt(corner * corner - up * up);
    }
}
