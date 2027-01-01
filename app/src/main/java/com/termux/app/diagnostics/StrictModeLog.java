package com.termux.app.diagnostics;

import android.os.StrictMode;

import androidx.annotation.NonNull;

import com.termux.BuildConfig;

/**
 * Says in the log, under the tag {@code StrictMode}, when the main thread reads or writes storage
 * and when something that has to be closed is left open. It only logs: a finding is a lead to
 * measure, not a fault by itself.
 *
 * <p>Only the {@code debug} build has it. {@code staging} is debuggable too, but it is the build that
 * speed is measured on, and every finding costs a stack trace.
 */
public final class StrictModeLog {

    private StrictModeLog() {}

    /** Starts it for this process, on a device running the {@code debug} build. Main thread only. */
    public static void install() {
        // Unit tests run the debug build as well, on a desktop JVM: a finding there posts to the
        // main looper, which a test may be counting on to be empty.
        if (!"debug".equals(BuildConfig.BUILD_TYPE) || !"Dalvik".equals(System.getProperty("java.vm.name")))
            return;
        StrictMode.setThreadPolicy(threadPolicy(StrictMode.getThreadPolicy()));
        StrictMode.setVmPolicy(vmPolicy(StrictMode.getVmPolicy()));
    }

    /**
     * {@code current} and the log. Android gives every app a policy of its own, which throws for
     * network on the main thread; a policy made from nothing would take that away in this build alone.
     */
    @NonNull
    static StrictMode.ThreadPolicy threadPolicy(@NonNull StrictMode.ThreadPolicy current) {
        return new StrictMode.ThreadPolicy.Builder(current)
            .detectDiskReads()
            .detectDiskWrites()
            .penaltyLog()
            .build();
    }

    /** {@code current} and the log; Android's own throws for a {@code file://} address given to another app. */
    @NonNull
    static StrictMode.VmPolicy vmPolicy(@NonNull StrictMode.VmPolicy current) {
        return new StrictMode.VmPolicy.Builder(current)
            .detectActivityLeaks()
            .detectLeakedClosableObjects()
            .detectLeakedRegistrationObjects()
            .detectLeakedSqlLiteObjects()
            .penaltyLog()
            .build();
    }
}
