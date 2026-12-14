package com.termux.app.chrome;

import android.graphics.Color;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.theme.SchemeTone;

/**
 * Legibility arithmetic for chrome that draws on glass rather than on a card.
 *
 * <p>The launcher's chrome bands — the status strip, the window bar, the A&ndash;Z scrub rail, the
 * dock — are translucent panes over the wallpaper. Their foreground colours come from the Material
 * role palette, which is authored against an opaque surface: {@code termux_primary} is
 * {@code #345CA8} in {@code values/colors.xml} and {@code #B8C7FF} in {@code values-night}. Those
 * are on-white and on-black inks respectively, and a role colour is only ever checked against the
 * role surface it was authored for.</p>
 *
 * <p>That holds in dark mode by accident: Android dims the wallpaper for a dark theme, so the glass
 * lands near {@code #1B1A17} and a pale ink clears 4.5:1 comfortably. Nothing lightens the
 * wallpaper for a light theme, so in light mode the same glass measured 10.5% relative luminance on
 * the reporting device ({@code #6A5755} behind the status bar, {@code #657271} behind the A&ndash;Z
 * strip) while the ink stayed the dark-on-white {@code #345CA8} — 6.5:1 on a white card, 1.02:1
 * there. Measured on device: CPU label 1.03, RAM 1.10, weather ~1.0, separator dots 1.01, session
 * chip 1.75, window chip ~1.0, A&ndash;Z letter 1.21. Every one of those is under the 4.5:1 floor.</p>
 *
 * <p>This class is the arithmetic half of the fix the user chose: <em>measure the backdrop and
 * adapt, veil only as far as needed</em>. Given what a band is actually drawn over, it answers how
 * much veil that band needs for the mode's own preferred ink to clear a target ratio, and what the
 * ink should become when even a capped veil is not enough. A dark wallpaper in light mode veils
 * barely at all; a bright one veils more; the answer follows the wallpaper instead of being frozen
 * into a resource. The sampling and caching half is {@link GlassBackdropCache}.</p>
 *
 * <p>Pure, static and context free, so all of it unit tests on the JVM. Tone moves go through
 * {@link SchemeTone#contrastTone} — HCT, keeping hue and chroma — never ad-hoc HSV maths.</p>
 */
public final class OnGlass {

    private OnGlass() {}

    /**
     * Contrast a label, a value or any run of body-sized text has to clear: WCAG AA for normal
     * text. The status widgets' CPU/RAM labels, the session chip's label and the window chip's
     * title are all this tier.
     *
     * <p>These three are the tiers at the Default legibility level. {@link LegibilityLevel} scales
     * every one of them by the user's one legibility control before a band is resolved; nothing
     * here reads it, so the arithmetic stays pure.</p>
     */
    public static final double TARGET_BODY_TEXT = 4.5d;

    /**
     * Contrast large text and icons have to clear: WCAG AA for large text (18.66px bold / 24px
     * regular and up) and AA non-text for meaningful graphics. The A&ndash;Z letters and the
     * status glyphs are this tier.
     */
    public static final double TARGET_LARGE_TEXT = 3.0d;

    /**
     * Contrast pure decoration has to clear. Deliberately its own tier and deliberately below
     * {@link #TARGET_LARGE_TEXT}: the 6&nbsp;px separator dots between status widgets carry no
     * information — remove them and nothing is lost but rhythm — so WCAG does not govern them and
     * the user did not ask for them to be promoted to the graphics floor. 2.0 roughly doubles the
     * luminance distance from the surface, which is where a 6&nbsp;px dot stops being invisible at
     * arm's length (it measured 1.01 on the reporting device), while staying under 3.0 so a
     * separator never out-shouts the label it separates.
     */
    public static final double TARGET_DECORATION = 2.0d;

    /**
     * The most veil any band may lay over the wallpaper, as a fraction of full opacity.
     *
     * <p>A cap is needed because the veil is otherwise unbounded: a wallpaper whose luminance sits
     * exactly where the mode's preferred ink sits can demand an alpha of 1.0, which would replace
     * the glass with an opaque bar and delete the wallpaper the user chose. 0.55 was picked
     * against the reporting device's own worst band ({@code #6A5755}, 10.5% luminance, light mode,
     * {@code #345CA8} ink): at that alpha the band still shows roughly 45% of the wallpaper, so it
     * reads as glass and not as a slab, and the veiled surface is light enough that
     * {@link SchemeTone#contrastTone} can still find a 4.5:1 ink by darkening the blue a few tones.
     * Above the cap the answer is "the wallpaper wins, move the ink instead", which is what
     * {@link #resolve} does.</p>
     */
    public static final float MAX_VEIL_ALPHA = 0.55f;

    /** {@link #MAX_VEIL_ALPHA} as an 8-bit alpha channel, the resolution the search works in. */
    public static final int MAX_VEIL_ALPHA_255 = Math.round(MAX_VEIL_ALPHA * 255f);

    /**
     * What one band needs in order to be legible over what it is actually drawn on.
     *
     * <p>Immutable and cheap to hold; {@link GlassBackdropCache} memoises one of these per band so
     * the search behind it runs on a wallpaper, palette or mode change rather than per frame.</p>
     */
    public static final class Resolution {

        /**
         * The veil the band needs under its content: the veil colour the caller supplied, at the
         * smallest alpha that does the job, or {@link Color#TRANSPARENT} when the backdrop needed
         * no help at all.
         *
         * <p>Not a rectangle of its own, and not a white wash. It is a colour and an alpha, so the
         * place to spend it is the base layer a glass surface already draws:
         * {@code DockGlassRendering.createGlassSurface} fills the band with {@code baseColor} at
         * {@code 255 x opacity}, and raising that to {@code max(userAlpha, Color.alpha(veil))} —
         * with the band's own {@code baseColor} passed to {@link #resolve} as the veil colour — is
         * this veil, drawn by the layer that is already there. In light mode that base is
         * {@code termux_surface_panel_high} (#E1E7F2), not white, so the "a near-white sheen reads
         * as frosted plastic" constraint in {@code DockGlassRendering.lightModelColorAt} holds.</p>
         *
         * <p>The tonal light model over that base — accent sheen, clear middle, black foot — keeps
         * working, with one rule: a contrast ratio is a per-pixel promise, so wherever ink sits the
         * band must not fall below this alpha. A gradient may shape the band above the floor, never
         * under it. The cleanest way to keep the foot honest is to measure with it: pass
         * {@code lightModelColorAt(pos, ...)} at the ink's own vertical position as the
         * {@code glassTint} in {@link OnGlass#backdrop}, and the foot becomes part of what was
         * measured instead of something that quietly undoes it.</p>
         */
        @ColorInt public final int veil;

        /** The opaque colour the band's content is effectively drawn on: {@link #veil} over the backdrop. */
        @ColorInt public final int surface;

        /** The colour to draw the content in: the preferred ink, or a tone of it that clears the target. */
        @ColorInt public final int ink;

        /** The contrast {@link #ink} actually achieves against {@link #surface}. */
        public final double ratio;

        /** The target that was asked for; {@link #ratio} is {@code >=} it unless {@link #shortfall} is true. */
        public final double target;

        /**
         * True when the veil ran into {@link #MAX_VEIL_ALPHA} and the ink had to move to make up
         * the difference. Not a failure — it is the intended behaviour over a hostile wallpaper —
         * but a caller that wants to, say, drop a decoration entirely can read it.
         */
        public final boolean veilCapped;

        /**
         * True when the alternate ink won — the band is drawn in the other mode's colour because
         * the backdrop under it belongs to the other mode. A caller that tints an icon alongside
         * its label reads this so the two flip together.
         */
        public final boolean inkFlipped;

        /** True when even a capped veil and a re-toned ink could not reach {@link #target}. */
        public final boolean shortfall;

        Resolution(@ColorInt int veil, @ColorInt int surface, @ColorInt int ink,
                   double ratio, double target, boolean veilCapped, boolean inkFlipped,
                   boolean shortfall) {
            this.veil = veil;
            this.surface = surface;
            this.ink = ink;
            this.ratio = ratio;
            this.target = target;
            this.veilCapped = veilCapped;
            this.inkFlipped = inkFlipped;
            this.shortfall = shortfall;
        }

        /** The veil's alpha as a 0..1 fraction; 0 when no veil is needed. */
        public float veilAlpha() {
            return Color.alpha(veil) / 255f;
        }

        /** True when the band needs no veil at all — the common case over a dark wallpaper. */
        public boolean isBare() {
            return Color.alpha(veil) == 0;
        }

        @NonNull
        @Override
        public String toString() {
            return "Resolution{veil=#" + hex(veil) + ", surface=#" + hex(surface)
                + ", ink=#" + hex(ink) + ", ratio=" + String.format("%.2f", ratio)
                + "/" + target + (veilCapped ? ", capped" : "") + (inkFlipped ? ", flipped" : "")
                + (shortfall ? ", SHORTFALL" : "") + "}";
        }

        private static String hex(@ColorInt int color) {
            return String.format("%08X", color);
        }
    }

    // ---------------------------------------------------------------- backdrop

    /**
     * Source-over composite of {@code over} onto {@code under}, both straight (non-premultiplied)
     * ARGB. A fully transparent {@code over} returns {@code under} untouched.
     */
    @ColorInt
    public static int composite(@ColorInt int over, @ColorInt int under) {
        float sa = Color.alpha(over) / 255f;
        if (sa <= 0f) return under;
        if (sa >= 1f) return over;
        float da = Color.alpha(under) / 255f;
        float outA = sa + da * (1f - sa);
        if (outA <= 0f) return Color.TRANSPARENT;
        int red = channel(Color.red(over), sa, Color.red(under), da, outA);
        int green = channel(Color.green(over), sa, Color.green(under), da, outA);
        int blue = channel(Color.blue(over), sa, Color.blue(under), da, outA);
        return Color.argb(Math.round(outA * 255f), red, green, blue);
    }

    private static int channel(int sc, float sa, int dc, float da, float outA) {
        float value = (sc * sa + dc * da * (1f - sa)) / outA;
        return Math.max(0, Math.min(255, Math.round(value)));
    }

    /** {@code color} forced opaque; the backdrop model only ever deals in opaque results. */
    @ColorInt
    public static int opaque(@ColorInt int color) {
        return Color.rgb(Color.red(color), Color.green(color), Color.blue(color));
    }

    /**
     * The effective, opaque colour a band's content is drawn on, before any veil: the wallpaper as
     * sampled, then the launcher's own wallpaper dim, then whatever glass tint the band already
     * carries.
     *
     * <p>That is the real paint order — the root view carries the dim (black at the user's slider
     * percentage, see {@code TermuxActivity#resolveWallpaperBackdropDimColor}) and each glass
     * surface lays its tint on top of the blurred wallpaper. The dim can only darken and its
     * meaning is not changed here; it is an input, not something to adjust.</p>
     *
     * @param wallpaperSample an opaque sample of the wallpaper (or its frost crop) under the band
     * @param dim the launcher's wallpaper dim, black at the slider's alpha; may be transparent
     * @param glassTint the band's own glass tint, alpha included; may be transparent
     */
    @ColorInt
    public static int backdrop(@ColorInt int wallpaperSample, @ColorInt int dim, @ColorInt int glassTint) {
        return opaque(composite(glassTint, composite(dim, opaque(wallpaperSample))));
    }

    // ---------------------------------------------------------------- ink

    /** WCAG contrast ratio between an ink and a surface; a delegate so callers stay in this class. */
    public static double ratio(@ColorInt int ink, @ColorInt int surface) {
        return SchemeTone.contrastRatio(ink, surface);
    }

    /**
     * {@code seed} moved along its own HCT tone axis until it clears {@code target} against
     * {@code surface}, or returned unchanged when it already does. Hue and chroma survive, so a
     * branded blue stays a blue.
     */
    @ColorInt
    public static int inkOn(@ColorInt int surface, @ColorInt int seed, double target) {
        return SchemeTone.contrastTone(seed, surface, target);
    }

    /** What {@link #tonedToward} answers when no tone of that hue works on that side of the band. */
    public static final int NO_TONE = Color.TRANSPARENT;

    /**
     * {@code seed}'s hue and chroma at the first tone <em>on one side</em> of {@code surface} that
     * clears {@code target} — or {@link #NO_TONE} when no tone on that side does.
     *
     * <p>The directed half of {@link #inkOn(int, int, double)}, and the one the launcher's chrome
     * actually wants. {@code inkOn} keeps the <em>nearest</em> qualifying tone, which is right for
     * one colour considered alone and wrong for a set of them: on a mid-tone band the nearest
     * qualifying tone is a coin flip between a pale answer and a dark one, so a rail and the rope
     * beside it, or an outline and the label inside it, can come out on opposite sides of the same
     * surface. That is worse than either being wrong, and it is the thing
     * {@link ChromeInk#polarity()} spends a whole decision on; nothing downstream of that decision
     * may re-open it. Three separate places had grown their own directed walk before this one
     * existed.</p>
     *
     * <p>Walks in {@link SchemeTone#toneShift} steps, which is HCT, so the hue and chroma of a
     * branded colour survive however far the ink has to travel. The walk starts at whichever of the
     * band and the seed is already furthest to that side, so a seed on the wrong side is not
     * credited for tones it would pass through on the way, and it runs to the end of the tone axis.
     * The caller supplies the answer for {@link #NO_TONE}, because the right one differs: chrome
     * that must stay on its side ends at that side's extreme, content for which the side was only a
     * preference falls back to the undirected answer.</p>
     */
    @ColorInt
    public static int tonedToward(@ColorInt int surface, @ColorInt int seed, boolean paleSide,
                                  double target) {
        int base = opaque(surface);
        double bandTone = SchemeTone.tone(base);
        double seedTone = SchemeTone.tone(seed);
        if (onSide(bandTone, seedTone, paleSide) && ratio(seed, base) >= target) return seed;
        double from = paleSide ? Math.max(bandTone, seedTone) : Math.min(bandTone, seedTone);
        for (double step = 0d; step <= 100d; step += 1d) {
            double tone = paleSide ? from + step : from - step;
            if (tone < 0d || tone > 100d) break;
            int candidate = SchemeTone.toneShift(seed, tone - seedTone);
            if (onSide(bandTone, SchemeTone.tone(candidate), paleSide)
                && ratio(candidate, base) >= target) {
                return candidate;
            }
        }
        return NO_TONE;
    }

    /** True when an ink at {@code inkTone} is on {@code paleSide} of a band at {@code bandTone}. */
    public static boolean onSide(double bandTone, double inkTone, boolean paleSide) {
        return paleSide ? inkTone > bandTone : inkTone < bandTone;
    }

    /**
     * {@link #tonedToward} with the answer chrome wants when nothing on that side works: the side's
     * own extreme. A band no tone of this hue can beat still gets an ink on the right side of it.
     */
    @ColorInt
    public static int inkOn(@ColorInt int surface, @ColorInt int seed, double target,
                            boolean paleSide) {
        int directed = tonedToward(surface, seed, paleSide, target);
        return directed != NO_TONE ? directed : (paleSide ? Color.WHITE : Color.BLACK);
    }

    /**
     * Whichever of two candidate inks reads better on {@code surface} — the "let the backdrop pick,
     * light or dark" entry point. Typically the mode's preferred ink versus its opposite.
     */
    @ColorInt
    public static int mostLegibleInk(@ColorInt int surface, @ColorInt int first, @ColorInt int second) {
        return SchemeTone.mostLegible(surface, first, second);
    }

    /**
     * A second ink for a band whose veil is already settled: legible on {@code band}'s surface at
     * {@code target}, without asking for any more veil.
     *
     * <p>One band usually carries several tiers at once — the status strip has body labels, icons
     * and 6&nbsp;px separator dots — and each tier resolved on its own would want a different veil,
     * which is impossible: a band has one veil. So a caller resolves the band once at its
     * <em>strictest</em> target (normally {@link #TARGET_BODY_TEXT}), draws that one veil, and asks
     * this for every other ink on the same surface. The looser tiers then come out closer to the
     * mode's own colour instead of dragging the whole band's veil up.</p>
     */
    @ColorInt
    public static int inkOnBand(@NonNull Resolution band, @ColorInt int preferredInk,
                                @ColorInt int alternateInk, double target) {
        return inkOnBand(band, preferredInk, alternateInk, target, null);
    }

    /**
     * {@link #inkOnBand(Resolution, int, int, double)} on a named ground, with the side a moved ink
     * must stay on.
     *
     * <p>The ground is normally {@code band.surface}, but not always: anything that draws a wash of
     * its own — a chip, a pill, a card on the band — puts its content on the wash and not on the
     * band, and a ratio measured against the band is then a ratio nobody sees. Such a caller
     * composes its own ground and passes it here.</p>
     */
    @ColorInt
    public static int inkOnBand(@NonNull Resolution band, @ColorInt int ground,
                                @ColorInt int preferredInk, @ColorInt int alternateInk,
                                double target, @Nullable Boolean paleSide) {
        return inkOnGround(opaque(ground), preferredInk, alternateInk, target, paleSide);
    }

    /** {@link #inkOnBand(Resolution, int, int, int, double, Boolean)} on the band's own surface. */
    @ColorInt
    public static int inkOnBand(@NonNull Resolution band, @ColorInt int preferredInk,
                                @ColorInt int alternateInk, double target,
                                @Nullable Boolean paleSide) {
        return inkOnGround(band.surface, preferredInk, alternateInk, target, paleSide);
    }

    @ColorInt
    static int inkOnGround(@ColorInt int ground, @ColorInt int preferredInk,
                                   @ColorInt int alternateInk, double target,
                                   @Nullable Boolean paleSide) {
        boolean preferredOnSide = paleSide == null
            || onSide(SchemeTone.tone(ground), SchemeTone.tone(preferredInk), paleSide);
        if (preferredOnSide && ratio(preferredInk, ground) >= target) return preferredInk;
        boolean alternateOnSide = paleSide == null
            || onSide(SchemeTone.tone(ground), SchemeTone.tone(alternateInk), paleSide);
        if (alternateOnSide && ratio(alternateInk, ground) >= target) return alternateInk;
        int toned = toneOf(ground, preferredInk, target, paleSide);
        if (ratio(toned, ground) >= target) return toned;
        int tonedAlternate = toneOf(ground, alternateInk, target, paleSide);
        if (ratio(tonedAlternate, ground) >= target) return tonedAlternate;
        if (paleSide != null) return paleSide ? Color.WHITE : Color.BLACK;
        return mostLegibleInk(ground, Color.WHITE, Color.BLACK);
    }

    /**
     * The tone walk a ladder's "the ink has to move" rung takes: directed when the caller said so.
     * A dark ink the walk carries across to the pale side of {@code surface} goes to the pale pole,
     * as dark theme's ink stands there, not to the first grey that clears the floor (the developer,
     * 2026-12-11): near white for a neutral ink, and for a hued one a pale tint that still shows
     * its hue ({@link #paleTint}), so inks told apart by hue stay apart.
     */
    @ColorInt
    private static int toneOf(@ColorInt int surface, @ColorInt int seed, double target,
                              @Nullable Boolean paleSide) {
        int toned = paleSide == null ? inkOn(surface, seed, target)
            : inkOn(surface, seed, target, paleSide);
        if (!crossedToPale(surface, seed, toned) || SchemeTone.tone(toned) >= PALE_POLE_TONE) return toned;
        return paleTint(seed, SchemeTone.tone(toned));
    }

    /**
     * {@code seed} at the palest tone, from {@link #PALE_POLE_TONE} down to {@link #HUED_POLE_TONE}
     * and never under {@code floorTone} (where it clears the contrast floor), at which it keeps
     * {@link #POLE_CHROMA} (or its own, if less): at tone 95 a hue has almost no colour left, and
     * the status row's three tiers read as one white (pong 2026-12-12). A neutral ink stays at 95.
     */
    @ColorInt
    static int paleTint(@ColorInt int seed, double floorTone) {
        com.google.android.material.color.utilities.Hct hct =
            com.google.android.material.color.utilities.Hct.fromInt(seed);
        double want = Math.min(hct.getChroma(), POLE_CHROMA);
        double lowest = Math.min(PALE_POLE_TONE, Math.max(HUED_POLE_TONE, floorTone));
        for (double tone = PALE_POLE_TONE; tone >= lowest; tone -= 1d) {
            com.google.android.material.color.utilities.Hct at =
                com.google.android.material.color.utilities.Hct.from(hct.getHue(), hct.getChroma(), tone);
            if (at.getChroma() >= want - 0.5d) return at.toInt();
        }
        return com.google.android.material.color.utilities.Hct.from(hct.getHue(), hct.getChroma(), lowest).toInt();
    }

    /**
     * Whether {@code seed}, a dark ink (one authored for pale surfaces, tone under the middle),
     * came out of the walk as {@code toned} on the pale side of {@code surface}. Decided by the
     * ink's own side, not by where it stood against this band: a dark ink on glass darker still is
     * a dark ink all the same.
     */
    private static boolean crossedToPale(@ColorInt int surface, @ColorInt int seed, @ColorInt int toned) {
        return SchemeTone.tone(seed) < MIDDLE_TONE
            && onSide(SchemeTone.tone(opaque(surface)), SchemeTone.tone(toned), true);
    }

    /** The pale pole a crossing ink goes to: the palest tone that still keeps a hue (100 is white for every hue). */
    private static final double PALE_POLE_TONE = 95d;

    /** The lowest a hued ink's pole goes to keep its colour: where dark theme's accents stand. */
    private static final double HUED_POLE_TONE = 80d;

    /** The colour a hued ink keeps at its pole, HCT chroma: enough to be told from its neighbours. */
    static final double POLE_CHROMA = 16d;

    /** The tone that parts dark inks from pale ones. */
    private static final double MIDDLE_TONE = 50d;

    // ---------------------------------------------------------------- veil

    /**
     * The smallest 8-bit alpha of {@code veilColor} that, laid over {@code backdrop}, lets
     * {@code ink} clear {@code target} — or {@link #MAX_VEIL_ALPHA_255} when the cap is reached
     * first, or 0 when no veil is needed.
     *
     * <p>Searched one alpha step at a time rather than bisected: contrast against a composited
     * surface is not guaranteed monotonic in alpha for an arbitrary veil colour (a veil that passes
     * the ink's own luminance on the way makes the ratio dip and rise again), and the first
     * qualifying step is then the true minimum. At most {@link #MAX_VEIL_ALPHA_255} evaluations, and it runs when the
     * wallpaper, palette or mode changes, not per frame — {@link GlassBackdropCache} memoises the
     * result.</p>
     */
    public static int veilAlphaFor(@ColorInt int backdrop, @ColorInt int ink,
                                   @ColorInt int veilColor, double target) {
        return veilAlphaFor(backdrop, ink, veilColor, target, MAX_VEIL_ALPHA_255);
    }

    /** {@link #veilAlphaFor(int, int, int, double)} with the search held to {@code maxVeilAlpha255}. */
    public static int veilAlphaFor(@ColorInt int backdrop, @ColorInt int ink,
                                   @ColorInt int veilColor, double target, int maxVeilAlpha255) {
        int ceiling = Math.max(0, Math.min(MAX_VEIL_ALPHA_255, maxVeilAlpha255));
        int opaqueBackdrop = opaque(backdrop);
        if (ratio(ink, opaqueBackdrop) >= target) return 0;
        for (int alpha = 1; alpha <= ceiling; alpha++) {
            int surface = composite(withAlpha(veilColor, alpha), opaqueBackdrop);
            if (ratio(ink, surface) >= target) return alpha;
        }
        return ceiling;
    }

    /** {@code color} with its alpha channel replaced by an 8-bit {@code alpha}. */
    @ColorInt
    public static int withAlpha(@ColorInt int color, int alpha) {
        return Color.argb(Math.max(0, Math.min(255, alpha)),
            Color.red(color), Color.green(color), Color.blue(color));
    }

    /**
     * {@link #resolve(int, int, int, int, double)} with no alternate ink: the band keeps its mode's
     * colour or a tone of it, and never flips. For content whose colour carries meaning of its own.
     */
    @NonNull
    public static Resolution resolve(@ColorInt int backdrop, @ColorInt int preferredInk,
                                     @ColorInt int veilColor, double target) {
        return resolve(backdrop, preferredInk, preferredInk, veilColor, target);
    }

    /**
     * The whole answer for one band: how much veil it needs, what surface that leaves, and what ink
     * to draw on it.
     *
     * <p>In order, cheapest intervention first:</p>
     * <ol>
     *   <li>{@code preferredInk} already clears {@code target} on the bare backdrop — no veil,
     *       nothing changes. The wallpaper is untouched and this is the common case in dark mode.</li>
     *   <li>{@code alternateInk} clears it — no veil, the ink flips. This is the dark-wallpaper /
     *       light-mode case: the band is genuinely dark, so it takes the pale ink and the user keeps
     *       their wallpaper rather than a light slab over it. {@link Resolution#inkFlipped} is set.</li>
     *   <li>Neither reads: the least veil that gets the <em>preferred</em> ink to the target, capped
     *       at {@link #MAX_VEIL_ALPHA}. Veiling only ever moves toward the mode's own surface, so it
     *       only ever helps the mode's own ink — there is no point veiling for the alternate.</li>
     *   <li>The cap was not enough: the ink moves instead, {@link SchemeTone#contrastTone} on the
     *       capped surface, preferred hue first and the alternate's after it.</li>
     *   <li>Still short — a surface where no tone of either hue works: the more legible of black and
     *       white, with {@link Resolution#shortfall} set if even that misses.</li>
     * </ol>
     *
     * @param backdrop what the band is drawn on, from {@link #backdrop}; alpha is ignored
     * @param preferredInk the mode's own role colour for this content
     * @param alternateInk the other mode's colour for it, allowed to win when the backdrop belongs
     *     to the other mode; pass {@code preferredInk} to forbid the flip
     * @param veilColor the mode's surface colour to veil toward; its alpha is ignored
     * @param target one of {@link #TARGET_BODY_TEXT}, {@link #TARGET_LARGE_TEXT},
     *     {@link #TARGET_DECORATION}
     */
    @NonNull
    public static Resolution resolve(@ColorInt int backdrop, @ColorInt int preferredInk,
                                     @ColorInt int alternateInk, @ColorInt int veilColor,
                                     double target) {
        return resolve(backdrop, preferredInk, alternateInk, veilColor, target, null);
    }

    /**
     * {@link #resolve(int, int, int, int, double)} with the side a moved ink must stay on — the
     * chrome's own polarity. It reaches only the last rungs of the ladder, where the veil has run
     * out and the ink has to move: every rung above those returns a colour the caller supplied, and
     * a supplied colour is the caller's business. Null leaves the tone walk undirected.
     *
     * @param paleSide true when the chrome is drawing in its pale ink, false in its dark one
     */
    @NonNull
    public static Resolution resolve(@ColorInt int backdrop, @ColorInt int preferredInk,
                                     @ColorInt int alternateInk, @ColorInt int veilColor,
                                     double target, @Nullable Boolean paleSide) {
        return resolve(backdrop, preferredInk, alternateInk, veilColor, target, paleSide,
            MAX_VEIL_ALPHA_255);
    }

    /**
     * {@link #resolve(int, int, int, int, double, Boolean)} with the veil held to
     * {@code maxVeilAlpha255}: where that ceiling binds the ink moves instead.
     */
    @NonNull
    public static Resolution resolve(@ColorInt int backdrop, @ColorInt int preferredInk,
                                     @ColorInt int alternateInk, @ColorInt int veilColor,
                                     double target, @Nullable Boolean paleSide,
                                     int maxVeilAlpha255) {
        int ceiling = Math.max(0, Math.min(MAX_VEIL_ALPHA_255, maxVeilAlpha255));
        int base = opaque(backdrop);
        double bare = ratio(preferredInk, base);
        if (bare >= target) {
            return new Resolution(Color.TRANSPARENT, base, preferredInk, bare, target,
                false, false, false);
        }
        double bareAlternate = ratio(alternateInk, base);
        if (bareAlternate >= target) {
            return new Resolution(Color.TRANSPARENT, base, alternateInk, bareAlternate, target,
                false, true, false);
        }
        int alpha = veilAlphaFor(base, preferredInk, veilColor, target, ceiling);
        int veil = alpha <= 0 ? Color.TRANSPARENT : withAlpha(veilColor, alpha);
        int surface = alpha <= 0 ? base : opaque(composite(veil, base));
        double achieved = ratio(preferredInk, surface);
        if (achieved >= target) {
            return new Resolution(veil, surface, preferredInk, achieved, target,
                alpha >= ceiling, false, false);
        }
        int toned = toneOf(surface, preferredInk, target, paleSide);
        double tonedRatio = ratio(toned, surface);
        if (tonedRatio >= target) {
            return new Resolution(veil, surface, toned, tonedRatio, target, true, false, false);
        }
        int tonedAlternate = toneOf(surface, alternateInk, target, paleSide);
        double tonedAlternateRatio = ratio(tonedAlternate, surface);
        if (tonedAlternateRatio >= target) {
            return new Resolution(veil, surface, tonedAlternate, tonedAlternateRatio, target,
                true, true, false);
        }
        int extreme = mostLegibleInk(surface, Color.WHITE, Color.BLACK);
        double extremeRatio = ratio(extreme, surface);
        if (extremeRatio >= Math.max(tonedRatio, tonedAlternateRatio)) {
            return new Resolution(veil, surface, extreme, extremeRatio, target, true, false,
                extremeRatio < target);
        }
        return new Resolution(veil, surface, toned, tonedRatio, target, true, false, true);
    }

    /**
     * The band resolved <em>under a veil that has already been decided</em>: the veil is composed
     * onto the backdrop and the ink then walks {@link #resolveBare}'s ladder on what is left.
     *
     * <p>{@link #resolve} buys the smallest veil one question needs, which is the right answer for
     * a pane with one question on it. A pane two bands stand on has one veil and two questions —
     * the launcher's top pane carries the status strip's content and the window chips — so what
     * gets drawn is the stronger of the two demands, and the other band's ink has to be toned
     * against <em>that</em> surface rather than against the veil it would have bought alone. This
     * is how the band whose demand lost is answered: the veil comes back in the
     * {@link Resolution} because it is what the surface draws, and {@link Resolution#surface} is
     * that veil over this band's own backdrop.</p>
     *
     * @param veil the veil the pane is drawn with, colour and alpha; transparent falls through to
     *     {@link #resolveBare}
     */
    @NonNull
    public static Resolution resolveUnder(@ColorInt int backdrop, @ColorInt int veil,
                                          @ColorInt int ink, double target,
                                          @Nullable Boolean paleSide) {
        if (Color.alpha(veil) <= 0) return resolveBare(backdrop, ink, target, paleSide);
        int surface = opaque(composite(veil, opaque(backdrop)));
        Resolution bare = resolveBare(surface, ink, target, paleSide);
        return new Resolution(veil, surface, bare.ink, bare.ratio, target,
            Color.alpha(veil) >= MAX_VEIL_ALPHA_255, bare.inkFlipped, bare.shortfall);
    }

    /**
     * A band whose ink is not the chrome's to move: only the veil can buy its contrast.
     *
     * <p>The terminal pane and the in-app keyboard are the two. The terminal's foreground is the
     * palette's, authored against the palette's own background; a key label is the keyboard
     * theme's, authored against its key cap. Neither may be re-toned to suit a wallpaper, so the
     * ladder {@link #resolve} climbs has one rung here: the smallest alpha of {@code veilColor},
     * laid over {@code backdrop}, at which every ink clears {@code target} on what it really
     * stands on — {@code cap} over the veiled backdrop. {@link Resolution#ink} is the ink that
     * reads worst on the answer, which is the one the promise was made for. Two inks at two tiers
     * go through {@link #resolveFixedInk(int, int, int, double, int, double, int)}.</p>
     *
     * <p>The ceiling is the opaque {@code veilColor}, not {@link #MAX_VEIL_ALPHA}. That cap exists
     * because a chrome band can move its ink instead of deleting the wallpaper; a band that cannot
     * has nowhere else to go, and its opaque ground is exactly the surface its ink was authored
     * for — the palette's background, which the palette already holds to its own contrast. So the
     * search runs to 255 and {@link Resolution#veilCapped} says it went past the chrome's cap.
     * Where even that is not enough (an ink the veil colour does not help, a cap too close to its
     * label) the veil that helped most is returned with {@link Resolution#shortfall} set, and no
     * veil at all when none helped: a veil that only moves the surface the wrong way is not
     * drawn.</p>
     *
     * @param backdrop the opaque colour the band's glass comes to before any veil
     * @param cap what stands between the veil and the ink — a key cap — or
     *     {@link Color#TRANSPARENT} when the ink stands on the veil itself
     * @param ink the band's ink
     * @param secondInk a second ink on the same band held to the same target; pass {@code ink}
     *     again for none
     * @param veilColor what the veil moves toward; its alpha is ignored
     */
    @NonNull
    public static Resolution resolveFixedInk(@ColorInt int backdrop, @ColorInt int cap,
                                             @ColorInt int ink, @ColorInt int secondInk,
                                             @ColorInt int veilColor, double target) {
        return resolveFixedInk(backdrop, cap, ink, target, secondInk, target, veilColor);
    }

    /**
     * {@link #resolveFixedInk(int, int, int, int, int, double)} with each ink held to a tier of its
     * own. The terminal pane is the case: its normal foreground is body text, and its dim (SGR 2)
     * foreground is text the program asked to recede, held to the large-text tier. Held to body
     * text as well, the dim ink alone bought a veil of 218/255 at Default over a light wallpaper
     * under a 30% terminal, and at Harder could not be satisfied short of an opaque pane.
     *
     * <p>{@link Resolution#ink}, {@link Resolution#ratio} and {@link Resolution#target} describe
     * the <em>binding</em> ink — the one nearest its own tier on the answer, ratio over target —
     * so a caller reading the resolution sees the promise that decided the veil.
     * {@link Resolution#shortfall} is set when either ink misses its own tier.</p>
     *
     * @param inkTarget the tier {@code ink} must clear
     * @param secondTarget the tier {@code secondInk} must clear
     */
    @NonNull
    public static Resolution resolveFixedInk(@ColorInt int backdrop, @ColorInt int cap,
                                             @ColorInt int ink, double inkTarget,
                                             @ColorInt int secondInk, double secondTarget,
                                             @ColorInt int veilColor) {
        return resolveFixedInk(backdrop, cap, ink, inkTarget, secondInk, secondTarget, veilColor,
            255);
    }

    /**
     * {@link #resolveFixedInk} with the veil held to {@code maxVeilAlpha255}: the search stops
     * there, and the answer is flagged capped (not legible-by-veil) when the ceiling was reached
     * before the target. The terminal pane uses it so a thin glass tint never becomes a slab.
     */
    @NonNull
    public static Resolution resolveFixedInk(@ColorInt int backdrop, @ColorInt int cap,
                                             @ColorInt int ink, double inkTarget,
                                             @ColorInt int secondInk, double secondTarget,
                                             @ColorInt int veilColor, int maxVeilAlpha255) {
        int ceiling = Math.max(0, Math.min(255, maxVeilAlpha255));
        int base = opaque(backdrop);
        int bareSurface = opaque(composite(cap, base));
        double bare = margin(ink, inkTarget, secondInk, secondTarget, bareSurface);
        if (bare >= 1d) {
            return fixedAnswer(Color.TRANSPARENT, bareSurface, ink, inkTarget, secondInk,
                secondTarget, 0, false);
        }
        // An opaque cap hides everything under it: nothing below it can help.
        if (Color.alpha(cap) < 255) {
            int bestAlpha = 0;
            double best = bare;
            for (int alpha = 1; alpha <= ceiling; alpha++) {
                int veiled = opaque(composite(withAlpha(veilColor, alpha), base));
                int surface = opaque(composite(cap, veiled));
                double achieved = margin(ink, inkTarget, secondInk, secondTarget, surface);
                if (achieved >= 1d) {
                    return fixedAnswer(withAlpha(veilColor, alpha), surface, ink, inkTarget,
                        secondInk, secondTarget, alpha, false);
                }
                if (achieved > best) {
                    best = achieved;
                    bestAlpha = alpha;
                }
            }
            if (bestAlpha > 0) {
                int veil = withAlpha(veilColor, bestAlpha);
                int surface = opaque(composite(cap, opaque(composite(veil, base))));
                return fixedAnswer(veil, surface, ink, inkTarget, secondInk, secondTarget,
                    bestAlpha, true, ceiling < 255);
            }
        }
        return fixedAnswer(Color.TRANSPARENT, bareSurface, ink, inkTarget, secondInk,
            secondTarget, 0, true, ceiling < 255);
    }

    /** The lower of two inks' ratios on one surface, each over its own tier: 1 or more clears both. */
    private static double margin(@ColorInt int ink, double inkTarget, @ColorInt int secondInk,
                                 double secondTarget, @ColorInt int surface) {
        return Math.min(ratio(ink, surface) / inkTarget, ratio(secondInk, surface) / secondTarget);
    }

    /** A fixed-ink answer, reported for whichever ink is nearest its own tier; the first on a tie. */
    @NonNull
    private static Resolution fixedAnswer(@ColorInt int veil, @ColorInt int surface,
                                          @ColorInt int ink, double inkTarget,
                                          @ColorInt int secondInk, double secondTarget,
                                          int alpha, boolean shortfall) {
        return fixedAnswer(veil, surface, ink, inkTarget, secondInk, secondTarget, alpha, shortfall,
            false);
    }

    private static Resolution fixedAnswer(@ColorInt int veil, @ColorInt int surface,
                                          @ColorInt int ink, double inkTarget,
                                          @ColorInt int secondInk, double secondTarget,
                                          int alpha, boolean shortfall, boolean ceilingHit) {
        double first = ratio(ink, surface);
        double second = ratio(secondInk, surface);
        boolean secondBinds = second / secondTarget < first / inkTarget;
        return new Resolution(veil, surface, secondBinds ? secondInk : ink,
            secondBinds ? second : first, secondBinds ? secondTarget : inkTarget,
            alpha > MAX_VEIL_ALPHA_255 || ceilingHit, false, shortfall);
    }

    /**
     * The band resolved with <em>no veil at all</em>: the wallpaper is left exactly as it is and
     * the ink moves to meet it.
     *
     * <p>{@link #resolve} reaches for a veil first because a veil is usually the cheaper
     * intervention, but a veil only ever moves the surface toward {@code veilColor}, and a caller
     * can know that direction is the wrong one. A band drawn in the pale ink over a base colour
     * <em>lighter</em> than its backdrop is the case: {@link #veilAlphaFor} would climb all the way
     * to {@link #MAX_VEIL_ALPHA} without ever helping, and the band would end up a near-opaque
     * light slab under a near-white ink — the worst of both answers. Such a caller checks the
     * direction itself (does an opaque {@code veilColor} raise this ink's ratio at all?) and comes
     * here when it does not.</p>
     *
     * <p>The ladder is {@link #resolve}'s without its veil rungs: the ink bare, then a tone of it,
     * then the more legible of black and white, with {@link Resolution#shortfall} set if even that
     * misses. {@link Resolution#veil} is always {@link Color#TRANSPARENT} and
     * {@link Resolution#veilCapped} always false — nothing was spent on the wallpaper.</p>
     */
    @NonNull
    public static Resolution resolveBare(@ColorInt int backdrop, @ColorInt int ink, double target) {
        return resolveBare(backdrop, ink, target, null);
    }

    /**
     * {@link #resolveBare(int, int, double)} with the side the ink must stay on: the chrome's own
     * polarity, so a band that has to move its ink cannot move it across the decision every other
     * band is drawn by. Null leaves the tone walk undirected.
     */
    @NonNull
    public static Resolution resolveBare(@ColorInt int backdrop, @ColorInt int ink, double target,
                                         @Nullable Boolean paleSide) {
        int surface = opaque(backdrop);
        double bare = ratio(ink, surface);
        if (bare >= target) {
            return new Resolution(Color.TRANSPARENT, surface, ink, bare, target, false, false, false);
        }
        int toned = toneOf(surface, ink, target, paleSide);
        double tonedRatio = ratio(toned, surface);
        if (tonedRatio >= target) {
            return new Resolution(Color.TRANSPARENT, surface, toned, tonedRatio, target,
                false, false, false);
        }
        int extreme = mostLegibleInk(surface, Color.WHITE, Color.BLACK);
        double extremeRatio = ratio(extreme, surface);
        if (extremeRatio >= tonedRatio) {
            return new Resolution(Color.TRANSPARENT, surface, extreme, extremeRatio, target,
                false, false, extremeRatio < target);
        }
        return new Resolution(Color.TRANSPARENT, surface, toned, tonedRatio, target,
            false, false, true);
    }

    // ---------------------------------------------------------------- the widget band

    /**
     * The card-versus-wallpaper ratio under which a Home widget's card draws its rim at the
     * outline role (spec #101, "Ink"). A design threshold, not WCAG: 1.4.11 asks 3:1 only of a
     * boundary that identifies a control, and a card is not one. Under it the card nearly
     * disappears into the wallpaper, which the device capture showed on a light one.
     */
    public static final double CARD_EDGE_RATIO = 1.5d;

    /** Whether {@code card} stands out from {@code wallpaper} enough to need no rim. */
    public static boolean cardShowsEdge(@ColorInt int card, @ColorInt int wallpaper) {
        return ratio(opaque(card), opaque(wallpaper)) >= CARD_EDGE_RATIO;
    }

    /**
     * How much more opaque a widget's glass body is than the Look's Global, as a fraction of full
     * opacity: the thicker material a body of text stands on (research note §4.4.1). Fixed, so
     * the body follows Global's Opacity with no knob of its own.
     */
    public static final float WIDGET_BODY_LIFT = 0.15f;

    /**
     * The alpha of the layer a widget lays over the Look's slab, tinted at {@code tintAlpha255},
     * so the two together are Global's opacity plus {@link #WIDGET_BODY_LIFT}: {@code l} with
     * {@code 1 - (1 - a)(1 - l) = a + lift}, held to opaque. 0 over an opaque tint.
     */
    public static int widgetLiftAlpha255(int tintAlpha255) {
        float tint = Math.max(0, Math.min(255, tintAlpha255)) / 255f;
        if (tint >= 1f) return 0;
        float body = Math.min(1f, tint + WIDGET_BODY_LIFT);
        float lift = (body - tint) / (1f - tint);
        return Math.max(0, Math.min(255, Math.round(lift * 255f)));
    }

    /**
     * Two layers of one colour, {@code first} under {@code second}, as the one layer they draw:
     * the colour of {@code first} (or of {@code second} where {@code first} is clear) at their
     * combined alpha. A widget draws its body's lift and its veil as one fill.
     */
    @ColorInt
    public static int stackAlpha(@ColorInt int first, @ColorInt int second) {
        int a = Color.alpha(first);
        int b = Color.alpha(second);
        if (a == 0) return second;
        if (b == 0) return first;
        int combined = 255 - Math.round((255 - a) * (255 - b) / 255f);
        return withAlpha(first, combined);
    }

    /**
     * The widget band's answer: a widget's content on its body over what is behind it.
     *
     * <p>{@code body} is what the widget lays over {@code backdrop}: the Look's slab tint with the
     * body's lift on glass, or the opaque card, which hides the backdrop. The content's inks are
     * the card's own roles on the page's ink polarity, so they are never re-toned: what moves is
     * the veil, the card's own colour laid over the body at the smallest alpha that holds
     * {@code textInk} to {@code textTarget} (body and label, 4.5:1) and {@code graphicInk} to
     * {@code graphicTarget} (hero numerals of 24 sp and up, and graphics, 3:1). The veil may run
     * to opaque: a widget that can only be read on its solid card is drawn as its solid card.</p>
     *
     * @param backdrop the opaque wallpaper behind the widget, under the launcher's dim
     * @param body what the widget's glass or card draws over it, alpha included
     * @param veilColor the card's colour on the page's polarity; its alpha is ignored
     */
    @NonNull
    public static Resolution resolveWidget(@ColorInt int backdrop, @ColorInt int body,
                                           @ColorInt int textInk, double textTarget,
                                           @ColorInt int graphicInk, double graphicTarget,
                                           @ColorInt int veilColor) {
        int ground = opaque(composite(body, opaque(backdrop)));
        return resolveFixedInk(ground, Color.TRANSPARENT, textInk, textTarget, graphicInk,
            graphicTarget, veilColor, 255);
    }

    // ---------------------------------------------------------------- the Bare widget

    /**
     * The most a Bare widget dims the wallpaper behind it: none (decided 2026-10-27). Bare means
     * nothing at all is drawn behind the widget; it used to lay a soft dim of its card's colour
     * up to 35% over its whole cell, which read as a tinted card on a busy wallpaper. Its
     * legibility is now its ink's alone: the ladder below tones the ink, flips it, and reports a
     * shortfall where neither reads (ADR 0014's one exception).
     */
    public static final float BARE_MAX_DIM = 0f;

    /** {@link #BARE_MAX_DIM} as an 8-bit alpha. */
    public static final int BARE_MAX_DIM_255 = Math.round(BARE_MAX_DIM * 255f);

    /**
     * A Bare widget's answer: its ink straight on the wallpaper behind it, measured there, with a
     * dim only where the measurement says the ink would not read otherwise.
     *
     * <p>Cheapest first, the ladder of {@link #resolve} held to {@link #BARE_MAX_DIM}:</p>
     * <ol>
     *   <li>The page's inks read on the bare wallpaper, or under the smallest dim of
     *       {@code dimColor} up to {@link #BARE_MAX_DIM_255} that makes them: {@code textInk} to
     *       {@code textTarget} and {@code graphicInk} to {@code graphicTarget} together.</li>
     *   <li>The dim ran out: under the dim that helped most, the inks move on the page's side
     *       ({@code paleSide}), their hue kept, never across it.</li>
     *   <li>That is short too: the inks move to the other side on the bare wallpaper, with no dim
     *       (a dim of the page's card only ever helps the page's own ink).
     *       {@link Resolution#inkFlipped} is set.</li>
     *   <li>Nothing reads: under rung two's dim, the page side's extreme, with
     *       {@link Resolution#shortfall} set.</li>
     * </ol>
     *
     * <p>Every ink the widget draws is then read through {@link #bareInk} on this answer.</p>
     *
     * @param backdrop the opaque wallpaper behind the widget, under the launcher's dim
     * @param dimColor the widget's card on the page's polarity; its alpha is ignored
     * @param paleSide true when the page's ink is the pale one
     */
    @NonNull
    public static Resolution resolveBareWidget(@ColorInt int backdrop, @ColorInt int textInk,
                                               double textTarget, @ColorInt int graphicInk,
                                               double graphicTarget, @ColorInt int dimColor,
                                               boolean paleSide) {
        Resolution dimmed = resolveFixedInk(backdrop, Color.TRANSPARENT, textInk, textTarget,
            graphicInk, graphicTarget, dimColor, BARE_MAX_DIM_255);
        if (!dimmed.shortfall) return dimmed;
        // Every move is directed (tonedToward): an ink never crosses to the other side of a dim
        // laid for its own side, which would only make the dim work against it.
        int text = tonedToward(dimmed.surface, textInk, paleSide, textTarget);
        int graphic = tonedToward(dimmed.surface, graphicInk, paleSide, graphicTarget);
        if (text != NO_TONE && graphic != NO_TONE) {
            return new Resolution(dimmed.veil, dimmed.surface, text, ratio(text, dimmed.surface),
                textTarget, true, false, false);
        }
        int bare = opaque(backdrop);
        int flippedText = tonedToward(bare, textInk, !paleSide, textTarget);
        int flippedGraphic = tonedToward(bare, graphicInk, !paleSide, graphicTarget);
        if (flippedText != NO_TONE && flippedGraphic != NO_TONE) {
            return new Resolution(Color.TRANSPARENT, bare, flippedText, ratio(flippedText, bare),
                textTarget, false, true, false);
        }
        int extreme = inkOn(dimmed.surface, textInk, textTarget, paleSide);
        return new Resolution(dimmed.veil, dimmed.surface, extreme,
            ratio(extreme, dimmed.surface), textTarget, true, false, true);
    }

    /**
     * One of a Bare widget's inks on {@code answer} ({@link #resolveBareWidget}): {@code ink}
     * itself where it reads at {@code target} on the answer's surface, else a tone of it on the
     * answer's side, the page's or, where the answer flipped, the other one; that side's extreme
     * where no tone of it reads.
     */
    @ColorInt
    public static int bareInk(@NonNull Resolution answer, @ColorInt int ink, double target,
                              boolean paleSide) {
        return inkOn(answer.surface, ink, target, answer.inkFlipped != paleSide);
    }
}
