package com.termux.app.chrome;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.look.TerlGlass;
import com.termux.app.look.TerlLookStore;
import com.termux.app.tiling.desktop.WindowLook;

/**
 * The specs Terl's glass wears, built from {@link TerlGlass.Worn} (never from v1's look grid for a
 * number the Terl look owns): the one place the activity's three Terl glass paths (a sheet, the
 * bar's palette, a window on either route) take their tint from. The Tint colour's hue is the
 * factory's, {@link #hueName}.
 */
public final class TerlGlassSpecs {

    private TerlGlassSpecs() { }

    /** A sheet's, the bar's or the palette's spec at the Blur and Opacity it was asked for. */
    @NonNull
    public static GlassStack.Spec surface(@NonNull ElementGlass global, float radiusPx,
                                          @Nullable GlassRefraction.Look fancier, int blurDp,
                                          int opacityPercent, int tintAmountPercent) {
        return SheetGlass.terlSpec(global, radiusPx, fancier, blurDp, opacityPercent)
            .withTintStrength(tintAmountPercent);
    }

    /** {@link #surface} at everything {@code worn} says. */
    @NonNull
    public static GlassStack.Spec surface(@NonNull ElementGlass global, float radiusPx,
                                          @Nullable GlassRefraction.Look fancier,
                                          @NonNull TerlGlass.Worn worn) {
        return surface(global, radiusPx, fancier, worn.blurDp, worn.opacityPercent,
            worn.tintAmountPercent);
    }

    /**
     * A window's ground spec on either route (the stored frame's, the Live picture's): one builder,
     * so the two carry the same Blur, Opacity and tint amount, and {@link #hueName} the same hue.
     */
    @NonNull
    public static GlassStack.Spec window(@NonNull ElementGlass global, float radiusPx,
                                         @Nullable GlassRefraction.Look fancier, int blurDp,
                                         int opacityPercent, @NonNull TerlGlass.Worn worn) {
        return WindowLook.groundSpec(global.spec(radiusPx, fancier)
            .withTintStrength(worn.tintAmountPercent), blurDp, opacityPercent);
    }

    /** The Tint colour {@code worn} mixes in, as the glass factory takes it: Auto for none. */
    @NonNull
    public static String hueName(@NonNull TerlGlass.Worn worn) {
        return worn.tintHue != null ? worn.tintHue : TerlLookStore.TINT_AUTO;
    }
}
