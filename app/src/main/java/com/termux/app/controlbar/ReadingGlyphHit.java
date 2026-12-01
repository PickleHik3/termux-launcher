package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * Which glyph of the status group a touch fell on (#494), so the popover opens on that reading's
 * tab. Pure: the drawer hands over where it last drew each glyph. Along a row a touch past the
 * divider is the weather's and the rest go to the nearest glyph; down the rail the weather has its
 * own line under the glyphs.
 */
public final class ReadingGlyphHit {

    private ReadingGlyphHit() {}

    /**
     * @param x the touch, along the line
     * @param y the touch, down the line
     * @param cpuX the CPU glyph's centre
     * @param ramX the RAM glyph's centre
     * @param batteryX the battery glyph's centre
     * @param dividerX where the weather's side begins along a row; NaN with no weather or on the rail
     * @param weatherTop where the weather's line begins down the rail; NaN with no weather or on a row
     */
    @NonNull
    public static ReadingKind kindAt(float x, float y, float cpuX, float ramX, float batteryX,
                                     float dividerX, float weatherTop) {
        if (!Float.isNaN(weatherTop) && y >= weatherTop) return ReadingKind.WEATHER;
        if (!Float.isNaN(dividerX) && x >= dividerX) return ReadingKind.WEATHER;
        if (x < (cpuX + ramX) / 2f) return ReadingKind.CPU;
        if (x < (ramX + batteryX) / 2f) return ReadingKind.RAM;
        return ReadingKind.BATTERY;
    }
}
