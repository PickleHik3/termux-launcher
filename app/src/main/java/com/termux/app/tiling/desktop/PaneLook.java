package com.termux.app.tiling.desktop;


import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.PaneShape;

/**
 * How a pane looks under the Trmx desktop (#423): one card for every kind of pane. The glass
 * is the Windows surface's (Opacity from the Trmx look), the corners are the panes' own radius
 * (a small tile clamps it, {@link PaneShape#radiusForBounds}), the gap is one number. The focused
 * pane wears a rim; an unfocused one may be dimmed. Linux windows fade as a whole.
 *
 * <p>Pure arithmetic: no views, so every number is held by a test.
 */
public final class PaneLook {

    private PaneLook() { }

    /** A Linux window's opacity range, in percent: never so low the pane is lost. */
    public static final int MIN_OPACITY = 20;
    public static final int MAX_OPACITY = 100;
    /** The most an unfocused pane is dimmed, in percent. */
    public static final int MAX_DIM = 60;

    /** What the desktop reads, as the settings give it. */
    public interface Source {
        /** The gap between panes, in dp. */
        int gapDp();

        /** The panes' own corner radius, in dp (Global's Corners rule everything else). */
        int cornerDp();

        /** Whether the titlebar sits at the panes' bottom edge rather than the top. */
        default boolean titleBarAtBottom() { return false; }

        /** Whether no pane wears a title bar (Title bar position Off). */
        default boolean titleBarOff() { return false; }

        /** Whether a terminal alone in its window keeps its frame (Frame a single terminal); off leaves it bare. */
        default boolean frameSinglePane() { return true; }

        /** {@link #frameSinglePane} for a Linux app or the X11 Display (Frame a single Display). */
        default boolean frameSingleDisplay() { return frameSinglePane(); }

        /** Whether Linux apps open in a window of their own (One Linux app at a time); no look, so not in {@link #fingerprint}. */
        default boolean linuxAppsAlone() { return false; }

        /** The Panes glass's opacity in percent (Opacity of the Trmx look). */
        int glassOpacity();

        /**
         * The ink for a Float's title bar standing at {@code screenRect}: a Float is raised and its
         * glass clear, so its words follow what shows through; {@code themeInk} by default.
         */
        default int floatTitleInk(@NonNull android.graphics.Rect screenRect, int themeInk) {
            return themeInk;
        }

        /** The Panes glass's Blur in dp (Blur of the Trmx look); 0 is none. */
        default int glassBlurDp() { return 0; }

        /**
         * A Float's Blur in dp: the panes' raised, as a Float stands over tiles, widgets and
         * other Floats ({@code Wearer.FLOAT}); a tile wears {@link #glassBlurDp}.
         */
        default int floatGlassBlurDp() { return glassBlurDp(); }

        /**
         * The glass pane {@code paneId}'s ground wears at {@code tintPercent} of tint: Live
         * through the glass service (live pane residency), the stored frame at the same strength
         * on the parity route, the recorder's layers on the effect route; {@code floating} for a
         * Float's. Null when there is no blur or no backdrop.
         */
        @Nullable
        default android.graphics.drawable.Drawable glass(float radiusPx,
                                                         @NonNull android.view.View anchor,
                                                         int tintPercent, long paneId,
                                                         boolean floating) {
            return null;
        }

        /**
         * What pane {@code paneId}, a Float, wears in full screen: a tile's glass once it has {@code landed}, and
         * its own over that on its way there and back ({@link com.termux.app.chrome.GlassBetween}), {@code flat}
         * for a tile that wears no glass. Null as {@link #glass}.
         */
        @Nullable
        default android.graphics.drawable.Drawable fullScreenGlass(float radiusPx, @NonNull android.view.View anchor,
                                                                   int tintPercent, long paneId, boolean landed,
                                                                   @Nullable android.graphics.drawable.Drawable flat) {
            return glass(radiusPx, anchor, tintPercent, paneId, false);
        }

        /**
         * The glass tint the panes wear (the Trmx Tint's hue name and amount) as text; equal when
         * it did not change, so a Tint change restyles open panes.
         */
        @NonNull
        default String tintKey() { return ""; }

        /**
         * The rest of the material the panes' glass is built with (the Grain, and the Depth, Edge
         * brightness and Edge width of its refraction) as text; equal when none of it changed.
         */
        @NonNull
        default String materialKey() { return ""; }

        /**
         * Moves when something the panes' contrast floor was measured on has moved (a new
         * wallpaper, a pane now laid out), so open panes are dressed again ({@link PaneInkFloor}).
         */
        default int floorGeneration() { return 0; }

        /**
         * {@code surface}, the colour a flat pane ground (no blur, so no glass) is laid in, with
         * the Trmx Tint mixed in as the sheets and the blurred route mix it; {@code surface} as it
         * is for Auto at no amount. The alpha of {@code surface} is kept.
         */
        default int groundColour(int surface) { return surface; }

        /**
         * A shell pane's ground: the terminal palette's {@code background} with the Trmx Tint
         * mixed in, the palette's foreground untouched; {@code background} as it is for Auto.
         */
        default int shellGroundColour(int background) { return background; }

        /**
         * The alpha a shell pane's ground wears at {@code spot}: {@code lookAlpha} (the
         * Windows Opacity's), raised by the contrast floor where the panes are held to pale ink
         * ({@link PaneInkFloor}). {@code ground} is the ground's colour, {@code foreground} the
         * palette's ink. Asked when the pane is dressed, never per frame.
         */
        default int shellGroundAlpha(@NonNull com.termux.app.glass.WindowSpot spot, int lookAlpha, int ground,
                                     int foreground) {
            return lookAlpha;
        }

        /**
         * The opaque colour behind a shell pane's ground at {@code spot} which text in {@code foreground} is to
         * read on; transparent where there is no wallpaper.
         */
        default int behindShell(@NonNull com.termux.app.glass.WindowSpot spot, int foreground) {
            return android.graphics.Color.TRANSPARENT;
        }

        boolean rimOn();

        /** The rim's colour as stored ({@link RimColour}): a Material role or a custom {@code #RRGGBBAA}. */
        @NonNull String rimColour();

        /** How much an unfocused pane is dimmed, in percent. */
        int unfocusedDimPercent();

        /** The Linux opacity for panes of {@code appId} in percent: the app's own, else the global one. */
        int linuxOpacity(@NonNull String appId);

        /** The app id of Linux window {@code linuxId}; empty while unknown. */
        @NonNull String appIdOf(long linuxId);

        /** Fold panes into tabs or not (#487): the switch's default, off, unless set. */
        @NonNull
        default com.termux.app.tiling.KeyboardFold.Mode keyboardMode() {
            return com.termux.app.tiling.KeyboardFold.Mode.of(com.termux.shared.termux.settings.preferences
                .TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_FOLD_TABS);
        }
    }

    /** What the panes wear before any setting is read: 4dp gap, 4dp corners, titlebar on top, a rim, no dim, whole Linux windows. */
    public static final Source DEFAULT = new Source() {
        @Override public int gapDp() { return 4; }
        @Override public int cornerDp() { return 4; }
        @Override public int glassOpacity() { return 46; }
        @Override public boolean rimOn() { return true; }
        @NonNull @Override public String rimColour() { return RimColour.PRIMARY; }
        @Override public int unfocusedDimPercent() { return 0; }
        @Override public int linuxOpacity(@NonNull String appId) { return MAX_OPACITY; }
        @NonNull @Override public String appIdOf(long linuxId) { return ""; }
    };

    /**
     * Every number the frames wear, and what the keyboard does to them, as text: equal when nothing
     * about the panes' look changed.
     */
    @NonNull
    public static String fingerprint(@NonNull Source look) {
        return look.gapDp() + "/" + look.cornerDp() + "/" + look.titleBarAtBottom() + "/" + look.glassOpacity() + "/" + look.glassBlurDp() + "/" + look.floatGlassBlurDp() + "/" + look.rimOn() + "/"
            + look.rimColour() + "/" + look.unfocusedDimPercent() + "/" + look.linuxOpacity("") + "/"
            + look.keyboardMode() + "/" + look.tintKey() + "/" + look.materialKey() + "/" + look.titleBarOff() + "/" + look.frameSinglePane()
            + "/" + look.frameSingleDisplay()
            + "/" + look.floorGeneration();
    }

    public static int clampOpacity(int percent) {
        return Math.max(MIN_OPACITY, Math.min(MAX_OPACITY, percent));
    }

    /** The corner radius a pane of this size wears: Global's, clamped for a small tile. */
    public static float cornerPx(int cornerDp, float density, int widthPx, int heightPx) {
        return PaneShape.radiusForBounds(Math.max(0, cornerDp) * density, widthPx, heightPx);
    }

    /** The view alpha of a Linux window: its percent, 1 when whole. */
    public static float linuxAlpha(int percent) {
        return clampOpacity(percent) / 100f;
    }

    /** The alpha (0 to 255) of the black veil over an unfocused pane; 0 for a focused one. */
    public static int dimAlpha(boolean focused, int dimPercent) {
        if (focused) return 0;
        int clamped = Math.max(0, Math.min(MAX_DIM, dimPercent));
        return Math.round(clamped * 255f / 100f);
    }

    /** Navigation mode's pane brightness (the prototype's 0.82): what is left of a pane's light. */
    static final float NAVIGATION_BRIGHTNESS = 0.82f;
    /** Navigation mode's rim on every pane: a white hairline at 45 %, in dp (the prototype's). */
    public static final float NAVIGATION_RIM_DP = 1.5f;
    public static final int NAVIGATION_RIM_COLOUR = 0x73FFFFFF;

    /**
     * The black veil's alpha over a pane: the unfocused dim ({@link #dimAlpha}) and, in
     * navigation mode, every pane (the focused one too) darkened to {@link #NAVIGATION_BRIGHTNESS}
     * of the light the dim leaves (the prototype's {@code .nav .win{brightness(.82)}}, and
     * {@code brightness(udim * .82)} on the unfocused). {@code navigating} is how much of the mode's
     * look shows, 0 to 1.
     */
    public static int veilAlpha(boolean focused, int dimPercent, float navigating) {
        int dim = dimAlpha(focused, dimPercent);
        if (navigating <= 0f) return dim;
        float light = (1f - dim / 255f) * (1f - (1f - NAVIGATION_BRIGHTNESS) * navigating);
        return Math.round((1f - light) * 255f);
    }

    /**
     * How much of a ground, 0 to 1, shows behind something of {@code opacity} that shows by {@code shown}, so
     * that one turns into the other with no dip to what lies under both: with a ground as opaque as it is, the
     * two together cover the same all the way. None behind what shows whole.
     */
    public static float groundBehind(float shown, float opacity) {
        if (shown >= 1f) return 0f;
        if (shown <= 0f) return 1f;
        return (1f - shown) / (1f - Math.min(1f, opacity) * shown);
    }

    /** The rim's width in px: nothing when off or unfocused, else {@code rimDp} (at least 1px). */
    public static int rimWidthPx(boolean focused, boolean rimOn, float rimDp, float density) {
        if (!focused || !rimOn) return 0;
        return Math.max(1, Math.round(rimDp * density));
    }

    /** The rim's colour for {@code name} ({@link RimColour}) with the one accent standing for every role. */
    public static int rimColour(@Nullable String name, int accent) {
        return RimColour.resolve(name, accent, accent, accent);
    }

    /**
     * The material a pane's glass wears on either route (live pane residency): Global's
     * {@code global} at the Windows Blur and at {@code tintPercent} of tint, no rim of its own (the
     * frame's rim is the pane's), cut round by itself. One spec for the parity route over the
     * stored frame and the effect route over the recorder's picture, so a tile with only wallpaper
     * under it draws at the same strength as a pane that blurs what is beneath it.
     */
    @NonNull
    public static com.termux.app.chrome.GlassStack.Spec groundSpec(
            @NonNull com.termux.app.chrome.GlassStack.Spec global, int blurDp, int grainPercent,
            int tintPercent) {
        return global.withBlur(Math.max(0, blurDp))
            // The grain the Look gives this Blur: the Grain stop's, else the Blur stop's (#498).
            .withGrain(grainPercent)
            .withTintAlpha(Math.max(0, Math.min(100, tintPercent)) / 100f)
            .withRim(false).withOwnOutline(true);
    }

    /**
     * {@link #groundSpec} over {@code element}'s glass mixing in {@code tintAmountPercent} of the
     * Trmx look's Tint: the one spec both of a window's routes wear, so the stored frame's and the
     * Live picture's carry the same Blur, Opacity and tint amount.
     */
    @NonNull
    public static com.termux.app.chrome.GlassStack.Spec trmxGroundSpec(
            float radiusPx, @Nullable com.termux.app.chrome.GlassRefraction.Look fancier,
            int blurDp, int grainPercent, int opacityPercent, int tintAmountPercent) {
        return trmxGroundSpec(radiusPx, fancier, true, blurDp, grainPercent, opacityPercent,
            tintAmountPercent);
    }

    /**
     * As {@link #trmxGroundSpec(float, com.termux.app.chrome.GlassRefraction.Look, int, int, int, int)};
     * not {@code bent}, every edge is a seam (a bare window's glass runs on past the screen's sides
     * and the bars), so the light model draws no edge along any of them.
     */
    @NonNull
    public static com.termux.app.chrome.GlassStack.Spec trmxGroundSpec(
            float radiusPx, @Nullable com.termux.app.chrome.GlassRefraction.Look fancier,
            boolean bent, int blurDp, int grainPercent, int opacityPercent, int tintAmountPercent) {
        com.termux.app.chrome.GlassStack.Spec spec = groundSpec(
            com.termux.app.chrome.GlassStack.Spec.of(blurDp, opacityPercent / 100f, 0, radiusPx,
                fancier).withTintStrength(tintAmountPercent), blurDp, grainPercent, opacityPercent);
        return bent ? spec : spec.withSeams(EDGELESS_SEAMS);
    }

    /** Every edge a seam: a bare window's glass ({@link #trmxGroundSpec}). */
    static final int EDGELESS_SEAMS = com.termux.app.chrome.GlassRefraction.SEAM_LEFT
        | com.termux.app.chrome.GlassRefraction.SEAM_TOP | com.termux.app.chrome.GlassRefraction.SEAM_RIGHT
        | com.termux.app.chrome.GlassRefraction.SEAM_BOTTOM;

    /**
     * {@code background} moved by what the Tint adds: {@code full} less {@code zero} per channel
     * ({@code zero} is the same ink at no Tint), so a palette ground takes the hue without taking
     * the glass's own ink. Alpha is {@code background}'s.
     */
    public static int withTintShift(int background, int zero, int full) {
        int rgb = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int c = ((background >> shift) & 0xFF) + ((full >> shift) & 0xFF) - ((zero >> shift) & 0xFF);
            rgb |= Math.max(0, Math.min(255, c)) << shift;
        }
        return (background & 0xFF000000) | rgb;
    }

    /** The pane glass's alpha (0 to 255) from the Windows surface's Opacity in percent. */
    public static int glassAlpha(int opacityPercent) {
        return Math.round(Math.max(0, Math.min(100, opacityPercent)) * 255f / 100f);
    }
}
