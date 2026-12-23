package com.termux.app.chrome;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** A window-less stand-in for the Activity, so the chrome's ordering can be driven by hand. */
final class FakeChromeSurfaces implements ChromeRenderer.Surfaces {

    @NonNull private final Context context;

    FakeChromeSurfaces(@NonNull Context context) {
        this.context = context;
    }

    // ---- state the test drives
    boolean visible = true;
    boolean passthrough = true;
    boolean fullStatusBar;
    boolean rounded;
    int dockBlurRadiusDp = 12;
    boolean wallpaperSampleable = true;
    int statusBlurRadiusDp = 12;
    int orientation = Configuration.ORIENTATION_PORTRAIT;
    int glassBase = 0xFF1C1B1F;
    int accent = 0xFF3366FF;
    int dim = android.graphics.Color.TRANSPARENT;
    @NonNull final Rect frameRect = new Rect(0, 0, 100, 200);
    int systemWallpaperId = 3;
    boolean managedSource;
    boolean blurHealthy = true;
    /** Fancier Glass as the Activity would answer it; null is the default mode. */
    @Nullable GlassRefraction.Look look;
    @NonNull ChromeSpec spec = new ChromeSpec(true, false, 0, true, true, false, 1f, 12);

    /**
     * The chrome the apply itself asks for, which is how the Activity's apply behaves: it re-cuts
     * crops, dresses panes and completes the keyboard's reveal protocol, and any of those can say
     * something went stale. Set {@link #chrome} for the request to reach the renderer.
     */
    @Nullable ChromeRenderer chrome;
    int applyRequestsScopes;
    /** How many more applies make that request; the default lets every apply make it. */
    int applyRequestsRemaining = Integer.MAX_VALUE;

    // ---- what the test observes
    @NonNull final List<ChromeSpec> applied = new ArrayList<>();
    /** Run inside every apply, after it is recorded: what the apply does to the window. */
    @androidx.annotation.Nullable Runnable onApply;
    int invariantsEnforced;
    int terminalGlassFrostUpdates;
    int captureCount;
    int cacheClearedCallbacks;
    /** What the last top-pane frost pass told the window bar; null before any. */
    @Nullable Boolean windowBarEdge;
    @NonNull final List<Bitmap> inUse = new ArrayList<>();

    @NonNull
    @Override
    public Context context() {
        return context;
    }

    /**
     * The chrome views a test wants found, by id. Empty by default: with no inflated layout every
     * view-touching path must no-op safely, and that is what most of these tests drive.
     */
    @NonNull final java.util.Map<Integer, View> views = new java.util.HashMap<>();

    @Nullable
    @Override
    public View findChromeView(int viewId) {
        return views.get(viewId);
    }

    /** The preferences the Activity would hold; none unless a test sets them. */
    @Nullable TermuxAppSharedPreferences preferences;

    @Nullable
    @Override
    public TermuxAppSharedPreferences preferences() {
        return preferences;
    }

    // ---- the chrome glass (ChromeGlassHost)
    @Nullable com.termux.app.look.TrmxLookStore trmxLooks;
    boolean dockedForm = true;
    /** Each chrome card dressed, as the ground strip is told it: whether it is a hole. */
    @NonNull final java.util.Map<View, Boolean> chromeCards = new java.util.HashMap<>();

    @Nullable
    @Override
    public com.termux.app.look.TrmxLookStore trmxLooks() {
        return trmxLooks;
    }

    @Override
    public boolean dockedForm() {
        return dockedForm;
    }

    @Override
    public void onChromeCard(@NonNull View anchor, float radiusPx, boolean chromeHole) {
        chromeCards.put(anchor, chromeHole);
    }

    /** The legibility control as the preferences would answer it; Default unless a test moves it. */
    @NonNull LegibilityLevel legibility = LegibilityLevel.DEFAULT;

    @NonNull
    @Override
    public LegibilityLevel legibilityLevel() {
        return legibility;
    }

    /** Adaptive legibility as the preferences would answer it; on, so tests measure each rect. */
    boolean adaptive = true;

    @Override
    public boolean adaptiveLegibility() {
        return adaptive;
    }

    @Override
    public int orientation() {
        return orientation;
    }

    @Override
    public float dpToPx(float dp) {
        return dp;
    }

    @Override
    public int glassBaseColor() {
        return glassBase;
    }

    @Override
    public int accentColor() {
        return accent;
    }

    @Override
    public int wallpaperDimColor() {
        return dim;
    }

    /**
     * {@link ChromeRenderer.Surfaces#groundUnder}: the ground of the page in front, under every
     * rect; null leaves it at the wall-wide dim.
     */
    Integer frontGround;

    @Override
    public int groundUnder(@NonNull android.graphics.Rect screenRect) {
        return frontGround != null ? frontGround : dim;
    }

    /**
     * A bare window's glass tint (ARGB) and its Blur: a glass no blurrier sees the tint over the
     * ground, as the ground strip draws it ({@link ChromeRenderer.Surfaces#groundUnder(android.graphics.Rect, int)}).
     */
    int bareTint;
    int bareTintBlurDp;

    @Override
    public int groundUnder(@NonNull android.graphics.Rect screenRect, int glassBlurDp) {
        return seenThrough(groundUnder(screenRect), glassBlurDp);
    }

    @Override
    public int chromeGroundUnder(@NonNull android.graphics.Rect screenRect, int glassBlurDp) {
        return seenThrough(chromeGroundUnder(screenRect), glassBlurDp);
    }

    private int seenThrough(int ground, int glassBlurDp) {
        return glassBlurDp <= bareTintBlurDp ? WorkspaceGround.over(ground, bareTint) : ground;
    }

    /**
     * {@link ChromeRenderer.Surfaces#windowGroundUnder}: the ground as the strip draws it, windows
     * cut out of the tint; null leaves it at {@link #groundUnder}.
     */
    Integer windowGround;

    @Override
    public int windowGroundUnder(@NonNull android.graphics.Rect screenRect) {
        return windowGround != null ? windowGround : groundUnder(screenRect);
    }

    /**
     * {@link ChromeRenderer.Surfaces#chromeGroundUnder}: the ground as a chrome hole shows it; null leaves
     * it at {@link #groundUnder}. Read while {@link #barHole}.
     */
    Integer barGround;
    boolean barHole;

    @Override
    public int chromeGroundUnder(@NonNull android.graphics.Rect screenRect) {
        return barGround != null ? barGround : groundUnder(screenRect);
    }

    /** {@link ChromeRenderer.Surfaces#keyboardGroundUnder}; null leaves it at the ground of its other glasses. */
    Integer keyboardGround;

    @Override
    public int keyboardGroundUnder(@NonNull android.graphics.Rect screenRect, int glassBlurDp, boolean chrome) {
        return keyboardGround != null ? keyboardGround
            : ChromeRenderer.Surfaces.super.keyboardGroundUnder(screenRect, glassBlurDp, chrome);
    }

    @Override
    public boolean barIsChromeHole() {
        return barHole;
    }

    /** {@link ChromeRenderer.Surfaces#homeGround}; null leaves it at the wall-wide dim. */
    Integer homeGround;

    @Override
    public int homeGround() {
        return homeGround != null ? homeGround : dim;
    }

    /** {@link ChromeRenderer.Surfaces#paneGlassSlabs}: the panes are glass slabs. */
    boolean paneSlabs;

    @Override
    public boolean paneGlassSlabs() {
        return paneSlabs;
    }

    /** {@link ChromeRenderer.Surfaces#wallpaperHintColor}; transparent for none. */
    int wallpaperHint = 0;

    @Override
    public int wallpaperHintColor() {
        return wallpaperHint;
    }

    @Override
    public int outlineColor() {
        return 0xFF808080;
    }

    @Override
    public boolean roundedDockStyle() {
        return rounded;
    }

    @Override
    public float statusBarRimCornerRadiusPx() {
        return 24f;
    }

    @NonNull
    @Override
    public Rect wallpaperFrameRect() {
        return new Rect(frameRect);
    }

    @Override
    public boolean useManagedWallpaperSource() {
        return managedSource;
    }

    @Override
    public int systemWallpaperId() {
        return systemWallpaperId;
    }

    @NonNull
    @Override
    public File managedWallpaperExactFile() {
        return new File("/nonexistent/managed-wallpaper.png");
    }

    @Nullable
    @Override
    public WallpaperBlurCache.FrameCapture beginCapture(@NonNull Rect frameRect, @NonNull View wallpaperFrame) {
        captureCount++;
        return WallpaperBlurCache.FrameCapture.ready(Bitmap.createBitmap(Math.max(1, frameRect.width()),
            Math.max(1, frameRect.height()), Bitmap.Config.ARGB_8888));
    }

    @Nullable
    @Override
    public Bitmap bakeFrame(@NonNull Bitmap sourceBitmap, int blurRadiusDp, int vibrancy,
                            int frameTint, boolean hardware) {
        // No renderer here: the cache's own frame bookkeeping is what these tests drive.
        return blurRadiusDp <= 0 ? sourceBitmap : sourceBitmap.copy(Bitmap.Config.ARGB_8888, false);
    }

    @Override
    public boolean isFrameInUse(@Nullable Bitmap frame) {
        return frame != null && inUse.contains(frame);
    }

    @Override
    public void onCacheCleared() {
        cacheClearedCallbacks++;
    }

    @Nullable
    @Override
    public GlassRefraction.Look fancierGlassLook() {
        return look;
    }

    @Override
    public void onWindowBarFrostEdge(boolean drawsEdge) {
        windowBarEdge = drawsEdge;
    }

    @Override
    public boolean isActivityVisible() {
        return visible;
    }

    @Override
    public boolean wallpaperPassthroughEnabled() {
        return passthrough;
    }

    @Override
    public int effectiveDockBlurRadiusDp() {
        return dockBlurRadiusDp;
    }

    @Override
    public int effectiveStatusBarBlurRadiusDp() {
        return statusBlurRadiusDp;
    }

    @NonNull
    @Override
    public ChromeSpec buildChromeSpec() {
        return spec;
    }

    @Override
    public void applyChromeSpec(@NonNull ChromeSpec spec) {
        applied.add(spec);
        if (onApply != null) onApply.run();
        if (chrome != null && applyRequestsScopes != 0 && applyRequestsRemaining > 0) {
            applyRequestsRemaining--;
            chrome.requestSync(applyRequestsScopes);
        }
    }

    @Override
    public void enforceAccessoryFxInvariants() {
        invariantsEnforced++;
    }

    @Override
    public void updateTerminalGlassFrost() {
        terminalGlassFrostUpdates++;
    }

    @Override
    public boolean isBlurHealthy(@NonNull ChromeSpec spec) {
        return blurHealthy;
    }

    @Override
    public boolean wallpaperSampleable() {
        return wallpaperSampleable;
    }
}
