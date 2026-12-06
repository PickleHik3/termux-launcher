package com.termux.app.chrome;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.look.PrefsLookStore;
import com.termux.app.look.StoredTerlLookStore;
import com.termux.app.look.TerlGlass;
import com.termux.app.look.TerlLookStore;
import com.termux.app.look.TerlLooks;
import com.termux.app.look.TerlSurface;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.Collections;

/**
 * The glass a v1-built surface wears, asked here instead of the v1 look grid: the drawer and the
 * held app's menu (the sheets) and Home's widgets. Under Terl each is built
 * from {@link TerlGlass#resolve} over the Terl look, so a Look, Custom, the Tint and Corners move
 * them as they move the bar; with Terl off the caller's v1 answer comes back untouched.
 *
 * <p>The Terl look is a view over the main preferences ({@link #terlLook}), so every read is
 * live and a preview draft is honoured; the pure functions below take it as an argument.</p>
 */
public final class SheetLook {

    private SheetLook() { }

    /** What a sheet (the drawer, a menu) wears. */
    public static final class Look {
        public final int opacityPercent;
        public final int blurDp;
        public final int grainPercent;
        public final int tintPercent;
        /** Terl's Corners, dp; null with Terl off, where the surface keeps its own corners. */
        @Nullable public final Integer cornersDp;
        /** Terl's Tint colour hue name, or null for Auto and with Terl off (the base look's hue stands). */
        @Nullable public final String tintHue;

        Look(int opacityPercent, int blurDp, int grainPercent, int tintPercent,
             @Nullable Integer cornersDp, @Nullable String tintHue) {
            this.opacityPercent = opacityPercent;
            this.blurDp = blurDp;
            this.grainPercent = grainPercent;
            this.tintPercent = tintPercent;
            this.cornersDp = cornersDp;
            this.tintHue = tintHue;
        }

        /**
         * {@code base} as this look wears it: with Terl off, {@code base} untouched; under Terl
         * the Tint colour's hue (Auto keeps {@code base}'s) at Terl's Tint amount.
         */
        @NonNull
        public GlassLook glassLook(@NonNull GlassLook base) {
            if (cornersDp == null) return base;
            return withHue(base, tintHue).withAmountPercent(tintPercent);
        }

        /** {@code ink} with the Tint colour mixed in at the Tint amount; {@code ink} with Terl off. */
        public int tinted(@NonNull Context context, @NonNull GlassLook base, int ink, int accent) {
            if (cornersDp == null) return ink;
            return GlassSurfaceFactory.withAccent(glassLook(base), context, accent).tintBase(ink);
        }

        /** The tint's opacity, 0..1. */
        public float tintAlpha() {
            return opacityPercent / 100f;
        }

        /** {@link #cornersDp} when Terl set it, else {@code v1Dp}. */
        public int cornersDp(int v1Dp) {
            return cornersDp != null ? cornersDp : v1Dp;
        }
    }

    @Nullable private static SharedPreferences sCachedFor;
    @Nullable private static TerlLookStore sCached;

    /**
     * The Terl look over {@code preferences}, or null when Terl is off (or there is no store):
     * the one switch every caller reads. One store is kept per preferences file, so a per-open
     * or per-pass ask builds nothing.
     */
    @Nullable
    public static synchronized TerlLookStore terlLook(@Nullable TermuxAppSharedPreferences preferences) {
        if (preferences == null || !preferences.isTerlDesktopEnabled()) return null;
        SharedPreferences backing = preferences.getSharedPreferences();
        if (backing == null) return null;
        if (sCached == null || sCachedFor != backing) {
            sCached = new StoredTerlLookStore(new PrefsLookStore(backing),
                Collections.singletonList(TerlLooks.shipped()),
                StoredTerlLookStore.physicalOver(preferences));
            sCachedFor = backing;
        }
        return sCached;
    }

    /**
     * A sheet's glass: SHEETS under Terl, else {@code v1} (the sheets' floor already in it). With
     * neither, the floor and the shipped grain, as {@link SheetGlass} wears with no store.
     */
    @NonNull
    public static Look sheets(@Nullable TerlLookStore terl, @Nullable ElementGlass v1) {
        if (terl == null && v1 != null) {
            return new Look(v1.opacityPercent, v1.blurDp, v1.grainPercent, v1.tintPercent, null, null);
        }
        if (terl == null) {
            return new Look(SheetGlass.OPACITY_FLOOR_PERCENT, 0,
                com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
                    .DEFAULT_VALUE_DOCK_GLASS_GRAIN, 0, null, null);
        }
        TerlGlass.Worn worn = TerlGlass.resolve(TerlSurface.SHEETS, terl);
        return new Look(worn.opacityPercent, worn.blurDp, worn.grainPercent,
            worn.tintAmountPercent, worn.cornersDp, worn.tintHue);
    }

    /**
     * The drawer's glass: {@link #sheets(TerlLookStore, ElementGlass)}, floored under Terl
     * ({@link TerlGlass#resolveFloored}) so a notice or a terminal behind it never reads through.
     * With Terl off, the sheets' as they are.
     */
    @NonNull
    public static Look drawer(@Nullable TerlLookStore terl, @Nullable ElementGlass v1) {
        if (terl == null) return sheets(null, v1);
        TerlGlass.Worn worn = TerlGlass.resolveFloored(terl);
        return new Look(worn.opacityPercent, worn.blurDp, worn.grainPercent,
            worn.tintAmountPercent, worn.cornersDp, worn.tintHue);
    }

    /** {@link #drawer(TerlLookStore, ElementGlass)} over the live preferences. */
    @NonNull
    public static Look drawer(@Nullable TermuxAppSharedPreferences preferences) {
        TerlLookStore terl = terlLook(preferences);
        return drawer(terl, terl != null ? null : SheetGlass.of(preferences));
    }

    /** {@link #sheets(TerlLookStore, ElementGlass)} over the live preferences. */
    @NonNull
    public static Look sheets(@Nullable TermuxAppSharedPreferences preferences) {
        TerlLookStore terl = terlLook(preferences);
        // Under Terl v1's sheet glass is thrown away, so it is not read.
        return sheets(terl, terl != null ? null : SheetGlass.of(preferences));
    }

    /**
     * What Home's widgets wear: HOME_WIDGETS under Terl (the Look's Opacity with no floor, its
     * Blur and grain, Tint, Corners), else {@code v1} as it is.
     */
    @NonNull
    public static LookGlassSpec widgets(@Nullable TerlLookStore terl, @NonNull LookGlassSpec v1) {
        if (terl == null) return v1;
        TerlGlass.Worn worn = TerlGlass.resolve(TerlSurface.HOME_WIDGETS, terl);
        return LookGlassSpec.of(v1.wallpaper, worn.blurDp, worn.opacityPercent, worn.grainPercent,
            worn.tintAmountPercent, worn.cornersDp);
    }

    /**
     * {@code base} wearing the Tint colour of Home's widgets: Terl's hue (Global's, one for every
     * surface) when it names one, else {@code base}. With Terl off, {@code base}.
     */
    @NonNull
    public static GlassLook widgetLook(@Nullable TerlLookStore terl, @NonNull GlassLook base) {
        if (terl == null) return base;
        return withHue(base, TerlGlass.resolve(TerlSurface.HOME_WIDGETS, terl).tintHue);
    }

    @NonNull
    private static GlassLook withHue(@NonNull GlassLook base, @Nullable String hue) {
        return hue == null ? base : base.withHue(GlassLook.Hue.of(hue));
    }

    /** A widget card's Corners, dp: Terl's under Terl, else the v1 Look's. */
    public static int widgetCornersDp(@Nullable TermuxAppSharedPreferences preferences) {
        TerlLookStore terl = terlLook(preferences);
        return terl != null ? terl.cornerRadiusDp() : LookGlassSpec.cornerRadiusDp(preferences);
    }
}
