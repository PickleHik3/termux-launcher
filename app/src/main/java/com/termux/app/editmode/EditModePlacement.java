package com.termux.app.editmode;

/**
 * Where the system keyboard stands against edit mode's overlay, in the overlay's pixels: the
 * sheet's card stands above it ({@link MiniatureGeometry.Pose#cardTop}).
 */
public final class EditModePlacement {

    private EditModePlacement() { }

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
}
