package com.termux.app.launcher.drawer;

/**
 * Under Trmx, the side gap the drawer's sheet and the command palette keep from the screen's
 * sides: the one Margin ({@code windows.gap}, {@code bar.margin} its alias), never less than the
 * Dock's own air at the sides, so neither ever stands wider than the Dock under it. The one owner
 * of the number; the drawer's open frame and the palette's room both read it. Pure.
 */
public final class SheetSideGap {

    private SheetSideGap() {}

    /**
     * The side gap, px.
     *
     * @param marginPx  the one Margin, px
     * @param dockAirPx the Dock's air at the sides ({@link #dockAirPx}), px; NaN for none
     */
    public static float px(float marginPx, float dockAirPx) {
        float margin = Float.isNaN(marginPx) ? 0f : Math.max(0f, marginPx);
        float air = Float.isNaN(dockAirPx) ? 0f : Math.max(0f, dockAirPx);
        return Math.max(margin, air);
    }

    /**
     * The Dock's air at the sides, px: in a host {@code hostWidthPx} wide, how far in from the
     * nearer side a Dock in a row stands ({@code barLeftPx} to {@code barRightPx}). A rail, or no
     * Dock shown (NaN edges), has no side air to keep: 0.
     */
    public static float dockAirPx(float hostWidthPx, float barLeftPx, float barRightPx) {
        if (Float.isNaN(barLeftPx) || Float.isNaN(barRightPx)) return 0f;
        if (barRightPx - barLeftPx < hostWidthPx / 2f) return 0f;
        return Math.max(0f, Math.min(barLeftPx, hostWidthPx - barRightPx));
    }
}
