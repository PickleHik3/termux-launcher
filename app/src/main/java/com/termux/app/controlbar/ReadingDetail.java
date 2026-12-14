package com.termux.app.controlbar;

/** A reading's value as the Dock writes it beside its glyph, in tabular figures. Pure. */
public final class ReadingDetail {

    private ReadingDetail() {}

    /** The font feature the values are drawn and measured with: tabular figures. */
    public static final String TABULAR = "tnum";

    /** A value as drawn beside its glyph: "23%", or an en dash while it is not known. */
    public static String text(int percent) {
        return percent < 0 ? "–" : Math.min(100, percent) + "%";
    }
}
