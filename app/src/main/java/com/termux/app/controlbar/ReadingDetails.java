package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.statusbar.SystemStatsController;
import com.termux.app.statusbar.WeatherController;

/**
 * Everything the status popover reads (#494), kept by {@link ReadingSlot} from the same sources the
 * status group reads: the last system sample, the battery's broadcast, the weather, and a short
 * {@link ReadingHistory} each for CPU, RAM, the battery and the graphics. No source of its own and nothing
 * persisted. Pure.
 */
public final class ReadingDetails {

    /** The last system sample (a snapshot nothing writes to); null before the first. */
    @Nullable public SystemStatsController.Stats stats;
    /** The last weather answer; null before the first. */
    @Nullable public WeatherController.Weather weather;
    /** The battery's charge in percent, -1 when unknown. */
    public int batteryPercent = -1;
    /** The battery's temperature in tenths of a degree Celsius, -1 when the phone gives none. */
    public int batteryTenths = -1;
    public boolean batteryCharging;
    /** How long until the battery is full, as words ("Full in 1 h 20 min"); empty while it does not charge or the phone gives no figure. */
    @NonNull public String batteryUntilFull = "";
    public boolean batteryFull;
    /** Whether the battery's broadcast has answered at all. */
    public boolean batteryRead;
    /** What the battery is plugged into ({@code BatteryManager.EXTRA_PLUGGED}): 0 on battery. */
    public int batteryPlugged;
    /** How long until the battery is full in ms, as the phone says; -1 while it does not charge or says nothing. */
    public long batteryFullInMs = -1L;
    /** The battery's current and remaining charge, read while the popover is open. */
    @NonNull public final BatteryEstimate.Flow batteryFlow = new BatteryEstimate.Flow();

    @NonNull public final ReadingHistory cpu = new ReadingHistory();
    @NonNull public final ReadingHistory ram = new ReadingHistory();
    @NonNull public final ReadingHistory battery = new ReadingHistory();
    /** The graphics' busy share, while the hardware nodes run (the GPU item placed, or the card open). */
    @NonNull public final ReadingHistory gpu = new ReadingHistory();

    /** A system sample: its numbers, and CPU and RAM onto their lines. */
    public void onStats(@NonNull SystemStatsController.Stats sample, long nowMs) {
        stats = sample;
        cpu.add(sample.cpuPercent, nowMs);
        ram.add(sample.memTotalKb > 0
            ? (int) Math.round(100.0 * sample.memUsedKb / sample.memTotalKb) : -1, nowMs);
        battery.add(batteryPercent, nowMs);
        if (sample.hardware != null && sample.hardware.gpuBusyPercent >= 0) gpu.add(sample.hardware.gpuBusyPercent, nowMs);
    }

    /** The battery's broadcast answered. */
    public void onBattery(int percent, int tenths, boolean charging, boolean full) {
        // The current while charging says nothing about the current on battery, and back.
        if (batteryRead && charging != batteryCharging) batteryFlow.reset();
        batteryRead = true;
        batteryPercent = percent;
        batteryTenths = tenths;
        batteryCharging = charging;
        batteryFull = full;
    }

    /** The system sampler stopped: its lines are cleared so a later run never joins this one. */
    public void samplerStopped() {
        stats = null;
        cpu.clear();
        ram.clear();
        battery.clear();
        gpu.clear();
    }
}
