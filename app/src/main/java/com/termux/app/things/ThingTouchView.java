package com.termux.app.things;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Edit mode's one touch owner: a bare view filling edit mode's overlay in the editor layer, under
 * its cards and bar. Every touch that reaches edit mode's overlay comes here first; a press on a
 * thing a provider answers for is claimed and read by {@link TouchDispatch}, and anything else is
 * left to the screen below (pages turn, windows scroll; their taps reach edit mode through its host
 * as taps on empty space). It draws nothing and holds no state between gestures, so it can never
 * leave the screen unanswering: a press it does not claim is not its own, and Back always leaves.
 *
 * <p>While a view below it takes the gestures ({@link #setTwoFingerTarget}, the wallpaper's crop),
 * every gesture goes to that view from its first finger: no thing is pressed under it, and no
 * pinch opens the pages view. A gesture that began before it was set hands over at its second
 * finger, and nothing the first began is kept.</p>
 */
@SuppressLint("ViewConstructor")
public final class ThingTouchView extends View {

    @NonNull private final TouchDispatch mDispatch;
    private final Runnable mHold = this::onHold;
    /** The view two-finger gestures go to; null when they are edit mode's own. */
    @Nullable private View mTwoFingers;
    /** The gesture now goes to {@link #mTwoFingers} until its last finger lifts. */
    private boolean mHanded;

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

    /** Hands every gesture that gains a second finger to {@code view} (a sibling below); null stops it. */
    public void setTwoFingerTarget(@Nullable View view) {
        mTwoFingers = view;
        if (view == null) mHanded = false;
    }

    /** Sends {@code event} to the two-finger view, in its own coordinates. */
    private void handOver(@NonNull View target, @NonNull MotionEvent event) {
        MotionEvent copy = MotionEvent.obtain(event);
        copy.offsetLocation(getLeft() - target.getLeft(), getTop() - target.getTop());
        target.dispatchTouchEvent(copy);
        copy.recycle();
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        View target = mTwoFingers;
        if (mHanded && target != null) {
            handOver(target, event);
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) mHanded = false;
            return true;
        }
        mHanded = false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                removeCallbacks(mHold);
                if (target != null) {
                    // The crop is up: the live picture is its to move, so no thing is pressed,
                    // selected or moved under the finger.
                    mSpent = true;
                    mActiveId = -1;
                    mHanded = true;
                    handOver(target, event);
                    return true;
                }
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
                if (target != null) {
                    // Two fingers are the view's below: what the first began is let go, and the
                    // view gets the gesture from its first finger on.
                    if (!mSpent) mDispatch.cancel();
                    mSpent = true;
                    mActiveId = -1;
                    mHanded = true;
                    MotionEvent down = firstFingerDown(event);
                    handOver(target, down);
                    down.recycle();
                    handOver(target, event);
                    return true;
                }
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

    /** An ACTION_DOWN for the first finger alone, carrying that finger's real pointer id. */
    @NonNull
    private static MotionEvent firstFingerDown(@NonNull MotionEvent event) {
        MotionEvent.PointerProperties[] props = {new MotionEvent.PointerProperties()};
        MotionEvent.PointerCoords[] coords = {new MotionEvent.PointerCoords()};
        event.getPointerProperties(0, props[0]);
        event.getPointerCoords(0, coords[0]);
        return MotionEvent.obtain(event.getDownTime(), event.getEventTime(), MotionEvent.ACTION_DOWN, 1,
            props, coords, event.getMetaState(), event.getButtonState(), event.getXPrecision(),
            event.getYPrecision(), event.getDeviceId(), event.getEdgeFlags(), event.getSource(),
            event.getFlags());
    }

    /** How far apart the first two fingers stand, px. */
    private static float span(@NonNull MotionEvent event) {
        if (event.getPointerCount() < 2) return 0f;
        float dx = event.getX(0) - event.getX(1);
        float dy = event.getY(0) - event.getY(1);
        return (float) Math.sqrt(dx * dx + dy * dy);
    }
}
