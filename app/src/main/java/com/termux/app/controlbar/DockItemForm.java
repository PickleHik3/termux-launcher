package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.MediaLook;

/**
 * Which drawing a sized Dock item wears at its size (spec dock-item-sizes-and-forms-2026-12-12):
 * each item ships a few named sizes, and an item wears the richest one whose least width it has.
 * Widths are dp, not shares of the line: the same drawing needs the same room on every screen.
 * Heights are lines, since the Dock's rows snap. Pure; the drawer only draws the answer, and the
 * part of each drawing that takes spare width is the drawer's ({@code ReadingDrawer}).
 */
final class DockItemForm {

    enum Form {
        /** The Assistant's cursor alone. */
        ASSISTANT_SIGN,
        /** The cursor, what it does, and a button at the end: one line. */
        ASSISTANT_LINE,
        /** A large cursor over one word. */
        ASSISTANT_TALL,
        /** Half a Dock: the cursor and a button over what it does. */
        ASSISTANT_HALF,
        /** A whole Dock wide: the Assistant's field, its job, its question with the answers, or its answer. */
        ASSISTANT_CARD,
        /** As {@link #ASSISTANT_CARD}, with what was asked over it. */
        ASSISTANT_FULL,
        /** The Assistant's model: its dot, its name and a chevron on one line. */
        MODEL_LINE,
        /** The item's one-line drawing as it was: the clock's time, the note and title, the bell and count. */
        PLAIN,
        /** One line: the glyph and the value side by side. */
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
        /** Now playing, one line of any width: the cover and a title that scrolls ({@link MediaTitleLayout}). */
        MEDIA_TITLE,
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
        /** The notifications, taller than a line and wide: the newest, one tight row each, as many as the item is tall. */
        NOTE_LIST
    }

    private DockItemForm() {}

    /** Narrower than this an item is one glyph wide: the Value size, the bell, the cover alone. */
    static final float NARROW_DP = 60f;
    /** From this width a reading on one line shows its history, and a tall one its History size. */
    static final float READING_WIDE_DP = 140f;
    /** From this width the weather, the clock and the notifications have room for words. */
    static final float WORDS_DP = 150f;
    /** From this width the clock at three lines names the next alarm under the date. */
    static final float CLOCK_FULL_DP = 190f;
    /** From these widths the Assistant has words beside its cursor on one line, and under it on more. */
    static final float ASSISTANT_LINE_DP = 134f, ASSISTANT_TALL_DP = 72f;
    /** From this width it has a button over its words, and from this one its field. */
    static final float ASSISTANT_HALF_DP = 150f, ASSISTANT_CARD_DP = 280f;
    /** From this width Now playing has room for a title beside a button or a cover. */
    static final float MEDIA_TITLE_DP = 110f;
    /** From this width Now playing has room for its three buttons. */
    static final float MEDIA_BUTTONS_DP = 190f;
    /** From this width Now playing at three lines shows its progress line. */
    static final float MEDIA_FULL_DP = 230f;

    /**
     * An item's width in dp: {@code units} of a line {@code lineDp} wide. The one conversion both
     * the bar (which starts the samplers a form reads) and the view (which draws the form) use, so
     * they agree on the form at every width.
     */
    static float widthDp(int units, float lineDp) {
        return units * lineDp / com.termux.app.controlbar.dock.DockLayout.UNITS;
    }

    /** Whether a {@code block} at this size draws the last minute's bars or a second fact, which need the sampler running. */
    static boolean readsHistory(@NonNull DockBlock block, float widthDp, int lines) {
        // The battery's History is its level line and its own broadcast's heat: no sampler.
        if (block == DockBlock.BATTERY) return false;
        Form form = of(block, widthDp, lines);
        return form == Form.BARS_LINE || form == Form.READING_DETAIL;
    }

    /** Whether a {@code block} at this size shows a heat that only the hardware nodes give (the processor's). */
    static boolean readsHardware(@NonNull DockBlock block, float widthDp, int lines) {
        return block == DockBlock.CPU && of(block, widthDp, lines) == Form.READING_DETAIL;
    }

    /** Whether a Notifications item at this size shows more than the bell, which needs the shade read. */
    static boolean listsNotes(float widthDp, int lines) {
        Form form = of(DockBlock.NOTIFICATIONS, widthDp, lines);
        return form == Form.NOTE_APPS || form == Form.NOTE_LIST;
    }

    /** {@link #of(DockBlock, float, int)} for an item that looks as {@code media}: Now playing on one line may scroll its title. */
    @NonNull
    static Form of(@NonNull DockBlock block, float widthDp, int lines, @NonNull MediaLook media) {
        return block == DockBlock.MEDIA && lines <= 1 && media.title() ? Form.MEDIA_TITLE : of(block, widthDp, lines);
    }

    /** The form {@code block} wears {@code widthDp} wide and {@code lines} tall. */
    @NonNull
    static Form of(@NonNull DockBlock block, float widthDp, int lines) {
        lines = Math.max(1, lines);
        boolean narrow = widthDp < NARROW_DP;
        switch (block) {
            case MODEL:
                return narrow ? Form.PLAIN : Form.MODEL_LINE;
            case ASSISTANT:
                if (lines == 1) return widthDp >= ASSISTANT_LINE_DP ? Form.ASSISTANT_LINE : Form.ASSISTANT_SIGN;
                if (widthDp < ASSISTANT_HALF_DP) return widthDp >= ASSISTANT_TALL_DP ? Form.ASSISTANT_TALL : Form.ASSISTANT_SIGN;
                if (widthDp < ASSISTANT_CARD_DP) return Form.ASSISTANT_HALF;
                return lines >= 3 ? Form.ASSISTANT_FULL : Form.ASSISTANT_CARD;
            case WEATHER:
                if (lines == 1) return widthDp >= WORDS_DP ? Form.WEATHER_LINE : Form.GLYPH_LINE;
                if (narrow) return Form.STACK;
                if (widthDp < WORDS_DP) return Form.BIG_STACK;
                return lines >= 3 ? Form.WEATHER_HOURS : Form.WEATHER_DETAIL;
            case CPU:
            case MEMORY:
            case GPU:
            case BATTERY:
                if (lines == 1) {
                    return widthDp >= READING_WIDE_DP ? Form.BARS_LINE : narrow ? Form.GLYPH_LINE : Form.METER_LINE;
                }
                if (narrow) return Form.STACK;
                return widthDp >= READING_WIDE_DP ? Form.READING_DETAIL : Form.RING;
            case CLOCK:
                if (lines == 1) return widthDp >= WORDS_DP ? Form.CLOCK_DATE_LINE : Form.PLAIN;
                if (widthDp < WORDS_DP) return Form.CLOCK_FACE;
                return lines >= 3 && widthDp >= CLOCK_FULL_DP ? Form.CLOCK_FULL : Form.CLOCK_FACE_DATE;
            case NOTIFICATIONS:
                if (lines == 1) return narrow ? Form.PLAIN : Form.NOTE_APPS;
                if (narrow) return Form.STACK;
                return widthDp < WORDS_DP ? Form.NOTE_APPS : Form.NOTE_LIST;
            case MEDIA:
                if (lines == 1) {
                    return widthDp >= MEDIA_BUTTONS_DP ? Form.MEDIA_LINE_BUTTONS
                        : widthDp >= MEDIA_TITLE_DP ? Form.MEDIA_LINE : Form.PLAIN;
                }
                if (widthDp < MEDIA_TITLE_DP) return Form.MEDIA_COVER;
                if (widthDp < MEDIA_BUTTONS_DP) return Form.MEDIA_COVER_TITLE;
                return lines >= 3 && widthDp >= MEDIA_FULL_DP ? Form.MEDIA_FULL : Form.MEDIA_CARD;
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
