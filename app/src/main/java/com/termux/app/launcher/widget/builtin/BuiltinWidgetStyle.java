package com.termux.app.launcher.widget.builtin;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Build;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;


import com.termux.R;
import com.termux.app.material.M3;

/**
 * The resolved look of every built-in widget: Material containers (sans captions, pill bars, a
 * filled clock face) in the launcher's scheme colours, on either the solid card or the
 * see-through one. One {@link Numerals} choice, Sans or Mono, sets the face of every numeral. The
 * card is cut at the Look's Corners (Global's, {@link com.termux.app.chrome.LookGlassSpec}), which
 * every surface shares; a detached surface's never reaches a widget. Every colour is a scheme role read through
 * {@link M3}, so a widget follows the terminal scheme, Material You and the scheme-chrome override
 * exactly as the rest of the chrome does.</p>
 */
public final class BuiltinWidgetStyle {
    /** The face of every built-in widget's numerals. */
    public enum Numerals {
        SANS("sans"), MONO("mono");
        @NonNull public final String key;
        Numerals(@NonNull String key) { this.key = key; }
        /**
         * The choice a stored value means. The retired directions migrate: Tonal's numerals become
         * Sans and Pane's Mono; anything else (unset, unknown) is Sans.
         */
        @NonNull public static Numerals fromKey(@Nullable String key) {
            return MONO.key.equals(com.termux.shared.termux.settings.preferences
                .TermuxAppSharedPreferences.normaliseBuiltinWidgetNumerals(key)) ? MONO : SANS;
        }
    }

    @NonNull public final Numerals numeralsChoice;
    /**
     * True while the widget wears the Look's glass: the slab is its card and the card's own fill
     * is only the body's lift and veil over it ({@code BuiltinWidgetView}). Inner fills stay
     * opaque either way: no glass on glass.
     */
    public final boolean glass;
    /**
     * True while the widget is drawn Bare (glossary: Bare): no card, its ink straight on the
     * wallpaper, and the text roles below are the ones measured there ({@link #bare}). The card's
     * colour is then only what a dim under the ink is made of.
     */
    public final boolean bare;
    /**
     * True for the dark card: the theme's night, or the page's pale ink polarity by day
     * ({@link #onInk}). Every role below is on this card's side.
     */
    public final boolean dark;
    /** True when the theme itself is dark (night mode), which forces the dark card. */
    public final boolean night;
    public final float density;

    public final float cornerRadiusPx;
    public final float barRadiusPx;

    /** The card. */
    @ColorInt public final int card;
    /** Container inside the card, and the one above it. */
    @ColorInt public final int container;
    @ColorInt public final int containerHigh;
    @ColorInt public final int onSurface;
    @ColorInt public final int onSurfaceVariant;
    @ColorInt public final int outlineVariant;
    /** The outline role: the rim a card draws where it would vanish into its wallpaper. */
    @ColorInt public final int outline;
    @ColorInt public final int primary;
    @ColorInt public final int onPrimary;
    @ColorInt public final int primaryContainer;
    @ColorInt public final int onPrimaryContainer;
    @ColorInt public final int tertiaryContainer;
    @ColorInt public final int onTertiaryContainer;
    @ColorInt public final int error;
    /** The launcher's "done" green; Material has no success role. */
    @ColorInt public final int done;
    /** The warm accent: the sun, the year bar, the seconds hand. */
    @ColorInt public final int warm;
    /** The clock face fill. */
    @ColorInt public final int face;
    /** The inside of the battery ring. */
    @ColorInt public final int ringInner;

    @NonNull public final Typeface sans;
    @NonNull public final Typeface sansMedium;
    @NonNull public final Typeface sansBold;
    @NonNull public final Typeface mono;
    @NonNull public final Typeface monoMedium;
    /** Big numerals: light sans, or medium mono, by the {@link Numerals} choice. */
    @NonNull public final Typeface numerals;
    @Nullable public final Typeface nerd;

    /** This look on the Look's glass, made once ({@link #glassVariant}). */
    @Nullable private BuiltinWidgetStyle glassCache;
    /** This look on the dark card, made once ({@link #onInk}). */
    @Nullable private BuiltinWidgetStyle darkCache;
    /** This look drawn Bare at the inks last asked for ({@link #bare}). */
    @Nullable private BuiltinWidgetStyle bareCache;
    /** The wallpaper a Bare style was built for (0 for any other): what {@link #bare} keys on. */
    @ColorInt private final int bareGround;

    private BuiltinWidgetStyle(@NonNull Context context, @NonNull Numerals numerals,
                               boolean glass, @Nullable Typeface monoFace, float cornerRadiusPx) {
        this.numeralsChoice = numerals;
        this.glass = glass;
        this.bare = false;
        bareGround = 0;
        density = context.getResources().getDisplayMetrics().density;
        this.cornerRadiusPx = cornerRadiusPx;
        barRadiusPx = 99f * density;

        onSurface = M3.onSurface(context);
        onSurfaceVariant = M3.onSurfaceVariant(context);
        outlineVariant = M3.outlineVariant(context);
        outline = com.google.android.material.color.MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOutline, atTone(onSurfaceVariant, 50d));
        primary = M3.primary(context);
        onPrimary = M3.color(context, com.google.android.material.R.attr.colorOnPrimary, R.color.termux_on_primary);
        primaryContainer = M3.color(context, com.google.android.material.R.attr.colorPrimaryContainer,
            R.color.termux_primary_container);
        onPrimaryContainer = M3.color(context, com.google.android.material.R.attr.colorOnPrimaryContainer,
            R.color.termux_on_primary_container);
        tertiaryContainer = M3.color(context, com.google.android.material.R.attr.colorTertiaryContainer,
            R.color.termux_tertiary_container);
        onTertiaryContainer = M3.color(context, com.google.android.material.R.attr.colorOnTertiaryContainer,
            R.color.termux_on_tertiary_container);
        error = M3.error(context);
        done = ContextCompat.getColor(context, R.color.termux_chip_done);
        warm = ContextCompat.getColor(context, R.color.termux_place_display);
        container = M3.surfaceContainerHigh(context);
        containerHigh = M3.color(context, com.google.android.material.R.attr.colorSurfaceContainerHighest,
            R.color.termux_surface_panel_highest);
        night = isDark(onSurface);
        dark = night;
        // One card, glass or not: on glass the slab under it is the card's material and the
        // card's colour is the body's lift and veil over it, so every fill inside stays opaque.
        card = themeCard(context);
        ringInner = card;
        face = container;

        sans = Typeface.SANS_SERIF;
        sansMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        sansBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
        Typeface baseMono = monoFace != null ? monoFace : Typeface.MONOSPACE;
        mono = baseMono;
        monoMedium = weighted(baseMono, 500);
        this.numerals = numerals == Numerals.MONO ? monoMedium : weighted(Typeface.SANS_SERIF, 300);
        nerd = com.termux.shared.termux.font.NerdFontSpans.typeface(context);
    }

    /**
     * {@code src} on the Look's glass ({@code glass}) and/or moved to the dark card
     * ({@code toDark}): every role re-toned to the Material dark scheme's tone for it, hue and
     * chroma kept, so a day scheme's card goes dark on a dark page without leaving its scheme.
     */
    private BuiltinWidgetStyle(@NonNull BuiltinWidgetStyle src, boolean glass, boolean toDark) {
        numeralsChoice = src.numeralsChoice;
        this.glass = glass;
        bare = false;
        bareGround = 0;
        night = src.night;
        dark = src.dark || toDark;
        density = src.density;
        cornerRadiusPx = src.cornerRadiusPx;
        barRadiusPx = src.barRadiusPx;
        boolean shift = toDark && !src.dark;
        card = onSide(src.card, DarkTones.CARD, shift);
        container = shift ? atTone(src.container, DarkTones.CONTAINER) : src.container;
        containerHigh = shift ? atTone(src.containerHigh, DarkTones.CONTAINER_HIGH)
            : src.containerHigh;
        onSurface = shift ? atTone(src.onSurface, DarkTones.ON_SURFACE) : src.onSurface;
        onSurfaceVariant = onSide(src.onSurfaceVariant, DarkTones.ON_SURFACE_VARIANT, shift);
        outlineVariant = shift ? atTone(src.outlineVariant, DarkTones.OUTLINE_VARIANT)
            : src.outlineVariant;
        outline = shift ? atTone(src.outline, DarkTones.OUTLINE) : src.outline;
        primary = onSide(src.primary, DarkTones.PRIMARY, shift);
        onPrimary = shift ? atTone(src.onPrimary, DarkTones.ON_PRIMARY) : src.onPrimary;
        primaryContainer = shift ? atTone(src.primaryContainer, DarkTones.CONTAINER_ACCENT)
            : src.primaryContainer;
        onPrimaryContainer = shift ? atTone(src.onPrimaryContainer, DarkTones.ON_CONTAINER_ACCENT)
            : src.onPrimaryContainer;
        tertiaryContainer = shift ? atTone(src.tertiaryContainer, DarkTones.CONTAINER_ACCENT)
            : src.tertiaryContainer;
        onTertiaryContainer = shift
            ? atTone(src.onTertiaryContainer, DarkTones.ON_CONTAINER_ACCENT)
            : src.onTertiaryContainer;
        error = shift ? atTone(src.error, DarkTones.ERROR) : src.error;
        done = src.done;
        warm = src.warm;
        ringInner = card;
        face = container;
        sans = src.sans;
        sansMedium = src.sansMedium;
        sansBold = src.sansBold;
        mono = src.mono;
        monoMedium = src.monoMedium;
        numerals = src.numerals;
        nerd = src.nerd;
    }

    /**
     * {@code src} drawn Bare: the four inks measured on the wallpaper. They may land on the
     * other side from the theme's (a light page over a dark patch): then the grounds a widget
     * tones against or lays a row on come from that wallpaper ({@code ground}), not from a card
     * Bare never draws, and the containers follow the ink's side. {@code onPrimary} is whichever
     * of the theme's two primary inks reads on the measured primary.
     */
    private BuiltinWidgetStyle(@NonNull BuiltinWidgetStyle src, @ColorInt int onSurface,
                               @ColorInt int onSurfaceVariant, @ColorInt int primary,
                               @ColorInt int warm, @ColorInt int ground) {
        numeralsChoice = src.numeralsChoice;
        glass = false;
        bare = true;
        bareGround = ground;
        night = src.night;
        dark = src.dark;
        density = src.density;
        cornerRadiusPx = src.cornerRadiusPx;
        barRadiusPx = src.barRadiusPx;
        // Where the measured ink stays on the theme's side, the theme's card still stands for
        // the ground (the Clock's flip leaves take their finish from it). The measured ink holds
        // its contrast on the wallpaper with little to spare, so where it flipped, a container is
        // moved from the wallpaper away from it, never toward it.
        boolean flipped = isPale(onSurface) != isPale(src.onSurface);
        card = flipped ? ColorUtils.setAlphaComponent(ground, 255) : src.card;
        int away = isPale(onSurface) ? 0xFF000000 : 0xFFFFFFFF;
        container = flipped ? ColorUtils.blendARGB(card, away, BARE_CONTAINER_DEPTH)
            : src.container;
        containerHigh = flipped ? ColorUtils.blendARGB(card, away, BARE_CONTAINER_HIGH_DEPTH)
            : src.containerHigh;
        this.onSurface = onSurface;
        this.onSurfaceVariant = onSurfaceVariant;
        outlineVariant = src.outlineVariant;
        outline = src.outline;
        this.primary = primary;
        onPrimary = strongerOn(primary, src.onPrimary, src.onPrimaryContainer);
        primaryContainer = src.primaryContainer;
        onPrimaryContainer = src.onPrimaryContainer;
        tertiaryContainer = src.tertiaryContainer;
        onTertiaryContainer = src.onTertiaryContainer;
        error = src.error;
        done = src.done;
        this.warm = warm;
        ringInner = src.ringInner;
        face = src.face;
        sans = src.sans;
        sansMedium = src.sansMedium;
        sansBold = src.sansBold;
        mono = src.mono;
        monoMedium = src.monoMedium;
        numerals = src.numerals;
        nerd = src.nerd;
    }

    /**
     * {@code src} standing on a photo (the Layered photo's wallpaper clock): every ink role is
     * {@code ink} and every surface role {@code ground}, dark when the ink is the light side.
     */
    private BuiltinWidgetStyle(@NonNull BuiltinWidgetStyle src, @ColorInt int ink,
                               @ColorInt int ground) {
        numeralsChoice = src.numeralsChoice;
        glass = false;
        bare = true;
        bareGround = 0;
        dark = ColorUtils.calculateLuminance(ink) > ColorUtils.calculateLuminance(ground);
        night = dark;
        density = src.density;
        cornerRadiusPx = src.cornerRadiusPx;
        barRadiusPx = src.barRadiusPx;
        card = ground;
        container = ground;
        containerHigh = ground;
        onSurface = ink;
        onSurfaceVariant = ink;
        outlineVariant = ground;
        outline = ink;
        primary = ink;
        onPrimary = ground;
        primaryContainer = ground;
        onPrimaryContainer = ink;
        tertiaryContainer = ground;
        onTertiaryContainer = ink;
        error = src.error;
        done = src.done;
        warm = ink;
        ringInner = ground;
        face = ground;
        sans = src.sans;
        sansMedium = src.sansMedium;
        sansBold = src.sansBold;
        mono = src.mono;
        monoMedium = src.monoMedium;
        numerals = src.numerals;
        nerd = src.nerd;
    }

    /**
     * The widgets' look on a photo, for a clock face drawn into the wallpaper: {@code ink} for
     * every ink, {@code ground} (opaque) for every surface, the Flip's tiles included.
     */
    @NonNull public static BuiltinWidgetStyle onPhoto(@NonNull Context context, @ColorInt int ink,
                                                      @ColorInt int ground) {
        BuiltinWidgetStyle base = new BuiltinWidgetStyle(context, Numerals.SANS, false, null, 0f);
        return new BuiltinWidgetStyle(base, ink | 0xFF000000, ground | 0xFF000000);
    }

    /** The Material dark scheme's tone for each role a dark card re-tones. */
    public static final class DarkTones {
        private DarkTones() { }
        public static final double CARD = 12d;
        public static final double CONTAINER = 17d;
        public static final double CONTAINER_HIGH = 22d;
        /** The highest container (the Assistant page's model chip and code blocks). */
        public static final double CONTAINER_HIGHEST = 24d;
        public static final double ON_SURFACE = 90d;
        public static final double ON_SURFACE_VARIANT = 80d;
        public static final double OUTLINE_VARIANT = 30d;
        public static final double OUTLINE = 60d;
        public static final double PRIMARY = 80d;
        public static final double ON_PRIMARY = 20d;
        public static final double CONTAINER_ACCENT = 30d;
        public static final double ON_CONTAINER_ACCENT = 90d;
        public static final double ERROR = 80d;
    }

    /** {@code color} at HCT {@code tone}, its hue and chroma kept, opaque. */
    @ColorInt public static int atTone(@ColorInt int color, double tone) {
        int opaque = ColorUtils.setAlphaComponent(color, 255);
        return com.termux.app.theme.SchemeTone.toneShift(opaque,
            tone - com.termux.app.theme.SchemeTone.tone(opaque));
    }

    /** {@code base} at {@code weight} where the platform can vary it; {@code base} itself before 28. */
    @NonNull private static Typeface weighted(@NonNull Typeface base, int weight) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try { return Typeface.create(base, weight, false); } catch (RuntimeException ignored) { }
        }
        return weight >= 600 ? Typeface.create(base, Typeface.BOLD) : base;
    }

    private static boolean isDark(@ColorInt int onSurface) {
        return ColorUtils.calculateLuminance(onSurface) > 0.5;
    }

    /** Whether {@code context}'s theme is night, which forces the dark card ({@link #night}). */
    private static boolean isNight(@NonNull Context context) {
        return isDark(M3.onSurface(context));
    }

    /**
     * The card's colour on the side {@code dark} asks for, as {@link #onInk} draws it, glass or
     * not: for a surface that dresses like a widget (the page bar's pill) without a style.
     */
    @ColorInt public static int cardOn(@NonNull Context context, boolean dark) {
        return onSide(themeCard(context), DarkTones.CARD, dark && !isNight(context));
    }

    /** The card's weakest text ink (on-surface-variant) on {@link #cardOn}'s side. */
    @ColorInt public static int textInkOn(@NonNull Context context, boolean dark) {
        return onSide(M3.onSurfaceVariant(context), DarkTones.ON_SURFACE_VARIANT,
            dark && !isNight(context));
    }

    /** The card's accent (primary) on {@link #cardOn}'s side. */
    @ColorInt public static int primaryOn(@NonNull Context context, boolean dark) {
        return onSide(M3.primary(context), DarkTones.PRIMARY, dark && !isNight(context));
    }

    /** The theme's own card, opaque. */
    @ColorInt private static int themeCard(@NonNull Context context) {
        return ColorUtils.setAlphaComponent(M3.surfaceContainer(context), 255);
    }

    /** {@code color} moved to the dark card's {@code tone} when {@code shift}, else itself. */
    @ColorInt private static int onSide(@ColorInt int color, double tone, boolean shift) {
        return shift ? atTone(color, tone) : color;
    }

    /**
     * Resolves the style for the {@code numerals} choice, on the see-through card or not, with the
     * terminal's own monospace face when one is known, cut at the Look's Corners as stored now.
     */
    @NonNull public static BuiltinWidgetStyle resolve(@NonNull Context context,
                                                      @NonNull Numerals numerals, boolean glass,
                                                      @Nullable Typeface monoFace) {
        return new BuiltinWidgetStyle(context, numerals, glass, monoFace,
            lookCornerRadiusPx(context));
    }

    /** The Look's Corners in px, which every built-in widget's card is cut at. */
    public static float lookCornerRadiusPx(@NonNull Context context) {
        return com.termux.app.chrome.SheetLook.widgetCornersDp(
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(
                context, false)) * context.getResources().getDisplayMetrics().density;
    }

    /**
     * This look on the Look's glass ({@link BuiltinWidgetGlass}): the same numerals, scheme,
     * card side and faces. Itself when it already is glass; made once, so a re-dress with the
     * same answer keeps the same style and builds nothing again.
     */
    @NonNull public BuiltinWidgetStyle glassVariant(@NonNull Context context) {
        if (glass) return this;
        if (glassCache == null) glassCache = new BuiltinWidgetStyle(this, true, false);
        return glassCache;
    }

    /**
     * This look on the card the page's ink asks for: the dark card for the pale ink
     * ({@code paleInk}), the theme's own for the dark ink. Night forces the dark card whatever
     * the ink, so a night style is always itself. Made once per style.
     */
    @NonNull public BuiltinWidgetStyle onInk(boolean paleInk) {
        if (dark || !paleInk) return this;
        if (darkCache == null) darkCache = new BuiltinWidgetStyle(this, glass, true);
        return darkCache;
    }

    /**
     * This look drawn Bare (glossary: Bare): the same card side, scheme and faces, with the text
     * and accent inks the wallpaper behind the widget was measured to need. The last one asked
     * for is kept, so a re-dress with the same measurement keeps the same style and builds
     * nothing again.
     */
    @NonNull public BuiltinWidgetStyle bare(@ColorInt int onSurface, @ColorInt int onSurfaceVariant,
                                            @ColorInt int primary, @ColorInt int warm,
                                            @ColorInt int ground) {
        BuiltinWidgetStyle cached = bareCache;
        if (cached != null && cached.onSurface == onSurface
            && cached.onSurfaceVariant == onSurfaceVariant && cached.primary == primary
            && cached.warm == warm && cached.bareGround == ground) {
            return cached;
        }
        cached = new BuiltinWidgetStyle(this, onSurface, onSurfaceVariant, primary, warm, ground);
        bareCache = cached;
        return cached;
    }

    /** How far a flipped Bare container sits from the wallpaper's ground, away from the ink. */
    private static final float BARE_CONTAINER_DEPTH = 0.25f;
    private static final float BARE_CONTAINER_HIGH_DEPTH = 0.4f;

    /** Whether {@code color} is the pale side (it reads on a dark ground). */
    private static boolean isPale(@ColorInt int color) {
        return ColorUtils.calculateLuminance(ColorUtils.setAlphaComponent(color, 255)) > 0.18;
    }

    /** Whichever of {@code a} and {@code b} holds more contrast on {@code ground}. */
    @ColorInt static int strongerOn(@ColorInt int ground, @ColorInt int a, @ColorInt int b) {
        int opaque = ColorUtils.setAlphaComponent(ground, 255);
        return ColorUtils.calculateContrast(ColorUtils.setAlphaComponent(a, 255), opaque)
            >= ColorUtils.calculateContrast(ColorUtils.setAlphaComponent(b, 255), opaque) ? a : b;
    }

    public int dp(float value) { return Math.round(value * density); }

    /** True when the numerals are the terminal's mono, so a plan view drops tabular figures. */
    public boolean monoNumerals() { return numeralsChoice == Numerals.MONO; }
}
