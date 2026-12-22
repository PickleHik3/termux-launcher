package com.termux.app.terminal;

import android.graphics.Color;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;

import com.termux.app.tiling.desktop.PaneInkFloor;
import com.termux.view.ContrastFloor;

/**
 * What a pane wearing a fixed colour scheme (wallpaper colours off) shows behind its text, and
 * whether that text is held pale. The scheme brings its own background, so neither follows the
 * light or dark theme. Pure.
 */
public final class FixedSchemeGround {

    /** The opaque colour the text stands on. */
    @ColorInt public final int surface;
    /**
     * Whether text is never darkened to reach its contrast floor: a dark scheme's, where white
     * reads on {@link #surface}. A see-through Look over a bright wallpaper shows the wallpaper
     * instead of the scheme, and dark text is the readable one there.
     */
    public final boolean heldPale;

    private FixedSchemeGround(@ColorInt int surface, boolean heldPale) {
        this.surface = surface;
        this.heldPale = heldPale;
    }

    /**
     * @param background the scheme's background as the panes wear it, the Tint mixed in
     * @param foreground the scheme's foreground
     * @param wallpaper the wallpaper behind the panes; {@link Color#TRANSPARENT} for none
     * @param lookAlpha the panes' ground alpha (0 to 255) from the Windows Opacity
     * @param floorShare how far the Look lets the floor thicken that ground, percent
     */
    @NonNull
    public static FixedSchemeGround of(@ColorInt int background, @ColorInt int foreground,
                                       @ColorInt int wallpaper, int lookAlpha, int floorShare) {
        int opaque = background | 0xFF000000;
        if (Color.alpha(wallpaper) == 0) return new FixedSchemeGround(opaque, whiteReads(opaque));
        if (whiteReads(opaque)) {
            int lifted = over(opaque, PaneInkFloor.groundAlpha(true, lookAlpha, wallpaper, opaque,
                foreground, floorShare), wallpaper);
            if (whiteReads(lifted)) return new FixedSchemeGround(lifted, true);
        }
        return new FixedSchemeGround(over(opaque, lookAlpha, wallpaper), false);
    }

    private static boolean whiteReads(@ColorInt int ground) {
        return ContrastFloor.contrast(Color.WHITE, ground) >= ContrastFloor.TEXT;
    }

    private static int over(@ColorInt int color, int alpha, @ColorInt int wallpaper) {
        return ContrastFloor.composite((alpha << 24) | (color & 0xFFFFFF), wallpaper);
    }
}
