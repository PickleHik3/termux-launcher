package com.termux.app.launcher.popup;

/**
 * The host's live look-and-feel, read by the popup module at build and highlight time.
 *
 * <p>Colours are pulled through this interface rather than snapshotted because a menu row is
 * restyled while it is on screen (drag-to-highlight) and must pick up the same colours the host
 * would resolve at that moment.
 */
public interface AnchoredMenuTheme {

    /** Body/label colour for menu rows and their glyphs. */
    int textColor();

    /** Label colour for the row currently under the finger. */
    int selectedTextColor();

    /** Dock opacity, 0..100; the floor of a menu panel's own opacity. */
    int opacityPercent();

    /** Whether the host is running the realtime-blur material. */
    boolean blurEnabled();

    /** Blur radius in dp; blur is skipped when this is not positive. */
    int blurRadiusDp();

    /**
     * The glass plate's grain, 0..100: the dock's own, so a menu carries the same tooth as the
     * surface it opened from. Static, laid once. 0 (the default) draws none.
     */
    default int grainPercent() { return 0; }

    /** The plate's corner radius in px; negative (the default) keeps the theme's medium corner. */
    default float cornerRadiusPx() { return -1f; }

    /** The plate's tint colour for a menu whose own tint is {@code tintBase}; as it is by default. */
    default int plateTint(int tintBase) { return tintBase; }
}
