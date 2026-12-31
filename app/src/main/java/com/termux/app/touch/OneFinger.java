package com.termux.app.touch;

import android.view.MotionEvent;

import androidx.annotation.NonNull;

/**
 * A touch as the finger that began it lives it. A view that presses, drags or holds with one finger
 * switches on {@link #read} in place of the event's own action: that finger's lift ends the touch where
 * it stood, also while others stay down, and no other finger moves it or takes it over. Every touch
 * read here ends exactly once, with {@code ACTION_UP} or {@code ACTION_CANCEL}.
 */
public final class OneFinger {

    /** The event is another finger's, or this one's touch is over: nothing to do. */
    public static final int NOT_ITS = -1;

    private int mId = MotionEvent.INVALID_POINTER_ID;
    private boolean mDown;
    private boolean mJoins;
    private float mJoinX;
    private float mJoinY;
    private float mX;
    private float mY;
    private float mRawX;
    private float mRawY;

    /** What {@code event} is to the touch's own finger: down, move, up, cancel or {@link #NOT_ITS}. */
    public int read(@NonNull MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || mJoins) {
            int first = action == MotionEvent.ACTION_DOWN ? 0 : nearest(event);
            mId = event.getPointerId(first);
            mDown = true;
            mJoins = false;
            stand(event, first);
            if (action == MotionEvent.ACTION_DOWN) return action;
        }
        if (!mDown) return NOT_ITS;
        switch (action) {
            case MotionEvent.ACTION_POINTER_UP:
                if (event.getPointerId(event.getActionIndex()) != mId) return NOT_ITS;
                action = MotionEvent.ACTION_UP;
                break;
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                break;
            default:
                return NOT_ITS;
        }
        int index = event.findPointerIndex(mId);
        if (index >= 0) stand(event, index);
        // Its lift was lost: the touch is over, and where it ended nobody knows.
        else action = MotionEvent.ACTION_CANCEL;
        mDown = action == MotionEvent.ACTION_MOVE;
        return action;
    }

    /**
     * The touch under way began in another view and goes on here: of the next event's fingers, the one
     * nearest ({@code x}, {@code y}), where it stands in this view, is the touch's own.
     */
    public void joinNext(float x, float y) {
        mJoins = true;
        mJoinX = x;
        mJoinY = y;
    }

    private int nearest(@NonNull MotionEvent event) {
        int nearest = 0;
        double least = Double.MAX_VALUE;
        for (int i = 0; i < event.getPointerCount(); i++) {
            double away = Math.hypot(event.getX(i) - mJoinX, event.getY(i) - mJoinY);
            if (away < least) {
                least = away;
                nearest = i;
            }
        }
        return nearest;
    }

    /** The finger's pointer id, for a {@link android.view.VelocityTracker}; still its own as it lifts. */
    public int id() {
        return mId;
    }

    private void stand(@NonNull MotionEvent event, int index) {
        mX = event.getX(index);
        mY = event.getY(index);
        // getRawX(int) is Android 10's.
        mRawX = event.getRawX() + mX - event.getX();
        mRawY = event.getRawY() + mY - event.getY();
    }

    /** Where the finger is, or was as it lifted, in the view. */
    public float x() {
        return mX;
    }

    public float y() {
        return mY;
    }

    /** The same on the screen, for a view that moves with the finger. */
    public float rawX() {
        return mRawX;
    }

    public float rawY() {
        return mRawY;
    }
}
