package com.termux.app.tiling;

import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.haptics.Haptics;

/**
 * One finger moving the screen ({@link ScreenDrag}) from a view that keeps its touch: the Dock, its
 * top row, a pane's title bar. The view feeds it the stream from the press, and hands the finger over
 * ({@link #claim}) once it knows the swipe moves the screen. It reads the finger on the screen, since
 * the view may move with it, ticks where letting go starts or stops landing, and never lands a
 * finger a second one joined.
 */
public final class ScreenDragFinger {

    @NonNull private final View mView;
    @Nullable private VelocityTracker mVelocity;
    @Nullable private ScreenDrag mScreen;
    private float mDownRawX;
    private float mDownRawY;
    private boolean mSideways;
    private boolean mLands;
    /** A second finger has been down in this touch: which finger is which is no longer sure. */
    private boolean mJoined;
    @NonNull private final int[] mAt = new int[2];

    public ScreenDragFinger(@NonNull View view) {
        mView = view;
    }

    /** A finger landed: a drag still in hand (its lift was lost) goes back. */
    public void down(@NonNull MotionEvent event) {
        cancel();
        mJoined = false;
        mDownRawX = event.getRawX();
        mDownRawY = event.getRawY();
        if (mVelocity == null) mVelocity = VelocityTracker.obtain();
        mVelocity.clear();
        track(event);
    }

    /** Feeds the speed while nothing is decided yet, so a flick is read from its start. */
    public void track(@NonNull MotionEvent event) {
        if (event.getPointerCount() > 1) mJoined = true;
        if (mVelocity == null) return;
        float dx = event.getRawX() - event.getX();
        float dy = event.getRawY() - event.getY();
        event.offsetLocation(dx, dy);
        mVelocity.addMovement(event);
        event.offsetLocation(-dx, -dy);
    }

    /** The swipe moves {@code screen}, {@code sideways} or up and down, from this move on; false when it does not move now. */
    public boolean claim(@Nullable ScreenDrag screen, boolean sideways, @NonNull MotionEvent event) {
        if (screen == null || mVelocity == null || mJoined) return false;
        mSideways = sideways;
        float travel = travel(event);
        if (!screen.begin(sideways, ScreenDragPolicy.heading(travel))) return false;
        mScreen = screen;
        mLands = false;
        follow(travel);
        return true;
    }

    public boolean dragging() {
        return mScreen != null;
    }

    /** Whether the drag in hand goes sideways. */
    public boolean sideways() {
        return mSideways;
    }

    /** The rest of a claimed finger's stream, to its lift; the step it landed, 0 for none yet or back. */
    public int onTouch(@NonNull MotionEvent event) {
        ScreenDrag screen = mScreen;
        if (screen == null) return 0;
        track(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                follow(travel(event));
                return 0;
            case MotionEvent.ACTION_UP: {
                mScreen = null;
                float velocity = 0f;
                if (mVelocity != null) {
                    mVelocity.computeCurrentVelocity(1000);
                    velocity = mSideways ? mVelocity.getXVelocity() : mVelocity.getYVelocity();
                }
                float travel = travel(event);
                int step = screen.end(travel, velocity, commit(screen, travel));
                // A flick lands short of where the tick stands: it ticks as it lands.
                if (step != 0 && !mLands) tick();
                return step;
            }
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                cancel();
                return 0;
            default:
                return 0;
        }
    }

    /** The screen goes back, and the finger moves it no more. */
    public void cancel() {
        ScreenDrag screen = mScreen;
        mScreen = null;
        if (screen != null) screen.cancel();
    }

    /** The view left the window: nothing is held on to. */
    public void release() {
        cancel();
        if (mVelocity != null) mVelocity.recycle();
        mVelocity = null;
    }

    private float travel(@NonNull MotionEvent event) {
        return mSideways ? event.getRawX() - mDownRawX : event.getRawY() - mDownRawY;
    }

    private void follow(float travel) {
        ScreenDrag screen = mScreen;
        if (screen == null) return;
        float commit = commit(screen, travel);
        screen.follow(travel, commit);
        boolean lands = ScreenDragPolicy.lands(travel, commit) && screen.canStep(ScreenDragPolicy.heading(travel));
        if (lands == mLands) return;
        mLands = lands;
        tick();
    }

    private float commit(@NonNull ScreenDrag screen, float travel) {
        View root = mView.getRootView();
        root.getLocationOnScreen(mAt);
        float from = mSideways ? mDownRawX - mAt[0] : mDownRawY - mAt[1];
        float size = mSideways ? root.getWidth() : root.getHeight();
        return ScreenDragPolicy.commitPx(screen.commitPx(), travel < 0f ? from : size - from,
            mView.getResources().getDisplayMetrics().density);
    }

    private void tick() {
        Haptics.tick(mView, HapticFeedbackConstants.CLOCK_TICK);
    }
}
