package com.termux.app.chrome;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Trace;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.window.FramePipeline;
import com.termux.app.window.FrameStep;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The accessory chrome: the glass, blur, frost and backdrop treatment shared by the dock, the
 * in-app keyboard, the under-pill nav strip, the top pane, the command palette and the app drawer
 * plane.
 *
 * <p>All of it used to be ~130 methods and ~35 correlated fields on {@code TermuxActivity}, where
 * the pieces that must agree — the shared pre-blurred wallpaper frame, the per-surface "is the crop
 * still valid" bookkeeping, and the render pass that consumes both — sat over a thousand lines
 * apart. They are one mechanism, so they live in one module: the callers say <em>what changed</em>
 * through {@link #requestSync(int)} and the module decides what that costs.</p>
 *
 * <p>Everything the module needs from the Activity goes through {@link Surfaces}, which is what
 * makes the ordering testable without a window: build the spec, apply it, then let the frame
 * pipeline's table run. The commit is the table's {@link FrameStep#CHROME_COMMIT} step; it never
 * hooks a frame or commits on demand of its own.</p>
 */
public final class ChromeRenderer {

    /**
     * The Activity-side slots and lookups the chrome renders into. It is also the blur cache's
     * {@link WallpaperBlurCache.Source}: the wallpaper the frames are captured from is the same
     * wallpaper the rest of the chrome reads.
     */
    public interface Surfaces extends WallpaperBlurCache.Source {

        @NonNull Context context();

        /** Resolves a chrome view slot by id; null before inflation, or when the slot is absent. */
        @Nullable View findChromeView(int viewId);

        @Nullable TermuxAppSharedPreferences preferences();

        /**
         * The half of the wall whose look values the stack (the dock, its sheets and bands and
         * the keyboard) wears now (ADR 0013): the half whose rows it stands.
         */
        @NonNull
        default int stackLookPage() {
            return TermuxAppSharedPreferences.terminalPageId();
        }

        /**
         * The grain on the Dock's material, percent: the stored Dock value here; the activity
         * answers with the Dock's glass as the Look dresses it.
         */
        default int dockGrainPercent() {
            TermuxAppSharedPreferences preferences = preferences();
            return preferences != null ? preferences.getDockGlassGrain(stackLookPage())
                : com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_DOCK_GLASS_GRAIN;
        }

        /** How much accent the Dock's material mixes in, percent ({@link #dockGrainPercent}'s source). */
        default int dockTintPercent() {
            TermuxAppSharedPreferences preferences = preferences();
            return preferences != null ? preferences.getDockTintStrength(stackLookPage())
                : com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.DEFAULT_SURFACE_GLOBAL_TINT;
        }

        /** The grain on the status bar's glass, percent ({@link #dockGrainPercent}'s source). */
        default int statusGrainPercent() {
            TermuxAppSharedPreferences preferences = preferences();
            return preferences != null ? preferences.getStatusBarGrain(statusLookPage())
                : com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.DEFAULT_STATUS_BAR_GRAIN;
        }

        /** How much accent the status bar's glass mixes in, percent ({@link #dockGrainPercent}'s source). */
        default int statusTintPercent() {
            TermuxAppSharedPreferences preferences = preferences();
            return preferences != null ? preferences.getStatusBarTintStrength(statusLookPage())
                : com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.DEFAULT_SURFACE_GLOBAL_TINT;
        }

        /** The half of the wall whose look values the status bar wears now (ADR 0013). */
        @NonNull
        default int statusLookPage() {
            return TermuxAppSharedPreferences.terminalPageId();
        }

        /** The frames' Vibrancy: the stored glass Vibrancy, today's frame without preferences. */
        @Override
        default int glassVibrancyPercent() {
            TermuxAppSharedPreferences preferences = preferences();
            return preferences != null ? preferences.getSurfaceGlassVibrancy()
                : com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants
                    .TERMUX_APP.DEFAULT_SURFACE_GLASS_VIBRANCY;
        }

        /**
         * The frames' tint: the shared glass's Tint amount, hue and Opacity
         * ({@link GlassFrameTint}), none without preferences. The accent is resolved only when
         * the amount and the opacity leave the frame something to carry.
         */
        @Override
        default int glassFrameTint() {
            TermuxAppSharedPreferences preferences = preferences();
            if (preferences == null) return GlassFrameTint.NONE;
            int amount = preferences.getSurfaceGlobalValue(
                TermuxAppSharedPreferences.SurfaceProperty.TINT);
            int opacity = preferences.getSurfaceGlobalValue(
                TermuxAppSharedPreferences.SurfaceProperty.OPACITY);
            if (GlassFrameTint.strength(amount, opacity) <= 0f) return GlassFrameTint.NONE;
            return new GlassSurfaceFactory(this).look(amount).frameTint(opacity);
        }

        /**
         * The user's one legibility control, which multiplies every band's contrast target. Read
         * from the preferences' "Terminal contrast" choice; default while there are none.
         */
        @NonNull
        default LegibilityLevel legibilityLevel() {
            return LegibilityLevel.of(preferences());
        }

        /**
         * Whether each glass item measures the wallpaper behind itself ("Adaptive legibility");
         * off, every item reads the one measurement of the whole picture ({@link LegibilityScope}).
         */
        default boolean adaptiveLegibility() {
            TermuxAppSharedPreferences p = preferences();
            return p != null && p.isAdaptiveLegibility();
        }

        float dpToPx(float dp);

        // ---- theme values the glass material is mixed from

        int glassBaseColor();

        int accentColor();

        int outlineColor();

        /**
         * The launcher's own wallpaper dim — black at the user's slider percentage — which sits
         * under every glass surface and is part of what the chrome's ink is really standing on.
         * Transparent when the slider is at 0. Read, never changed: the slider is the user's.
         */
        default int wallpaperDimColor() {
            return android.graphics.Color.TRANSPARENT;
        }

        /**
         * The ground under {@code screenRect}: the dim of the wall page (or pages, at a seam)
         * the rect stands on, which on a Terminal page folds in the canvas tint when it is not
         * glass. Home never carries the terminal's tint. On a Workspace it holds the Wallpaper
         * tint whole, as glass shows it. Asked by the ink for a band or a widget instead of one
         * wall-wide dim (a pane asks {@link #windowGroundUnder}); the default is
         * {@link #wallpaperDimColor()} for hosts that have no per-page ground.
         */
        default int groundUnder(@androidx.annotation.NonNull android.graphics.Rect screenRect) {
            return wallpaperDimColor();
        }

        /**
         * {@link #groundUnder} as a glass blurred at {@code glassBlurDp} shows it: around a bare
         * window, a stored glass blurrier than the window's keeps its own frost and lays none of
         * the window's tint. The default is {@link #groundUnder}.
         */
        default int groundUnder(@androidx.annotation.NonNull android.graphics.Rect screenRect, int glassBlurDp) {
            return groundUnder(screenRect);
        }

        /** {@link #chromeGroundUnder} as a chrome glass blurred at {@code glassBlurDp} shows it. */
        default int chromeGroundUnder(@androidx.annotation.NonNull android.graphics.Rect screenRect, int glassBlurDp) {
            return chromeGroundUnder(screenRect);
        }

        /**
         * The ground the docked keyboard's own glass shows, blurred at {@code glassBlurDp}: a Linux
         * window's colour is laid over that glass, never under it. The default is
         * {@link #chromeGroundUnder} for {@code chrome}, else {@link #groundUnder}.
         */
        default int keyboardGroundUnder(@androidx.annotation.NonNull android.graphics.Rect screenRect, int glassBlurDp,
                                        boolean chrome) {
            return chrome ? chromeGroundUnder(screenRect, glassBlurDp)
                : groundUnder(screenRect, glassBlurDp);
        }

        /**
         * {@link #groundUnder} as the ground strip itself draws it, each Workspace window a hole in
         * the Wallpaper tint: the ground under something that stands inside a window (a pane's
         * floor and veil) or straight on the wallpaper, not on a glass. The default is
         * {@link #groundUnder}.
         */
        default int windowGroundUnder(@androidx.annotation.NonNull android.graphics.Rect screenRect) {
            return groundUnder(screenRect);
        }

        /**
         * {@link #groundUnder} as base chrome in the Floating style shows it: none of a
         * Workspace's tint ({@link WorkspaceGround#chromeAlpha}). Read only while
         * {@link #barIsChromeHole}. The default is {@link #groundUnder}.
         */
        default int chromeGroundUnder(@androidx.annotation.NonNull android.graphics.Rect screenRect) {
            return groundUnder(screenRect);
        }

        /**
         * Home's own ground: what a Home widget stands on wherever the wall is. A widget is
         * measured where it is laid out on its page, the slide left out, so the ground under that
         * rect now is whichever page is in front ({@link #groundUnder}): the Terminal's dim, while
         * the Terminal is. The default is {@link #wallpaperDimColor()}, as for
         * {@link #groundUnder}.
         */
        default int homeGround() {
            return wallpaperDimColor();
        }

        /**
         * Whether the terminal's panes are glass slabs, each drawing its own frame over the
         * ground strip, so their text stands on no page dim (ADR 0031 section 4).
         */
        default boolean paneGlassSlabs() {
            return false;
        }

        /**
         * The wallpaper as the system describes it ({@link WallpaperInk#hintColor}), for the ink
         * to assume until a sample is read; transparent when the launcher shows its own picture
         * or the system says nothing. Read, never changed.
         */
        default int wallpaperHintColor() {
            return android.graphics.Color.TRANSPARENT;
        }

        /** True while the dock (and the surfaces that follow it) render as floating capsules. */
        boolean roundedDockStyle();

        /** Corner radius baked into the status bar's containing stroke, 0 when it has none. */
        float statusBarRimCornerRadiusPx();

        /**
         * Whether the docked keyboard's glass lays no Workspace tint: the Floating style's card,
         * base chrome, a hole in the tint as the windows are. The default is false.
         */
        default boolean keyboardIsChromeHole() {
            return false;
        }

        /**
         * Whether the Dock's glass lays no Workspace tint: the Floating style's card, base chrome,
         * a hole in the tint as the windows are. Its ink is chosen on that face. The default is false.
         */
        default boolean dockIsChromeHole() {
            return false;
        }

        /**
         * Whether the window bar's glass lays no Workspace tint now
         * ({@code BarGlassView#laysChromeGround}): the Floating style, its frost up. The status
         * bar's content stands on that glass too. The default is false.
         */
        default boolean barIsChromeHole() {
            return false;
        }

        /**
         * True while the status bar is a band of the dock's own sheet of glass — ordered onto the
         * bottom edge with another band above it. The dock's material is already under it there,
         * so the bar takes no frost, no blur and no wash of its own.
         */
        default boolean statusBarOnDockPlank() {
            return false;
        }

        /**
         * Told after every top-pane frost pass whether the window bar's frost is now on screen
         * drawn through the program, whose gathered light is then the bar's edge; the bar's own
         * stroke follows it ({@link GlassSurfaceFactory#statusBarSurface(float, float, float, int,
         * GlassBackdropCache.Band, boolean)}). The frost is painted after the bar is dressed, so
         * the bar learns of it here rather than asking while it dresses. Also re-dresses the bar
         * when {@link #barIsChromeHole} changed, so its ink reads what the glass shows.
         */
        default void onWindowBarFrostEdge(boolean drawsEdge) {}

        /**
         * What leads the top edge's stack, which the strip behind the system status bar continues
         * in the docked style ({@link ChromeEdgeRule#statusInsetLead}); NONE while the strip is
         * not shown.
         */
        @NonNull
        default ChromeEdgeRule.TopLead topStackLead() {
            return roundedDockStyle() ? ChromeEdgeRule.TopLead.NONE
                : ChromeEdgeRule.TopLead.WINDOW_BAR;
        }

        /** The screen edge the status bar stands on. */
        @NonNull
        default com.termux.app.place.PlaceLayout.Edge statusBarEdge() {
            return com.termux.app.place.PlaceLayout.Edge.TOP;
        }

        /**
         * The status bar's edges that take no rim and no bend, as {@link ChromeEdgeRule} bits.
         * The live chrome answers from the shape model: Docked, only an edge facing the opening
         * is a rim and every join and screen edge is a seam; Floating has none. This default is
         * the same rule for a bar alone on its edge.
         */
        default int statusBarSeamEdges() {
            return roundedDockStyle() ? ChromeEdgeRule.NONE
                : ChromeEdgeRule.ALL & ~ChromeEdgeRule.innerEdge(statusBarEdge());
        }

        // ---- the wallpaper the blurred frames are captured from: WallpaperBlurCache.Source

        /** Bakes a captured frame with the frame bake; a fake overrides this to skip the blur. */
        @Nullable
        @Override
        default Bitmap bakeFrame(@NonNull Bitmap sourceBitmap, int blurRadiusDp, int vibrancy,
                                 int frameTint, boolean hardware) {
            return FrameBake.bake(context(), sourceBitmap, blurRadiusDp, vibrancy, frameTint, hardware);
        }

        /** Draws a composed frame straight into the frame bake's GPU pass. */
        @Nullable
        @Override
        default Bitmap bakeDrawing(@NonNull WallpaperBlurCache.FrameDrawing drawing, int blurRadiusDp,
                                   int vibrancy, int frameTint, boolean hardware) {
            return FrameBake.bakeDrawing(context(), drawing, blurRadiusDp, vibrancy, frameTint, hardware);
        }

        // ---- chrome state

        boolean isActivityVisible();

        boolean wallpaperPassthroughEnabled();

        /**
         * The wallpaper's live x-offset every frost follows, or null while no wallpaper here can
         * pan (a fake, or a host without a wall). See {@link WallpaperParallax}.
         */
        @Nullable
        default WallpaperParallax wallpaperParallax() {
            return null;
        }

        /**
         * Fancier Glass: the refraction every frost draws the shared frame through, or null for
         * the plain frost — the switch off, a wallpaper the launcher did not set, a phone below
         * API 33. See {@link FancierGlassPolicy}.
         */
        @Nullable
        default GlassRefraction.Look fancierGlassLook() {
            return null;
        }

        /**
         * The corner a full-pane plane's glass — the palette, the sheet, the drawer — is clipped
         * to, in px, so a plane's rim can follow its outline. 0 where the planes are square.
         */
        default float planeGlassCornerRadiusPx() {
            return 0f;
        }

        /** The dock's effective blur radius (0 while a live wallpaper or the slider disables it). */
        int effectiveDockBlurRadiusDp();

        /**
         * Whether the wallpaper on screen is a picture the glass may read (not the ROM's default
         * nobody chose). It tells a Look that wears no blur, which still gets clear glass, from a
         * radius of 0 that means no glass at all. False unless the host knows better.
         */
        default boolean wallpaperSampleable() {
            return false;
        }

        /** The app drawer's blur radius: the dock's, unless the drawer follows another look. */
        default int drawerBlurRadiusDp() {
            return effectiveDockBlurRadiusDp();
        }

        /**
         * The terminal sheet plane's blur radius: the top glass's ({@link
         * WallpaperFrostPainter#topGlassFrostRadiusDp}) unless the sheets follow another look.
         */
        default int terminalSheetBlurRadiusDp() {
            int radiusDp = effectiveDockBlurRadiusDp();
            return radiusDp > 0 ? radiusDp : effectiveStatusBarBlurRadiusDp();
        }

        /** The status bar's own effective blur radius; tuned apart from the dock's. */
        int effectiveStatusBarBlurRadiusDp();

        // ---- the render pass

        @NonNull ChromeSpec buildChromeSpec();

        void applyChromeSpec(@NonNull ChromeSpec spec);

        void enforceAccessoryFxInvariants();

        /** The terminal pane's own glass frost, which rides the same triggers as the top pane's. */
        void updateTerminalGlassFrost();

        /**
         * {@code bands}' rows were read off a stand-in frame and their own has landed
         * ({@link ChromeInk#onBlurFrameReady}): what was chosen from them (the keyboard's legends,
         * from {@link ChromeInk#bandFaces}) is measured again and pushed, repainting only where an
         * ink moved. Nothing by default.
         */
        default void rejudgeBandInks(@NonNull java.util.Set<GlassBackdropCache.Band> bands) {}

        /** Whether the blurred surfaces actually have a backdrop installed for this spec. */
        boolean isBlurHealthy(@NonNull ChromeSpec spec);

        // ---- the chrome glass ({@link ChromeGlassHost})

        /** The Trmx look every chrome glass resolves; null while there are no preferences. */
        @Nullable
        default com.termux.app.look.TrmxLookStore trmxLooks() {
            return null;
        }

        /** The glass service the chrome's glass joins; null before the window has one. */
        @Nullable
        default com.termux.app.glass.GlassService glassService() {
            return null;
        }

        /** Whether the layout wears the Docked style (the Floating style's base chrome is a hole). */
        default boolean dockedForm() {
            return true;
        }

        /** The Dock's own view, the control bar's glass entry; null without it. */
        @Nullable
        default View controlBarView() {
            return null;
        }

        /** Whether the Dock stands flush on the bottom edge across the screen (Docked). */
        default boolean controlBarFlushOnBottom() {
            return false;
        }

        /** Whether a stored wallpaper picture can still be made (not refused by the system). */
        default boolean wallpaperStillPossible() {
            return wallpaperSampleable();
        }

        /**
         * A chrome glass at {@code radiusPx} is being dressed for {@code anchor}: the ground strip
         * leaves it out of a Workspace's tint when {@code chromeHole}. Nothing by default.
         */
        default void onChromeCard(@NonNull View anchor, float radiusPx, boolean chromeHole) {}
    }

    // ------------------------------------------------------------------ scopes

    /** Coalesced accessory re-render: one build+apply plus the FX invariants, next main-loop pass. */
    public static final int SCOPE_ACCESSORY_RENDER = 1;
    /** Invalidates the dock/unified accessory crop alone: its geometry moved under a settled plane. */
    public static final int SCOPE_DOCK_BACKDROP = 1 << 1;
    /**
     * Invalidates the dock/unified accessory crop — what the old reason-keyword path
     * ({@code "wallpaper"}, {@code "style"}, {@code "blur"}) marked dirty.
     */
    public static final int SCOPE_BACKDROPS = SCOPE_DOCK_BACKDROP;
    /** Invalidates the keyboard-local crop as well; only the paths that touched all three pass it. */
    public static final int SCOPE_KEYBOARD_BACKDROP = 1 << 2;
    /** Throws away the shared pre-blurred wallpaper frames — the most expensive thing to request. */
    public static final int SCOPE_WALLPAPER_BLUR_CACHE = 1 << 3;
    /** Re-cuts the top pane's wallpaper frost (status inset band + window-bar pane) now. */
    public static final int SCOPE_TOP_PANE_FROST = 1 << 4;
    /**
     * Builds and applies a spec once before the frame this request lands in is laid out, no matter
     * how many callers ask for it in the meantime.
     *
     * <p>This used to run inline, inside the caller. Every path that moves the wall or re-lays the
     * dock asks for it several times over — the inset listener, the geometry pass, the place look,
     * the toolbar toggle each behaved as if they were the only caller — and two page changes cost
     * 27–38 full applies, 1.2–1.3 s of main thread, for a handful of distinct states (measured on
     * Pong, 2026-09-08). What every caller actually needs is "applied before the user sees the next
     * frame", so the apply now rides the frame's animation phase: after input, before layout and
     * draw. A request made from inside a traversal (an inset dispatch, a layout listener) has
     * missed that phase, so the frame pipeline's pre-draw hook commits it in the same frame and the
     * frame draws; what the apply moved is laid out on the next frame (ADR 0028: nothing cancels a
     * draw but the window's first frame).</p>
     */
    public static final int SCOPE_APPLY_THIS_FRAME = 1 << 5;
    /** Restarts the blur backstop heartbeat and arms the short recovery retry. */
    public static final int SCOPE_BLUR_HEALTH = 1 << 6;

    private static final long ACCESSORY_BLUR_BACKSTOP_MS = 300_000L;
    private static final long ACCESSORY_BLUR_RECOVERY_RETRY_MS = 120L;

    @NonNull private final Surfaces mSurfaces;
    @Nullable private final Executor mBlurWorker;
    private boolean mDestroyed;
    @NonNull private final SurfaceDirtyLedger mLedger = new SurfaceDirtyLedger();
    @NonNull private final WallpaperBlurCache mBlurCache;
    @NonNull private final ChromeInk mInk;
    @NonNull private final GlassSurfaceFactory mGlass;
    @NonNull private final WallpaperFrostPainter mFrost;

    @NonNull private final Handler mHandler = new Handler(Looper.getMainLooper());
    private boolean mRenderSyncPending;
    /** True only while {@link #mRenderSyncRunnable} is on the stack. */
    private boolean mRenderSyncRunning;
    /** Set when the render pass's own apply asked for another render pass. */
    private boolean mRenderSyncAskedForItself;

    /** True while a {@link #SCOPE_APPLY_THIS_FRAME} commit waits for its frame. */
    private boolean mCommitPending;

    /** The window's frame table; the commit is its {@link FrameStep#CHROME_COMMIT} step. */
    @NonNull private final FramePipeline mFrames;

    /** Whether a top-pane frost pass has run yet. */
    private boolean mFrostRanOnce;
    /** A top-pane frost pass was asked for before the first frame and waits for its pre-draw. */
    private boolean mFrostHeld;

    private final Runnable mRenderSyncRunnable;
    private final Runnable mBlurHeartbeatRunnable;
    private final Runnable mBlurRecoveryRunnable;

    /** A renderer with its own blur thread and a window-less frame pipeline. */
    public ChromeRenderer(@NonNull Surfaces surfaces) {
        this(surfaces, newBlurWorker());
    }

    /**
     * {@code blurWorker} null keeps every blur-cache miss synchronous, which is what a window-less
     * test wants. The renderer gets a frame pipeline of its own with no window, so its commit
     * rides a plain post.
     */
    public ChromeRenderer(@NonNull Surfaces surfaces, @Nullable Executor blurWorker) {
        this(surfaces, blurWorker, new FramePipeline());
    }

    /**
     * The production renderer: the Activity passes a worker so a blur-cache miss costs the main
     * thread nothing but a re-render when the frame lands, and the window's frame pipeline, whose
     * {@link FrameStep#CHROME_COMMIT} step this renderer binds.
     */
    public ChromeRenderer(@NonNull Surfaces surfaces, @Nullable Executor blurWorker,
                          @NonNull FramePipeline frames) {
        mSurfaces = surfaces;
        mBlurWorker = blurWorker;
        mFrames = frames;
        frames.bind(FrameStep.CHROME_COMMIT, this::runFrameStep);
        mRenderSyncRunnable = () -> runRenderSync(mSurfaces.buildChromeSpec());
        mBlurHeartbeatRunnable = new Runnable() {
            @Override
            public void run() {
                if (!mSurfaces.isActivityVisible()) {
                    return;
                }
                ChromeSpec spec = mSurfaces.buildChromeSpec();
                if (!spec.toolbarShown || !spec.blurEnabled) {
                    return;
                }
                if (!mSurfaces.isBlurHealthy(spec)) {
                    mLedger.markAllBackdropsDirty();
                    requestSync(SCOPE_BACKDROPS | SCOPE_ACCESSORY_RENDER);
                }
                mHandler.postDelayed(this, ACCESSORY_BLUR_BACKSTOP_MS);
            }
        };
        mBlurRecoveryRunnable = () -> {
            if (!mSurfaces.isActivityVisible()) {
                return;
            }
            ChromeSpec spec = mSurfaces.buildChromeSpec();
            if (!spec.toolbarShown || !spec.blurEnabled) {
                return;
            }
            if (!mSurfaces.isBlurHealthy(spec)) {
                mLedger.markAllBackdropsDirty();
            }
            requestSync(SCOPE_BACKDROPS | SCOPE_ACCESSORY_RENDER);
        };
        // Every frost crop was cut from a frame that a clear destroys — and so was every wallpaper
        // sample the chrome's ink was measured from, so the two go stale together, always.
        // The byte budget is the phone's tier of it (ADR 0065).
        mBlurCache = new WallpaperBlurCache(surfaces, this::onBlurFramesCleared,
            com.termux.app.memory.MemoryBudget.of(surfaces.context())
                .budget(WallpaperBlurCache.DEFAULT_MAX_CACHED_WALLPAPER_BLUR_BYTES), blurWorker,
            blurWorker == null ? null : mHandler::post,
            blurWorker == null ? null : this::onBlurFrameReady);
        // Stored glass glides with a slide as live glass does: both read this cache's glides.
        FrameGlide.setSource(mBlurCache);
        // A Layered photo's glass keeps each Home page's frame for a return, as many pages as the
        // phone's memory tier affords (ADR 0065): a return then costs no re-cut.
        mBlurCache.setPagesKept(layeredPagesKept(
            com.termux.app.memory.MemoryBudget.of(surfaces.context()).tier()));
        // A veil has to be applied before the frame that resolved it is drawn. SCOPE_ACCESSORY_RENDER
        // alone is not enough: a pass that asks for a successor only gets one when it also left
        // something in the ledger dirty, and a veil touches nothing the ledger tracks, so the
        // request was dropped every time and the band was never veiled. The commit is gated on the
        // frame instead of on the ledger, so it cannot be declined.
        mInk = new ChromeInk(surfaces, mBlurCache,
            () -> requestSync(SCOPE_APPLY_THIS_FRAME | SCOPE_ACCESSORY_RENDER));
        mGlass = new GlassSurfaceFactory(surfaces, mInk);
        mFrost = new WallpaperFrostPainter(surfaces, mBlurCache, mLedger);
    }

    /**
     * Dresses every glass surface again from the current state, as a launch does: the ink's
     * memory is dropped (polarity included), every crop is marked stale and one full pass is
     * asked for. A change that moves the whole chrome at once, such as the Style, calls this
     * instead of nudging the layers it thinks it touched.
     */
    public void redressFromState() {
        mInk.resetForRedress();
        mLedger.markAllBackdropsDirty();
        mLedger.markFrostDirty();
        requestSync(SCOPE_BACKDROPS | SCOPE_KEYBOARD_BACKDROP | SCOPE_TOP_PANE_FROST
            | SCOPE_APPLY_THIS_FRAME | SCOPE_ACCESSORY_RENDER);
    }

    /**
     * The chrome starts travelling across the seam: its bands keep the even-out they stand on
     * ({@link ChromeInk#holdEvenOut}), so ground moving under them books no whole apply per frame.
     */
    public void holdEvenOut() {
        mInk.holdEvenOut();
    }

    /**
     * The travel is over and the landed frame is drawn: the even-out is let go, and if any band
     * was held off ground it has since left, one pass measures it where it rests. Called after the
     * landing frame, never in it, so the pass this books falls on a frame where nothing moves.
     */
    public void settleEvenOut() {
        if (!mInk.releaseEvenOut()) return;
        Trace.beginSection("Chrome.settleEvenOut");
        try {
            requestSync(SCOPE_APPLY_THIS_FRAME | SCOPE_ACCESSORY_RENDER);
        } finally {
            Trace.endSection();
        }
    }

    /** Whether {@link #holdEvenOut} is in force and not yet settled. */
    public boolean isEvenOutHeld() {
        return mInk.isEvenOutHeld();
    }

    /** Set while {@link #commit} runs its apply. */
    private boolean mCommitRunning;

    /** An apply was asked for from inside the running commit's first apply: it applies once more. */
    private boolean mApplyAskedInCommit;

    /** The commit's one extra apply is running; a request now books the next commit. */
    private boolean mExtraApplyRunning;

    /**
     * A top-pane frost was asked for while the frame's commit was booked: the commit runs it after
     * its apply, unless the apply ran one itself, so the frame cuts the frost once.
     */
    private boolean mFrostOwedToCommit;

    /**
     * Whether an apply asked for now is folded into the post-layout render pass instead of booking
     * another commit: only from inside a commit, and only while the even-out is held for a
     * crossing ({@link #holdEvenOut}), so nothing at rest changes.
     */
    boolean foldsIntoRenderPass() {
        return mCommitRunning && mInk.isEvenOutHeld();
    }

    /**
     * The shared pre-blurred frames have gone. Every crop cut from one is stale, and so is every
     * wallpaper sample the chrome's ink was measured from — one callback for both, so no path can
     * drop the frames and leave the ink believing in a wallpaper that is no longer there.
     */
    private void onBlurFramesCleared() {
        mLedger.markFrostDirty();
        mInk.framesCleared();
    }

    /** One low-priority thread: decodes and blurs are sequential, and never on the main thread. */
    @NonNull
    public static Executor newBlurWorker() {
        return Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "wallpaper-blur");
            thread.setPriority(Thread.NORM_PRIORITY - 1);
            return thread;
        });
    }

    /**
     * A frame the worker finished has just been filed. Every surface that drew nothing for want of
     * it takes it now: the accessory backdrops, the keyboard's, the top pane's frost and the
     * terminal glass, then one coalesced render.
     */
    private void onBlurFrameReady() {
        if (mDestroyed) return;
        mLedger.markAllBackdropsDirty();
        mLedger.markFrostDirty();
        mSurfaces.updateTerminalGlassFrost();
        // A band whose rows were read off a stand-in for want of this frame (the keyboard after a
        // Glass edit) is re-judged now, on the frame it really shows, rather than left to whatever
        // the render pass below happens to re-ask.
        java.util.Set<GlassBackdropCache.Band> stale = mInk.onBlurFrameReady();
        if (!stale.isEmpty()) mSurfaces.rejudgeBandInks(stale);
        requestSync(SCOPE_BACKDROPS | SCOPE_KEYBOARD_BACKDROP | SCOPE_TOP_PANE_FROST
            | SCOPE_ACCESSORY_RENDER);
    }

    // ------------------------------------------------------------------- entry

    /**
     * The chrome's single "something changed" entry point. Each bit is exactly one of the requests
     * the Activity used to make by hand, so a call site keeps costing precisely what it did before:
     * a layout pass asks for {@link #SCOPE_ACCESSORY_RENDER} alone, and only a radius change may
     * ask for {@link #SCOPE_WALLPAPER_BLUR_CACHE}.
     *
     * <p>Work runs in dependency order — drop the shared frames, invalidate the crops that were cut
     * from them, then re-render — and both passes are coalesced: the apply to one commit before the
     * frame's layout ({@link #SCOPE_APPLY_THIS_FRAME}), the accessory render to one pass after it
     * ({@link #SCOPE_ACCESSORY_RENDER}), no matter how many callers ask for either.</p>
     */
    public void requestSync(int scopes) {
        if (scopes == 0 || mDestroyed) {
            // After onDestroy the worker is gone and the views are going; a request that still
            // arrives from the activity's own teardown has nothing to render into.
            return;
        }
        // The scopes ride in the section name so a trace shows which kind of request each caller
        // made; the concatenation only happens while a trace is being recorded.
        Trace.beginSection(tracing() ? "Chrome.requestSync " + scopes : "Chrome.requestSync");
        try {
            sync(scopes);
        } finally {
            Trace.endSection();
        }
    }

    /**
     * A full apply against settled layout — a pre-draw gate's, which cannot wait for a post. It is
     * the very pass a pending accessory render would run a moment later, so while one is pending
     * it runs in that one's place: the posted pass is withdrawn and a follow-up is booked only if
     * this one left something stale. With nothing pending it is a plain apply.
     */
    public void applySettled(@NonNull ChromeSpec spec) {
        if (!mRenderSyncPending) {
            mSurfaces.applyChromeSpec(spec);
            return;
        }
        mHandler.removeCallbacks(mRenderSyncRunnable);
        runRenderSync(spec);
    }

    private void runRenderSync(@NonNull ChromeSpec spec) {
        mRenderSyncPending = false;
        mRenderSyncAskedForItself = false;
        // What the pass is for is re-cutting the crops that went stale under settled geometry.
        // Anything the apply below invalidates is therefore work this pass cannot do — it has
        // already read the geometry — and earns the one follow-up pass; anything it merely asks
        // for again does not. Two page changes cost 37 of these passes for a handful of distinct
        // states, because the apply asks unconditionally (Pong, 2026-09-09).
        long dirtyBefore = mLedger.dirtyGeneration();
        mRenderSyncRunning = true;
        Trace.beginSection("Chrome.renderSync");
        try {
            mSurfaces.applyChromeSpec(spec);
            mSurfaces.enforceAccessoryFxInvariants();
        } finally {
            mRenderSyncRunning = false;
            Trace.endSection();
        }
        if (mRenderSyncAskedForItself && mLedger.dirtyGeneration() != dirtyBefore) {
            requestSync(SCOPE_ACCESSORY_RENDER);
        }
    }

    /**
     * Whether a trace is being recorded, and whether we may even ask. {@code Trace.isEnabled}
     * arrived in API 29 and this app runs from 26, where the call site does not resolve at all —
     * every chrome request threw {@link NoSuchMethodError} on Android 8 and 9, which for a home
     * screen is the whole screen. Below 29 the plain section name is used.
     */
    private static boolean tracing() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && Trace.isEnabled();
    }

    private void sync(int scopes) {
        noteChromeShade();
        if ((scopes & SCOPE_WALLPAPER_BLUR_CACHE) != 0) {
            mBlurCache.clear();
        }
        if ((scopes & SCOPE_DOCK_BACKDROP) != 0) {
            mLedger.markDirty(SurfaceDirtyLedger.Backdrop.ACCESSORY);
        }
        if ((scopes & SCOPE_KEYBOARD_BACKDROP) != 0) {
            mLedger.markDirty(SurfaceDirtyLedger.Backdrop.IN_APP_KEYBOARD);
        }
        if ((scopes & SCOPE_APPLY_THIS_FRAME) != 0) {
            if (foldsIntoRenderPass()) {
                // Asked from inside the frame's own commit while the chrome travels across the
                // seam (the ink measuring a band's new dress, mostly): the post-layout pass that
                // follows applies the whole spec again anyway, so it is that pass, not a second
                // whole apply before this frame's draw (24 ms of a drag frame on pong).
                scopes |= SCOPE_ACCESSORY_RENDER;
            } else if (mCommitRunning && !mExtraApplyRunning) {
                // Asked from inside the commit's own apply: the commit applies once more at its
                // end, in the same step, rather than booking one that would run late in pre-draw.
                mApplyAskedInCommit = true;
            } else {
                scheduleCommit();
            }
        }
        if ((scopes & SCOPE_TOP_PANE_FROST) != 0) {
            if (mCommitPending) {
                // The frame's commit is booked and runs before this frame draws: the frost goes
                // with it, cut once against what its apply leaves, rather than now and again
                // after the apply moved the bands (5.5 ms of a drag frame on pong, twice).
                mFrostOwedToCommit = true;
            } else if (!holdFrostForFirstFrame()) {
                runTopPaneFrost();
            }
        }
        if ((scopes & SCOPE_ACCESSORY_RENDER) != 0) {
            if (mRenderSyncRunning) {
                // The pass that would run is the pass asking. It decides for itself, once, at the
                // end of its run — from whether it left anything stale — rather than each caller
                // inside it booking a successor.
                mRenderSyncAskedForItself = true;
            } else if (!mRenderSyncPending) {
                mRenderSyncPending = true;
                mHandler.post(mRenderSyncRunnable);
            }
        }
        if ((scopes & SCOPE_BLUR_HEALTH) != 0) {
            restartBlurHeartbeat();
            scheduleBlurRecovery();
        }
    }

    /**
     * Publishes the chrome's ink polarity and its nominal glass to {@link ChromeShade}, so the
     * structural constants three packages away — the glass rim, the drawer's card washes, the
     * menus' selection highlight — can follow the same answer the inks do without each of them
     * needing a path back to this object.
     *
     * <p>Done on every sync rather than on a mode callback: a sync is exactly the pass a wallpaper,
     * palette or theme change already runs through, and the work is a handful of comparisons.</p>
     *
     * <p>{@link ChromeInk#polarity()} is the source of truth, but it is a vote of the bands that
     * have been measured, and before any band has asked {@link ChromeInk#onGlass} it answers with
     * its own default rather than with a measurement. Until then the mode's own glass casts the
     * vote, which is the same rule applied to the one colour that is known.</p>
     */
    private void noteChromeShade() {
        int base = mSurfaces.glassBaseColor();
        boolean measured = false;
        for (GlassBackdropCache.Band band : GlassBackdropCache.Band.values()) {
            if (mInk.backdrops().hasSample(band)) {
                measured = true;
                break;
            }
        }
        ChromeShade.note(measured ? mInk.polarity() : ChromeShade.polarityOf(base), base);
    }

    private void runTopPaneFrost() {
        mFrostRanOnce = true;
        // Whatever pass was owed is this one: it cuts against the state as it is now.
        mFrostOwedToCommit = false;
        Trace.beginSection("Frost.updateTopPane");
        try {
            mFrost.updateTopPane();
        } finally {
            Trace.endSection();
        }
    }

    // ------------------------------------------------------- first-frame frost hold

    /**
     * Whether this top-pane frost pass waits for the first frame's pre-draw instead of running now.
     *
     * <p>A cold start asked for the pass from onCreate, onStart, both onResumes and every apply
     * before anything was drawn — 6 to 19 ms each on Pong, nine of them ahead of the first frame,
     * and every one before the first layout cut its frost against views that had no size yet.
     * Nobody sees any of them until that frame draws, so the passes after the first are folded into
     * one, run by this renderer's step in that frame's pre-draw against settled layout. The first
     * still runs at once: it is what asks the blur worker for the frames the backdrop, the gutter
     * and the panes need, and those take long enough that asking late would show later.</p>
     */
    private boolean holdFrostForFirstFrame() {
        if (!mFrames.isBeforeFirstFrame() || !mFrostRanOnce) return false;
        mFrostHeld = true;
        return true;
    }

    /**
     * The renderer's step in the frame table: the commit this frame owes, then a frost held for the
     * first frame once that frame has come, cut against what the apply laid out.
     */
    private void runFrameStep() {
        if (mCommitPending) commit();
        if (mFrostHeld && !mFrames.isBeforeFirstFrame()) {
            mFrostHeld = false;
            if (!mDestroyed) runTopPaneFrost();
        }
    }

    /** True while a top-pane frost pass waits for the first frame. */
    boolean isFrostHeldForFirstFrame() {
        return mFrostHeld;
    }

    /** True while a coalesced accessory render is waiting for its main-loop turn. */
    public boolean isRenderSyncPending() {
        return mRenderSyncPending;
    }

    /** True while a {@link #SCOPE_APPLY_THIS_FRAME} commit is waiting for its frame. */
    public boolean isCommitPending() {
        return mCommitPending;
    }

    // ------------------------------------------------------------------ commit

    /**
     * Books the one apply pass for this frame: the commit is marked owed and the frame pipeline is
     * asked for a frame. The pipeline runs it in the frame's animation phase (before layout, so the
     * layout that follows sees the applied visibilities) or, asked after that phase, in its
     * pre-draw hook. A caller that needs the apply before the next frame asks the pipeline for a
     * named flush; the renderer never commits on demand.
     */
    private void scheduleCommit() {
        if (mCommitPending) {
            return;
        }
        mCommitPending = true;
        // An empty marker inside whoever booked the commit, so a trace names the caller of every
        // whole apply (the booking is once per frame at most, so this costs nothing at rest).
        Trace.beginSection("Chrome.bookCommit");
        Trace.endSection();
        mFrames.requestFrame(FrameStep.CHROME_COMMIT);
    }

    private void commit() {
        if (!mCommitPending) {
            return;
        }
        unscheduleCommit();
        if (mDestroyed) {
            // Booked before onDestroy, delivered after it: applying the spec now would cut fresh
            // backdrops from a blur cache whose worker has been shut down.
            mFrostOwedToCommit = false;
            return;
        }
        Trace.beginSection("Chrome.commit");
        // The commit applies the whole spec, which is the very pass an accessory render asked for
        // before it would run a moment later: that render is withdrawn (a request made during or
        // after the apply books its own).
        boolean withdrewRender = mRenderSyncPending;
        if (withdrewRender) {
            mHandler.removeCallbacks(mRenderSyncRunnable);
            mRenderSyncPending = false;
        }
        mCommitRunning = true;
        try {
            mSurfaces.applyChromeSpec(mSurfaces.buildChromeSpec());
            if (mApplyAskedInCommit) {
                // At most one extra apply: a request during it books the next commit.
                mApplyAskedInCommit = false;
                mExtraApplyRunning = true;
                mSurfaces.applyChromeSpec(mSurfaces.buildChromeSpec());
            }
        } finally {
            mApplyAskedInCommit = false;
            mExtraApplyRunning = false;
            mCommitRunning = false;
            Trace.endSection();
        }
        if (withdrewRender) mSurfaces.enforceAccessoryFxInvariants();
        // A frost asked for while this commit was booked, which its apply did not run itself.
        if (mFrostOwedToCommit) {
            mFrostOwedToCommit = false;
            if (!holdFrostForFirstFrame()) runTopPaneFrost();
        }
    }

    /** Drops the owed commit; the pipeline's booked frame then finds nothing to do here. */
    private void unscheduleCommit() {
        mCommitPending = false;
    }

    /**
     * A new wallpaper (or a wallpaper the app can suddenly read) invalidates every pre-blurred
     * frame and every crop taken from one — but tagged as a wallpaper change, so the surface that
     * refills each radius crossfades into it rather than swapping outright. Cleared directly rather
     * than through {@link #SCOPE_WALLPAPER_BLUR_CACHE}, which is the untagged clear a rotation or a
     * radius change asks for.
     */
    public void onWallpaperChanged() {
        mBlurCache.clearForWallpaperChange();
        requestSync(SCOPE_BACKDROPS | SCOPE_ACCESSORY_RENDER);
    }

    /**
     * Every pre-blurred wallpaper frame describes the orientation and frame it was captured in; a
     * rotation makes all of them wrong at once. The same callback also carries changes that leave
     * the frames right — a hardware keyboard, navigation, screen layout — so the cache decides by
     * comparing its recorded source rather than clearing on every call.
     */
    public void onConfigurationChanged() {
        mBlurCache.dropIfSourceMoved();
    }

    /**
     * A bar has changed edge, so every crop cut against where a surface used to be is stale. Same
     * treatment a turn of the screen gets — the cache goes if the frame it was cut from has moved,
     * and every backdrop is re-cut on the next pass rather than per frame.
     */
    public void onArrangementChanged() {
        mBlurCache.dropIfSourceMoved();
        mLedger.markAllBackdropsDirty();
    }

    /**
     * Real memory pressure ({@link ChromePolicy#trimReleasesBlurFrames}): a home app that keeps
     * several full-screen blur bitmaps alive is exactly what aggressive vendor memory killers reap
     * first. Everything released here is rebuilt on demand through the ledger — one decode and
     * blur per radius on the way back in, which is why an ordinary trip to the background does not
     * reach this method.
     */
    public void onTrimMemory() {
        mBlurCache.clear();
        mLedger.markAllBackdropsDirty();
    }

    /**
     * Drops every pending chrome pass — the frame's commit, the coalesced render, the blur backstop
     * heartbeat and the short recovery retry. For the paths that are tearing the visible chrome
     * down (onStop).
     */
    public void cancelPendingWork() {
        unscheduleCommit();
        mFrostOwedToCommit = false;
        mHandler.removeCallbacks(mRenderSyncRunnable);
        mHandler.removeCallbacks(mBlurHeartbeatRunnable);
        mHandler.removeCallbacks(mBlurRecoveryRunnable);
        mRenderSyncPending = false;
        mRenderSyncAskedForItself = false;
    }

    /**
     * The narrower cancel the in-place session recovery does: the pending render and the backstop
     * heartbeat go, but the short recovery retry stays armed so a reset that lands mid-blur still
     * gets its follow-up pass, and a commit already booked for this frame still lands — the
     * activity stays on screen through a recovery.
     */
    public void cancelPendingRender() {
        mHandler.removeCallbacks(mRenderSyncRunnable);
        mHandler.removeCallbacks(mBlurHeartbeatRunnable);
        mRenderSyncPending = false;
        mRenderSyncAskedForItself = false;
    }

    public void onDestroy() {
        mDestroyed = true;
        // Nothing may be left held; a torn-down renderer just drops it.
        mFrostHeld = false;
        if (mBlurWorker instanceof ExecutorService) {
            ((ExecutorService) mBlurWorker).shutdownNow();
            // A job it never ran never posts back: the loans its capture took are given back here.
            mBlurCache.abandonQueuedJobs();
        }
        unscheduleCommit();
        mHandler.removeCallbacks(mBlurHeartbeatRunnable);
        mHandler.removeCallbacks(mBlurRecoveryRunnable);
        mBlurCache.clear();
    }

    // ------------------------------------------------------------- collaborators

    /**
     * The per-surface "what is painted where" bookkeeping. For the render pass that installs and
     * checks crops; a caller that only wants to say a crop went stale uses {@link #requestSync}.
     */
    @NonNull
    public SurfaceDirtyLedger ledger() {
        return mLedger;
    }

    @NonNull
    public WallpaperBlurCache blurCache() {
        return mBlurCache;
    }

    /** What the renderer reads of the activity; {@link ChromeGlassHost} reads the same. */
    @NonNull
    public Surfaces surfaces() {
        return mSurfaces;
    }

    /**
     * What colour a piece of chrome should be drawn in, given what it is standing on. The one
     * accessor for legibility on glass; see {@link ChromeInk#onGlass}.
     */
    @NonNull
    public ChromeInk ink() {
        return mInk;
    }

    @NonNull
    public GlassSurfaceFactory glass() {
        return mGlass;
    }

    @NonNull
    public WallpaperFrostPainter frost() {
        return mFrost;
    }

    // ------------------------------------------------------------- blur health

    private void restartBlurHeartbeat() {
        mHandler.removeCallbacks(mBlurHeartbeatRunnable);
        ChromeSpec spec = mSurfaces.buildChromeSpec();
        if (mSurfaces.isActivityVisible() && spec.toolbarShown && spec.blurEnabled) {
            mHandler.postDelayed(mBlurHeartbeatRunnable, ACCESSORY_BLUR_BACKSTOP_MS);
        }
    }

    private void scheduleBlurRecovery() {
        mHandler.removeCallbacks(mBlurRecoveryRunnable);
        ChromeSpec spec = mSurfaces.buildChromeSpec();
        if (mSurfaces.isActivityVisible() && spec.toolbarShown && spec.blurEnabled) {
            mHandler.postDelayed(mBlurRecoveryRunnable, ACCESSORY_BLUR_RECOVERY_RETRY_MS);
        }
    }

    /** How many Home pages' glass frames a Layered photo keeps a radius, by memory tier. */
    static int layeredPagesKept(@NonNull com.termux.app.memory.MemoryTier tier) {
        switch (tier) {
            case HIGH: return 4;
            case MID: return 2;
            default: return 1;
        }
    }
}
