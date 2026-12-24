package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/** How each source's number becomes what the readings draw. Pure. */
public final class ReadingFormat {

    private ReadingFormat() {}

    /** A load or charge in percent, at most 100; {@link ReadingGlyphs#UNKNOWN} for one below 0. */
    public static int percent(int percent) {
        return percent < 0 ? ReadingGlyphs.UNKNOWN : Math.min(100, percent);
    }

    /** The temperature in whole degrees ("21°"), in Fahrenheit when asked; empty when the weather is not known. */
    @NonNull
    public static String weather(boolean valid, double celsius, boolean fahrenheit) {
        if (!valid || Double.isNaN(celsius)) return "";
        return Math.round(fahrenheit ? celsius * 9d / 5d + 32d : celsius) + "°";
    }
}
