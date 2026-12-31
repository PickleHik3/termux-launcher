package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.DockItemForm.Form;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockLayout;

import org.junit.Test;

/**
 * The sizes of spec dock-item-sizes-and-forms-2026-12-12: an item wears the richest form whose
 * least width in dp it has, whatever share of the line that is.
 */
public class DockItemFormTest {

    private static final DockBlock[] READINGS = {DockBlock.CPU, DockBlock.MEMORY, DockBlock.GPU, DockBlock.BATTERY};

    @Test public void readingsShipFourSizes() {
        for (DockBlock block : READINGS) {
            assertEquals("Value", Form.GLYPH_LINE, DockItemForm.of(block, 41f, 1));
            assertEquals("Meter", Form.METER_LINE, DockItemForm.of(block, 60f, 1));
            assertEquals(Form.METER_LINE, DockItemForm.of(block, 139f, 1));
            assertEquals("History on one line", Form.BARS_LINE, DockItemForm.of(block, 140f, 1));
            assertEquals(Form.STACK, DockItemForm.of(block, 41f, 3));
            assertEquals("Ring", Form.RING, DockItemForm.of(block, 60f, 2));
            assertEquals(Form.RING, DockItemForm.of(block, 139f, 3));
            assertEquals("History", Form.READING_DETAIL, DockItemForm.of(block, 140f, 2));
            assertEquals(Form.READING_DETAIL, DockItemForm.of(block, 400f, 3));
        }
    }

    /** The form follows the room in dp: the same share of a wider screen holds a richer form. */
    @Test public void theSameShareHoldsMoreOnAWiderScreen() {
        int third = DockLayout.UNITS * 3 / 10;
        assertEquals(Form.METER_LINE, DockItemForm.of(DockBlock.CPU, DockItemForm.widthDp(third, 411f), 1));
        assertEquals(Form.BARS_LINE, DockItemForm.of(DockBlock.CPU, DockItemForm.widthDp(third, 800f), 1));
        assertEquals(41.1f, DockItemForm.widthDp(DockLayout.UNITS / 10, 411f), 0.01f);
    }

    /** Only the History sizes read the last minute, and only the processor's reads the hardware for its heat. */
    @Test public void onlyHistoryRunsTheSampler() {
        for (DockBlock block : READINGS) {
            assertFalse(DockItemForm.readsHistory(block, 100f, 1));
            assertFalse(DockItemForm.readsHistory(block, 100f, 3));
            // The battery's History is its level line and its own heat: it runs no sampler.
            assertEquals(block != DockBlock.BATTERY, DockItemForm.readsHistory(block, 160f, 1));
            assertEquals(block != DockBlock.BATTERY, DockItemForm.readsHistory(block, 160f, 2));
            assertEquals(block == DockBlock.CPU, DockItemForm.readsHardware(block, 160f, 2));
            assertFalse(DockItemForm.readsHardware(block, 160f, 1));
        }
        assertFalse(DockItemForm.readsHistory(DockBlock.WEATHER, 300f, 3));
    }

    @Test public void weatherBySize() {
        assertEquals(Form.GLYPH_LINE, DockItemForm.of(DockBlock.WEATHER, 41f, 1));
        assertEquals(Form.GLYPH_LINE, DockItemForm.of(DockBlock.WEATHER, 123f, 1));
        assertEquals(Form.WEATHER_LINE, DockItemForm.of(DockBlock.WEATHER, 150f, 1));
        assertEquals(Form.STACK, DockItemForm.of(DockBlock.WEATHER, 41f, 2));
        assertEquals(Form.BIG_STACK, DockItemForm.of(DockBlock.WEATHER, 82f, 2));
        assertEquals(Form.BIG_STACK, DockItemForm.of(DockBlock.WEATHER, 123f, 3));
        assertEquals(Form.WEATHER_DETAIL, DockItemForm.of(DockBlock.WEATHER, 150f, 2));
        assertEquals(Form.WEATHER_DETAIL, DockItemForm.of(DockBlock.WEATHER, 330f, 2));
        assertEquals("the hours come as soon as the detail fits", Form.WEATHER_HOURS, DockItemForm.of(DockBlock.WEATHER, 150f, 3));
        assertEquals(Form.WEATHER_HOURS, DockItemForm.of(DockBlock.WEATHER, 205f, 3));
    }

    @Test public void clockBySize() {
        assertEquals(Form.PLAIN, DockItemForm.of(DockBlock.CLOCK, 82f, 1));
        assertEquals(Form.PLAIN, DockItemForm.of(DockBlock.CLOCK, 123f, 1));
        assertEquals(Form.CLOCK_DATE_LINE, DockItemForm.of(DockBlock.CLOCK, 150f, 1));
        assertEquals(Form.CLOCK_FACE, DockItemForm.of(DockBlock.CLOCK, 82f, 2));
        assertEquals(Form.CLOCK_FACE, DockItemForm.of(DockBlock.CLOCK, 123f, 3));
        assertEquals(Form.CLOCK_FACE_DATE, DockItemForm.of(DockBlock.CLOCK, 150f, 2));
        assertEquals(Form.CLOCK_FACE_DATE, DockItemForm.of(DockBlock.CLOCK, 300f, 2));
        assertEquals(Form.CLOCK_FACE_DATE, DockItemForm.of(DockBlock.CLOCK, 150f, 3));
        assertEquals(Form.CLOCK_FULL, DockItemForm.of(DockBlock.CLOCK, 190f, 3));
    }

    /** A face key that names no face, or a default outside the list, leaves the Dock clock blank. */
    @Test public void everyDockClockFaceKeyNamesAFaceAndTheDefaultIsOne() {
        java.util.List<String> keys = com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants
            .TERMUX_APP.TRMX_DOCK_CLOCK_FACES;
        for (String key : keys) {
            org.junit.Assert.assertNotNull(key, com.termux.app.launcher.widget.builtin.ClockFace.fromKey(key));
        }
        assertTrue(keys.contains(com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants
            .TERMUX_APP.DEFAULT_VALUE_TRMX_DOCK_CLOCK_FACE));
    }

    @Test public void nowPlayingBySize() {
        assertEquals(Form.PLAIN, DockItemForm.of(DockBlock.MEDIA, 82f, 1));
        assertEquals(Form.MEDIA_LINE, DockItemForm.of(DockBlock.MEDIA, 110f, 1));
        assertEquals(Form.MEDIA_LINE, DockItemForm.of(DockBlock.MEDIA, 164f, 1));
        assertEquals(Form.MEDIA_LINE_BUTTONS, DockItemForm.of(DockBlock.MEDIA, 190f, 1));
        assertEquals(Form.MEDIA_COVER, DockItemForm.of(DockBlock.MEDIA, 82f, 2));
        assertEquals(Form.MEDIA_COVER, DockItemForm.of(DockBlock.MEDIA, 82f, 3));
        assertEquals(Form.MEDIA_COVER_TITLE, DockItemForm.of(DockBlock.MEDIA, 110f, 2));
        assertEquals(Form.MEDIA_COVER_TITLE, DockItemForm.of(DockBlock.MEDIA, 164f, 3));
        assertEquals(Form.MEDIA_CARD, DockItemForm.of(DockBlock.MEDIA, 190f, 2));
        assertEquals(Form.MEDIA_CARD, DockItemForm.of(DockBlock.MEDIA, 205f, 3));
        assertEquals(Form.MEDIA_CARD, DockItemForm.of(DockBlock.MEDIA, 330f, 2));
        assertEquals(Form.MEDIA_FULL, DockItemForm.of(DockBlock.MEDIA, 230f, 3));
        assertTrue(DockItemForm.isMedia(Form.MEDIA_FULL));
        assertFalse(DockItemForm.isMedia(Form.PLAIN));
    }

    /** The bell, the icon row, the list: the list from two lines, however many more the item stands. */
    @Test public void notificationsBySize() {
        assertEquals(Form.PLAIN, DockItemForm.of(DockBlock.NOTIFICATIONS, 41f, 1));
        assertEquals(Form.NOTE_APPS, DockItemForm.of(DockBlock.NOTIFICATIONS, 60f, 1));
        assertEquals(Form.NOTE_APPS, DockItemForm.of(DockBlock.NOTIFICATIONS, 400f, 1));
        assertEquals(Form.STACK, DockItemForm.of(DockBlock.NOTIFICATIONS, 41f, 2));
        assertEquals(Form.NOTE_APPS, DockItemForm.of(DockBlock.NOTIFICATIONS, 123f, 2));
        assertEquals(Form.NOTE_LIST, DockItemForm.of(DockBlock.NOTIFICATIONS, 150f, 2));
        assertEquals(Form.NOTE_LIST, DockItemForm.of(DockBlock.NOTIFICATIONS, 150f, 3));
        assertFalse("the bell reads no shade", DockItemForm.listsNotes(41f, 1));
        assertFalse(DockItemForm.listsNotes(41f, 3));
        assertTrue(DockItemForm.listsNotes(60f, 1));
        assertTrue(DockItemForm.listsNotes(150f, 2));
    }

    @Test public void nowPlayingWithItsScrollingTitleStandsInAReadingsHeight() {
        com.termux.app.controlbar.dock.MediaLook title = com.termux.app.controlbar.dock.MediaLook.ADDED;
        for (float width : new float[] {40f, 110f, 330f}) {
            assertEquals(Form.MEDIA_TITLE, DockItemForm.of(DockBlock.MEDIA, width, 1, title));
        }
        assertEquals("two lines tall it is as it was", Form.MEDIA_CARD, DockItemForm.of(DockBlock.MEDIA, 190f, 2, title));
        com.termux.app.controlbar.dock.DockItem item =
            com.termux.app.controlbar.dock.DockItem.added(DockBlock.MEDIA, 0, 840);
        assertEquals("what is placed from now on scrolls", title, item.media());
        com.termux.app.controlbar.dock.DockItem clock = com.termux.app.controlbar.dock.DockItem.block(DockBlock.CLOCK, 840, 420);
        assertEquals("no taller than the readings beside it", topDp(clock), topDp(clock, item), 0f);
        assertTrue(topDp(clock, item.withMedia(com.termux.app.controlbar.dock.MediaLook.BUTTONS)) > topDp(clock));
    }

    private static float topDp(com.termux.app.controlbar.dock.DockItem... items) {
        return StatusPlacement.topBarDp(java.util.Collections.singletonList(com.termux.app.controlbar.dock.DockRow.of(
            com.termux.app.controlbar.dock.DockRow.Show.TOP, false, java.util.Arrays.asList(items))));
    }

    /** The Assistant's sign alone on a button's cell; its line, and at two lines and more the larger ones, by how wide it is. */
    @Test public void theAssistantSaysMoreTheMoreRoomItHas() {
        assertEquals(DockItemForm.Form.ASSISTANT_SIGN, DockItemForm.of(DockBlock.ASSISTANT, 55f, 1));
        assertEquals(DockItemForm.Form.ASSISTANT_LINE, DockItemForm.of(DockBlock.ASSISTANT, 138f, 1));
        assertEquals("no wider than a finger: the sign alone", DockItemForm.Form.ASSISTANT_SIGN, DockItemForm.of(DockBlock.ASSISTANT, 55f, 3));
        assertEquals(DockItemForm.Form.ASSISTANT_TALL, DockItemForm.of(DockBlock.ASSISTANT, 112f, 2));
        assertEquals(DockItemForm.Form.ASSISTANT_HALF, DockItemForm.of(DockBlock.ASSISTANT, 190f, 2));
        assertEquals(DockItemForm.Form.ASSISTANT_CARD, DockItemForm.of(DockBlock.ASSISTANT, 380f, 2));
        assertEquals(DockItemForm.Form.ASSISTANT_FULL, DockItemForm.of(DockBlock.ASSISTANT, 380f, 3));
    }
}
