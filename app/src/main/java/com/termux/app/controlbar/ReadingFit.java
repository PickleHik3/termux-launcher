package com.termux.app.controlbar;

/**
 * Which readings stand whole in a span of a row, pure (the Dock grid's readings block). The fixed
 * rows never need this: their pill takes its natural length. On the grid the block has a span, so
 * the readings give way in a fixed order until the rest fit: the values beside the glyphs first,
 * then the weather, then the battery, the memory and the processor (the end of the user's order
 * first). A reading shown is complete, and the pill is never longer than what it holds.
 */
final class ReadingFit {

    boolean values = true;
    boolean weather = true;
    boolean cpu = true;
    boolean ram = true;
    boolean battery = true;
    private float mValuePx;

    /**
     * Decides what stands in {@code roomPx} at the compact spread: {@code cpuOn}, {@code ramOn},
     * {@code batteryOn} are the readings the user switched on, {@code weatherPx} the weather's cell
     * (0 for none), {@code valuePx} how far each cell grows for its value (0 when values are not
     * wanted), {@code padPx} the pill's padding at each end.
     */
    void decide(float roomPx, float density, float weatherPx, float valuePx, float padPx,
                boolean cpuOn, boolean ramOn, boolean batteryOn) {
        mValuePx = valuePx;
        values = valuePx > 0f;
        weather = weatherPx > 0f;
        cpu = cpuOn;
        ram = ramOn;
        battery = batteryOn;
        if (fits(roomPx, density, weatherPx, padPx)) return;
        if (values) {
            values = false;
            if (fits(roomPx, density, weatherPx, padPx)) return;
        }
        if (weather) {
            weather = false;
            if (fits(roomPx, density, weatherPx, padPx)) return;
        }
        if (battery) {
            battery = false;
            if (fits(roomPx, density, weatherPx, padPx)) return;
        }
        if (ram) {
            ram = false;
            if (fits(roomPx, density, weatherPx, padPx)) return;
        }
        cpu = false;
    }

    private boolean fits(float roomPx, float density, float weatherPx, float padPx) {
        if (!cpu && !ram && !battery && !weather) return true;
        return ReadingSpread.lineWidthPx(density, weather ? weatherPx : 0f, 1f, values ? mValuePx : 0f,
            cpu, ram, battery) + 2f * padPx <= roomPx;
    }

    /** All readings on, as the fixed rows place them. */
    void reset() {
        values = true;
        weather = true;
        cpu = true;
        ram = true;
        battery = true;
    }
}
