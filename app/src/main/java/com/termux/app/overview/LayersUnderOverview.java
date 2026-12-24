package com.termux.app.overview;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The chrome layer while Overview stands over it in the sheets layer: hidden (alpha 0) so the
 * keyboard and the status row neither show through the sheet's material nor draw over it. Shown
 * again when the Home exit starts, and at rest whenever Overview goes. Alpha only.
 */
final class LayersUnderOverview {

    @Nullable private View mChrome;
    private float mRestAlpha;

    /** Overview opens: remember the layer's alpha and hide it. A null layer is skipped. */
    void hide(@Nullable View chrome) {
        hold(chrome);
        if (mChrome != null) mChrome.setAlpha(0f);
    }

    /**
     * {@link #hide} over {@code ms}, beside an Overview that fades in over the same time, from
     * wherever the last {@link #fadeBack} has it.
     */
    void fadeAway(@Nullable View chrome, long ms) {
        hold(chrome);
        if (mChrome != null) fade(mChrome, 0f, ms, null);
    }

    /** {@link #restore} over {@code ms}, beside an Overview that fades out. */
    void fadeBack(long ms) {
        if (mChrome != null) fade(mChrome, mRestAlpha, ms, this::restore);
    }

    private static void fade(@NonNull View layer, float to, long ms, @Nullable Runnable then) {
        layer.animate().cancel();
        layer.animate().alpha(to).setDuration(ms).withEndAction(then)
            .setInterpolator(com.termux.app.chrome.GlassMotionPlayer.showing()).start();
    }

    /** Remembers the layer and its alpha at rest, once until {@link #restore}. */
    private void hold(@Nullable View chrome) {
        if (mChrome != null || chrome == null) return;
        mChrome = chrome;
        mRestAlpha = chrome.getAlpha();
    }

    /** The layer goes back to the alpha it had. Idempotent. */
    void restore() {
        View layer = mChrome;
        if (layer == null) return;
        mChrome = null;
        layer.animate().cancel();
        layer.setAlpha(mRestAlpha);
    }
}
