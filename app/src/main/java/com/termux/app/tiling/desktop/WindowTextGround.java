package com.termux.app.tiling.desktop;

import android.graphics.Color;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;

import com.termux.view.ContrastFloor;

/**
 * What the terminals' windows show behind their text, for the one palette of all terminals: their own background at
 * the Windows Opacity over the wallpaper. Also whether that text is held pale in a fixed colour scheme (wallpaper
 * colours off), which brings its own background and so does not follow the light or dark theme. Pure.
 */
public final class WindowTextGround {

    /** The opaque colour the text stands on. */
    @ColorInt public final int surface;
    /**
     * Whether text is never darkened to reach its contrast floor: a dark scheme's, where white
     * reads on {@link #surface}. A see-through Look over a bright wallpaper shows the wallpaper
     * instead of the scheme, and dark text is the readable one there.
     */
    public final boolean heldPale;

    private WindowTextGround(@ColorInt int surface, boolean heldPale) {
        this.surface = surface;
        this.heldPale = heldPale;
    }

    /**
     * @param background the background as the panes wear it, the Tint mixed in
     * @param foreground the text's own colour
     * @param wallpaper the wallpaper behind the panes; {@link Color#TRANSPARENT} for none
     * @param lookAlpha the panes' ground alpha (0 to 255) from the Windows Opacity
     * @param floorShare how far the Look lets the floor thicken that ground, percent
     */
    @NonNull
    public static WindowTextGround of(@ColorInt int background, @ColorInt int foreground,
                                       @ColorInt int wallpaper, int lookAlpha, int floorShare) {
        int opaque = background | 0xFF000000;
        if (Color.alpha(wallpaper) == 0) return new WindowTextGround(opaque, whiteReads(opaque));
        if (whiteReads(opaque)) {
            int lifted = over(opaque, PaneInkFloor.groundAlpha(true, lookAlpha, wallpaper, opaque,
                foreground, floorShare), wallpaper);
            if (whiteReads(lifted)) return new WindowTextGround(lifted, true);
        }
        return new WindowTextGround(over(opaque, lookAlpha, wallpaper), false);
    }

    private static boolean whiteReads(@ColorInt int ground) {
        return ContrastFloor.contrast(Color.WHITE, ground) >= ContrastFloor.TEXT;
    }

    private static int over(@ColorInt int color, int alpha, @ColorInt int wallpaper) {
        return ContrastFloor.composite((alpha << 24) | (color & 0xFFFFFF), wallpaper);
    }
}
