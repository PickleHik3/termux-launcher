package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * How a pane dresses itself as glass. Supplied by the activity, which owns the shared
 * pre-blurred wallpaper frame, the terminal tint and the surface-editor preferences; a pane only
 * asks what to paint and how far apart to sit.
 *
 * <p>Every page of the pane wall reads the same style, so the Widgets page follows the Canvas
 * surface exactly as a terminal pane does. {@link PaneGlass} and {@link PaneRim} apply it.
 */
public interface PaneSurfaceStyle {
    /** True while each pane should carry its own glass slab (frost, tint, grain, rim). */
    boolean isPaneGlassActive();
    /**
     * True while the border preference is on: every place's frame wears a line — the slab's lit
     * rim on glass, the plain stroke otherwise — in every mode, so the border drag that pages the
     * wall ({@code wall/BorderDrag}) has the same target on the Widgets page and the display window as on
     * the terminal. Off, the pages wear a rim only as part of their glass.
     */
    default boolean paneBorderEnabled() { return false; }
    /** The shared pre-blurred wallpaper frame at the configured radius, or null for none. */
    @Nullable android.graphics.Bitmap paneGlassBlurFrame();
    /** That frame's rect in screen coordinates. */
    @NonNull android.graphics.Rect paneGlassBlurFrameRect();
    /** Vibrancy filter applied to the frost, shared with every other glass surface. */
    @Nullable android.graphics.ColorFilter paneGlassFrostFilter();
    /** The terminal tint painted over the frost. */
    int paneGlassTintColor();
    /**
     * The veil a terminal pane laid out at {@code rootRect} is drawn with, over its tint: the
     * terminal's background at the smallest alpha that keeps the palette's worst foreground at the
     * legibility target over whatever wallpaper is under that rect ({@code ChromeInk#terminalPane}).
     * Transparent when nothing is needed or nobody measures.
     *
     * @param rootRect the pane's laid-out rect on screen, every transform ignored — the root
     *     container's own space
     */
    default int paneGlassVeil(@NonNull android.graphics.Rect rootRect) {
        return android.graphics.Color.TRANSPARENT;
    }
    /**
     * The even-out matrix a terminal pane laid out at {@code rootRect} draws its frame through,
     * ahead of {@link #paneGlassFrostFilter()} ({@code ChromeInk#evenOutMatrix}); null when the
     * stage is off or the pane needs none. Asked right after {@link #paneGlassVeil}, which is what
     * measures the pane.
     */
    @androidx.annotation.Nullable
    default android.graphics.ColorMatrix paneGlassEvenOut(@NonNull android.graphics.Rect rootRect) {
        return null;
    }
    /**
     * {@link #paneGlassVeil(android.graphics.Rect)} for the pane {@code key} names (its slab): the
     * pane's one answer is kept under the key, so another pane over or beside it never evicts it.
     */
    default int paneGlassVeil(@NonNull android.graphics.Rect rootRect, @NonNull Object key) {
        return paneGlassVeil(rootRect);
    }
    /** {@link #paneGlassEvenOut(android.graphics.Rect)} for the pane {@code key} names. */
    @androidx.annotation.Nullable
    default android.graphics.ColorMatrix paneGlassEvenOut(@NonNull android.graphics.Rect rootRect,
                                                          @NonNull Object key) {
        return paneGlassEvenOut(rootRect);
    }
    /** The pane {@code key} names detached ({@code true}) or came back: it stops or resumes counting. */
    default void paneGlassPark(@NonNull Object key, boolean parked) {
    }
    /** The pane {@code key} names is gone (detached, or no longer measured): drop its answer. */
    default void paneGlassForget(@NonNull Object key) {
    }
    /**
     * A token that changes whenever what {@link #paneGlassEvenOut} answers may have changed
     * without any pane moving (the Opacity, the Contrast level, a re-measure). A laid-out
     * pane polls it in onDraw, a plain int compare, and re-asks when it moved.
     */
    default int paneGlassGeneration() {
        return 0;
    }
    /** Film grain layer for one pane, or null while grain is off. */
    @Nullable android.graphics.drawable.Drawable paneGlassGrainLayer();
    /**
     * The grain strength {@link #paneGlassGrainLayer()} is built from, and a cheap identity for
     * it: the layer is a fresh drawable per call, so a pane comparing what it is already wearing
     * against what it is being handed can only tell the two apart by this.
     */
    int paneGlassGrainStrength();
    /**
     * The preset's rim for a slab at {@code radiusPx}, or null for none. Panes wear no rim of
     * their own under the hairline look (their edge is the shared rim {@link PaneRim} draws), so
     * only a gradient rim answers; it comes from the same factory as every other glass surface.
     */
    @Nullable default android.graphics.drawable.Drawable paneGlassRim(float radiusPx) { return null; }
    /**
     * The shared rim every chrome surface wears (status bar, dock, keyboard), cut at {@code
     * radiusPx}: the preset's hairline or gradient. What a lone pane, and the unfocused panes of a
     * split, draw as their border. Null lets {@link PaneRim} fall back to its own hairline.
     */
    @Nullable default android.graphics.drawable.Drawable paneRimDrawable(float radiusPx) { return null; }
    /**
     * Retired with the rounded insert (SPEC 3.7, 2026-10-01): a Docked pane is its own rounded
     * insert with a gutter between panes and no divider line, so the live activity always answers
     * false and the panes draw their own rim under both Styles. Kept for {@link PaneDividerEdges}'
     * tests.
     */
    default boolean paneDocked() { return false; }
    /**
     * Whether the pane is the Docked insert, whose edge is the opening's line (SPEC 3.7, amended
     * 2026-10-10): the outline role at the divider's strength, 1dp, round the insert's corners,
     * where the glass's gradient rim was near invisible over a bright wallpaper. False under
     * Floating, whose cards keep the rim every other surface wears.
     */
    default boolean paneOpeningLine() { return false; }

    /** Whether an attention border may pulse: false under Lazy mode and reduced motion (a static glow). */
    default boolean paneAttentionPulses() { return true; }
    /** True while {@link #paneGlassRim} would answer, so a re-dress asks for a drawable only then. */
    default boolean paneGlassRimWanted() { return false; }

    /** Corner radius of a pane slab, in px. */
    float paneGlassCornerRadiusPx();
    /**
     * The terminal's own corner radius knob in dp, which is the shape every pane wears — glass or
     * not, docked or floating, alone or split. Below 0 is the shared "follow the style" sentinel,
     * and the pane falls back to {@link #paneGlassCornerRadiusPx()}; a style with no knob to
     * report says so by leaving it there.
     */
    default int paneCornerRadiusDp() { return -1; }
    /** Gap between tiled panes, in dp — the surface editor's Inner padding. */
    int paneGapDp();

    /**
     * True while {@link #paneGlassBlurFrame()} just arrived to replace one a wallpaper change
     * displaced, so the pane should crossfade into it rather than swap outright — see
     * {@code WallpaperBlurCache.isCrossfadedRadius}. False for a rotation, a radius change, or
     * reduced motion, all of which still want the swap to land on the next frame.
     */
    default boolean paneGlassCrossfade() { return false; }

    /**
     * What sits behind a page where no pane is: the wallpaper as the wall shows it, unblurred,
     * or null when a flat colour is behind. A page whose content cannot be clipped paints its
     * corner arcs with this.
     */
    @Nullable default android.graphics.Bitmap wallBehindFrame() { return null; }

    /**
     * The colour laid over {@link #wallBehindFrame()} - the wall's dim over the wallpaper - or
     * standing alone, opaque, when there is no frame.
     */
    default int wallBehindColor() { return android.graphics.Color.TRANSPARENT; }

    /**
     * The wallpaper's live x-offset, shared with every other glass surface, which a slab samples
     * {@link #paneGlassBlurFrame()} further along by on every draw; null while nothing pans. The
     * frame rect is wider than the screen by the offset's whole travel, so the slab never runs
     * off the picture.
     */
    @Nullable default com.termux.app.chrome.WallpaperParallax wallpaperParallax() { return null; }

    /**
     * Fancier Glass: the refraction every slab draws the frame through — bent under its rim and
     * lit along it — or null for the plain frost, which is the default mode and every phone
     * below API 33. One look for every surface; a slab only applies it at its own corner radius.
     */
    @Nullable default com.termux.app.chrome.GlassRefraction.Look paneGlassRefraction() { return null; }

    /**
     * Fancier Glass's edge clarity: a clearer frame of the same rect as
     * {@link #paneGlassBlurFrame()} (the blur cache's one rect at
     * {@link com.termux.app.chrome.GlassRefraction#CLARITY_RADIUS_DP}) that the slab's bent edge
     * shows in place of the frost, or null for none — the default, while the look has no clarity,
     * and while that blur is still in flight. Whoever answers this keeps the frame from being
     * recycled while a slab holds it, as for the frame itself.
     */
    @Nullable default android.graphics.Bitmap paneGlassClearFrame() { return null; }

    /**
     * The Look's own glass, Global's values rather than this surface's, which Home's widgets wear
     * whatever a detached surface does; null where nothing supplies one. Carried here so it rides
     * the pass that dresses the wall's pages, and so a Look change re-dresses them
     * ({@link PaneStyleKey}).
     */
    @Nullable default com.termux.app.chrome.LookGlassStyle lookGlass() { return null; }

    /**
     * The style a Home float is dressed with: this one, except under Terl, where a float looks like
     * a Workspace window ({@link HomeFloatStyle}).
     */
    @NonNull default PaneSurfaceStyle forHomeFloat() { return this; }
}
