package com.termux.app.editmode;

import android.animation.ValueAnimator;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.place.BottomInsetFrameLayout;

/**
 * Edit mode's miniature: the live shell drawn scaled about its top centre with rounded corners
 * ({@link BottomInsetFrameLayout#setContentTransform}), and the {@link MiniatureMapper} that
 * matches it. No picture of the desktop is kept: the live views draw under the transform, and
 * while it is shown they get no touch ({@link BottomInsetFrameLayout.MiniatureTap}). Only the transform moves: with
 * the sheet between its two heights ({@link #hold}), and in a glide to Edit Dock's board and back
 * ({@link #show}). {@link #restore} puts the shell back at full size at once and is safe from any state.
 */
final class Miniature {

    static final long MOVE_MS = 220;

    /**
     * Hears every pose the screen stands in: once at a jump ({@code from == to}, {@code t == 1}),
     * and on each frame of a glide, so the stage's hole, the views over the sheet and the touch
     * bounds follow the same pose the shell is drawn at.
     */
    interface Glide {
        void frame(@NonNull MiniatureGeometry.Pose from, @NonNull MiniatureGeometry.Pose to, float t);
    }

    @Nullable private final BottomInsetFrameLayout mShell;
    @NonNull private final Glide mGlide;
    @NonNull private final BottomInsetFrameLayout.MiniatureTap mTap;
    @NonNull private final MiniatureMapper mMapper = new MiniatureMapper();
    @Nullable private ValueAnimator mMove;
    @Nullable private MiniatureGeometry.Pose mFrom;
    @Nullable private MiniatureGeometry.Pose mTo;
    private float mT = 1f;
    private float mShellX;
    private float mShellY;
    private int mShellWidth = -1;
    private int mShellHeight = -1;
    private boolean mShown;
    /** The shell stands between two poses, where {@link #hold} put it. */
    private boolean mHeld;

    Miniature(@Nullable BottomInsetFrameLayout shell, @NonNull Glide glide,
              @NonNull BottomInsetFrameLayout.MiniatureTap tap) {
        mShell = shell;
        mGlide = glide;
        mTap = tap;
    }

    @NonNull
    MiniatureMapper mapper() {
        return mMapper;
    }

    /** Whether a shell is drawn as the miniature now. */
    boolean shown() {
        return mShown;
    }

    /** Whether the shell is gliding from one pose to another now. */
    boolean gliding() {
        return mMove != null && mMove.isRunning();
    }

    /** The pose the screen stands in, or glides to; null while not shown. */
    @Nullable
    MiniatureGeometry.Pose target() {
        return mShown ? mTo : null;
    }

    /** Where the glide started, while one runs; else null. */
    @Nullable
    MiniatureGeometry.Pose from() {
        return gliding() ? mFrom : null;
    }

    /** How far the glide has come, 0 to 1; 1 at rest. */
    float progress() {
        return gliding() ? mT : 1f;
    }

    /**
     * Stands the shell at {@code pose}; {@code shellX} and {@code shellY} are its unscaled top-left
     * on screen. {@code animate} glides from the pose it stands at (the board comes or goes);
     * otherwise it jumps, except while a glide runs and the shell has not moved or changed size:
     * then the glide keeps running and ends at {@code pose} (the Dock reports the board's rect a
     * frame after Arrange's glide began). The pose it already stands or glides at does nothing,
     * unless the shell changed size (its clip and touch bounds are measured from it).
     */
    void show(@NonNull MiniatureGeometry.Pose pose, float shellX, float shellY, boolean animate) {
        BottomInsetFrameLayout shell = mShell;
        if (shell == null) return;
        boolean resized = shell.getWidth() != mShellWidth || shell.getHeight() != mShellHeight;
        boolean moved = shellX != mShellX || shellY != mShellY;
        mShellX = shellX;
        mShellY = shellY;
        mShellWidth = shell.getWidth();
        mShellHeight = shell.getHeight();
        boolean held = mHeld;
        mHeld = false;
        if (mShown && !held && pose.sameAs(mTo) && !resized && !moved) return;
        if (!animate && gliding() && !resized && !moved && mFrom != null) {
            mTo = pose;
            write(mFrom, pose, mT);
            return;
        }
        MiniatureGeometry.Pose from = mTo;
        ValueAnimator running = mMove;
        mMove = null;
        if (running != null) running.cancel();
        mTo = pose;
        if (!animate || !mShown || from == null || pose.sameAs(from)) {
            mFrom = pose;
            mT = 1f;
            write(pose, pose, 1f);
            return;
        }
        mFrom = from;
        mT = 0f;
        ValueAnimator move = ValueAnimator.ofFloat(0f, 1f);
        move.setDuration(MOVE_MS);
        move.setInterpolator(new DecelerateInterpolator());
        move.addUpdateListener(animation -> {
            if (!mShown || mMove != animation) return;
            mT = (float) animation.getAnimatedValue();
            // The target as it is now: a glide may be given a new one while it runs.
            MiniatureGeometry.Pose to = mTo;
            if (to != null) write(from, to, mT);
        });
        move.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (mMove != animation) return;
                mMove = null;
                mT = 1f;
                MiniatureGeometry.Pose end = mTo;
                mFrom = end;
                if (mShown) write(end, end, 1f);
            }
        });
        mMove = move;
        move.start();
    }

    /**
     * Stands the shell {@code t} of the way from {@code from} to {@code to}, where the sheet stands
     * between its two heights, until the next {@link #show}. False with no shell to stand.
     */
    boolean hold(@NonNull MiniatureGeometry.Pose from, @NonNull MiniatureGeometry.Pose to, float t,
                 float shellX, float shellY) {
        BottomInsetFrameLayout shell = mShell;
        if (shell == null) return false;
        mShellX = shellX;
        mShellY = shellY;
        mShellWidth = shell.getWidth();
        mShellHeight = shell.getHeight();
        ValueAnimator running = mMove;
        mMove = null;
        if (running != null) running.cancel();
        mHeld = true;
        mFrom = from;
        mTo = to;
        mT = t;
        write(from, to, t);
        return true;
    }

    private void write(@NonNull MiniatureGeometry.Pose from, @NonNull MiniatureGeometry.Pose to, float t) {
        BottomInsetFrameLayout shell = mShell;
        if (shell == null) return;
        float scale = from.scale + (to.scale - from.scale) * t;
        float translationX = from.translationX + (to.translationX - from.translationX) * t;
        float translationY = from.translationY + (to.translationY - from.translationY) * t;
        mShown = true;
        shell.setMiniatureTap(mTap);
        shell.setContentTransform(scale, to.pivotX, to.pivotY, translationX, translationY, to.radiusPx);
        mMapper.set(scale, mShellX + to.pivotX, mShellY + to.pivotY, translationX, translationY);
        mGlide.frame(from, to, t);
    }

    /** The shell back at full size, the mapper the identity. Safe to call at any time, more than once. */
    void restore() {
        ValueAnimator move = mMove;
        mMove = null;
        mHeld = false;
        mShown = false;
        mFrom = null;
        mTo = null;
        mT = 1f;
        mShellWidth = -1;
        mShellHeight = -1;
        if (move != null) move.cancel();
        mMapper.reset();
        if (mShell != null) {
            mShell.setMiniatureTap(null);
            mShell.clearContentTransform();
        }
    }
}
