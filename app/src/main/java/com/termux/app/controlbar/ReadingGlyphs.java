package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * What the reading pill's glyph cluster shows: CPU, RAM and battery as fills, and the weather's
 * temperature. One mutable object the slot keeps current and the bar reads when it draws, so a sample
 * allocates nothing. The exact numbers are always the latest (the spoken description and the card
 * read them); {@link #update} answers whether anything the glyphs <em>draw</em> changed, which is the
 * only time the bar redraws: a level counts in {@link #STEPS} steps, the whole rows a glyph's body
 * has to show, so a number that wobbles inside one step touches nothing.
 */
public final class ReadingGlyphs {

    /** A fill's resolution: the body is drawn in 5 percent steps. */
    public static final int STEPS = 20;

    /** The marker of a reading that is not known (yet). */
    public static final int UNKNOWN = -1;

    private int mCpu = UNKNOWN;
    private int mRam = UNKNOWN;
    private int mBattery = UNKNOWN;
    private boolean mCharging;
    @NonNull private String mWeather = "";

    private int mCpuStep = UNKNOWN;
    private int mRamStep = UNKNOWN;
    private int mBatteryStep = UNKNOWN;

    /** The step {@code percent} (0 to 100) is drawn at, or {@link #UNKNOWN} for none. */
    public static int stepOf(int percent) {
        if (percent < 0) return UNKNOWN;
        return Math.min(STEPS, Math.round(Math.min(100, percent) * STEPS / 100f));
    }

    /**
     * Takes the latest numbers: percents or {@link #UNKNOWN}, whether the battery is charging, and
     * the weather's temperature text ("21°"; null or empty when there is none).
     *
     * @return whether anything drawn changed: a step, the charging mark or the weather text
     */
    public boolean update(int cpu, int ram, int battery, boolean charging, @Nullable String weather) {
        String text = weather == null ? "" : weather;
        int cpuStep = stepOf(cpu);
        int ramStep = stepOf(ram);
        int batteryStep = stepOf(battery);
        boolean changed = cpuStep != mCpuStep || ramStep != mRamStep || batteryStep != mBatteryStep
            || charging != mCharging || !text.equals(mWeather);
        mCpu = cpu;
        mRam = ram;
        mBattery = battery;
        mCharging = charging;
        mWeather = text;
        mCpuStep = cpuStep;
        mRamStep = ramStep;
        mBatteryStep = batteryStep;
        return changed;
    }

    public int cpu() { return mCpu; }
    public int ram() { return mRam; }
    public int battery() { return mBattery; }
    public boolean charging() { return mCharging; }

    /** The temperature as written ("21°"), empty when the weather is not known. */
    @NonNull public String weather() { return mWeather; }

    /** The step each glyph draws at, or {@link #UNKNOWN}. */
    public int cpuStep() { return mCpuStep; }
    public int ramStep() { return mRamStep; }
    public int batteryStep() { return mBatteryStep; }
}
