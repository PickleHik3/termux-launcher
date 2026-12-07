package com.termux.app.editmode;

/**
 * Where edit mode's card stands, in the overlay's pixels. The strip holds the very bottom (it never
 * moves for a card, round 3); a card stands low, in thumb reach, just above the surface it edits so
 * the change is judged on the real thing, and never lower than the strip.
 */
public final class EditModePlacement {

    /** A surface that is not on screen. */
    public static final int OFF_SCREEN = Integer.MIN_VALUE;

    private EditModePlacement() { }

    /**
     * The card's distance from the overlay's bottom edge: above the surface's top when the surface
     * is on screen, else above the strip; {@code gapPx} clear of either.
     *
     * @param surfaceTopPx the edited surface's top in the overlay, or {@link #OFF_SCREEN}
     */
    public static int cardBottomMarginPx(int overlayHeightPx, int surfaceTopPx, int stripHeightPx,
                                         int gapPx) {
        int clear = stripHeightPx;
        if (surfaceTopPx != OFF_SCREEN && surfaceTopPx < overlayHeightPx) {
            clear = Math.max(clear, overlayHeightPx - Math.max(0, surfaceTopPx));
        }
        return clear + gapPx;
    }

    /** The keyboard reach a card places from: only a keyboard the launcher owns counts, an inherited one is 0. */
    public static int ownedImeBottomPx(boolean owned, int imeBottomPx) {
        return owned ? Math.max(0, imeBottomPx) : 0;
    }

    /**
     * How much of the overlay's foot the system keyboard covers: its reach up from the window's
     * bottom less the band of the window below the overlay's own bottom. 0 while it is not up, or
     * when the window was already resized for it.
     */
    public static int imeOverlapPx(boolean imeVisible, int imeBottomPx, int windowHeightPx,
                                   int overlayBottomInWindowPx) {
        if (!imeVisible || imeBottomPx <= 0) return 0;
        return Math.max(0, imeBottomPx - Math.max(0, windowHeightPx - overlayBottomInWindowPx));
    }

    /**
     * A card's bottom margin lifted clear of the system keyboard: {@code marginPx} as it is, or
     * higher when the keyboard (covering {@code imeOverlapPx} of the overlay's foot, whose own
     * bottom padding is {@code paddingBottomPx}) would cover the card's foot.
     */
    public static int cardMarginAboveImePx(int marginPx, int imeOverlapPx, int paddingBottomPx,
                                           int gapPx) {
        if (imeOverlapPx <= 0) return marginPx;
        return Math.max(marginPx, imeOverlapPx - paddingBottomPx + gapPx);
    }

    /**
     * How far edit mode lifts the control bar so it stands {@code gapPx} above the strip (as the
     * prototype: the strip keeps the very bottom, the bar stays in sight and in reach above it):
     * 0 when the bar's bottom ({@code barBottomPx}, where it is laid out) is above that already,
     * as with the keyboard up. Overlay pixels from the top.
     */
    public static int barLiftPx(int barBottomPx, int stripTopPx, int gapPx) {
        return Math.max(0, barBottomPx - (stripTopPx - Math.max(0, gapPx)));
    }

    /**
     * Where the bar's bottom stands before edit mode's lift: where it is laid out
     * ({@code laidOutBottomPx}) and its ride on the keyboard ({@code rideTyPx}, the part of its
     * translation that carries it from a layout not landed yet to where the stack carries it). The
     * lift is read from this, not from the layout alone: a layout landing moves the box and the
     * ride takes it back in the same pass, so lift, ride and box answer one drawn place.
     */
    public static int riddenBottomPx(int laidOutBottomPx, float rideTyPx) {
        return laidOutBottomPx + Math.round(rideTyPx);
    }

    /**
     * The higher of two surfaces' tops (the smaller number), either {@link #OFF_SCREEN}: what a
     * card must stand above when the keyboard and the bar are both in sight.
     */
    public static int highest(int aTopPx, int bTopPx) {
        if (aTopPx == OFF_SCREEN) return bTopPx;
        if (bTopPx == OFF_SCREEN) return aTopPx;
        return Math.min(aTopPx, bTopPx);
    }

    /**
     * Where the bar's top stands once lifted by {@code liftPx}: from where it is laid out
     * ({@code laidOutTopPx}, its translation taken out) and its ride, never from where it happens
     * to be drawn now. After a turn the bar's translation is reset while the previous lift is
     * still remembered, so reading the drawn place put the card's first layout under the bar.
     */
    public static int settledBarTopPx(int laidOutTopPx, float rideTyPx, int liftPx) {
        return laidOutTopPx + Math.round(rideTyPx) - liftPx;
    }

    /**
     * How high the Wallpaper card may reach, in the overlay: {@code gapPx} under the status bar's
     * bottom while the status bar stands on top ({@code statusBottomPx}), else {@code gapPx} under
     * the system bar ({@code topInsetPx}; the status bar off or at the bottom: {@link #OFF_SCREEN}).
     */
    public static int tallCardTopPx(int statusBottomPx, int topInsetPx, int gapPx) {
        int top = Math.max(0, topInsetPx);
        if (statusBottomPx != OFF_SCREEN) top = Math.max(top, statusBottomPx);
        return top + gapPx;
    }

    /**
     * The Wallpaper card's tallest: from its bottom up to {@code topPx} ({@link #tallCardTopPx}).
     * {@code roomPx} is what its parent offers, from the overlay's top to the card's bottom; the
     * room above the keyboard or the bar still wins, {@code gapPx} clear of the top as every card.
     */
    public static int tallCardMaxHeightPx(int roomPx, int topPx, int gapPx) {
        return Math.max(0, Math.min(roomPx - gapPx, roomPx - topPx));
    }
}
