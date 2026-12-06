package com.termux.app.launcher.folder;

import android.content.Context;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.color.MaterialColors;
import com.termux.R;
import com.termux.app.chrome.ChromeInk;
import com.termux.app.chrome.ChromeShade;
import com.termux.app.launcher.popup.AnchoredMenuTheme;
import com.termux.app.material.M3;
import com.termux.app.terminal.FloatTitlebarPolicy;

/**
 * The ink of a folder popup's labels, one rule for Home's popup and the dock's: the titlebar's rule
 * on the chrome's polarity, as the capsule status bar takes it ({@link FloatTitlebarPolicy#glyphInk}).
 * On a panel the wallpaper shows through ({@link #wallpaperShowsThrough}), once the chrome's
 * polarity is published, it is the theme's neutral on that polarity; on a panel whose own colour
 * is most of what is seen, or before any polarity is published, it is onSurface made legible on
 * that colour. The theme's onSurface alone came out dark on dark glass in the light look.
 */
public final class FolderPanelInk {

    private FolderPanelInk() {}

    @ColorInt
    public static int ink(boolean throughGlass, @Nullable ChromeInk.Polarity polarity,
                          @ColorInt int onSurface, @ColorInt int surfaceBase,
                          @ColorInt int surface) {
        return FloatTitlebarPolicy.glyphInk(throughGlass, polarity, onSurface, surfaceBase,
            surface, true);
    }

    /**
     * Whether the wallpaper is most of what is seen through a panel at {@code opacityPercent}: the
     * capsule's tint is faint, but this panel's opacity is the dock's own setting (43 by default)
     * and a dark plate at 80 over a light wallpaper is a dark ground whatever the polarity says.
     */
    public static boolean wallpaperShowsThrough(int opacityPercent) {
        return opacityPercent < 50;
    }

    /** {@link #ink} for a panel of {@code theme} over {@code tintBase}, on the polarity published now. */
    @ColorInt
    public static int resolve(@NonNull Context context, @NonNull AnchoredMenuTheme theme,
                              @ColorInt int tintBase) {
        boolean plate = theme.blurEnabled() && theme.blurRadiusDp() > 0;
        boolean throughGlass = wallpaperShowsThrough(theme.opacityPercent());
        int onSurface = MaterialColors.getColor(context,
            com.termux.shared.R.attr.termuxColorOnSurface,
            ContextCompat.getColor(context, R.color.termux_on_surface));
        int surfaceBase = MaterialColors.getColor(context,
            com.termux.shared.R.attr.termuxColorSurfaceBase,
            ContextCompat.getColor(context, R.color.termux_surface_base));
        // The panel's own colour, opaque: the plate's tint, or the plain menu surface.
        int surface = plate ? (0xFF000000 | tintBase) : (0xFF000000 | M3.surfaceContainer(context));
        return ink(throughGlass, ChromeShade.polarity(), onSurface, surfaceBase, surface);
    }
}
