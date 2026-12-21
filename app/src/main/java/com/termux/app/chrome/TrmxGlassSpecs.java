package com.termux.app.chrome;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.look.TrmxGlass;
import com.termux.app.look.TrmxLookStore;

/**
 * The specs Trmx's glass wears, built from {@link TrmxGlass.Worn} (never from v1's look grid for a
 * number the Trmx look owns): the one place the activity's three Trmx glass paths (a sheet, the
 * bar's palette, a window on either route) take their tint from. The Tint colour's hue is the
 * factory's, {@link #hueName}.
 */
public final class TrmxGlassSpecs {

    private TrmxGlassSpecs() { }

    /** A sheet's, the bar's or the palette's spec at the Blur, Opacity and grain it was asked for. */
    @NonNull
    public static GlassStack.Spec surface(float radiusPx, @Nullable GlassRefraction.Look fancier,
                                          int blurDp, int opacityPercent, int grainPercent,
                                          int tintAmountPercent, boolean rim) {
        return SheetGlass.trmxSpec(radiusPx, fancier, blurDp, opacityPercent, grainPercent, rim)
            .withTintStrength(tintAmountPercent);
    }

    /** {@link #surface} at everything {@code worn} says. */
    @NonNull
    public static GlassStack.Spec surface(float radiusPx, @Nullable GlassRefraction.Look fancier,
                                          @NonNull TrmxGlass.Worn worn) {
        return surface(radiusPx, fancier, worn.blurDp, worn.opacityPercent, worn.grainPercent,
            worn.tintAmountPercent, worn.rim);
    }

    /** The Tint colour {@code worn} mixes in, as the glass factory takes it: Auto for none. */
    @NonNull
    public static String hueName(@NonNull TrmxGlass.Worn worn) {
        return worn.tintHue != null ? worn.tintHue : TrmxLookStore.TINT_AUTO;
    }
}
