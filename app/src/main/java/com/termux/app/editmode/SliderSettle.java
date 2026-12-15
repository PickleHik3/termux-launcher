package com.termux.app.editmode;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The one owner of "a drag's costly effect waits for a pause". A slider whose tick costs a bake, a
 * layout pass, a terminal resize or a fan-out over every surface hands each tick here; the row's
 * own thumb and words follow the finger at once, and {@link SliderSettlePolicy} says when the
 * effect runs. One drag is pending at a time: a tick from another row, or a new drag, settles the
 * first one before it begins.
 *
 * <p>Main thread only. Nothing is pending after {@link #flush} or {@link #cancel}, so nothing runs
 * late into a closed card or a finished activity.
 */
public final class SliderSettle {

    /** The time and the timer, so the settle runs under a fake clock in tests. */
    public interface Timer {
        long now();

        void postDelayed(@NonNull Runnable task, long delayMs);

        void remove(@NonNull Runnable task);
    }

    /** What a settled value does: the costly write. Answers whether it wrote anything. */
    public interface Sink {
        boolean apply(@NonNull Object owner, int value);
    }

    /**
     * Whether the drag applies on every tick (live) or waits for the pause: the phone decides by
     * what applies cost ({@link SliderPacing}). Without one, a drag always waits.
     */
    public interface Pacing {
        /** A drag of {@code owner} starts (the previous one, if any, has ended). */
        void begin(@NonNull Object owner);

        /** Whether the drag in progress waits for pauses; it may turn true mid-drag, never back. */
        boolean settled();

        /** An apply wrote (one that wrote nothing is not reported): time it. */
        void applied();

        /** The drag ended (the lift, a card left): the last apply may still be read. */
        void end();

        /** The drag was dropped: nothing more is read. */
        void drop();
    }

    private final Timer mTimer;
    private final Sink mSink;
    @Nullable private final Pacing mPacing;
    private final SliderSettlePolicy mPolicy = new SliderSettlePolicy();
    @Nullable private Object mOwner;
    private boolean mPosted;

    private final Runnable mFire = new Runnable() {
        @Override public void run() {
            mPosted = false;
            int value = mPolicy.poll(mTimer.now());
            if (value != SliderSettlePolicy.NONE) {
                apply(value);
            } else if (mPolicy.hasPending()) {
                post();
            }
        }
    };

    public SliderSettle(@NonNull Timer timer, @NonNull Sink sink) {
        this(timer, sink, null);
    }

    public SliderSettle(@NonNull Timer timer, @NonNull Sink sink, @Nullable Pacing pacing) {
        mTimer = timer;
        mSink = sink;
        mPacing = pacing;
    }

    /** A drag of {@code owner} starts; whatever another drag left pending is applied first. */
    public void begin(@NonNull Object owner) {
        flush();
        if (mPacing != null) mPacing.drop();
        mOwner = owner;
        mPolicy.begin();
        if (mPacing != null) mPacing.begin(owner);
    }

    /** A tick of {@code owner}'s drag holds {@code value}. */
    public void tick(@NonNull Object owner, int value) {
        if (mOwner != owner) begin(owner);
        mPolicy.tick(mTimer.now(), value);
        if (mPacing != null && !mPacing.settled()) {
            // Live: this phone keeps up, so the tick applies as it comes (an equal one is skipped).
            unpost();
            int now = mPolicy.flush();
            if (now != SliderSettlePolicy.NONE) apply(now);
            return;
        }
        post();
    }

    /** The value {@code owner} waits to apply, or {@link SliderSettlePolicy#NONE}. */
    public int pendingValue(@NonNull Object owner) {
        return mOwner == owner ? mPolicy.pendingValue() : SliderSettlePolicy.NONE;
    }

    /** Applies what is pending now (the finger lifted, a step, a card left, Undo, Done). */
    public void flush() {
        unpost();
        int value = mPolicy.flush();
        if (value != SliderSettlePolicy.NONE) apply(value);
    }

    /** The drag is over: applies what is pending and stops timing it. */
    public void finish() {
        flush();
        if (mPacing != null) mPacing.end();
    }

    /**
     * Applies what is pending and starts the drag's memory afresh: Undo and Revert change the store
     * under a drag still in progress, so what it applied before no longer says what the store holds.
     */
    public void restart() {
        flush();
        mPolicy.begin();
    }

    /** Forgets what is pending, applying nothing. */
    public void cancel() {
        unpost();
        mPolicy.cancel();
        mOwner = null;
        if (mPacing != null) mPacing.drop();
    }

    private void apply(int value) {
        Object owner = mOwner;
        if (owner == null) return;
        if (mSink.apply(owner, value) && mPacing != null) mPacing.applied();
    }

    private void post() {
        long wait = Math.max(0, mPolicy.dueAt() - mTimer.now());
        if (mPosted) return;
        mPosted = true;
        mTimer.postDelayed(mFire, wait);
    }

    private void unpost() {
        if (!mPosted) return;
        mPosted = false;
        mTimer.remove(mFire);
    }

    /** The timer of a view's own handler: the main thread's clock. */
    @NonNull
    public static Timer mainTimer(@NonNull android.os.Handler handler) {
        return new Timer() {
            @Override public long now() {
                return android.os.SystemClock.uptimeMillis();
            }

            @Override public void postDelayed(@NonNull Runnable task, long delayMs) {
                handler.postDelayed(task, delayMs);
            }

            @Override public void remove(@NonNull Runnable task) {
                handler.removeCallbacks(task);
            }
        };
    }
}
