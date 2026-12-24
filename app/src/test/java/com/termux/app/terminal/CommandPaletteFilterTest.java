package com.termux.app.terminal;

import com.termux.launcherctl.LauncherToolRegistry;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Ranking and filtering behavior for the command palette. */
public class CommandPaletteFilterTest {

    private static CommandPaletteFilter.Entry entry(String tool, String title, String category,
                                                    List<String> bindings) {
        return new CommandPaletteFilter.Entry(tool, title, bindings.isEmpty() ? "" : bindings.get(0),
            category, bindings, true, null, false, LauncherToolRegistry.ToolRisk.LOW);
    }

    private static CommandPaletteFilter.Entry disabled(String tool, String title, String category) {
        return new CommandPaletteFilter.Entry(tool, title, "", category,
            Collections.<String>emptyList(), false, "unavailable", false,
            LauncherToolRegistry.ToolRisk.LOW);
    }

    private static List<CommandPaletteFilter.Entry> sample() {
        return Arrays.asList(
            entry("session.new", "New session", "session", Collections.singletonList("ctrl+alt+shift+c")),
            entry("session.next", "Next session", "session", Collections.<String>emptyList()),
            entry("session.close_current", "Close session", "session", Collections.singletonList("ctrl+alt+shift+x")),
            entry("window.new", "New window", "window", Collections.singletonList("ctrl+alt+c")),
            entry("window.close", "Close window", "window", Collections.singletonList("ctrl+alt+x")),
            entry("pane.split_vertical", "Split pane vertically", "pane", Collections.singletonList("ctrl+alt+v")),
            entry("pane.kill_focused", "Kill focused pane", "pane", Collections.<String>emptyList()));
    }

    private static List<String> titles(List<CommandPaletteFilter.Entry> entries) {
        List<String> out = new ArrayList<>();
        for (CommandPaletteFilter.Entry e : entries) out.add(e.title);
        return out;
    }

    @Test
    public void isSubsequence_behavesAsExpected() {
        assertTrue(CommandPaletteFilter.isSubsequence("kfp", "kill focused pane"));
        assertTrue(CommandPaletteFilter.isSubsequence("nw", "new window"));
        // "wn" matches too: the w of "window" precedes its n.
        assertTrue(CommandPaletteFilter.isSubsequence("wn", "new window"));
        // "dn" cannot: no n follows the d.
        assertFalse(CommandPaletteFilter.isSubsequence("dn", "new window"));
        assertFalse(CommandPaletteFilter.isSubsequence("xyz", "new window"));
    }

    @Test
    public void destructiveClassification_followsRisk() {
        CommandPaletteFilter.Entry high = new CommandPaletteFilter.Entry(
            "window.close", "Close window", "", "window", Collections.<String>emptyList(),
            true, null, true, LauncherToolRegistry.ToolRisk.HIGH);
        CommandPaletteFilter.Entry medium = new CommandPaletteFilter.Entry(
            "window.new", "New window", "", "window", Collections.<String>emptyList(),
            true, null, true, LauncherToolRegistry.ToolRisk.MEDIUM);
        assertTrue(high.isDestructive());
        assertFalse(medium.isDestructive());
    }

    @Test
    public void appRowWithAChordShowsTheChordRatherThanTheAppMarker() {
        // shortcutLabel() checks bindings before falling back to the "app" marker, so putting the
        // resolved stroke in an app row's bindings is the whole of what makes it visible. This is
        // the regression guard on that ordering.
        CommandPaletteFilter.Entry bound = entry("app.launch", "Firefox",
            LauncherToolRegistry.CATEGORY_APPS, Collections.singletonList("ctrl+alt+w"));
        assertEquals("C-A-w", bound.shortcutLabel());

        CommandPaletteFilter.Entry unbound = entry("app.launch", "Firefox",
            LauncherToolRegistry.CATEGORY_APPS, Collections.<String>emptyList());
        assertEquals("app", unbound.shortcutLabel());
    }

    @Test
    public void compactStroke_printsAShiftedLetterAsThatLetterInUpperCase() {
        // The same shorthand the config file accepts for it, so a row and a `map` line read alike.
        assertEquals("C-A-R", CommandPaletteFilter.compactStroke("ctrl+alt+shift+r"));
        assertEquals("C-A-r", CommandPaletteFilter.compactStroke("ctrl+alt+r"));
        // A named key has no shifted spelling, so shift keeps its own segment.
        assertEquals("C-A-S-left", CommandPaletteFilter.compactStroke("ctrl+alt+shift+left"));
        assertEquals("C-A-space>p", CommandPaletteFilter.compactStroke("ctrl+alt+space>p"));
    }
}
