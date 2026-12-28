package com.termux.app.controlbar;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The scroll of a side Dock too short for its buttons, which keep their size
 * ({@link DockButtonRows#railLength}): how far its content is moved up, the finger that moves it, the
 * glide after a flick, and the fade at an end with more past it. It glides and comes to rest on whole
 * cells as Home's page numbers do ({@link PageRowScroll}), so the last button in view is always the one
 * cut in half. A rail with room for everything does not scroll, stands at its start and draws as it is.
 * Touches are read in the view's own coordinates, which the content moves in. At rest nothing runs.
 */
final class RailScroll {

    /** Nearer to its rest than this it is there, px. */
    private static final float STILL_PX = 0.5f;

    @NonNull private final View mView;
    /** The content moved: what stands over it follows. */
    @NonNull private final Runnable mMoved;
    /** It came to rest somewhere else. */
    @NonNull private final Runnable mRested;
    /** On its way to {@link #mRest}; null while it stands or a finger has it. */
    @Nullable private ValueAnimator mGlide;
    private float mRest;
    @Nullable private VelocityTracker mVelocity;

    /** How much longer the content is than its room, px, and how far it is moved up. */
    private float mMost;
    private float mAt;
    /** One of its cells, px: it rests a whole number of them from its start, or at its end. */
    private float mCell;
    /** The finger that has the content, and where it last was. */
    private boolean mHeld;
    private int mPointer;
    private float mFinger;
    /** A finger stopped it on its way to a rest without taking it. */
    private boolean mHalted;

    @NonNull private final Paint mFade = new Paint();
    private float mFadePx;

    RailScroll(@NonNull View view, @NonNull Runnable moved, @NonNull Runnable rested) {
        mView = view;
        mMoved = moved;
        mRested = rested;
        mFade.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
    }

    /**
     * The content is {@code morePx} longer than its room (0: it fits), in cells of {@code cellPx}, and
     * fades over {@code fadePx} at its ends.
     */
    void fit(float morePx, float cellPx, float fadePx) {
        float most = morePx < 1f ? 0f : morePx;
        boolean other = most != mMost || cellPx != mCell;
        mMost = most;
        mCell = cellPx;
        if (mMost == 0f) stop();
        // A keyboard of another height changes the cells under it: it stands on whole ones again.
        mAt = other && !mHeld && mGlide == null ? restNear(mAt) : inside(mAt);
        if (fadePx == mFadePx || fadePx <= 0f) return;
        mFadePx = fadePx;
        mFade.setShader(new LinearGradient(0f, 0f, 0f, fadePx, Color.BLACK, Color.TRANSPARENT, Shader.TileMode.CLAMP));
    }

    /** Whether there is more than the room shows. */
    boolean scrolls() {
        return mMost > 0f;
    }

    /** How much longer the content is than its room, px. */
    float pastPx() {
        return mMost;
    }

    /** How far the content is moved up, whole px, so its glyphs stay sharp. */
    int at() {
        return Math.round(mAt);
    }

    /** Whether there is more past the bottom. */
    boolean moreBelow() {
        return mMost - mAt >= 1f;
    }

    /** The view goes away: it is found at a rest. */
    void rest() {
        stop();
        mHeld = false;
        mAt = restNear(mAt);
    }

    /** Other content stands there: it shows its start. */
    void toStart() {
        stop();
        mAt = 0f;
    }

    // ---- the finger ------------------------------------------------------------------------------

    /**
     * A touch event before the content sees it; true when the scroll has the finger. One that lands on
     * a glide stops it, and is no tap; one that lands as it settles is the content's.
     */
    boolean touch(@NonNull MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mHeld = false;
                mHalted = mGlide != null;
                boolean caught = mHalted && Math.abs(mRest - mAt) > mCell / 2f + 1f;
                stop();
                if (caught) take(event);
                return caught;
            case MotionEvent.ACTION_MOVE:
                if (mHeld) drag(event);
                return mHeld;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                boolean held = mHeld;
                if (held) letGo(event);
                else if (mHalted) glideTo(restNear(mAt));
                mHalted = false;
                return held;
            default:
                return mHeld;
        }
    }

    /** The finger of {@code event} moves the content from here until it lifts. */
    void take(@NonNull MotionEvent event) {
        stop();
        mHeld = true;
        mPointer = event.getPointerId(0);
        mFinger = event.getY(0);
        mVelocity = VelocityTracker.obtain();
        mVelocity.addMovement(event);
        if (mView.getParent() != null) mView.getParent().requestDisallowInterceptTouchEvent(true);
    }

    private void drag(@NonNull MotionEvent event) {
        if (mVelocity != null) mVelocity.addMovement(event);
        int finger = event.findPointerIndex(mPointer);
        if (finger < 0) return;
        float y = event.getY(finger);
        moveTo(mAt + mFinger - y);
        mFinger = y;
    }

    private void letGo(@NonNull MotionEvent event) {
        float speed = 0f;
        // The lift may be the first that is heard of the finger's last stretch.
        if (event.getActionMasked() == MotionEvent.ACTION_UP) drag(event);
        if (mVelocity != null && event.getActionMasked() == MotionEvent.ACTION_UP) {
            ViewConfiguration touch = ViewConfiguration.get(mView.getContext());
            mVelocity.computeCurrentVelocity(1000, touch.getScaledMaximumFlingVelocity());
            speed = mVelocity.getYVelocity(mPointer);
            if (Math.abs(speed) < touch.getScaledMinimumFlingVelocity()) speed = 0f;
        }
        mHeld = false;
        dropVelocity();
        glideTo(restNear(mAt - speed * PageRowScroll.GLIDE_MS / 1000f));
    }

    /** From where it stands to {@code rest}, slowing as Home's page numbers do. */
    private void glideTo(float rest) {
        float from = mAt;
        float shortOf = rest - from;
        if (Math.abs(shortOf) <= STILL_PX) {
            moveTo(rest);
            mRested.run();
            return;
        }
        mRest = rest;
        float ms = PageRowScroll.GLIDE_MS * (float) Math.log(Math.abs(shortOf) / STILL_PX);
        ValueAnimator glide = ValueAnimator.ofFloat(0f, ms);
        glide.setDuration(Math.round(ms));
        glide.setInterpolator(null);
        glide.addUpdateListener(a -> {
            if (mGlide != a) return;
            float since = (float) a.getAnimatedValue();
            if (since < ms) {
                moveTo(rest - shortOf * (float) Math.exp(-since / PageRowScroll.GLIDE_MS));
                return;
            }
            mGlide = null;
            moveTo(rest);
            // The room may have changed on the way, and its cells with it.
            glideTo(restNear(mAt));
        });
        mGlide = glide;
        glide.start();
    }

    /** The rest nearest {@code at}: whole cells from the start, or the end. */
    private float restNear(float at) {
        if (mCell <= 0f) return inside(at);
        float cells = inside(Math.round(at / mCell) * mCell);
        return mMost - at < Math.abs(cells - at) ? mMost : cells;
    }

    /** Ends the glide where it stands. */
    private void stop() {
        ValueAnimator glide = mGlide;
        mGlide = null;
        if (glide != null) glide.cancel();
        dropVelocity();
    }

    private void dropVelocity() {
        if (mVelocity != null) mVelocity.recycle();
        mVelocity = null;
    }

    /** Brings {@code from} to {@code to}, px down the content, whole into view, clear of the fades. */
    void show(float from, float to) {
        if (!scrolls()) return;
        float room = mView.getHeight();
        if (from - mFadePx < mAt) moveTo(from - mFadePx);
        else if (to + mFadePx > mAt + room) moveTo(to + mFadePx - room);
        else return;
        mRested.run();
    }

    private void moveTo(float at) {
        int was = at();
        mAt = inside(at);
        if (at() == was) return;
        mView.invalidate();
        mMoved.run();
    }

    private float inside(float at) {
        return Math.max(0f, Math.min(mMost, at));
    }

    // ---- drawing ---------------------------------------------------------------------------------

    /** The content is drawn between this and {@link #end}, in its own coordinates. */
    int begin(@NonNull Canvas canvas) {
        int layer = canvas.saveLayer(0f, 0f, mView.getWidth(), mView.getHeight(), null);
        canvas.translate(0f, -at());
        return layer;
    }

    void end(@NonNull Canvas canvas, int layer) {
        canvas.translate(0f, at());
        fade(canvas, mAt);
        canvas.translate(0f, mView.getHeight());
        canvas.scale(1f, -1f);
        fade(canvas, mMost - mAt);
        canvas.restoreToCount(layer);
    }

    /** Fades the end at the canvas's origin, as far as {@code pastPx} lie past it. */
    private void fade(@NonNull Canvas canvas, float pastPx) {
        if (pastPx <= 0f || mFadePx <= 0f) return;
        mFade.setAlpha(Math.round(255f * Math.min(1f, pastPx / mFadePx)));
        canvas.drawRect(0f, 0f, mView.getWidth(), mFadePx, mFade);
    }
}
