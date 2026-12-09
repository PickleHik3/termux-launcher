package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import com.termux.app.controlbar.DockItemForm.Form;
import com.termux.app.controlbar.dock.DockBlock;

import org.junit.Test;

/** The size table of spec dock-items-by-size-2026-12-09, one row per step where the form changes. */
public class DockItemFormTest {

    @Test public void weatherByCellsAndLines() {
        assertEquals("one cell: glyph and temperature on one line", Form.GLYPH_LINE, DockItemForm.of(DockBlock.WEATHER, 1, 1));
        assertEquals(Form.GLYPH_LINE, DockItemForm.of(DockBlock.WEATHER, 3, 1));
        assertEquals(Form.WEATHER_LINE, DockItemForm.of(DockBlock.WEATHER, 4, 1));
        assertEquals(Form.STACK, DockItemForm.of(DockBlock.WEATHER, 1, 2));
        assertEquals(Form.BIG_STACK, DockItemForm.of(DockBlock.WEATHER, 2, 2));
        assertEquals(Form.BIG_STACK, DockItemForm.of(DockBlock.WEATHER, 3, 3));
        assertEquals(Form.WEATHER_DETAIL, DockItemForm.of(DockBlock.WEATHER, 4, 2));
        assertEquals(Form.WEATHER_DETAIL, DockItemForm.of(DockBlock.WEATHER, 8, 2));
        assertEquals(Form.WEATHER_DETAIL, DockItemForm.of(DockBlock.WEATHER, 4, 3));
        assertEquals(Form.WEATHER_HOURS, DockItemForm.of(DockBlock.WEATHER, 5, 3));
    }

    @Test public void readingsByCellsAndLines() {
        for (DockBlock block : new DockBlock[] {DockBlock.CPU, DockBlock.MEMORY, DockBlock.GPU, DockBlock.BATTERY}) {
            assertEquals(Form.GLYPH_LINE, DockItemForm.of(block, 1, 1));
            assertEquals(Form.METER_LINE, DockItemForm.of(block, 2, 1));
            assertEquals(Form.METER_LINE, DockItemForm.of(block, 3, 1));
            assertEquals(Form.BARS_LINE, DockItemForm.of(block, 4, 1));
            assertEquals(Form.STACK, DockItemForm.of(block, 1, 3));
            assertEquals(Form.RING, DockItemForm.of(block, 2, 2));
            assertEquals(Form.RING, DockItemForm.of(block, 4, 3));
            assertEquals(Form.READING_DETAIL, DockItemForm.of(block, 5, 2));
            assertEquals(Form.READING_DETAIL, DockItemForm.of(block, 5, 3));
        }
    }

    /** The clock's table row: 2: time, 4: and date; taller the face, from 4 cells the date, at 5×3 the alarm. */
    @Test public void clockByCellsAndLines() {
        assertEquals(Form.PLAIN, DockItemForm.of(DockBlock.CLOCK, 2, 1));
        assertEquals(Form.PLAIN, DockItemForm.of(DockBlock.CLOCK, 3, 1));
        assertEquals(Form.CLOCK_DATE_LINE, DockItemForm.of(DockBlock.CLOCK, 4, 1));
        assertEquals(Form.CLOCK_FACE, DockItemForm.of(DockBlock.CLOCK, 2, 2));
        assertEquals(Form.CLOCK_FACE, DockItemForm.of(DockBlock.CLOCK, 3, 3));
        assertEquals(Form.CLOCK_FACE_DATE, DockItemForm.of(DockBlock.CLOCK, 4, 2));
        assertEquals(Form.CLOCK_FACE_DATE, DockItemForm.of(DockBlock.CLOCK, 5, 2));
        assertEquals(Form.CLOCK_FACE_DATE, DockItemForm.of(DockBlock.CLOCK, 4, 3));
        assertEquals(Form.CLOCK_FULL, DockItemForm.of(DockBlock.CLOCK, 5, 3));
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

    @Test public void theRestKeepTheirDrawingForNow() {
        assertEquals(Form.PLAIN, DockItemForm.of(DockBlock.MEDIA, 5, 1));
        assertEquals(Form.PLAIN, DockItemForm.of(DockBlock.NOTIFICATIONS, 1, 1));
        assertEquals(Form.PLAIN, DockItemForm.of(DockBlock.TEXT_SIZE, 1, 1));
    }
}
