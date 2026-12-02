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
        return resting(width, density, 0f);
    }

    /**
     * The resting pill's touch rectangle in a frame {@code width} wide, at least as wide as the pill
     * drawn there ({@code drawnWidth} px, the focused window's name pill), so all of it takes a tap.
     */
    @NonNull
    static Box resting(float width, float density, float drawnWidth) {
        float half = Math.max(TOUCH_WIDTH_DP * density, drawnWidth) / 2f;
        float cx = Math.max(0f, width) / 2f;
        return new Box(cx - half, 0f, cx + half, TOUCH_HEIGHT_DP * density / 2f);
    }

    // ---- the focused window's name (grill 12-02, the focus cue) --------------------------------------

    /** The name's text size, in sp before the header's font-scale cap. */
    static final float NAME_TEXT_SP = 11f;
    /** The room the name keeps from the pill's ends, and above and below it, in dp. */
    static final float NAME_PAD_DP = 8f;
    static final float NAME_PAD_Y_DP = 3f;
    /** The widest a name pill grows, in dp; a longer name ends in an ellipsis. */
    static final float NAME_MAX_WIDTH_DP = 160f;
    /** The least room a name pill leaves to the frame's sides, in dp. */
    static final float NAME_SIDE_DP = 12f;

    /**
     * The room a name has inside the pill of a frame {@code width} wide, px: the pill as wide as it
     * may grow, less its padding. Zero or less when the frame is too narrow for any name.
     */
    static float nameRoomPx(float width, float density) {
        float most = Math.min(NAME_MAX_WIDTH_DP * density, Math.max(0f, width) - 2f * NAME_SIDE_DP * density);
        return most - 2f * NAME_PAD_DP * density;
    }

    /**
     * The focused window's pill holding its name, {@code textWidth} by {@code textHeight} px:
     * centred on the border like the resting pill, from the same top, never narrower than it.
     */
    @NonNull
    static Box named(float width, float textWidth, float textHeight, float density) {
        float w = Math.max(REST_WIDTH_DP * density, textWidth + 2f * NAME_PAD_DP * density);
        float h = Math.max(REST_HEIGHT_DP * density, textHeight + 2f * NAME_PAD_Y_DP * density);
        float top = REST_TOP_DP * density;
        float cx = Math.max(0f, width) / 2f;
        return new Box(cx - w / 2f, top, cx + w / 2f, top + h);
    }
}
