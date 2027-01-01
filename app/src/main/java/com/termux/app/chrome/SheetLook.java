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
import com.termux.app.look.Wearer;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.Collections;

/**
 * The glass the drawer and the held app's menu (the sheets) and Home's widgets wear. Each is built
 * from its wearer's answer ({@link TrmxLookStore#wear}) over the Trmx look, so a Look, Custom, the Tint and Corners move
 * them as they move the bar.
 *
 * <p>The Trmx look is a view over the main preferences ({@link #trmxLook}), so every read is
 * live and a preview draft is honoured; the pure functions below take it as an argument. With no
 * preferences the shipped Looks stand in, so there is always a look to wear.</p>
 */
public final class SheetLook {

    private SheetLook() { }

    /**
     * {@code base} as {@code worn} dresses it: the Tint colour's hue (Auto keeps {@code base}'s) at
     * the Tint amount.
     */
    @NonNull
    public static GlassLook glassLook(@NonNull TrmxGlass.Worn worn, @NonNull GlassLook base) {
        return withHue(base, worn.tintHue).withAmountPercent(worn.tintAmountPercent);
    }

    /** {@code ink} with {@code worn}'s Tint colour mixed in at its Tint amount. */
    public static int tinted(@NonNull TrmxGlass.Worn worn, @NonNull Context context,
                             @NonNull GlassLook base, int ink, int accent) {
        return GlassSurfaceFactory.withAccent(glassLook(worn, base), context, accent).tintBase(ink);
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

    /** A sheet's glass: what the sheet wearer wears. */
    @NonNull
    public static TrmxGlass.Worn sheets(@NonNull TrmxLookStore trmx) {
        return trmx.wear(Wearer.SHEET);
    }

    /**
     * The drawer's glass: {@link #sheets(TrmxLookStore)}, floored ({@link Wearer#DRAWER}) so a
     * notice or a terminal behind it never reads through.
     */
    @NonNull
    public static TrmxGlass.Worn drawer(@NonNull TrmxLookStore trmx) {
        return trmx.wear(Wearer.DRAWER);
    }

    /** {@link #drawer(TrmxLookStore)} over the live preferences. */
    @NonNull
    public static TrmxGlass.Worn drawer(@Nullable TermuxAppSharedPreferences preferences) {
        return drawer(trmxLook(preferences));
    }

    /** {@link #sheets(TrmxLookStore)} over the live preferences. */
    @NonNull
    public static TrmxGlass.Worn sheets(@Nullable TermuxAppSharedPreferences preferences) {
        return sheets(trmxLook(preferences));
    }

    /**
     * What Home's widgets wear: HOME_WIDGETS of the Trmx look (the Look's Opacity with no floor, its
     * Blur and grain, Tint, Corners), over the system wallpaper when {@code wallpaper}.
     */
    @NonNull
    public static LookGlassSpec widgets(@NonNull TrmxLookStore trmx, boolean wallpaper) {
        return spec(trmx, Wearer.HOME_WIDGET, wallpaper);
    }

    /** What {@code wearer} wears, over the system wallpaper when {@code wallpaper}. */
    @NonNull
    static LookGlassSpec spec(@NonNull TrmxLookStore trmx, @NonNull Wearer wearer, boolean wallpaper) {
        TrmxGlass.Worn worn = trmx.wear(wearer);
        return LookGlassSpec.of(wallpaper, worn.blurDp, worn.opacityPercent, worn.grainPercent,
            worn.tintAmountPercent, worn.cornersDp);
    }

    /**
     * {@code base} wearing the Tint colour of Home's widgets: Trmx's hue (Global's, one for every
     * surface) when it names one, else {@code base}.
     */
    @NonNull
    public static GlassLook widgetLook(@NonNull TrmxLookStore trmx, @NonNull GlassLook base) {
        return withHue(base, trmx.wear(Wearer.HOME_WIDGET).tintHue);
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
