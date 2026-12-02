package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * The readings the bar's reading slot can show (#428, spec "The control bar"): the order a tap
 * cycles them in, and the words the remembered one is stored as ({@code bar.reading_kind}).
 */
public enum ReadingKind {
    CPU("cpu"),
    RAM("ram"),
    BATTERY("battery"),
    WEATHER("weather"),
    MEDIA("media");

    /** What the slot shows until the user taps it: the one that is always there. */
    public static final ReadingKind DEFAULT = BATTERY;

    @NonNull private final String mKey;

    ReadingKind(@NonNull String key) {
        mKey = key;
    }

    /**
     * Whether the pill shows this reading as part of the glyph cluster (CPU, RAM and battery as
     * fills, the weather's temperature) rather than on its own: choosing any of the four shows all
     * four, so every stored choice still reaches its reading.
     */
    public boolean isGlyph() {
        return this == CPU || this == RAM || this == BATTERY || this == WEATHER;
    }

    /** The stored word. */
    @NonNull
    public String key() {
        return mKey;
    }

    /**
     * The graphics reading's retired word: the bar no longer reads the GPU, so a stored choice of it
     * stands for the processor, the reading it sat beside.
     */
    static final String RETIRED_GPU = "gpu";

    /** The reading stored as {@code key}; {@link #DEFAULT} for anything else, null included. */
    @NonNull
    public static ReadingKind fromKey(String key) {
        if (RETIRED_GPU.equals(key)) return CPU;
        for (ReadingKind kind : values()) if (kind.mKey.equals(key)) return kind;
        return DEFAULT;
    }
}
