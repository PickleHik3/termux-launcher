package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import java.util.Locale;

/**
 * The battery tab's estimate (status popover), pure: how long the charge lasts, or how long until it
 * is full, and how fast it moves, from the battery's current and its remaining charge as {@link
 * android.os.BatteryManager} reports them. {@link Flow} keeps the current steady across samples; the
 * rest is arithmetic. A phone that gives either figure in milli-units rather than micro-units is
 * read in micro-units; a figure no phone gives is no estimate.
 */
public final class BatteryEstimate {

    private BatteryEstimate() {}

    /** No estimate: the phone gives no figure, or what it gives cannot be right. */
    public static final float UNKNOWN = Float.NaN;

    /**
     * Below this a current is taken to be in milliamps: a phone with its screen on draws well over
     * ten milliamps, so ten thousand microamps is not a reading anyone sees.
     */
    static final long MILLI_CURRENT_BELOW = 10_000L;
    /**
     * A charge whose full battery would hold less than this, read as microamp-hours, is in
     * milliamp-hours: no phone's battery holds under 500 mAh. Judged on the full battery, not the
     * charge left, so a nearly empty battery is not misread.
     */
    static final long MILLI_FULL_BELOW = 500_000L;
    /** Estimates outside these hours are noise, not a forecast. */
    static final float MIN_HOURS = 1f / 60f;
    static final float MAX_HOURS = 200f;
    /** How much each new current reading moves the kept one (an exponential average). */
    static final float SMOOTHING = 0.3f;

    /** The battery's current, kept steady across samples. Made once with the details. */
    public static final class Flow {
        private float mMicroAmps;
        private long mMicroAmpHours;

        /**
         * One reading of {@code BATTERY_PROPERTY_CURRENT_NOW} and {@code
         * BATTERY_PROPERTY_CHARGE_COUNTER}, at {@code percent}; {@code Integer.MIN_VALUE} or 0 where
         * the phone gives none.
         */
        public void offer(long currentRaw, long chargeRaw, int percent) {
            long current = BatteryEstimate.microAmps(currentRaw);
            long charge = BatteryEstimate.microAmpHours(chargeRaw, percent);
            if (current > 0) {
                mMicroAmps = mMicroAmps <= 0f ? current : mMicroAmps + SMOOTHING * (current - mMicroAmps);
            }
            if (charge > 0) mMicroAmpHours = charge;
        }

        /** The kept current in microamps, its sign dropped; 0 while there is none. */
        public float microAmps() {
            return mMicroAmps;
        }

        /** The remaining charge in microamp-hours; 0 while there is none. */
        public long microAmpHours() {
            return mMicroAmpHours;
        }

        /** The battery started or stopped charging: the current before says nothing about after. */
        public void reset() {
            mMicroAmps = 0f;
        }
    }

    /** {@code raw} as microamps, its sign dropped; 0 for none. */
    static long microAmps(long raw) {
        if (raw == Integer.MIN_VALUE || raw == Long.MIN_VALUE || raw == 0L) return 0L;
        long magnitude = Math.abs(raw);
        return magnitude < MILLI_CURRENT_BELOW ? magnitude * 1000L : magnitude;
    }

    /** {@code raw} as microamp-hours, the charge left at {@code percent}; 0 for none or no percent. */
    static long microAmpHours(long raw, int percent) {
        if (raw == Integer.MIN_VALUE || raw == Long.MIN_VALUE || raw <= 0L) return 0L;
        if (percent <= 0 || percent > 100) return 0L;
        return raw * 100L / percent < MILLI_FULL_BELOW ? raw * 1000L : raw;
    }

    /**
     * Hours until the battery is empty (on battery) or full (charging), at {@code microAmps}, with
     * {@code microAmpHours} left at {@code percent}; {@link #UNKNOWN} when that cannot be told.
     */
    public static float hours(int percent, long microAmpHours, float microAmps, boolean charging) {
        if (percent <= 0 || percent > 100 || microAmpHours <= 0L || microAmps <= 0f) return UNKNOWN;
        float capacity = microAmpHours * 100f / percent;
        float left = charging ? capacity - microAmpHours : microAmpHours;
        if (left <= 0f) return UNKNOWN;
        float hours = left / microAmps;
        return hours < MIN_HOURS || hours > MAX_HOURS ? UNKNOWN : hours;
    }

    /** Percent of a full battery spent (or gained) per hour; {@link #UNKNOWN} when it cannot be told. */
    public static float percentPerHour(int percent, long microAmpHours, float microAmps) {
        if (percent <= 0 || percent > 100 || microAmpHours <= 0L || microAmps <= 0f) return UNKNOWN;
        float capacity = microAmpHours * 100f / percent;
        float rate = microAmps / capacity * 100f;
        return rate <= 0f || rate > 100f / MIN_HOURS ? UNKNOWN : rate;
    }

    /** "≈ 40 min", "≈ 5 h 40 min", "≈ 12 h": to five minutes under ten hours, to the hour above. */
    @NonNull
    public static String duration(float hours) {
        int minutes = Math.max(1, Math.round(hours * 60f));
        if (minutes < 60) return String.format(Locale.ROOT, "≈ %d min", Math.max(5, round(minutes, 5)));
        if (minutes >= 600) return String.format(Locale.ROOT, "≈ %d h", Math.round(minutes / 60f));
        int rounded = round(minutes, 5);
        int h = rounded / 60;
        int m = rounded % 60;
        return m == 0 ? String.format(Locale.ROOT, "≈ %d h", h)
            : String.format(Locale.ROOT, "≈ %d h %d min", h, m);
    }

    /** "8% / h", one decimal under ten. */
    @NonNull
    public static String rate(float percentPerHour) {
        return percentPerHour < 10f
            ? String.format(Locale.ROOT, "%.1f%% / h", percentPerHour)
            : String.format(Locale.ROOT, "%d%% / h", Math.round(percentPerHour));
    }

    private static int round(int value, int step) {
        return Math.round(value / (float) step) * step;
    }
}
