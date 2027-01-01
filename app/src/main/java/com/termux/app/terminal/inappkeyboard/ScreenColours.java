package com.termux.app.terminal.inappkeyboard;

import android.graphics.Color;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.color.utilities.Hct;

/**
 * The colours the keyboard wears while it types into a Linux app's window: the bed carries on the
 * colour that fills the window, the keys are steps of that same colour, and Enter takes the
 * window's most vivid colour. Read from a small picture of the window
 * ({@code ILinuxWindows#followPicture}); pure, so a picture always gives the same colours.
 *
 * <p>The fill is the colour most of the picture is, its lower part counted twice: that is what
 * meets the keyboard. A very bright, very dark or middling fill is held to tones that leave the
 * keys and their legends room. Colours already worn stay while they still tell what the window
 * looks like: a tooltip over a gradient does not recolour the keyboard.
 */
@android.annotation.SuppressLint("RestrictedApi")
public final class ScreenColours {

    /** Cells of a 16-step cube a pixel is counted in: near colours fall together. */
    private static final int CELLS = 16 * 16 * 16;
    /** How far apart two colours may be, per channel, and still be the one that fills the window. */
    private static final int NEAR = 24;
    /** A pixel less colourful than this says nothing about the window's accent. */
    private static final double VIVID_CHROMA = 24d;
    /** Under this spread of its channels ({@link #spread}) no pixel is that colourful. */
    private static final int VIVID_SPREAD = 28;
    private static final int HUES = 24;
    /** The least share of the picture an accent covers: a few icons, not one stray pixel. */
    private static final double ACCENT_SHARE = 0.004d;
    /** A worn fill stays while it covers this much of what the picture's own fill does. */
    private static final double STAYS = 0.5d;

    /** How much more another accent has to show than the worn one to take its place. */
    private static final double OUTSHINES = 2d;

    /** A fill this light or lighter gives a light keyboard. */
    private static final double LIGHT_TONE = 55d;
    private static final double DARK_BED_MAX = 28d;
    private static final double DARK_BED_MIN = 5d;
    private static final double LIGHT_BED_MIN = 84d;
    private static final double LIGHT_BED_MAX = 94d;
    /** The bed is as colourful as the window, up to here: a neon wallpaper is not a neon keyboard. */
    private static final double BED_CHROMA_MAX = 36d;

    /** What the keyboard's card and the strip around it are filled with; opaque. */
    @ColorInt public final int bed;
    /** The hairline round the card. */
    @ColorInt public final int edge;
    /** What is drawn straight on the bed (the keyboard's handle); opaque. */
    @ColorInt public final int ink;
    /** What is pressed or chosen on it; opaque. */
    @ColorInt public final int accent;
    /** Whether the bed is a light one. */
    public final boolean light;
    @NonNull private final Hct mFill;
    @Nullable private final Hct mVivid;
    /** The Material roles the keys' palette is built from ({@code InAppKeyboardPaletteFactory}). */
    @NonNull private final int[] mRoles;

    /** The case of a screen effect these are the colours of; null for a window's. */
    @Nullable private final com.termux.app.chrome.RetroCase mCase;
    /** The plastic's own Opacity, percent ({@link com.termux.app.chrome.RetroCase#slab}); 100 for a window's colours. */
    private final int mPlasticPercent;

    /**
     * The colours of the equipment a screen effect dresses the chrome as: its plastic, keys and lamp, at
     * {@code opacityPercent} of the keyboard's own.
     */
    @NonNull
    public static ScreenColours of(@NonNull com.termux.app.chrome.RetroCase worn, int opacityPercent) {
        return new ScreenColours(worn, opacityPercent);
    }

    /** Whether these are a screen effect's case and not a window's colours. */
    public boolean isCase() {
        return mCase != null;
    }

    /** That case; null for a window's colours. */
    @Nullable
    public com.termux.app.chrome.RetroCase worn() {
        return mCase;
    }

    /**
     * How the case has its keys made; null for the theme's flat caps. They stand in the case's recess, but straight
     * on the slab of a {@code floating} card, whose edge is too near its keys for a rim round one.
     */
    @Nullable
    juloo.keyboard2.KeyDress keyDress(boolean floating) {
        com.termux.app.chrome.RetroCase worn = mCase;
        if (worn == null) return null;
        int well = floating ? 0 : laid(worn.well);
        switch (worn.finish) {
            case INK: return new juloo.keyboard2.KeyDress(juloo.keyboard2.KeyDress.Cut.RULED,
                worn.line, worn.lit, 1f, 4f, 0, 0, 0);
            case TFT: return new juloo.keyboard2.KeyDress(juloo.keyboard2.KeyDress.Cut.CELLS,
                worn.line, worn.litFoot, 1f, 2.5f, well, 0, 0);
            case STARFIELD: return new juloo.keyboard2.KeyDress(juloo.keyboard2.KeyDress.Cut.GLASS,
                worn.keyEdge, worn.litTo, worn.keySolid, 9f, well, 0, 0);
            default: return new juloo.keyboard2.KeyDress(juloo.keyboard2.KeyDress.Cut.RAISED,
                0, 0, 1f, 6f, well, worn.bedFoot, worn.bedEdge);
        }
    }

    /** What is printed over the keys themselves: a pale case's are pale however its slab is printed. */
    @ColorInt
    int inkOverKeys() {
        return mCase != null && mCase.light ? mCase.letter : ink;
    }

    /** {@link #bed} as it is laid over the keyboard's own glass: see-through as far as the plastic is. */
    @ColorInt
    int bedLaid() {
        return laid(bed);
    }

    /** {@code colour} as see-through as the plastic is. */
    @ColorInt
    private int laid(@ColorInt int colour) {
        return androidx.core.graphics.ColorUtils.setAlphaComponent(colour,
            Math.round((colour >>> 24) * com.termux.app.chrome.RetroCase.slab(mPlasticPercent)));
    }

    private ScreenColours(@NonNull com.termux.app.chrome.RetroCase worn, int opacityPercent) {
        mPlasticPercent = Math.max(0, Math.min(100, opacityPercent));
        mFill = Hct.fromInt(worn.bed);
        mVivid = Hct.fromInt(worn.lit);
        light = worn.light;
        mCase = worn;
        bed = worn.bed;
        edge = worn.bedEdge;
        ink = worn.ink;
        accent = worn.lit;
        // A key that is down or stays on (Shift) takes some of the light; a raised one sinks as well.
        int down = androidx.core.graphics.ColorUtils.blendARGB(worn.key, worn.lit, 0.24f);
        mRoles = InAppKeyboardPaletteFactory.roles(worn.bed, worn.functionKey, worn.key, worn.key, down,
            worn.letter, worn.dim, worn.enter, worn.lit, worn.keyFoot, worn.bed, worn.bed, worn.key,
            worn.enterInk, worn.letter);
    }

    private ScreenColours(@NonNull Hct fill, @Nullable Hct vivid, boolean light) {
        mCase = null;
        mPlasticPercent = 100;
        mFill = fill;
        mVivid = vivid;
        this.light = light;
        double hue = fill.getHue();
        double chroma = Math.min(BED_CHROMA_MAX, fill.getChroma());
        double tone = fill.getTone();
        double at = light ? clamp(tone, LIGHT_BED_MIN, LIGHT_BED_MAX) : clamp(tone, DARK_BED_MIN, DARK_BED_MAX);
        // Steps away from the bed, toward white on both: a light keyboard's letters are its lightest keys.
        double key = light ? Math.min(100d, at + 7d) : at + 13d;
        double function = light ? at - 6d : at + 7d;
        double accentHue = vivid == null ? hue : vivid.getHue();
        double accentChroma = vivid == null ? Math.min(chroma, 16d) : Math.min(64d, vivid.getChroma());
        double inkChroma = Math.min(chroma, 8d);
        bed = tone(hue, chroma, at);
        edge = (light ? 0x40000000 : 0x66000000) | (tone(hue, inkChroma, light ? 30d : 90d) & 0x00FFFFFF);
        mRoles = InAppKeyboardPaletteFactory.roles(
            bed,
            tone(hue, chroma, function),
            tone(accentHue, accentChroma * 0.5d, light ? 86d : 32d),
            tone(hue, chroma, key),
            tone(accentHue, accentChroma, light ? 84d : 36d),
            tone(hue, inkChroma, light ? 12d : 93d),
            tone(hue, inkChroma, light ? 36d : 78d),
            light ? vividest(accentHue, accentChroma, 38d, 50d) : vividest(accentHue, accentChroma, 56d, 74d),
            tone(accentHue, accentChroma * 0.6d, light ? 40d : 78d),
            tone(hue, chroma, light ? at - 16d : at + 22d),
            tone(hue, chroma, light ? at - 3d : at + 4d),
            bed,
            tone(hue, chroma, key),
            tone(accentHue, inkChroma, light ? 99d : 8d),
            tone(accentHue, inkChroma, light ? 12d : 93d));
        ink = mRoles[InAppKeyboardPaletteFactory.ROLE_ON_SURFACE];
        accent = mRoles[InAppKeyboardPaletteFactory.ROLE_PRIMARY];
    }

    /**
     * These colours for a keyboard whose theme is {@code theme}: one chosen Light or Dark stays so,
     * in the window's hue; System goes with the window.
     */
    @NonNull
    ScreenColours in(@Nullable String theme) {
        boolean wants = "light".equals(theme) || (!"dark".equals(theme) && isLight(mFill));
        return wants == light ? this : new ScreenColours(mFill, mVivid, wants);
    }

    private static boolean isLight(@NonNull Hct fill) {
        return fill.getTone() >= LIGHT_TONE;
    }

    /** {@link #of(int, int, int[], ScreenColours)} of a window seen for the first time. */
    @Nullable
    public static ScreenColours of(int width, int height, @NonNull int[] argb) {
        return of(width, height, argb, null);
    }

    /**
     * The colours of {@code argb}, {@code width} pixels a row; null for a picture with nothing in
     * it (empty, or all see-through). {@code before}, the window's colours so far, is given back
     * while its fill and its accent still stand in the picture, and no other accent shows much more.
     */
    @Nullable
    public static ScreenColours of(int width, int height, @NonNull int[] argb, @Nullable ScreenColours before) {
        if (width <= 0 || height <= 0 || argb.length < width * height) return null;
        int[] counts = new int[CELLS];
        long total = 0;
        int most = -1;
        for (int y = 0; y < height; y++) {
            int weight = weight(y, height);
            for (int x = 0; x < width; x++) {
                int colour = argb[y * width + x];
                if (Color.alpha(colour) < 128) continue;
                int cell = cell(colour);
                counts[cell] += weight;
                total += weight;
                if (most < 0 || counts[cell] > counts[most]) most = cell;
            }
        }
        if (most < 0) return null;
        int fill = fill(width, height, argb, fill(width, height, argb, middle(most)));
        boolean stays = before != null && covers(width, height, argb, before.mFill.toInt())
            >= STAYS * covers(width, height, argb, fill);
        if (stays) fill = before.mFill.toInt();
        Hct vivid = vivid(width, height, argb, fill, total);
        Hct worn = stays ? before.mVivid : null;
        if (worn != null && covers(width, height, argb, worn.toInt()) >= total * ACCENT_SHARE / 2d
            && (vivid == null || shows(width, height, argb, vivid) <= OUTSHINES * shows(width, height, argb, worn)))
            return before;
        Hct hct = Hct.fromInt(fill);
        return new ScreenColours(hct, vivid, isLight(hct));
    }

    /** How much an accent shows: the picture it covers, weighed by how vivid it is. */
    private static double shows(int width, int height, @NonNull int[] argb, @NonNull Hct accent) {
        return covers(width, height, argb, accent.toInt()) * accent.getChroma();
    }

    /** The mean of the pixels near {@code seed}: the fill as it looks, a gradient's middle. */
    @ColorInt
    private static int fill(int width, int height, @NonNull int[] argb, @ColorInt int seed) {
        long r = 0, g = 0, b = 0, n = 0;
        for (int y = 0; y < height; y++) {
            int weight = weight(y, height);
            for (int x = 0; x < width; x++) {
                int colour = argb[y * width + x];
                if (Color.alpha(colour) < 128 || !near(colour, seed)) continue;
                r += (long) weight * Color.red(colour);
                g += (long) weight * Color.green(colour);
                b += (long) weight * Color.blue(colour);
                n += weight;
            }
        }
        return n == 0 ? seed : Color.rgb((int) (r / n), (int) (g / n), (int) (b / n));
    }

    /** How much of the picture is near {@code colour}, weighed as {@link #weight}. */
    private static long covers(int width, int height, @NonNull int[] argb, @ColorInt int colour) {
        long n = 0;
        for (int y = 0; y < height; y++) {
            int weight = weight(y, height);
            for (int x = 0; x < width; x++) {
                int at = argb[y * width + x];
                if (Color.alpha(at) >= 128 && near(at, colour)) n += weight;
            }
        }
        return n;
    }

    /**
     * The most vivid colour beside the fill, weighed by how much of the picture it covers. Each
     * cell of near colours is judged by its strongest pixel, so a picture costs as many
     * conversions as it has colours, not pixels.
     */
    @Nullable
    private static Hct vivid(int width, int height, @NonNull int[] argb, @ColorInt int fill, long total) {
        int[] weights = new int[CELLS];
        int[] strongest = new int[CELLS];
        for (int y = 0; y < height; y++) {
            int weight = weight(y, height);
            for (int x = 0; x < width; x++) {
                int colour = argb[y * width + x];
                if (Color.alpha(colour) < 128 || spread(colour) < VIVID_SPREAD || near(colour, fill)) continue;
                int cell = cell(colour);
                weights[cell] += weight;
                if (weights[cell] == weight || spread(colour) > spread(strongest[cell])) strongest[cell] = colour;
            }
        }
        double[] score = new double[HUES];
        double[] covers = new double[HUES];
        Hct[] best = new Hct[HUES];
        for (int cell = 0; cell < CELLS; cell++) {
            if (weights[cell] == 0) continue;
            Hct hct = Hct.fromInt(strongest[cell]);
            if (hct.getChroma() < VIVID_CHROMA) continue;
            int hue = Math.min(HUES - 1, (int) (hct.getHue() * HUES / 360d));
            score[hue] += weights[cell] * hct.getChroma();
            covers[hue] += weights[cell];
            if (best[hue] == null || hct.getChroma() > best[hue].getChroma()) best[hue] = hct;
        }
        int top = -1;
        for (int h = 0; h < HUES; h++) {
            if (covers[h] >= Math.max(1d, total * ACCENT_SHARE) && (top < 0 || score[h] > score[top])) top = h;
        }
        if (top >= 0) return best[top];
        // One colour all over: its own, when it is one.
        Hct own = Hct.fromInt(fill);
        return own.getChroma() >= VIVID_CHROMA ? own : null;
    }

    /** How far a colour is from grey, cheaply: its strongest channel over its weakest. */
    private static int spread(@ColorInt int c) {
        int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
        return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
    }

    /** What the palette factory builds the keys from, at the user's key opacity. */
    @NonNull
    InAppKeyboardPaletteFactory.GlassInputs inputs(int keyOpacityPercent, float density, double contrast) {
        return new InAppKeyboardPaletteFactory.GlassInputs("system",
            com.termux.app.chrome.GlassLook.SCHEME, new int[] {bed}, mCase != null
                ? Math.round(100f * com.termux.app.chrome.RetroCase.keyboardKey(mPlasticPercent)) : keyOpacityPercent,
            InAppKeyboardPaletteFactory.TONE_ANY, !light, density, bed, mRoles, true,
            mCase == null ? 0 : mCase.functionInk, contrast);
    }

    /** Whether {@code other} looks the same: the picture moved, the colours did not. */
    public boolean looksLike(@Nullable ScreenColours other) {
        return other != null && light == other.light && java.util.Objects.equals(mCase, other.mCase)
            && mPlasticPercent == other.mPlasticPercent && close(bed, other.bed)
            && close(accent, other.accent);
    }

    private static boolean close(@ColorInt int a, @ColorInt int b) {
        return Math.abs(Color.red(a) - Color.red(b)) <= 8 && Math.abs(Color.green(a) - Color.green(b)) <= 8
            && Math.abs(Color.blue(a) - Color.blue(b)) <= 8;
    }

    private static int weight(int y, int height) {
        return y * 3 >= height * 2 ? 2 : 1;
    }

    private static int cell(@ColorInt int c) {
        return (Color.red(c) >> 4) << 8 | (Color.green(c) >> 4) << 4 | Color.blue(c) >> 4;
    }

    @ColorInt
    private static int middle(int cell) {
        return Color.rgb((cell >> 8) * 16 + 8, (cell >> 4 & 15) * 16 + 8, (cell & 15) * 16 + 8);
    }

    private static boolean near(@ColorInt int a, @ColorInt int b) {
        return Math.abs(Color.red(a) - Color.red(b)) <= NEAR && Math.abs(Color.green(a) - Color.green(b)) <= NEAR
            && Math.abs(Color.blue(a) - Color.blue(b)) <= NEAR;
    }

    /**
     * {@code hue} at the tone between {@code low} and {@code high} that shows most of
     * {@code chroma}: a blue is itself darker than a yellow is.
     */
    @ColorInt
    private static int vividest(double hue, double chroma, double low, double high) {
        Hct best = null;
        for (double tone = low; tone <= high; tone += 3d) {
            Hct at = Hct.from(hue, chroma, tone);
            if (best == null || at.getChroma() > best.getChroma() + 0.5d) best = at;
        }
        return best.toInt();
    }

    @ColorInt
    private static int tone(double hue, double chroma, double tone) {
        return Hct.from(hue, chroma, clamp(tone, 0d, 100d)).toInt();
    }

    private static double clamp(double v, double low, double high) {
        return Math.max(low, Math.min(high, v));
    }
}
