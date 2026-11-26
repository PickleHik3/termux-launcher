package com.termux.app.terminal;

import android.graphics.Path;
import android.view.View;

import com.termux.R;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Dresses one pane-shaped frame as a glass slab: the shared pre-blurred wallpaper frame drawn
 * through the frame's own rect, with the surface tint and film grain over it.
 *
 * <p>Shared by the terminal panes and by the pane wall's non-terminal pages, so a page cannot
 * drift from the terminal's treatment. Everything comes out of {@link PaneSurfaceStyle}; nothing
 * here reads preferences or knows what the frame contains.
 */
public final class PaneGlass {

    /** Radius a pane takes while no style is attached to ask. */
    private static final int DEFAULT_RADIUS_DP = 10;

    private PaneGlass() {}

    /** True while frames should carry a slab at all. */
    public static boolean isActive(@Nullable PaneSurfaceStyle style) {
        return style != null && style.isPaneGlassActive();
    }

    /**
     * The radius a pane is drawn at, in px — the slab's and the frame's alike, so a page of the
     * wall rounds exactly as a terminal pane does.
     *
     * <p>The built-in default answers one thing only: no style attached yet. It used to answer a
     * style reporting 0 as well, which read the user's square corners as no answer at all and
     * charged a pane at radius 0 the arc clearance anyway.
     */
    public static float radiusPx(@Nullable PaneSurfaceStyle style, float density) {
        if (style == null)
            return density * DEFAULT_RADIUS_DP;
        return PaneCornerRadius.radiusPx(style.paneCornerRadiusDp(), style.paneGlassCornerRadiusPx(), density);
    }

    /** Marks "no rim" in {@link #rimRadiusPx}. */
    public static final float NO_RIM = -1f;

    /**
     * The radius a pane's preset rim is cut at, or {@link #NO_RIM}: the hairline look draws none
     * on a pane (as before), the gradient look draws the slab's own corner.
     */
    static float rimRadiusPx(boolean rimWanted, float slabRadiusPx) {
        return rimWanted ? Math.max(0f, slabRadiusPx) : NO_RIM;
    }

    /** The gap between tiled panes in dp, or {@code fallbackDp} while no style is attached. */
    public static int gapDp(@Nullable PaneSurfaceStyle style, int fallbackDp) {
        return style != null ? Math.max(0, style.paneGapDp()) : fallbackDp;
    }

    /** Whether {@code frame} is laid out, attached and wearing a visible glass slab. */
    public static boolean wearsSlab(@NonNull View frame) {
        View backdrop = frame.findViewById(R.id.terminal_pane_glass);
        return backdrop instanceof PaneGlassBackdropView
            && backdrop.getVisibility() == View.VISIBLE
            && frame.getParent() != null && frame.getWidth() > 0 && frame.getHeight() > 0;
    }

    /**
     * The shapes the glass is actually drawn in: one rounded rect per frame that wears a visible
     * slab, cut at the radius {@link #apply} gives it, in {@code origin}'s coordinates. Whatever
     * copies the glass somewhere else (the window-switch card) clips to this, never to the
     * window's rectangle, so the gaps and corners around the slabs keep showing the live
     * wallpaper.
     *
     * @return {@code out}, emptied first
     */
    @NonNull
    public static Path slabOutline(@NonNull Iterable<? extends View> frames, @NonNull View origin,
                                   float requestedRadiusPx, @NonNull Path out) {
        out.rewind();
        int[] at = new int[2];
        int[] base = new int[2];
        origin.getLocationOnScreen(base);
        for (View frame : frames) {
            if (!wearsSlab(frame)) continue;
            frame.getLocationOnScreen(at);
            float radius = PaneShape.radiusForBounds(requestedRadiusPx,
                frame.getWidth(), frame.getHeight());
            float left = at[0] - base[0];
            float top = at[1] - base[1];
            out.addRoundRect(left, top, left + frame.getWidth(), top + frame.getHeight(),
                radius, radius, Path.Direction.CW);
        }
        return out;
    }

    /**
     * Feed one frame's backdrop, or hide it. Idempotent and cheap — the backdrop view is created
     * once per frame, only re-fed here, and a re-feed with the glass it is already wearing costs
     * nothing at all — so this can run on every editor slider tick and on every frost refresh.
     *
     * @param requestedRadiusPx the slab radius before it is capped against this frame's own size
     * @return true when the slab is showing
     */
    public static boolean apply(@Nullable PaneSurfaceStyle style, @NonNull View frame,
                                @Nullable PaneGlassBackdropView backdrop,
                                float requestedRadiusPx) {
        return apply(style, frame, backdrop, requestedRadiusPx, false);
    }

    /**
     * {@link #apply(PaneSurfaceStyle, View, PaneGlassBackdropView, float)}, and for a terminal
     * pane the veil that keeps its text legible on this glass.
     *
     * @param terminalPane true for a terminal pane: the slab is a
     *     {@link com.termux.app.chrome.GlassBackdropCache.Band#TERMINAL_PANE} band and asks
     *     {@link PaneSurfaceStyle#paneGlassVeil} for its veil, drawn over the tint. A wall page's
     *     content is not the terminal's and wears no veil.
     */
    public static boolean apply(@Nullable PaneSurfaceStyle style, @NonNull View frame,
                                @Nullable PaneGlassBackdropView backdrop,
                                float requestedRadiusPx, boolean terminalPane) {
        return apply(style, frame, backdrop, requestedRadiusPx, terminalPane, true, true);
    }

    /**
     * {@link #apply(PaneSurfaceStyle, View, PaneGlassBackdropView, float)} for a slab whose
     * outline is not its rectangle (a card cut to tiles): the frost, tint and grain are the
     * style's, the program that bends and rims the edge is left out, so no edge light runs round
     * a rectangle the slab does not show. The caller draws the rims.
     */
    public static boolean applyUnbent(@Nullable PaneSurfaceStyle style, @NonNull View frame,
                                      @Nullable PaneGlassBackdropView backdrop,
                                      float requestedRadiusPx) {
        return apply(style, frame, backdrop, requestedRadiusPx, false, true, false);
    }

    /**
     * {@link #apply(PaneSurfaceStyle, View, PaneGlassBackdropView, float)} for a small slab whose
     * radius is its own (the page bar's capsule and bubble): {@code requestedRadiusPx} is used as
     * given, not capped against {@code frame}'s size.
     */
    public static boolean applyAtRadius(@Nullable PaneSurfaceStyle style, @NonNull View frame,
                                        @Nullable PaneGlassBackdropView backdrop,
                                        float requestedRadiusPx) {
        return apply(style, frame, backdrop, requestedRadiusPx, false, false, true);
    }

    private static boolean apply(@Nullable PaneSurfaceStyle style, @NonNull View frame,
                                 @Nullable PaneGlassBackdropView backdrop,
                                 float requestedRadiusPx, boolean terminalPane, boolean capRadius,
                                 boolean edgeLight) {
        if (backdrop == null) return false;
        if (!isActive(style)) {
            backdrop.setVeilSource(null);
            backdrop.setVisibility(View.GONE);
            // A terminal pane with no slab (Solid: no blur, no grain) still stands on its tint,
            // folded into the wall's ground, and its ink is chosen against what the pane band
            // measures. Measured here, in the pass every tint, opacity and Shade change runs, or
            // the band kept the ground of the last Look that wore a slab and the ink with it.
            if (terminalPane && style != null) measureBarePane(style, frame);
            return false;
        }
        // Capped against the slab's own size at each draw, not the window's: after four or five
        // splits a pane is a few rows tall and the window's radius would be half of it. Not here,
        // against the frame's size now: a new pane is dressed before its first layout, at 0, and
        // the light then ran round a square rect that the frame's rounded clip cut off at every
        // arc until something re-dressed it.
        backdrop.setGlass(style.paneGlassBlurFrame(), style.paneGlassBlurFrameRect(),
            style.paneGlassTintColor(), style.paneGlassGrainLayer(),
            style.paneGlassGrainStrength(), requestedRadiusPx, capRadius,
            style.paneGlassFrostFilter(), style.paneGlassCrossfade());
        // The border is one drawable on the frame (PaneRim), so the slab draws none of its own: a
        // gradient rim here as well would put two borders on a lone pane.
        backdrop.setRim(NO_RIM, style);
        backdrop.setParallax(style.wallpaperParallax());
        if (edgeLight) applyEdgeLight(style, frame, backdrop);
        else backdrop.setRefraction(null);
        backdrop.setClearFrame(style.paneGlassClearFrame());
        backdrop.setVisibility(View.VISIBLE);
        // The slab answers for this pane now; the bare frame's answer would count it twice.
        if (terminalPane && style != null) style.paneGlassForget(frame);
        backdrop.setVeilSource(terminalPane ? style : null);
        return true;
    }

    /**
     * The slab's refraction, and with it the rim along its edge, for {@code frame}: the
     * style's while the edge shows, none while a terminal effect's bezel stands over it. Under the
     * bezel the bend is hidden anyway, and the light along the outline leaks past the bezel's
     * anti-aliased edge as a thin bright ring round the solid frame. The frost and tint inside the
     * screen are drawn either way. Called by {@link #apply} and again when the effect comes or goes.
     */
    public static void applyEdgeLight(@NonNull PaneSurfaceStyle style, @NonNull View frame,
                                      @NonNull PaneGlassBackdropView backdrop) {
        boolean bezel = frame instanceof PaneContentFrame && ((PaneContentFrame) frame).bezelWorn();
        backdrop.setRefraction(bezel ? null : style.paneGlassRefraction());
    }

    /** Scratch for {@link #measureBarePane}; main thread only, as every dress pass is. */
    private static final int[] sBareLocation = new int[2];
    private static final int[] sBareRootLocation = new int[2];
    private static final android.graphics.Rect sBareRect = new android.graphics.Rect();

    /**
     * Asks {@code style} about a terminal pane that wears no slab, at the frame's laid-out rect,
     * so the pane band's ground (what the palette's ink is chosen on) is the tint this pane is
     * drawn under now. The answer's veil is not drawn: there is no slab to draw it on, and the
     * veil is capped at none anyway. Nothing before the frame is laid out.
     */
    static void measureBarePane(@NonNull PaneSurfaceStyle style, @NonNull View frame) {
        // A bare pane draws no frame, so even-out never applies to it: it keeps the mean ground.
        if (frame.getWidth() <= 0 || frame.getHeight() <= 0) return;
        com.termux.app.chrome.GlassAnchor.layoutOriginOnScreen(frame, sBareLocation,
            sBareRootLocation);
        sBareRect.set(sBareLocation[0], sBareLocation[1],
            sBareLocation[0] + frame.getWidth(), sBareLocation[1] + frame.getHeight());
        style.paneGlassVeil(sBareRect, frame);
        if (sForgetWired.put(frame, Boolean.TRUE) == null) {
            frame.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(@NonNull View v) {
                    style.paneGlassPark(v, false);
                }

                @Override public void onViewDetachedFromWindow(@NonNull View v) {
                    style.paneGlassPark(v, true);
                }
            });
        }
    }

    /** Bare frames already watching for their detach, so each is wired once. */
    private static final java.util.WeakHashMap<View, Boolean> sForgetWired =
        new java.util.WeakHashMap<>();

    /**
     * {@code foreground} as the terminal renderer draws faint (SGR 2) text: each channel at two
     * thirds, opaque. The second ink a pane's veil is measured with, since on a dark background it
     * is the worse of the two.
     */
    public static int dimTerminalInk(int foreground) {
        int red = ((foreground >> 16) & 0xFF) * 2 / 3;
        int green = ((foreground >> 8) & 0xFF) * 2 / 3;
        int blue = (foreground & 0xFF) * 2 / 3;
        return 0xFF000000 | (red << 16) | (green << 8) | blue;
    }

    /**
     * Hand a frame's corner tab the app's wallpaper blur, so the tab is glass wherever it comes
     * out. The tab's material is its own fixed recipe — the blur under a panel scrim — and
     * follows none of the frame's tint or radius (its grain is the dock's, set here); this passes the shared frame, its
     * filter and Fancier Glass's look — the slab's own refraction, which the tab rims along its
     * own shape — or nothing while the app has no frame. Runs wherever {@link #apply} runs, so a
     * frost refresh or a new look reaches the tab in the same pass as the slab.
     */
    public static void dressTab(@Nullable PaneSurfaceStyle style,
                                @Nullable com.termux.app.wall.PaneControlsView tab,
                                int pageId) {
        if (tab == null) return;
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences =
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(
                tab.getContext(), false);
        // The window tab is a transient control over the pane (a Home float's too): Global's
        // grain as it is, with no sheet floor (ADR 0031).
        tab.setGrainPercent(preferences == null ? 0
            : com.termux.app.chrome.SheetGlass.global(preferences).grainPercent);
        if (style == null) {
            tab.setPaneGlass(null, EMPTY_RECT, null);
            return;
        }
        tab.setPaneGlass(style.paneGlassBlurFrame(), style.paneGlassBlurFrameRect(),
            style.paneGlassFrostFilter(), style.wallpaperParallax(), style.paneGlassRefraction());
    }

    private static final android.graphics.Rect EMPTY_RECT = new android.graphics.Rect();

    /**
     * Keep a slab aimed at the wallpaper as its frame is laid out somewhere else. A frame moves in
     * layout for reasons that never redraw it (a sibling's divider drag, a float being dragged,
     * the host resizing under the keyboard), and the frost is positioned in screen space, so every
     * such move has to re-aim the matrix.
     *
     * <p>A wall page sliding is not a layout move — the wall translates its pages — and this
     * listener never sees it. The glass service asks every registered slab on each frame that
     * draws ({@code SlabAim}), and the slab reads the page's translation off the wall itself, so
     * the frost stays glued to the wallpaper while the page travels over it.</p>
     */
    public static void followLayout(@Nullable PaneGlassBackdropView backdrop) {
        if (backdrop == null) return;
        backdrop.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (l != ol || t != ot || r != or || b != ob)
                ((PaneGlassBackdropView) v).invalidateGlassPosition();
        });
    }
}
