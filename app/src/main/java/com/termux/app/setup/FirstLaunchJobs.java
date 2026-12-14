package com.termux.app.setup;

import android.content.Context;

import androidx.annotation.NonNull;

/** Starts what the First time setup card's picks ask for, once the flow has finished. */
final class FirstLaunchJobs {

    private FirstLaunchJobs() {}

    /** Writes the picks that are settings and starts the downloads and installs the rest need. */
    static void start(@NonNull Context context, @NonNull FlowPicks picks) {
        // Filled in by the First time setup card's owner.
    }
}
