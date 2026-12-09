package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import com.termux.app.controlbar.DockItemForm.Form;
import com.termux.app.controlbar.dock.DockBlock;

import org.junit.Test;

/** The size table of spec dock-items-by-size-2026-12-09, one row per step where the form changes. */
public class DockItemFormTest {

    @Test public void weatherByCellsAndLines() {
        assertEquals("one cell: glyph and temperature on one line", Form.GLYPH_LINE, DockItemForm.of(DockBlock.WEATHER, 1, 1, false));
        assertEquals(Form.GLYPH_LINE, DockItemForm.of(DockBlock.WEATHER, 3, 1, false));
        assertEquals(Form.WEATHER_LINE, DockItemForm.of(DockBlock.WEATHER, 4, 1, false));
        assertEquals(Form.STACK, DockItemForm.of(DockBlock.WEATHER, 1, 2, false));
        assertEquals(Form.BIG_STACK, DockItemForm.of(DockBlock.WEATHER, 2, 2, false));
        assertEquals(Form.BIG_STACK, DockItemForm.of(DockBlock.WEATHER, 3, 3, false));
        assertEquals(Form.WEATHER_DETAIL, DockItemForm.of(DockBlock.WEATHER, 4, 2, false));
        assertEquals(Form.WEATHER_DETAIL, DockItemForm.of(DockBlock.WEATHER, 8, 2, false));
        assertEquals(Form.WEATHER_DETAIL, DockItemForm.of(DockBlock.WEATHER, 4, 3, false));
        assertEquals(Form.WEATHER_HOURS, DockItemForm.of(DockBlock.WEATHER, 5, 3, false));
    }

    @Test public void readingsByCellsAndLines() {
        for (DockBlock block : new DockBlock[] {DockBlock.CPU, DockBlock.MEMORY, DockBlock.GPU, DockBlock.BATTERY}) {
            assertEquals(Form.GLYPH_LINE, DockItemForm.of(block, 1, 1, false));
            assertEquals(Form.METER_LINE, DockItemForm.of(block, 2, 1, false));
            assertEquals(Form.METER_LINE, DockItemForm.of(block, 3, 1, false));
            assertEquals(Form.BARS_LINE, DockItemForm.of(block, 4, 1, false));
            assertEquals(Form.STACK, DockItemForm.of(block, 1, 3, false));
            assertEquals(Form.RING, DockItemForm.of(block, 2, 2, false));
            assertEquals(Form.RING, DockItemForm.of(block, 4, 3, false));
            assertEquals(Form.READING_DETAIL, DockItemForm.of(block, 5, 2, false));
            assertEquals(Form.READING_DETAIL, DockItemForm.of(block, 5, 3, false));
        }
    }

    /** Minimal keeps a reading's one-line drawing at every size, and runs no history for it. */
    @Test public void minimalReadingsLookTheSameAtEverySize() {
        for (DockBlock block : new DockBlock[] {DockBlock.CPU, DockBlock.MEMORY, DockBlock.GPU, DockBlock.BATTERY}) {
            for (int cells = 1; cells <= 6; cells++) {
                for (int lines = 1; lines <= 3; lines++) {
                    assertEquals(block + " " + cells + "x" + lines, Form.GLYPH_LINE, DockItemForm.of(block, cells, lines, true));
                    org.junit.Assert.assertFalse(DockItemForm.readsHistory(block, cells, lines, true));
                    org.junit.Assert.assertFalse(DockItemForm.readsHardware(block, cells, lines, true));
                }
            }
        }
        assertEquals("the weather keeps its forms", Form.WEATHER_HOURS, DockItemForm.of(DockBlock.WEATHER, 5, 3, true));
        assertEquals("the clock keeps its forms", Form.CLOCK_FULL, DockItemForm.of(DockBlock.CLOCK, 5, 3, true));
    }

    /** The clock's table row: 2: time, 4: and date; taller the face, from 4 cells the date, at 5×3 the alarm. */
    @Test public void clockByCellsAndLines() {
        assertEquals(Form.PLAIN, DockItemForm.of(DockBlock.CLOCK, 2, 1, false));
        assertEquals(Form.PLAIN, DockItemForm.of(DockBlock.CLOCK, 3, 1, false));
        assertEquals(Form.CLOCK_DATE_LINE, DockItemForm.of(DockBlock.CLOCK, 4, 1, false));
        assertEquals(Form.CLOCK_FACE, DockItemForm.of(DockBlock.CLOCK, 2, 2, false));
        assertEquals(Form.CLOCK_FACE, DockItemForm.of(DockBlock.CLOCK, 3, 3, false));
        assertEquals(Form.CLOCK_FACE_DATE, DockItemForm.of(DockBlock.CLOCK, 4, 2, false));
        assertEquals(Form.CLOCK_FACE_DATE, DockItemForm.of(DockBlock.CLOCK, 5, 2, false));
        assertEquals(Form.CLOCK_FACE_DATE, DockItemForm.of(DockBlock.CLOCK, 4, 3, false));
        assertEquals(Form.CLOCK_FULL, DockItemForm.of(DockBlock.CLOCK, 5, 3, false));
    }

    /** The clock card offers every Clock widget face, each under the key the widget stores. */
    @Test public void theDockClockOffersEveryWidgetFace() {
        java.util.List<String> keys = com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants
            .TERMUX_APP.TERL_DOCK_CLOCK_FACES;
        com.termux.app.launcher.widget.builtin.ClockFace[] faces = com.termux.app.launcher.widget.builtin.ClockFace.values();
        assertEquals(faces.length, keys.size());
        for (int i = 0; i < faces.length; i++) assertEquals(faces[i].key, keys.get(i));
        assertEquals(com.termux.app.launcher.widget.builtin.ClockWidgetSettings.FALLBACK_FACE.key,
            com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TERL_DOCK_CLOCK_FACE);
    }

    /** Now playing's row: 3: title and play/pause, 5: the three buttons; taller the cover, from 3 its words, at 6×3 the progress. */
    @Test public void nowPlayingByCellsAndLines() {
        for (boolean minimal : new boolean[] {false, true}) {
            assertEquals(Form.PLAIN, DockItemForm.of(DockBlock.MEDIA, 2, 1, minimal));
            assertEquals(Form.MEDIA_LINE, DockItemForm.of(DockBlock.MEDIA, 3, 1, minimal));
            assertEquals(Form.MEDIA_LINE, DockItemForm.of(DockBlock.MEDIA, 4, 1, minimal));
            assertEquals(Form.MEDIA_LINE_BUTTONS, DockItemForm.of(DockBlock.MEDIA, 5, 1, minimal));
            assertEquals(Form.MEDIA_COVER, DockItemForm.of(DockBlock.MEDIA, 2, 2, minimal));
            assertEquals(Form.MEDIA_COVER, DockItemForm.of(DockBlock.MEDIA, 2, 3, minimal));
            assertEquals(Form.MEDIA_COVER_TITLE, DockItemForm.of(DockBlock.MEDIA, 3, 2, minimal));
            assertEquals(Form.MEDIA_COVER_TITLE, DockItemForm.of(DockBlock.MEDIA, 4, 3, minimal));
            assertEquals(Form.MEDIA_CARD, DockItemForm.of(DockBlock.MEDIA, 5, 2, minimal));
            assertEquals(Form.MEDIA_CARD, DockItemForm.of(DockBlock.MEDIA, 5, 3, minimal));
            assertEquals(Form.MEDIA_CARD, DockItemForm.of(DockBlock.MEDIA, 8, 2, minimal));
            assertEquals(Form.MEDIA_FULL, DockItemForm.of(DockBlock.MEDIA, 6, 3, minimal));
        }
        org.junit.Assert.assertTrue(DockItemForm.isMedia(Form.MEDIA_FULL));
        org.junit.Assert.assertFalse(DockItemForm.isMedia(Form.PLAIN));
    }

    /** The notifications' row: 1: bell and count, 2: the apps; two lines from 4 the two newest, three lines from 5 the three. */
    @Test public void notificationsByCellsAndLines() {
        assertEquals(Form.PLAIN, DockItemForm.of(DockBlock.NOTIFICATIONS, 1, 1, false));
        assertEquals(Form.NOTE_APPS, DockItemForm.of(DockBlock.NOTIFICATIONS, 2, 1, false));
        assertEquals(Form.NOTE_APPS, DockItemForm.of(DockBlock.NOTIFICATIONS, 4, 1, false));
        assertEquals(Form.STACK, DockItemForm.of(DockBlock.NOTIFICATIONS, 1, 2, false));
        assertEquals(Form.NOTE_APPS, DockItemForm.of(DockBlock.NOTIFICATIONS, 3, 2, false));
        assertEquals(Form.NOTE_TWO, DockItemForm.of(DockBlock.NOTIFICATIONS, 4, 2, false));
        assertEquals(Form.NOTE_TWO, DockItemForm.of(DockBlock.NOTIFICATIONS, 4, 3, false));
        assertEquals(Form.NOTE_TWO, DockItemForm.of(DockBlock.NOTIFICATIONS, 6, 2, false));
        assertEquals(Form.NOTE_THREE, DockItemForm.of(DockBlock.NOTIFICATIONS, 5, 3, false));
    }

    @Test public void theRestKeepTheirDrawingForNow() {
        assertEquals(Form.PLAIN, DockItemForm.of(DockBlock.TEXT_SIZE, 1, 1, false));
    }
}
