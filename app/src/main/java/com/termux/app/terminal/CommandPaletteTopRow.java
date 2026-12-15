package com.termux.app.terminal;

/**
 * Where the Dock's top row ends on screen, for the bar's palette to stop under it. A Trmx palette
 * host that also implements this is read by {@link TerminalCommandPaletteController}; without it
 * the palette reaches up to Android's status bar.
 */
public interface CommandPaletteTopRow {

    /** No top row. */
    CommandPaletteTopRow NONE = () -> Float.NaN;

    /**
     * The bottom of the Dock's top row on screen (the row standing under Android's status bar),
     * px; NaN while it is not shown. The palette never rises into it.
     */
    float topRowBottomOnScreen();
}
