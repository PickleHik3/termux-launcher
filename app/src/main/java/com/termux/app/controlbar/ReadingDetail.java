package com.termux.app.controlbar;

/**
 * Whether the dock's indicators read as glyphs or as glyphs with their values (#493), pure. Values
 * are a wish: they stand only along a row, and only when the pill holding them fits the room its
 * line leaves it, so the dock never grows for them; otherwise the glyphs stand alone. The value
 * beside each glyph is laid out at the widest number ({@link #WIDEST}, in tabular figures), so the
 * pill's length never moves as the numbers change.
 */
public final class ReadingDetail {

    private ReadingDetail() {}

    /** The air between a glyph and its value, dp. */
    public static final float VALUE_GAP_DP = 2f;
    /** The widest value a glyph carries: the cell is laid out for it. */
    public static final String WIDEST = "100%";
    /** The font feature the values are drawn and measured with: tabular figures. */
    public static final String TABULAR = "tnum";

    /** How far each glyph's cell grows with its value: the gap and the widest value; 0 for glyphs. */
    public static float valuePx(boolean values, float density, float widestTextPx) {
        if (!values || !(widestTextPx > 0f)) return 0f;
        return VALUE_GAP_DP * density + widestTextPx;
    }

    /**
     * The room the reading pill has along its line: the line's length less the other zones', the
     * filling zone's wanted length and a gap between each pair of the {@code zones} zones.
     */
    public static float roomPx(float linePx, float othersPx, float fillWantPx, int zones, float gapPx) {
        return linePx - othersPx - fillWantPx - Math.max(0, zones - 1) * gapPx;
    }

    /** Whether the values stand: wanted, along a row, and the pill with them fits {@code roomPx}. */
    public static boolean showValues(boolean wanted, boolean rail, float valuesPillPx, float roomPx) {
        return wanted && !rail && valuesPillPx > 0f && valuesPillPx <= roomPx;
    }

    /** A value as drawn beside its glyph: "23%", or an en dash while it is not known. */
    public static String text(int percent) {
        return percent < 0 ? "–" : Math.min(100, percent) + "%";
    }
}
