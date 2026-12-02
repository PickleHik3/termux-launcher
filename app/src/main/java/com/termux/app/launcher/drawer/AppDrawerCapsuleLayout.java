package com.termux.app.launcher.drawer;

import androidx.annotation.NonNull;

import com.termux.app.chrome.ConcentricCorner;

/**
 * Terl's drawer sheet's one capsule, pure: the search field on the left and, on the right, the
 * section switch (Default only) or, while a query shows, the round clear button. The
 * capsule stands {@link #EDGE_DP} in from the sheet's sides and bottom, or {@link #EDGE_DP} above
 * the keyboard's top when that is higher. The list runs from the sheet's top down to its floor
 * (the sheet's bottom, or the keyboard's top), so rows scroll under the capsule's glass; its end
 * padding lets the last row rest {@link #TO_CONTENT_DP} above the capsule ({@link Result#gridBottomPx}).
 *
 * <p>Browsing folds the capsule into a centred search pill as tall as the capsule
 * ({@link Result#foldedLeftPx}, {@link Result#foldedRightPx}): as wide as the pill's folded content,
 * never narrower than a circle nor wider than the capsule. With the switch at its right end the
 * folded pill keeps it (the magnifier, the gap, the switch and the padding,
 * {@link Result#foldKeepsSwitch}); without one it is the magnifier and the short hint.
 *
 * <p>Everything is in pixels in the sheet's own coordinates (the drawer content view's), solved
 * where the sheet, the keyboard or the query changes and never per frame. The views only apply
 * the answer.
 */
public final class AppDrawerCapsuleLayout {

    /** The capsule's height. */
    public static final float HEIGHT_DP = 56f;
    /** From the sheet's sides and bottom, or from the keyboard's top. */
    public static final float EDGE_DP = 12f;
    /** Inside the capsule, round the switch and the clear button. */
    public static final float PADDING_DP = 6f;
    /** The switch's and the clear button's height (the clear button is as wide). */
    public static final float CONTROL_DP = 44f;
    /** Between the field and the control on its right. */
    public static final float CONTROL_GAP_DP = 6f;
    /** Above the capsule, under the grid's last row. */
    public static final float TO_CONTENT_DP = 12f;
    /** Where the grid starts under the sheet's top. */
    public static final float CONTENT_TOP_DP = 12f;
    /** The field keeps at least this much; the switch gives way first (labels shrink, then cut). */
    public static final float FIELD_MIN_DP = 120f;
    /** The no-results line stands this far above the capsule. */
    public static final float NO_RESULTS_ABOVE_DP = 28f;
    /** No keyboard is up. */
    public static final int NO_KEYBOARD = Integer.MAX_VALUE;

    /** What stands at the capsule's right end. */
    public enum Control {
        /** Nothing: a drawer type with no sections, nothing typed. */
        NONE,
        /** The section switch. */
        SWITCH,
        /** The round clear button: a query shows. */
        CLEAR
    }

    /** Everything the capsule is solved from. */
    public static final class Input {
        public final float density;
        /** The sheet's bounds in its own coordinates. */
        public final int sheetLeftPx;
        public final int sheetTopPx;
        public final int sheetRightPx;
        public final int sheetBottomPx;
        /** The keyboard's top in the sheet's coordinates; {@link #NO_KEYBOARD} when it is down. */
        public final int keyboardTopPx;
        public final int capsuleHeightPx;
        @NonNull public final Control control;
        /** The switch's own width (its labels at their padding); capped by {@link #switchMaxWidthPx}. */
        public final int switchWidthPx;
        /**
         * The folded pill's content width with no switch in it (magnifier, short hint, padding);
         * 0 folds to a circle.
         */
        public final int foldedWidthPx;
        /**
         * The folded pill's magnifier and the padding before it: where the switch starts, after
         * {@link #CONTROL_GAP_DP}, when the folded pill keeps it.
         */
        public final int foldedLeadPx;

        public Input(float density, int sheetLeftPx, int sheetTopPx, int sheetRightPx,
                     int sheetBottomPx, int keyboardTopPx, int capsuleHeightPx,
                     @NonNull Control control, int switchWidthPx) {
            this(density, sheetLeftPx, sheetTopPx, sheetRightPx, sheetBottomPx, keyboardTopPx,
                capsuleHeightPx, control, switchWidthPx, 0);
        }

        public Input(float density, int sheetLeftPx, int sheetTopPx, int sheetRightPx,
                     int sheetBottomPx, int keyboardTopPx, int capsuleHeightPx,
                     @NonNull Control control, int switchWidthPx, int foldedWidthPx) {
            this(density, sheetLeftPx, sheetTopPx, sheetRightPx, sheetBottomPx, keyboardTopPx,
                capsuleHeightPx, control, switchWidthPx, foldedWidthPx, 0);
        }

        public Input(float density, int sheetLeftPx, int sheetTopPx, int sheetRightPx,
                     int sheetBottomPx, int keyboardTopPx, int capsuleHeightPx,
                     @NonNull Control control, int switchWidthPx, int foldedWidthPx,
                     int foldedLeadPx) {
            this.foldedWidthPx = Math.max(0, foldedWidthPx);
            this.foldedLeadPx = Math.max(0, foldedLeadPx);
            this.density = density;
            this.sheetLeftPx = sheetLeftPx;
            this.sheetTopPx = sheetTopPx;
            this.sheetRightPx = Math.max(sheetLeftPx, sheetRightPx);
            this.sheetBottomPx = Math.max(sheetTopPx, sheetBottomPx);
            this.keyboardTopPx = keyboardTopPx;
            this.capsuleHeightPx = Math.max(0, capsuleHeightPx);
            this.control = control;
            this.switchWidthPx = Math.max(0, switchWidthPx);
        }
    }

    /** One solved capsule; rects are left, top, right, bottom in the sheet's coordinates. */
    public static final class Result {
        public final int capsuleLeftPx;
        public final int capsuleTopPx;
        public final int capsuleRightPx;
        public final int capsuleBottomPx;
        /** The control's rect; empty (zero width) for {@link Control#NONE}. */
        public final int controlLeftPx;
        public final int controlTopPx;
        public final int controlRightPx;
        public final int controlBottomPx;
        /** The field: from the capsule's left to the gap before the control (or the padding). */
        public final int fieldLeftPx;
        public final int fieldRightPx;
        /**
         * Where the grid's rows start, and where its last row rests at the end of its scroll:
         * {@link #TO_CONTENT_DP} above the capsule.
         */
        public final int gridTopPx;
        public final int gridBottomPx;
        /** The list's own bottom: the sheet's floor (its bottom, or the keyboard's top). */
        public final int listBottomPx;
        /** The folded pill: centred on the capsule, its height, from here to there. */
        public final int foldedLeftPx;
        public final int foldedRightPx;
        /**
         * The folded pill keeps the section switch at its right end: the switch rides in with the
         * capsule's right edge instead of fading.
         */
        public final boolean foldKeepsSwitch;
        /** The no-results line's bottom. */
        public final int noResultsBottomPx;
        @NonNull public final Control control;

        Result(int capsuleLeftPx, int capsuleTopPx, int capsuleRightPx, int capsuleBottomPx,
               int controlLeftPx, int controlTopPx, int controlRightPx, int controlBottomPx,
               int fieldLeftPx, int fieldRightPx, int gridTopPx, int gridBottomPx,
               int listBottomPx, int foldedLeftPx, int foldedRightPx, boolean foldKeepsSwitch,
               int noResultsBottomPx, @NonNull Control control) {
            this.foldKeepsSwitch = foldKeepsSwitch;
            this.listBottomPx = listBottomPx;
            this.foldedLeftPx = foldedLeftPx;
            this.foldedRightPx = foldedRightPx;
            this.capsuleLeftPx = capsuleLeftPx;
            this.capsuleTopPx = capsuleTopPx;
            this.capsuleRightPx = capsuleRightPx;
            this.capsuleBottomPx = capsuleBottomPx;
            this.controlLeftPx = controlLeftPx;
            this.controlTopPx = controlTopPx;
            this.controlRightPx = controlRightPx;
            this.controlBottomPx = controlBottomPx;
            this.fieldLeftPx = fieldLeftPx;
            this.fieldRightPx = fieldRightPx;
            this.gridTopPx = gridTopPx;
            this.gridBottomPx = gridBottomPx;
            this.noResultsBottomPx = noResultsBottomPx;
            this.control = control;
        }

        public int capsuleWidthPx() {
            return capsuleRightPx - capsuleLeftPx;
        }

        public int capsuleHeightPx() {
            return capsuleBottomPx - capsuleTopPx;
        }

        /** What the field's text keeps clear of at the capsule's right end. */
        public int trailingReservePx() {
            return capsuleRightPx - fieldRightPx;
        }
    }

    private AppDrawerCapsuleLayout() {
    }

    @NonNull
    public static Result resolve(@NonNull Input in) {
        int edge = px(EDGE_DP, in.density);
        int padding = px(PADDING_DP, in.density);
        int controlSize = Math.min(px(CONTROL_DP, in.density), in.capsuleHeightPx);
        int gap = px(CONTROL_GAP_DP, in.density);
        int contentTop = in.sheetTopPx + px(CONTENT_TOP_DP, in.density);

        int left = in.sheetLeftPx + edge;
        int right = Math.max(left, in.sheetRightPx - edge);
        // The keyboard's top, when it is above the sheet's bottom, is the floor the capsule
        // stands on: never under the keyboard.
        int floor = Math.min(in.sheetBottomPx, in.keyboardTopPx);
        int bottom = floor - edge;
        int top = bottom - in.capsuleHeightPx;
        // A sheet too short for the capsule keeps it at the sheet's top rather than above it.
        int highest = in.sheetTopPx + edge;
        if (top < highest) {
            top = highest;
            bottom = top + in.capsuleHeightPx;
        }

        int controlWidth;
        switch (in.control) {
            case SWITCH:
                controlWidth = Math.min(in.switchWidthPx, switchMaxWidthPx(right - left,
                    in.density));
                break;
            case CLEAR:
                controlWidth = controlSize;
                break;
            case NONE:
            default:
                controlWidth = 0;
                break;
        }
        int controlRight = right - padding;
        int controlLeft = controlRight - controlWidth;
        int controlTop = top + (in.capsuleHeightPx - controlSize) / 2;
        int fieldRight = controlWidth > 0 ? controlLeft - gap : controlRight;
        if (controlWidth == 0) {
            controlLeft = controlRight;
        }

        int gridBottom = Math.max(contentTop, top - px(TO_CONTENT_DP, in.density));
        // The list reaches the floor (rows pass under the capsule), never under the keyboard.
        int listBottom = Math.max(gridBottom, floor);
        int noResultsBottom = top - px(NO_RESULTS_ABOVE_DP, in.density);
        int capsuleWidth = right - left;
        // The folded pill keeps the switch: the magnifier, the gap, the switch, the padding.
        boolean keepsSwitch = in.control == Control.SWITCH && controlWidth > 0;
        int foldedContent = keepsSwitch ? in.foldedLeadPx + gap + controlWidth + padding
            : in.foldedWidthPx;
        int foldedWidth = Math.min(capsuleWidth, Math.max(in.capsuleHeightPx, foldedContent));
        int foldedLeft = left + (capsuleWidth - foldedWidth) / 2;
        return new Result(left, top, right, bottom, controlLeft, controlTop, controlRight,
            controlTop + controlSize, left, Math.max(left, fieldRight), contentTop, gridBottom,
            listBottom, foldedLeft, foldedLeft + foldedWidth, keepsSwitch, noResultsBottom,
            in.control);
    }

    /**
     * The widest the switch may be in a capsule {@code capsuleWidthPx} wide: what is left once the
     * field has {@link #FIELD_MIN_DP} (the field starts at the capsule's left edge and pads its
     * own text), the gap and the padding at the right end.
     */
    public static int switchMaxWidthPx(int capsuleWidthPx, float density) {
        int used = px(FIELD_MIN_DP, density) + px(CONTROL_GAP_DP, density)
            + px(PADDING_DP, density);
        return Math.max(0, capsuleWidthPx - used);
    }

    /**
     * The grid's top padding while a search shows its results: the rows rest on the capsule
     * (the grid's bottom), as the results do in the mock, and scroll from the top when they fill
     * the grid. Never above the content top.
     *
     * @param listHeightPx  the grid's height
     * @param contentTopPx  the padding it keeps when not searching
     * @param bottomPaddingPx the grid's bottom padding
     * @param rows          the result rows
     * @param rowHeightPx   one row's height
     */
    public static int resultsTopPaddingPx(int listHeightPx, int contentTopPx, int bottomPaddingPx,
                                          int rows, float rowHeightPx) {
        int content = Math.round(Math.max(0, rows) * Math.max(0f, rowHeightPx));
        int anchored = listHeightPx - Math.max(0, bottomPaddingPx) - content;
        return Math.max(Math.max(0, contentTopPx), anchored);
    }

    /**
     * The capsule's corner: concentric with the sheet's ({@code sheetCornerPx} less
     * {@link #EDGE_DP}), at least {@link ConcentricCorner#MIN_RADIUS_DP}, at most a full pill.
     */
    public static float capsuleRadiusPx(float sheetCornerPx, float capsuleHeightPx, float density) {
        return ConcentricCorner.radiusPx(sheetCornerPx, EDGE_DP * density, capsuleHeightPx, density);
    }

    /**
     * The switch's or the clear button's corner: concentric with the capsule's, less
     * {@link #PADDING_DP}, for a control {@code controlHeightPx} tall.
     */
    public static float controlRadiusPx(float sheetCornerPx, float controlHeightPx, float density) {
        float capsule = capsuleRadiusPx(sheetCornerPx, HEIGHT_DP * density, density);
        return ConcentricCorner.radiusPx(capsule, PADDING_DP * density, controlHeightPx, density);
    }

    /**
     * A segment's corner inside a control whose corner is {@code controlRadiusPx}: concentric
     * with it, less the segment's inset.
     */
    public static float segmentRadiusPx(float controlRadiusPx, float insetPx, float segmentHeightPx,
                                        float density) {
        return ConcentricCorner.radiusPx(controlRadiusPx, insetPx, segmentHeightPx, density);
    }

    private static int px(float dp, float density) {
        return Math.round(dp * density);
    }
}
