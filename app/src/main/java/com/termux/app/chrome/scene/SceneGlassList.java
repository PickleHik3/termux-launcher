package com.termux.app.chrome.scene;

import androidx.annotation.NonNull;

/**
 * The glass that has drawn the scene's current frame, each with the blur it wears: who is redrawn
 * for the next frame, and what that frame is blurred at. Emptied at each frame and filled again by
 * the draws it causes, so glass that has left the screen drops out with the next one. Main thread;
 * touches no Android class.
 */
final class SceneGlassList {

    private static final int MAX = 32;

    @NonNull private LiveSceneFrame.Surface[] mSurfaces = new LiveSceneFrame.Surface[MAX];
    @NonNull private final int[] mBlurDp = new int[MAX];
    private int mCount;
    /** The glass that had drawn the frame before; {@link #drew} tells a newcomer by it. */
    @NonNull private LiveSceneFrame.Surface[] mBefore = new LiveSceneFrame.Surface[MAX];

    /**
     * {@code surface} drew the frame, wearing {@code blurDp}; 0 for one that asks for no blur. True
     * for a newcomer, which had drawn neither this frame nor the one before.
     */
    boolean drew(@NonNull LiveSceneFrame.Surface surface, int blurDp) {
        int at = 0;
        while (at < mCount && mSurfaces[at] != surface) at++;
        if (at == MAX) return false;
        boolean joins = at == mCount;
        if (joins) mSurfaces[mCount++] = surface;
        mBlurDp[at] = blurDp;
        if (!joins) return false;
        for (LiveSceneFrame.Surface before : mBefore) if (before == surface) return false;
        return true;
    }

    /** The smallest blur worn by the glass that drew the frame, in dp; 0 while none asks for any. */
    int smallestBlurDp() {
        int smallest = 0;
        for (int i = 0; i < mCount; i++) {
            if (mBlurDp[i] > 0 && (smallest == 0 || mBlurDp[i] < smallest)) smallest = mBlurDp[i];
        }
        return smallest;
    }

    /** A new frame: empties the list and asks each surface of it to draw again. */
    void redraw() {
        LiveSceneFrame.Surface[] drew = mSurfaces;
        int count = mCount;
        mSurfaces = mBefore;
        mBefore = drew;
        java.util.Arrays.fill(mSurfaces, null);
        java.util.Arrays.fill(drew, count, MAX, null);
        mCount = 0;
        for (int i = 0; i < count; i++) drew[i].invalidateLive();
    }
}
