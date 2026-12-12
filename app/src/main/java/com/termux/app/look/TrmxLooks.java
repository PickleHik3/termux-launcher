package com.termux.app.look;

import androidx.annotation.NonNull;

import com.termux.shared.termux.settings.preferences.FrostStops;
import com.termux.shared.termux.settings.preferences.GlassMaterial;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The shipped Looks as Trmx wears them (ADR 0033's presets): Opacity and Blur, and the slab's
 * thickness, Edge brightness and tint mix. Frosted, Tinted and Solid are v1's presets number for
 * number ({@code SurfacePresets}; a test holds them together); Clear and Prism are Trmx's own
 * since 2026-12-09 (Clear wears what Liquid wore, Prism stands in Liquid's tile). Clear and Prism
 * own their floor (2026-12-11): the legibility floors leave them as they are on every surface, so
 * the bar, keyboard, sheets and windows wear their transparency as the Home widgets do; Frosted,
 * Tinted and Solid wear the floors whole. The floors apply only while Thicker glass behind text is
 * on ({@link TrmxLookStore#readableGlass}, off by default since 2026-12-12): off, every Look wears
 * the same numbers on every surface.
 */
public final class TrmxLooks {

    private TrmxLooks() { }

    public static final String CLEAR = "minimal";
    public static final String FROSTED = "frost";
    public static final String TINTED = "stock";
    public static final String SOLID = "solid";
    /**
     * Prism: clear glass with very dramatic light, in the tile Liquid had: the deepest bend and full
     * shine, over a little Opacity and the least Blur, so what stands on it (a window's text) reads
     * on glass rather than on the wallpaper behind it (the developer, 2026-12-11).
     */
    public static final String PRISM = "prism";
    /**
     * Liquid's id, retired 2026-12-09: Clear took its values, so a store still holding it reads
     * as Clear (the first Look, {@link StoredTrmxLookStore#look()}).
     */
    public static final String RETIRED_LIQUID = "liquid";

    /** How far the floors lift Clear and Prism ({@link TrmxLookSource.Look#floorShare}): not at all. */
    static final int CLEAR_FLOOR_SHARE = 0;
    static final int PRISM_FLOOR_SHARE = 0;

    /** Prism's Opacity: a little, so the glass is a surface without losing its clearness. */
    static final int PRISM_OPACITY = 10;

    private static final TrmxLookSource SHIPPED = () -> Collections.unmodifiableList(Arrays.asList(
        new TrmxLookSource.Look(CLEAR, 8, FrostStops.blurDpAt(FrostStops.positionOf(FrostStops.CLEAR)),
            GlassMaterial.bendForDepth(90), 85, 0, CLEAR_FLOOR_SHARE),
        new TrmxLookSource.Look(FROSTED, 60, FrostStops.blurDpAt(FrostStops.positionOf(FrostStops.MIST)),
            GlassMaterial.REALISTIC_BEND_DP, GlassMaterial.SHINE_DEFAULT, 0),
        new TrmxLookSource.Look(TINTED, 46, FrostStops.blurDpAt(FrostStops.positionOf(FrostStops.TINT)),
            21, GlassMaterial.SHINE_DEFAULT, GlassMaterial.TINT_LOOK_PERCENT),
        // Solid is opaque: a plain window that samples nothing and blurs nothing (2026-12-11).
        new TrmxLookSource.Look(SOLID, 100, 0, 0, 30, 0),
        new TrmxLookSource.Look(PRISM, PRISM_OPACITY, FrostStops.blurDpAt(FrostStops.positionOf(FrostStops.PRISM)),
            GlassMaterial.bendForDepth(100), 100, 0, PRISM_FLOOR_SHARE)));

    @NonNull
    public static TrmxLookSource shipped() {
        return SHIPPED;
    }
}
