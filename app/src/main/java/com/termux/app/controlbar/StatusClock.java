package com.termux.app.controlbar;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;

/**
 * The clock item's time, for a bar that draws it: the time as the phone writes it, worked out
 * again only when the minute changes, and one wake-up at the next minute while the bar asks for
 * it. Nothing runs for a bar with no clock item, that is detached or not shown.
 */
final class StatusClock {
    private static final long MINUTE_MS = 60_000L;

    @NonNull private final View mView;
    @NonNull private final Runnable mTick = this::tick;
    private long mMinute = -1L;
    @NonNull private String mText = "";
    private boolean mRunning;

    StatusClock(@NonNull View view) {
        mView = view;
    }

    /** The time now, as written. */
    @NonNull
    String text() {
        long minute = System.currentTimeMillis() / MINUTE_MS;
        if (minute != mMinute) {
            mMinute = minute;
            Context context = mView.getContext();
            mText = android.text.format.DateFormat.getTimeFormat(context).format(new java.util.Date(minute * MINUTE_MS));
        }
        return mText;
    }

    /** {@code written} without its AM or PM, whichever side of the time the phone writes it on. */
    @NonNull
    static String figures(@NonNull String written) {
        int from = 0;
        int to = written.length();
        while (from < to && !Character.isDigit(written.charAt(from))) from++;
        while (to > from && !Character.isDigit(written.charAt(to - 1))) to--;
        return from == to ? written : written.substring(from, to);
    }

    /** Runs while {@code wanted}: the view is redrawn once at each minute. */
    void setRunning(boolean wanted) {
        if (wanted == mRunning) return;
        mRunning = wanted;
        mView.removeCallbacks(mTick);
        if (wanted) schedule();
    }

    private void schedule() {
        long untilNext = MINUTE_MS - (System.currentTimeMillis() % MINUTE_MS);
        mView.postDelayed(mTick, untilNext + 50L);
    }

    private void tick() {
        if (!mRunning) return;
        // A bar nobody can see is not drawn, so no draw would stop this: it stops itself, and the
        // next draw of the clock item starts it again.
        if (!mView.isShown() || mView.getWindowVisibility() != View.VISIBLE) {
            mRunning = false;
            return;
        }
        mView.invalidate();
        schedule();
    }
}
