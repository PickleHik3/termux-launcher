package com.termux.app.terminal;


import androidx.annotation.ColorInt;
import androidx.annotation.Nullable;

import com.termux.app.chrome.ChromeInk;
import com.termux.app.chrome.GlassInk;
import com.termux.app.chrome.OnGlass;
import com.termux.app.theme.SchemeTone;

/**
 * What a float's titlebar offers and what its buttons do to the float's shape. Pure, so the button
 * set, the slot arithmetic and Maximise's memory are asserted without a window to float.
 *
 * <p>The titlebar is the one floating-pane design (Trmx glossary, "Titlebar"): a strip along
 * the float's top carrying the drag handle and the buttons. The host declares which buttons it
 * offers by whether it has somewhere for Minimise to go; Maximise and Close are always there. Dock
 * is not on the strip: it is in the menu a long press on the handle opens ({@link #handleMenu}),
 * so no glyph on the strip reads as Split.
 */
public final class FloatTitlebarPolicy {

    private FloatTitlebarPolicy() {}

    /**
     * The colour the strip's glyphs and grip are drawn in.
     *
     * <p>On glass it is the theme's neutral on the
     * chrome's one polarity ({@link #neutralSeed}, the paler of {@code onSurface} and
     * {@code surfaceBase} under pale ink), at full alpha on a focused float and an unfocused one
     * alike. The strip's own tint is not what the eye sees under it, the wallpaper through it is,
     * and {@code polarity} is what has measured that: solved against the tint alone, the glyphs came
     * out near black over a dark wallpaper and read as disabled.
     *
     * <p>On the plain panel, or before any polarity is published, the strip is its own opaque
     * surface ({@code stripSurface}) and the ink is {@code onSurface} made legible on it, a step
     * quieter on an unfocused float so focus stays readable.
     */
    @ColorInt
    public static int glyphInk(boolean glass, @Nullable ChromeInk.Polarity polarity,
                               @ColorInt int onSurface, @ColorInt int surfaceBase,
                               @ColorInt int stripSurface, boolean focused) {
        if (glass && polarity != null) {
            return OnGlass.withAlpha(neutralSeed(onSurface, surfaceBase,
                polarity == ChromeInk.Polarity.PALE_INK), 255);
        }
        return GlassInk.legible(stripSurface, onSurface, OnGlass.TARGET_LARGE_TEXT,
            focused ? 255 : 170);
    }

    /**
     * Whichever of a role's two authored colours is the chrome's own ink right now.
     *
     * <p>A role like "text on a surface" is declared twice — {@code termuxColorOnSurface} is
     * {@code #171C24} in {@code values/} and {@code #E8EDF7} in {@code values-night/} — but only
     * the running mode's copy is reachable through the theme. Its opposite is reachable all the
     * same: the surface the role was authored against is the same pair upside down, so
     * {@code onSurface} and {@code surfaceBase} together are the dark ink and the pale one in
     * either mode. Which is which is read off the colours, never off the night qualifier.</p>
     */
    @ColorInt
    public static int neutralSeed(@ColorInt int onSurface, @ColorInt int surfaceBase, boolean pale) {
        boolean onSurfaceIsPaler = SchemeTone.tone(onSurface) >= SchemeTone.tone(surfaceBase);
        if (pale) return onSurfaceIsPaler ? onSurface : surfaceBase;
        return onSurfaceIsPaler ? surfaceBase : onSurface;
    }

}
