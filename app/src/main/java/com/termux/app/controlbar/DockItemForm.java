package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.DockBlock;

/**
 * Which drawing a sized Dock item wears at its size (spec dock-items-by-size-2026-12-09, "Items by
 * size"): the richest form its cells and lines hold. Pure; the drawer only draws the answer.
 * Under the
 * Minimal status look a reading keeps its one-line drawing at every size.
 */
final class DockItemForm {

    enum Form {
        /** The item's one-line drawing as it was: the clock's time, the note and title, the bell and count. */
        PLAIN,
        /** One line: the glyph and the value side by side (Minimal's readings keep their meter). */
        GLYPH_LINE,
        /** One line: the glyph, then the number over a thin meter. */
        METER_LINE,
        /** One line: the glyph and number, then the last minute as bars. */
        BARS_LINE,
        /** One cell, taller than a line: the glyph over its value. */
        STACK,
        /** Weather, two or three cells and taller: a large glyph over the temperature. */
        BIG_STACK,
        /** Weather, one line and four cells: glyph and temperature, then the condition and the day's high and low. */
        WEATHER_LINE,
        /** Weather, four cells and taller: a large glyph beside the temperature, condition, high and low. */
        WEATHER_DETAIL,
        /** Weather, five cells and three lines: the detail over the next hours. */
        WEATHER_HOURS,
        /** A reading, two to four cells and taller: a ring with the number in it. */
        RING,
        /** A reading, five cells and taller: the number, a second fact and its history. */
        READING_DETAIL,
        /** The clock, one line and four cells: the time, then the date. */
        CLOCK_DATE_LINE,
        /** The clock, taller than a line: the face picked in its card. */
        CLOCK_FACE,
        /** The clock, four cells and taller: the face over the date. */
        CLOCK_FACE_DATE,
        /** The clock, five cells and three lines: the face over the date and the next alarm. */
        CLOCK_FULL,
        /** Now playing, one line and three cells: the title, then play or pause. */
        MEDIA_LINE,
        /** Now playing, one line and five cells: the title, then previous, play or pause, and next. */
        MEDIA_LINE_BUTTONS,
        /** Now playing, taller than a line and under three cells: the cover. */
        MEDIA_COVER,
        /** Now playing, taller than a line and three cells: the cover beside the title and play or pause. */
        MEDIA_COVER_TITLE,
        /** Now playing, taller than a line and five cells: the cover beside the title, the artist and the three buttons. */
        MEDIA_CARD,
        /** Now playing, three lines and six cells: a larger cover beside the card's words, the progress line and the buttons. */
        MEDIA_FULL,
        /** The notifications, two cells and wider: the waiting apps' icons, newest first, then "+n" for the rest. */
        NOTE_APPS,
        /** The notifications, two lines and four cells: the two newest, one line each. */
        NOTE_TWO,
        /** The notifications, three lines and five cells: the three newest with sender and text. */
        NOTE_THREE
    }

    private DockItemForm() {}

    /** Whether a {@code block} at this size draws the last minute's bars or a second fact, which need the sampler running. */
    static boolean readsHistory(@NonNull DockBlock block, int cells, int lines, boolean minimal) {
        Form form = of(block, cells, lines, minimal);
        return form == Form.BARS_LINE || form == Form.READING_DETAIL;
    }

    /** Whether a {@code block} at this size shows a heat that only the hardware nodes give (the processor's). */
    static boolean readsHardware(@NonNull DockBlock block, int cells, int lines, boolean minimal) {
        return block == DockBlock.CPU && of(block, cells, lines, minimal) == Form.READING_DETAIL;
    }

    /**
     * The form {@code block} wears {@code cells} wide and {@code lines} tall; {@code minimal} is the
     * Minimal status look, whose readings look the same at every size.
     */
    @NonNull
    static Form of(@NonNull DockBlock block, int cells, int lines, boolean minimal) {
        cells = Math.max(1, cells);
        lines = Math.max(1, lines);
        switch (block) {
            case WEATHER:
                if (lines == 1) return cells >= 4 ? Form.WEATHER_LINE : Form.GLYPH_LINE;
                if (cells == 1) return Form.STACK;
                if (cells < 4) return Form.BIG_STACK;
                return lines >= 3 && cells >= 5 ? Form.WEATHER_HOURS : Form.WEATHER_DETAIL;
            case CPU:
            case MEMORY:
            case GPU:
            case BATTERY:
                if (minimal) return Form.GLYPH_LINE;
                if (lines == 1) return cells >= 4 ? Form.BARS_LINE : cells >= 2 ? Form.METER_LINE : Form.GLYPH_LINE;
                if (cells == 1) return Form.STACK;
                return cells >= 5 ? Form.READING_DETAIL : Form.RING;
            case CLOCK:
                if (lines == 1) return cells >= 4 ? Form.CLOCK_DATE_LINE : Form.PLAIN;
                if (lines >= 3 && cells >= 5) return Form.CLOCK_FULL;
                return cells >= 4 ? Form.CLOCK_FACE_DATE : Form.CLOCK_FACE;
            case NOTIFICATIONS:
                if (lines == 1) return cells >= 2 ? Form.NOTE_APPS : Form.PLAIN;
                if (cells == 1) return Form.STACK;
                if (cells < 4) return Form.NOTE_APPS;
                return lines >= 3 && cells >= 5 ? Form.NOTE_THREE : Form.NOTE_TWO;
            case MEDIA:
                if (lines == 1) return cells >= 5 ? Form.MEDIA_LINE_BUTTONS : cells >= 3 ? Form.MEDIA_LINE : Form.PLAIN;
                if (cells < 3) return Form.MEDIA_COVER;
                if (cells < 5) return Form.MEDIA_COVER_TITLE;
                return lines >= 3 && cells >= 6 ? Form.MEDIA_FULL : Form.MEDIA_CARD;
            default:
                return Form.PLAIN;
        }
    }

    /** Whether {@code form} is one of Now playing's own, drawn by {@link DockMediaLayout}. */
    static boolean isMedia(@NonNull Form form) {
        switch (form) {
            case MEDIA_LINE:
            case MEDIA_LINE_BUTTONS:
            case MEDIA_COVER:
            case MEDIA_COVER_TITLE:
            case MEDIA_CARD:
            case MEDIA_FULL:
                return true;
            default:
                return false;
        }
    }
}
