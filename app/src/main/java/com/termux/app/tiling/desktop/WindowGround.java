package com.termux.app.tiling.desktop;

import android.graphics.Color;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.glass.GlassService;
import com.termux.app.glass.WindowSpot;
import com.termux.app.look.TrmxGlass;
import com.termux.view.ContrastFloor;

/**
 * What a terminal's window in a Workspace lays over its glass, for a page that looks like one (the Assistant's, ADR
 * 0099): the terminals' background with the Tint, at the Windows Opacity, thickened where a window's is
 * ({@link PaneInkFloor}). Its text is held to read on {@link #face}, as a terminal's is.
 */
public final class WindowGround {

    @ColorInt public final int colour;
    /** The opaque colour text stands on: {@link #colour} over the wallpaper where it reads worst. */
    @ColorInt public final int face;
    /** Its text is the lighter of the two. */
    public final boolean pale;
    /** The contrast the user's Contrast asks of text. */
    public final double target;

    WindowGround(@ColorInt int colour, @ColorInt int face, boolean pale, double target) {
        this.colour = colour;
        this.face = face;
        this.pale = pale;
        this.target = target;
    }

    /**
     * The ground at {@code spot} in the terminals' {@code background} and {@code foreground}; in the theme's own
     * {@code surface} and {@code onSurface} where the terminals wear a light scheme in the dark theme: a page has no
     * light side there. Its words are pale where a terminal's are {@code heldPale}, else on the side that reads.
     */
    @NonNull
    public static WindowGround at(@NonNull WindowSpot spot, @NonNull GlassService glass, @NonNull PaneGroundTint tint,
                                  @NonNull TrmxGlass.Worn windows, double target, boolean heldPale,
                                  @ColorInt int background, @ColorInt int foreground, @ColorInt int surface, @ColorInt int onSurface) {
        boolean night = paler(onSurface, surface);
        if (night && !paler(foreground, background)) {
            background = surface;
            foreground = onSurface;
        }
        int ground = tint.shell(background) | 0xFF000000;
        int alpha = glass.paneGroundAlpha(spot, PaneLook.glassAlpha(windows.opacityPercent), ground, foreground);
        int colour = (alpha << 24) | (ground & 0xFFFFFF);
        int behind = alpha >= 255 ? ground : glass.behindPane(spot, foreground);
        // Where no wallpaper shows, a window's own background is all there is.
        if (Color.alpha(behind) == 0) colour = ground;
        int face = Color.alpha(behind) == 0 ? ground : ContrastFloor.composite(colour, behind);
        boolean pale = night || heldPale || paler(ContrastFloor.atLeast(foreground, face, target), face);
        return new WindowGround(colour, face, pale, target);
    }

    private static boolean paler(@ColorInt int text, @ColorInt int ground) {
        return ContrastFloor.luminance(text) > ContrastFloor.luminance(ground);
    }

    @Override public boolean equals(@Nullable Object other) {
        if (!(other instanceof WindowGround)) return false;
        WindowGround that = (WindowGround) other;
        return colour == that.colour && face == that.face && pale == that.pale && target == that.target;
    }

    @Override public int hashCode() {
        return (colour * 31 + face) * 31 + (pale ? 1 : 0);
    }
}
