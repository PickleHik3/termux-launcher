package com.termux.app.look;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;


/**
 * The one resolver every Terl glass takes its numbers from (the control bar, the sheets, windows,
 * the bar's palette): the Terl look in, what a surface wears out. Nothing here reads v1's look
 * grid. A surface wears its own Opacity and Blur only where {@link TerlSurface#acceptsOwn}
 * allows it, else the Look's; the sheets' Opacity is floored at {@link #SHEETS_OPACITY_FLOOR_PERCENT} and the bar's and
 * keyboard's at {@link #READABLE_OPACITY_FLOOR_PERCENT};
 * the Home widgets never hold an own value and get no floor. The worn Look owns how far those
 * floors lift it ({@link TerlLookStore#floorShare}, {@link #lift}): Clear and Prism are not lifted,
 * so their transparency reaches every surface. Grain is the Blur stop's, and the Tint colour and
 * amount (Custom's while Custom is worn) are Global's, one for every surface.
 */
public final class TerlGlass {

    /** The floor on a sheet's opacity, percent (ADR 0031 section 2); {@code SheetGlass} reads it from here. */
    public static final int SHEETS_OPACITY_FLOOR_PERCENT = 60;

    /**
     * Readable first: the control bar and the keyboard wear a tint no thinner than this, percent,
     * so their text stays legible on a bright wallpaper, under every Look that wears its floors
     * (Clear and Prism do not, {@link TerlLookStore#floorShare}); the sheets keep their own, higher
     * floor. The Home widgets and the windows wear the Look's number.
     */
    public static final int READABLE_OPACITY_FLOOR_PERCENT = 30;

    /**
     * The least Blur a floored sheet wears ({@link #resolveFloored}), dp: Frost's Mist stop, a stop
     * the wallpaper blur cache already holds, so what is behind it turns soft in every Look.
     */
    public static final int FLOOR_BLUR_DP =
        com.termux.shared.termux.settings.preferences.FrostStops.blurDpFor(
            com.termux.shared.termux.settings.preferences.FrostStops.MIST);

    /**
     * A floored sheet's fill, percent, where it has no wallpaper frame to stand on ({@link
     * #coverOpacityPercent}): near-opaque, so widgets and text beneath never read through it.
     */
    public static final int BARE_COVER_OPACITY_PERCENT = 94;

    /** A {@link TerlLookSource.Look#floorShare} that wears the floors whole. */
    public static final int FULL_FLOOR = 100;

    private TerlGlass() { }

    /** A floor share held to 0..{@link #FULL_FLOOR}. */
    public static int clampShare(int share) {
        return Math.max(0, Math.min(FULL_FLOOR, share));
    }

    /**
     * {@code value} lifted toward {@code floor} by {@code share} percent of the way: the floor
     * whole at {@link #FULL_FLOOR}, {@code value} as it is at 0. A value at or above the floor
     * stays.
     */
    public static int lift(int value, int floor, int share) {
        if (value >= floor) return value;
        return value + Math.round((floor - value) * clampShare(share) / (float) FULL_FLOOR);
    }

    /**
     * Whether a floored sheet ({@link #resolveFloored}) wears the Live picture of what is beneath:
     * never. It stands on the stored blurred wallpaper frame drawn whole, a picture of the wallpaper
     * at that spot, so it still reads as frost over the wallpaper while the widgets, terminals and
     * notices under it vanish (a Live picture leaves holes where the system draws the wallpaper or a
     * surface view stands, and those showed the widgets sharp through the edit cards).
     */
    public static boolean flooredWearsLive() {
        return false;
    }

    /**
     * A floored sheet's fill opacity, percent: the Look's ({@code wornOpacityPercent}, already
     * floored) over the wallpaper frame when it has one ({@code framed}), which hides what is
     * beneath; at least {@link #BARE_COVER_OPACITY_PERCENT} with none (no still to blur, Show
     * wallpaper off, the frame not baked yet), so the fill alone covers.
     */
    public static int coverOpacityPercent(int wornOpacityPercent, boolean framed) {
        return framed ? wornOpacityPercent : Math.max(BARE_COVER_OPACITY_PERCENT, wornOpacityPercent);
    }

    /** Whether {@code surface} is held to {@link #READABLE_OPACITY_FLOOR_PERCENT}. */
    public static boolean isReadableFirst(@NonNull TerlSurface surface) {
        return surface == TerlSurface.CONTROL_BAR || surface == TerlSurface.SHEETS
            || surface == TerlSurface.KEYBOARD;
    }

    /** {@code surface}'s tint opacity from the Look's {@code lookPercent}: the sheets at their floor, the bar and keyboard at the readable floor. */
    public static int readableOpacityPercent(@NonNull TerlSurface surface, int lookPercent) {
        return readableOpacityPercent(surface, lookPercent, FULL_FLOOR);
    }

    /**
     * {@link #readableOpacityPercent(TerlSurface, int)} with the floor lifting {@code floorShare}
     * percent of the way ({@link #lift}), as the worn Look owns it.
     */
    public static int readableOpacityPercent(@NonNull TerlSurface surface, int lookPercent, int floorShare) {
        return lift(lookPercent, opacityFloorPercent(surface), floorShare);
    }

    /** The opacity floor {@code surface} is held to whole, percent; 0 for none. */
    public static int opacityFloorPercent(@NonNull TerlSurface surface) {
        if (surface == TerlSurface.SHEETS) return SHEETS_OPACITY_FLOOR_PERCENT;
        return isReadableFirst(surface) ? READABLE_OPACITY_FLOOR_PERCENT : 0;
    }

    /** What one surface wears now. */
    public static final class Worn {
        /** The tint's opacity, percent (a sheet's already floored). */
        public final int opacityPercent;
        /** The Blur radius, dp: one of Frost's stops. */
        public final int blurDp;
        /** The grain, percent: the Blur stop's. */
        public final int grainPercent;
        /** The Tint colour's hue name ({@link TerlLookStore#TINTS}), or null for Auto. */
        @Nullable public final String tintHue;
        /** How much of the accent the glass mixes in, percent. */
        public final int tintAmountPercent;
        /** Global's corner radius, dp. */
        public final int cornersDp;
        /** The material's own rim: always on under Terl. */
        public final boolean rim;

        Worn(int opacityPercent, int blurDp, int grainPercent, @Nullable String tintHue,
             int tintAmountPercent, int cornersDp, boolean rim) {
            this.opacityPercent = opacityPercent;
            this.blurDp = blurDp;
            this.grainPercent = grainPercent;
            this.tintHue = tintHue;
            this.tintAmountPercent = tintAmountPercent;
            this.cornersDp = cornersDp;
            this.rim = rim;
        }
    }

    /** A sheet's opacity from the Look's: at or above the sheets' floor. */
    public static int sheetOpacityPercent(int lookPercent) {
        return Math.max(SHEETS_OPACITY_FLOOR_PERCENT, lookPercent);
    }

    /** What {@code surface} wears under {@code look}, its floor lifting as far as the Look lets it. */
    @NonNull
    public static Worn resolve(@NonNull TerlSurface surface, @NonNull TerlLookStore look) {
        return resolve(surface, look, look.floorShare());
    }

    @NonNull
    private static Worn resolve(@NonNull TerlSurface surface, @NonNull TerlLookStore look, int floorShare) {
        // Own values only where the surface may hold one; the Look's number otherwise.
        int opacity = surface.acceptsOwn ? look.value(surface, TerlProperty.OPACITY)
            : look.global(TerlProperty.OPACITY);
        int blur = surface.acceptsOwn ? look.value(surface, TerlProperty.BLUR)
            : look.global(TerlProperty.BLUR);
        opacity = readableOpacityPercent(surface, opacity, floorShare);
        String tint = look.tint();
        String hue = TerlLookStore.tintAmountPercent(tint) == 0 ? null : tint;
        return new Worn(opacity, blur, TerlBlurStops.grainPercent(blur), hue,
            look.tintAmountPercent(), look.cornerRadiusDp(), true);
    }

    /**
     * The worn Look's own glass, no floor: what a transient control that wore v1's Global wears
     * under Terl (the Marks title capsule). Global's Opacity and Blur, never a surface's own.
     */
    @NonNull
    public static Worn global(@NonNull TerlLookStore look) {
        int blur = look.global(TerlProperty.BLUR);
        String tint = look.tint();
        String hue = TerlLookStore.tintAmountPercent(tint) == 0 ? null : tint;
        return new Worn(look.global(TerlProperty.OPACITY), blur, TerlBlurStops.grainPercent(blur), hue,
            look.tintAmountPercent(), look.cornerRadiusDp(), true);
    }

    /**
     * What the drawer wears: a sheet that carries text over busy content, so the sheets' glass
     * with its Opacity lifted toward the sheets' floor and its Blur toward {@link #FLOOR_BLUR_DP},
     * as far as the worn Look lets the floors lift it ({@link TerlLookStore#floorShare}): whole
     * under Frosted, Tinted, Solid and Custom, so widgets, terminals and notices behind never read
     * through; not at all under Clear and Prism, whose transparency it wears. Other sheets use
     * {@link #resolve}; windows keep their own glass.
     */
    @NonNull
    public static Worn resolveFloored(@NonNull TerlLookStore look) {
        return floored(look, look.floorShare());
    }

    /**
     * What edit mode's own surfaces wear (its bar and cards, the Add sheet, the Dock editor, the
     * widget picker) and the first-run tip card: {@link #resolveFloored} with the floors whole in
     * every Look, so the editor a Look is picked in reads over whatever is behind it.
     */
    @NonNull
    public static Worn resolveEditFloored(@NonNull TerlLookStore look) {
        return floored(look, FULL_FLOOR);
    }

    @NonNull
    private static Worn floored(@NonNull TerlLookStore look, int floorShare) {
        Worn w = resolve(TerlSurface.SHEETS, look, floorShare);
        int lifted = lift(w.blurDp, FLOOR_BLUR_DP, floorShare);
        int blur = lifted == w.blurDp ? w.blurDp : TerlBlurStops.snap(lifted);
        int opacity = lift(w.opacityPercent, SHEETS_OPACITY_FLOOR_PERCENT, floorShare);
        if (blur == w.blurDp && opacity == w.opacityPercent) return w;
        return new Worn(opacity, blur, TerlBlurStops.grainPercent(blur), w.tintHue,
            w.tintAmountPercent, w.cornersDp, w.rim);
    }
}
