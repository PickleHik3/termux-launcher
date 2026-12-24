package com.termux.app.controlbar;

/**
 * Where the Workspaces reel stands: the position in stations (fractional while it travels), the
 * station the launcher has in front, and a drag in flight ({@link WorkspaceReelGeometry}'s rules).
 * Pure; nothing moves on its own, so the view asks {@link #settle} once per frame only while
 * {@link #moving} and draws nothing at rest.
 */
public final class WorkspaceReelMotion {

    private int mCount = 1;
    private float mPosition;
    private int mTarget;
    private boolean mDragging;
    private float mDragStart;

    /** The stations there are (Home and the Workspaces); at least one. */
    public int count() {
        return mCount;
    }

    /** Where the reel stands, in stations. */
    public float position() {
        return mPosition;
    }

    /** The station the reel settles to. */
    public int target() {
        return mTarget;
    }

    public boolean dragging() {
        return mDragging;
    }

    /** Whether the next frame moves anything: a drag is in flight or the reel has not settled. */
    public boolean moving() {
        return mDragging || mPosition != mTarget;
    }

    /** Sets the number of stations; the target and a standing position stay inside them. */
    public void setCount(int count) {
        mCount = Math.max(1, count);
        mTarget = Math.min(mTarget, mCount - 1);
        if (!mDragging) mPosition = Math.min(mPosition, mCount - 1);
    }

    /**
     * The launcher's place changed to {@code station}: the reel settles there, at once when
     * {@code jump}. A drag in flight keeps the finger's position and lands there on release.
     */
    public void front(int station, boolean jump) {
        mTarget = Math.max(0, Math.min(mCount - 1, station));
        if (jump && !mDragging) mPosition = mTarget;
    }

    /** The screen is under a finger elsewhere: the reel stands {@code stations} off the one in front with it. */
    public void lean(float stations) {
        mDragging = true;
        mPosition = Math.max(0f, Math.min(mCount - 1, mTarget + stations));
    }

    /** A finger went down on the reel: it stops where it is. */
    public void dragStart() {
        mDragging = true;
        mDragStart = mPosition;
    }

    /** The finger is {@code travelPx} design px along the axis from where it went down. */
    public void dragTo(float travelPx, int dir) {
        if (!mDragging) return;
        mPosition = WorkspaceReelGeometry.dragPosition(mDragStart, travelPx, mCount, dir);
    }

    /**
     * The finger came up after a drag: the station the reel snaps to. The place changes only now
     * ({@link #front} follows when the launcher agrees).
     */
    public int release() {
        mDragging = false;
        mTarget = WorkspaceReelGeometry.release(mPosition, mCount);
        return mTarget;
    }

    /** The drag ended without a choice: back to the station in front. */
    public void cancel(int front) {
        mDragging = false;
        mTarget = Math.max(0, Math.min(mCount - 1, front));
    }

    /** One frame of {@code dtMs}; true while the reel has more to travel. */
    public boolean settle(float dtMs) {
        if (mDragging) return true;
        mPosition = WorkspaceReelGeometry.settle(mPosition, mTarget, dtMs);
        return mPosition != mTarget;
    }

    /** Jumps to the target, with animations off. */
    public void snap() {
        mDragging = false;
        mPosition = mTarget;
    }
}
