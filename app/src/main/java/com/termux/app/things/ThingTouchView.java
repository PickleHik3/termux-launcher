package com.termux.app.things;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;

/**
 * Edit mode's one touch owner: a bare view filling edit mode's overlay in the editor layer, under
 * its cards and bar. Every touch that reaches edit mode's overlay comes here first; a press on a
 * thing a provider answers for is claimed and read by {@link TouchDispatch}, and anything else is
 * left to the screen below (pages turn, windows scroll; their taps reach edit mode through its host
 * as taps on empty space). It draws nothing and holds no state between gestures, so it can never
 * leave the screen unanswering: a press it does not claim is not its own, and Back always leaves.
 */
@SuppressLint("ViewConstructor")
public final class ThingTouchView extends View {

    @NonNull private final TouchDispatch mDispatch;
    private final Runnable mHold = this::onHold;

    public ThingTouchView(@NonNull Context context, @NonNull TouchDispatch.Target target) {
        super(context);
        mDispatch = new TouchDispatch(target, ViewConfiguration.get(context).getScaledTouchSlop());
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Whether a gesture this view claimed is running (its pinch and moves are its own). */
    public boolean claims() {
        return !mSpent && mActiveId >= 0;
    }

    private void onHold() {
        mDispatch.hold();
    }

    /** The pointer that started the gesture; -1 before one, and after it lifted or was taken. */
    private int mActiveId = -1;
    /** The gesture ended (its finger lifted); the fingers left on the glass are not its own. */
    private boolean mSpent;

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                removeCallbacks(mHold);
                mSpent = false;
                mActiveId = event.getPointerId(0);
                if (!mDispatch.down(event.getRawX(), event.getRawY())) {
                    mActiveId = -1;
                    return false;
                }
                if (mDispatch.waitsForHold()) postDelayed(mHold, ViewConfiguration.getLongPressTimeout());
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                removeCallbacks(mHold);
                if (!mSpent) mDispatch.secondDown(span(event));
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                // The finger that started the gesture lifting ends it where it stood; another
                // finger lifting or staying never takes it over.
                if (!mSpent && event.getPointerId(event.getActionIndex()) == mActiveId) {
                    removeCallbacks(mHold);
                    mSpent = true;
                    int lifted = event.getActionIndex();
                    mDispatch.up(event.getX(lifted) + event.getRawX() - event.getX(),
                        event.getY(lifted) + event.getRawY() - event.getY());
                }
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (mSpent) return true;
                int index = event.findPointerIndex(mActiveId);
                if (index < 0) return true;
                if (event.getPointerCount() > 1) mDispatch.span(span(event));
                mDispatch.move(event.getX(index) + event.getRawX() - event.getX(),
                    event.getY(index) + event.getRawY() - event.getY());
                if (!mDispatch.waitsForHold()) removeCallbacks(mHold);
                return true;
            }
            case MotionEvent.ACTION_UP:
                removeCallbacks(mHold);
                if (!mSpent) mDispatch.up(event.getRawX(), event.getRawY());
                mSpent = true;
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(mHold);
                if (!mSpent) mDispatch.cancel();
                mSpent = true;
                return true;
            default:
                return true;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(mHold);
        mDispatch.cancel();
        super.onDetachedFromWindow();
    }

    /** How far apart the first two fingers stand, px. */
    private static float span(@NonNull MotionEvent event) {
        if (event.getPointerCount() < 2) return 0f;
        float dx = event.getX(0) - event.getX(1);
        float dy = event.getY(0) - event.getY(1);
        return (float) Math.sqrt(dx * dx + dy * dy);
    }
}
