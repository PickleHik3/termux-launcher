package com.termux.app.tiling;

import androidx.annotation.NonNull;

import com.termux.app.terminal.WindowStateMark;

/**
 * How a pane's state mark (#488) looks and where its badge stands, pure: the board's
 * "Workspace · keyboard up" ({@code .pst} badges, {@code .st} pip marks). Needs attention is a bell
 * on amber, finished a tick on green; on a pip, a solid amber dot and a green ring. The two differ
 * in shape (bell or tick, dot or ring) as well as in colour. Sizes are in dp.
 */
public final class PaneMarkLook {

    private PaneMarkLook() {}

    /** The badge: {@link #HEIGHT_DP} tall, a {@link #GLYPH_DP} glyph with {@link #PAD_DP} either side. */
    public static final float HEIGHT_DP = 22f;
    public static final float PAD_DP = 7f;
    public static final float GLYPH_DP = 13f;
    /** The glyph's stroke, in its 24-unit drawing's own units. */
    public static final float GLYPH_STROKE = 2.2f;
    /** On a pane's frame: from its top (below any band along the top) and from its right. */
    public static final float FRAME_TOP_DP = 8f;
    public static final float FRAME_RIGHT_DP = 10f;
    /** On a folded tab: the room between its label and the badge, and the least room above and below. */
    public static final float TAB_GAP_DP = 6f;
    public static final float TAB_INSET_DP = 3f;
    /** A pip's ring (finished): its stroke, and the halo in the bar's backing around either mark. */
    public static final float PIP_RING_DP = 2f;
    public static final float PIP_HALO_DP = 1.5f;

    public static final int ATTENTION_FILL = 0xFFFFB84D;
    public static final int ATTENTION_INK = 0xFF3A2400;
    public static final int FINISHED_FILL = 0xFF1F5F43;
    public static final int FINISHED_INK = 0xFFDFF7EA;
    /** The pip's finished ring: a lighter green than the badge, so it reads at its small size. */
    public static final int FINISHED_RING = 0xFF7FE0A0;

    /** Whether {@code mark} draws anything. */
    public static boolean draws(@NonNull WindowStateMark mark) {
        return mark != WindowStateMark.NONE;
    }

    /** The badge's ground. */
    public static int fill(@NonNull WindowStateMark mark) {
        return mark == WindowStateMark.FINISHED ? FINISHED_FILL : ATTENTION_FILL;
    }

    /** The badge's glyph ink. */
    public static int ink(@NonNull WindowStateMark mark) {
        return mark == WindowStateMark.FINISHED ? FINISHED_INK : ATTENTION_INK;
    }

    /** A pip's mark colour: the dot's fill, or the ring's stroke. */
    public static int pipColour(@NonNull WindowStateMark mark) {
        return mark == WindowStateMark.FINISHED ? FINISHED_RING : ATTENTION_FILL;
    }

    /** Whether a pip's mark is a solid dot (attention) rather than a ring (finished). */
    public static boolean pipSolid(@NonNull WindowStateMark mark) {
        return mark != WindowStateMark.FINISHED;
    }

    /** The badge's width, px. */
    public static float widthPx(float density) {
        return (GLYPH_DP + 2f * PAD_DP) * density;
    }

    /**
     * The badge on a frame {@code frameWidth} px wide whose top {@code topPx} px a band takes (a tab
     * bar; 0 for none): {@link #FRAME_TOP_DP} below it, {@link #FRAME_RIGHT_DP} in from the right,
     * never past the frame's left. Written into {@code out} as left, top, right, bottom.
     */
    public static void frameBadge(float frameWidth, float topPx, float density, @NonNull float[] out) {
        float right = Math.max(0f, frameWidth) - FRAME_RIGHT_DP * density;
        float left = Math.max(0f, right - widthPx(density));
        float top = Math.max(0f, topPx) + FRAME_TOP_DP * density;
        out[0] = left;
        out[1] = top;
        out[2] = Math.max(left, right);
        out[3] = top + HEIGHT_DP * density;
    }

    /**
     * The badge on a folded tab {@code tabHeight} px tall whose label ends at {@code labelEnd}:
     * {@link #TAB_GAP_DP} after it, centred on the tab, shrunk to keep {@link #TAB_INSET_DP} above
     * and below on a short tab. Written into {@code out} as left, top, right, bottom.
     */
    public static void tabBadge(float labelEnd, float tabHeight, float density, @NonNull float[] out) {
        float height = Math.max(0f, Math.min(HEIGHT_DP * density, tabHeight - 2f * TAB_INSET_DP * density));
        float scale = height / (HEIGHT_DP * density);
        float left = labelEnd + TAB_GAP_DP * density;
        float top = (tabHeight - height) / 2f;
        out[0] = left;
        out[1] = top;
        out[2] = left + widthPx(density) * scale;
        out[3] = top + height;
    }

    /**
     * The badge on a bare window's title line (spec bare-single-window 2026-12-16): just before the
     * pill ({@code pillLeft}), {@link #TAB_GAP_DP} short of it, centred on the line ({@code lineTop},
     * {@code lineHeight} tall) and shrunk as on a short tab. Written into {@code out} as left, top,
     * right, bottom.
     */
    public static void lineBadge(float pillLeft, float lineTop, float lineHeight, float density,
                                 @NonNull float[] out) {
        float height = Math.max(0f, Math.min(HEIGHT_DP * density, lineHeight - 2f * TAB_INSET_DP * density));
        float scale = height / (HEIGHT_DP * density);
        float right = pillLeft - TAB_GAP_DP * density;
        float top = lineTop + (lineHeight - height) / 2f;
        out[0] = right - widthPx(density) * scale;
        out[1] = top;
        out[2] = right;
        out[3] = top + height;
    }

    /** The room a tab's badge takes after its label, px: the gap and the badge at full size. */
    public static float tabRoomPx(float density) {
        return TAB_GAP_DP * density + widthPx(density);
    }
}
