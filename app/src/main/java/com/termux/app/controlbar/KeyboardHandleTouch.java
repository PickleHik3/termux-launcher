package com.termux.app.controlbar;

import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A finger on the keyboard's handle or its peek card ({@link KeyboardHandle}): the press lights
 * the handle at once ({@link KeyboardHandleDrawable#setPressed}), a tap shows or hides the
 * keyboard, a vertical drag moves it with the finger where it can follow and else counts as a
 * swipe. The handle in the keyboard and the peek card share it, so both read one gesture.
 */
public final class KeyboardHandleTouch {

    @NonNull private final KeyboardHandle.Listener mListener;
    @NonNull private final KeyboardHandleDrawable mHandle;
    /** Whether a tap here shows the keyboard (the peek card) or hides it (the handle). */
    private final boolean mPeek;
    private final float mDensity;
    private final float mTouchSlop;
    private float mDownX;
    private float mDownY;
    private boolean mTracking;
    /** Whether this touch asked to drag the keyboard yet, and whether it is dragging it. */
    private boolean mDragAsked;
    private boolean mDragging;
    /** Whether the finger went past the slop sideways at any point: no tap, no swipe. */
    private boolean mAside;
    @Nullable private VelocityTracker mVelocity;

    public KeyboardHandleTouch(@NonNull Context context, @NonNull KeyboardHandle.Listener listener,
                               @NonNull KeyboardHandleDrawable handle, boolean peek) {
        mListener = listener;
        mHandle = handle;
        mPeek = peek;
        mDensity = context.getResources().getDisplayMetrics().density;
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    /** Whether a touch is under way. */
    public boolean tracking() {
        return mTracking;
    }

    /**
     * Takes a touch event on {@code view}; a touch is taken from its down, which the caller hands
     * over only when it starts on the handle.
     */
    public boolean onTouchEvent(@NonNull View view, @NonNull MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = ev.getRawX();
                mDownY = ev.getRawY();
                mTracking = true;
                mDragAsked = false;
                mDragging = false;
                mAside = false;
                if (mVelocity == null) mVelocity = VelocityTracker.obtain();
                else mVelocity.clear();
                addScreenMovement(mVelocity, ev);
                if (view.getParent() != null) view.getParent().requestDisallowInterceptTouchEvent(true);
                mHandle.setPressed(true);
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (!mTracking) return false;
                if (mVelocity != null) addScreenMovement(mVelocity, ev);
                float dy = ev.getRawY() - mDownY;
                if (Math.abs(ev.getRawX() - mDownX) > mTouchSlop) mAside = true;
                if (!mDragAsked && !mAside && Math.abs(dy) > mTouchSlop) {
                    mDragAsked = true;
                    mDragging = mListener.onDragBegin(dy < 0f) > 0;
                }
                if (mDragging) mListener.onDrag(dy);
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (!mTracking) return false;
                mTracking = false;
                mHandle.setPressed(false);
                float dy = ev.getRawY() - mDownY;
                float vy = 0f;
                if (mVelocity != null) {
                    addScreenMovement(mVelocity, ev);
                    mVelocity.computeCurrentVelocity(1000);
                    vy = mVelocity.getYVelocity();
                }
                if (mDragging) {
                    mDragging = false;
                    mListener.onDragEnd(dy, vy);
                    return true;
                }
                // A release beyond the slop is a swipe the way it went (or nothing), never a tap,
                // whether or not a move came before it.
                boolean moved = mDragAsked || Math.abs(dy) > mTouchSlop;
                // A sideways drag past the slop is neither a tap nor a swipe.
                boolean aside = !mDragAsked && (mAside || Math.abs(ev.getRawX() - mDownX) > mTouchSlop);
                KeyboardHandle.Swipe swipe = aside ? KeyboardHandle.Swipe.NONE : moved ? KeyboardHandle.release(dy, vy, mDensity)
                    : KeyboardHandle.tap(mPeek);
                if (swipe != KeyboardHandle.Swipe.NONE) {
                    if (!moved) view.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                    mListener.onSwiped(swipe);
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                if (!mTracking) return false;
                mTracking = false;
                mHandle.setPressed(false);
                // A drag taken away settles from where the finger left it.
                if (mDragging) {
                    mDragging = false;
                    mListener.onDragEnd(ev.getRawY() - mDownY, 0f);
                }
                return true;
            default:
                return mTracking;
        }
    }

    /**
     * Feeds {@code ev} to {@code tracker} in screen coordinates: the view the finger is on moves
     * with it, so its own coordinates would hide the pull. The event's offset is put back.
     */
    static void addScreenMovement(@NonNull VelocityTracker tracker, @NonNull MotionEvent ev) {
        float dx = ev.getRawX() - ev.getX();
        float dy = ev.getRawY() - ev.getY();
        ev.offsetLocation(dx, dy);
        tracker.addMovement(ev);
        ev.offsetLocation(-dx, -dy);
    }

    /** Lets the velocity tracker go: the view left the window. */
    public void release() {
        if (mVelocity != null) {
            mVelocity.recycle();
            mVelocity = null;
        }
        mTracking = false;
        mDragging = false;
        mHandle.setPressed(false);
    }
}
