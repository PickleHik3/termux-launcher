package com.termux.app.chrome.surface;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;

/**
 * The <b>physical surface</b>: the one look menus, popovers and raised pills wear. A solid tonal
 * fill from the theme's surface containers, a 1 dp lit top edge, a faint rim and a real two-layer
 * shadow. Never see-through and never blurred: what lies under it (widgets, the clock, the
 * wallpaper) never reads through.
 *
 * <h2>Using it</h2>
 * <pre>
 *   PhysicalSurface.Spec spec = PhysicalSurfaceViews.spec(context, PhysicalSurface.Level.RAISED);
 *   PhysicalSurfaceViews.dress(card, spec, cornerRadiusPx);   // fill, edge, rim, shadow
 *   row.setBackground(PhysicalSurfaceViews.rowStateLayer(context, spec)); // accent press layer
 *   card.addView(PhysicalSurfaceViews.divider(context, spec));            // the group rule
 * </pre>
 * {@link PhysicalSurfaceViews#dress} pads the view by {@link Spec#shadowInsets()} so the shadow has
 * room inside the view's own bounds (a parent's clip never cuts it); place the card by its
 * <em>surface</em>, i.e. its bounds less those insets ({@link PhysicalSurfaceViews#surfaceLeft}).
 * {@link Level#BASE} is a card or pill at rest ({@code .surf}), {@link Level#RAISED} a menu or
 * popover over it ({@code .surf.hi}). The menu geometry most surfaces want is in {@link Menu}.
 *
 * <p>This class is pure (colours are ARGB ints, sizes dp) so the look per theme is tested on the
 * JVM; {@link PhysicalSurfaceViews} reads the theme and applies the answer.
 *
 * <h2>Themes</h2>
 * The palette is read from the context's Material roles, which already carry every theme: light,
 * dark, Black (its overlay lifts {@code colorSurfaceContainerHigh} just off true black), Material
 * You and the launcher's scheme chrome ({@code LauncherSchemeTheme} rewrites the same roles). Dark
 * surfaces take a white lit edge over strong shadows; light ones a brighter edge, a dark hairline
 * rim and softer shadows; Black a stronger edge and rim, since its fill is all but black.
 */
public final class PhysicalSurface {

    private PhysicalSurface() { }

    /** How high the surface stands. */
    public enum Level {
        /** A card or pill at rest: {@code colorSurfaceContainer}. */
        BASE,
        /** A menu or popover raised over the rest: {@code colorSurfaceContainerHigh}. */
        RAISED
    }

    /** The theme roles a surface is built from, read once so the build stays pure. */
    public static final class Palette {
        @ColorInt public final int container;
        @ColorInt public final int containerHigh;
        @ColorInt public final int onSurface;
        @ColorInt public final int primary;
        /** Whether the palette in force is dark. */
        public final boolean dark;
        /** Whether the Black theme lies over a dark palette. */
        public final boolean black;

        public Palette(@ColorInt int container, @ColorInt int containerHigh, @ColorInt int onSurface,
                       @ColorInt int primary, boolean dark, boolean black) {
            this.container = container;
            this.containerHigh = containerHigh;
            this.onSurface = onSurface;
            this.primary = primary;
            this.dark = dark;
            this.black = black && dark;
        }
    }

    /** One layer of the shadow, as CSS's box-shadow spells it: offset, blur and spread in dp. */
    public static final class Shadow {
        public final float offsetYDp;
        public final float blurDp;
        public final float spreadDp;
        @ColorInt public final int color;

        Shadow(float offsetYDp, float blurDp, float spreadDp, @ColorInt int color) {
            this.offsetYDp = offsetYDp;
            this.blurDp = blurDp;
            this.spreadDp = spreadDp;
            this.color = color;
        }

        /** How far this layer reaches past the surface's top edge, dp (never below 0). */
        float reachTopDp() {
            return Math.max(0f, blurDp + spreadDp - offsetYDp);
        }

        /** How far this layer reaches past the surface's bottom edge, dp. */
        float reachBottomDp() {
            return Math.max(0f, blurDp + spreadDp + offsetYDp);
        }

        /** How far this layer reaches past the surface's sides, dp. */
        float reachSideDp() {
            return Math.max(0f, blurDp + spreadDp);
        }
    }

    /** The finished look: every colour and size a view needs to draw the surface. */
    public static final class Spec {
        /** The fill: always opaque. */
        @ColorInt public final int fill;
        /** The lit top edge, a {@link #EDGE_DP} band following the top corners. */
        @ColorInt public final int edge;
        /** The 1 dp rim all round, inside the shape. */
        @ColorInt public final int rim;
        /** The tight contact shadow and the wide soft one, drawn in that order under the fill. */
        @NonNull public final Shadow near;
        @NonNull public final Shadow far;
        /** The accent state layer a pressed row wears. */
        @ColorInt public final int pressed;
        /** The rule between groups of rows. */
        @ColorInt public final int divider;
        /** The ink rows and glyphs wear. */
        @ColorInt public final int ink;

        Spec(int fill, int edge, int rim, @NonNull Shadow near, @NonNull Shadow far, int pressed,
             int divider, int ink) {
            this.fill = fill;
            this.edge = edge;
            this.rim = rim;
            this.near = near;
            this.far = far;
            this.pressed = pressed;
            this.divider = divider;
            this.ink = ink;
        }

        /** {left, top, right, bottom} dp the view leaves round the surface for its shadow. */
        @NonNull
        public float[] shadowInsets() {
            float side = Math.max(near.reachSideDp(), far.reachSideDp());
            return new float[] {side, Math.max(near.reachTopDp(), far.reachTopDp()), side,
                Math.max(near.reachBottomDp(), far.reachBottomDp())};
        }
    }

    /** The lit edge's height, dp. */
    public static final float EDGE_DP = 1f;
    /** The rim's width, dp. */
    public static final float RIM_DP = 1f;

    /** The geometry of a menu on a physical surface ({@code .menu}, {@code .mi}, {@code hr}). */
    public static final class Menu {
        private Menu() { }

        /** The surface's padding round its rows, dp. */
        public static final float PAD_DP = 8f;
        /** One row's height, dp. */
        public static final float ROW_DP = 48f;
        /** A row's own corners (its press layer), dp. */
        public static final float ROW_CORNER_DP = 12f;
        /** The space between rows, dp. */
        public static final float ROW_GAP_DP = 2f;
        /** A row's start and end padding, dp. */
        public static final float ROW_START_DP = 12f;
        public static final float ROW_END_DP = 14f;
        /** The glyph's size and the gap after it, dp. */
        public static final float ICON_DP = 20f;
        public static final float ICON_GAP_DP = 14f;
        /** The row's words, sp. */
        public static final float TEXT_SP = 15f;
        /** The divider: its thickness, its space above and below, and its inset from the sides, dp. */
        public static final float DIVIDER_DP = 1f;
        public static final float DIVIDER_MARGIN_V_DP = 6f;
        public static final float DIVIDER_INSET_DP = 12f;
    }

    /** The look for {@code palette} at {@code level}. */
    @NonNull
    public static Spec of(@NonNull Palette palette, @NonNull Level level) {
        int fill = opaque(level == Level.RAISED ? palette.containerHigh : palette.container);
        int ink = opaque(palette.onSurface);
        if (!palette.dark) {
            return new Spec(fill, withAlpha(0xFFFFFFFF, 0.70f), withAlpha(0xFF000000, 0.06f),
                new Shadow(1f, 2f, 0f, withAlpha(0xFF000000, 0.20f)),
                new Shadow(8f, 18f, 2f, withAlpha(0xFF000000, 0.14f)),
                withAlpha(palette.primary, 0.12f), withAlpha(ink, 0.12f), ink);
        }
        float edge = palette.black ? 0.14f : 0.10f;
        float rim = palette.black ? 0.08f : 0.05f;
        return new Spec(fill, withAlpha(0xFFFFFFFF, edge), withAlpha(0xFFFFFFFF, rim),
            new Shadow(1f, 2f, 0f, withAlpha(0xFF000000, 0.45f)),
            new Shadow(8f, 18f, 2f, withAlpha(0xFF000000, 0.34f)),
            withAlpha(palette.primary, 0.16f), withAlpha(ink, 0.14f), ink);
    }

    @ColorInt
    static int opaque(@ColorInt int color) {
        return color | 0xFF000000;
    }

    @ColorInt
    static int withAlpha(@ColorInt int color, float alpha) {
        int a = Math.round(Math.max(0f, Math.min(1f, alpha)) * 255f);
        return (a << 24) | (color & 0x00FFFFFF);
    }
}
