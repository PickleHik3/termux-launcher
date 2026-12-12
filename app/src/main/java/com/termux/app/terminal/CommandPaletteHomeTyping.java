package com.termux.app.terminal;

import androidx.annotation.NonNull;

/**
 * Typing on Home: a character no binding and no layer took opens the palette with it as the
 * query (spec §5.2). The activity's last overlay offers each typed code point here, from a
 * hardware key and from the launcher's keyboard alike (both reach the overlays' code point
 * channel). Under Trmx Home has nothing else that types, so any key opens it; on v1's wall only
 * with Home's keyboard always on ({@link CommandPalettePlaceRows#typingOpens}).
 */
public final class CommandPaletteHomeTyping {

    private CommandPaletteHomeTyping() {}

    /**
     * Offers {@code codePoint}, typed with Ctrl down or not, to the palette.
     *
     * @param trmx          whether the Trmx desktop is on
     * @param onHome        whether Home is the place in front
     * @param alwaysOn      whether Home's keyboard is always on (v1's wall)
     * @param floatHasFocus whether a Home float holds the typing (v1's wall)
     * @return whether the palette opened with it; false leaves the key to the caller
     */
    public static boolean offer(int codePoint, boolean ctrlDown, boolean trmx, boolean onHome,
                                boolean alwaysOn, boolean floatHasFocus,
                                @NonNull TerminalCommandPaletteController palette) {
        if (ctrlDown || !Character.isValidCodePoint(codePoint)) return false;
        String text = new String(Character.toChars(codePoint));
        if (!CommandPalettePlaceRows.typingOpens(trmx, onHome, alwaysOn, palette.isOpen(),
            floatHasFocus, text)) return false;
        return palette.openWithTypedText(text);
    }
}
