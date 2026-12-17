package com.termux.app.chrome;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.look.PrefsLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxGlass;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxLooks;
import com.termux.app.look.TrmxSurface;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.Collections;

/**
 * The glass the drawer and the held app's menu (the sheets) and Home's widgets wear. Each is built
 * from {@link TrmxGlass#resolve} over the Trmx look, so a Look, Custom, the Tint and Corners move
 * them as they move the bar; with no look store the caller's own answer comes back untouched.
 *
 * <p>The Trmx look is a view over the main preferences ({@link #trmxLook}), so every read is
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
        /** Trmx's Corners, dp; null with no look store, where the surface keeps its own corners. */
        @Nullable public final Integer cornersDp;
        /** Trmx's Tint colour hue name, or null for Auto and with no look store (the base look's hue stands). */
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
         * {@code base} as this look wears it: with no look store, {@code base} untouched; else
         * the Tint colour's hue (Auto keeps {@code base}'s) at Trmx's Tint amount.
         */
        @NonNull
        public GlassLook glassLook(@NonNull GlassLook base) {
            if (cornersDp == null) return base;
            return withHue(base, tintHue).withAmountPercent(tintPercent);
        }

        /** {@code ink} with the Tint colour mixed in at the Tint amount; {@code ink} with no look store. */
        public int tinted(@NonNull Context context, @NonNull GlassLook base, int ink, int accent) {
            if (cornersDp == null) return ink;
            return GlassSurfaceFactory.withAccent(glassLook(base), context, accent).tintBase(ink);
        }

        /** The tint's opacity, 0..1. */
        public float tintAlpha() {
            return opacityPercent / 100f;
        }

        /** {@link #cornersDp} when Trmx set it, else {@code v1Dp}. */
        public int cornersDp(int v1Dp) {
            return cornersDp != null ? cornersDp : v1Dp;
        }
    }

    @Nullable private static SharedPreferences sCachedFor;
    @Nullable private static TrmxLookStore sCached;

    /**
     * The Trmx look over {@code preferences}, or null when there is no store. One store is kept
     * per preferences file, so a per-open or per-pass ask builds nothing.
     */
    @Nullable
    public static synchronized TrmxLookStore trmxLook(@Nullable TermuxAppSharedPreferences preferences) {
        if (preferences == null) return null;
        SharedPreferences backing = preferences.getSharedPreferences();
        if (backing == null) return null;
        if (sCached == null || sCachedFor != backing) {
            sCached = new StoredTrmxLookStore(new PrefsLookStore(backing),
                Collections.singletonList(TrmxLooks.shipped()),
                StoredTrmxLookStore.physicalOver(preferences));
            sCachedFor = backing;
        }
        return sCached;
    }

    /**
     * A sheet's glass: SHEETS of the Trmx look, else {@code v1} (the sheets' floor already in it). With
     * neither, the floor and the shipped grain, as {@link SheetGlass} wears with no store.
     */
    @NonNull
    public static Look sheets(@Nullable TrmxLookStore trmx, @Nullable ElementGlass v1) {
        if (trmx == null && v1 != null) {
            return new Look(v1.opacityPercent, v1.blurDp, v1.grainPercent, v1.tintPercent, null, null);
        }
        if (trmx == null) {
            return new Look(SheetGlass.OPACITY_FLOOR_PERCENT, 0,
                com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
                    .DEFAULT_VALUE_DOCK_GLASS_GRAIN, 0, null, null);
        }
        TrmxGlass.Worn worn = TrmxGlass.resolve(TrmxSurface.SHEETS, trmx);
        return new Look(worn.opacityPercent, worn.blurDp, worn.grainPercent,
            worn.tintAmountPercent, worn.cornersDp, worn.tintHue);
    }

    /**
     * The glass under words that must read over anything ({@link TrmxGlass#resolveLegible}): the
     * sheets' with the floors whole in every Look. With no look store, the sheets' as they are.
     */
    @NonNull
    public static Look legible(@Nullable TrmxLookStore trmx, @Nullable ElementGlass v1) {
        if (trmx == null) return sheets(null, v1);
        TrmxGlass.Worn worn = TrmxGlass.resolveLegible(trmx);
        return new Look(worn.opacityPercent, worn.blurDp, worn.grainPercent,
            worn.tintAmountPercent, worn.cornersDp, worn.tintHue);
    }

    /** {@link #legible(TrmxLookStore, ElementGlass)} over the live preferences. */
    @NonNull
    public static Look legible(@Nullable TermuxAppSharedPreferences preferences) {
        TrmxLookStore trmx = trmxLook(preferences);
        return legible(trmx, trmx != null ? null : SheetGlass.of(preferences));
    }

    /**
     * The drawer's glass: {@link #sheets(TrmxLookStore, ElementGlass)}, floored
     * ({@link TrmxGlass#resolveFloored}) so a notice or a terminal behind it never reads through.
     * With no look store, the sheets' as they are.
     */
    @NonNull
    public static Look drawer(@Nullable TrmxLookStore trmx, @Nullable ElementGlass v1) {
        if (trmx == null) return sheets(null, v1);
        TrmxGlass.Worn worn = TrmxGlass.resolveFloored(trmx);
        return new Look(worn.opacityPercent, worn.blurDp, worn.grainPercent,
            worn.tintAmountPercent, worn.cornersDp, worn.tintHue);
    }

    /** {@link #drawer(TrmxLookStore, ElementGlass)} over the live preferences. */
    @NonNull
    public static Look drawer(@Nullable TermuxAppSharedPreferences preferences) {
        TrmxLookStore trmx = trmxLook(preferences);
        return drawer(trmx, trmx != null ? null : SheetGlass.of(preferences));
    }

    /** {@link #sheets(TrmxLookStore, ElementGlass)} over the live preferences. */
    @NonNull
    public static Look sheets(@Nullable TermuxAppSharedPreferences preferences) {
        TrmxLookStore trmx = trmxLook(preferences);
        // The stored sheet glass is only read when there is no Trmx look store.
        return sheets(trmx, trmx != null ? null : SheetGlass.of(preferences));
    }

    /**
     * What Home's widgets wear: HOME_WIDGETS of the Trmx look (the Look's Opacity with no floor, its
     * Blur and grain, Tint, Corners), else {@code v1} as it is.
     */
    @NonNull
    public static LookGlassSpec widgets(@Nullable TrmxLookStore trmx, @NonNull LookGlassSpec v1) {
        if (trmx == null) return v1;
        TrmxGlass.Worn worn = TrmxGlass.resolve(TrmxSurface.HOME_WIDGETS, trmx);
        return LookGlassSpec.of(v1.wallpaper, worn.blurDp, worn.opacityPercent, worn.grainPercent,
            worn.tintAmountPercent, worn.cornersDp);
    }

    /**
     * {@code base} wearing the Tint colour of Home's widgets: Trmx's hue (Global's, one for every
     * surface) when it names one, else {@code base}. With no look store, {@code base}.
     */
    @NonNull
    public static GlassLook widgetLook(@Nullable TrmxLookStore trmx, @NonNull GlassLook base) {
        if (trmx == null) return base;
        return withHue(base, TrmxGlass.resolve(TrmxSurface.HOME_WIDGETS, trmx).tintHue);
    }

    @NonNull
    private static GlassLook withHue(@NonNull GlassLook base, @Nullable String hue) {
        return hue == null ? base : base.withHue(GlassLook.Hue.of(hue));
    }

    /** A widget card's Corners, dp: Trmx's Corners, else the widget Look's. */
    public static int widgetCornersDp(@Nullable TermuxAppSharedPreferences preferences) {
        TrmxLookStore trmx = trmxLook(preferences);
        return trmx != null ? trmx.cornerRadiusDp() : LookGlassSpec.cornerRadiusDp(preferences);
    }
}
