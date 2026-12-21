package com.termux.app.chrome;

import android.graphics.Matrix;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.glass.GlassEntry;
import com.termux.app.glass.GlassHandle;
import com.termux.app.glass.GlassService;
import com.termux.app.look.Wearer;

/**
 * Keeps a slab that draws the stored wallpaper frame aimed where its page went (ADR 0029 section
 * 10). The frame is aimed in screen space from the slab's place ({@link GlassAnchor#place}),
 * and a page's slide, sink or tilt, or the wallpaper's own pan, is a transform that never redraws a
 * child; the activity used to push an invalidate to every slab on every frame the wall moved.
 *
 * <p>Now the slab registers with the window's {@link GlassService} while it is attached, and the
 * glass commit (the frame table's last step, on every frame that draws) asks {@link #onFrame}
 * whether its place or the wallpaper's offset moved since it last asked; only then does the slab
 * draw again, in that same frame. At rest nothing draws, so nothing runs. Reading the place walks
 * the slab's parents once and allocates nothing.</p>
 */
public final class SlabAim implements GlassEntry.Frame {

    @NonNull private final View mView;
    @NonNull private final GlassAnchor.Placement mPlacement = new GlassAnchor.Placement();
    /** The place and parallax as of the last frame that asked; the next frame compares to them. */
    @NonNull private final Matrix mLast = new Matrix();
    private int mLastKept = -1;
    private float mLastParallax = Float.NaN;
    private float mLastParallaxY = Float.NaN;
    @Nullable private WallpaperParallax mParallax;
    @Nullable private GlassHandle mHandle;
    /** Whose glass the slab is: the service places it from this (ADR 0063). */
    @NonNull private Wearer mWearer;

    /** A window's slab, tiled or floating: it stands where a tile's glass does. */
    public SlabAim(@NonNull View view) {
        this(view, Wearer.TILED_WINDOW);
    }

    /** The slab of {@code wearer}'s glass: a bar's glass view is the Dock's. */
    public SlabAim(@NonNull View view, @NonNull Wearer wearer) {
        mView = view;
        mWearer = wearer;
    }

    /** The wallpaper pan the slab's frame follows; null for none. */
    public void setParallax(@Nullable WallpaperParallax parallax) {
        mParallax = parallax;
    }

    /**
     * Joins the window's glass service as its wearer's frame follower. Safe to call twice; nothing
     * when the window has no service (a preview, a card).
     */
    public void attach() {
        if (mHandle != null) return;
        GlassService glass = GlassService.of(mView);
        if (glass == null) return;
        mHandle = glass.join(mView, mWearer.seat(), this);
        // The first frame after attaching draws the slab where it stands now.
        mLastKept = -1;
    }

    /**
     * The slab is {@code wearer}'s glass from now: a slab built for a window that turns out to be
     * a Float's, a widget's or a sheet's. Joined already, it joins again in its new place.
     */
    public void wearAs(@NonNull Wearer wearer) {
        if (wearer == mWearer) return;
        mWearer = wearer;
        if (mHandle == null) return;
        detach();
        attach();
    }

    /** Leaves the service. */
    public void detach() {
        GlassHandle handle = mHandle;
        mHandle = null;
        if (handle != null) handle.release();
    }

    /** Whether the slab has joined a service, so the activity need not push to it. */
    public boolean attached() {
        return mHandle != null;
    }

    @Override
    public void onFrame() {
        if (mView.getWidth() <= 0 || mView.getHeight() <= 0) return;
        if (moved()) mView.invalidate();
    }

    /** Whether the slab's place over the wallpaper moved since the last call; allocation-free. */
    boolean moved() {
        GlassAnchor.place(mView, mPlacement);
        float parallax = mParallax == null ? 0f : mParallax.offsetPx();
        float parallaxY = mParallax == null ? 0f : mParallax.offsetYPx();
        if (mPlacement.keptBrightness == mLastKept && parallax == mLastParallax
            && parallaxY == mLastParallaxY && mPlacement.toScreen.equals(mLast)) {
            return false;
        }
        mLast.set(mPlacement.toScreen);
        mLastKept = mPlacement.keptBrightness;
        mLastParallax = parallax;
        mLastParallaxY = parallaxY;
        return true;
    }
}
