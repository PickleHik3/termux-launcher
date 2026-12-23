package com.termux.app.terminal;

import android.graphics.Color;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The corner mask over a page or window whose content no outline clips (a surface of its own under
 * the launcher's window): the wall behind it painted into the four arcs outside its rounded rect.
 */
public final class WallCornerMask {

    private WallCornerMask() {}

    /**
     * Whether {@code style} can paint the wall: it has the wallpaper's picture, or a wall that is
     * one opaque colour. Over a wallpaper that cannot be read the colour is only the wall's tint.
     */
    public static boolean canPaint(@Nullable PaneSurfaceStyle style) {
        return style != null
            && (style.wallBehindFrame() != null || Color.alpha(style.wallBehindColor()) == 255);
    }

    /** {@link #feed} for the corners of a Workspace's window, which stand on the Workspace's own ground. */
    public static void feedWindow(@NonNull PaneGlassBackdropView mask, @Nullable PaneSurfaceStyle style,
                                  float radiusPx) {
        mask.setCornerMaskOnGround();
        feed(mask, style, radiusPx);
    }

    /**
     * Feeds {@code mask} the wall as the wall shows it, unblurred and unfrosted, under the wall's
     * own dim, for corners of {@code radiusPx}. A mask that took nothing new is not aimed again.
     */
    public static void feed(@NonNull PaneGlassBackdropView mask, @Nullable PaneSurfaceStyle style,
                            float radiusPx) {
        mask.setCornerMaskRadius(Math.max(0f, radiusPx));
        if (style == null) return;
        if (mask.setGlass(style.wallBehindFrame(), style.paneGlassBlurFrameRect(),
            Color.TRANSPARENT, null, 0, radiusPx, null)) {
            mask.invalidateGlassPosition();
        }
        mask.setParallax(style.wallpaperParallax());
        mask.setCornerMaskFallbackColor(style.wallBehindColor());
    }
}
