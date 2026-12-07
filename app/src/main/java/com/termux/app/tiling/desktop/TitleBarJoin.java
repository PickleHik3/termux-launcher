package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import com.termux.app.tiling.WindowKind;

/**
 * How a window's titlebar meets the content beside it (spec {@code terl-title-bar-2026-12-02.md},
 * "2026-12-07: the bar meets the content"). A shell whose row facing the bar is one solid colour (a
 * full-screen app's bar) gives the bar that colour and no fade; a Linux window and a Display end the
 * bar in a straight edge; everything else keeps the tint and its fade. Pure: the strip asks again
 * when the kind, the sampled row or the look changes, and applies the answer.
 */
final class TitleBarJoin {

    /** The ink on a light bar and on a dark one, for a bar that wears a terminal's own colour. */
    static final int INK_ON_LIGHT = 0xFF121212;
    static final int INK_ON_DARK = 0xFFF2F2F2;

    private TitleBarJoin() {}

    /** Whether {@code rowColour} (0 for none, as the terminal's sampler answers) is a colour to wear. */
    static boolean hasRow(int rowColour) {
        return (rowColour >>> 24) != 0;
    }

    /** Whether the bar of a {@code kind} window wears the colour of the row facing it. */
    static boolean wearsRow(@NonNull WindowKind kind, int rowColour) {
        return kind == WindowKind.SHELL && hasRow(rowColour);
    }

    /** The bar's colour: the row's as the terminal draws it, else {@code tint}, today's. */
    static int barColour(@NonNull WindowKind kind, int rowColour, int tint) {
        return wearsRow(kind, rowColour) ? rowColour : tint;
    }

    /**
     * Whether the bar's tint eases out into the body: not when it wears the row's colour, and not
     * for a Linux window or a Display, whose bar ends straight. A shell and an assistant card keep it.
     */
    static boolean fades(@NonNull WindowKind kind, int rowColour) {
        if (kind == WindowKind.LINUX_APP || kind == WindowKind.DISPLAY) return false;
        return !wearsRow(kind, rowColour);
    }

    /** The label and pill ink: {@code defaultInk} on today's bar, light or dark by the colour it wears. */
    static int ink(@NonNull WindowKind kind, int rowColour, int defaultInk) {
        if (!wearsRow(kind, rowColour)) return defaultInk;
        return ColorUtils.calculateLuminance(rowColour | 0xFF000000) > 0.5 ? INK_ON_LIGHT : INK_ON_DARK;
    }
}
