package com.termux.app.place;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.MotionLog;
import com.termux.app.page.PageKind;
import com.termux.app.terminal.GeometryScheduler;

/**
 * The docked keyboard sliding up or down on a page that stands still, under the finger or by its
 * own move. The keyboard is laid out whole and drawn lower, the content keeps the room it had when
 * the slide began and the terminals' size waits, so the whole slide costs one layout at each end.
 * {@link #release} lets all of it go in one step.
 */
public final class KeyboardTravel {

    /** What a travel moves. */
    public interface Views {
        /** The keyboard drawn {@code px} below its layout. */
        void translate(float px);

        /** The window in front drawn only down to {@code px} above its bottom. */
        void cover(int px);

        /** The keyboard brought up below the screen for {@code place}, quietly. */
        void bringUp(@NonNull PageKind place);

        /** The travel is over: the page in front is drawn at its rest. */
        void endSides();
    }

    /** What {@link #release} leaves to do. */
    public static final class Released {
        /** Whether the content was held: one geometry pass gives it its room now. */
        public final boolean held;
        /** Whether the keyboard was brought up for the travel. */
        public final boolean broughtUp;
        /** Whether the content already has the room it gets, under a paused grid. */
        public final boolean roomGiven;
        /** The grid's paused resize, to be ended after the layout; null for none. */
        @Nullable public final GeometryScheduler.Transition gridHold;

        private Released(boolean held, boolean broughtUp, boolean roomGiven,
                         @Nullable GeometryScheduler.Transition gridHold) {
            this.held = held;
            this.broughtUp = broughtUp;
            this.roomGiven = roomGiven;
            this.gridHold = gridHold;
        }
    }

    @NonNull private final Views mViews;
    private boolean mHolds;
    private int mReservationPx;
    private int mOverlapPx;
    private boolean mRoomGiven;
    @Nullable private PageKind mBroughtUpFor;
    @Nullable private GeometryScheduler.Transition mGridHold;
    private int mCoverPx;

    public KeyboardTravel(@NonNull Views views) {
        mViews = views;
    }

    /** From here to the release, the content keeps the {@code reservationPx} it was given. */
    public void hold(int reservationPx) {
        if (mHolds) return;
        if (MotionLog.enabled) MotionLog.log("hold", "reservationPx=" + reservationPx);
        mHolds = true;
        mReservationPx = reservationPx;
    }

    /** Whether the content is held. */
    public boolean holds() {
        return mHolds;
    }

    /** The room the held content is kept at. */
    public int reservationPx() {
        return mReservationPx;
    }

    /** How far the held content reaches under the keyboard as laid out ({@link #overlapPx}). */
    public void setOverlapPx(int px) {
        if (mHolds) mOverlapPx = px;
    }

    /** Brings the keyboard up below the screen for {@code place}, under the hold. */
    public void bringUp(@NonNull PageKind place, int reservationPx) {
        hold(reservationPx);
        mBroughtUpFor = place;
        mViews.bringUp(place);
    }

    /** The place the keyboard was brought up for; null while it was not. */
    @Nullable
    public PageKind broughtUpFor() {
        return mBroughtUpFor;
    }

    /**
     * The held content given {@code roomPx} more, which the keyboard on its way down leaves it.
     * Whether the grid's resize still has to be paused ({@link #setGridHold}).
     */
    public boolean giveRoom(int roomPx, int reservationPx) {
        hold(reservationPx);
        mRoomGiven = true;
        mReservationPx = Math.max(0, mReservationPx - roomPx);
        return mGridHold == null;
    }

    public void setGridHold(@Nullable GeometryScheduler.Transition hold) {
        mGridHold = hold;
    }

    /** One frame: the keyboard {@code downPx} below its layout, and the window in front cut to it. */
    public void frame(float downPx) {
        mViews.translate(downPx);
        if (!mHolds) return;
        mCoverPx = coverPx(mOverlapPx, downPx);
        mViews.cover(mCoverPx);
    }

    /** Everything the travel held lets go. */
    @NonNull
    public Released release() {
        if (MotionLog.enabled) MotionLog.log("hold-released", "held=" + mHolds);
        Released released = new Released(mHolds, mBroughtUpFor != null, mRoomGiven, mGridHold);
        boolean covered = mHolds || mCoverPx != 0;
        mHolds = false;
        mReservationPx = 0;
        mOverlapPx = 0;
        mRoomGiven = false;
        mBroughtUpFor = null;
        mGridHold = null;
        mCoverPx = 0;
        mViews.translate(0f);
        mViews.endSides();
        if (covered) mViews.cover(0);
        return released;
    }

    /**
     * How far the content reaches past the keyboard's top while it is held: exactly what keeps the
     * room it had ({@code reservationPx}) whatever the keyboard's container grew to.
     */
    public static int overlapPx(int containerHeightPx, int bottomMarginPx, int reservationPx) {
        return Math.max(0, Math.max(0, containerHeightPx) + Math.max(0, bottomMarginPx)
            - Math.max(0, reservationPx));
    }

    /**
     * How far the keyboard's live top stands up into the content's room: a pane on that room's
     * bottom edge ends there instead of being drawn under it. 0 once the keyboard is clear of it.
     */
    static int coverPx(int overlapPx, float downPx) {
        float down = Float.isNaN(downPx) ? 0f : Math.max(0f, downPx);
        return Math.max(0, Math.round(Math.max(0, overlapPx) - down));
    }
}
