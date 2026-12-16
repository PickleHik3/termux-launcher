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
 * <p>A {@link ViewModel}, so it lives exactly as long as the activity's non-configuration state:
 * a relaunch keeps it, finishing clears it.</p>
 */
public final class BackdropCarry extends ViewModel {

    @Nullable private Bitmap mFrame;
    private final Rect mRect = new Rect();

    /** Keeps {@code frame}, captured for {@code rect}, for the activity that comes next. */
    public void hold(@Nullable Bitmap frame, @NonNull Rect rect) {
        if (frame == null || frame.isRecycled() || rect.isEmpty()) {
            drop();
            return;
        }
        mFrame = frame;
        mRect.set(rect);
    }

    /**
     * The frame the backdrop shows on this pass: {@code fresh} once it has landed, which lets the
     * carried one go; until then the carried frame while it was captured for this same rect, so it
     * never shows as a shifted crop.
     */
    @Nullable
    public Bitmap frameFor(@Nullable Bitmap fresh, @NonNull Rect rect) {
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

    /** Lets the carried frame go, for a backdrop that no longer draws the wallpaper itself. */
    public void drop() {
        mFrame = null;
        mRect.setEmpty();
    }

    @Override
    protected void onCleared() {
        drop();
    }
}
