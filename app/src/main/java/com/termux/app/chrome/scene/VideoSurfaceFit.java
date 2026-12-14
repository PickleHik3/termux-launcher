package com.termux.app.chrome.scene;

/**
 * The size of the buffers a video layer draws into: pure, tested without a surface. A video
 * smaller than the screen is drawn at its own size and the display scales the layer up, as it
 * does for any video player, instead of the GPU filling every screen pixel on every frame from a
 * picture that holds a fraction of them (a 720 x 1280 clip covers a 1080 x 2412 screen with under
 * a third of its pixels).
 */
final class VideoSurfaceFit {

    /** At this share of the view's size or above, the buffers stay the view's: nothing worth scaling. */
    static final float FULL_FROM = 0.85f;
    /** No side of a fitted buffer is smaller than this. */
    static final int MIN_SIDE_PX = 64;

    private VideoSurfaceFit() {}

    /**
     * Writes the buffer size for a view of {@code viewW} x {@code viewH} that shows
     * {@code visibleW} x {@code visibleH} pixels of the video (the part of the frame on screen)
     * into {@code out2}, even numbers in the view's proportions. False, with {@code out2}
     * untouched, when the buffers should simply be the view's size: the video has the pixels to
     * fill it, or a size is not known.
     */
    static boolean size(int viewW, int viewH, float visibleW, float visibleH, int[] out2) {
        if (viewW <= 0 || viewH <= 0 || !(visibleW > 0f) || !(visibleH > 0f)) return false;
        // The part on screen covers the view without stretch, so both ratios agree; the larger
        // one wins where rounding parts them, so no pixel of the video is thrown away.
        float scale = Math.max(visibleW / viewW, visibleH / viewH);
        if (!(scale < FULL_FROM)) return false;
        int w = even(viewW * scale), h = even(viewH * scale);
        if (w < MIN_SIDE_PX || h < MIN_SIDE_PX) {
            float up = Math.max(MIN_SIDE_PX / (float) w, MIN_SIDE_PX / (float) h);
            w = even(w * up);
            h = even(h * up);
            if (w >= viewW || h >= viewH) return false;
        }
        out2[0] = w;
        out2[1] = h;
        return true;
    }

    private static int even(float v) {
        return Math.max(2, Math.round(v / 2f) * 2);
    }
}
