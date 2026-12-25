package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * A bare window's title line (spec bare-single-window 2026-12-16), pure: where it stands in the
 * chrome layer and which of its corners are round. Joined under the top row it runs the row's
 * width, square where it meets the row and round below; with no row to join it stands alone in
 * the row's place, under Android's status bar. The view applies the answer ({@link TitleLineView}).
 */
public final class TitleLine {

    private TitleLine() {}

    /** What a bare window shows on the line. */
    public interface Content {
        /**
         * Draws the window's line into {@code canvas}, whose origin is {@code line}'s, across where
         * the window stands on screen now, its bar's top at {@code bandTopPx}, its parts in {@code ink}.
         */
        void drawLine(@NonNull android.graphics.Canvas canvas, @NonNull android.view.View line, int bandTopPx,
                      int ink);

        /** How much of the line shows, 0 to 1: it fades with its window's bar on the way to full screen and back. */
        default float lineFade() {
            return 1f;
        }

        /** Whether the window wants the user: the line glows amber. */
        boolean wantsAttention();

        /** The line to draw again whenever the window's line changes; null to stop. */
        void watchLine(@androidx.annotation.Nullable android.view.View line);
    }

    /** Where the line stands in its layer, px, and its shape. */
    public static final class Place {
        public final int left;
        public final int top;
        public final int right;
        public final int bottom;
        /** Where the band holding its parts starts: below any room behind Android's status bar. */
        public final int bandTop;
        /** Whether its top corners are square (joined under the row, or flush with the screen's top). */
        public final boolean squareTop;
        /** Its round corners' radius, px. */
        public final float cornerPx;
        /** Whether it is joined to a bar, which then squares its own corners there. */
        public final boolean joined;
        /** Whether it stands on the Dock: square at its bottom, round on top. */
        public final boolean squareBottom;

        Place(int left, int top, int right, int bottom, int bandTop, boolean squareTop, float cornerPx,
              boolean joined) {
            this(left, top, right, bottom, bandTop, squareTop, false, cornerPx, joined);
        }

        Place(int left, int top, int right, int bottom, int bandTop, boolean squareTop, boolean squareBottom,
              float cornerPx, boolean joined) {
            this.left = left;
            this.top = top;
            this.right = Math.max(left, right);
            this.bottom = Math.max(top, bottom);
            this.bandTop = Math.max(top, Math.min(this.bottom, bandTop));
            this.squareTop = squareTop;
            this.cornerPx = Math.max(0f, cornerPx);
            this.joined = joined;
            this.squareBottom = squareBottom;
        }

        public int width() {
            return right - left;
        }

        public int height() {
            return bottom - top;
        }

        @Override public boolean equals(Object o) {
            if (!(o instanceof Place)) return false;
            Place p = (Place) o;
            return left == p.left && top == p.top && right == p.right && bottom == p.bottom
                && bandTop == p.bandTop && squareTop == p.squareTop && cornerPx == p.cornerPx
                && joined == p.joined && squareBottom == p.squareBottom;
        }

        @Override public int hashCode() {
            int h = left;
            h = 31 * h + top;
            h = 31 * h + right;
            h = 31 * h + bottom;
            h = 31 * h + bandTop;
            h = 31 * h + (squareTop ? 1 : 0);
            h = 31 * h + Float.floatToIntBits(cornerPx);
            h = 31 * h + (squareBottom ? 1 : 0);
            return 31 * h + (joined ? 1 : 0);
        }

        @NonNull @Override public String toString() {
            return "Place[" + left + "," + top + "," + right + "," + bottom + " band " + bandTop
                + (squareTop ? " square" : "") + " r" + cornerPx + (joined ? " joined" : "") + "]";
        }
    }

    /** The round corners of a line {@code lineHeightPx} tall that carries on a corner of {@code cornerPx}. */
    static float cornerPx(float cornerPx, int lineHeightPx) {
        return Math.max(0f, Math.min(cornerPx, Math.max(0, lineHeightPx)));
    }

    /**
     * The corner of a line that makes one card with its bar: the bar's own, whose arc runs on into the
     * bar where the line is lower ({@link JoinedCorner}), or held to the line where Android can't cut that.
     */
    private static float joinedCornerPx(float barCornerPx, int lineHeightPx) {
        return JoinedCorner.CUTS ? Math.max(0f, barCornerPx) : cornerPx(barCornerPx, lineHeightPx);
    }

    /**
     * Joined under the top row standing from {@code barLeft} to {@code barRight}, its bottom at
     * {@code barBottom}: as wide as the row, square on top, round below with the row's own corner
     * ({@code rowCornerPx}, none when the row's corners are square).
     */
    @NonNull
    public static Place underRow(int barLeft, int barRight, int barBottom, int lineHeightPx, float rowCornerPx) {
        int height = Math.max(0, lineHeightPx);
        return new Place(barLeft, barBottom, barRight, barBottom + height, barBottom, true,
            joinedCornerPx(rowCornerPx, height), true);
    }

    /**
     * {@code place} ending where the windows do, {@code leftPx} and {@code rightPx} in from the sides
     * of a layer {@code layerWidth} wide: the Dock beside them in landscape starts under the top
     * row, level with a framed window, and the line's glass must not lie over it. The row goes on
     * square past that end, so the line's corner keeps to the line.
     */
    @NonNull
    static Place besideDock(@NonNull Place place, int leftPx, int rightPx, int layerWidth) {
        int left = Math.max(place.left, leftPx);
        int right = Math.min(place.right, layerWidth - rightPx);
        if (left == place.left && right == place.right) return place;
        return new Place(left, place.top, right, place.bottom, place.bandTop, place.squareTop,
            place.squareBottom, cornerPx(place.cornerPx, place.height()), place.joined);
    }

    /**
     * Joined on top of the Dock, whose outline runs from {@code dockLeft} to {@code dockRight} with
     * its top at {@code dockTop}: as wide as the Dock, square at the bottom, round on top with the
     * Dock's corner ({@code dockCornerPx}).
     */
    @NonNull
    public static Place onDock(int dockLeft, int dockRight, int dockTop, int lineHeightPx, float dockCornerPx) {
        int height = Math.max(0, lineHeightPx);
        return new Place(dockLeft, dockTop - height, dockRight, dockTop, dockTop - height, false, true,
            joinedCornerPx(dockCornerPx, height), true);
    }

    /** The least room the line's name and its pill need on either side of the camera, dp. */
    private static final float CAMERA_SIDE_DP = 48f;

    /**
     * The room {@link #aloneAtTop} keeps over the lone line for the camera, px: {@code cutoutPx},
     * or, once the line rises to the screen's top beside the camera's {@code box} (null out of Full
     * screen) as the top bar does ({@link TopBarCamera}), only what clears the screen's round corner
     * ({@code screenCornerPx}): its card's ends Floating, its name Docked, with the row's gap over it.
     */
    static int cutoutOverPx(@androidx.annotation.Nullable int[] box, boolean docked, int layerWidth, int sidePx,
                            int lineHeightPx, int cutoutPx, float screenCornerPx, float density) {
        int side = docked ? 0 : Math.max(0, sidePx);
        int gap = StatusPlacement.topBarTopPx(0, 0, density);
        int top = Math.max(gap, com.termux.app.chrome.FullScreenCornerPolicy.cornerClearGapPx(
            docked ? gap : side, docked ? 0f : lineHeightPx / 2f, screenCornerPx));
        TopBarCamera.Answer answer = TopBarCamera.answer(box, false, side, layerWidth - side, top,
            top + lineHeightPx, Math.round(CAMERA_SIDE_DP * density));
        if (!answer.rises) return cutoutPx;
        return docked ? top : top - gap;
    }

    /**
     * Alone in the top row's place, the row holding nothing. Docked: full width from the screen's
     * top ({@code layerTopPx} above the layer's), its band under Android's status bar and cutout,
     * square on top. Floating: {@code sidePx} in from each side, where a Floating row stands under
     * the status bar, every corner round ({@code cornerPx}, half its height at most).
     */
    @NonNull
    public static Place aloneAtTop(boolean docked, int layerWidth, int sidePx, int statusBarPx, int cutoutPx,
                                   int layerTopPx, int lineHeightPx, float cornerPx, float density) {
        int height = Math.max(0, lineHeightPx);
        int width = Math.max(0, layerWidth);
        if (docked) {
            int top = -Math.max(0, layerTopPx);
            int band = top + TopStatusBar.dockedInsetPx(statusBarPx, cutoutPx);
            return new Place(0, top, width, band + height, band, true,
                ControlBarMorph.dockedRowCornerPx(cornerPx, cornerPx(cornerPx, height), density), false);
        }
        int side = Math.max(0, Math.min(sidePx, width / 2));
        int top = TopStatusBar.topInLayerPx(statusBarPx, cutoutPx, layerTopPx, density);
        return new Place(side, top, width - side, top + height, top, false,
            Math.min(cornerPx(cornerPx, height), height / 2f), false);
    }
}
