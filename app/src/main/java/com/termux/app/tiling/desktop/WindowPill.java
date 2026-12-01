package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;

/**
 * The window pill's geometry (spec "The tiling wall", The window pill): a thin pill centred on a
 * window's top border; a tap opens the window's card (#496) under it. A screen reader finds the
 * pill's controls (minimize, maximize, close, the card) in a capsule's slots along the top. Pure:
 * the frame draws the answer and asks again only when its width changes.
 *
 * <p>Coordinates are the frame's, in px from its top left.
 */
final class WindowPill {

    /** The resting pill, in dp. */
    static final float REST_WIDTH_DP = 44f;
    static final float REST_HEIGHT_DP = 5f;
    /** The resting pill's top below the frame's top edge, in dp: it reads as lying on the border. */
    static final float REST_TOP_DP = 3f;
    /** The resting pill's touch area: 44 dp tall centred on the border, so half of it lies inside the window. */
    static final float TOUCH_HEIGHT_DP = 44f;
    /** The resting touch area's width, in dp (Proposed: wide enough to find by thumb, narrow enough to leave the top row). */
    static final float TOUCH_WIDTH_DP = 96f;
    /** The controls' capsule (a screen reader's): its height and each control's slot in it, in dp. */
    static final float CAPSULE_HEIGHT_DP = 40f;
    static final float SLOT_DP = 44f;
    /** The capsule's top below the frame's top edge, in dp. */
    static final float CAPSULE_TOP_DP = 4f;
    /** The controls, left to right. */
    static final TilingTabStrip.Button[] GLYPHS = {TilingTabStrip.Button.MINIMISE,
        TilingTabStrip.Button.MAXIMISE, TilingTabStrip.Button.CLOSE, TilingTabStrip.Button.MORE};

    /** A rectangle in the frame, px. */
    static final class Box {
        final float left;
        final float top;
        final float right;
        final float bottom;

        Box(float left, float top, float right, float bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        float width() {
            return right - left;
        }

        float height() {
            return bottom - top;
        }

        float centerX() {
            return (left + right) / 2f;
        }

        float centerY() {
            return (top + bottom) / 2f;
        }

        boolean contains(float x, float y) {
            return x >= left && x < right && y >= top && y < bottom;
        }
    }

    private WindowPill() {}

    /** The resting pill of a frame {@code width} px wide. */
    @NonNull
    static Box rest(float width, float density) {
        float w = REST_WIDTH_DP * density;
        float top = REST_TOP_DP * density;
        float cx = Math.max(0f, width) / 2f;
        return new Box(cx - w / 2f, top, cx + w / 2f, top + REST_HEIGHT_DP * density);
    }

    /** The controls' capsule, centred like the pill, kept inside a narrow frame. */
    @NonNull
    static Box expanded(float width, float density) {
        float frame = Math.max(0f, width);
        float w = Math.min(GLYPHS.length * SLOT_DP * density, frame);
        float top = CAPSULE_TOP_DP * density;
        float left = (frame - w) / 2f;
        return new Box(left, top, left + w, top + CAPSULE_HEIGHT_DP * density);
    }

    /** {@code capsule} as whole pixels in {@code out}: what the window's card hangs under and centres on. */
    static void bounds(@NonNull Box capsule, @NonNull android.graphics.Rect out) {
        out.set(Math.round(capsule.left), Math.round(capsule.top), Math.round(capsule.right), Math.round(capsule.bottom));
    }

    /** The resting pill's touch rectangle in a frame {@code width} wide: its top band, centred. */
    @NonNull
    static Box resting(float width, float density) {
        float half = TOUCH_WIDTH_DP * density / 2f;
        float cx = Math.max(0f, width) / 2f;
        return new Box(cx - half, 0f, cx + half, TOUCH_HEIGHT_DP * density / 2f);
    }
}
