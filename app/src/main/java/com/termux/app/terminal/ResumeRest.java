package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.Rest;

/**
 * Whether the launcher came back to the rest it left. The stop records the front page's rest and
 * the room its panes were laid out in; once the layout it returns to has come, the same rest in the
 * same room is {@link Decision#KEEP}. The verdict is logged with the return; it no longer decides
 * the panes' sizes (a pane hears a size only when its grid changed). Pure.
 */
public final class ResumeRest {

    /** Whether the return found the rest and room it left. */
    public enum Decision { KEEP, RESIZE }

    private boolean mRecorded;
    @Nullable private Rest mRest;
    private long mRoomKey;

    /** The stop: the front page's rest (null when the front is not a contract page) and the room. */
    public void record(@Nullable Rest rest, long roomKey) {
        mRecorded = true;
        mRest = rest;
        mRoomKey = roomKey;
    }

    /**
     * The stop: {@code rememberPlaceState} writes what the page's rest reads (its keyboard
     * memory), so the rest is read after it: a flip made at rest is the rest the return compares.
     * The room key is the geometry as the stop found it, read by the caller.
     */
    public void recordStop(@NonNull Runnable rememberPlaceState,
                           @NonNull java.util.function.Supplier<Rest> rest, long roomKey) {
        rememberPlaceState.run();
        record(rest.get(), roomKey);
    }

    /** Forget the record (the window goes, or the return was decided). */
    public void clear() {
        mRecorded = false;
        mRest = null;
    }

    /** Compare the layout it came back to with the recorded one. */
    @NonNull
    public Decision decide(@Nullable Rest rest, long roomKey) {
        if (!mRecorded) return Decision.RESIZE;
        boolean sameRest = mRest == null ? rest == null : mRest.equals(rest);
        return sameRest && roomKey == mRoomKey ? Decision.KEEP : Decision.RESIZE;
    }

    /** Why {@link #decide} answered as it did, for the log. */
    @NonNull
    public String reason(@Nullable Rest rest, long roomKey) {
        if (!mRecorded) return "nothing recorded";
        boolean sameRest = mRest == null ? rest == null : mRest.equals(rest);
        if (!sameRest) return "rest " + mRest + " -> " + rest;
        if (roomKey != mRoomKey) return "room";
        return "same rest and room";
    }
}
