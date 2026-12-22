package com.termux.app.look;

import androidx.annotation.NonNull;

import com.termux.shared.termux.settings.preferences.FrostStops;
import com.termux.shared.termux.settings.preferences.GlassMaterial;

import java.util.ArrayList;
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
     * Prism: clear glass with dramatic light, in the tile Liquid had: the deepest bend and bright
     * edges over no Opacity and no Blur (the developer, 2026-12-13).
     */
    public static final String PRISM = "prism";
    /**
     * Minimal: Solid's plain windows, with less around the terminal. While it is worn a Workspace's
     * Dock is drawn as {@code MinimalDock} says and a lone pane wears neither frame nor title. Not
     * {@link #CLEAR}, whose stored id came first.
     */
    public static final String MINIMAL = "quiet";
    /**
     * Liquid's id, retired 2026-12-09: Clear took its values, so a store still holding it reads
     * as Clear (the first Look, {@link StoredTrmxLookStore#look()}).
     */
    public static final String RETIRED_LIQUID = "liquid";

    /** How far the floors lift Clear and Prism ({@link TrmxLookSource.Look#floorShare}): not at all. */
    static final int CLEAR_FLOOR_SHARE = 0;
    static final int PRISM_FLOOR_SHARE = 0;

    /**
     * Clear's and Prism's numbers as the edit mode's rows read them (the developer, 2026-12-13):
     * Opacity and Tint in percent, Blur and Grain as the stop counted from 1 ("2 of 8"), Depth,
     * Edge brightness and Edge width in percent. Grain follows Blur on a pick, which is the same
     * stop for both.
     */
    static final int CLEAR_OPACITY = 8;
    static final int CLEAR_BLUR_STOP = 1;
    static final int CLEAR_DEPTH = 60;
    static final int CLEAR_SHINE = 60;
    static final int CLEAR_EDGE_WIDTH = 25;
    static final int PRISM_OPACITY = 0;
    static final int PRISM_BLUR_STOP = 0;
    static final int PRISM_DEPTH = 100;
    static final int PRISM_SHINE = 80;
    static final int PRISM_EDGE_WIDTH = 40;

    // Built once: every glass resolves its Look on each frame, and rebuilding these (with their
    // blur curves) on every find was a tenth of the main thread during a swipe.
    private static final List<TrmxLookSource.Look> SHIPPED_LOOKS = Collections.unmodifiableList(Arrays.asList(
        new TrmxLookSource.Look(CLEAR, CLEAR_OPACITY, TrmxBlurStops.blurDpOf(CLEAR_BLUR_STOP),
            GlassMaterial.bendForDepth(CLEAR_DEPTH), CLEAR_SHINE, 0, CLEAR_FLOOR_SHARE, CLEAR_EDGE_WIDTH),
        new TrmxLookSource.Look(FROSTED, 60, FrostStops.blurDpAt(FrostStops.positionOf(FrostStops.MIST)),
            GlassMaterial.REALISTIC_BEND_DP, GlassMaterial.SHINE_DEFAULT, 0),
        new TrmxLookSource.Look(TINTED, 46, FrostStops.blurDpAt(FrostStops.positionOf(FrostStops.TINT)),
            21, GlassMaterial.SHINE_DEFAULT, GlassMaterial.TINT_LOOK_PERCENT),
        // Solid is opaque: a plain window that samples nothing and blurs nothing (2026-12-11).
        new TrmxLookSource.Look(SOLID, 100, 0, 0, 30, 0),
        new TrmxLookSource.Look(PRISM, PRISM_OPACITY, TrmxBlurStops.blurDpOf(PRISM_BLUR_STOP),
            GlassMaterial.bendForDepth(PRISM_DEPTH), PRISM_SHINE, 0, PRISM_FLOOR_SHARE, PRISM_EDGE_WIDTH),
        new TrmxLookSource.Look(MINIMAL, 100, 0, 0, 0, 0)));

    /** Whether {@code lookId} covers the wallpaper, so it needs no picture of it. */
    public static boolean isOpaque(@NonNull String lookId) {
        return SOLID.equals(lookId) || MINIMAL.equals(lookId);
    }

    /**
     * {@code lookIds} as a page lists them: Minimal first. The stored list keeps Clear first, as
     * the Look a gone one reads as and Custom starts from.
     */
    @NonNull
    public static List<String> listed(@NonNull List<String> lookIds) {
        List<String> listed = new ArrayList<>(lookIds);
        if (listed.remove(MINIMAL)) listed.add(0, MINIMAL);
        return listed;
    }

    private static final TrmxLookSource SHIPPED = () -> SHIPPED_LOOKS;

    @NonNull
    public static TrmxLookSource shipped() {
        return SHIPPED;
    }
}
