package com.termux.app.controlbar;

/** The readings the bar's reading slot can show (#428, spec "The control bar"). */
public enum ReadingKind {
    CPU,
    RAM,
    BATTERY,
    WEATHER,
    MEDIA;

    /**
     * Whether the pill shows this reading as part of the glyph cluster (CPU, RAM and battery as
     * fills, the weather's temperature) rather than on its own.
     */
    public boolean isGlyph() {
        return this == CPU || this == RAM || this == BATTERY || this == WEATHER;
    }
}
