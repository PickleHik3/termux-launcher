package com.termux.app.chrome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.app.GlassBackdropTint;
import com.termux.app.launcher.AppShelf;
import com.termux.app.launcher.drawer.AppDrawerSectionSwitchGlass;
import com.termux.app.terminal.PaneSurfaceStyle;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants;

import java.util.Arrays;

/**
 * The open app drawer's own card surface as a {@link PaneSurfaceStyle}, so the section switch's
 * slab ({@code AppDrawerPillGlass.dress}) shows what the card shows: the wallpaper frost at the card's
 * blur radius (the very cache entry the card's frost holds, so no new radius), its refraction, the
 * veil the plane's picture wears and the plane's tint, lifted a little ({@link
 * AppDrawerSectionSwitchGlass#tint}). Global's Look is not consulted.
 *
 * <p>One per activity. It asks the blur cache for a frame only while the open Default drawer wants
 * it ({@link #setWanted}); the frames it handed out are remembered ({@link #holds}) for the
 * cache's in-use scan.</p>
 */
public final class DrawerCardGlassStyle implements PaneSurfaceStyle, WidgetInkSource {

    /** What only the activity knows. */
    public interface Host {
        @Nullable TermuxAppSharedPreferences preferences();
        /** The view the wallpaper frame is captured against. */
        @Nullable View wallpaperFrame();
        /** Whether the wallpaper shows through the chrome at all (the frost's own test). */
        boolean wallpaperPassthrough();
        /** The card's blur radius: the dock's, which the card's frost draws at. */
        int cardBlurDp();
        /**
         * Whether the wallpaper is a picture the glass may read: a radius of 0 is then a Look that
         * wears no blur (clear glass), else no glass at all.
         */
        boolean wallpaperSampleable();
        /** The chrome's glass base colour for the dock and the card, in the scheme. */
        int glassBaseColor();
        /** The sheets' Fancier Glass look (Global's element, the resting page), or null. */
        @Nullable GlassRefraction.Look refraction();
        @Nullable WallpaperParallax parallax();
    }

    @NonNull private final Context mContext;
    @NonNull private final ChromeRenderer mChrome;
    @NonNull private final Host mHost;
    private boolean mWanted;
    @Nullable private Bitmap mFrame;
    @Nullable private Bitmap mClearFrame;

    public DrawerCardGlassStyle(@NonNull Context context, @NonNull ChromeRenderer chrome,
                                @NonNull Host host) {
        mContext = context;
        mChrome = chrome;
        mHost = host;
    }

    /** Whether the open Default drawer's switch wears this glass. Off, no frame is held. */
    public void setWanted(boolean wanted) {
        if (mWanted == wanted) return;
        mWanted = wanted;
        if (!wanted) onCacheCleared();
    }

    /** Whether the switch is drawing {@code frame}; for the blur cache's in-use scan. */
    public boolean holds(@Nullable Bitmap frame) {
        return frame != null && (frame == mFrame || frame == mClearFrame);
    }

    /** The cache let every frame go; the next pass asks again. */
    public void onCacheCleared() {
        mFrame = null;
        mClearFrame = null;
    }

    /**
     * What the switch is dressed with, frozen, for the content view's change check: the numbers
     * and the frames this style hands out now.
     */
    @NonNull
    public Object key() {
        Bitmap frame = paneGlassBlurFrame();
        return Arrays.asList(mWanted, isPaneGlassActive(), mHost.cardBlurDp(), paneGlassTintColor(),
            identity(frame), identity(paneGlassClearFrame()), new Rect(paneGlassBlurFrameRect()),
            paneGlassGrainStrength(), paneGlassRefraction(), textTarget());
    }

    /** Bitmaps compare by identity: a new blur frame is a new bitmap. */
    @NonNull
    private static Object identity(@Nullable Bitmap value) {
        return value == null ? Boolean.FALSE : new Identity(value);
    }

    private static final class Identity {
        private final Object mValue;
        Identity(@NonNull Object value) { mValue = value; }
        @Override public boolean equals(@Nullable Object other) {
            return other instanceof Identity && ((Identity) other).mValue == mValue;
        }
        @Override public int hashCode() { return System.identityHashCode(mValue); }
    }

    private float opacity() {
        return opacityOf(mHost.preferences() == null ? null : sheets());
    }

    /** The sheets' look as {@code AppDrawerController.prepareOverlay} reads it for the plane. */
    @NonNull
    private com.termux.app.look.TrmxGlass.Worn sheets() {
        return SheetLook.drawer(mHost.preferences());
    }

    /** The switch's tint opacity from the sheets' look: the plane's number; 0.5 with no store. */
    static float opacityOf(@Nullable com.termux.app.look.TrmxGlass.Worn sheets) {
        return sheets == null ? 0.5f : sheets.opacityPercent / 100f;
    }

    /**
     * The frost's own test ({@code WallpaperFrostPainter.applyFrost}'s {@code wanted}). A Look with
     * no blur (Prism) still wears glass: the wallpaper itself, as the drawer card does; over a
     * wallpaper the glass may not read, a radius of 0 means no glass.
     */
    private boolean wantsFrost() {
        int blurDp = mHost.cardBlurDp();
        boolean glass = blurDp > 0 || (blurDp == 0 && mHost.wallpaperSampleable());
        return mWanted && glass && mHost.wallpaperFrame() != null
            && (mHost.wallpaperPassthrough() || !PanelBackdrop.pictured());
    }

    // ----- PaneSurfaceStyle --------------------------------------------------------------------

    /** Active while a frame at the card's radius is resident; else the switch draws its wash. */
    @Override public boolean isPaneGlassActive() {
        return paneGlassBlurFrame() != null;
    }

    @Override @Nullable public Bitmap paneGlassBlurFrame() {
        View wallpaperFrame = mHost.wallpaperFrame();
        if (!wantsFrost() || wallpaperFrame == null) {
            mFrame = null;
            return null;
        }
        Bitmap frame = mChrome.blurCache().obtain(mHost.cardBlurDp(), wallpaperFrame);
        mFrame = frame != null && !frame.isRecycled() ? frame : null;
        return mFrame;
    }

    @Override public int paneGlassBlurDp() {
        return mHost.cardBlurDp();
    }

    @Override @Nullable public Bitmap paneGlassClearFrame() {
        View wallpaperFrame = mHost.wallpaperFrame();
        if (!wantsFrost() || wallpaperFrame == null) {
            mClearFrame = null;
            return null;
        }
        Bitmap clear = WallpaperFrostPainter.sharpFrame(mChrome.blurCache(),
            paneGlassRefraction(), mHost.cardBlurDp(), wallpaperFrame);
        mClearFrame = clear != null && !clear.isRecycled() ? clear : null;
        return mClearFrame;
    }

    @Override @NonNull public Rect paneGlassBlurFrameRect() {
        return mChrome.blurCache().frameRectRef();
    }

    @Override public boolean paneGlassCrossfade() {
        return mChrome.blurCache().isCrossfadedRadius(mHost.cardBlurDp())
            && !com.termux.app.ReducedMotion.isEnabled(mContext);
    }

    /** The filter the card's frost gets ({@code WallpaperFrostPainter.applyFrost}'s setColorFilter). */
    @Override @Nullable public ColorFilter paneGlassFrostFilter() {
        return GlassFilters.frost();
    }

    @Override public int paneGlassTintColor() {
        return AppDrawerSectionSwitchGlass.tint(GlassBackdropTint.colorFor(1f), sheetColor(),
            opacity());
    }

    /** The sheet's own glass colour, opaque: the base, carrying the Tint colour under Trmx. */
    public int sheetColor() {
        TermuxAppSharedPreferences preferences = mHost.preferences();
        int base = mHost.glassBaseColor();
        // No preferences: the base is the host's own; nothing to mix.
        if (preferences != null) {
            int accent = com.google.android.material.color.MaterialColors.getColor(mContext,
                androidx.appcompat.R.attr.colorPrimary,
                androidx.core.content.ContextCompat.getColor(mContext, com.termux.R.color.termux_primary));
            // Under Trmx the base also carries the Tint colour, as the plane's does.
            base = SheetLook.tinted(sheets(), mContext, GlassLook.of(preferences), base, accent);
        }
        return base;
    }

    /** The sheet's opacity, 0 to 1: the number the plane wears. */
    public float sheetOpacity() {
        return opacity();
    }

    /**
     * Measures what the open card shows at {@code cardOnScreen} and hands {@code shelf} the ink that
     * reads on it, the launcher's own wherever that one does. True when it moved, so an open
     * drawer's text is to be coloured again.
     */
    public boolean solveInk(@NonNull AppShelf shelf, @NonNull Rect cardOnScreen) {
        if (mHost.preferences() == null) return false;
        int face = mChrome.ink().drawerFace(cardOnScreen, sheetOpacity(), sheetColor());
        if (Color.alpha(face) == 0)
            return shelf.setDrawerCardInk(face, Color.TRANSPARENT, Color.TRANSPARENT);
        return shelf.setDrawerCardInk(face, inkOn(face, shelf), inkOn(
            ColorUtils.compositeColors(ChromeShade.fill(GlassTokens.TILE_FILL), face), shelf));
    }

    /**
     * The ink for text on a {@code veil} laid over the card, as a search result's row lays one: what
     * reads there need not be what reads on the card itself. The launcher's own while the card is
     * not measured.
     */
    public int inkOver(@NonNull AppShelf shelf, int veil) {
        int face = shelf.drawerCardFace();
        return Color.alpha(face) == 0 ? shelf.getLauncherTextColor()
            : inkOn(ColorUtils.compositeColors(veil, face), shelf);
    }

    private int inkOn(int face, @NonNull AppShelf shelf) {
        return GlassInk.faceInk(face, shelf.getLauncherTextColor(), textTarget());
    }

    /** The contrast the drawer's text is held to, at the user's legibility level. */
    public double textTarget() {
        return mChrome.ink().target(OnGlass.TARGET_BODY_TEXT);
    }

    @Override @Nullable public Drawable paneGlassGrainLayer() {
        int grain = paneGlassGrainStrength();
        return grain > 0 ? mChrome.glass().grainLayer(grain) : null;
    }

    @Override public int paneGlassGrainStrength() {
        TermuxAppSharedPreferences preferences = mHost.preferences();
        return preferences == null
            ? TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_DOCK_GLASS_GRAIN
            : sheets().grainPercent;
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

    /** The switch is a capsule whose radius {@code dress} is handed; this one is never asked. */
    @Override public float paneGlassCornerRadiusPx() {
        return 0f;
    }

    @Override public int paneGapDp() {
        return 0;
    }

    @Override @Nullable public WallpaperParallax wallpaperParallax() {
        return mHost.parallax();
    }

    // ----- WidgetInkSource: the capsule's ink is solved as Home's page bar pill's is -------------

    @Override @NonNull public ChromeInk.Polarity widgetPolarity() {
        return mChrome.ink().widgetPolarity();
    }

    /** Ready when the card's own frame is resident, the frame the capsule's glass is cut from. */
    @Override public boolean widgetFrameReady() {
        return isPaneGlassActive();
    }

    /** Solved at the sheets' opacity: the Dock's own, else Global's, with its floor. */
    @Override @NonNull public OnGlass.Resolution widgetInk(@NonNull Rect rootRect, int body,
                                                           int veilColor, int textInk,
                                                           int graphicInk) {
        TermuxAppSharedPreferences preferences = mHost.preferences();
        int opacityPercent = preferences == null ? Math.round(opacity() * 100f)
            : sheets().opacityPercent;
        return mChrome.ink().widget(rootRect, body, veilColor, textInk, graphicInk,
            opacityPercent);
    }

    @Override @Nullable public android.graphics.ColorMatrix widgetEvenOut(@NonNull Rect rootRect) {
        return mChrome.ink().widgetEvenOutMatrix(rootRect);
    }

    @Override public int widgetWallpaper(@NonNull Rect rootRect) {
        return mChrome.ink().widgetWallpaper(rootRect);
    }

    @Override @Nullable public GlassRefraction.Look paneGlassRefraction() {
        return mHost.refraction();
    }
}
