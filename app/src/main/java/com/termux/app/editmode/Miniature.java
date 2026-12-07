package com.termux.app.editmode;

import android.animation.ValueAnimator;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.place.BottomInsetFrameLayout;

/**
 * Edit mode's miniature: the live shell drawn scaled about its top centre with rounded corners
 * ({@link BottomInsetFrameLayout#setContentTransform}), and the {@link MiniatureMapper} that
 * matches it. No picture of the desktop is kept: the live views draw under the transform. Only
 * the transform animates (between the sheet's two heights); {@link #restore} puts the shell back
 * at full size at once and is safe from any state.
 */
final class Miniature {

    static final long MOVE_MS = 220;

    @Nullable private final BottomInsetFrameLayout mShell;
    @NonNull private final MiniatureMapper mMapper = new MiniatureMapper();
    @Nullable private ValueAnimator mMove;
    private float mScale = 1f;
    private float mTranslationX;
    private float mTranslationY;
    private float mPivotX;
    private float mPivotY;
    private float mRadius;
    private float mShellX;
    private float mShellY;
    private boolean mShown;

    Miniature(@Nullable BottomInsetFrameLayout shell) {
        mShell = shell;
    }

    @NonNull
    MiniatureMapper mapper() {
        return mMapper;
    }

    /** Whether a shell is drawn as the miniature now. */
    boolean shown() {
        return mShown;
    }

    /**
     * Stands the shell at {@code pose}; {@code shellX} and {@code shellY} are its unscaled top-left
     * on screen. {@code animate} glides from where it stands (a sheet height change); otherwise it
     * jumps. Unchanged poses do nothing.
     */
    void show(@NonNull MiniatureGeometry.Pose pose, float shellX, float shellY, boolean animate) {
        BottomInsetFrameLayout shell = mShell;
        if (shell == null) return;
        mShellX = shellX;
        mShellY = shellY;
        mPivotX = pose.pivotX;
        mPivotY = pose.pivotY;
        mRadius = pose.radiusPx;
        boolean same = mShown && mScale == pose.scale && mTranslationX == pose.translationX
            && mTranslationY == pose.translationY;
        if (same && (mMove == null || !mMove.isRunning())) return;
        if (mMove != null) mMove.cancel();
        mMove = null;
        if (!animate || !mShown) {
            write(pose.scale, pose.translationX, pose.translationY);
            return;
        }
        float fromScale = mScale;
        float fromX = mTranslationX;
        float fromY = mTranslationY;
        ValueAnimator move = ValueAnimator.ofFloat(0f, 1f);
        move.setDuration(MOVE_MS);
        move.setInterpolator(new DecelerateInterpolator());
        move.addUpdateListener(animation -> {
            if (!mShown) return;
            float t = (float) animation.getAnimatedValue();
            write(fromScale + (pose.scale - fromScale) * t, fromX + (pose.translationX - fromX) * t,
                fromY + (pose.translationY - fromY) * t);
        });
        mMove = move;
        move.start();
    }

    private void write(float scale, float translationX, float translationY) {
        BottomInsetFrameLayout shell = mShell;
        if (shell == null) return;
        mScale = scale;
        mTranslationX = translationX;
        mTranslationY = translationY;
        mShown = true;
        shell.setContentTransform(scale, mPivotX, mPivotY, translationX, translationY, mRadius);
        mMapper.set(scale, mShellX + mPivotX, mShellY + mPivotY, translationX, translationY);
    }

    /** The shell back at full size, the mapper the identity. Safe to call at any time, more than once. */
    void restore() {
        ValueAnimator move = mMove;
        mMove = null;
        mShown = false;
        if (move != null) move.cancel();
        mScale = 1f;
        mTranslationX = 0f;
        mTranslationY = 0f;
        mMapper.reset();
        if (mShell != null) mShell.clearContentTransform();
    }
}
