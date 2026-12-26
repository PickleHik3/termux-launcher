package com.termux.app.chrome;

import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.glass.GlassEntry;
import com.termux.app.look.TrmxGlass;
import com.termux.app.window.WindowLayer;

/**
 * A Trmx pane's glass (live pane residency): an entry of the glass service at the tiles' or
 * the Floats' priority, worn through {@link TrmxGlassWear}, drawn by the route the desktop set at
 * rest. On the parity route, and whenever it is not granted Live, the stored wallpaper frame at
 * the Windows Blur, aimed at the pane; on the effect route the recorder's picture of what is
 * beneath, in the same material.
 *
 * <p>The pane wears its glass drawable even while the stored frame of its radius is still
 * baking (the cache answers null meanwhile): the drawable is dressed again when the frame lands
 * ({@link TrmxGlassWear#refreshStored}, run by the chrome's frame-ready pass). Pong 11-28: a shell
 * pane dressed then used to keep no glass at all.</p>
 */
public final class TrmxPaneGlass {

    /** The stored frames a pane's glass samples. */
    public interface Frames {
        /** Whether the wallpaper can be sampled at all (the launcher draws it). */
        boolean sampleable();

        /** The stored frame at {@code blurDp} now; null while it bakes. */
        @Nullable Object frame(int blurDp);

        /** Whether a stored frame can be made at all (false: Android refused the wallpaper's picture). */
        default boolean stillPossible() { return sampleable(); }
    }

    /** How a pane's glass is drawn, in one material for both routes. */
    public interface Dress {
        /** Over the stored frame {@code frame} (null while it bakes: the material alone). */
        @NonNull Drawable stored(float radiusPx, @NonNull View anchor, int blurDp, int tintPercent,
                                 @Nullable Object frame);

        /** Over the recorder's picture {@code live}. */
        @NonNull Drawable live(float radiusPx, int blurDp, int tintPercent, @NonNull LivePicture live);

        /** As {@link #live(float, int, int, LivePicture)}, for {@code anchor} (an {@link Edgeless} pane wears no edge). */
        @NonNull
        default Drawable live(float radiusPx, @NonNull View anchor, int blurDp, int tintPercent,
                              @NonNull LivePicture live) {
            return live(radiusPx, blurDp, tintPercent, live);
        }
    }

    /**
     * A pane whose glass may wear no edge: a bare window's runs to the screen's sides and the
     * Dock, where the glass's bent edge would draw a line along them (spec bare-single-window).
     */
    public interface Edgeless {
        boolean glassWearsNoEdge();
    }

    /** Whether {@code anchor}'s glass is bent at its edges as every Trmx glass is: all but an {@link Edgeless} one. */
    public static boolean bentAt(@NonNull View anchor) {
        return !(anchor instanceof Edgeless) || !((Edgeless) anchor).glassWearsNoEdge();
    }

    @NonNull private final TrmxGlassWear mWear;
    @NonNull private final Frames mFrames;
    @NonNull private final Dress mDress;
    private final float mDensity;

    public TrmxPaneGlass(@NonNull TrmxGlassWear wear, @NonNull Frames frames, @NonNull Dress dress,
                           float density) {
        mWear = wear;
        mFrames = frames;
        mDress = dress;
        mDensity = density;
    }

    /**
     * Pane {@code paneId}'s glass at {@code blurDp} and {@code tintPercent} of tint, cut to
     * {@code radiusPx}, for {@code anchor} ({@code floating} for a Float's). Null, letting go of
     * any entry, when the tint shows nothing through or there is no wallpaper to sample. At no
     * Blur it still wears the Live picture, as the Home widgets' glass does
     * ({@link SheetGlass#asksLive}).
     */
    @Nullable
    public Drawable glass(float radiusPx, @NonNull View anchor, int blurDp, int tintPercent, long paneId,
                          boolean floating) {
        return glass(radiusPx, anchor, blurDp, tintPercent, paneId, floating,
            floating ? GlassEntry.PRIORITY_FLOAT : GlassEntry.PRIORITY_TILE, new boolean[1]);
    }

    /**
     * What pane {@code paneId}, a Float, wears as a pane of the page: a tile's glass at {@code tileBlurDp} once it
     * has {@code landed} in full screen, in a Float's place among the Live ones, which it so has again on its way
     * back; on its way there or back its own at {@code floatBlurDp} over a tile's ({@link GlassBetween}).
     * {@code flat} is what a tile wears where there is no wallpaper to sample, null for nothing. Null as
     * {@link #glass}.
     */
    @Nullable
    public Drawable inFullScreen(float radiusPx, @NonNull View anchor, int floatBlurDp, int tileBlurDp,
                                 int tintPercent, long paneId, boolean landed, @Nullable Drawable flat) {
        boolean[] covers = new boolean[1];
        if (landed) {
            return glass(radiusPx, anchor, tileBlurDp, tintPercent, paneId, false, GlassEntry.PRIORITY_FLOAT, covers);
        }
        Drawable floating = glass(radiusPx, anchor, floatBlurDp, tintPercent, paneId, true,
            GlassEntry.PRIORITY_FLOAT, covers);
        if (floating == null) return null;
        Drawable tile = mFrames.sampleable()
            ? mDress.stored(radiusPx, anchor, tileBlurDp, tintPercent, mFrames.frame(tileBlurDp)) : flat;
        return new GlassBetween(tile, floating, () -> covers[0]);
    }

    /** {@link #glass} at {@code priority}, saying in {@code covers} whether what it wears now hides what is behind it. */
    @Nullable
    private Drawable glass(float radiusPx, @NonNull View anchor, int blurDp, int tintPercent, long paneId,
                           boolean floating, int priority, @NonNull boolean[] covers) {
        boolean asks = SheetGlass.asksLive(tintPercent);
        if (!asks || !mFrames.sampleable()) {
            mWear.letGo(anchor);
            // A Float stands over tiles, widgets and other Floats: with no wallpaper to sample it
            // has no picture to blur them with, so its glass is its fill, covering (titlebar too).
            if (!asks || blurDp <= 0 || !floating) return null;
            covers[0] = true;
            return mDress.stored(radiusPx, anchor, blurDp,
                TrmxGlass.fillWithoutLivePercent(true, false, blurDp, tintPercent), null);
        }
        return mWear.wear(anchor, TrmxGlassWear.paneElement(paneId), WindowLayer.PAGES, priority,
            blurDp * mDensity, true, new TrmxGlassWear.Builder() {
                @Nullable @Override public Drawable build(@Nullable LivePicture live) {
                    covers[0] = true;
                    if (live != null) return mDress.live(radiusPx, anchor, blurDp, tintPercent, live);
                    // A Float stands over tiles, widgets and other Floats: where no still can ever be
                    // made it has no picture to blur them with, so its glass covers with its fill
                    // (titlebar included). A frame only baking leaves the tint as it is.
                    Object frame = mFrames.frame(blurDp);
                    boolean fills = floating && !mFrames.stillPossible();
                    covers[0] = frame != null || fills;
                    int tint = TrmxGlass.fillWithoutLivePercent(fills, frame != null, blurDp, tintPercent);
                    return mDress.stored(radiusPx, anchor, blurDp, tint, frame);
                }

                // The still turning impossible (Android refused the wallpaper) dresses a Float again.
                @Nullable @Override public Object frameNow() {
                    Object frame = mFrames.frame(blurDp);
                    return frame == null && floating && !mFrames.stillPossible() ? TrmxGlassWear.NO_STILL : frame;
                }
            });
    }
}
