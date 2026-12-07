package com.termux.app.editmode;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where edit mode's screen stands (edit-mode-miniature spec, "The screen"), as pure arithmetic in
 * the overlay's pixels: the bar at the top, the miniature under it (the live shell scaled about its
 * top centre), the preview buttons in a column beside it, the strip under it, the sheet's handle,
 * and the sheet down to the system bar. Views only apply the answer.
 *
 * <ul>
 *   <li>At rest the miniature is {@link #REST_SCALE} of the shell, smaller where that would leave
 *   the sheet less than {@link #REST_SHEET_SHARE} of the window or the column no room beside it.</li>
 *   <li>Raised, the sheet asks for {@link #RAISED_SHEET_SHARE} of the window and the miniature
 *   shrinks to the room left, never below {@link #MIN_SCALE}; at the floor the sheet takes what is
 *   left.</li>
 *   <li>The card always keeps {@link #MIN_CARD_DP} in both heights: where the window is too short
 *   for that (landscape, split screen), the miniature gives way first, below the floor, and hides
 *   when it would be shorter than one {@link #MIN_TARGET_DP} target; the controls never do.</li>
 *   <li>The sheet reaches the overlay's bottom edge; the card's scroll ends above the navigation bar
 *   by {@link Pose#cardBottomPadding} inside it.</li>
 *   <li>In a window wider than it is tall the screen lies side by side: the bar across the top, the
 *   miniature and its column on the left (fitted to the height under the bar, never above
 *   {@link #REST_SCALE}), and the strip and the sheet in the width that is left, the sheet taking the
 *   whole height under the strip. There is one sheet height there, so no handle.</li>
 *   <li>The system keyboard shortens the sheet from below; past {@link #MIN_CARD_DP} the card's
 *   top rises over the strip instead, so a focused field stays in sight.</li>
 * </ul>
 */
public final class MiniatureGeometry {

    /** The miniature's scale at rest, where it fits. */
    public static final float REST_SCALE = 0.70f;
    /** Never smaller than this, however short the window. */
    public static final float MIN_SCALE = 0.40f;
    /** The least share of the window the sheet keeps at rest. */
    public static final float REST_SHEET_SHARE = 0.25f;
    /** The share of the window the raised sheet asks for. */
    public static final float RAISED_SHEET_SHARE = 0.55f;
    /** The air between the bar, the miniature, the column and the strip, dp. */
    public static final int GAP_DP = 8;
    /** The preview buttons' column width (a glyph button), dp. */
    public static final int COLUMN_DP = EditGlyphButton.CIRCLE_DP + 2 * EditGlyphButton.GAP_DP;
    /** The handle's row over the sheet, dp. */
    public static final int HANDLE_DP = 24;
    /** The miniature's corner radius on screen, dp. */
    public static final int CORNER_DP = 20;
    /** The least on-screen size of a tap target on the miniature, dp. */
    public static final int MIN_TARGET_DP = 44;
    /** The least height of the card: over the system keyboard, and under the controls in a short window, dp. */
    public static final int MIN_CARD_DP = 120;
    /** The shell's scale while a short window hides the miniature: drawn under the stage, never seen. */
    static final float HIDDEN_SCALE = 0.05f;
    /** The least share of the width the strip and the sheet keep beside the miniature in a wide window. */
    public static final float SIDE_SHEET_SHARE = 0.40f;
    /** The air between the selected surface's outline and its ring in the miniature, dp. */
    public static final int RING_GAP_DP = 3;
    /** The air between a ring's stroke and the miniature's edge, dp: a ring never touches it. */
    public static final int RING_EDGE_DP = 2;

    /** What the geometry is computed from, px of the overlay. */
    public static final class Room {
        final int width;
        final int height;
        final int topInset;
        final int bottomInset;
        /** The shell's unscaled rect in the overlay. */
        final int shellLeft;
        final int shellTop;
        final int shellWidth;
        final int shellHeight;
        final int barHeight;
        final int stripHeight;
        final float density;

        public Room(int width, int height, int topInset, int bottomInset, int shellLeft, int shellTop,
                    int shellWidth, int shellHeight, int barHeight, int stripHeight, float density) {
            this.width = width;
            this.height = height;
            this.topInset = Math.max(0, topInset);
            this.bottomInset = Math.max(0, bottomInset);
            this.shellLeft = shellLeft;
            this.shellTop = shellTop;
            this.shellWidth = shellWidth;
            this.shellHeight = shellHeight;
            this.barHeight = Math.max(0, barHeight);
            this.stripHeight = Math.max(0, stripHeight);
            this.density = density;
        }

        int dp(int value) {
            return Math.round(value * density);
        }
    }

    /** One pose of the screen. */
    public static final class Pose {
        public final float scale;
        /** The shell's pivot (its top centre) and translation, in its own px. */
        public final float pivotX;
        public final float pivotY;
        public final float translationX;
        public final float translationY;
        /** The miniature's rect on the overlay. */
        public final int left;
        public final int top;
        public final int right;
        public final int bottom;
        public final float radiusPx;
        public final int barTop;
        public final int columnLeft;
        public final int columnTop;
        public final int stripTop;
        public final int handleTop;
        public final int sheetTop;
        public final int sheetBottom;
        /** The navigation bar's height under the sheet's bottom: the card's scroll ends above it. */
        public final int bottomInset;
        /** The left of the strip, the handle and the cards: the overlay's gap, or right of the miniature in a wide window. */
        public final int paneLeft;
        /** The handle's height: 0 where the sheet has one height only (a wide window). */
        public final int handleHeight;

        Pose(float scale, float pivotX, float pivotY, float translationX, float translationY, int left,
             int top, int right, int bottom, float radiusPx, int barTop, int columnLeft, int columnTop,
             int stripTop, int handleTop, int sheetTop, int sheetBottom, int bottomInset, int paneLeft,
             int handleHeight) {
            this.scale = scale;
            this.pivotX = pivotX;
            this.pivotY = pivotY;
            this.translationX = translationX;
            this.translationY = translationY;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.radiusPx = radiusPx;
            this.barTop = barTop;
            this.columnLeft = columnLeft;
            this.columnTop = columnTop;
            this.stripTop = stripTop;
            this.handleTop = handleTop;
            this.sheetTop = sheetTop;
            this.sheetBottom = sheetBottom;
            this.bottomInset = bottomInset;
            this.paneLeft = paneLeft;
            this.handleHeight = handleHeight;
        }

        /** Whether the miniature is drawn at all: a window too short for it hides it, the controls stay. */
        public boolean shown() {
            return bottom > top;
        }

        /**
         * The padding at the bottom of the card's scroll with the system keyboard {@code imePx} up:
         * the part of the navigation bar the card still reaches over, so its last row ends above it.
         */
        public int cardBottomPadding(@NonNull Room room, int imePx) {
            return Math.max(0, cardBottom(room, imePx) - (sheetBottom - bottomInset));
        }

        /** Whether {@code other} stands every view and the shell where this one does. */
        public boolean sameAs(@Nullable Pose other) {
            return other != null && other.scale == scale && other.translationX == translationX
                && other.translationY == translationY && other.left == left && other.top == top
                && other.right == right && other.bottom == bottom && other.barTop == barTop
                && other.columnLeft == columnLeft && other.columnTop == columnTop
                && other.stripTop == stripTop && other.handleTop == handleTop
                && other.sheetTop == sheetTop && other.sheetBottom == sheetBottom
                && other.bottomInset == bottomInset && other.radiusPx == radiusPx
                && other.paneLeft == paneLeft && other.handleHeight == handleHeight;
        }

        /** The sheet's card height with the system keyboard {@code imePx} up from the overlay's bottom. */
        public int cardHeight(@NonNull Room room, int imePx) {
            return cardBottom(room, imePx) - cardTop(room, imePx);
        }

        /** The card's top: the sheet's, or higher where the keyboard leaves it less than {@link #MIN_CARD_DP}. */
        public int cardTop(@NonNull Room room, int imePx) {
            int bottom = cardBottom(room, imePx);
            int least = room.dp(MIN_CARD_DP);
            return bottom - sheetTop >= least ? sheetTop : Math.max(room.topInset, bottom - least);
        }

        /** The card's bottom: the sheet's, or the system keyboard's top when it reaches higher. */
        public int cardBottom(@NonNull Room room, int imePx) {
            return Math.min(sheetBottom, room.height - Math.max(0, imePx));
        }
    }

    private MiniatureGeometry() {}

    /** The pose for {@code room}, the sheet {@code raised} or at rest. */
    @NonNull
    public static Pose pose(@NonNull Room room, boolean raised) {
        int gap = room.dp(GAP_DP);
        int barTop = room.topInset + gap / 2;
        int top = barTop + room.barHeight + gap;
        int usableBottom = room.height - room.bottomInset;
        if (room.width > room.height) return sideBySide(room, gap, barTop, top, usableBottom);
        int below = gap + room.stripHeight + room.dp(HANDLE_DP);
        float share = raised ? RAISED_SHEET_SHARE : REST_SHEET_SHARE;
        float scale = REST_SCALE;
        // The most the miniature may take: what leaves the card its least height under the controls.
        float most = REST_SCALE;
        if (room.shellHeight > 0) {
            float fitHeight = (usableBottom - Math.round(room.height * share) - below - top)
                / (float) room.shellHeight;
            scale = Math.min(scale, fitHeight);
            most = (usableBottom - room.dp(MIN_CARD_DP) - below - top) / (float) room.shellHeight;
        }
        if (room.shellWidth > 0) {
            float fitWidth = (room.width - 2f * (room.dp(COLUMN_DP) + gap)) / room.shellWidth;
            scale = Math.min(scale, fitWidth);
        }
        scale = Math.max(MIN_SCALE, Math.min(REST_SCALE, scale));
        // The card before the floor: in a window too short for both, the miniature gives way.
        scale = Math.min(scale, most);
        boolean shown = room.shellHeight <= 0 || Math.round(room.shellHeight * scale) >= room.dp(MIN_TARGET_DP);
        if (!shown) {
            // Hidden: drawn nowhere (the stage has no hole), still a scale the shell can invert.
            scale = HIDDEN_SCALE;
        }
        int width = shown ? Math.round(room.shellWidth * scale) : 0;
        int height = shown ? Math.round(room.shellHeight * scale) : 0;
        int left = (room.width - width) / 2;
        int bottom = top + height;
        float pivotX = room.shellWidth / 2f;
        float translationX = left + width / 2f - (room.shellLeft + pivotX);
        float translationY = top - room.shellTop;
        int stripTop = shown ? bottom + gap : top;
        int handleTop = stripTop + room.stripHeight;
        int sheetTop = handleTop + room.dp(HANDLE_DP);
        return new Pose(scale, pivotX, 0f, translationX, translationY, left, top, left + width, bottom,
            room.dp(CORNER_DP), barTop, left + width + gap, top, stripTop, handleTop, sheetTop,
            Math.max(sheetTop, room.height), room.bottomInset, gap, room.dp(HANDLE_DP));
    }

    /**
     * The wide window's pose: the miniature on the left, fitted to the height under the bar, then
     * its column, then the strip and the sheet (whole height under the strip) in the width left.
     */
    @NonNull
    private static Pose sideBySide(@NonNull Room room, int gap, int barTop, int top, int usableBottom) {
        float scale = REST_SCALE;
        if (room.shellHeight > 0) scale = Math.min(scale, (usableBottom - top) / (float) room.shellHeight);
        if (room.shellWidth > 0) {
            float most = room.width * (1f - SIDE_SHEET_SHARE) - room.dp(COLUMN_DP) - 3f * gap;
            scale = Math.min(scale, most / room.shellWidth);
        }
        boolean shown = room.shellHeight <= 0 || Math.round(room.shellHeight * scale) >= room.dp(MIN_TARGET_DP);
        if (!shown) scale = HIDDEN_SCALE;
        int width = shown ? Math.round(room.shellWidth * scale) : 0;
        int height = shown ? Math.round(room.shellHeight * scale) : 0;
        int left = gap;
        float pivotX = room.shellWidth / 2f;
        float translationX = left + width / 2f - (room.shellLeft + pivotX);
        float translationY = top - room.shellTop;
        int columnLeft = left + width + gap;
        int paneLeft = shown ? columnLeft + room.dp(COLUMN_DP) + gap : gap;
        int sheetTop = top + room.stripHeight + gap;
        return new Pose(scale, pivotX, 0f, translationX, translationY, left, top, left + width, top + height,
            room.dp(CORNER_DP), barTop, columnLeft, top, top, sheetTop, sheetTop,
            Math.max(sheetTop, room.height), room.bottomInset, paneLeft, 0);
    }
}
