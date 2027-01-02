package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.launcherctl.LauncherToolRegistry;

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
 * front, a jump row per open window, and the typed-key door.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class CommandPalettePlaceRowsTest {

    private final Context context = RuntimeEnvironment.getApplication();

    /** A host that answers what the rows read and records what they run. */
    private static final class Host implements CommandPaletteTrmxHost {
        boolean home;
        List<Window> windows = new ArrayList<>();
        final List<String> ran = new ArrayList<>();

        @Override public boolean homeInFront() { return home; }
        @NonNull @Override public List<Window> windows() { return windows; }
        @Override public void addWidget() { ran.add("widget"); }
        @Override public void focusWindow(long id) { ran.add("focus " + id); }
    }

    private static List<String> tools(@NonNull List<CommandPaletteFilter.Entry> rows) {
        List<String> out = new ArrayList<>();
        for (CommandPaletteFilter.Entry row : rows) out.add(row.toolName);
        return out;
    }

    @Test
    public void homeOffersAddWidgetAndAJumpRowPerWindow() {
        Host host = new Host();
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
    public void awayFromHomeNoHomeRowIsOffered() {
        Host host = new Host();
        assertTrue(CommandPalettePlaceRows.rows(context, host).isEmpty());
    }

    @Test
    public void eachRowRunsThroughTheHostAndOtherRowsAreHandedOn() {
        Host host = new Host();
        host.home = true;
        host.windows = Arrays.asList(new CommandPaletteTrmxHost.Window(7L, "htop", 1, false));
        for (CommandPaletteFilter.Entry row : CommandPalettePlaceRows.rows(context, host))
            assertTrue(row.toolName, CommandPalettePlaceRows.runHostRow(row, host));
        assertEquals(Arrays.asList("widget", "focus 7"), host.ran);
        CommandPaletteFilter.Entry other = new CommandPaletteFilter.Entry("window.new", "New window",
            "", "window", java.util.Collections.<String>emptyList(), true, null, false,
            LauncherToolRegistry.ToolRisk.LOW, null);
        assertFalse(CommandPalettePlaceRows.runHostRow(other, host));
    }

    @Test
    public void typingOpensOnlyOnHomeWithNothingHoldingTheTyping() {
        assertTrue(CommandPalettePlaceRows.typingOpens(true, false, false, "f"));
        assertFalse("off Home", CommandPalettePlaceRows.typingOpens(false, false, false, "f"));
        assertFalse("already open", CommandPalettePlaceRows.typingOpens(true, true, false, "f"));
        assertFalse("a float types", CommandPalettePlaceRows.typingOpens(true, false, true, "f"));
        assertFalse("a space is the caller's", CommandPalettePlaceRows.typingOpens(true, false, false, " "));
        assertFalse("a control character", CommandPalettePlaceRows.typingOpens(true, false, false, "\t"));
        assertFalse(CommandPalettePlaceRows.typingOpens(true, false, false, null));
    }
}
