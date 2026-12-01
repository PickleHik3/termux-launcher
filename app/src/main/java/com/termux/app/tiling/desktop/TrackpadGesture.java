package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;

/**
 * Fingers on the Workspace as a laptop touchpad (Workspace Trackpad mode), built from
 * {@code LinuxTouchPointer}'s trackpad math. One finger moves the cursor by its own movement,
 * faster the faster it moves; a tap clicks; a touch within {@link #DOUBLE_TAP_MS} of a tap holds the
 * left button, so tap-then-drag drags; two fingers scroll, and tapped together right-click; a
 * resting finger with a second finger's tap middle-clicks. A still finger held {@link #HOLD_MS}
 * offers a hold ({@link Sink#hold}): when the view takes it (the cursor is on a window's top bar),
 * moving carries the window and lifting drops it.
 *
 * <p>The cursor stays inside the area {@link #setArea} gives (the Workspace above the bar and the
 * keyboard). Pure and allocation-free per event; the view feeds it each MotionEvent's first two
 * pointers.
 */
final class TrackpadGesture {

    /** What the gesture asks of the view. Positions are the cursor's, in the view's px. */
    interface Sink {
        /** The cursor moved to ({@code x}, {@code y}). */
        void moved(float x, float y, long time);

        /** A button went down or up at the cursor ({@link #LEFT}, {@link #RIGHT}, {@link #MIDDLE}). */
        void button(int button, boolean down, long time);

        /** Two fingers scrolled by ({@code dx}, {@code dy}) px of content; a (0, 0) ends the scroll. */
        void scroll(float dx, float dy, long time);

        /** The finger held still with the cursor at ({@code x}, {@code y}); true when the view lifts a window. */
        boolean hold(float x, float y, long time);

        /** A taken hold ended: {@code drop} on a lift, false when it was cancelled. */
        void holdEnded(boolean drop, long time);
    }

    static final int LEFT = 1;
    static final int RIGHT = 2;
    static final int MIDDLE = 3;

    /** A tap lifts within this. */
    static final long TAP_MS = 250L;
    /** A touch this soon after a tap holds the left button. */
    static final long DOUBLE_TAP_MS = 300L;
    /** A still finger held this long offers a hold (the top bar picks a window up). */
    static final long HOLD_MS = 400L;
    /** The most a fast finger multiplies its movement by, over 1. */
    static final float MAX_EXTRA_GAIN = 1.5f;

    static final int DOWN = 0;
    static final int POINTER_DOWN = 1;
    static final int MOVE = 2;
    static final int POINTER_UP = 3;
    static final int UP = 4;
    static final int CANCEL = 5;

    private static final int IDLE = 0;
    private static final int ONE = 1;
    private static final int PRESSED = 2;
    private static final int MOVING = 3;
    private static final int TWO = 4;
    private static final int SCROLL = 5;
    private static final int HELD = 6;
    private static final int SPENT = 7;
    private static final long NEVER = Long.MIN_VALUE / 2;

    private float mSlop = 8f;
    private float mAccelPx = 16f;
    private float mLeft;
    private float mTop;
    private float mRight;
    private float mBottom;
    private boolean mPlaced;
    private float mX;
    private float mY;

    private int mState = IDLE;
    private long mDownTime;
    private long mSecondTime;
    private float mStartX;
    private float mStartY;
    private float mLastX;
    private float mLastY;
    private boolean mTapAllowed;
    private boolean mDragging;
    private long mLastTapUp = NEVER;

    /** The slop a finger moves before it counts as moving, and the acceleration's scale, in px. */
    void configure(float slopPx, float accelPx) {
        if (slopPx > 0f) mSlop = slopPx;
        if (accelPx > 0f) mAccelPx = accelPx;
    }

    /**
     * The area the cursor stays in, in view px. The cursor starts in its middle and is pulled back
     * inside when it shrinks (the keyboard rising). True when the cursor moved.
     */
    boolean setArea(float left, float top, float right, float bottom) {
        mLeft = left;
        mTop = top;
        mRight = right;
        mBottom = bottom;
        if (right <= left || bottom <= top) return false;
        if (!mPlaced) {
            mPlaced = true;
            mX = (left + right) / 2f;
            mY = (top + bottom) / 2f;
            return true;
        }
        float x = clampX(mX);
        float y = clampY(mY);
        if (x == mX && y == mY) return false;
        mX = x;
        mY = y;
        return true;
    }

    /** Puts the cursor at ({@code x}, {@code y}), kept inside the area: where a test starts it. */
    void warpTo(float x, float y) {
        mPlaced = true;
        mX = clampX(x);
        mY = clampY(y);
    }

    float x() {
        return mX;
    }

    float y() {
        return mY;
    }

    /** Whether no finger is on the trackpad. */
    boolean idle() {
        return mState == IDLE;
    }

    /** Whether the left button is held (a tap-then-drag). */
    boolean pressed() {
        return mState == PRESSED;
    }

    /** Whether a taken hold is carrying a window. */
    boolean holding() {
        return mState == HELD;
    }

    /** When a still finger offers its hold, for the view's timer; meaningful after a down. */
    long holdAt() {
        return mDownTime + HOLD_MS;
    }

    /**
     * One event: {@link #DOWN} … {@link #CANCEL}, and the first {@code count} (at most two)
     * pointers' positions in view px.
     */
    void event(int action, int count, float x0, float y0, float x1, float y1, long time, @NonNull Sink sink) {
        switch (action) {
            case DOWN:
                down(x0, y0, time, sink);
                break;
            case POINTER_DOWN:
                if (count >= 2) secondDown(x0, y0, x1, y1, time, sink);
                break;
            case MOVE:
                move(count, x0, y0, x1, y1, time, sink);
                break;
            case POINTER_UP:
                if (mState == TWO || mState == SCROLL) twoEnd(time, sink);
                break;
            case UP:
                up(time, sink);
                break;
            case CANCEL:
                cancel(time, sink);
                break;
            default:
                break;
        }
    }

    /** The view's hold timer ran out at {@code now}: a still single finger offers the hold. */
    void holdDue(long now, @NonNull Sink sink) {
        if (mState != ONE || now - mDownTime < HOLD_MS) return;
        if (sink.hold(mX, mY, now)) mState = HELD;
    }

    private void down(float x, float y, long time, @NonNull Sink sink) {
        mState = ONE;
        mDownTime = time;
        mStartX = mLastX = x;
        mStartY = mLastY = y;
        mTapAllowed = true;
        mDragging = false;
        if (mPlaced && time - mLastTapUp <= DOUBLE_TAP_MS) {
            sink.button(LEFT, true, time);
            mState = PRESSED;
        }
    }

    private void secondDown(float x0, float y0, float x1, float y1, long time, @NonNull Sink sink) {
        switch (mState) {
            case PRESSED:
                // A drag in progress gives way to a scroll; it can no longer be a tap.
                sink.button(LEFT, false, time);
                mTapAllowed = false;
                break;
            case MOVING:
                mTapAllowed = false;
                break;
            case ONE:
                break;
            default:
                return;
        }
        mState = TWO;
        mSecondTime = time;
        mStartX = mLastX = (x0 + x1) / 2f;
        mStartY = mLastY = (y0 + y1) / 2f;
    }

    private void move(int count, float x0, float y0, float x1, float y1, long time, @NonNull Sink sink) {
        switch (mState) {
            case ONE:
                if (!beyondSlop(x0 - mStartX, y0 - mStartY)) return;
                mState = MOVING;
                moveBy(x0 - mLastX, y0 - mLastY, time, sink);
                mLastX = x0;
                mLastY = y0;
                return;
            case PRESSED:
            case MOVING:
            case HELD:
                if (mState == PRESSED && !mDragging) {
                    // A second tap that wobbles stays a double click.
                    if (!beyondSlop(x0 - mStartX, y0 - mStartY)) return;
                    mDragging = true;
                }
                moveBy(x0 - mLastX, y0 - mLastY, time, sink);
                mLastX = x0;
                mLastY = y0;
                return;
            case TWO:
            case SCROLL: {
                if (count < 2) return;
                float mx = (x0 + x1) / 2f;
                float my = (y0 + y1) / 2f;
                if (mState == TWO) {
                    if (!beyondSlop(mx - mStartX, my - mStartY)) return;
                    mState = SCROLL;
                }
                float dx = mLastX - mx;
                float dy = mLastY - my;
                if (dx != 0f || dy != 0f) sink.scroll(dx, dy, time);
                mLastX = mx;
                mLastY = my;
                return;
            }
            default:
                break;
        }
    }

    /**
     * A finger of two lifts: a scroll stops; a quick tap right-clicks, or middle-clicks when the
     * first finger had rested before the second tapped. The gesture is spent either way.
     */
    private void twoEnd(long time, @NonNull Sink sink) {
        if (mState == SCROLL) {
            sink.scroll(0f, 0f, time);
        } else if (mTapAllowed && time - mSecondTime <= TAP_MS) {
            int button = mSecondTime - mDownTime > TAP_MS ? MIDDLE : RIGHT;
            sink.button(button, true, time);
            sink.button(button, false, time);
        }
        mState = SPENT;
    }

    private void up(long time, @NonNull Sink sink) {
        switch (mState) {
            case ONE:
                if (time - mDownTime <= TAP_MS) {
                    sink.button(LEFT, true, time);
                    sink.button(LEFT, false, time);
                    mLastTapUp = time;
                }
                break;
            case PRESSED:
                sink.button(LEFT, false, time);
                // The second tap of a double click does not start a third.
                mLastTapUp = NEVER;
                break;
            case HELD:
                sink.holdEnded(true, time);
                break;
            case TWO:
            case SCROLL:
                twoEnd(time, sink);
                break;
            default:
                break;
        }
        mState = IDLE;
    }

    private void cancel(long time, @NonNull Sink sink) {
        if (mState == PRESSED) sink.button(LEFT, false, time);
        else if (mState == SCROLL) sink.scroll(0f, 0f, time);
        else if (mState == HELD) sink.holdEnded(false, time);
        mState = IDLE;
    }

    /** Moves the cursor by a finger's movement, scaled up the faster it went. */
    private void moveBy(float dx, float dy, long time, @NonNull Sink sink) {
        if (!mPlaced) return;
        float gain = gain((float) Math.hypot(dx, dy), mAccelPx);
        float nx = clampX(mX + dx * gain);
        float ny = clampY(mY + dy * gain);
        if (nx == mX && ny == mY) return;
        mX = nx;
        mY = ny;
        sink.moved(mX, mY, time);
    }

    /** The acceleration: 1 for a slow finger, rising to 1 + {@link #MAX_EXTRA_GAIN} (LinuxTouchPointer's). */
    static float gain(float distancePx, float accelPx) {
        return 1f + Math.min(distancePx / accelPx, MAX_EXTRA_GAIN);
    }

    private boolean beyondSlop(float dx, float dy) {
        return dx * dx + dy * dy > mSlop * mSlop;
    }

    private float clampX(float v) {
        return Math.max(mLeft, Math.min(Math.max(mLeft, mRight - 1f), v));
    }

    private float clampY(float v) {
        return Math.max(mTop, Math.min(Math.max(mTop, mBottom - 1f), v));
    }
}
