package com.termux.app.controlbar;

import android.view.MotionEvent;

/**
 * Whether the touch stream in progress is the raised bar's whole: decided once on the down, held
 * until the lift or cancel, so every claim of the window behind it (edge swipes, long-presses)
 * stays out of that stream.
 */
final class RaisedBarStream {

    private boolean mClaimed;

    /**
     * @param action the event's masked action
     * @param downOnRaisedBar on a down, whether it lands on the raised bar (ignored otherwise)
     * @return whether this event belongs to the raised bar's stream
     */
    boolean claims(int action, boolean downOnRaisedBar) {
        if (action == MotionEvent.ACTION_DOWN) mClaimed = downOnRaisedBar;
        boolean claimed = mClaimed;
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) mClaimed = false;
        return claimed;
    }
}
