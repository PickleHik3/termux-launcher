package com.termux.app.chrome.scene;

/**
 * Which touches wake a shader wallpaper (ADR 0066). Pure; main thread.
 *
 * <p>A wake rides on work the launcher is already doing, so the motion adds little cost:</p>
 * <ul>
 *   <li>on Home, every touch-down (the wallpaper is the page there);</li>
 *   <li>anywhere, a touch-down on the Dock;</li>
 *   <li>anywhere, a long press: a finger held still (within the touch slop) for the long-press
 *       timeout, which is when the launcher opens a menu or picks something up.</li>
 * </ul>
 * <p>Any other touch on a Workspace (typing, scrolling, tapping in a pane) leaves the scene at rest.
 * Page and stack slides, window switches, screen on and unlock wake it through their own paths.</p>
 */
public final class TouchWake {

    private final long mHoldMs;
    private final float mSlopPx;
    private boolean mDown;
    private boolean mHoldSpent;
    private float mDownX, mDownY;
    private long mDownAtMs;

    /**
     * @param holdMs the long-press timeout
     * @param slopPx how far the finger may drift and still be holding
     */
    public TouchWake(long holdMs, float slopPx) {
        mHoldMs = holdMs;
        mSlopPx = slopPx;
    }

    /** A finger went down; returns whether this down wakes the scene now. */
    public boolean down(float x, float y, long nowMs, boolean homeInFront, boolean overDock) {
        mDown = true;
        mDownX = x;
        mDownY = y;
        mDownAtMs = nowMs;
        boolean wakes = homeInFront || overDock;
        // A down that already woke the scene needs no hold to wake it again.
        mHoldSpent = wakes;
        return wakes;
    }

    /** The finger moved: past the slop it is no longer a long press. */
    public void move(float x, float y) {
        if (!mDown || mHoldSpent) return;
        float dx = x - mDownX, dy = y - mDownY;
        if (dx * dx + dy * dy > mSlopPx * mSlopPx) mHoldSpent = true;
    }

    /** The finger lifted, or the gesture was cancelled. */
    public void up() {
        mDown = false;
    }

    /**
     * The stream was cancelled at {@code nowMs}. The launcher's own long press (the surface card)
     * takes the stream with a cancel at the same timeout, before the scene's hold check runs: a
     * finger held still until then was a long press all the same. True when it wakes.
     */
    public boolean cancel(long nowMs) {
        boolean held = holdDue(nowMs);
        up();
        return held;
    }

    /** The time a held finger becomes a long press: when to ask {@link #holdDue}. */
    public long holdAtMs() {
        return mDownAtMs + mHoldMs;
    }

    /**
     * Whether the finger has been held still long enough to wake the scene. True once per touch;
     * false after it lifted or drifted.
     */
    public boolean holdDue(long nowMs) {
        if (!mDown || mHoldSpent || nowMs < mDownAtMs + mHoldMs) return false;
        mHoldSpent = true;
        return true;
    }
}
