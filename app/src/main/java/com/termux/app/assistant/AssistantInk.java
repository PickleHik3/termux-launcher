package com.termux.app.assistant;

import android.graphics.Color;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.app.chrome.ChromeInk;
import com.termux.app.chrome.OnGlass;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetStyle;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetStyle.DarkTones;

/**
 * The Assistant page's ink, by the legibility contract (ADR 0014) the way a Home widget's card
 * takes it: the pane's roles are on the page's one ink polarity (the dark side when the chrome
 * draws pale ink, or when the theme is night), and the pane lays a veil of its own colour over
 * the glass, at the smallest alpha that holds its weakest text to the body target and its accent
 * to the graphic target over what is under it ({@link OnGlass#resolveWidget}). The bubbles and the
 * composer are opaque and keep their own on-colours on that side.
 *
 * <p>Pure and context free; the page asks the chrome's memoised widget band
 * ({@code WidgetInkSource#widgetInk}), which runs the same resolution.</p>
 */
final class AssistantInk {

    private AssistantInk() {
    }

    /** Whether the pane wears the dark side: the theme's night, or the chrome's pale ink. */
    static boolean darkSide(@NonNull AssistantUi.Palette theme,
                            @Nullable ChromeInk.Polarity polarity) {
        return isNight(theme) || polarity == ChromeInk.Polarity.PALE_INK;
    }

    /** Whether the theme's own palette is a dark one: its on-surface ink is the light one. */
    static boolean isNight(@NonNull AssistantUi.Palette theme) {
        return ColorUtils.calculateLuminance(OnGlass.opaque(theme.onSurface)) > 0.5;
    }

    /**
     * {@code theme} on the side asked for: itself for the light side or a palette that is already
     * dark; otherwise every role re-toned to the Material dark scheme's tone for it, hue and chroma
     * kept, as a widget's dark card is ({@link BuiltinWidgetStyle#atTone}).
     */
    @NonNull
    static AssistantUi.Palette onSide(@NonNull AssistantUi.Palette theme, boolean dark) {
        if (!dark || isNight(theme)) return theme;
        AssistantUi.Palette p = new AssistantUi.Palette();
        p.surface = BuiltinWidgetStyle.atTone(theme.surface, DarkTones.CARD);
        p.surfaceHigh = BuiltinWidgetStyle.atTone(theme.surfaceHigh, DarkTones.CONTAINER_HIGH);
        p.surfaceHighest = BuiltinWidgetStyle.atTone(theme.surfaceHighest, DarkTones.CONTAINER_HIGHEST);
        p.onSurface = BuiltinWidgetStyle.atTone(theme.onSurface, DarkTones.ON_SURFACE);
        p.onSurfaceVariant = BuiltinWidgetStyle.atTone(theme.onSurfaceVariant, DarkTones.ON_SURFACE_VARIANT);
        p.primary = BuiltinWidgetStyle.atTone(theme.primary, DarkTones.PRIMARY);
        p.onPrimary = BuiltinWidgetStyle.atTone(theme.onPrimary, DarkTones.ON_PRIMARY);
        p.primaryContainer = BuiltinWidgetStyle.atTone(theme.primaryContainer, DarkTones.CONTAINER_ACCENT);
        p.onPrimaryContainer = BuiltinWidgetStyle.atTone(theme.onPrimaryContainer, DarkTones.ON_CONTAINER_ACCENT);
        p.secondaryContainer = BuiltinWidgetStyle.atTone(theme.secondaryContainer, DarkTones.CONTAINER_ACCENT);
        p.onSecondaryContainer = BuiltinWidgetStyle.atTone(theme.onSecondaryContainer, DarkTones.ON_CONTAINER_ACCENT);
        p.outline = BuiltinWidgetStyle.atTone(theme.outline, DarkTones.OUTLINE);
        p.outlineVariant = BuiltinWidgetStyle.atTone(theme.outlineVariant, DarkTones.OUTLINE_VARIANT);
        p.error = BuiltinWidgetStyle.atTone(theme.error, DarkTones.ERROR);
        p.errorContainer = BuiltinWidgetStyle.atTone(theme.errorContainer, DarkTones.CONTAINER_ACCENT);
        p.onErrorContainer = BuiltinWidgetStyle.atTone(theme.onErrorContainer, DarkTones.ON_CONTAINER_ACCENT);
        p.success = theme.success;
        p.grounds(true);
        return p;
    }

    /**
     * {@code dark}, a dark palette, as the screen of {@code effect} shows it: a CRT's phosphor takes every role the way
     * it takes a pane's picture ({@link com.termux.app.terminal.PaneRetroEffect}), and on a screen that keeps its
     * colours what is lit is lit as the controls beside the page are.
     */
    @NonNull
    static AssistantUi.Palette onScreen(@NonNull AssistantUi.Palette dark, @NonNull com.termux.app.chrome.PageEffect effect) {
        com.termux.app.chrome.RetroCase worn = effect.worn;
        if (effect.isNone() || worn == null) return dark;
        AssistantUi.Palette p = new AssistantUi.Palette();
        float[] tint = effect.style.tint();
        boolean keeps = effect.style.keepsColour();
        p.surface = phosphor(dark.surface, tint, keeps);
        p.surfaceHigh = phosphor(dark.surfaceHigh, tint, keeps);
        p.surfaceHighest = phosphor(dark.surfaceHighest, tint, keeps);
        p.onSurface = phosphor(dark.onSurface, tint, keeps);
        p.onSurfaceVariant = phosphor(dark.onSurfaceVariant, tint, keeps);
        p.outline = phosphor(dark.outline, tint, keeps);
        p.outlineVariant = phosphor(dark.outlineVariant, tint, keeps);
        p.error = phosphor(dark.error, tint, keeps);
        p.errorContainer = phosphor(dark.errorContainer, tint, keeps);
        p.onErrorContainer = phosphor(dark.onErrorContainer, tint, keeps);
        p.success = phosphor(dark.success, tint, keeps);
        p.bubble = phosphor(dark.bubble, tint, keeps);
        p.stepLook = phosphor(dark.stepLook, tint, keeps);
        p.stepOwn = phosphor(dark.stepOwn, tint, keeps);
        p.stepOwnInk = phosphor(dark.stepOwnInk, tint, keeps);
        p.stepLose = phosphor(dark.stepLose, tint, keeps);
        p.stepLoseInk = phosphor(dark.stepLoseInk, tint, keeps);
        p.onStepLose = phosphor(dark.onStepLose, tint, keeps);
        if (tint[3] > 0f && !keeps) {
            p.primary = phosphor(dark.primary, tint, keeps);
            p.onPrimary = phosphor(dark.onPrimary, tint, keeps);
            p.primaryContainer = phosphor(dark.primaryContainer, tint, keeps);
            p.onPrimaryContainer = phosphor(dark.onPrimaryContainer, tint, keeps);
            p.secondaryContainer = phosphor(dark.secondaryContainer, tint, keeps);
            p.onSecondaryContainer = phosphor(dark.onSecondaryContainer, tint, keeps);
            return p;
        }
        p.primary = worn.lit;
        p.onPrimary = onAccent(worn.lit);
        // The page is the tube, charcoal round it in every control style: a pale slab's print is dark, and so is not the page's.
        com.termux.app.chrome.RetroCase tube = worn.frame == null ? worn : worn.frame;
        p.primaryContainer = p.secondaryContainer = ColorUtils.blendARGB(OnGlass.opaque(tube.bed), worn.litTo, 0.2f);
        p.onPrimaryContainer = p.onSecondaryContainer = tube.ink;
        return p;
    }

    /** The least of the dark card's 255 that lies over light glass under an effect: grey, a screen looks switched on in daylight. */
    private static final int SCREEN_VEIL = 204;

    /** {@code fill}, the veil the words need, as deep as a dark screen wants it over a light theme's glass. */
    @ColorInt
    static int screenVeil(@ColorInt int fill, @ColorInt int card) {
        return ColorUtils.setAlphaComponent(OnGlass.opaque(card), Math.max(SCREEN_VEIL, Color.alpha(fill)));
    }

    /** {@code colour} on a tube of {@code tint} ({@link com.termux.app.terminal.PaneRetroStyle#tint}); {@code keeps}, one that leaves a colour of its own. */
    @ColorInt
    static int phosphor(@ColorInt int colour, @NonNull float[] tint, boolean keeps) {
        if (tint[3] <= 0f) return colour;
        float r = Color.red(colour) / 255f, g = Color.green(colour) / 255f, b = Color.blue(colour) / 255f;
        float most = Math.max(r, Math.max(g, b)), least = Math.min(r, Math.min(g, b));
        float saturation = most <= 0f ? 0f : (most - least) / most;
        float t = Math.max(0f, Math.min(1f, (saturation - 0.15f) / 0.35f));
        float takes = tint[3] * (keeps ? 1f - t * t * (3f - 2f * t) : 1f);
        float lit = 1.25f * 0.5f * (most + 0.299f * r + 0.587f * g + 0.114f * b);
        return Color.argb(Color.alpha(colour), channel(r, lit * tint[0], takes), channel(g, lit * tint[1], takes),
            channel(b, lit * tint[2], takes));
    }

    private static int channel(float own, float lit, float takes) {
        return Math.round(255f * Math.max(0f, Math.min(1f, own + (lit - own) * takes)));
    }

    /** A dark ink on a light {@code accent} and the other way round, of the accent's own hue. */
    @ColorInt
    private static int onAccent(@ColorInt int accent) {
        boolean light = ColorUtils.calculateLuminance(OnGlass.opaque(accent)) > 0.35;
        return ColorUtils.blendARGB(OnGlass.opaque(accent), light ? Color.BLACK : Color.WHITE, 0.82f);
    }

    /**
     * {@code theme} for what stands on a bar: that one's {@code ink} for the words and its {@code accent}, and
     * the roles that are neither on the side the ink is for.
     */
    @NonNull
    static AssistantUi.Palette onBar(@NonNull AssistantUi.Palette theme, @ColorInt int ink, @ColorInt int accent) {
        boolean pale = ColorUtils.calculateLuminance(OnGlass.opaque(ink)) > 0.5;
        AssistantUi.Palette p = new AssistantUi.Palette();
        p.onSurface = ink;
        p.onSurfaceVariant = ColorUtils.setAlphaComponent(ink, 184);
        p.primary = accent;
        p.onPrimary = onAccent(accent);
        p.outline = ColorUtils.setAlphaComponent(ink, 110);
        p.outlineVariant = ColorUtils.setAlphaComponent(ink, 56);
        p.surface = p.surfaceHigh = p.surfaceHighest = ColorUtils.setAlphaComponent(ink, 26);
        p.primaryContainer = p.secondaryContainer = ColorUtils.setAlphaComponent(ink, 36);
        p.onPrimaryContainer = p.onSecondaryContainer = ink;
        p.error = BuiltinWidgetStyle.atTone(theme.error, pale ? DarkTones.ERROR : 40);
        p.errorContainer = p.secondaryContainer;
        p.onErrorContainer = ink;
        p.success = pale ? theme.success : BuiltinWidgetStyle.atTone(theme.success, 40);
        p.bubble = p.stepLook = p.surface;
        p.marks(pale);
        return p;
    }

    /**
     * The pane's answer over {@code under} (the wallpaper under the launcher's dim, opaque): the
     * veil of the pane's own colour over {@code body} (the glass's tint, alpha included) that holds
     * the palette's weakest text and its accent to {@code textTarget} and {@code graphicTarget}.
     * What {@code WidgetInkSource#widgetInk} answers, memoised, for the page's rect.
     */
    @NonNull
    static OnGlass.Resolution resolve(@ColorInt int under, @ColorInt int body,
                                      @NonNull AssistantUi.Palette palette, double textTarget,
                                      double graphicTarget) {
        return OnGlass.resolveWidget(under, body, palette.onSurfaceVariant, textTarget,
            palette.primary, graphicTarget, veilColor(palette));
    }

    /** The colour the veil moves toward: the pane's own, surfaceContainerHigh on its side. */
    @ColorInt
    static int veilColor(@NonNull AssistantUi.Palette palette) {
        return OnGlass.opaque(palette.surfaceHigh);
    }

    /** Whether two palettes draw the same, so a re-dress with the same answer rebinds nothing. */
    static boolean same(@Nullable AssistantUi.Palette a, @Nullable AssistantUi.Palette b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        return a.surface == b.surface && a.surfaceHigh == b.surfaceHigh
            && a.surfaceHighest == b.surfaceHighest && a.onSurface == b.onSurface
            && a.onSurfaceVariant == b.onSurfaceVariant && a.primary == b.primary
            && a.onPrimary == b.onPrimary && a.primaryContainer == b.primaryContainer
            && a.onPrimaryContainer == b.onPrimaryContainer
            && a.secondaryContainer == b.secondaryContainer
            && a.onSecondaryContainer == b.onSecondaryContainer && a.outline == b.outline
            && a.outlineVariant == b.outlineVariant && a.error == b.error
            && a.errorContainer == b.errorContainer && a.onErrorContainer == b.onErrorContainer
            && a.success == b.success && a.plain == b.plain;
    }

    /**
     * Keeps the bubbles' fills apart from the solid {@code card} they stand on: a role equal to the
     * card (a black theme, or a Material You scheme that gives two containers one tone) steps
     * toward the on-surface ink, so a bubble never vanishes into the card. Changes {@code palette}
     * in place; the page reads a fresh one for every dress pass.
     */
    static void apart(@NonNull AssistantUi.Palette palette, @ColorInt int card) {
        int ground = OnGlass.opaque(card);
        if (OnGlass.opaque(palette.surfaceHigh) == ground) {
            palette.surfaceHigh = ColorUtils.blendARGB(palette.surfaceHigh, palette.onSurface, STEP);
        }
        if (OnGlass.opaque(palette.surfaceHighest) == ground
                || OnGlass.opaque(palette.surfaceHighest) == OnGlass.opaque(palette.surfaceHigh)) {
            palette.surfaceHighest = ColorUtils.blendARGB(palette.surfaceHighest,
                palette.onSurface, 2 * STEP);
        }
    }

    /** How far a role steps toward the ink to leave the card (a tenth of the way). */
    private static final float STEP = 0.1f;

    /** What the page lays over the blurred wallpaper: deeper than its cards on the dark side, near white on the light one. */
    private static final double SCRIM_DARK = 4d, SCRIM_LIGHT = 97d;
    /** The least of it, of 255, at the top, a little under the middle and at the foot. */
    private static final int[] SCRIM_DARK_ALPHAS = {158, 128, 168}, SCRIM_LIGHT_ALPHAS = {214, 204, 209};

    @ColorInt
    static int scrim(@NonNull AssistantUi.Palette palette) {
        return BuiltinWidgetStyle.atTone(palette.surface, AssistantGlass.isDark(palette) ? SCRIM_DARK : SCRIM_LIGHT);
    }

    /** What darkens the page under a card, on both sides: the page's hue, near black. */
    @ColorInt
    static int shade(@NonNull AssistantUi.Palette palette) {
        boolean dark = AssistantGlass.isDark(palette);
        return ColorUtils.setAlphaComponent(BuiltinWidgetStyle.atTone(palette.surface, dark ? 1d : 13d), dark ? 140 : 72);
    }

    /** What stands on it reads this much of it: its least. */
    static int scrimAlpha(boolean dark) {
        return dark ? SCRIM_DARK_ALPHAS[1] : SCRIM_LIGHT_ALPHAS[1];
    }

    /** {@code colour} from the screen's top to its foot, never less than {@code least} of 255 of it. */
    @NonNull
    static android.graphics.drawable.Drawable scrim(@ColorInt int colour, boolean dark, int least) {
        int[] alphas = dark ? SCRIM_DARK_ALPHAS : SCRIM_LIGHT_ALPHAS;
        int top = Math.max(least, alphas[0]), middle = Math.max(least, alphas[1]), foot = Math.max(least, alphas[2]);
        // The middle stands three fifths down. Android 9 has no way to say where a colour stands, so there is one at each fifth.
        int[] colours = {top, (2 * top + middle) / 3, (top + 2 * middle) / 3, middle, (middle + foot) / 2, foot};
        for (int i = 0; i < colours.length; i++) colours[i] = ColorUtils.setAlphaComponent(colour, colours[i]);
        android.graphics.drawable.GradientDrawable ground = new android.graphics.drawable.GradientDrawable();
        ground.setOrientation(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM);
        ground.setColors(colours);
        return ground;
    }

    /** No veil: what a pane with no glass, or nothing to measure, lays. */
    static final int NO_VEIL = Color.TRANSPARENT;
}
