package com.termux.app.things;

import android.view.MotionEvent;

import androidx.annotation.NonNull;

/**
 * A window-level look for two fingers closing, which only watches: it never consumes a touch, so
 * one-finger page swipes and window scrolls go on as they were. Edit mode's own touch owner reads
 * a pinch only inside a gesture it claimed; this reads one on bare space, where nothing claims it,
 * and runs {@code onPinchIn} once per gesture when the fingers stand at {@link
 * TouchDispatch#PINCH_IN_RATIO} of their starting distance. Reused; no allocation per event.
 */
public final class PinchWatch {

    private final Runnable mOnPinchIn;
    private float mStart;
    private boolean mFired;

    public PinchWatch(@NonNull Runnable onPinchIn) {
        mOnPinchIn = onPinchIn;
    }

    /** Reads one event of the window's stream; {@code claimed} is whether edit mode's owner has the gesture. */
    public void onTouch(@NonNull MotionEvent event, boolean claimed) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mStart = 0f;
                mFired = false;
                return;
            case MotionEvent.ACTION_POINTER_DOWN:
                // Only the second finger starts a look; a third joins nothing.
                mStart = event.getPointerCount() == 2 && !claimed ? span(event) : 0f;
                return;
            case MotionEvent.ACTION_POINTER_UP:
                if (event.getPointerCount() <= 2) mStart = 0f;
                return;
            case MotionEvent.ACTION_MOVE:
                if (mStart > 0f && !mFired && !claimed && event.getPointerCount() == 2
                        && span(event) <= mStart * TouchDispatch.PINCH_IN_RATIO) {
                    mFired = true;
                    mOnPinchIn.run();
                }
                return;
            default:
        }
    }

    private static float span(@NonNull MotionEvent event) {
        float dx = event.getX(0) - event.getX(1);
        float dy = event.getY(0) - event.getY(1);
        return (float) Math.sqrt(dx * dx + dy * dy);
    }
}
