package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import androidx.annotation.NonNull;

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
 * front, v1's wall rows only off Terl, a jump row per open window, and the typed-key door.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class CommandPalettePlaceRowsTest {

    private final Context context = RuntimeEnvironment.getApplication();

    /** A host that answers what the rows read and records what they run. */
    private static final class Host implements CommandPaletteTerlHost {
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
    public void underTerlHomeOffersOnlyAddWidgetAndAJumpRowPerWindow() {
        Host host = new Host();
        host.desktop = true;
        host.home = true;
        host.windows = Arrays.asList(new CommandPaletteTerlHost.Window(7L, "htop", 1, false),
            new CommandPaletteTerlHost.Window(9L, "Display", 2, true));
        List<CommandPaletteFilter.Entry> rows = CommandPalettePlaceRows.rows(context, host);
        assertEquals(Arrays.asList(CommandPalettePlaceRows.TOOL_ADD_WIDGET,
                CommandPalettePlaceRows.TOOL_FOCUS_WINDOW, CommandPalettePlaceRows.TOOL_FOCUS_WINDOW),
            tools(rows));
        assertEquals("htop", rows.get(1).title);
        assertEquals(CommandPalettePlaceRows.CATEGORY_WINDOWS, rows.get(1).category);
        assertTrue(rows.get(2).subtitle.contains("2"));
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
        host.windows = Arrays.asList(new CommandPaletteTerlHost.Window(7L, "htop", 1, false));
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
        assertTrue("under Terl Home types without always on",
            CommandPalettePlaceRows.typingOpens(true, true, false, false, false, "f"));
        assertFalse("under Terl, still only on Home",
            CommandPalettePlaceRows.typingOpens(true, false, false, false, false, "f"));
    }
}
