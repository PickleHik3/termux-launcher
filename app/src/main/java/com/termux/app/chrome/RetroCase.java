package com.termux.app.chrome;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.app.terminal.PaneRetroStyle;

/**
 * What the chrome is made of while a screen effect is on, as colours: the Dock, the top row, the
 * keyboard, the command palette and the panes' cabinets (ADR 0077). A CRT's comes in the control style
 * the user picked, lit in its phosphor; the TFT and Starfield each have their own. The colours are the
 * equipment's, not the theme's: one effect in one style is always the same case. Pure;
 * {@link RetroCaseSkin} draws with it.
 */
public final class RetroCase {

    /** What the case is made of, which says how {@link RetroCaseSkin} draws its pieces. */
    public enum Finish {
        /** Charcoal: raised caps, bare tools, recesses that glow. */
        GRAPHITE("graphite"),
        /** Black glass: no caps, fine rules and glowing print. */
        INK("ink"),
        /** Pale plastic: warm caps and dark tool keys. */
        STONE("stone"),
        /** The TFT's: a fine matrix and square outlined cells. */
        TFT(null),
        /** Starfield's: night colours, light gathered at opposite corners. */
        STARFIELD(null);

        /** The id a CRT's control style is stored by; null for a finish an effect brings with it. */
        @Nullable public final String id;

        Finish(@Nullable String id) {
            this.id = id;
        }

        /** The control style stored as {@code id}; Graphite for one not known. */
        @NonNull
        public static Finish ofControls(@Nullable String id) {
            for (Finish finish : values()) if (finish.id != null && finish.id.equals(id)) return finish;
            return GRAPHITE;
        }
    }

    @NonNull public final Finish finish;
    /** The slab, the light on its top edge and its shaded foot; opaque. */
    @ColorInt public final int bed;
    @ColorInt public final int bedEdge;
    @ColorInt public final int bedFoot;
    /** The recess the apps stand in; 0 for none. */
    @ColorInt public final int well;
    /** A cap: a chip of the palette and a letter key; the light on its top edge and its foot. */
    @ColorInt public final int key;
    @ColorInt public final int keyEdge;
    @ColorInt public final int keyFoot;
    /** The cap of a key that types no letter. */
    @ColorInt public final int functionKey;
    /** The cap a tool of the Dock stands on, 0 for a bare glyph, and what is printed there. */
    @ColorInt public final int tool;
    @ColorInt public final int toolInk;
    /** What is printed on the slab, on a letter key and on one that types no letter; and quieter print. */
    @ColorInt public final int ink;
    @ColorInt public final int letter;
    @ColorInt public final int functionInk;
    @ColorInt public final int dim;
    /** Words on the slab, the palette's between its chips, and quieter ones: a letter key's print, but on a thin pale slab. */
    @ColorInt public final int words;
    @ColorInt public final int quiet;
    /** The light: a tool that is on, a dot, the pane in use. Its other end where it is a gradient, and its foot. */
    @ColorInt public final int lit;
    @ColorInt public final int litTo;
    @ColorInt public final int litFoot;
    /** What is printed on a tool that is on. */
    @ColorInt public final int toolLitInk;
    /** The dark rim a light is set in on a pale slab, where its glow alone is nearly the slab's own; 0 on dark. */
    @ColorInt public final int litRim;
    /** A light that is off. */
    @ColorInt public final int unlit;
    /** Enter and the palette's picked chip, and what is printed on them. */
    @ColorInt public final int enter;
    @ColorInt public final int enterInk;
    /** The workspace in front, and what is printed on it. */
    @ColorInt public final int mark;
    @ColorInt public final int markInk;
    /** The line round a piece or between two; 0 for none. */
    @ColorInt public final int line;
    /** The dark line where a screen meets its cabinet. */
    @ColorInt public final int seam;
    /** The glass of a small display, 0 where a reading glows on the slab, and what glows on it. */
    @ColorInt public final int display;
    @ColorInt public final int displayInk;
    /** The glass the search is typed on, and the line round it; 0 for none. */
    @ColorInt public final int entry;
    @ColorInt public final int entryLine;
    /** Whether the slab is a pale one. */
    public final boolean light;
    /** How solid a cap is on its slab: under 1 what the slab shows comes through. */
    public final float keySolid;
    /** The case the panes' cabinets are made of; null where a pane keeps its own glass. */
    @Nullable public final RetroCase frame;

    /** The phosphors' light. An untinted tube is lit as an amber one. */
    private static final int AMBER = 0xFFFFB434;
    private static final int GREEN = 0xFF76EF96;
    private static final int ON_LIGHT = 0xFF101619;

    private RetroCase(@NonNull Colours c, @Nullable RetroCase frame) {
        finish = c.finish;
        bed = c.bed;
        bedEdge = c.bedEdge;
        bedFoot = c.bedFoot;
        well = c.well;
        key = c.key;
        keyEdge = c.keyEdge;
        keyFoot = c.keyFoot;
        functionKey = c.functionKey;
        tool = c.tool;
        toolInk = c.toolInk;
        ink = c.ink;
        letter = c.letter;
        functionInk = c.functionInk;
        dim = c.dim;
        words = c.words == 0 ? c.letter : c.words;
        quiet = c.quiet == 0 ? c.dim : c.quiet;
        lit = c.lit;
        litTo = c.litTo;
        litFoot = c.litFoot;
        toolLitInk = c.toolLitInk;
        litRim = c.litRim;
        unlit = c.unlit;
        enter = c.enter;
        enterInk = c.enterInk;
        mark = c.mark;
        markInk = c.markInk;
        line = c.line;
        seam = c.seam;
        display = c.display;
        displayInk = c.displayInk;
        entry = c.entry;
        entryLine = c.entryLine;
        light = c.light;
        keySolid = c.keySolid;
        this.frame = frame;
    }

    /**
     * The case for {@code style}: a CRT's in {@code controls}, the TFT's and Starfield's in their own finish;
     * null for no effect. The Material CRT is lit in its phosphor, made of {@code materialPrimary}.
     */
    @Nullable
    public static RetroCase of(@NonNull PaneRetroStyle style, @NonNull Finish controls, @ColorInt int materialPrimary) {
        if (style == PaneRetroStyle.NONE) return null;
        if (style == PaneRetroStyle.TFT) return new RetroCase(tft(), null);
        if (style == PaneRetroStyle.STARFIELD) return new RetroCase(starfield(), null);
        int light = lightOf(style, materialPrimary);
        // The cabinets stay charcoal in every control style: they are the screens' own.
        RetroCase graphite = new RetroCase(graphite(light), null);
        return new RetroCase(controls == Finish.INK ? ink(light) : controls == Finish.STONE ? stone(light)
            : graphite(light), graphite);
    }

    /** What a CRT of {@code style} is lit in; opaque. */
    @ColorInt
    public static int lightOf(@NonNull PaneRetroStyle style, @ColorInt int materialPrimary) {
        if (style == PaneRetroStyle.CRT_GREEN) return GREEN;
        if (style != PaneRetroStyle.CRT_MATERIAL) return AMBER;
        float[] phosphor = PaneRetroStyle.materialPhosphor(materialPrimary);
        return android.graphics.Color.rgb(Math.round(255f * phosphor[0]), Math.round(255f * phosphor[1]),
            Math.round(255f * phosphor[2]));
    }

    @NonNull
    private static Colours graphite(@ColorInt int light) {
        Colours c = new Colours(Finish.GRAPHITE, light);
        c.bed = 0xFF252932;
        c.bedEdge = 0xFF3B404A;
        c.bedFoot = 0xFF0D0F13;
        c.well = 0xFF14171D;
        c.key = 0xFF30353E;
        c.keyEdge = 0xFF464C57;
        c.keyFoot = 0xFF14171D;
        c.functionKey = 0xFF22262D;
        c.ink = c.letter = c.functionInk = c.toolInk = 0xFFE5E8EA;
        c.dim = 0xFFA6AFBB;
        c.toolLitInk = c.markInk = light;
        c.unlit = 0xFF59606C;
        c.mark = c.display = 0xFF0C1014;
        c.line = 0x1CFFFFFF;
        c.seam = 0xFF090B0E;
        c.entry = 0xFF0A0E11;
        return c;
    }

    @NonNull
    private static Colours ink(@ColorInt int light) {
        Colours c = new Colours(Finish.INK, light);
        c.bed = c.key = c.functionKey = c.keyEdge = c.keyFoot = 0xFF060B0E;
        c.bedEdge = mix(c.bed, light, 0.33f);
        c.bedFoot = 0xFF000000;
        c.ink = c.functionInk = c.toolInk = c.toolLitInk = c.markInk = c.enterInk = light;
        c.letter = mix(0xFFFFFFFF, light, 0.32f);
        c.dim = mix(0xFF929DA9, light, 0.36f);
        c.unlit = mix(c.bed, light, 0.35f);
        c.enter = c.mark = mix(c.bed, light, 0.09f);
        c.line = 0x20FFFFFF;
        c.seam = 0xFF000000;
        c.entryLine = ColorUtils.setAlphaComponent(light, 128);
        return c;
    }

    @NonNull
    private static Colours stone(@ColorInt int light) {
        Colours c = new Colours(Finish.STONE, light);
        c.light = true;
        c.bed = 0xFFA9A89F;
        c.bedEdge = 0xFFD6D3C8;
        c.bedFoot = 0xFF5C5B55;
        c.well = 0xFF6B6B66;
        c.key = 0xFFE3DFD1;
        c.keyEdge = 0xFFF6F3E9;
        c.keyFoot = 0xFF8F8C81;
        c.functionKey = 0xFFBBB9AF;
        c.tool = 0xFF464949;
        c.toolInk = 0xFFFCF8E8;
        c.ink = c.letter = c.functionInk = 0xFF222526;
        c.dim = 0xFF474743;
        c.litRim = 0xFF3B3B38;
        c.unlit = 0xFF76756E;
        // Dark enough that Enter's quieter print too is read in the light's own colour.
        c.enter = 0xFF25292A;
        c.enterInk = c.markInk = light;
        c.mark = c.display = 0xFF0C1014;
        c.line = 0x4A171612;
        c.seam = 0xFF2A2A28;
        c.entry = 0xFF232827;
        return c;
    }

    /**
     * Stone let through to something dark: its dark print would be lost on it, so what stands on the slab is printed
     * pale, and the plastic itself is {@code shade} darker where that is not enough. Its keys stay as they are.
     */
    @NonNull
    private static Colours paleStone(@ColorInt int light, float shade) {
        Colours c = stone(light);
        c.bed = mix(c.bed, 0xFF000000, shade);
        c.bedEdge = mix(c.bedEdge, 0xFF000000, shade);
        c.well = mix(c.well, 0xFF000000, shade);
        c.ink = c.words = c.toolInk;
        c.quiet = 0xFFE4E0D1;
        c.unlit = 0xFF45443F;
        return c;
    }

    @NonNull
    private static Colours tft() {
        Colours c = new Colours(Finish.TFT, 0xFFB2D9FF);
        c.bed = 0xFF172C40;
        c.bedEdge = 0xFF799BB9;
        c.bedFoot = c.keyFoot = c.seam = 0xFF0A1725;
        c.well = 0xFF0A1321;
        c.key = 0xFF213950;
        c.keyEdge = c.line = 0xFF698FAD;
        c.functionKey = 0xFF142538;
        c.tool = 0xFF10253A;
        c.ink = c.letter = c.toolInk = c.markInk = 0xFFE2F3FF;
        c.functionInk = 0xFFBADEFF;
        c.dim = 0xFFAFC8DD;
        c.toolLitInk = c.enterInk = 0xFF0C2136;
        c.litFoot = 0xFF559AD8;
        c.unlit = 0xFF45617B;
        c.mark = c.display = 0xFF081826;
        c.displayInk = 0xFFB3DFFF;
        c.entry = 0xFF091722;
        c.entryLine = 0xFF77ACDA;
        return c;
    }

    @NonNull
    private static Colours starfield() {
        Colours c = new Colours(Finish.STARFIELD, 0xFFA4E4FF);
        c.litTo = 0xFFC9B4FF;
        c.bed = 0xFF0D1325;
        c.bedEdge = 0x70A8CCF5;
        c.bedFoot = c.keyFoot = c.seam = 0xFF050A1B;
        c.well = 0x99050A1B;
        c.key = 0xFF262C3D;
        c.keySolid = 0.55f;
        c.keyEdge = 0x2ECADFFF;
        c.functionKey = 0xFF090D1F;
        c.ink = c.letter = c.toolInk = c.markInk = 0xFFEFF5FF;
        c.functionInk = c.displayInk = 0xFFD4E4FF;
        c.dim = 0xFFBAC8E0;
        c.toolLitInk = c.enterInk = 0xFF0D1B34;
        c.unlit = 0xFF4A5878;
        c.mark = 0x18B9CAFF;
        c.line = 0x4AC9DCFF;
        c.entry = 0xD9070C1B;
        c.entryLine = 0x78AFCCFF;
        return c;
    }

    /** {@code share} of the way from one colour to another; opaque, which the blend alone can miss by a step. */
    @ColorInt
    private static int mix(@ColorInt int from, @ColorInt int to, float share) {
        return ColorUtils.blendARGB(from, to, share) | 0xFF000000;
    }

    /** One finish's colours on their way into a case, with what most of them share already set. */
    private static final class Colours {
        @NonNull final Finish finish;
        final int lit;
        int bed;
        int bedEdge;
        int bedFoot;
        int well;
        int key;
        int keyEdge;
        int keyFoot;
        int functionKey;
        int tool;
        int toolInk;
        int ink;
        int letter;
        int functionInk;
        int dim;
        int words;
        int quiet;
        int litTo;
        int litFoot;
        int toolLitInk;
        int litRim;
        int unlit;
        int enter;
        int enterInk;
        int mark;
        int markInk;
        int line;
        int seam;
        int display;
        int displayInk;
        int entry;
        int entryLine;
        float keySolid = 1f;
        boolean light;

        Colours(@NonNull Finish finish, @ColorInt int light) {
            this.finish = finish;
            lit = litTo = enter = displayInk = light;
            litFoot = mix(light, 0xFF000000, 0.45f);
            toolLitInk = enterInk = ON_LIGHT;
        }
    }

    /** The least of itself a slab keeps, at its Opacity's lowest: a bar's or the keyboard's bed, and its keys, which carry the letters. */
    private static final float THINNEST_BED = 0.4f;
    private static final float THINNEST_KEY = 0.7f;

    /** How solid a slab is at {@code opacityPercent}; whole at 100. */
    public static float slab(int opacityPercent) {
        return THINNEST_BED + (1f - THINNEST_BED) * Math.max(0, Math.min(100, opacityPercent)) / 100f;
    }

    /** {@link #slab} for the keyboard's keys. */
    public static float keyboardKey(int opacityPercent) {
        return THINNEST_KEY + (1f - THINNEST_KEY) * Math.max(0, Math.min(100, opacityPercent)) / 100f;
    }

    /** The light and the shade of a raised slab as high and as low on it as print stands ({@link RetroCaseSkin}'s fall). */
    private static final int LIT = 0x0BFFFFFF;
    private static final int SHADED = 0x15000000;

    /** The most a pale slab is darkened for pale print, and by how much at a time. */
    private static final float MOST_SHADE = 0.35f;
    private static final float SHADE_STEP = 0.05f;

    /** A case let through: which one stands there, and how much of its Opacity, percent, its print needs. */
    static final class Through {
        @NonNull final RetroCase worn;
        final int percent;

        Through(@NonNull RetroCase worn, int percent) {
            this.worn = worn;
            this.percent = percent;
        }
    }

    /**
     * This case at {@code percent} of Opacity over each of {@code under}, transparent for one not read, where print
     * on it has to read {@code target} to 1. As asked where it does; a pale case then turns its print pale; and
     * where neither reads, it stays as solid as its print needs.
     */
    @NonNull
    Through through(int percent, double target, @ColorInt int... under) {
        int asked = Math.max(0, Math.min(100, percent));
        if (asked == 100 || reads(asked, target, under)) return new Through(this, asked);
        if (finish == Finish.STONE) {
            for (float shade = 0f; shade <= MOST_SHADE + SHADE_STEP / 2f; shade += SHADE_STEP) {
                RetroCase pale = new RetroCase(paleStone(lit, shade), frame);
                if (pale.reads(asked, target, under)) return new Through(pale, asked);
            }
        }
        int held = asked;
        while (held < 100 && !reads(held, target, under)) held = Math.min(100, held + 5);
        return new Through(this, held);
    }

    private boolean reads(int percent, double target, @ColorInt int... under) {
        for (int ground : under) {
            if ((ground >>> 24) == 0) continue;
            int slab = over(percent, ground);
            if (ColorUtils.calculateContrast(ink, ColorUtils.compositeColors(LIT, slab)) < target
                || ColorUtils.calculateContrast(ink, ColorUtils.compositeColors(SHADED, slab)) < target) return false;
        }
        return true;
    }

    /** What the slab looks like at {@code percent} of Opacity over {@code under}; its own colour over what was not read. */
    @ColorInt
    int over(int percent, @ColorInt int under) {
        if ((under >>> 24) == 0) return bed;
        return ColorUtils.compositeColors(ColorUtils.setAlphaComponent(bed, Math.round(255f * slab(percent))),
            under | 0xFF000000);
    }

    /** What the tab in front stands on: a key, or the workspace in front's ground where a key is the slab itself. */
    @ColorInt
    public int frontTab() {
        return key == bed ? mark : key;
    }

    /** What is printed on it. */
    @ColorInt
    public int frontTabInk() {
        return key == bed ? ink : letter;
    }

    /** Everything else follows from these. */
    @Override
    public boolean equals(Object o) {
        if (!(o instanceof RetroCase)) return false;
        RetroCase that = (RetroCase) o;
        return finish == that.finish && lit == that.lit && bed == that.bed && ink == that.ink;
    }

    @Override
    public int hashCode() {
        return (finish.hashCode() * 31 + lit) * 31 + bed;
    }
}
