package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.TaiBenchGuardRules;
import com.termux.ai.TaiDeviceConditions;
import com.termux.app.install.InstallMeters;

/**
 * The benchmark screens' meters, read once a second and only while a screen shows: the phone's
 * free memory, its heat and its battery, each with its last minute. The reads (binder calls) run
 * on a thread of their own; the listener hears them on the main thread. Started and stopped by
 * the screen; nothing runs when it is closed.
 */
final class TaiBenchMeters {
    static final long PERIOD_MS = 1000L;
    /** Rising bars a heat level draws: one per thermal status, none to shutdown. */
    static final int HEAT_LEVELS = 7;

    /** One second's reading; -1 where a value is not known. */
    static final class Reading {
        final long freeBytes;
        final long totalBytes;
        final int thermalStatus;
        final int batteryPercent;
        final boolean charging;

        Reading(long freeBytes, long totalBytes, int thermalStatus, int batteryPercent, boolean charging) {
            this.freeBytes = freeBytes;
            this.totalBytes = totalBytes;
            this.thermalStatus = thermalStatus;
            this.batteryPercent = batteryPercent;
            this.charging = charging;
        }

        /** The thermal status's name ("none", "light", ...), or null unknown: what the labels read. */
        @Nullable
        String heat() {
            return thermalStatus < 0 ? null : TaiBenchGuardRules.thermalStatusName(thermalStatus);
        }

        /** Lit bars of {@link #HEAT_LEVELS}: one for cool, one more per status; none unknown. */
        int heatLevel() {
            return thermalStatus < 0 ? 0 : Math.min(HEAT_LEVELS, thermalStatus + 1);
        }
    }

    interface Listener {
        @MainThread
        void onReading(@NonNull Reading reading);
    }

    // The graphs of one showing: a new screen starts them empty. Main thread only.
    @NonNull final InstallMeters.History free = new InstallMeters.History();
    @NonNull final InstallMeters.History battery = new InstallMeters.History();
    /** The screen's own figure (tok/s, a download rate): it adds to this as it draws. */
    @NonNull final InstallMeters.History speed = new InstallMeters.History();

    @NonNull private final Context app;
    @NonNull private final Listener listener;
    @NonNull private final Handler main = new Handler(Looper.getMainLooper());
    @Nullable private HandlerThread thread;
    @Nullable private Handler worker;
    @Nullable private TaiDeviceConditions conditions;

    TaiBenchMeters(@NonNull Context context, @NonNull Listener listener) {
        this.app = context.getApplicationContext();
        this.listener = listener;
    }

    @MainThread
    void start() {
        if (thread != null) return;
        HandlerThread started = new HandlerThread("tai-bench-meters");
        started.start();
        thread = started;
        Handler handler = new Handler(started.getLooper());
        worker = handler;
        handler.post(new Runnable() {
            @Override
            public void run() {
                Reading reading = read();
                main.post(() -> {
                    if (worker != handler) return;
                    if (reading.freeBytes >= 0) free.add(reading.freeBytes);
                    if (reading.batteryPercent >= 0) battery.add(reading.batteryPercent);
                    listener.onReading(reading);
                });
                handler.postDelayed(this, PERIOD_MS);
            }
        });
    }

    @MainThread
    void stop() {
        HandlerThread stopped = thread;
        thread = null;
        worker = null;
        if (stopped != null) stopped.quit();
    }

    @NonNull
    private Reading read() {
        long freeBytes = -1L;
        long totalBytes = -1L;
        try {
            android.app.ActivityManager manager = (android.app.ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE);
            if (manager != null) {
                android.app.ActivityManager.MemoryInfo info = new android.app.ActivityManager.MemoryInfo();
                manager.getMemoryInfo(info);
                freeBytes = info.availMem;
                totalBytes = info.totalMem;
            }
        } catch (RuntimeException ignored) {
        }
        int thermal = -1;
        int percent = -1;
        boolean charging = false;
        try {
            if (conditions == null) conditions = new TaiDeviceConditions(app);
            TaiBenchGuardRules.Snapshot snapshot = conditions.snapshotWithoutHeadroom();
            thermal = snapshot.thermalStatus;
            percent = snapshot.batteryPercent;
            charging = snapshot.charging;
        } catch (RuntimeException ignored) {
            // A meter that cannot read shows a dash; it never stops the screen.
        }
        return new Reading(freeBytes, totalBytes, thermal, percent, charging);
    }
}
