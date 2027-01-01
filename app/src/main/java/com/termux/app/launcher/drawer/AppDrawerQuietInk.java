package com.termux.app.launcher.drawer;

import android.graphics.Color;

import androidx.annotation.ColorInt;

import com.termux.app.chrome.GlassInk;

/**
 * The capsule's ink for one of its words: as weak as the word may be, and as strong as it needs to read where it
 * stands ({@link GlassInk#quieter}); where the whole ink is short, the nearest tone of it that reads
 * ({@link GlassInk#faceInk}). Asked at every draw, so the last answer is kept.
 */
final class AppDrawerQuietInk {

    private final int mAlpha;
    @ColorInt private int mSurface;
    @ColorInt private int mInk;
    private double mTarget;
    @ColorInt private int mAnswer = Color.TRANSPARENT;

    /** @param alpha the least the word is drawn at, of 255 */
    AppDrawerQuietInk(int alpha) {
        mAlpha = alpha;
    }

    /** @param target what the word is held to, at the user's legibility level already */
    @ColorInt
    int on(@ColorInt int surface, @ColorInt int ink, double target) {
        if (surface != mSurface || ink != mInk || target != mTarget) {
            mSurface = surface;
            mInk = ink;
            mTarget = target;
            int quiet = GlassInk.quieter(surface, ink, mAlpha, target);
            mAnswer = Color.alpha(quiet) == 255 ? GlassInk.faceInk(surface, quiet, target) : quiet;
        }
        return mAnswer;
    }
}
