package com.termux.app;

import androidx.annotation.NonNull;

final class ControlBarReadingHost implements com.termux.app.controlbar.ReadingSlot.Host {
    @NonNull private final TermuxActivity mActivity;

    ControlBarReadingHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    /** The slot stands always: the readings placed in the Dock or the top row are the ones that run. */
    @Override public boolean shown() {
        return true;
    }

    @Override public boolean fahrenheit() {
        return mActivity.mPreferences != null && mActivity.mPreferences.isStatusWidgetWeatherFahrenheit();
    }

    @Override public void samplerWanted(boolean wanted, boolean hardware, boolean card,
                                        boolean processes) {
        mActivity.ensureStatsController().setSlotHardware(wanted && hardware);
        if (wanted) {
            // The one sampler, at the bar's cadence (the card's while it is open); never a second.
            // The process list is read only while the popover's More page is open.
            mActivity.ensureStatsController().start(mActivity.statsInterval(card
                ? TermuxActivity.STATS_CARD_INTERVAL_MS : TermuxActivity.STATS_BAR_INTERVAL_MS), processes, hardware);
            mActivity.syncStatsConsumer();
        } else if (mActivity.mStatsController != null) {
            mActivity.syncStatsConsumer();
            mActivity.mStatsController.stop();
        }
    }

    @Override public void weatherWanted() {
        mActivity.ensureWeatherController().refreshIfStale();
    }
}
