package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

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
     * @param cpuX the CPU glyph's centre; NaN while it is switched off
     * @param ramX the RAM glyph's centre; NaN while it is switched off
     * @param batteryX the battery glyph's centre; NaN while it is switched off
     * @param dividerX where the weather's side begins along a row; NaN with no weather or on the rail
     * @param weatherTop where the weather's line begins down the rail; NaN with no weather or on a row
     * @return the glyph tapped: the weather past its divider or line, else the nearest glyph that
     *     is on; the weather when it alone is shown; null when nothing is
     */
    @Nullable
    public static ReadingKind kindAt(float x, float y, float cpuX, float ramX, float batteryX,
                                     float dividerX, float weatherTop) {
        if (!Float.isNaN(weatherTop) && y >= weatherTop) return ReadingKind.WEATHER;
        if (!Float.isNaN(dividerX) && x >= dividerX) return ReadingKind.WEATHER;
        ReadingKind glyph = nearest(x, cpuX, cpuX, ramX, ramX, batteryX, batteryX, Float.NaN, Float.NaN,
            ReadingKind.WEATHER);
        if (glyph != null) return glyph;
        return Float.isNaN(dividerX) && Float.isNaN(weatherTop) ? null : ReadingKind.WEATHER;
    }

    /**
     * The Calm pill's part under {@code x} along its line, else the nearest (calm bar): the
     * processor's and memory's meters, the battery and the tail ({@code tail}: the weather, or what
     * is playing in its place), each by its cell's left and right. A part that is switched off is
     * NaN and is never the answer, so a tap opens the tab of a reading the pill shows. Null when it
     * shows none.
     */
    @Nullable
    public static ReadingKind nearest(float x, float cpuLeft, float cpuRight, float ramLeft, float ramRight,
                                      float batteryLeft, float batteryRight, float tailLeft, float tailRight,
                                      @NonNull ReadingKind tail) {
        ReadingKind best = null;
        float bestDistance = Float.MAX_VALUE;
        float d;
        if ((d = distance(x, cpuLeft, cpuRight)) < bestDistance) {
            best = ReadingKind.CPU;
            bestDistance = d;
        }
        if ((d = distance(x, ramLeft, ramRight)) < bestDistance) {
            best = ReadingKind.RAM;
            bestDistance = d;
        }
        if ((d = distance(x, batteryLeft, batteryRight)) < bestDistance) {
            best = ReadingKind.BATTERY;
            bestDistance = d;
        }
        if (distance(x, tailLeft, tailRight) < bestDistance) best = tail;
        return best;
    }

    /**
     * What the Calm pill's tail opens: what is playing when the tail shows it ({@code media}), so
     * the popover opens on the Media tab; else the weather.
     */
    @NonNull
    public static ReadingKind tailKind(boolean media) {
        return media ? ReadingKind.MEDIA : ReadingKind.WEATHER;
    }

    /** How far {@code x} stands outside the cell from {@code left} to {@code right}; MAX_VALUE for an off one. */
    private static float distance(float x, float left, float right) {
        if (Float.isNaN(left) || Float.isNaN(right)) return Float.MAX_VALUE;
        if (x < left) return left - x;
        if (x > right) return x - right;
        return 0f;
    }
}
