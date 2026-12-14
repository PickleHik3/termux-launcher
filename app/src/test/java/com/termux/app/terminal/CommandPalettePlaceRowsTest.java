package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The palette's rows for the place in front (CommandPalettePlaceRows): Home's while Home is in
 * front, v1's wall rows only off Trmx, a jump row per open window, and the typed-key door.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class CommandPalettePlaceRowsTest {

    private final Context context = RuntimeEnvironment.getApplication();

    /** A host that answers what the rows read and records what they run. */
    private static final class Host implements CommandPaletteTrmxHost {
        boolean desktop;
        boolean home;
        List<Window> windows = new ArrayList<>();
        final List<String> ran = new ArrayList<>();

        @Override public boolean desktopOn() { return desktop; }
        @Override public boolean homeInFront() { return home; }
        @NonNull @Override public List<Window> windows() { return windows; }
        @Override public void openTerminalHere() { ran.add("here"); }
        @Override public void goToTerminal() { ran.add("terminal"); }
        @Override public void minimiseAllFloats() { ran.add("minimise"); }
        @Override public void restoreFloats() { ran.add("restore"); }
        @Override public void addWidget() { ran.add("widget"); }
        @Override public void focusWindow(long id) { ran.add("focus " + id); }
        @Override public void restoreFloat(long id) { ran.add("float " + id); }
    }

    private static List<String> tools(@NonNull List<CommandPaletteFilter.Entry> rows) {
        List<String> out = new ArrayList<>();
        for (CommandPaletteFilter.Entry row : rows) out.add(row.toolName);
        return out;
    }

    @Test
    public void onV1sHomeTheWallsRowsLeadThenAddWidget() {
        Host host = new Host();
        host.home = true;
        assertEquals(Arrays.asList(CommandPalettePlaceRows.TOOL_OPEN_TERMINAL_HERE,
                CommandPalettePlaceRows.TOOL_GO_TO_TERMINAL, CommandPalettePlaceRows.TOOL_MINIMISE_FLOATS,
                CommandPalettePlaceRows.TOOL_RESTORE_FLOATS, CommandPalettePlaceRows.TOOL_ADD_WIDGET),
            tools(CommandPalettePlaceRows.rows(context, host)));
    }

    @Test
    public void underTrmxHomeOffersOnlyAddWidgetAndAJumpRowPerWindow() {
        Host host = new Host();
        host.desktop = true;
        host.home = true;
        host.windows = Arrays.asList(new CommandPaletteTrmxHost.Window(7L, "htop", 1, false),
            new CommandPaletteTrmxHost.Window(9L, "Display", 2, true));
        List<CommandPaletteFilter.Entry> rows = CommandPalettePlaceRows.rows(context, host);
        assertEquals(Arrays.asList(CommandPalettePlaceRows.TOOL_ADD_WIDGET,
                CommandPalettePlaceRows.TOOL_FOCUS_WINDOW, CommandPalettePlaceRows.TOOL_FOCUS_WINDOW),
            tools(rows));
        assertEquals("htop", rows.get(1).title);
        assertEquals(CommandPalettePlaceRows.CATEGORY_WINDOWS, rows.get(1).category);
        assertTrue(rows.get(2).subtitle.contains("2"));
    }

    @Test
    public void onV1TheSessionsWindowsAndAHomeFloatJumpInTheWindowsSection() {
        Host host = new Host();
        host.home = true;
        host.windows = Arrays.asList(
            CommandPaletteTrmxHost.Window.ofSession(3L, "build", 1, true, 0),
            CommandPaletteTrmxHost.Window.ofSession(4L, "Window 2", 2, false, 1),
            CommandPaletteTrmxHost.Window.ofHomeFloat(8L, "notes", 1),
            CommandPaletteTrmxHost.Window.ofHomeFloat(9L, "scratch", -1));
        List<CommandPaletteFilter.Entry> rows = CommandPalettePlaceRows.rows(context, host);
        assertEquals(Arrays.asList("window.select", "window.select",
                CommandPalettePlaceRows.TOOL_RESTORE_FLOAT, CommandPalettePlaceRows.TOOL_RESTORE_FLOAT),
            tools(rows.subList(5, 9)));
        for (CommandPaletteFilter.Entry row : rows.subList(5, 9))
            assertEquals(CommandPalettePlaceRows.CATEGORY_WINDOWS, row.category);
        assertEquals(1, rows.get(6).arguments.optInt("index", -1));
        assertEquals("Window 2", context.getString(R.string.palette_jump_window, 2));
        assertEquals(context.getString(R.string.palette_jump_window_current, 1), rows.get(5).subtitle);
        assertEquals(context.getString(R.string.palette_jump_float_page, 2), rows.get(7).subtitle);
        assertEquals(context.getString(R.string.palette_jump_float), rows.get(8).subtitle);
        assertEquals(9L, rows.get(8).arguments.optLong("window_id", -1));
        host.ran.clear();
        assertTrue(CommandPalettePlaceRows.runHostRow(rows.get(7), host));
        assertEquals(Arrays.asList("float 8"), host.ran);
        assertFalse("window.select goes to the dispatcher",
            CommandPalettePlaceRows.runHostRow(rows.get(5), host));
    }

    @Test
    public void awayFromHomeNoHomeRowIsOffered() {
        Host host = new Host();
        assertTrue(CommandPalettePlaceRows.rows(context, host).isEmpty());
        host.desktop = true;
        assertTrue(CommandPalettePlaceRows.rows(context, host).isEmpty());
    }

    @Test
    public void eachRowRunsThroughTheHostAndOtherRowsAreHandedOn() {
        Host host = new Host();
        host.home = true;
        host.windows = Arrays.asList(new CommandPaletteTrmxHost.Window(7L, "htop", 1, false));
        for (CommandPaletteFilter.Entry row : CommandPalettePlaceRows.rows(context, host))
            assertTrue(row.toolName, CommandPalettePlaceRows.runHostRow(row, host));
        assertEquals(Arrays.asList("here", "terminal", "minimise", "restore", "widget", "focus 7"),
            host.ran);
        CommandPaletteFilter.Entry other = new CommandPaletteFilter.Entry("window.new", "New window",
            "", "window", java.util.Collections.<String>emptyList(), true, null, false,
            com.termux.launcherctl.LauncherToolRegistry.ToolRisk.LOW, null);
        assertFalse(CommandPalettePlaceRows.runHostRow(other, host));
    }

    @Test
    public void typingOpensOnlyOnHomeWithItsKeyboardAlwaysOnAndNothingHoldingTheTyping() {
        assertTrue(CommandPalettePlaceRows.typingOpens(true, true, false, false, "f"));
        assertFalse("off Home", CommandPalettePlaceRows.typingOpens(false, true, false, false, "f"));
        assertFalse("keyboard not always on",
            CommandPalettePlaceRows.typingOpens(true, false, false, false, "f"));
        assertFalse("already open", CommandPalettePlaceRows.typingOpens(true, true, true, false, "f"));
        assertFalse("a float types", CommandPalettePlaceRows.typingOpens(true, true, false, true, "f"));
        assertFalse("a space is the caller's", CommandPalettePlaceRows.typingOpens(true, true, false, false, " "));
        assertFalse("a control character", CommandPalettePlaceRows.typingOpens(true, true, false, false, "\t"));
        assertFalse(CommandPalettePlaceRows.typingOpens(true, true, false, false, null));
        assertTrue("under Trmx Home types without always on",
            CommandPalettePlaceRows.typingOpens(true, true, false, false, false, "f"));
        assertFalse("under Trmx, still only on Home",
            CommandPalettePlaceRows.typingOpens(true, false, false, false, false, "f"));
    }
}
