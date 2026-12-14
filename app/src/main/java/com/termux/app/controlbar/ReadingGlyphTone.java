package com.termux.app.controlbar;

/**
 * What a status glyph's level means (#491): how much of the body it fills, which tone role the fill
 * wears (the scheme's own colour, amber or red), and whether the reading is unknown, which the glyph
 * shows as a dash and never as 0%. Pure; {@link ReadingGlyphColor} turns a role into a colour.
 */
public final class ReadingGlyphTone {

    private ReadingGlyphTone() {}

    /** The colour family of a fill: the scheme's tonal colour, then amber, then red. */
    public enum Role { NORMAL, WARNING, CRITICAL }

    /** A processor load is a warning from here, in percent of use, and critical from the next. */
    public static final int LOAD_WARNING_AT = 70;
    public static final int LOAD_CRITICAL_AT = 85;
    /**
     * Memory is a warning from here and critical from the next: a phone holds most of its memory in
     * use all day, so the processor's 70 would keep it amber at rest.
     */
    public static final int MEMORY_WARNING_AT = 90;
    public static final int MEMORY_CRITICAL_AT = 95;
    /** A battery is a warning at or below the first, critical at or below the second, in percent. */
    public static final int BATTERY_WARNING_AT = 20;
    public static final int BATTERY_CRITICAL_AT = 10;

    /** Whether {@code step} (of {@link ReadingGlyphs#STEPS}, or {@link ReadingGlyphs#UNKNOWN}) has no reading. */
    public static boolean isUnknown(int step) {
        return step < 0;
    }

    /** How much of the body {@code step} fills, 0 to 1; an unknown reading fills none. */
    public static float fraction(int step) {
        if (step <= 0) return 0f;
        return Math.min(1f, step / (float) ReadingGlyphs.STEPS);
    }

    /** The role of a memory load of {@code percent} in use; normal when unknown. */
    public static Role memoryRole(int percent) {
        if (percent < 0) return Role.NORMAL;
        if (percent >= MEMORY_CRITICAL_AT) return Role.CRITICAL;
        if (percent >= MEMORY_WARNING_AT) return Role.WARNING;
        return Role.NORMAL;
    }

    /** The role of a processor load of {@code percent} in use; normal when unknown. */
    public static Role loadRole(int percent) {
        if (percent < 0) return Role.NORMAL;
        if (percent >= LOAD_CRITICAL_AT) return Role.CRITICAL;
        if (percent >= LOAD_WARNING_AT) return Role.WARNING;
        return Role.NORMAL;
    }

    /**
     * The role of a battery holding {@code percent}: amber and red only when low. A charging battery
     * is never a warning, it is on its way up. Normal when unknown.
     */
    public static Role batteryRole(int percent, boolean charging) {
        if (percent < 0 || charging) return Role.NORMAL;
        if (percent <= BATTERY_CRITICAL_AT) return Role.CRITICAL;
        if (percent <= BATTERY_WARNING_AT) return Role.WARNING;
        return Role.NORMAL;
    }
}
