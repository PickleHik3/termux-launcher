package com.termux.app.chrome;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.preferences.FrostStops;
import com.termux.shared.termux.settings.preferences.LookGrid;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/**
 * The chrome module's pure decisions: the glass tuning curves, the unified-keyboard-material rule,
 * the wallpaper-read prompt gate, and the wallpaper-mode preference swap. Nothing here touches a
 * view or an Activity, so every one of them is a plain unit test.
 */
public final class ChromePolicy {

    private ChromePolicy() {}

    /**
     * How far the wallpaper frame is downsampled before it is blurred. Also the cap the realtime
     * blur views run at, so a live-blur surface and a pre-blurred crop of the same radius match.
     */
    public static final int ACCESSORY_BLUR_DOWNSAMPLE_FACTOR = 4;

    /** Literal opacity endpoint: 100% is an opaque material and 0% is fully transparent. */
    public static final int DOCK_GLASS_BASE_MAX_ALPHA = 255;

    public static int dockGlassBaseAlpha(float opacity) {
        return GlassLightModel.baseAlpha(opacity);
    }

    public static int dockGlassGrainAlpha(int grainPercent) {
        return GlassLightModel.grainAlpha(grainPercent);
    }

    public static boolean dockBlurEnabled(int blurRadiusDp) {
        return GlassLightModel.blurEnabled(blurRadiusDp);
    }

    /**
     * Whether the keyboard's own glass draws the wallpaper frame under its fill. A blurred one
     * always does; one with no blur that lets the wallpaper through ({@code fillAlpha} under 1)
     * does too, where the wallpaper can be sampled, with the frame at 0 dp, which is the wallpaper
     * itself: Prism's clear glass, bent at the rim as the dock's is. An opaque fill hides any
     * frame. The blur-only paths (the RenderEffect blur, its heartbeat) stay on
     * {@link #dockBlurEnabled}.
     */
    public static boolean glassWearsFrame(int blurRadiusDp, float fillAlpha, boolean sampleable) {
        return dockBlurEnabled(blurRadiusDp)
            || (blurRadiusDp == 0 && fillAlpha < 1f && sampleable);
    }

    /**
     * The default edge-to-edge dock and a glass-matched keyboard are one rectangular material.
     * Render one backdrop through both instead of placing two independently cropped glass layers
     * next to each other. Floating/capsule styling deliberately remains on its separate path.
     */
    public static boolean shouldUseUnifiedDefaultKeyboardGlassSurface(boolean toolbarShown,
                                                                      boolean keyboardShown,
                                                                      boolean roundedDockStyle,
                                                                      boolean keyboardGlassSurface) {
        return shouldUseUnifiedDefaultKeyboardGlassSurface(toolbarShown, keyboardShown,
            roundedDockStyle, keyboardGlassSurface, true);
    }

    /**
     * The same on the page the rows stand ({@code pageLiftsRows}, see {@code HomeKeyboardCover}):
     * on a page no keyboard lifts (Home) the keyboard draws over the dock and wears its own coat
     * of glass, so the two are never one surface and the dock's host stays above the keyboard's
     * column at both keyboard states.
     */
    public static boolean shouldUseUnifiedDefaultKeyboardGlassSurface(boolean toolbarShown,
                                                                      boolean keyboardShown,
                                                                      boolean roundedDockStyle,
                                                                      boolean keyboardGlassSurface,
                                                                      boolean pageLiftsRows) {
        return pageLiftsRows && toolbarShown && keyboardShown && !roundedDockStyle
            && keyboardGlassSurface;
    }

    /**
     * Whether that one expanded dock+keyboard surface is the material on screen yet, so the
     * keyboard-local coat of the same glass can come off.
     *
     * <p>Two things can hold it back, and only one of them always applies. The geometry does: until
     * the shared surface has actually laid out over the keyboard as well, taking the local coat off
     * uncovers the wallpaper. The blurred crop only applies when there is a frame to blur — with the
     * blur at 0, or under a live wallpaper that leaves Android holding no still, the tint alone is
     * the whole material and there is no crop to wait for.</p>
     *
     * <p>Waiting for one anyway is what made the keyboard read darker than the band above it: the
     * expanded surface already paints the dock's glass under the keyboard, and the local coat
     * painted the same translucent glass again on top. Two coats of one material is a visibly
     * darker keyboard, and no amount of matching the two recipes could have closed it.</p>
     */
    /**
     * Whether the dock's glass host is laid out over the keyboard too: its bottom reaches the
     * stack's bottom ({@code stackHeightPx}) and it is taller than the keyboard alone. The host
     * stands below the stack's top by the lane slack and its top inset, so its height is never
     * the stack's own.
     */
    public static boolean unifiedHostLaidOut(int hostBottomPx, int hostHeightPx,
                                             int stackHeightPx, int keyboardHeightPx) {
        return stackHeightPx > 0 && hostBottomPx >= stackHeightPx
            && hostHeightPx > keyboardHeightPx;
    }

    public static boolean unifiedKeyboardSurfaceIsTheMaterial(boolean geometryReady,
                                                              boolean blurEnabled,
                                                              boolean cropReady) {
        return geometryReady && (!blurEnabled || cropReady);
    }

    /**
     * The one gap between the screen's bottom edge and whatever surface stands on it: the dock's
     * rows, the keyboard under them, a status bar along the bottom, or the pane itself when the
     * stack is away. Floating keeps its card's gap ({@code capsuleBottomGapPx}); Docked is flush.
     * The minimal layout keeps the same gap as the normal one.
     *
     * <p>One number for every bottom-most surface, whichever it is, so the slide between two
     * places never lands on a different margin than it travelled toward: the keyboard used to
     * carry the Floating gap under its own host while the stack's margin dropped to zero, and the
     * stack's margin came back only once the keyboard was hidden at settle — the dock reached the
     * bottom with the slide and then stepped up by the gap (pong, 2026-09-28).
     */
    public static int bottomEdgeGapPx(boolean roundedDock, int capsuleBottomGapPx) {
        if (!roundedDock) return 0;
        return Math.max(0, capsuleBottomGapPx);
    }

    /**
     * Where the keyboard's "space under the keys" allowance lands, as a bottom margin under the
     * surface. Floating, the glass is a capsule that has to wrap the keys, so the allowance is a
     * taller gap under it and the whole surface lifts; padding there would leave an empty band of
     * glass below the last key row. Docked, the surface owns no gap at all.
     *
     * @param ownGapPx the gap this host carries under itself before the allowance: a keyboard
     *                 floating in a frame of its own keeps the card's gap here; one standing in
     *                 the accessory stack carries none, since the stack's own margin is the shared
     *                 bottom edge gap ({@link #bottomEdgeGapPx}) for the keyboard and the dock alike
     */
    public static int keyboardChinBottomMarginPx(boolean capsule, int ownGapPx, int chinPx) {
        return capsule ? Math.max(0, ownGapPx) + Math.max(0, chinPx) : 0;
    }

    /**
     * The same allowance as bottom padding inside the surface. Docked, the slab runs to the screen
     * edge, so the allowance goes here and only the keys move up — the material still reaches the
     * edge. Floating, it has gone into the margin above, and only the capsule's own inner padding
     * is left.
     */
    public static int keyboardChinBottomPaddingPx(boolean capsule, int innerPaddingPx, int chinPx) {
        return innerPaddingPx + (capsule ? 0 : Math.max(0, chinPx));
    }

    /**
     * The keyboard host's side margin: the surface's side gap keeps a docked capsule off the
     * screen's edges ({@code marginDp}, the chrome's side gap); inside a floating card
     * ({@code floatingForm}) it would only be more rim round the keys, and Docked is flush.
     */
    public static int keyboardHostSideMarginPx(boolean floatingForm, int marginDp, boolean capsule,
                                               float density) {
        return floatingForm ? 0 : com.termux.app.dock.DockLayoutPolicy.surfaceHorizontalInsetPx(
            marginDp, capsule, density);
    }

    /**
     * The keyboard host's top margin: a capsule in the stack keeps the keyboard gap above it; a
     * floating card's host runs straight up to its grab handle, and a Docked slice is flush.
     */
    public static int keyboardHostTopMarginPx(boolean capsule, boolean floatingForm,
                                              float density) {
        return capsule && !floatingForm
            ? com.termux.app.dock.UnderKeyboardBand.keyboardGapPx(density) : 0;
    }

    /**
     * True when the scheme's background color or the opacity slider repaints the surface.
     *
     * <p>"Match all surfaces" outranks both. An edited keyboard scheme sets a background swatch,
     * which used to drop the keyboard onto its own local surface painted in that colour — a
     * surface no dock/status opacity write reaches, so the keyboard sat visibly lighter than
     * every other surface until the keyboard section was reset. While surfaces are normalized the
     * keyboard renders the shared material and the scheme keeps only its key colours.</p>
     */
    public static boolean hasInAppKeyboardBackgroundOverride(boolean surfacesNormalized,
                                                             @Nullable Integer schemeBackgroundColor,
                                                             int backgroundOpacityPercent,
                                                             int sharedMaterialOpacityPercent) {
        if (surfacesNormalized)
            return false;
        // Compare against the opacity the shared dock material actually renders, not a
        // compile-time default: a detached row holding the shared number repaints nothing, and
        // judging it against a constant is what let a default flip silently split the unified
        // dock/keyboard/nav glass sheet on every install detached at the old value.
        return schemeBackgroundColor != null
            || backgroundOpacityPercent != sharedMaterialOpacityPercent;
    }

    /**
     * The prompt is worth showing only when the wallpaper read has already failed, the bands are
     * actually sourcing the wallpaper and the Look blurs it (Solid does not), the permission is the thing standing in the way, and the
     * user has not been asked before.
     */
    public static boolean shouldPromptForWallpaperRead(boolean readDenied, boolean wallpaperPassthrough,
                                                       boolean lookBlurs, boolean permissionGranted, boolean alreadyPrompted) {
        return readDenied && wallpaperPassthrough && lookBlurs && !permissionGranted && !alreadyPrompted;
    }

    /**
     * Puts the surfaces in the state wallpaper mode {@code enabled} calls for, and says whether
     * that was a switch of the mode itself. Only a switch changes the window theme (the wallpaper
     * theme shows the system wallpaper through the window), so only a switch needs the activity
     * recreated. A new wallpaper set while the mode is already on re-styles in place: a recreate
     * there closes an open Look editor and rebuilds the views an X11 display pane is drawn into.
     */
    public static boolean applyWallpaperModePreferences(@NonNull TermuxAppSharedPreferences preferences,
                                                        boolean enabled) {
        boolean wasEnabled = preferences.isUseSystemWallpaperEnabled();
        if (enabled) {
            // Already in wallpaper mode: a new wallpaper applied over the old one, not a switch
            // into the mode. The live values are the user's Look as it stands; the remembered
            // ones are from the last time the mode was off (or the install's first values) and
            // would put a stale blur and opacity over a Look picked since. Nothing to restore.
            if (wasEnabled) return false;
            preferences.setUseSystemWallpaperEnabled(true);
            int terminal = preferences.getWallpaperEnabledTerminalBackgroundOpacity();
            int appBar = preferences.getWallpaperEnabledAppBarOpacity();
            int blur = preferences.getWallpaperEnabledExtraKeysBlurRadius();
            // Restore the shared layer first, so every surface that was following it comes back
            // with it, then place the surfaces that remembered something different. Writing these
            // through the plain setters would have made each one overwrite the last, because while
            // they are linked they all name the same Global value.
            // Global is named outright: all glass, everywhere (the grid's first cell).
            preferences.lookGrid().write(LookGrid.Property.OPACITY, null, appBar);
            preferences.lookGrid().write(LookGrid.Property.FROST, null,
                FrostStops.nearestStopByBlur(blur));
            preferences.setSurfaceValueExact(TermuxAppSharedPreferences.SurfaceSlot.DOCK,
                TermuxAppSharedPreferences.SurfaceProperty.OPACITY, appBar);
            // The terminal's Opacity is its own key, outside the grid (ADR 0031 §4).
            preferences.setTerminalBackgroundOpacity(terminal);
            preferences.setSurfaceValueExact(TermuxAppSharedPreferences.SurfaceSlot.DOCK,
                TermuxAppSharedPreferences.SurfaceProperty.BLUR, blur);
        } else {
            preferences.setWallpaperEnabledTerminalBackgroundOpacity(preferences.getTerminalBackgroundOpacity());
            preferences.setWallpaperEnabledAppBarOpacity(preferences.getAppBarOpacity(TermuxAppSharedPreferences.terminalPageId()));
            preferences.setWallpaperEnabledExtraKeysBlurRadius(preferences.getExtraKeysBlurRadius(TermuxAppSharedPreferences.terminalPageId()));
            preferences.setUseSystemWallpaperEnabled(false);
            // Opaque and unblurred is a uniform state, so it belongs on the shared layer: every
            // surface goes opaque, including the ones this policy never named individually.
            preferences.lookGrid().write(LookGrid.Property.OPACITY, null, 100);
            preferences.lookGrid().write(LookGrid.Property.FROST, null,
                FrostStops.nearestStopByBlur(0));
            preferences.setSurfaceValueExact(TermuxAppSharedPreferences.SurfaceSlot.DOCK,
                TermuxAppSharedPreferences.SurfaceProperty.OPACITY, 100);
            preferences.setTerminalBackgroundOpacity(100);
            preferences.setSurfaceValueExact(TermuxAppSharedPreferences.SurfaceSlot.DOCK,
                TermuxAppSharedPreferences.SurfaceProperty.BLUR, 0);
        }
        return wasEnabled != enabled;
    }

    /**
     * Whether a {@code ComponentCallbacks2} trim level is real pressure, worth dropping the
     * pre-blurred wallpaper frames for. {@code TRIM_MEMORY_BACKGROUND} is not: the activity
     * manager sends it to the home process on every ordinary departure to another app, with memory
     * at its normal level, and rebuilding the frames on the way back cost a 481 ms frame (Pong,
     * 2026-09-09). {@code TRIM_MEMORY_MODERATE} and {@code TRIM_MEMORY_COMPLETE} only arrive when
     * the system is short and this process is far enough down the list to be reaped next — and
     * since API 34 they are not delivered at all (ComponentCallbacks2: "Apps are not notified of
     * this level since API level 34"), which makes a launcher on a current release keep its frames
     * until its own cache budget evicts them.
     */
    public static boolean trimReleasesBlurFrames(int trimLevel) {
        return trimLevel >= android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE;
    }

    /**
     * Whether a trim level reaches the pane pictures (Trmx spec B): real pressure, RUNNING_LOW
     * and above, but not UI_HIDDEN, which arrives on every ordinary departure from the home
     * screen, with the pictures still wanted on the way back.
     */
    public static boolean trimTouchesWindowPictures(int trimLevel) {
        return trimLevel >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
            && trimLevel != android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN;
    }
}
