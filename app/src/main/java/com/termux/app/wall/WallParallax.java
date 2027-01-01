package com.termux.app.wall;

/**
 * The row's live position, and how wide a wallpaper with no home view on record is: pure and tested.
 *
 * <p>The position is a continuous function of the wall, so a Home page swipe and the seam between two pages
 * move the picture on their own curve and timing, with no jump where one stretch of the row meets the next.
 * Which part of the picture a place shows is {@link WallMap}'s.
 */
public final class WallParallax {

    /** How much wider than the screen the picker crops a managed wallpaper. */
    public static final float SPAN_FACTOR = 1.5f;

    /**
     * A stored picture narrower than this, relative to the screen, is one screen wide as far as
     * the pan is concerned: a wallpaper cropped before the wide picker existed comes out a few
     * pixels either side of the screen once its aspect is measured against a different decor,
     * and those pixels are not a pan worth having.
     */
    private static final float LEGACY_TOLERANCE = 0.05f;

    private WallParallax() {}

    /** The width the picker crops at for a screen {@code screenWidthPx} wide. */
    public static int pickerWidthPx(int screenWidthPx) {
        return Math.max(1, Math.round(Math.max(1, screenWidthPx) * SPAN_FACTOR));
    }

    /**
     * How wide the stored wallpaper is once scaled to the screen's height, in screen pixels —
     * the width of the frame the glass samples. A picture that is not clearly wider than the
     * screen answers exactly one screen: a wallpaper picked before the wide crop simply does not
     * pan until it is picked again. Nothing wider than {@link #SPAN_FACTOR} screens is used
     * either, so the pre-blurred frame's size stays bounded whatever the file holds.
     *
     * @return the span in screen pixels, at least {@code screenWidthPx}
     */
    public static int spanPx(int imageWidth, int imageHeight, int screenWidthPx, int screenHeightPx) {
        int screenWidth = Math.max(1, screenWidthPx);
        if (imageWidth <= 0 || imageHeight <= 0 || screenHeightPx <= 0) return screenWidth;
        long scaled = Math.round((double) imageWidth * screenHeightPx / imageHeight);
        if (scaled < screenWidth * (1.0 + LEGACY_TOLERANCE)) return screenWidth;
        return (int) Math.min(scaled, pickerWidthPx(screenWidth));
    }

    /**
     * The row position while Home's own swipe turns its page: the page at {@code arrivalAt} stands
     * {@code shiftFraction} of a page width off its rest (positive to the right, as a translation),
     * having come from the neighbour on that side.
     */
    public static float innerPosition(float arrivalAt, float shiftFraction) {
        return arrivalAt - Math.max(-1f, Math.min(1f, shiftFraction));
    }

    /**
     * The row position while the wall itself is off its rest: the wall's offset is the signed
     * distance of the pages from the current page's rest (positive: they sit to the right, so
     * what is coming into view is on the current page's left), and the position runs from the
     * current page's {@code currentAt} to the incoming one's {@code neighbourAt} by the fraction
     * of a width travelled. A drag that commits re-bases the offset against the new page, which
     * lands on the same value from either side, so the seam between Home and the Terminal is
     * crossed without a jump.
     */
    public static float slidePosition(float currentAt, float neighbourAt, float wallOffsetPx,
                                      int wallWidthPx) {
        if (wallWidthPx <= 0 || wallOffsetPx == 0f) return currentAt;
        float travelled = Math.min(1f, Math.abs(wallOffsetPx) / wallWidthPx);
        return currentAt + (neighbourAt - currentAt) * travelled;
    }

    /**
     * How far the row has slid, 0 at its first page and 1 at its last: what a shader reads as {@code tlPageOffset}.
     * 0 for a row of one page; held to 0..1 past either end.
     */
    public static float pageFraction(float rowPosition, int rowCount) {
        if (rowCount <= 1) return 0f;
        return Math.max(0f, Math.min(1f, rowPosition / (rowCount - 1)));
    }
}
