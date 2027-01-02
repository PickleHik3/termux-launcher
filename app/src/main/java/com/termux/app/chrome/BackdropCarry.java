package com.termux.app.chrome;

import android.graphics.Bitmap;
import android.graphics.Rect;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModel;

/**
 * The self-drawn wallpaper's frame, handed from an activity that a configuration change tears
 * down (dark mode, font size, language) to the one that replaces it.
 *
 * <p>The new activity starts with an empty blur cache and, for an app-only wallpaper, with the
 * system wallpaper turned off behind its window, so until its own capture decodes Home has
 * nothing behind it and shows black. The frame the old backdrop was drawing is still good: the
 * cache drops handed-out frames on a clear and never recycles them. The new backdrop shows it
 * until its own frame lands, which lets it go.</p>
 *
 * <p>The blurred frames of the glass go the same way ({@link #relaunch}), so the first picture has its blur: the
 * new cache checks itself what they were cut from.</p>
 *
 * <p>A {@link ViewModel}, so it lives exactly as long as the activity's non-configuration state:
 * a relaunch keeps it, finishing clears it.</p>
 */
public final class BackdropCarry extends ViewModel {

    @Nullable private Bitmap mFrame;
    private final Rect mRect = new Rect();
    @Nullable private WallpaperBlurCache.HandOver mBlurred;
    private boolean mRelaunch;

    /** Keeps {@code frame}, captured for {@code rect}, for the activity that comes next. */
    public void hold(@Nullable Bitmap frame, @NonNull Rect rect) {
        if (frame == null || frame.isRecycled() || rect.isEmpty()) {
            drop();
            return;
        }
        mFrame = frame;
        mRect.set(rect);
    }

    /** The activity goes and the next one is made at once: with the glass's {@code blurred} frames, if there are any. */
    public void relaunch(@Nullable WallpaperBlurCache.HandOver blurred) {
        mRelaunch = true;
        mBlurred = blurred;
    }

    /** Whether the activity being made follows another one that went for it ({@link #relaunch}); true once. */
    public boolean takeRelaunch() {
        boolean relaunch = mRelaunch;
        mRelaunch = false;
        return relaunch;
    }

    /** {@link #relaunch}'s frames, once. */
    @Nullable
    public WallpaperBlurCache.HandOver takeBlurred() {
        WallpaperBlurCache.HandOver blurred = mBlurred;
        mBlurred = null;
        return blurred;
    }

    /**
     * The frame the backdrop shows on this pass: {@code fresh} once it has landed, which lets the
     * carried one go; until then the carried frame while it was captured for this same rect, so it
     * never shows as a shifted crop.
     *
     * <p>{@code tornDown}: the pass comes from the activity that handed the frame on, which still
     * gets a pass or two after its teardown. It draws its own frame and leaves the carried one for
     * the activity that comes next.</p>
     */
    @Nullable
    public Bitmap frameFor(@Nullable Bitmap fresh, @NonNull Rect rect, boolean tornDown) {
        if (tornDown) return fresh;
        if (fresh != null) {
            drop();
            return fresh;
        }
        Bitmap carried = mFrame;
        if (carried == null) return null;
        if (carried.isRecycled()) {
            drop();
            return null;
        }
        return mRect.equals(rect) ? carried : null;
    }

    /** True while a frame is waiting to be replaced. */
    public boolean holds() {
        return mFrame != null;
    }

    /**
     * The backdrop no longer draws the wallpaper itself, so the carried frame goes; a torn-down
     * activity's pass, as in {@link #frameFor}, leaves it for the next one.
     */
    public void leaveSelfDrawn(boolean tornDown) {
        if (!tornDown) drop();
    }

    /** Lets the carried frame go: memory pressure, or the activity finishing for good. */
    public void drop() {
        mFrame = null;
        mBlurred = null;
        mRect.setEmpty();
    }

    @Override
    protected void onCleared() {
        drop();
    }
}
