package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;

/**
 * The window pill's geometry (spec "The tiling wall", The window pill): at rest a thin pill centred
 * on a window's top border, a tap opens it into a capsule of glyphs, minimize, maximize, close and
 * the chevron that opens the window menu, and about {@link #SETTLE_MS} after the last touch it
 * settles back. Pure: the frame draws the answer and asks again only when its width changes.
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
    /** The expanded capsule's height and each glyph's slot in it, in dp. */
    static final float CAPSULE_HEIGHT_DP = 40f;
    static final float SLOT_DP = 44f;
    /** The capsule's top below the frame's top edge, in dp. */
    static final float CAPSULE_TOP_DP = 4f;
    /** How far past the capsule a sliding finger still holds its glyph, in dp; beyond, lifting cancels. */
    static final float SLIDE_MARGIN_DP = 12f;
    /** The glyph under the finger grows by this much and gets a filled disc. */
    static final float PRESS_SCALE = 1.3f;
    /** How long after the last touch the capsule settles back into the resting pill. */
    static final long SETTLE_MS = 2600L;

    /** The glyphs, left to right. */
    static final TilingTabStrip.Button[] GLYPHS = {TilingTabStrip.Button.MINIMISE,
        TilingTabStrip.Button.MAXIMISE, TilingTabStrip.Button.CLOSE, TilingTabStrip.Button.MORE};

    /** No glyph: the finger slid off, or never was on one. */
    static final int NONE = -1;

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

    /** The expanded capsule, centred like the pill, kept inside a narrow frame. */
    @NonNull
    static Box expanded(float width, float density) {
        float frame = Math.max(0f, width);
        float w = Math.min(GLYPHS.length * SLOT_DP * density, frame);
        float top = CAPSULE_TOP_DP * density;
        float left = (frame - w) / 2f;
        return new Box(left, top, left + w, top + CAPSULE_HEIGHT_DP * density);
    }

    /** {@code capsule} as whole pixels in {@code out}: what the window menu hangs under and centres on. */
    static void bounds(@NonNull Box capsule, @NonNull android.graphics.Rect out) {
        out.set(Math.round(capsule.left), Math.round(capsule.top), Math.round(capsule.right), Math.round(capsule.bottom));
    }

    /** Glyph {@code k}'s centre x in {@code capsule}: the middle of its slot. */
    static float glyphCentre(@NonNull Box capsule, int k) {
        float slot = capsule.width() / GLYPHS.length;
        return capsule.left + slot * (k + 0.5f);
    }

    /**
     * The glyph a finger at ({@code x}, {@code y}) holds: the slot under it, inside the capsule or
     * up to {@link #SLIDE_MARGIN_DP} past it; {@link #NONE} beyond, where lifting cancels.
     */
    static int glyphAt(@NonNull Box capsule, float x, float y, float density) {
        float margin = SLIDE_MARGIN_DP * density;
        if (x < capsule.left - margin || x >= capsule.right + margin
            || y < capsule.top - margin || y >= capsule.bottom + margin) return NONE;
        float slot = capsule.width() / GLYPHS.length;
        if (slot <= 0f) return NONE;
        int k = (int) Math.floor((x - capsule.left) / slot);
        return Math.max(0, Math.min(GLYPHS.length - 1, k));
    }

    /** Whether a touch going down at ({@code x}, {@code y}) is the pill's (resting or {@code open}). */
    static boolean takesTouch(boolean open, float width, float x, float y, float density) {
        if (open) return expanded(width, density).contains(x, y);
        return resting(width, density).contains(x, y);
    }

    /** The resting pill's touch rectangle in a frame {@code width} wide: its top band, centred. */
    static Box resting(float width, float density) {
        float half = TOUCH_WIDTH_DP * density / 2f;
        float cx = Math.max(0f, width) / 2f;
        return new Box(cx - half, 0f, cx + half, TOUCH_HEIGHT_DP * density / 2f);
    }

    /** The band along the top a pill may take touches in, px: the capsule's, the larger of the two. */
    static float bandPx(float density) {
        return Math.max(TOUCH_HEIGHT_DP / 2f, CAPSULE_TOP_DP + CAPSULE_HEIGHT_DP) * density;
    }
}
