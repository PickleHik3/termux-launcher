package com.termux.app.surfaces;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.activities.SettingsBackStackState;

import org.junit.Test;

/** Where the person left the editor, written down and read back. */
public class AppearanceReturnStateTest {

    private static final long NOW = 1_800_000_000_000L;

    @Test
    public void theCardAndThePickersCardComeBack() {
        AppearanceReturnState state = new AppearanceReturnState.Builder(false)
            .card(EditorCard.DOCK).wallpaperSlot("HOME").build(NOW);
        AppearanceReturnState back = AppearanceReturnState.parse(state.serialize());
        assertNotNull(back);
        assertFalse(back.wallpaper);
        assertEquals(EditorCard.DOCK, back.editorCard());
        assertEquals("HOME", back.wallpaperSlot);
        assertEquals(NOW, back.leftAtEpochMs);
        assertFalse(back.pickerIsDoor);
        assertNull(back.wallpaperSide);
        assertEquals(0, back.wallpaperScrollY);
    }

    @Test
    public void theDoorTheSideAndTheScrollComeBack() {
        AppearanceReturnState state = new AppearanceReturnState.Builder(true)
            .card(EditorCard.APPEARANCE).pickerIsDoor(true).wallpaperSide("LIVE", 420).build(NOW);
        AppearanceReturnState back = AppearanceReturnState.parse(state.serialize());
        assertNotNull(back);
        assertTrue(back.wallpaper);
        assertTrue(back.pickerIsDoor);
        assertEquals("LIVE", back.wallpaperSide);
        assertEquals(420, back.wallpaperScrollY);
    }

    @Test
    public void wallpaperScrollCoordinatesRoundTrip() {
        AppearanceReturnState state = new AppearanceReturnState.Builder(true)
            .card(EditorCard.APPEARANCE).wallpaperSide("LIVE", 123_456, 420).build(NOW);
        AppearanceReturnState back = AppearanceReturnState.parse(state.serialize());
        assertNotNull(back);
        assertEquals("a long row's offset is not truncated", 123_456, back.wallpaperScrollX);
        assertEquals(420, back.wallpaperScrollY);
        // State saved before the sideways offset existed carries only the vertical one.
        String yOnly = new AppearanceReturnState.Builder(true).wallpaperSide("LIVE", 420).build(NOW).serialize();
        assertFalse(yOnly.contains("wallpaper_scroll_x"));
        AppearanceReturnState old = AppearanceReturnState.parse(yOnly);
        assertNotNull(old);
        assertEquals(0, old.wallpaperScrollX);
        assertEquals(420, old.wallpaperScrollY);
    }

    @Test
    public void noCardReadsAsNone() {
        AppearanceReturnState state = new AppearanceReturnState.Builder(true)
            .card(null).build(NOW);
        AppearanceReturnState back = AppearanceReturnState.parse(state.serialize());
        assertNotNull(back);
        assertTrue(back.wallpaper);
        assertNull(back.editorCard());
    }

    @Test
    public void thePagesBeforeTheMergeReadAsTheEditor() {
        for (String old : new String[] {"LOOK", "LAYOUT", "ICONS", "OVERVIEW"}) {
            AppearanceReturnState back = AppearanceReturnState.parse(
                "{\"page\":\"" + old + "\",\"target\":\"DOCK\",\"left_at_epoch_ms\":" + NOW + "}");
            assertNotNull(old, back);
            assertFalse(old, back.wallpaper);
            assertNull("an old selection is not a card", back.editorCard());
        }
    }

    @Test
    public void somethingUnreadableIsNothing() {
        assertNull(AppearanceReturnState.parse(null));
        assertNull(AppearanceReturnState.parse(""));
        assertNull(AppearanceReturnState.parse("{not json"));
        assertNull(AppearanceReturnState.parse("{\"page\":\"SOMEWHERE\"}"));
    }

    @Test
    public void itIsKeptForSettingsWindowAndNoLonger() {
        AppearanceReturnState state = new AppearanceReturnState.Builder(false)
            .card(EditorCard.HOME).build(NOW);
        assertTrue(state.isFresh(NOW + 1000));
        assertFalse(state.isFresh(NOW + SettingsBackStackState.RETAIN_WINDOW_MS));
        assertFalse("a clock moved back is not trusted", state.isFresh(NOW - 1000));
        assertNull(AppearanceReturnState.freshFrom(state.serialize(),
            NOW + SettingsBackStackState.RETAIN_WINDOW_MS + 1));
        assertEquals(EditorCard.HOME, AppearanceReturnState.freshFrom(state.serialize(),
            NOW + 5).editorCard());
    }
}
