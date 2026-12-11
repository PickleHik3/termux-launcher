package com.termux.app.chrome;

import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.glass.GlassEntry;
import com.termux.app.look.TerlGlass;
import com.termux.app.window.WindowLayer;

/**
 * A Terl window's glass (live window residency): an entry of the glass service at the tiles' or
 * the Floats' priority, worn through {@link TerlGlassWear}, drawn by the route the desktop set at
 * rest. On the parity route, and whenever it is not granted Live, the stored wallpaper frame at
 * the Windows Blur, aimed at the window; on the effect route the recorder's picture of what is
 * beneath, in the same material.
 *
 * <p>The window wears its glass drawable even while the stored frame of its radius is still
 * baking (the cache answers null meanwhile): the drawable is dressed again when the frame lands
 * ({@link TerlGlassWear#refreshStored}, run by the chrome's frame-ready pass). Pong 11-28: a shell
 * window dressed then used to keep no glass at all.</p>
 */
public final class TerlWindowGlass {

    /** The stored frames a window's glass samples. */
    public interface Frames {
        /** Whether the wallpaper can be sampled at all (the launcher draws it). */
        boolean sampleable();

        /** The stored frame at {@code blurDp} now; null while it bakes. */
        @Nullable Object frame(int blurDp);

        /** Whether a stored frame can be made at all (false: Android refused the wallpaper's picture). */
        default boolean stillPossible() { return sampleable(); }
    }

    /** How a window's glass is drawn, in one material for both routes. */
    public interface Dress {
        /** Over the stored frame {@code frame} (null while it bakes: the material alone). */
        @NonNull Drawable stored(float radiusPx, @NonNull View anchor, int blurDp, int tintPercent,
                                 @Nullable Object frame);

        /** Over the recorder's picture {@code live}. */
        @NonNull Drawable live(float radiusPx, int blurDp, int tintPercent, @NonNull LivePicture live);
    }

    @NonNull private final TerlGlassWear mWear;
    @NonNull private final Frames mFrames;
    @NonNull private final Dress mDress;
    private final float mDensity;

    public TerlWindowGlass(@NonNull TerlGlassWear wear, @NonNull Frames frames, @NonNull Dress dress,
                           float density) {
        mWear = wear;
        mFrames = frames;
        mDress = dress;
        mDensity = density;
    }

    /**
     * Window {@code windowId}'s glass at {@code blurDp} and {@code tintPercent} of tint, cut to
     * {@code radiusPx}, for {@code anchor} ({@code floating} for a Float's). Null, letting go of
     * any entry, with no blur or no wallpaper to sample.
     */
    @Nullable
    public Drawable glass(float radiusPx, @NonNull View anchor, int blurDp, int tintPercent, long windowId,
                          boolean floating) {
        if (blurDp <= 0 || !mFrames.sampleable()) {
            mWear.letGo(anchor);
            // A Float stands over tiles, widgets and other Floats: with no wallpaper to sample it
            // has no picture to blur them with, so its glass is its fill, covering (titlebar too).
            if (blurDp <= 0 || !floating) return null;
            return mDress.stored(radiusPx, anchor, blurDp,
                TerlGlass.fillWithoutLivePercent(true, false, blurDp, tintPercent), null);
        }
        int priority = floating ? GlassEntry.PRIORITY_FLOAT : GlassEntry.PRIORITY_TILE;
        return mWear.wear(anchor, TerlGlassWear.windowElement(windowId), WindowLayer.PAGES, priority,
            blurDp * mDensity, true, new TerlGlassWear.Builder() {
                @Nullable @Override public Drawable build(@Nullable LivePicture live) {
                    if (live != null) return mDress.live(radiusPx, blurDp, tintPercent, live);
                    // A Float stands over tiles, widgets and other Floats: where no still can ever be
                    // made it has no picture to blur them with, so its glass covers with its fill
                    // (titlebar included). A frame only baking leaves the tint as it is.
                    Object frame = mFrames.frame(blurDp);
                    int tint = TerlGlass.fillWithoutLivePercent(floating && !mFrames.stillPossible(),
                        frame != null, blurDp, tintPercent);
                    return mDress.stored(radiusPx, anchor, blurDp, tint, frame);
                }

                // The still turning impossible (Android refused the wallpaper) dresses a Float again.
                @Nullable @Override public Object frameNow() {
                    Object frame = mFrames.frame(blurDp);
                    return frame == null && floating && !mFrames.stillPossible() ? TerlGlassWear.NO_STILL : frame;
                }
            });
    }
}
