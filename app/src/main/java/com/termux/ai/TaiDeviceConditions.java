package com.termux.ai;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Reads the phone's battery and thermal state for {@link TaiBenchConditionsGuard}. Every call is
 * guarded by an SDK check and a try/catch: a failure or an unavailable API reads back as unknown
 * ({@code -1}/{@code NaN}) rather than throwing, the same as {@link TaiBenchGuardRules.Snapshot}
 * treats a phone that has never reported one.
 */
public final class TaiDeviceConditions {
    /**
     * {@link PowerManager#getThermalHeadroom} returns {@code NaN} when polled faster than about a
     * second; the last real reading is reused for that long instead of reporting unknown.
     */
    private static final long HEADROOM_CACHE_MS = 1_000L;

    @NonNull private final Context appContext;
    @Nullable private final PowerManager powerManager;
    /** Made by {@link #startThermalListener} and shut down by {@link #stopThermalListener}; a snapshot-only reader never owns a thread. */
    @Nullable private ExecutorService listenerExecutor;
    private float cachedHeadroom = Float.NaN;
    private long cachedHeadroomAtMs;
    @Nullable private PowerManager.OnThermalStatusChangedListener thermalListener;

    public TaiDeviceConditions(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
        PowerManager pm = null;
        try {
            pm = (PowerManager) appContext.getSystemService(Context.POWER_SERVICE);
        } catch (RuntimeException ignored) {
        }
        this.powerManager = pm;
    }

    @NonNull
    static ExecutorService newListenerExecutor() {
        return Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "tai-bench-thermal");
            thread.setDaemon(true);
            return thread;
        });
    }

    /** Test seam: the executor the listener is running on, or {@code null} when none is. */
    @Nullable
    ExecutorService listenerExecutorForTest() {
        return listenerExecutor;
    }

    /** One reading of battery level/charging and thermal status/headroom, each independently guarded. */
    @NonNull
    public TaiBenchGuardRules.Snapshot snapshot() {
        return read(true);
    }

    /**
     * {@link #snapshot} without the thermal headroom (NaN), for a reader that polls: the process
     * shares one headroom allowance, and a meter's reads would leave a run's guard with NaN.
     */
    @NonNull
    public TaiBenchGuardRules.Snapshot snapshotWithoutHeadroom() {
        return read(false);
    }

    @NonNull
    private TaiBenchGuardRules.Snapshot read(boolean withHeadroom) {
        int battery = -1;
        boolean charging = false;
        try {
            Intent status = appContext.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (status != null) {
                int level = status.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = status.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                if (level >= 0 && scale > 0) battery = Math.round(level * 100f / scale);
                int chargeStatus = status.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                int plugged = status.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
                charging = chargeStatus == BatteryManager.BATTERY_STATUS_CHARGING
                    || chargeStatus == BatteryManager.BATTERY_STATUS_FULL
                    || plugged != 0;
            }
        } catch (RuntimeException ignored) {
        }
        int thermal = -1;
        float headroom = Float.NaN;
        if (powerManager != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                thermal = powerManager.getCurrentThermalStatus();
            } catch (RuntimeException ignored) {
            }
            if (withHeadroom && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                headroom = cachedHeadroom();
            }
        }
        boolean powerSave = false;
        boolean screenOff = false;
        if (powerManager != null) {
            try {
                powerSave = powerManager.isPowerSaveMode();
            } catch (RuntimeException ignored) {
            }
            try {
                screenOff = !powerManager.isInteractive();
            } catch (RuntimeException ignored) {
            }
        }
        return new TaiBenchGuardRules.Snapshot(battery, charging, thermal, headroom, powerSave, screenOff);
    }

    private float cachedHeadroom() {
        long now = System.currentTimeMillis();
        if (!Float.isNaN(cachedHeadroom) && now - cachedHeadroomAtMs < HEADROOM_CACHE_MS) return cachedHeadroom;
        try {
            float value = powerManager.getThermalHeadroom(0);
            if (!Float.isNaN(value)) {
                cachedHeadroom = value;
                cachedHeadroomAtMs = now;
                return value;
            }
        } catch (RuntimeException ignored) {
        }
        // Polled again too soon, or the call failed: the last good reading is still the best guess.
        return cachedHeadroom;
    }

    /**
     * Registers a listener for the run's duration; {@code onSevereOrWorse} runs (on its own
     * thread) the moment thermal status reaches SEVERE or worse, so the harness can stop the
     * generation in progress instead of waiting for the next {@code beforePhase}. A no-op below
     * API 29 or if the platform refuses the listener.
     */
    void startThermalListener(@NonNull Runnable onSevereOrWorse) {
        if (powerManager == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return;
        stopThermalListener();
        ExecutorService executor = newListenerExecutor();
        listenerExecutor = executor;
        try {
            PowerManager.OnThermalStatusChangedListener listener = status -> {
                if (status >= TaiBenchGuardRules.THERMAL_STATUS_SEVERE) onSevereOrWorse.run();
            };
            powerManager.addThermalStatusListener(executor, listener);
            thermalListener = listener;
        } catch (RuntimeException ignored) {
            stopThermalListener();
        }
    }

    /**
     * Unregisters the listener {@link #startThermalListener} added and shuts its thread down, so a
     * run leaves nothing behind; safe to call more than once.
     */
    void stopThermalListener() {
        PowerManager.OnThermalStatusChangedListener listener = thermalListener;
        thermalListener = null;
        ExecutorService executor = listenerExecutor;
        listenerExecutor = null;
        try {
            if (powerManager != null && listener != null) powerManager.removeThermalStatusListener(listener);
        } catch (RuntimeException ignored) {
        } finally {
            if (executor != null) executor.shutdownNow();
        }
    }
}
