package com.termux.app.chrome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ColorFilter;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.PaneSurfaceStyle;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.Arrays;
import java.util.List;

/**
 * The Look's glass ({@link LookGlassSpec}: Global's blur, opacity, grain, tint and corners) as a
 * {@link PaneSurfaceStyle}, so a Home widget is dressed by {@link com.termux.app.terminal.PaneGlass}
 * exactly as a terminal pane is, from the same shared blur frames, film grain, rim, Fancier Glass
 * look and wallpaper pan. Only the numbers differ: these are Global's, never a detached surface's.
 *
 * <p>One per activity. It asks the blur cache for a frame only while a widget or the AI page's
 * pane wears it ({@link #setWorn}, {@link #setPaneWorn}), so a Home with no glass widget holds no
 * frame for them; the frame it handed
 * out is remembered ({@link #holds}) for the cache's in-use scan, as the panes' is.</p>
 */
public final class LookGlassStyle implements PaneSurfaceStyle, WidgetInkSource {

    /** What only the activity knows. */
    public interface Host {
        @Nullable TermuxAppSharedPreferences preferences();
        /** The view the wallpaper frame is captured against. */
        @Nullable View wallpaperFrame();
        /** Whether the readable picture is one to blur at all (not one nobody chose). */
        boolean wallpaperBlurs();
        /** The chrome's glass base colour, in the scheme; its alpha is ignored. */
        int glassBaseColor();
        /** Fancier Glass as it stands, or null for the plain frost. */
        @Nullable GlassRefraction.Look refraction();
        /**
         * The page whose widgets are being dressed, so its own Widgets and page cells apply
         * (ADR 0017); everywhere by default.
         */
        default int pageId() { return TermuxAppSharedPreferences.PAGE_WALL; }
        @Nullable WallpaperParallax parallax();
        /**
         * The glass this style wears in place of the Widgets element's, or null for that: a raised
         * surface answers {@link ElevatedGlass#lookSpec} here.
         */
        @Nullable default LookGlassSpec spec() { return null; }
    }

    @NonNull private final Context mContext;
    @NonNull private final ChromeRenderer mChrome;
    @NonNull private final Host mHost;
    private boolean mWorn;
    private boolean mPaneWorn;
    @Nullable private Bitmap mFrame;
    @Nullable private Bitmap mClearFrame;
    /**
     * The style a widget's own Opacity or Blur varies, or null for the page's own. A variant
     * shares its page's chrome, host and worn state and holds only its numbers and its frames.
     */
    @Nullable private final LookGlassStyle mPage;
    /** The widget's own Opacity percent and Blur dp; negative follows the Look. */
    private final int mOwnOpacity;
    private final int mOwnBlur;
    /**
     * The variants handed out and not yet retired, by identity and weakly, so a widget that is
     * gone costs nothing: the page asks each for its frame, which keeps that radius warm and
     * lets a bake that lands re-dress its widget ({@link #key}). Null on a variant.
     */
    @Nullable private final java.util.Map<LookGlassStyle, Boolean> mVariants;

    public LookGlassStyle(@NonNull Context context, @NonNull ChromeRenderer chrome,
                          @NonNull Host host) {
        mContext = context;
        mChrome = chrome;
        mHost = host;
        mPage = null;
        mOwnOpacity = -1;
        mOwnBlur = -1;
        mVariants = new java.util.WeakHashMap<>();
    }

    private LookGlassStyle(@NonNull LookGlassStyle page, int ownOpacity, int ownBlur) {
        mContext = page.mContext;
        mChrome = page.mChrome;
        mHost = page.mHost;
        mPage = page;
        mOwnOpacity = ownOpacity;
        mOwnBlur = ownBlur;
        mVariants = null;
    }

    /**
     * This glass with one widget's own Opacity (percent) and Blur (dp), a negative number
     * following the Look, or this style itself for none. It draws from the same shared blur
     * frames, one per radius the cache already bounds: a widget's own Blur costs a resident
     * frame at its stop, not a blur pass of its own. Give it back with {@link #retire} when the
     * widget stops wearing it.
     */
    @NonNull
    public LookGlassStyle widgetVariant(int ownOpacity, int ownBlur) {
        LookGlassStyle page = mPage != null ? mPage : this;
        if (ownOpacity < 0 && ownBlur < 0) return page;
        LookGlassStyle variant = new LookGlassStyle(page, ownOpacity, ownBlur);
        page.mVariants.put(variant, Boolean.TRUE);
        return variant;
    }

    /** A variant a widget no longer wears: the page stops asking for its frame. */
    public void retire(@Nullable PaneSurfaceStyle style) {
        if (!(style instanceof LookGlassStyle)) return;
        LookGlassStyle variant = (LookGlassStyle) style;
        if (variant.mPage == null || variant.mPage.mVariants == null) return;
        variant.mPage.mVariants.remove(variant);
        variant.mFrame = null;
        variant.mClearFrame = null;
    }

    /** Whether this is {@code page}'s variant for exactly these own numbers. */
    public boolean isVariantOf(@Nullable LookGlassStyle page, int ownOpacity, int ownBlur) {
        return mPage != null && mPage == page && mOwnOpacity == ownOpacity && mOwnBlur == ownBlur;
    }

    /** The page's own glass, whatever variant this is: what a widget following the Look wears. */
    @NonNull
    public LookGlassSpec followedSpec() {
        return (mPage != null ? mPage : this).spec();
    }

    /** The Look as stored this instant. */
    @NonNull
    public LookGlassSpec spec() {
        if (mPage != null) {
            // Under Trmx an own Blur brings that stop's grain, as a surface's own Blur does.
            int grain = mOwnBlur >= 0 && SheetLook.trmxLook(mHost.preferences()) != null
                ? com.termux.app.look.TrmxBlurStops.grainPercent(mOwnBlur) : -1;
            return mPage.spec().withOwn(mOwnOpacity, mOwnBlur, grain);
        }
        LookGlassSpec own = mHost.spec();
        if (own != null) return own;
        // The Card-form widgets wear the Widgets element (ADR 0017) on the page being drawn.
        // Under Trmx the widgets wear HOME_WIDGETS of the Trmx look instead.
        return SheetLook.widgets(SheetLook.trmxLook(mHost.preferences()),
            LookGlassSpec.read(mHost.preferences(),
                TermuxAppSharedPreferences.SurfaceSlot.WIDGETS, mHost.pageId()));
    }

    /**
     * Whether any widget wears this glass. Off, no frame is asked for and none is held; on, the
     * next pass asks for one, and its landing re-dresses the wearers through {@link #key}.
     */
    public void setWorn(boolean worn) {
        if (mWorn == worn) return;
        mWorn = worn;
        letGoUnlessWorn();
    }

    /**
     * Whether the AI page's pane wears this glass ({@link HomeCardDress}): a wearer beside Home's
     * widgets, so neither puts the other's frame down.
     */
    public void setPaneWorn(boolean worn) {
        if (mPaneWorn == worn) return;
        mPaneWorn = worn;
        letGoUnlessWorn();
    }

    private void letGoUnlessWorn() {
        if (worn()) return;
        mFrame = null;
        mClearFrame = null;
        if (mVariants != null) {
            for (LookGlassStyle variant : mVariants.keySet()) {
                variant.mFrame = null;
                variant.mClearFrame = null;
            }
        }
    }

    private boolean worn() {
        return mPage != null ? mPage.worn() : mWorn || mPaneWorn;
    }

    public boolean isWorn() {
        return worn();
    }

    /** Whether some widget is drawing {@code frame}; for the blur cache's in-use scan. */
    public boolean holds(@Nullable Bitmap frame) {
        if (frame == null) return false;
        if (frame == mFrame || frame == mClearFrame) return true;
        if (mVariants != null) {
            for (LookGlassStyle variant : mVariants.keySet()) {
                if (frame == variant.mFrame || frame == variant.mClearFrame) return true;
            }
        }
        return false;
    }

    /** The cache let every frame go; the next pass asks again. */
    public void onCacheCleared() {
        mFrame = null;
        mClearFrame = null;
        if (mVariants != null) {
            for (LookGlassStyle variant : mVariants.keySet()) {
                variant.mFrame = null;
                variant.mClearFrame = null;
            }
        }
    }

    /**
     * What the wearers are dressed with, frozen, for the chrome pass's change check: the Look's
     * numbers and the frames this style hands out now.
     */
    @NonNull
    public Object key() {
        GlassRefraction.Look refraction = paneGlassRefraction();
        List<Object> key = new java.util.ArrayList<>(Arrays.asList(spec(), worn(), paneGlassTintColor(),
            identity(paneGlassBlurFrame()), identity(paneGlassClearFrame()),
            new Rect(paneGlassBlurFrameRect()), identity(paneGlassFrostFilter()), refraction));
        // The widgets that hold an own Blur: asking keeps their radius warm, and a frame that
        // lands for one changes the key, so the page re-dresses it.
        if (mVariants != null && worn()) {
            // A set: the variants are held weakly and come in no fixed order.
            java.util.Set<Object> frames = new java.util.HashSet<>();
            for (LookGlassStyle variant : mVariants.keySet()) {
                if (variant.mOwnBlur >= 0) frames.add(identity(variant.paneGlassBlurFrame()));
            }
            key.add(frames);
        }
        return key;
    }

    /** Bitmaps and filters compare by identity: a new blur frame is a new bitmap. */
    @Nullable
    private static Object identity(@Nullable Object value) {
        return value == null ? null : new Identity(value);
    }

    private static final class Identity {
        private final Object mValue;
        Identity(@NonNull Object value) { mValue = value; }
        @Override public boolean equals(@Nullable Object other) {
            return other instanceof Identity && ((Identity) other).mValue == mValue;
        }
        @Override public int hashCode() { return System.identityHashCode(mValue); }
    }

    // ----- WidgetInkSource ---------------------------------------------------------------------

    @Override @NonNull public ChromeInk.Polarity widgetPolarity() {
        return mChrome.ink().widgetPolarity();
    }

    /**
     * Ready when the Look's glass needs no frame (no blur), or when the frame at Global's blur is
     * resident. Never asks for one: the wearers' own pass does that.
     */
    @Override public boolean widgetFrameReady() {
        LookGlassSpec spec = spec();
        if (!spec.wantsBlurFrame()) return true;
        boolean ready = mHost.wallpaperFrame() != null && mHost.wallpaperBlurs()
            && mChrome.blurCache().hasRadius(spec.blurDp);
        // A widget's own Blur is a radius nobody else may have asked for: ask once, off the main
        // thread, and the landing frame re-dresses it ({@link #key}).
        if (!ready && mPage != null && mOwnBlur >= 0 && mHost.wallpaperFrame() != null
            && mHost.wallpaperBlurs()) {
            mChrome.blurCache().obtain(spec.blurDp, mHost.wallpaperFrame());
        }
        return ready;
    }

    @Override @NonNull public OnGlass.Resolution widgetInk(@NonNull Rect rootRect, int body,
                                                           int veilColor, int textInk,
                                                           int graphicInk) {
        return mChrome.ink().widget(rootRect, body, veilColor, textInk, graphicInk,
            spec().opacityPercent);
    }

    @Override @Nullable public android.graphics.ColorMatrix widgetEvenOut(@NonNull Rect rootRect) {
        return mChrome.ink().widgetEvenOutMatrix(rootRect);
    }

    @Override public int widgetWallpaper(@NonNull Rect rootRect) {
        return mChrome.ink().widgetWallpaper(rootRect);
    }

    @Override public int wallpaperSample(@NonNull Rect rootRect) {
        return mChrome.ink().wallpaperSample(rootRect);
    }

    @Override public int wallpaperFallback() {
        return mChrome.ink().wallpaperFallback();
    }

    @Override public int wallpaperGeneration() {
        return mChrome.ink().wallpaperGeneration();
    }

    // ----- PaneSurfaceStyle --------------------------------------------------------------------

    @Override public boolean isPaneGlassActive() {
        return spec().slabShown();
    }

    @Override @Nullable public Bitmap paneGlassBlurFrame() {
        LookGlassSpec spec = spec();
        View wallpaperFrame = mHost.wallpaperFrame();
        if (!worn() || !spec.wantsBlurFrame() || wallpaperFrame == null || !mHost.wallpaperBlurs()) {
            mFrame = null;
            return null;
        }
        Bitmap frame = mChrome.blurCache().obtain(spec.blurDp, wallpaperFrame);
        mFrame = frame != null && !frame.isRecycled() ? frame : null;
        return mFrame;
    }

    @Override @Nullable public Bitmap paneGlassClearFrame() {
        LookGlassSpec spec = spec();
        View wallpaperFrame = mHost.wallpaperFrame();
        if (!worn() || !spec.slabShown() || wallpaperFrame == null || !mHost.wallpaperBlurs()) {
            mClearFrame = null;
            return null;
        }
        Bitmap clear = WallpaperFrostPainter.sharpFrame(mChrome.blurCache(),
            paneGlassRefraction(), spec.blurDp, wallpaperFrame);
        mClearFrame = clear != null && !clear.isRecycled() ? clear : null;
        return mClearFrame;
    }

    @Override @NonNull public Rect paneGlassBlurFrameRect() {
        return mChrome.blurCache().frameRectRef();
    }

    @Override public boolean paneGlassCrossfade() {
        return mChrome.blurCache().isCrossfadedRadius(spec().blurDp)
            && !com.termux.app.ReducedMotion.isEnabled(mContext);
    }

    @Override @Nullable public ColorFilter paneGlassFrostFilter() {
        return GlassFilters.frost(spec().opacityPercent);
    }

    @Override public int paneGlassTintColor() {
        LookGlassSpec spec = spec();
        GlassSurfaceFactory glass = mChrome.glass();
        // Under Trmx a Card-form widget also wears Trmx's Tint colour.
        if (mHost.spec() == null) {
            com.termux.app.look.TrmxLookStore trmxLook = SheetLook.trmxLook(mHost.preferences());
            // Trmx off: nothing is built or read here.
            if (trmxLook != null) glass = glass.withLook(SheetLook.widgetLook(trmxLook, glass.look()));
        }
        return glass.look(spec.tintPercent)
            .flatTint(spec.surfaceColor(mHost.glassBaseColor()));
    }

    @Override @Nullable public Drawable paneGlassGrainLayer() {
        int grain = paneGlassGrainStrength();
        return grain > 0 ? mChrome.glass().grainLayer(grain) : null;
    }

    @Override public int paneGlassGrainStrength() {
        return spec().grainPercent;
    }

    @Override public boolean paneGlassRimWanted() {
        return true;
    }

    @Override @Nullable public Drawable paneGlassRim(float radiusPx) {
        return mChrome.glass().rimDrawable(radiusPx);
    }

    @Override @Nullable public Drawable paneRimDrawable(float radiusPx) {
        return mChrome.glass().rimDrawable(radiusPx);
    }

    @Override public float paneGlassCornerRadiusPx() {
        return spec().cornerRadiusDp * mContext.getResources().getDisplayMetrics().density;
    }

    @Override public int paneCornerRadiusDp() {
        return spec().cornerRadiusDp;
    }

    /** A widget keeps its own spacing; the Look gives it none. */
    @Override public int paneGapDp() {
        return 0;
    }

    @Override @Nullable public WallpaperParallax wallpaperParallax() {
        return mHost.parallax();
    }

    @Override @Nullable public GlassRefraction.Look paneGlassRefraction() {
        return mHost.refraction();
    }
}
