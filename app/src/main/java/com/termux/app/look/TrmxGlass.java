package com.termux.app.look;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;


/**
 * The one resolver every Trmx glass takes its numbers from (the control bar, the sheets, panes,
 * the bar's palette): the Trmx look in, what a surface wears out. Nothing here reads v1's look
 * grid. A surface wears its own Opacity and Blur only where {@link TrmxSurface#acceptsOwn}
 * allows it, else the Look's; the sheets' Opacity is floored at {@link #SHEETS_OPACITY_FLOOR_PERCENT} and the bar's and
 * keyboard's at {@link #READABLE_OPACITY_FLOOR_PERCENT};
 * the Home widgets never hold an own value and get no floor. The worn Look owns how far those
 * floors lift it ({@link TrmxLookStore#floorShare}, {@link #lift}): Clear and Prism are not lifted,
 * so their transparency reaches every surface. Grain is the Blur stop's, and the Tint colour and
 * amount (Custom's while Custom is worn) are Global's, one for every surface.
 *
 * <p>Two tiers stack: the content layer (the Home widgets and the tiled windows) wears the Look as
 * it is; every raised surface, one that stands over the content layer or over another raised one
 * (the control bar with its pills and peek card, the keyboard, every sheet and menu, the Floats),
 * wears at least {@link #RAISED_BLUR_DP} of Blur ({@link #raisedBlurDp}), so what is beneath it
 * reads as colour and never as text under its own.
 */
public final class TrmxGlass {

    /** The floor on a sheet's opacity, percent (ADR 0031 section 2); {@code SheetGlass} reads it from here. */
    public static final int SHEETS_OPACITY_FLOOR_PERCENT = 60;

    /**
     * Readable first: the control bar and the keyboard wear a tint no thinner than this, percent,
     * so their text stays legible on a bright wallpaper, under every Look that wears its floors
     * (Clear and Prism do not, {@link TrmxLookStore#floorShare}); the sheets keep their own, higher
     * floor. The Home widgets and the windows wear the Look's number.
     */
    public static final int READABLE_OPACITY_FLOOR_PERCENT = 30;

    /**
     * The least Blur a floored sheet wears ({@link #resolveFloored}), dp: Frost's Mist stop, a stop
     * the wallpaper blur cache already holds, so what is behind it turns soft in every Look that
     * lets anything through; an opaque one (Solid) keeps its own Blur, as nothing shows through it.
     */
    public static final int FLOOR_BLUR_DP =
        com.termux.shared.termux.settings.preferences.FrostStops.blurDpFor(
            com.termux.shared.termux.settings.preferences.FrostStops.MIST);

    /**
     * The least Blur a raised surface wears, dp: Frost's Tint stop, the first at which the text of
     * what is beneath (a widget's, a terminal's, the drawer's labels) turns to colour, while a light
     * Look still reads light and Prism's bend still shows. A raised surface wears it from its first
     * frame wherever it stands, so its glass never changes while it opens, grows or moves; a Blur the
     * person set on the surface itself is worn as set.
     */
    public static final int RAISED_BLUR_DP =
        com.termux.shared.termux.settings.preferences.FrostStops.blurDpFor(
            com.termux.shared.termux.settings.preferences.FrostStops.TINT);

    /**
     * The least fill a flat element wears, percent: one with no picture of its own that stands over
     * text (the rename chip over a pane, the scrollback find strip over the transcript). Elements
     * on glass are fills, not more glass, so what is beneath never reads into their text; this is
     * the A-Z tab's floor.
     */
    public static final int ELEMENT_FILL_PERCENT = 85;

    /** A flat element's fill from the surface's {@code opacityPercent}: at least {@link #ELEMENT_FILL_PERCENT}. */
    public static float elementFillPercent(float opacityPercent) {
        return Math.max(ELEMENT_FILL_PERCENT, opacityPercent);
    }

    /**
     * A floored sheet's fill, percent, where it has no wallpaper frame to stand on ({@link
     * #coverOpacityPercent}): near-opaque, so widgets and text beneath never read through it.
     */
    public static final int BARE_COVER_OPACITY_PERCENT = 94;

    /** A {@link TrmxLookSource.Look#floorShare} that wears the floors whole. */
    public static final int FULL_FLOOR = 100;

    private TrmxGlass() { }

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

    /**
     * Whether {@code surface} is raised: it stands over the content layer or over another raised
     * surface. The control bar (the palette grows inside its glass), the keyboard (Docked it joins
     * the bar; Floating it stands over windows) and the sheets are; the windows are raised only as
     * Floats ({@link #resolveFloat}); the Home widgets never.
     */
    public static boolean isRaised(@NonNull TrmxSurface surface) {
        return surface == TrmxSurface.CONTROL_BAR || surface == TrmxSurface.KEYBOARD
            || surface == TrmxSurface.SHEETS;
    }

    /**
     * {@code blurDp} as a raised surface wears it: at least {@link #RAISED_BLUR_DP} (a Frost stop,
     * so a stop stays a stop), unless the surface is opaque ({@code opacityPercent} 100), which shows
     * nothing beneath and so needs no picture.
     */
    public static int raisedBlurDp(int blurDp, int opacityPercent) {
        return opacityPercent >= 100 ? blurDp : Math.max(blurDp, RAISED_BLUR_DP);
    }

    /**
     * The Blur {@code surface} wears under {@code look} at {@code opacityPercent}: its own where it
     * holds one, as set; else the Look's, raised for a raised surface ({@link #raisedBlurDp}) while
     * the glass behind text is thickened ({@link TrmxLookStore#readableGlass}).
     */
    public static int blurDp(@NonNull TrmxSurface surface, @NonNull TrmxLookStore look, int opacityPercent) {
        return blurDp(surface, look, opacityPercent, look.readableGlass());
    }

    private static int blurDp(@NonNull TrmxSurface surface, @NonNull TrmxLookStore look, int opacityPercent,
                              boolean raise) {
        boolean own = surface.acceptsOwn && look.holdsOwn(surface, TrmxProperty.BLUR);
        int blur = surface.acceptsOwn ? look.value(surface, TrmxProperty.BLUR) : look.global(TrmxProperty.BLUR);
        return own || !raise || !isRaised(surface) ? blur : raisedBlurDp(blur, opacityPercent);
    }

    /**
     * Whether {@code surface}, with neither a Live picture nor the stored wallpaper frame to stand
     * on, covers with its fill ({@link #coverOpacityPercent}): a raised surface does, as it stands
     * over other glass and text; Android's own answer when blur is unavailable is a more opaque
     * window. One that samples nothing on purpose (a Blur of 0 held as its own, or opaque) keeps
     * its fill.
     */
    public static boolean coversWithoutPicture(@NonNull TrmxSurface surface) {
        return isRaised(surface);
    }

    /**
     * Whether a glass that holds no Live picture covers with its fill: a floored sheet always (it
     * stands on the stored frame or covers); a raised surface only where no still can ever be made
     * ({@code stillPossible} false: the wallpaper is not sampleable, or Android refused its picture),
     * a lasting state. A frame that is only baking never makes a glass cover, so nothing turns
     * solid for a moment and clears again.
     */
    public static boolean coversWithoutLive(@NonNull TrmxSurface surface, boolean floored, boolean stillPossible) {
        return floored || (coversWithoutPicture(surface) && !stillPossible);
    }

    /**
     * The fill a glass with no Live picture wears, percent: its own {@code opacityPercent} unless
     * it {@code covers}, then {@link #coverOpacityPercent} with {@code pictured} (a stored frame or
     * the scene's under it); a glass that samples nothing on purpose (no Blur, or opaque) keeps its
     * own fill.
     */
    public static int fillWithoutLivePercent(boolean covers, boolean pictured, int blurDp, int opacityPercent) {
        if (!covers) return opacityPercent;
        boolean samples = blurDp > 0 && opacityPercent < 100;
        return coverOpacityPercent(opacityPercent, pictured || !samples);
    }

    /** Whether {@code surface} is held to {@link #READABLE_OPACITY_FLOOR_PERCENT}. */
    public static boolean isReadableFirst(@NonNull TrmxSurface surface) {
        return surface == TrmxSurface.CONTROL_BAR || surface == TrmxSurface.SHEETS
            || surface == TrmxSurface.KEYBOARD;
    }

    /** {@code surface}'s tint opacity from the Look's {@code lookPercent}: the sheets at their floor, the bar and keyboard at the readable floor. */
    public static int readableOpacityPercent(@NonNull TrmxSurface surface, int lookPercent) {
        return readableOpacityPercent(surface, lookPercent, FULL_FLOOR);
    }

    /**
     * {@link #readableOpacityPercent(TrmxSurface, int)} with the floor lifting {@code floorShare}
     * percent of the way ({@link #lift}), as the worn Look owns it.
     */
    public static int readableOpacityPercent(@NonNull TrmxSurface surface, int lookPercent, int floorShare) {
        return lift(lookPercent, opacityFloorPercent(surface), floorShare);
    }

    /** The opacity floor {@code surface} is held to whole, percent; 0 for none. */
    public static int opacityFloorPercent(@NonNull TrmxSurface surface) {
        if (surface == TrmxSurface.SHEETS) return SHEETS_OPACITY_FLOOR_PERCENT;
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
        /** The Tint colour's hue name ({@link TrmxLookStore#TINTS}), or null for Auto. */
        @Nullable public final String tintHue;
        /** How much of the accent the glass mixes in, percent. */
        public final int tintAmountPercent;
        /** Global's corner radius, dp. */
        public final int cornersDp;
        /** The material's own rim: always on under Trmx. */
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
    public static Worn resolve(@NonNull TrmxSurface surface, @NonNull TrmxLookStore look) {
        return resolve(surface, look, look.floorShare(), look.readableGlass());
    }

    /**
     * {@code surface} under {@code look} with the floors lifting {@code floorShare} percent of the
     * way and, with {@code raise}, a raised surface's least Blur.
     */
    @NonNull
    private static Worn resolve(@NonNull TrmxSurface surface, @NonNull TrmxLookStore look, int floorShare,
                                boolean raise) {
        // Own values only where the surface may hold one; the Look's number otherwise.
        int opacity = surface.acceptsOwn ? look.value(surface, TrmxProperty.OPACITY)
            : look.global(TrmxProperty.OPACITY);
        int lookBlur = surface.acceptsOwn ? look.value(surface, TrmxProperty.BLUR)
            : look.global(TrmxProperty.BLUR);
        opacity = readableOpacityPercent(surface, opacity, floorShare);
        // Grain stays the Look's Blur stop's: a raised Blur clears what is beneath, it does not
        // roughen a Look that wears none (Prism).
        int blur = blurDp(surface, look, opacity, raise);
        String tint = look.tint();
        String hue = TrmxLookStore.tintAmountPercent(tint) == 0 ? null : tint;
        return new Worn(opacity, blur, TrmxBlurStops.grainPercent(lookBlur), hue,
            look.tintAmountPercent(), look.cornerRadiusDp(), true);
    }

    /**
     * What a Float wears (a Workspace's or Home's): the panes' glass raised ({@link
     * #raisedBlurDp}), as it stands over the tiles, the widgets and other Floats; the panes' own
     * Blur, where they hold one, as set. A tiled window wears {@code resolve(WINDOWS, look)}.
     */
    @NonNull
    public static Worn resolveFloat(@NonNull TrmxLookStore look) {
        Worn w = resolve(TrmxSurface.WINDOWS, look);
        if (!look.readableGlass() || look.holdsOwn(TrmxSurface.WINDOWS, TrmxProperty.BLUR)) return w;
        int blur = raisedBlurDp(w.blurDp, w.opacityPercent);
        if (blur == w.blurDp) return w;
        return new Worn(w.opacityPercent, blur, w.grainPercent, w.tintHue, w.tintAmountPercent,
            w.cornersDp, w.rim);
    }

    /** The Blur a Float wears, dp ({@link #resolveFloat}). */
    public static int floatBlurDp(@NonNull TrmxLookStore look) {
        return resolveFloat(look).blurDp;
    }

    /**
     * The worn Look's own glass, no floor: what a transient control that wore v1's Global wears
     * under Trmx (the Marks title capsule). Global's Opacity and Blur, never a surface's own.
     */
    @NonNull
    public static Worn global(@NonNull TrmxLookStore look) {
        int blur = look.global(TrmxProperty.BLUR);
        String tint = look.tint();
        String hue = TrmxLookStore.tintAmountPercent(tint) == 0 ? null : tint;
        return new Worn(look.global(TrmxProperty.OPACITY), blur, TrmxBlurStops.grainPercent(blur), hue,
            look.tintAmountPercent(), look.cornerRadiusDp(), true);
    }

    /**
     * What the drawer wears: a sheet that carries text over busy content, so the sheets' glass
     * with its Opacity lifted toward the sheets' floor and its Blur toward {@link #FLOOR_BLUR_DP},
     * as far as the worn Look lets the floors lift it ({@link TrmxLookStore#floorShare}): whole
     * under Frosted, Tinted and Custom, so widgets, terminals and notices behind never read
     * through; not at all under Clear and Prism, whose transparency it wears. Under Solid it is
     * opaque, a plain sheet with no Blur. Other sheets use {@link #resolve}; windows keep their own
     * glass.
     */
    @NonNull
    public static Worn resolveFloored(@NonNull TrmxLookStore look) {
        return floored(look, look.floorShare());
    }

    /**
     * The glass under words that must read over anything, in every Look: {@link #resolveFloored}
     * with the floors whole, so its Opacity is at least the sheets' floor and its Blur at least
     * {@link #FLOOR_BLUR_DP} even where the Look wears none (Clear, Prism). Edit mode's own
     * surfaces wear it (its bar and cards, the Add sheet, the Dock editor, the widget picker, so
     * the editor a Look is picked in reads over whatever is behind it), and so do the first-run tip
     * card, the command palette and the Trmx key's hint card, which stand over terminals,
     * widgets and a busy wallpaper.
     */
    @NonNull
    public static Worn resolveLegible(@NonNull TrmxLookStore look) {
        return floored(look, FULL_FLOOR);
    }

    @NonNull
    private static Worn floored(@NonNull TrmxLookStore look, int floorShare) {
        // The edit mode's own glass (floorShare whole) reads over anything, switch or none.
        Worn w = resolve(TrmxSurface.SHEETS, look, floorShare, floorShare > 0 || look.readableGlass());
        // An opaque sheet hides what is beneath without a picture: no frost to lift (as
        // raisedBlurDp), so no frame or Live slot is held under a fill nothing shows through.
        int lifted = w.opacityPercent >= 100 ? w.blurDp : lift(w.blurDp, FLOOR_BLUR_DP, floorShare);
        int blur = lifted == w.blurDp ? w.blurDp : TrmxBlurStops.snap(lifted);
        int opacity = lift(w.opacityPercent, SHEETS_OPACITY_FLOOR_PERCENT, floorShare);
        if (blur == w.blurDp && opacity == w.opacityPercent) return w;
        int grain = blur == w.blurDp ? w.grainPercent : TrmxBlurStops.grainPercent(blur);
        return new Worn(opacity, blur, grain, w.tintHue,
            w.tintAmountPercent, w.cornersDp, w.rim);
    }
}
