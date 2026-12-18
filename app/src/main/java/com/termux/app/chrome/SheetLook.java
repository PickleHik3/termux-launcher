package com.termux.app.chrome;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.look.MemoryLookStore;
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
 * them as they move the bar.
 *
 * <p>The Trmx look is a view over the main preferences ({@link #trmxLook}), so every read is
 * live and a preview draft is honoured; the pure functions below take it as an argument. With no
 * preferences the shipped Looks stand in, so there is always a look to wear.</p>
 */
public final class SheetLook {

    private SheetLook() { }

    /** What a sheet (the drawer, a menu) wears. */
    public static final class Look {
        public final int opacityPercent;
        public final int blurDp;
        public final int grainPercent;
        public final int tintPercent;
        /** Trmx's Corners, dp. */
        public final int cornersDp;
        /** Trmx's Tint colour hue name, or null for Auto (the base look's hue stands). */
        @Nullable public final String tintHue;

        Look(int opacityPercent, int blurDp, int grainPercent, int tintPercent,
             int cornersDp, @Nullable String tintHue) {
            this.opacityPercent = opacityPercent;
            this.blurDp = blurDp;
            this.grainPercent = grainPercent;
            this.tintPercent = tintPercent;
            this.cornersDp = cornersDp;
            this.tintHue = tintHue;
        }

        /** {@code base} as this look wears it: the Tint colour's hue (Auto keeps {@code base}'s) at Trmx's Tint amount. */
        @NonNull
        public GlassLook glassLook(@NonNull GlassLook base) {
            return withHue(base, tintHue).withAmountPercent(tintPercent);
        }

        /** {@code ink} with the Tint colour mixed in at the Tint amount. */
        public int tinted(@NonNull Context context, @NonNull GlassLook base, int ink, int accent) {
            return GlassSurfaceFactory.withAccent(glassLook(base), context, accent).tintBase(ink);
        }

        /** The tint's opacity, 0..1. */
        public float tintAlpha() {
            return opacityPercent / 100f;
        }
    }

    @Nullable private static SharedPreferences sCachedFor;
    @Nullable private static TrmxLookStore sCached;

    /**
     * The Trmx look over {@code preferences}. One store is kept per preferences file, so a
     * per-open or per-pass ask builds nothing. With no preferences, a store of the shipped Looks
     * that nothing persists.
     */
    @NonNull
    public static synchronized TrmxLookStore trmxLook(@Nullable TermuxAppSharedPreferences preferences) {
        SharedPreferences backing = preferences == null ? null : preferences.getSharedPreferences();
        if (backing == null) return new StoredTrmxLookStore(new MemoryLookStore());
        if (sCached == null || sCachedFor != backing) {
            sCached = new StoredTrmxLookStore(new PrefsLookStore(backing),
                Collections.singletonList(TrmxLooks.shipped()),
                StoredTrmxLookStore.physicalOver(preferences));
            sCachedFor = backing;
        }
        return sCached;
    }

    /** A sheet's glass: SHEETS of the Trmx look. */
    @NonNull
    public static Look sheets(@NonNull TrmxLookStore trmx) {
        return of(TrmxGlass.resolve(TrmxSurface.SHEETS, trmx));
    }

    /**
     * The drawer's glass: {@link #sheets(TrmxLookStore)}, floored ({@link TrmxGlass#resolveFloored})
     * so a notice or a terminal behind it never reads through.
     */
    @NonNull
    public static Look drawer(@NonNull TrmxLookStore trmx) {
        return of(TrmxGlass.resolveFloored(trmx));
    }

    @NonNull
    private static Look of(@NonNull TrmxGlass.Worn worn) {
        return new Look(worn.opacityPercent, worn.blurDp, worn.grainPercent,
            worn.tintAmountPercent, worn.cornersDp, worn.tintHue);
    }

    /** {@link #drawer(TrmxLookStore)} over the live preferences. */
    @NonNull
    public static Look drawer(@Nullable TermuxAppSharedPreferences preferences) {
        return drawer(trmxLook(preferences));
    }

    /** {@link #sheets(TrmxLookStore)} over the live preferences. */
    @NonNull
    public static Look sheets(@Nullable TermuxAppSharedPreferences preferences) {
        return sheets(trmxLook(preferences));
    }

    /**
     * What Home's widgets wear: HOME_WIDGETS of the Trmx look (the Look's Opacity with no floor, its
     * Blur and grain, Tint, Corners); {@code read} gives only whether the wallpaper is sampled.
     */
    @NonNull
    public static LookGlassSpec widgets(@NonNull TrmxLookStore trmx, @NonNull LookGlassSpec read) {
        TrmxGlass.Worn worn = TrmxGlass.resolve(TrmxSurface.HOME_WIDGETS, trmx);
        return LookGlassSpec.of(read.wallpaper, worn.blurDp, worn.opacityPercent, worn.grainPercent,
            worn.tintAmountPercent, worn.cornersDp);
    }

    /**
     * {@code base} wearing the Tint colour of Home's widgets: Trmx's hue (Global's, one for every
     * surface) when it names one, else {@code base}.
     */
    @NonNull
    public static GlassLook widgetLook(@NonNull TrmxLookStore trmx, @NonNull GlassLook base) {
        return withHue(base, TrmxGlass.resolve(TrmxSurface.HOME_WIDGETS, trmx).tintHue);
    }

    @NonNull
    private static GlassLook withHue(@NonNull GlassLook base, @Nullable String hue) {
        return hue == null ? base : base.withHue(GlassLook.Hue.of(hue));
    }

    /** A widget card's Corners, dp: Trmx's Corners. */
    public static int widgetCornersDp(@Nullable TermuxAppSharedPreferences preferences) {
        return trmxLook(preferences).cornerRadiusDp();
    }
}
