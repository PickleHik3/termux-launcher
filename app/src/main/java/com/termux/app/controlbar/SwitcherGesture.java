package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * The Switcher's one continuous gesture (Terl spec B), pure. The finger that opened the Switcher
 * keeps going: each {@link #STEP_DP} of vertical travel from where it opened picks the place above
 * or below; sideways picks a window in the picked place's row, but only once a vertical step has
 * been taken (or the opening swipe itself travelled a step past the slop), so the opening swipe's
 * drift never picks a window. A vertical step resets the window to that place's focused one.
 * Lifting goes to the pick; lifting over the bar cancels ({@link #cancels}).
 *
 * <p>The joystick drives the same picks through {@link #stepPlace} and {@link #stepWindow}, with no
 * unlock (the button is a deliberate start). Carry mode uses the same picks: the picked window is
 * the one the carried window lands after.
 */
public final class SwitcherGesture {

    /** One step of finger travel, in dp, vertical and sideways alike. */
    public static final float STEP_DP = 32f;

    private final float mStep;
    /** Each place's window count, top to bottom (Home first when there is Home). */
    @NonNull private final int[] mWindows;
    /** Each place's focused window index in its row; -1 for none. */
    @NonNull private final int[] mFocused;
    private final int mStart;

    private float mOriginY;
    private float mSideOriginX;
    private boolean mUnlocked;
    private int mPlace;
    private int mWindow;
    /** The vertical steps counted from the origin at the last move. */
    private int mSteps;
    private boolean mMoved;

    /**
     * A gesture over places whose rows hold {@code windows[i]} windows with {@code focused[i]} the
     * focused one's index, opened on place {@code start}; {@code stepPx} is {@link #STEP_DP} in px.
     */
    public SwitcherGesture(float stepPx, @NonNull int[] windows, @NonNull int[] focused, int start) {
        mStep = Math.max(1f, stepPx);
        mWindows = windows.clone();
        mFocused = focused.clone();
        mStart = clamp(start, 0, Math.max(0, windows.length - 1));
        mPlace = mStart;
        mWindow = focusedOf(mStart);
    }

    /** The Switcher opened with the finger at ({@code x}, {@code y}); {@code unlocked} lets sideways pick at once. */
    public void begin(float x, float y, boolean unlocked) {
        mOriginY = y;
        mSideOriginX = x;
        mUnlocked = unlocked;
        mSteps = 0;
        mPlace = mStart;
        mWindow = focusedOf(mStart);
        mMoved = false;
    }

    /** The finger is at ({@code x}, {@code y}); true when the pick changed (one tick). */
    public boolean move(float x, float y) {
        if (mWindows.length == 0) return false;
        int steps = (int) ((mOriginY - y) / mStep);
        if (steps != mSteps) {
            mSteps = steps;
            // Any vertical step unlocks sideways and counts sideways afresh from here.
            mUnlocked = true;
            mSideOriginX = x;
            int place = clamp(mStart - steps, 0, mWindows.length - 1);
            if (place == mPlace) return false;
            mPlace = place;
            mWindow = focusedOf(place);
            mMoved = true;
            return true;
        }
        if (!mUnlocked) return false;
        int count = mWindows[mPlace];
        if (count <= 0) return false;
        int side = (int) ((x - mSideOriginX) / mStep);
        int window = clamp(Math.max(0, focusedOf(mPlace)) + side, 0, count - 1);
        if (window == mWindow) return false;
        mWindow = window;
        mMoved = true;
        return true;
    }

    /** The joystick's up ({@code -1}) or down ({@code +1}): true when the pick changed. */
    public boolean stepPlace(int delta) {
        if (mWindows.length == 0) return false;
        int place = ThumbSteps.place(mPlace, mWindows.length, delta);
        if (place == mPlace) return false;
        mPlace = place;
        mWindow = focusedOf(place);
        mMoved = true;
        return true;
    }

    /** The joystick's left ({@code -1}) or right ({@code +1}): true when the pick changed. */
    public boolean stepWindow(int delta) {
        if (mWindows.length == 0 || mWindows[mPlace] <= 0) return false;
        int window = ThumbSteps.window(mWindow, mWindows[mPlace], delta);
        if (window == mWindow) return false;
        mWindow = window;
        mMoved = true;
        return true;
    }

    /**
     * The joystick's step along the sideways axis when the places lie on it (Workspaces beside
     * Home): the next window in the place, and past its end the next place ({@code delta} -1 or 1).
     * True when the pick changed.
     */
    public boolean stepAlong(int delta) {
        return stepWindow(delta) || stepPlace(delta);
    }

    /** The picked place's index, top to bottom. */
    public int place() {
        return mPlace;
    }

    /** The picked window's index in the picked place's row; -1 for none. */
    public int window() {
        return mWindow;
    }

    /** Whether sideways movement picks windows yet. */
    public boolean unlocked() {
        return mUnlocked;
    }

    /** Whether any step changed the pick: lifting without one goes nowhere. */
    public boolean moved() {
        return mMoved;
    }

    /**
     * Whether an opening swipe that has travelled {@code travelPx} up from the press unlocks sideways
     * at once: it went a whole step past the slop.
     */
    public static boolean opensUnlocked(float travelPx, float slopPx, float stepPx) {
        return travelPx >= slopPx + stepPx;
    }

    /** Whether lifting at {@code rawY} cancels: the finger slid back down onto the bar (its top {@code barTop}). */
    public static boolean cancels(float rawY, float barTop) {
        return rawY >= barTop;
    }

    private int focusedOf(int place) {
        if (place < 0 || place >= mWindows.length || mWindows[place] <= 0) return -1;
        return clamp(mFocused[place], 0, mWindows[place] - 1);
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : Math.min(v, hi);
    }
}
