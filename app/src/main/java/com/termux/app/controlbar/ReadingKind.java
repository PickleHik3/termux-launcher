package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * The readings the bar's reading slot can show (#428, spec "The control bar"), and the word each has
 * in a stored list of them ({@link BarReadingSwitches}).
 */
public enum ReadingKind {
    CPU("cpu"),
    RAM("ram"),
    BATTERY("battery"),
    WEATHER("weather"),
    MEDIA("media");

    @NonNull private final String mKey;

    ReadingKind(@NonNull String key) {
        mKey = key;
    }

    /**
     * Whether the pill shows this reading as part of the glyph cluster (CPU, RAM and battery as
     * fills, the weather's temperature) rather than on its own.
     */
    public boolean isGlyph() {
        return this == CPU || this == RAM || this == BATTERY || this == WEATHER;
    }

    /** The stored word. */
    @NonNull
    public String key() {
        return mKey;
    }
}
