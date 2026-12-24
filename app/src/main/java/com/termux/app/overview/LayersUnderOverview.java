package com.termux.app.overview;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The pages and chrome layers while Overview stands over them in the sheets layer: hidden (alpha
 * 0) so the page, its status row and its keyboard neither show through the sheet
 * material nor draw over it, and only the ground (the wallpaper and its dim) is under Overview.
 * Shown again when the Home exit starts, so the fade reveals the page, and at rest whenever
 * Overview goes. Alpha only, as Edit pages hides the shell.
 */
final class LayersUnderOverview {

    @NonNull private final View[] mLayers = new View[2];
    @NonNull private final float[] mRestAlpha = new float[2];
    private boolean mHeld;
    /** Whether the pages are fully hidden under Overview now; the listener hears it change. */
    private boolean mCovering;
    @Nullable private java.util.function.Consumer<Boolean> mCoverListener;

    /** Hears whether the pages are fully hidden (true) or at least partly shown (false), on change only. */
    void setCoverListener(@Nullable java.util.function.Consumer<Boolean> listener) {
        mCoverListener = listener;
    }

    private void covering(boolean covering) {
        if (covering == mCovering) return;
        mCovering = covering;
        if (mCoverListener != null) mCoverListener.accept(covering);
    }

    /** Overview opens: remember each layer's alpha and hide it. A null layer is skipped. */
    void hide(@Nullable View pages, @Nullable View chrome) {
        hold(pages, chrome);
        for (View layer : mLayers) {
            if (layer != null) layer.setAlpha(0f);
        }
        // Only the pages hidden too count: the stack Overview hides the chrome alone.
        if (pages != null) covering(true);
    }

    /**
     * {@link #hide} over {@code ms}, beside an Overview that fades in over the same time, from
     * wherever the last {@link #fadeBack} has them.
     */
    void fadeAway(@Nullable View pages, @Nullable View chrome, long ms) {
        hold(pages, chrome);
        for (View layer : mLayers) {
            if (layer != null) fade(layer, 0f, ms, null);
        }
        if (pages != null) covering(true);
    }

    /** {@link #restore} over {@code ms}, beside an Overview that fades out. */
    void fadeBack(long ms) {
        if (!mHeld) return;
        covering(false);
        boolean fades = false;
        for (int i = 0; i < mLayers.length; i++) {
            if (mLayers[i] == null) continue;
            // They end together: the first to end puts both at rest.
            fade(mLayers[i], mRestAlpha[i], ms, this::restore);
            fades = true;
        }
        if (!fades) restore();
    }

    private static void fade(@NonNull View layer, float to, long ms, @Nullable Runnable then) {
        layer.animate().cancel();
        layer.animate().alpha(to).setDuration(ms).withEndAction(then)
            .setInterpolator(com.termux.app.chrome.GlassMotionPlayer.showing()).start();
    }

    /**
     * Overview is part way in, swiped past the first page (#356): the pages show at their own
     * alpha, sliding beside it, and the chrome at {@code chromeShown} (0 to 1) of its own, going
     * as Overview covers it. Remembers each layer's alpha the first time. Per frame: alpha only.
     */
    void showUnder(@Nullable View pages, @Nullable View chrome, float chromeShown) {
        hold(pages, chrome);
        covering(false);
        if (mLayers[0] != null) mLayers[0].setAlpha(mRestAlpha[0]);
        if (mLayers[1] != null) {
            float shown = Math.max(0f, Math.min(1f, chromeShown));
            mLayers[1].setAlpha(mRestAlpha[1] * shown);
        }
    }

    /** Remembers the layers and their alphas at rest, once until {@link #restore}. */
    private void hold(@Nullable View pages, @Nullable View chrome) {
        if (mHeld) return;
        mLayers[0] = pages;
        mLayers[1] = chrome;
        for (int i = 0; i < mLayers.length; i++) {
            View layer = mLayers[i];
            if (layer != null) mRestAlpha[i] = layer.getAlpha();
        }
        mHeld = true;
    }

    /** The layers go back to the alpha they had. Idempotent. */
    void restore() {
        if (!mHeld) return;
        mHeld = false;
        covering(false);
        for (int i = 0; i < mLayers.length; i++) {
            View layer = mLayers[i];
            mLayers[i] = null;
            if (layer == null) continue;
            layer.animate().cancel();
            layer.setAlpha(mRestAlpha[i]);
        }
    }
}
