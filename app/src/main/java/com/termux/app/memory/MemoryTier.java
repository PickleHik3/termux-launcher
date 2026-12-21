package com.termux.app.memory;

/**
 * How much a phone lets the launcher hold (ADR 0065): every pixel store's budget is its own
 * figure times {@link #scale()}. Chosen once a process from the phone's RAM, one tier lower while
 * a {@link LowMemoryKills step-down} is in force. Pure.
 */
public enum MemoryTier {
    /** A low-RAM phone, or 4 GB and under: half of every budget. */
    LOW(0.5f),
    /** Above 4 GB, up to 6 GB: three quarters. */
    MID(0.75f),
    /** Above 6 GB (the line Live blur is on by default above): the budgets as written. */
    HIGH(1f);

    /** Above this much RAM a phone that is not low-RAM is {@link #MID}. */
    public static final long MID_ABOVE_RAM_BYTES = 4L * 1024L * 1024L * 1024L;
    /** Above this much RAM a phone that is not low-RAM is {@link #HIGH}. */
    public static final long HIGH_ABOVE_RAM_BYTES = 6L * 1024L * 1024L * 1024L;

    private final float mScale;

    MemoryTier(float scale) {
        mScale = scale;
    }

    /** The factor every pixel store's budget is multiplied by on this tier. */
    public float scale() {
        return mScale;
    }

    /**
     * The tier for a phone with {@code totalMemBytes} of RAM ({@code MemoryInfo.totalMem}; 0 when
     * unknown reads as {@link #HIGH}, the budgets as they were), one lower when
     * {@code steppedDown}.
     */
    public static MemoryTier of(long totalMemBytes, boolean lowRamDevice, boolean steppedDown) {
        MemoryTier byRam;
        if (lowRamDevice) byRam = LOW;
        else if (totalMemBytes <= 0L || totalMemBytes > HIGH_ABOVE_RAM_BYTES) byRam = HIGH;
        else if (totalMemBytes > MID_ABOVE_RAM_BYTES) byRam = MID;
        else byRam = LOW;
        if (!steppedDown || byRam == LOW) return byRam;
        return values()[byRam.ordinal() - 1];
    }

    /** {@code bytes} scaled to this tier, at least 1. */
    public long budget(long bytes) {
        return Math.max(1L, (long) (bytes * (double) mScale));
    }
}
