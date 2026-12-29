package com.termux.app.controlbar;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.HandleLongPress;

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
    /** Whether the touch was taken over from the keys ({@link #take}). */
    private boolean mTaken;
    /** Whether the touch began where a swipe is Android's: only a tap counts. */
    private boolean mTapOnly;
    @Nullable private VelocityTracker mVelocity;
    /** The finger that went down on the handle; only it moves the keyboard. */
    private int mPointerId = MotionEvent.INVALID_POINTER_ID;
    /** The other strip owner's handle, lit with this one ({@link #pressTogether}); null for none. */
    @Nullable private KeyboardHandleDrawable mTogether;
    /** The long press (handle only, not the peek card), its timer and the view the touch is on. */
    @NonNull private final HandleLongPress mLongPress = new HandleLongPress();
    @Nullable private View mView;
    private final long mLongPressMs;
    /** One instance, so the timer can be removed. */
    @NonNull private final Runnable mLongPressDue = this::longPressDue;
    @NonNull private final Handler mHandler = new Handler(Looper.getMainLooper());

    public KeyboardHandleTouch(@NonNull Context context, @NonNull KeyboardHandle.Listener listener,
                               @NonNull KeyboardHandleDrawable handle, boolean peek) {
        mListener = listener;
        mHandle = handle;
        mPeek = peek;
        mDensity = context.getResources().getDisplayMetrics().density;
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mLongPressMs = ViewConfiguration.getLongPressTimeout();
    }

    /** The platform's long-press time elapsed on the handle: its popup, unless the finger moved or let go. */
    private void longPressDue() {
        View view = mView;
        // A grip detached or rebuilt under the finger has no window for a popup.
        if (view == null || !view.isAttachedToWindow() || !mTracking || !mLongPress.fire()) return;
        mListener.onLongPress(view);
    }

    /** Nothing is due any more: the timer goes, the press stays fired if it fired. */
    private void cancelLongPress() {
        mLongPress.cancel();
        mHandler.removeCallbacks(mLongPressDue);
    }

    /** Whether a touch is under way. */
    public boolean tracking() {
        return mTracking;
    }

    /** The touch about to go down is a tap or nothing ({@code tapOnly}): it began where a swipe is Android's. */
    void setTapOnly(boolean tapOnly) {
        mTapOnly = tapOnly;
    }

    /**
     * Takes over a touch under way, at {@code ev}: a swipe down over the keys that went on past them.
     * The keyboard follows the finger from here, and goes away when it is let go unless the finger
     * went back up. The rest of the touch comes to {@link #onTouchEvent}.
     */
    void take(@NonNull View view, @NonNull MotionEvent ev) {
        begin(view, ev);
        mTaken = true;
        mDragAsked = true;
        mDragging = mListener.onDragBegin(false) > 0;
    }

    /** The finger that starts a touch, and everything the last one left behind. */
    private void begin(@NonNull View view, @NonNull MotionEvent ev) {
        mPointerId = ev.getPointerId(0);
        mDownX = rawX(ev, 0);
        mDownY = rawY(ev, 0);
        mTracking = true;
        mTaken = false;
        mDragAsked = false;
        mDragging = false;
        mAside = false;
        if (mVelocity == null) mVelocity = VelocityTracker.obtain();
        else mVelocity.clear();
        addScreenMovement(mVelocity, ev);
        setPressed(true);
        cancelLongPress();
        mLongPress.reset();
        mView = view;
    }

    /**
     * Takes a touch event on {@code view}; a touch is taken from its down, which the caller hands
     * over only when it starts on the handle.
     */
    public boolean onTouchEvent(@NonNull View view, @NonNull MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                begin(view, ev);
                if (view.getParent() != null) view.getParent().requestDisallowInterceptTouchEvent(true);
                if (!mPeek) {
                    mLongPress.arm();
                    mHandler.postDelayed(mLongPressDue, mLongPressMs);
                }
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (!mTracking) return false;
                if (mVelocity != null) addScreenMovement(mVelocity, ev);
                // Only the finger that went down on the handle moves the keyboard.
                int index = ev.findPointerIndex(mPointerId);
                if (index < 0) return true;
                // A press that opened the popup is no drag: the finger is the popup's now.
                if (mLongPress.fired()) return true;
                float dy = rawY(ev, index) - mDownY;
                mLongPress.moved(rawX(ev, index) - mDownX, dy, mTouchSlop);
                if (Math.abs(rawX(ev, index) - mDownX) > mTouchSlop) mAside = true;
                if (mTapOnly && Math.abs(dy) > mTouchSlop) mAside = true;
                if (mTapOnly && mAside) setPressed(false);
                if (!mDragAsked && !mAside && Math.abs(dy) > mTouchSlop) {
                    mDragAsked = true;
                    mDragging = mListener.onDragBegin(dy < 0f) > 0;
                }
                if (mDragging) mListener.onDrag(dy);
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP: {
                if (!mTracking) return false;
                if (ev.getPointerId(ev.getActionIndex()) != mPointerId) return true;
                // The finger that went down on the handle let go with another still down: the
                // gesture ends as a cancel does (a drag settles from where it was let go, without
                // a fling; no tap, no swipe), and the other finger never takes it over.
                int index = ev.getActionIndex();
                float dy = rawY(ev, index) - mDownY;
                if (mTaken) {
                    letGo();
                    // A swipe from the keys had already come its whole way.
                    releaseTaken(dy, 0f);
                } else end(dy);
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (!mTracking) return false;
                int index = ev.findPointerIndex(mPointerId);
                if (index < 0) {
                    end(0f);
                    return true;
                }
                letGo();
                // The popup took this press: neither a tap nor a swipe.
                if (mLongPress.fired()) return true;
                float dy = rawY(ev, index) - mDownY;
                float vy = 0f;
                if (mVelocity != null) {
                    addScreenMovement(mVelocity, ev);
                    mVelocity.computeCurrentVelocity(1000);
                    vy = mVelocity.getYVelocity(ev.getPointerId(index));
                }
                if (mTaken) {
                    releaseTaken(dy, vy);
                    return true;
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
                boolean aside = !mDragAsked && (mAside || Math.abs(rawX(ev, index) - mDownX) > mTouchSlop
                    || mTapOnly && moved);
                KeyboardHandle.Swipe swipe = aside ? KeyboardHandle.Swipe.NONE : moved ? KeyboardHandle.release(dy, vy, mDensity)
                    : KeyboardHandle.tap(mPeek);
                if (swipe != KeyboardHandle.Swipe.NONE) {
                    if (!moved) view.playSoundEffect(android.view.SoundEffectConstants.CLICK);
                    mListener.onSwiped(swipe);
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                if (!mTracking) return false;
                int index = ev.findPointerIndex(mPointerId);
                // A drag taken away settles from where the finger left it.
                end(rawY(ev, index < 0 ? 0 : index) - mDownY);
                return true;
            }
            default:
                return mTracking;
        }
    }

    /** The finger is no longer the handle's; what its drag comes to is the caller's. */
    private void letGo() {
        mTracking = false;
        mPointerId = MotionEvent.INVALID_POINTER_ID;
        setPressed(false);
        cancelLongPress();
    }

    /** The release of a touch taken from the keys ({@link #take}), {@code dy} px on from there. */
    private void releaseTaken(float dy, float vy) {
        boolean away = KeyboardHandle.putsAway(dy, vy, mDensity);
        if (mDragging) {
            mDragging = false;
            // Away as if flicked: the way over the keys is not in what the drag has moved.
            mListener.onDragEnd(dy, away ? Math.max(vy, KeyboardHandle.FLING_DP_PER_SEC * mDensity) : vy);
        } else if (away) mListener.onSwipedOverKeys();
    }

    /** The gesture ends without a tap or a swipe: a drag settles {@code dyPx} from the down, no fling. */
    private void end(float dyPx) {
        letGo();
        if (mDragging) {
            mDragging = false;
            mListener.onDragEnd(dyPx, 0f);
        }
    }

    /**
     * Lights {@code other} with this handle's press: the strip's other owner, which takes the
     * strip over in the middle of a drag (the card handing it to the keyboard's own handle).
     */
    public void pressTogether(@Nullable KeyboardHandleDrawable other) {
        mTogether = other;
    }

    private void setPressed(boolean pressed) {
        mHandle.setPressed(pressed);
        KeyboardHandleDrawable together = mTogether;
        if (together != null) together.setPressed(pressed);
    }

    /**
     * Pointer {@code index}'s place on the screen: its own coordinates plus the event's offset,
     * which every pointer shares ({@link MotionEvent#getRawX(int)} needs API 29).
     */
    private static float rawX(@NonNull MotionEvent ev, int index) {
        return ev.getX(index) + (ev.getRawX() - ev.getX());
    }

    private static float rawY(@NonNull MotionEvent ev, int index) {
        return ev.getY(index) + (ev.getRawY() - ev.getY());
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

    /** Lets the velocity tracker go: the view left the pane. */
    public void release() {
        cancelLongPress();
        if (mVelocity != null) {
            mVelocity.recycle();
            mVelocity = null;
        }
        // The press is the tracking touch's: a touch at rest leaves the glow a paired one lit.
        if (mTracking) setPressed(false);
        mTracking = false;
        mDragging = false;
        mPointerId = MotionEvent.INVALID_POINTER_ID;
    }
}
