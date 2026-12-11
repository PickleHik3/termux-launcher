package com.termux.app.terminal;

import android.graphics.Bitmap;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.GlassRefraction;
import com.termux.app.chrome.LookGlassStyle;
import com.termux.app.chrome.WallpaperParallax;
import com.termux.app.look.TerlGlass;

/**
 * The style a Home float is dressed with under Terl: {@code base} (the terminal's) with the gate,
 * the stored blur frame, the tint, the grain and the crossfade taken from the Windows surface
 * ({@link HomeFloatGlass}), so a float looks like a Workspace window on the stored route as the
 * Live route does. Its corners are the windows' Corners; everything else is the base's. Read live, never cached.
 */
public final class HomeFloatStyle implements PaneSurfaceStyle {

    /** What the activity answers for a float: the Terl state and the shared frame cache. */
    public interface Source {
        /** The Windows surface's numbers under Terl; null with Terl off (then the base answers). */
        @Nullable TerlGlass.Worn windows();
        /** The windows' own corner radius in dp (the setting Workspace windows wear); below 0 for none, then the base's. */
        default int cornerDp() { return -1; }
        /** Whether the wall shows the wallpaper (the stored frame and the slab need it). */
        boolean wallpaperMode();
        /** The stored frame at {@code blurDp}; null at 0 or while not baked. */
        @Nullable Bitmap frame(int blurDp);
        boolean crossfade(int blurDp);
        /** The tint a float's glass wears above Blur 0: the glass's own mix of the Tint over the surface at the Windows Opacity. */
        int glassTint(@NonNull TerlGlass.Worn windows);
        /** The ground a float wears at Blur 0 or Solid: the rule a window's flat ground uses, so Auto leaves the surface plain. */
        int flatTint(@NonNull TerlGlass.Worn windows);
        @Nullable Drawable grainLayer(int percent);
        /**
         * The clearer frame a float's bent edge shows at {@code blurDp} (the Windows Blur), or
         * null when that Blur asks for none or it is not baked yet.
         */
        @Nullable default Bitmap clearFrame(int blurDp) { return null; }
        /** The legibility veil of the terminal pane {@code key} names over a ground tinted {@code tint}. */
        int veil(@NonNull Rect rootRect, int tint, int opacityPercent);
        /** The even-out matrix the float at {@code rootRect} is drawn through, solved by {@link #veil}; null for none. */
        @Nullable ColorMatrix evenOut(@NonNull Rect rootRect);
    }

    @NonNull private final PaneSurfaceStyle mBase;
    @NonNull private final Source mSource;

    public HomeFloatStyle(@NonNull PaneSurfaceStyle base, @NonNull Source source) {
        mBase = base;
        mSource = source;
    }

    @Override public boolean isPaneGlassActive() {
        return HomeFloatGlass.wearsGlass(mBase.isPaneGlassActive(), mSource.windows() != null,
            mSource.wallpaperMode());
    }

    /** Under Terl off the wallpaper a float wears no glass, so no frame is asked for (or baked and kept). */
    @Nullable @Override public Bitmap paneGlassBlurFrame() {
        TerlGlass.Worn w = mSource.windows();
        if (w == null) return mBase.paneGlassBlurFrame();
        return mSource.wallpaperMode() ? mSource.frame(HomeFloatGlass.blurDp(w, 0)) : null;
    }

    @Override public boolean paneGlassCrossfade() {
        TerlGlass.Worn w = mSource.windows();
        if (w == null) return mBase.paneGlassCrossfade();
        return mSource.wallpaperMode() && mSource.crossfade(HomeFloatGlass.blurDp(w, 0));
    }

    @Override public int paneGlassTintColor() {
        TerlGlass.Worn w = mSource.windows();
        return w == null ? mBase.paneGlassTintColor() : tintColour(w);
    }

    private int tintColour(@NonNull TerlGlass.Worn w) {
        return HomeFloatGlass.blurDp(w, 0) > 0 ? mSource.glassTint(w) : mSource.flatTint(w);
    }

    @Override public int paneGlassGrainStrength() {
        return HomeFloatGlass.grainPercent(mSource.windows(), mBase.paneGlassGrainStrength());
    }

    @Nullable @Override public Drawable paneGlassGrainLayer() {
        TerlGlass.Worn w = mSource.windows();
        return w == null ? mBase.paneGlassGrainLayer() : mSource.grainLayer(HomeFloatGlass.grainPercent(w, 0));
    }

    @NonNull @Override public PaneSurfaceStyle forHomeFloat() { return this; }

    // Everything below is the base's.
    @Override public boolean paneBorderEnabled() { return mBase.paneBorderEnabled(); }
    @NonNull @Override public Rect paneGlassBlurFrameRect() { return mBase.paneGlassBlurFrameRect(); }
    @Nullable @Override public ColorFilter paneGlassFrostFilter() {
        TerlGlass.Worn w = mSource.windows();
        return w == null ? mBase.paneGlassFrostFilter()
            : com.termux.app.chrome.GlassFilters.frost(w.opacityPercent);
    }
    @Override public int paneGlassVeil(@NonNull Rect r) { return paneGlassVeil(r, new Rect(r)); }
    @Override public int paneGlassVeil(@NonNull Rect r, @NonNull Object key) {
        TerlGlass.Worn w = mSource.windows();
        return w == null || !mSource.wallpaperMode() ? mBase.paneGlassVeil(r, key)
            : mSource.veil(r, tintColour(w), w.opacityPercent);
    }
    @Nullable @Override public ColorMatrix paneGlassEvenOut(@NonNull Rect r) { return paneGlassEvenOut(r, new Rect(r)); }
    /** Under Terl the matrix solved with the Windows Opacity (by {@link #paneGlassVeil}, asked just before). */
    @Nullable @Override public ColorMatrix paneGlassEvenOut(@NonNull Rect r, @NonNull Object key) {
        return mSource.windows() == null || !mSource.wallpaperMode() ? mBase.paneGlassEvenOut(r, key)
            : mSource.evenOut(r);
    }
    @Override public void paneGlassPark(@NonNull Object key, boolean parked) { mBase.paneGlassPark(key, parked); }
    @Override public void paneGlassForget(@NonNull Object key) { mBase.paneGlassForget(key); }
    @Override public int paneGlassGeneration() { return mBase.paneGlassGeneration(); }
    @Nullable @Override public Drawable paneGlassRim(float radiusPx) { return mBase.paneGlassRim(radiusPx); }
    @Nullable @Override public Drawable paneRimDrawable(float radiusPx) { return mBase.paneRimDrawable(radiusPx); }
    @Override public boolean paneDocked() { return mBase.paneDocked(); }
    @Override public boolean paneOpeningLine() { return mBase.paneOpeningLine(); }
    @Override public boolean paneAttentionPulses() { return mBase.paneAttentionPulses(); }
    @Override public boolean paneGlassRimWanted() { return mBase.paneGlassRimWanted(); }
    @Override public float paneGlassCornerRadiusPx() { return mBase.paneGlassCornerRadiusPx(); }
    /** Under Terl a float wears the windows' Corners; Home's and the dock's radius is the base's. */
    @Override public int paneCornerRadiusDp() {
        int windows = mSource.windows() == null ? -1 : mSource.cornerDp();
        return windows >= 0 ? windows : mBase.paneCornerRadiusDp();
    }
    @Override public int paneGapDp() { return mBase.paneGapDp(); }
    @Nullable @Override public Bitmap wallBehindFrame() { return mBase.wallBehindFrame(); }
    @Override public int wallBehindColor() { return mBase.wallBehindColor(); }
    @Nullable @Override public WallpaperParallax wallpaperParallax() { return mBase.wallpaperParallax(); }
    @Nullable @Override public GlassRefraction.Look paneGlassRefraction() { return mBase.paneGlassRefraction(); }
    /** Under Terl the clearer edge frame at the Windows Blur, not the terminal's. */
    @Nullable @Override public Bitmap paneGlassClearFrame() {
        TerlGlass.Worn w = mSource.windows();
        if (w == null) return mBase.paneGlassClearFrame();
        return mSource.wallpaperMode() ? mSource.clearFrame(HomeFloatGlass.blurDp(w, 0)) : null;
    }
    @Nullable @Override public LookGlassStyle lookGlass() { return mBase.lookGlass(); }
}
