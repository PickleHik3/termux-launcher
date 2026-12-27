package com.termux.app.controlbar;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;

import com.termux.app.statusbar.TopPaneFeed;
import com.termux.app.statusbar.TopPaneMediaState;

import java.util.function.BooleanSupplier;

/**
 * Whether a Now playing item that goes away while nothing plays stands now. Music starting brings it
 * at once; paused music keeps it a minute, so it can be started again; the player's app closing takes
 * it along, a moment later, since some close and open their player between two songs. It listens only
 * while a layout holds such an item, and until {@link #release}: the feed outlives the activity.
 */
final class PlayerPresence implements TopPaneFeed.Observer {

    static final long PAUSED_MS = 60_000L;
    static final long CLOSED_MS = 1_000L;

    @NonNull private final Handler mHandler = new Handler(Looper.getMainLooper());
    @NonNull private final Runnable mChanged;
    /** Whether it is in use (its card is open): it stays until {@link #recheck} after that. */
    @NonNull private final BooleanSupplier mInUse;
    @NonNull private final Runnable mLook = this::recheck;
    private boolean mWanted;
    private boolean mReleased;
    private boolean mHere;
    /** Whether something played when last looked, and when it stopped; the clock runs on while the phone sleeps. */
    private boolean mPlayed;
    private long mStoppedAt;
    /** When its app was first found closed; -1 while it is there. */
    private long mClosedAt = -1L;

    PlayerPresence(@NonNull Runnable changed, @NonNull BooleanSupplier inUse) {
        mChanged = changed;
        mInUse = inUse;
    }

    /** Whether a layout holds such an item; at once right in {@link #here}, which nobody is told of. */
    void setWanted(boolean wanted) {
        if (wanted == mWanted || (wanted && mReleased)) return;
        mWanted = wanted;
        if (wanted) {
            TopPaneFeed.addObserver(this);
            look();
        } else {
            TopPaneFeed.removeObserver(this);
            mHandler.removeCallbacks(mLook);
            mHere = false;
        }
    }

    /** Its bar is gone: it listens no more, whatever is still wanted of it. */
    void release() {
        mReleased = true;
        setWanted(false);
    }

    boolean here() {
        return mHere;
    }

    @Override
    public void onTopPaneFeedChanged() {
        recheck();
    }

    /** Looks again: the phone woke, or what kept it in use is over. */
    void recheck() {
        if (!mWanted) return;
        boolean was = mHere;
        look();
        if (was != mHere) mChanged.run();
    }

    private void look() {
        mHandler.removeCallbacks(mLook);
        TopPaneMediaState state = TopPaneFeed.getMedia();
        boolean plays = state != null && state.playing;
        long now = SystemClock.elapsedRealtime();
        if (mPlayed && !plays) mStoppedAt = now;
        mPlayed = plays;
        if (state != null) mClosedAt = -1L;
        else if (mClosedAt < 0L) mClosedAt = now;
        if (plays) mHere = true;
        if (plays || !mHere) return;
        long left = (state == null ? mClosedAt + CLOSED_MS : mStoppedAt + PAUSED_MS) - now;
        if (left > 0L) mHandler.postDelayed(mLook, left);
        else if (!mInUse.getAsBoolean()) mHere = false;
    }
}
