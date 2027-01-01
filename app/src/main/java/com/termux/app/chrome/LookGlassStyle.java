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
        @Nullable WallpaperParallax parallax();
        /**
         * The glass this style wears in place of the Widgets element's, or null for that: a raised
         * surface (the page bar's popup) answers the sheets' glass here.
         */
        @Nullable default LookGlassSpec spec() { return null; }
        /** Where the picture stands with the Assistant's page at rest in front, px across and down it. */
        @NonNull default int[] assistantInPicture() { return new int[2]; }
    }

    @NonNull private final Context mContext;
    @NonNull private final ChromeRenderer mChrome;
    @NonNull private final Host mHost;
    private boolean mWorn;
    private boolean mPaneWorn;
    @Nullable private Bitmap mFrame;
    @Nullable private Bitmap mClearFrame;
    /**
     * The page's style this one is a widget's variant of, or null for the page's own. A variant
     * holds one number, a widget's own Opacity, and nothing else: its chrome, host, worn state
     * and blur frames are its page's, so it asks the blur cache and the Live glass service for
     * exactly what a widget following the Look asks.
     */
    @Nullable private final LookGlassStyle mPage;
    /** The widget's own Opacity percent; negative follows the Look. */
    private final int mOwnOpacity;
    /** Whose numbers these are. */
    @NonNull private final com.termux.app.look.Wearer mWearer;

    public LookGlassStyle(@NonNull Context context, @NonNull ChromeRenderer chrome,
                          @NonNull Host host) {
        this(context, chrome, host, com.termux.app.look.Wearer.HOME_WIDGET);
    }

    /** The same glass with {@code wearer}'s numbers: a window's, for the Assistant's page (ADR 0099). */
    public LookGlassStyle(@NonNull Context context, @NonNull ChromeRenderer chrome,
                          @NonNull Host host, @NonNull com.termux.app.look.Wearer wearer) {
        mWearer = wearer;
        mContext = context;
        mChrome = chrome;
        mHost = host;
        mPage = null;
        mOwnOpacity = -1;
    }

    private LookGlassStyle(@NonNull LookGlassStyle page, int ownOpacity) {
        mWearer = page.mWearer;
        mContext = page.mContext;
        mChrome = page.mChrome;
        mHost = page.mHost;
        mPage = page;
        mOwnOpacity = ownOpacity;
    }

    /**
     * This glass with one widget's own Opacity (percent), or this style itself for a negative
     * number: the widget follows the Look. Nothing is registered anywhere, so a widget that is
     * gone costs nothing and there is nothing to give back.
     */
    @NonNull
    public LookGlassStyle widgetVariant(int ownOpacity) {
        LookGlassStyle page = mPage != null ? mPage : this;
        return ownOpacity < 0 ? page : new LookGlassStyle(page, ownOpacity);
    }

    /** Whether this is {@code page}'s variant for exactly this own Opacity. */
    public boolean isVariantOf(@Nullable LookGlassStyle page, int ownOpacity) {
        return mPage != null && mPage == page && mOwnOpacity == ownOpacity;
    }

    /** The page's own glass, whatever variant this is: what a widget following the Look wears. */
    @NonNull
    public LookGlassSpec followedSpec() {
        return (mPage != null ? mPage : this).spec();
    }

    /** The Look as stored this instant. */
    @NonNull
    public LookGlassSpec spec() {
        if (mPage != null) return mPage.spec().withOwnOpacity(mOwnOpacity);
        LookGlassSpec own = mHost.spec();
        if (own != null) return own;
        // The Card-form widgets wear the Trmx look's Home widget glass.
        TermuxAppSharedPreferences preferences = mHost.preferences();
        return SheetLook.spec(SheetLook.trmxLook(preferences), mWearer,
            preferences != null && preferences.isUseSystemWallpaperEnabled());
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
     * Whether the AI page's pane wears this glass ({@link HomeCardSkin}): a wearer beside Home's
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
    }

    private boolean worn() {
        return mWorn || mPaneWorn;
    }

    public boolean isWorn() {
        return worn();
    }

    /** Whether some widget is drawing {@code frame}; for the blur cache's in-use scan. */
    public boolean holds(@Nullable Bitmap frame) {
        return frame != null && (frame == mFrame || frame == mClearFrame);
    }

    /** The cache let every frame go; the next pass asks again. */
    public void onCacheCleared() {
        mFrame = null;
        mClearFrame = null;
    }

    /**
     * What the wearers are dressed with, frozen, for the chrome pass's change check: the Look's
     * numbers and the frames this style hands out now.
     */
    @NonNull
    public Object key() {
        GlassRefraction.Look refraction = paneGlassRefraction();
        List<Object> key = Arrays.asList(spec(), worn(), paneGlassTintColor(),
            identity(paneGlassBlurFrame()), identity(paneGlassClearFrame()),
            new Rect(paneGlassBlurFrameRect()), identity(paneGlassFrostFilter()), refraction,
            floorShare());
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

    @Override @NonNull public WidgetInkSource across(int acrossPx) {
        // Home is the picture's first row.
        return new OnPage(acrossPx, 0);
    }

    /** This Look for the Assistant's page, in front or not. */
    @NonNull public WidgetInkSource onAssistant() {
        int[] at = mHost.assistantInPicture();
        return new OnPage(at[0], at[1]);
    }

    /** This Look for one page, in front or not ({@link #across}). */
    private final class OnPage implements WidgetInkSource {
        private final int mAcrossPx;
        private final int mDownPx;

        OnPage(int acrossPx, int downPx) {
            mAcrossPx = acrossPx;
            mDownPx = downPx;
        }

        @Override public int acrossPx() { return mAcrossPx; }
        @Override @NonNull public ChromeInk.Polarity widgetPolarity() { return LookGlassStyle.this.widgetPolarity(); }
        @Override public boolean widgetFrameReady() { return LookGlassStyle.this.widgetFrameReady(); }
        @Override public int floorShare() { return LookGlassStyle.this.floorShare(); }
        @Override public int tinted(int ground) { return LookGlassStyle.this.tinted(ground); }
        @Override public int wallpaperFallback() { return LookGlassStyle.this.wallpaperFallback(); }
        @Override public int wallpaperGeneration() { return LookGlassStyle.this.wallpaperGeneration(); }

        @Override @NonNull public OnGlass.Resolution widgetInk(@NonNull Rect rootRect, int body, int veilColor,
                                                               int textInk, int graphicInk) {
            return mChrome.ink().widget(rootRect, mAcrossPx, mDownPx, body, veilColor, textInk, graphicInk,
                spec().opacityPercent);
        }

        @Override @Nullable public android.graphics.ColorMatrix widgetEvenOut(@NonNull Rect rootRect) {
            return mChrome.ink().widgetEvenOutMatrix(rootRect, mAcrossPx, mDownPx);
        }

        @Override public int widgetWallpaper(@NonNull Rect rootRect) {
            return mChrome.ink().widgetWallpaper(rootRect, mAcrossPx, mDownPx);
        }

        @Override public int widgetTextWallpaper(@NonNull Rect rootRect, int foreground) {
            return mChrome.ink().widgetTextWallpaper(rootRect, mAcrossPx, mDownPx, foreground);
        }

        @Override public int wallpaperSample(@NonNull Rect rootRect) {
            return mChrome.ink().wallpaperSample(rootRect, mAcrossPx, mDownPx);
        }
    }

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
        return mHost.wallpaperFrame() != null && mHost.wallpaperBlurs()
            && mChrome.blurCache().hasRadius(spec.blurDp);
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

    @Override public int floorShare() {
        return SheetLook.trmxLook(mHost.preferences()).floorShare();
    }

    @Override public int widgetWallpaper(@NonNull Rect rootRect) {
        return mChrome.ink().widgetWallpaper(rootRect);
    }

    @Override public int widgetTextWallpaper(@NonNull Rect rootRect, int foreground) {
        return mChrome.ink().widgetTextWallpaper(rootRect, foreground);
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
        if (mPage != null) return mPage.paneGlassBlurFrame();
        LookGlassSpec spec = spec();
        View wallpaperFrame = mHost.wallpaperFrame();
        // A window without Blur wears clear glass, the sharp wallpaper in the glass's colours; a widget's shows it as it is.
        boolean wanted = mWearer == com.termux.app.look.Wearer.TILED_WINDOW ? spec.slabShown() : spec.wantsBlurFrame();
        if (!worn() || !wanted || wallpaperFrame == null || !mHost.wallpaperBlurs()) {
            mFrame = null;
            return null;
        }
        Bitmap frame = mChrome.blurCache().obtain(spec.blurDp, wallpaperFrame);
        mFrame = frame != null && !frame.isRecycled() ? frame : null;
        return mFrame;
    }

    @Override public int paneGlassBlurDp() {
        return mPage != null ? mPage.paneGlassBlurDp() : spec().blurDp;
    }

    @Override @Nullable public Bitmap paneGlassClearFrame() {
        if (mPage != null) return mPage.paneGlassClearFrame();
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
        return glass().look(spec.tintPercent)
            .flatTint(spec.surfaceColor(mHost.glassBaseColor()));
    }

    @Override public int tinted(int ground) {
        GlassSurfaceFactory glass = glass();
        return com.termux.app.tiling.desktop.PaneLook.withTintShift(ground, glass.look(0).tintBase(ground),
            glass.look(spec().tintPercent).tintBase(ground));
    }

    @NonNull
    private GlassSurfaceFactory glass() {
        GlassSurfaceFactory glass = mChrome.glass();
        // Under Trmx a Card-form widget also wears Trmx's Tint colour.
        if (mHost.spec() == null) {
            glass = glass.withLook(SheetLook.widgetLook(SheetLook.trmxLook(mHost.preferences()),
                glass.look()));
        }
        return glass;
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
