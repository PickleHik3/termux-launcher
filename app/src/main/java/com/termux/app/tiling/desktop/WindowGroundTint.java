package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;

import com.termux.app.look.TerlGlass;
import com.termux.terminal.TerminalColors;
import com.termux.terminal.TextStyle;

/**
 * How the Windows Tint reaches a flat window ground (Blur 0, Solid), as it reaches the glass:
 * a shell's palette background moves by what the Tint adds, a card's surface takes the Tint's mix.
 * Auto (no hue) or an amount of 0 leaves a ground as it was. The activity supplies the glass's own
 * mix through {@link Mix}; the rule is here.
 */
public final class WindowGroundTint {

    private WindowGroundTint() { }

    /** The glass factory's tint: {@code hue} at {@code amountPercent} mixed over {@code background}. */
    public interface Mix {
        int tintBase(@NonNull String hue, int amountPercent, int background);
    }

    /** Whether the Tint changes a ground at all. */
    public static boolean tints(@NonNull TerlGlass.Worn windows) {
        return windows.tintHue != null && windows.tintAmountPercent > 0;
    }

    /**
     * A shell's ground: the palette's background moved by what the Tint adds to the glass's own
     * ink, so the foreground colours are never touched.
     */
    public static int shell(@NonNull TerlGlass.Worn windows, @NonNull Mix mix, int background) {
        if (!tints(windows)) return background;
        return WindowLook.withTintShift(background,
            mix.tintBase(windows.tintHue, 0, background),
            mix.tintBase(windows.tintHue, windows.tintAmountPercent, background));
    }

    /** A flat card's ground: the surface colour with the Tint mixed in. */
    public static int flat(@NonNull TerlGlass.Worn windows, @NonNull Mix mix, int surface) {
        if (!tints(windows)) return surface;
        return mix.tintBase(windows.tintHue, windows.tintAmountPercent, surface);
    }

    /** The terminal palette's default foreground, the ink a terminal pane's veil is solved for. */
    public static int paletteForeground() {
        return TerminalColors.COLOR_SCHEME.mDefaultColors[TextStyle.COLOR_INDEX_FOREGROUND];
    }
}
