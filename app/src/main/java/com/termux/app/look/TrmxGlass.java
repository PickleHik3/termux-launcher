package com.termux.app.look;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;


/**
 * The one resolver every Trmx glass takes its numbers from: a {@link Wearer} and the Trmx look in,
 * what it wears out ({@link TrmxLookStore#wear}, ADR 0063). Nothing here reads v1's look grid. A
 * wearer wears its surface's own Opacity and Blur where {@link TrmxSurface#valuesFrom} names a
 * holder (the sheets wear the Dock's, so a solid Dock never opens a blurred drawer), else the
 * Look's. Grain is the worn Blur's stop's (a raised glass grains at its raised Blur), and
 * the Tint colour and amount (Custom's while Custom is worn) are Global's, one for every surface.
 *
 * <p>Every glass stands in one of four tiers (ADR 0031, the developer, 2026-12-17):
 * <ul>
 * <li><b>Content</b>: the tiled windows, a bare window, Display and Linux windows, the Home
 * widgets. They wear the Look as it is ({@link Stand#BESIDE}).</li>
 * <li><b>Base chrome</b>: the top bar, the Dock and everything in it, the fold's pills, the Docked
 * keyboard. They stand beside the content in both dock styles, so they wear the Look as it is
 * too ({@link Stand#BESIDE}); what is under them shows as it does under a window.</li>
 * <li><b>Raised</b>: whatever stands over the content or over other chrome: the Floats, the
 * Floating keyboard, every sheet, menu, popup and card, the palette, the drawer. Raised glass
 * wears at least {@link #RAISED_BLUR_DP} in every Look ({@link Stand#OVER},
 * {@link #raisedBlurDp}), so what is beneath reads as colour, never as text under its own.</li>
 * <li><b>Element on glass</b>: a flat element over text on a glass (the rename chip, the find
 * strip, the A-Z tab) is a fill, not more glass ({@link Worn#elementFillPercent}).</li>
 * </ul>
 *
 * <p>Thicker glass behind text ({@link TrmxLookStore#readableGlass}) moves only Opacity: it lifts
 * the glass that carries text toward its floor ({@link #opacityFloorPercent}: the bar and the
 * keyboard to {@link #READABLE_OPACITY_FLOOR_PERCENT}, the sheets to
 * {@link #SHEETS_OPACITY_FLOOR_PERCENT}) as far as the worn Look lets it
 * ({@link TrmxLookStore#floorShare}, {@link #lift}). Edit mode's own glass wears its floors whole
 * whatever the switch says ({@link Wearer#EDIT_MODE}).
 */
public final class TrmxGlass {

    /** Where a glass stands: beside the content, or over it (the class's tiers). */
    public enum Stand {
        /** The content layer and the base chrome: the Look as it is. */
        BESIDE,
        /** Raised: over the content or over other chrome, at least {@link #RAISED_BLUR_DP}. */
        OVER
    }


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
     * The least Blur a floored sheet wears ({@link Wearer#DRAWER}), dp: Frost's Mist stop, a stop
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
     * {@code blurDp} as a raised surface wears it: at least {@link #RAISED_BLUR_DP} (a Frost stop,
     * so a stop stays a stop), unless the surface is opaque ({@code opacityPercent} 100), which shows
     * nothing beneath and so needs no picture.
     */
    private static int raisedBlurDp(int blurDp, int opacityPercent) {
        return opacityPercent >= 100 ? blurDp : Math.max(blurDp, RAISED_BLUR_DP);
    }

    /**
     * The Blur {@code wearer} wears under {@code look} at {@code opacityPercent}: its surface's own
     * where it holds one, as set; else the Look's, or the Dock's for a sheet, raised over the content
     * ({@link #raisedBlurDp}) where the wearer stands over it. A Dock's Blur is set for glass beside
     * the content, so a sheet wearing it is still raised.
     */
    private static int blurDp(@NonNull Wearer wearer, @NonNull TrmxLookStore look, int opacityPercent) {
        TrmxSurface surface = wearer.surface;
        boolean own = surface.acceptsOwn && look.holdsOwn(surface, TrmxProperty.BLUR);
        int blur = worn(surface, TrmxProperty.BLUR, look);
        return own || wearer.stand == Stand.BESIDE ? blur : raisedBlurDp(blur, opacityPercent);
    }




    /** The number {@code surface} wears: its holder's ({@link TrmxSurface#valuesFrom}), else the Look's. */
    private static int worn(@NonNull TrmxSurface surface, @NonNull TrmxProperty property,
                            @NonNull TrmxLookStore look) {
        TrmxSurface from = surface.valuesFrom();
        return from == null ? look.global(property) : look.value(from, property);
    }

    /** Whether {@code surface} is held to {@link #READABLE_OPACITY_FLOOR_PERCENT}. */
    private static boolean isReadableFirst(@NonNull TrmxSurface surface) {
        return surface == TrmxSurface.CONTROL_BAR || surface == TrmxSurface.SHEETS
            || surface == TrmxSurface.KEYBOARD;
    }



    /** The opacity floor {@code surface} is held to whole, percent; 0 for none. */
    private static int opacityFloorPercent(@NonNull TrmxSurface surface) {
        if (surface == TrmxSurface.SHEETS) return SHEETS_OPACITY_FLOOR_PERCENT;
        return isReadableFirst(surface) ? READABLE_OPACITY_FLOOR_PERCENT : 0;
    }

    /**
     * What one wearer wears now ({@link TrmxLookStore#wear}): the whole answer, the fills that
     * follow from its numbers included, so no caller combines the rule's parts itself.
     */
    public static final class Worn {
        /** Whose answer this is. */
        @NonNull public final Wearer wearer;
        /** The tint's opacity, percent, floored as the wearer is. */
        public final int opacityPercent;
        /** The Blur radius, dp: one of Frost's stops. */
        public final int blurDp;
        /** The grain, percent: the Grain stop's, else the stop of the Blur worn. */
        public final int grainPercent;
        /** The Grain stop set, or {@link TrmxBlurStops#GRAIN_FOLLOWS_BLUR}. */
        public final int grainStop;
        /** The Tint colour's hue name ({@link TrmxLookStore#TINTS}), or null for Auto. */
        @Nullable public final String tintHue;
        /** How much of the accent the glass mixes in, percent. */
        public final int tintAmountPercent;
        /** Global's corner radius, dp. */
        public final int cornersDp;
        /** The material's own rim: always on under Trmx. */
        public final boolean rim;

        Worn(@NonNull Wearer wearer, int opacityPercent, int blurDp, int grainStop,
             @Nullable String tintHue, int tintAmountPercent, int cornersDp, boolean rim) {
            this.wearer = wearer;
            this.opacityPercent = opacityPercent;
            this.blurDp = blurDp;
            this.grainStop = grainStop;
            this.grainPercent = TrmxBlurStops.grainPercent(blurDp, grainStop);
            this.tintHue = tintHue;
            this.tintAmountPercent = tintAmountPercent;
            this.cornersDp = cornersDp;
            this.rim = rim;
        }

        /**
         * The grain this glass wears where it is drawn at {@code blurDp} rather than its own Blur
         * (a frame lifted to a floor): the Grain stop's, else that Blur's stop's.
         */
        public int grainAt(int blurDp) {
            return TrmxBlurStops.grainPercent(blurDp, grainStop);
        }

        /**
         * The fill of a flat element standing on this glass over text (the rename chip, the find
         * strip, the A-Z tab), percent: at least {@link #ELEMENT_FILL_PERCENT}.
         */
        public float elementFillPercent() {
            return TrmxGlass.elementFillPercent(opacityPercent);
        }

        /**
         * This glass's fill where it covers without a picture, percent: its own over the wallpaper
         * frame ({@code framed}), at least {@link #BARE_COVER_OPACITY_PERCENT} with none, so the
         * fill alone hides what is beneath.
         */
        public int coverOpacityPercent(boolean framed) {
            return framed ? opacityPercent : Math.max(BARE_COVER_OPACITY_PERCENT, opacityPercent);
        }

        /**
         * Whether, with no Live picture, this glass covers with its fill: one standing on the
         * stored frame ({@code onFrame}, or a floored wearer) always; one that carries text (the
         * Dock, the keyboard, the sheets) only where no still can ever be made ({@code
         * stillPossible} false: the wallpaper is not sampleable or Android refused its picture), a
         * lasting state. A frame that is only baking never makes a glass cover, so nothing turns
         * solid for a moment and clears again.
         */
        public boolean coversWithoutLive(boolean onFrame, boolean stillPossible) {
            return onFrame || wearer.standsOnFrame()
                || (isReadableFirst(wearer.surface) && !stillPossible);
        }

        /**
         * The fill this glass wears with no Live picture, percent: its own unless it {@code
         * covers}, then {@link #coverOpacityPercent} with {@code pictured} (a stored frame or the
         * scene's under it); a glass that samples nothing on purpose (no Blur, or opaque) keeps
         * its own fill.
         */
        public int fillWithoutLivePercent(boolean covers, boolean pictured) {
            return fillWithoutLivePercent(covers, pictured, opacityPercent);
        }

        /**
         * {@link #fillWithoutLivePercent(boolean, boolean)} for a glass whose fill is {@code
         * fillPercent}, not its worn Opacity: one lifted after the answer (a pane's measured floor,
         * the keyboard's legibility dress).
         */
        public int fillWithoutLivePercent(boolean covers, boolean pictured, int fillPercent) {
            return TrmxGlass.fillWithoutLivePercent(covers, pictured, blurDp, fillPercent);
        }
    }

    /**
     * A flat element's fill on a glass of {@code opacityPercent}, percent: at least {@link
     * #ELEMENT_FILL_PERCENT}. For a glass dressed from its numbers (the popups' own look); every
     * other glass asks its {@link Worn#elementFillPercent}.
     */
    public static float elementFillPercent(float opacityPercent) {
        return Math.max(ELEMENT_FILL_PERCENT, opacityPercent);
    }

    /**
     * The fill, percent, of a glass at {@code blurDp} and {@code fillPercent} with no Live picture:
     * its own unless it {@code covers}, then at least {@link #BARE_COVER_OPACITY_PERCENT} where it
     * has nothing to stand on ({@code pictured} false) and samples what is beneath. For a glass
     * dressed from its numbers rather than a {@link Worn} (the panes, until they join the Glass
     * service by wearer, ADR 0063); every other glass asks its {@link Worn}.
     */
    public static int fillWithoutLivePercent(boolean covers, boolean pictured, int blurDp, int fillPercent) {
        if (!covers) return fillPercent;
        boolean samples = blurDp > 0 && fillPercent < 100;
        return pictured || !samples ? fillPercent : Math.max(BARE_COVER_OPACITY_PERCENT, fillPercent);
    }

    /** What {@code wearer} wears under {@code look} ({@link TrmxLookStore#wear}). */
    @NonNull
    static Worn wear(@NonNull Wearer wearer, @NonNull TrmxLookStore look) {
        switch (wearer.floors) {
            case FLOORED: return floored(wearer, look, look.floorShare());
            case WHOLE: return floored(wearer, look, FULL_FLOOR);
            default: return resolve(wearer, look, look.floorShare());
        }
    }

    /**
     * {@code wearer} under {@code look}, its surface's Opacity floor lifting {@code floorShare}
     * percent of the way.
     */
    @NonNull
    private static Worn resolve(@NonNull Wearer wearer, @NonNull TrmxLookStore look, int floorShare) {
        TrmxSurface surface = wearer.surface;
        int opacity = lift(worn(surface, TrmxProperty.OPACITY, look), opacityFloorPercent(surface), floorShare);
        // Grain is the worn Blur's stop's, as the glass paints it: a raised glass carries the
        // raised Blur's grain even under a Look that wears none, so Prism's sheets, popups and
        // Floats have a little texture (the developer, 2026-12-18).
        int blur = blurDp(wearer, look, opacity);
        String tint = look.tint();
        String hue = TrmxLookStore.tintAmountPercent(tint) == 0 ? null : tint;
        return new Worn(wearer, opacity, blur,
            look.grainSet() ? look.grainStop() : TrmxBlurStops.GRAIN_FOLLOWS_BLUR, hue,
            look.tintAmountPercent(), look.cornerRadiusDp(), true);
    }

    /**
     * A floored sheet (the drawer, edit mode's own glass): the sheets' raised glass with its
     * Opacity lifted toward the sheets' floor and its Blur toward {@link #FLOOR_BLUR_DP}, {@code
     * floorShare} percent of the way: whole under Frosted, Tinted and Custom with Thicker glass on,
     * so widgets, terminals and notices behind never read through; not at all under Clear and
     * Prism, or with the switch off, where it wears the raised Blur over the Look's Opacity; edit
     * mode always whole, so the editor a Look is picked in reads over whatever is behind it (the
     * developer, 2026-12-17). Under Solid it is opaque, a plain sheet with no Blur.
     */
    @NonNull
    private static Worn floored(@NonNull Wearer wearer, @NonNull TrmxLookStore look, int floorShare) {
        Worn w = resolve(wearer, look, floorShare);
        // An opaque sheet hides what is beneath without a picture: no frost to lift (as
        // raisedBlurDp), so no frame or Live slot is held under a fill nothing shows through.
        int lifted = w.opacityPercent >= 100 ? w.blurDp : lift(w.blurDp, FLOOR_BLUR_DP, floorShare);
        int blur = lifted == w.blurDp ? w.blurDp : TrmxBlurStops.snap(lifted);
        int opacity = lift(w.opacityPercent, SHEETS_OPACITY_FLOOR_PERCENT, floorShare);
        if (blur == w.blurDp && opacity == w.opacityPercent) return w;
        return new Worn(wearer, opacity, blur, w.grainStop, w.tintHue, w.tintAmountPercent, w.cornersDp,
            w.rim);
    }
}
