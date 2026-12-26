package com.termux.app.terminal;

import androidx.annotation.NonNull;

/**
 * Typing on Home: a character no binding and no layer took opens the palette with it as the
 * query (spec §5.2). The activity's last overlay offers each typed code point here, from a
 * hardware key and from the launcher's keyboard alike (both reach the overlays' code point
 * channel). Home has nothing else that types, so any key opens it
 * ({@link CommandPalettePlaceRows#typingOpens}).
 */
public final class CommandPaletteHomeTyping {

    private CommandPaletteHomeTyping() {}

    /**
     * Offers {@code codePoint}, typed with Ctrl down or not, to the palette.
     *
     * @param onHome        whether Home is in front with no layer open over it
     * @param floatHasFocus whether a Home float holds the typing
     * @return whether the palette opened with it; false leaves the key to the caller
     */
    public static boolean offer(int codePoint, boolean ctrlDown, boolean onHome, boolean floatHasFocus,
                                @NonNull TerminalCommandPaletteController palette) {
        if (ctrlDown || !Character.isValidCodePoint(codePoint)) return false;
        String text = new String(Character.toChars(codePoint));
        if (!CommandPalettePlaceRows.typingOpens(onHome, palette.isOpen(), floatHasFocus, text)) return false;
        return palette.openWithTypedText(text);
    }
}
