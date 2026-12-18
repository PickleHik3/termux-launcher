package com.termux.app.launcher.drawer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The drawer's chrome stacked, pure: the section switch (Default only), the search bar, and the
 * top and bottom between which the content (grid, pages, category view, results label, no-results
 * state, A-Z column) runs. The content view applies the answer in its layout-change paths; nothing
 * here runs per frame.
 *
 * <p>Without the switch, and with the bar on top, every number is what the drawer had before the
 * switch existed: the search bar {@link #TOP_MARGIN_DP} from the top and the content
 * {@link #SEARCH_TO_CONTENT_DP} under it. With the switch it takes the top margin and the search
 * bar moves under it by {@link #SWITCH_TO_SEARCH_DP}, so the content keeps its place relative to
 * the search bar.
 *
 * <p>The search bar is a centred capsule, {@link #SEARCH_WIDTH_SHARE} of the width between the
 * side margins, kept between {@link #SEARCH_MIN_WIDTH_DP} and {@link #SEARCH_MAX_WIDTH_DP}
 * (and never wider than the margins allow), so it reads as a capsule even on a phone. With
 * {@code searchAtBottom} it stands at the content's bottom, {@code bottomInsetPx} above the card's
 * usable bottom (the inset the keyboard decision already moves), and the content runs from the top
 * chrome to {@link #SEARCH_TO_CONTENT_DP} above it; the content's own bottom inset is then zero.
 */
public final class AppDrawerChromeLayout {

    /**
     * The drawer's side padding: the margin of the search bar and the switch's widest extent; the
     * same as the first element's top margin, so the bar keeps one gap to both edges of its corner.
     */
    public static final float SIDE_MARGIN_DP = 12f;
    /** The first element's top margin: the search bar's, or the switch's when it is shown. */
    public static final float TOP_MARGIN_DP = SIDE_MARGIN_DP;
    /** The search bar's height. */
    public static final float SEARCH_HEIGHT_DP = AppDrawerSearchPillView.HEIGHT_DP;
    /** The search bar's share of the width between the side margins. */
    public static final float SEARCH_WIDTH_SHARE = 0.78f;
    /** The widest the search bar grows: on a tablet or in landscape it stays this wide, centred. */
    public static final float SEARCH_MAX_WIDTH_DP = 360f;
    /** The narrowest the share may make it, while the margins allow. */
    public static final float SEARCH_MIN_WIDTH_DP = 220f;
    /** Under the section switch, above the search bar. */
    public static final float SWITCH_TO_SEARCH_DP = 8f;
    /** Between the search bar and the content, on whichever side the content is. */
    public static final float SEARCH_TO_CONTENT_DP = 10f;

    /** Everything the stack is solved from. */
    public static final class Input {
        public final float density;
        public final int availableWidthPx;
        public final boolean switchShown;
        public final int switchHeightPx;
        public final boolean searchAtBottom;
        public final int bottomInsetPx;
        /** The content view's height; zero before its first layout (every top is then zero). */
        public final int heightPx;
        /** The round button parks in the left corner; else the right (see {@link #morph}). */
        public final boolean buttonAtLeft;
        /** The bar rests as the round button: the list leaves room for it (bar on top only). */
        public final boolean collapsed;
        /**
         * Trmx's sheet: the search field and the section switch in one capsule
         * ({@link AppDrawerCapsuleLayout}), on the sheet's floor with {@code searchAtBottom},
         * else at its top. Off, the stack: the switch above the search bar.
         */
        public final boolean capsule;

        public Input(float density, int availableWidthPx, boolean switchShown,
                     int switchHeightPx, boolean searchAtBottom, int bottomInsetPx) {
            this(density, availableWidthPx, switchShown, switchHeightPx, searchAtBottom,
                bottomInsetPx, 0, false, false);
        }

        public Input(float density, int availableWidthPx, boolean switchShown,
                     int switchHeightPx, boolean searchAtBottom, int bottomInsetPx,
                     int heightPx, boolean buttonAtLeft, boolean collapsed) {
            this(density, availableWidthPx, switchShown, switchHeightPx, searchAtBottom,
                bottomInsetPx, heightPx, buttonAtLeft, collapsed, false);
        }

        /**
         * Trmx's sheet: the keyboard's top in this view's coordinates
         * ({@link AppDrawerCapsuleLayout#NO_KEYBOARD} when it is down), the switch's own width and
         * whether a query shows (the clear button then stands where the switch was).
         */
        public final int keyboardTopPx;
        public final int switchWidthPx;
        public final boolean queryShown;
        /** Trmx's sheet: the folded pill's content width ({@link AppDrawerCapsuleLayout.Input}). */
        public final int foldedWidthPx;
        /** Trmx's sheet: the folded pill's magnifier lead ({@link AppDrawerCapsuleLayout.Input}). */
        public final int foldedLeadPx;

        public Input(float density, int availableWidthPx, boolean switchShown,
                     int switchHeightPx, boolean searchAtBottom, int bottomInsetPx,
                     int heightPx, boolean buttonAtLeft, boolean collapsed,
                     boolean capsule) {
            this(density, availableWidthPx, switchShown, switchHeightPx, searchAtBottom,
                bottomInsetPx, heightPx, buttonAtLeft, collapsed, capsule,
                AppDrawerCapsuleLayout.NO_KEYBOARD, 0, false);
        }

        public Input(float density, int availableWidthPx, boolean switchShown,
                     int switchHeightPx, boolean searchAtBottom, int bottomInsetPx,
                     int heightPx, boolean buttonAtLeft, boolean collapsed,
                     boolean capsule, int keyboardTopPx, int switchWidthPx,
                     boolean queryShown) {
            this(density, availableWidthPx, switchShown, switchHeightPx, searchAtBottom,
                bottomInsetPx, heightPx, buttonAtLeft, collapsed, capsule, keyboardTopPx,
                switchWidthPx, queryShown, 0);
        }

        public Input(float density, int availableWidthPx, boolean switchShown,
                     int switchHeightPx, boolean searchAtBottom, int bottomInsetPx,
                     int heightPx, boolean buttonAtLeft, boolean collapsed,
                     boolean capsule, int keyboardTopPx, int switchWidthPx,
                     boolean queryShown, int foldedWidthPx) {
            this(density, availableWidthPx, switchShown, switchHeightPx, searchAtBottom,
                bottomInsetPx, heightPx, buttonAtLeft, collapsed, capsule, keyboardTopPx,
                switchWidthPx, queryShown, foldedWidthPx, 0);
        }

        public Input(float density, int availableWidthPx, boolean switchShown,
                     int switchHeightPx, boolean searchAtBottom, int bottomInsetPx,
                     int heightPx, boolean buttonAtLeft, boolean collapsed,
                     boolean capsule, int keyboardTopPx, int switchWidthPx,
                     boolean queryShown, int foldedWidthPx, int foldedLeadPx) {
            this.foldedWidthPx = Math.max(0, foldedWidthPx);
            this.foldedLeadPx = Math.max(0, foldedLeadPx);
            this.keyboardTopPx = keyboardTopPx;
            this.switchWidthPx = Math.max(0, switchWidthPx);
            this.queryShown = queryShown;
            this.capsule = capsule;
            this.heightPx = Math.max(0, heightPx);
            this.buttonAtLeft = buttonAtLeft;
            this.collapsed = collapsed;
            this.density = density;
            this.availableWidthPx = availableWidthPx;
            this.switchShown = switchShown;
            this.switchHeightPx = switchHeightPx;
            this.searchAtBottom = searchAtBottom;
            this.bottomInsetPx = Math.max(0, bottomInsetPx);
        }
    }

    /** Where each part goes, in pixels from the content view's edges. */
    public static final class Result {
        public final int sideMarginPx;
        /** Zero while the switch is not shown. */
        public final int switchTopPx;
        public final int switchHeightPx;
        /** The widest the switch may be: the width between the side margins. */
        public final int switchMaxWidthPx;
        /** From the top; zero when the bar is at the bottom. */
        public final int searchTopPx;
        public final int searchHeightPx;
        /** The bar's width: its share of the width between the margins, clamped (see the class). */
        public final int searchWidthPx;
        /** The bar's margin above the bottom edge; zero when the bar is at the top. */
        public final int searchBottomMarginPx;
        /** Where the content starts; the grid's top margin before any lowering. */
        public final int contentTopPx;
        /** How far the content's bottom stands above the bottom edge; zero with the bar on top. */
        public final int contentBottomPx;
        /** The inset the content keeps under its last row: the whole inset, or zero over the bar. */
        public final int innerBottomInsetPx;
        /** The full bar's left and top in the content view (top is zero before a height is known). */
        public final int barLeftPx;
        public final int barTopPx;
        /** The round button's left and top, and its diameter (the bar's height). */
        public final int buttonLeftPx;
        public final int buttonTopPx;
        public final int buttonSizePx;
        /** The inset under the content whatever the fold: the pages' dots keep to it. */
        public final int restInsetPx;
        /**
         * The band a bar at the bottom holds under the list: the list's end padding. The list
         * (grid, category view) runs to the card's bottom edge and the capsule floats over it, so
         * rows pass under the capsule and the last row rests above it. Zero with the bar on top.
         */
        public final int foldBandPx;
        /** The switch's margin above the bottom edge; zero unless it stands at the bottom. */
        public final int switchBottomMarginPx;
        /**
         * The list ends above the bottom band ({@link #contentBottomPx}) rather than running under
         * it. No layout sets it now: Trmx's capsule floats over its list as the bar at the bottom
         * does, its glass showing the rows, and its end padding ({@link #foldBandPx}) lets the last
         * row rest above it.
         */
        public final boolean listClearsBand;
        /**
         * The list's own margin above the bottom edge while it runs under a bar at the bottom: zero,
         * or in Trmx's sheet the keyboard's top when the keyboard stands over the sheet.
         */
        public final int listBottomMarginPx;
        /**
         * Trmx's sheet's one capsule ({@link AppDrawerCapsuleLayout}): the search bar is the
         * capsule, the switch stands inside it at its right end. Null everywhere else.
         */
        @Nullable public final AppDrawerCapsuleLayout.Result capsule;
        /** The switch's margin from the right edge; zero unless it stands in the capsule. */
        public final int switchRightMarginPx;
        /** The no-results line's margin above the bottom edge; zero unless in the capsule's sheet. */
        public final int noResultsBottomMarginPx;

        Result(int sideMarginPx, int switchTopPx, int switchHeightPx, int switchMaxWidthPx,
               int searchTopPx, int searchHeightPx, int searchWidthPx, int searchBottomMarginPx,
               int contentTopPx, int contentBottomPx, int innerBottomInsetPx,
               int barLeftPx, int barTopPx, int buttonLeftPx, int buttonTopPx,
               int buttonSizePx, int restInsetPx, int foldBandPx, int switchBottomMarginPx,
               boolean listClearsBand) {
            this(sideMarginPx, switchTopPx, switchHeightPx, switchMaxWidthPx, searchTopPx,
                searchHeightPx, searchWidthPx, searchBottomMarginPx, contentTopPx, contentBottomPx,
                innerBottomInsetPx, barLeftPx, barTopPx, buttonLeftPx, buttonTopPx, buttonSizePx,
                restInsetPx, foldBandPx, switchBottomMarginPx, listClearsBand, null, 0, 0, 0);
        }

        Result(int sideMarginPx, int switchTopPx, int switchHeightPx, int switchMaxWidthPx,
               int searchTopPx, int searchHeightPx, int searchWidthPx, int searchBottomMarginPx,
               int contentTopPx, int contentBottomPx, int innerBottomInsetPx,
               int barLeftPx, int barTopPx, int buttonLeftPx, int buttonTopPx,
               int buttonSizePx, int restInsetPx, int foldBandPx, int switchBottomMarginPx,
               boolean listClearsBand, @Nullable AppDrawerCapsuleLayout.Result capsule,
               int switchRightMarginPx, int noResultsBottomMarginPx, int listBottomMarginPx) {
            this.listBottomMarginPx = listBottomMarginPx;
            this.capsule = capsule;
            this.switchRightMarginPx = switchRightMarginPx;
            this.noResultsBottomMarginPx = noResultsBottomMarginPx;
            this.listClearsBand = listClearsBand;
            this.switchBottomMarginPx = switchBottomMarginPx;
            this.restInsetPx = restInsetPx;
            this.foldBandPx = foldBandPx;
            this.barLeftPx = barLeftPx;
            this.barTopPx = barTopPx;
            this.buttonLeftPx = buttonLeftPx;
            this.buttonTopPx = buttonTopPx;
            this.buttonSizePx = buttonSizePx;
            this.sideMarginPx = sideMarginPx;
            this.switchTopPx = switchTopPx;
            this.switchHeightPx = switchHeightPx;
            this.switchMaxWidthPx = switchMaxWidthPx;
            this.searchTopPx = searchTopPx;
            this.searchHeightPx = searchHeightPx;
            this.searchWidthPx = searchWidthPx;
            this.searchBottomMarginPx = searchBottomMarginPx;
            this.contentTopPx = contentTopPx;
            this.contentBottomPx = contentBottomPx;
            this.innerBottomInsetPx = innerBottomInsetPx;
        }
    }

    private AppDrawerChromeLayout() {
    }

    @NonNull
    public static Result resolve(@NonNull Input in) {
        int side = px(SIDE_MARGIN_DP, in.density);
        int top = px(TOP_MARGIN_DP, in.density);
        int searchHeight = px(SEARCH_HEIGHT_DP, in.density);
        int switchHeight = in.switchShown ? Math.max(0, in.switchHeightPx) : 0;
        int betweenMargins = Math.max(0, in.availableWidthPx - 2 * side);
        int searchWidth = searchWidthPx(betweenMargins, in.density);
        int gap = px(SEARCH_TO_CONTENT_DP, in.density);
        int switchGap = px(SWITCH_TO_SEARCH_DP, in.density);
        if (in.capsule) return resolveCapsule(in, side, betweenMargins);
        int switchTop = in.switchShown ? top : 0;
        int topChrome = in.switchShown ? top + switchHeight + switchGap : top;
        int barLeft = (in.availableWidthPx - searchWidth) / 2;
        // The button keeps the bar's side margin from the card's edge; from the bottom it keeps the
        // bar's own margin when the bar is down there, else at least the side margin.
        int buttonBottom = in.searchAtBottom ? in.bottomInsetPx : Math.max(in.bottomInsetPx, side);
        int buttonLeft = in.buttonAtLeft ? side : in.availableWidthPx - side - searchHeight;
        int buttonTop = in.heightPx > 0 ? in.heightPx - buttonBottom - searchHeight : 0;
        if (in.searchAtBottom) {
            int barTop = in.heightPx > 0 ? in.heightPx - in.bottomInsetPx - searchHeight : 0;
            int band = in.bottomInsetPx + searchHeight + gap;
            // The band is also exactly the button's clearance, so the list's end padding is the
            // band (the content view applies foldBandPx): the last row stops where it did above
            // the full bar, and rows are visible down to the card's edge only while folded.
            return new Result(side, switchTop, switchHeight, betweenMargins, 0, searchHeight,
                searchWidth, in.bottomInsetPx, topChrome, band, 0, barLeft, barTop,
                buttonLeft, buttonTop, searchHeight, 0, band, 0, false);
        }
        // The bar on top: the round button floats over the list's last rows, so a folded bar has
        // the list keep that much under its last row. The top band is kept as it is.
        int clearance = buttonBottom + searchHeight + gap;
        int inner = in.collapsed ? Math.max(in.bottomInsetPx, clearance) : in.bottomInsetPx;
        int contentTop = topChrome + searchHeight + gap;
        return new Result(side, switchTop, switchHeight, betweenMargins, topChrome, searchHeight,
            searchWidth, 0, contentTop, 0, inner, barLeft, topChrome,
            buttonLeft, buttonTop, searchHeight, in.bottomInsetPx, 0, 0, false);
    }

    /**
     * Trmx's sheet: the search bar is the one capsule, laid out by {@link AppDrawerCapsuleLayout}
     * and answered here in the stack's terms, so the content view applies it on the same paths.
     * As the bar at the bottom, it floats over a list that runs to the sheet's floor, the band
     * its end padding; on top, the list starts under it and its rows scroll up under its glass.
     * Either way it folds into the centred pill ({@link #morph}), not the corner button.
     */
    @NonNull
    private static Result resolveCapsule(@NonNull Input in, int side, int betweenMargins) {
        // Before the first layout the height is unknown: solve against a tall stand-in, so every
        // margin from the bottom is already right, and leave the keyboard out of it.
        boolean known = in.heightPx > 0;
        int height = known ? in.heightPx : UNKNOWN_HEIGHT_PX;
        int keyboardTop = known ? in.keyboardTopPx : AppDrawerCapsuleLayout.NO_KEYBOARD;
        AppDrawerCapsuleLayout.Control control = in.queryShown
            ? AppDrawerCapsuleLayout.Control.CLEAR
            : in.switchShown ? AppDrawerCapsuleLayout.Control.SWITCH
            : AppDrawerCapsuleLayout.Control.NONE;
        AppDrawerCapsuleLayout.Result c = AppDrawerCapsuleLayout.resolve(
            new AppDrawerCapsuleLayout.Input(in.density, 0, 0, in.availableWidthPx, height,
                keyboardTop, px(AppDrawerCapsuleLayout.HEIGHT_DP, in.density), control,
                in.switchWidthPx, in.foldedWidthPx, in.foldedLeadPx, !in.searchAtBottom));
        int controlHeight = c.controlBottomPx - c.controlTopPx;
        int switchMax = AppDrawerCapsuleLayout.switchMaxWidthPx(c.capsuleWidthPx(), in.density);
        int switchRight = in.availableWidthPx - c.controlRightPx;
        if (c.atTop) {
            // On top the capsule and its control are placed from the top edge; the list runs to
            // the floor and keeps the inset under its last row, as the stack on top did.
            int floorMargin = height - c.listBottomPx;
            return new Result(side, c.controlTopPx, controlHeight,
                Math.min(betweenMargins, switchMax), c.capsuleTopPx, c.capsuleHeightPx(),
                c.capsuleWidthPx(), 0, c.gridTopPx, floorMargin, in.bottomInsetPx,
                c.capsuleLeftPx, c.capsuleTopPx, c.capsuleLeftPx, c.capsuleTopPx,
                c.capsuleHeightPx(), in.bottomInsetPx, 0, 0, false, c, switchRight, 0,
                floorMargin);
        }
        int searchBottom = height - c.capsuleBottomPx;
        int contentBottom = height - c.gridBottomPx;
        int listBottom = height - c.listBottomPx;
        int barTop = known ? c.capsuleTopPx : 0;
        return new Result(side, 0, controlHeight, Math.min(betweenMargins, switchMax), 0,
            c.capsuleHeightPx(), c.capsuleWidthPx(), searchBottom, c.gridTopPx, contentBottom, 0,
            c.capsuleLeftPx, barTop, c.capsuleLeftPx, barTop, c.capsuleHeightPx(), 0,
            c.listBottomPx - c.gridBottomPx, height - c.controlBottomPx, false, c,
            switchRight, height - c.noResultsBottomPx, listBottom);
    }

    /** The stand-in height {@link #resolveCapsule} solves against before the first layout. */
    private static final int UNKNOWN_HEIGHT_PX = 1 << 20;

    /**
     * Where the bar is at one fold fraction: the pill view stays laid out as the full bar and is
     * moved by {@code translationX/Y} (a draw-time transform, no layout) while it draws the capsule
     * between {@code drawnLeft} and {@code drawnRight} in its own coordinates.
     */
    public static final class Morph {
        public float translationX;
        public float translationY;
        public float drawnLeft;
        public float drawnRight;
    }

    /**
     * The bar at {@code fraction} (0 the full bar, 1 the round button), written into {@code out}.
     * The capsule keeps the edge nearest its corner and narrows toward it, so the glyph rides to
     * the middle of the circle; the view slides in a straight line to the corner. Trmx's capsule
     * stays where it is and narrows from both ends to its centred folded pill.
     */
    public static void morph(@NonNull Result r, float fraction, @NonNull Morph out) {
        float f = Math.max(0f, Math.min(1f, fraction));
        AppDrawerCapsuleLayout.Result capsule = r.capsule;
        if (capsule != null) {
            out.translationX = 0f;
            out.translationY = 0f;
            out.drawnLeft = f * (capsule.foldedLeftPx - capsule.capsuleLeftPx);
            out.drawnRight = capsule.capsuleWidthPx()
                - f * (capsule.capsuleRightPx - capsule.foldedRightPx);
            return;
        }
        float width = r.searchWidthPx;
        float narrow = Math.max(0f, width - r.buttonSizePx);
        boolean toRight = r.buttonLeftPx > r.barLeftPx;
        float originFinal = toRight ? r.buttonLeftPx - narrow : r.buttonLeftPx;
        out.translationX = f * (originFinal - r.barLeftPx);
        out.translationY = f * (r.buttonTopPx - r.barTopPx);
        out.drawnLeft = toRight ? f * narrow : 0f;
        out.drawnRight = toRight ? width : width - f * narrow;
    }

    /** The bar's width for {@code contentWidthPx} between the side margins. */
    static int searchWidthPx(int contentWidthPx, float density) {
        int share = Math.round(contentWidthPx * SEARCH_WIDTH_SHARE);
        int clamped = Math.max(px(SEARCH_MIN_WIDTH_DP, density),
            Math.min(px(SEARCH_MAX_WIDTH_DP, density), share));
        return Math.max(0, Math.min(contentWidthPx, clamped));
    }

    private static int px(float dp, float density) {
        return Math.round(dp * density);
    }
}
