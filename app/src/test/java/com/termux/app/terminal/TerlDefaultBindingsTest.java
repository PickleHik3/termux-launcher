package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.view.KeyEvent;

import com.termux.app.leader.Leader;
import com.termux.launcherctl.TerlDefaultBindings;
import com.termux.launcherctl.LauncherToolRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Terl's default bindings (#439, ADR 0042): the table under each leader, and v1's with the switch off. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class TerlDefaultBindingsTest {

    private static final int SHIFT = KeyEvent.META_SHIFT_ON;
    private static final LauncherToolRegistry.ActionContext CONTEXT =
        new LauncherToolRegistry.ActionContext() {
            @Override public boolean isSplitPanesEnabled() { return true; }
            @Override public boolean hasCurrentSession() { return true; }
            @Override public boolean hasSelectedText() { return false; }
        };

    /** Key code, Shift held, the tool the Terl table binds. */
    private static final Object[][] EXPECTED = {
        // Round 3's table (K1-K10), named as action-set-2026-12-08.md names it.
        {KeyEvent.KEYCODE_ENTER, false, "pane.new"},
        {KeyEvent.KEYCODE_ENTER, true, "window.new"},
        {KeyEvent.KEYCODE_W, false, "pane.close_focused"},
        {KeyEvent.KEYCODE_O, false, "pane.pop_out"},
        {KeyEvent.KEYCODE_DPAD_LEFT, false, "pane.focus_left"},
        {KeyEvent.KEYCODE_DPAD_RIGHT, false, "pane.focus_right"},
        {KeyEvent.KEYCODE_DPAD_UP, false, "pane.focus_up"},
        {KeyEvent.KEYCODE_DPAD_DOWN, false, "pane.focus_down"},
        {KeyEvent.KEYCODE_MOVE_HOME, false, "pane.focus_first"},
        {KeyEvent.KEYCODE_MOVE_END, false, "pane.focus_last"},
        {KeyEvent.KEYCODE_LEFT_BRACKET, false, "window.previous"},
        {KeyEvent.KEYCODE_RIGHT_BRACKET, false, "window.next"},
        {KeyEvent.KEYCODE_DPAD_LEFT, true, "pane.move_left"},
        {KeyEvent.KEYCODE_DPAD_RIGHT, true, "pane.move_right"},
        {KeyEvent.KEYCODE_DPAD_UP, true, "pane.move_up"},
        {KeyEvent.KEYCODE_DPAD_DOWN, true, "pane.move_down"},
        {KeyEvent.KEYCODE_J, false, "pane.split"},
        {KeyEvent.KEYCODE_J, true, "pane.split_other"},
        {KeyEvent.KEYCODE_R, false, "pane.size_next"},
        {KeyEvent.KEYCODE_R, true, "pane.size_previous"},
        {KeyEvent.KEYCODE_MINUS, false, "pane.width_decrease"},
        {KeyEvent.KEYCODE_EQUALS, false, "pane.width_increase"},
        {KeyEvent.KEYCODE_MINUS, true, "pane.height_decrease"},
        {KeyEvent.KEYCODE_EQUALS, true, "pane.height_increase"},
        // ADR 0050, Hyprland's: leader+N Workspace N, leader+Shift+N sends the pane there.
        {KeyEvent.KEYCODE_1, false, "workspace.go.1"},
        {KeyEvent.KEYCODE_9, false, "workspace.go.9"},
        {KeyEvent.KEYCODE_0, false, "workspace.go.10"},
        {KeyEvent.KEYCODE_1, true, "pane.send.1"},
        {KeyEvent.KEYCODE_9, true, "pane.send.9"},
        {KeyEvent.KEYCODE_0, true, "pane.send.10"},
        {KeyEvent.KEYCODE_T, false, "workspace.auto_tile"},
        {KeyEvent.KEYCODE_PAGE_UP, false, "workspace.previous"},
        {KeyEvent.KEYCODE_PAGE_DOWN, false, "workspace.next"},
        {KeyEvent.KEYCODE_V, false, "pane.float"},
        {KeyEvent.KEYCODE_F, false, "pane.fullscreen"},
        {KeyEvent.KEYCODE_F, true, "pane.maximise"},
        {KeyEvent.KEYCODE_G, false, "pane.tab"},
        {KeyEvent.KEYCODE_SPACE, false, "bar.search"},
        {KeyEvent.KEYCODE_P, true, "app.command_palette"},
        {KeyEvent.KEYCODE_TAB, false, "overview.toggle"},
        {KeyEvent.KEYCODE_COMMA, false, "edit_mode.open"},
    };

    @Test
    public void leaderLIsFreeAndWindowNHasNoDefaultChord() {
        // ADR 0050: leader+Alt+N cannot be told from leader+N, so window N keeps no chord.
        TerminalKeyBindingResolver resolver = under("ctrl+alt", null, true);
        assertNull(tool(resolver, KeyEvent.KEYCODE_L, KeyEvent.META_CTRL_ON | KeyEvent.META_ALT_ON));
        for (String tool : TerlDefaultBindings.tools())
            assertFalse(tool, tool.startsWith(LauncherToolRegistry.TOOL_PANE_GO_PREFIX));
    }

    @Test
    public void theAutoTileToggleIsLiveUnderTerl() {
        // ADR 0050: workspace.auto_tile (once workspace.layout.toggle) turns the Workspace's Auto
        // tile on or off.
        assertTrue(LauncherToolRegistry.isTerlOnlyTool(LauncherToolRegistry.TOOL_WORKSPACE_AUTO_TILE));
        assertEquals(LauncherToolRegistry.TOOL_WORKSPACE_AUTO_TILE,
            com.termux.shared.termux.tools.ToolAliases.canonical("workspace.layout.toggle"));
    }

    @Test
    public void qIsNoLongerBoundUnderTerl() {
        // K4: Omarchy's close is W, leader+Q is free for whatever is in front.
        TerminalKeyBindingResolver resolver = under("ctrl+alt", null, true);
        assertNull(tool(resolver, KeyEvent.KEYCODE_Q, KeyEvent.META_CTRL_ON | KeyEvent.META_ALT_ON));
    }

    @Before public void setUp() { TerminalKeyBindingResolver.resetForTesting(); }
    @After public void tearDown() { TerminalKeyBindingResolver.resetForTesting(); }

    private static KeyEvent key(int keyCode, int meta) {
        return new KeyEvent(0, 0, KeyEvent.ACTION_DOWN, keyCode, 0, meta);
    }

    private static TerminalKeyBindingResolver under(String choice, String chord, boolean terl) {
        TerminalKeyBindingResolver.getInstance();
        TerminalKeyBindingResolver.setLeader(Leader.of(choice, chord), terl);
        return TerminalKeyBindingResolver.getInstance();
    }

    private static String tool(TerminalKeyBindingResolver resolver, int keyCode, int meta) {
        TerminalKeyBindingResolver.Match match = resolver.resolve(key(keyCode, meta), CONTEXT);
        return match == null ? null : match.toolName;
    }

    @Test
    public void everyTableToolIsARegistryToolTheSettingsPageLists() {
        for (String tool : TerlDefaultBindings.tools()) {
            LauncherToolRegistry.ToolMetadata metadata = LauncherToolRegistry.getInstance().getTool(tool);
            assertNotNull(tool, metadata);
            assertTrue(tool + " is listed by Settings and the palette", metadata.hasUiMetadata());
        }
    }

    @Test
    public void ctrlAltTypesTheTable() {
        TerminalKeyBindingResolver resolver = under("ctrl+alt", null, true);
        int meta = KeyEvent.META_CTRL_ON | KeyEvent.META_ALT_ON;
        for (Object[] row : EXPECTED)
            assertEquals(row[2].toString(), row[2],
                tool(resolver, (Integer) row[0], meta | ((Boolean) row[1] ? SHIFT : 0)));
        assertTrue(resolver.getConflicts().toString(), resolver.getConflicts().isEmpty());
    }

    @Test
    public void theTerlKeyAsksForTheTable() {
        TerminalKeyBindingResolver resolver = under("terl", null, true);
        for (Object[] row : EXPECTED) {
            TerminalKeyBindingResolver.Step step = resolver.advanceLeaderKey(
                key((Integer) row[0], (Boolean) row[1] ? SHIFT : 0), CONTEXT);
            assertEquals(row[2].toString(), TerminalKeyBindingResolver.Step.Kind.MATCH, step.kind);
            assertEquals(row[2], step.match.toolName);
        }
    }

    @Test
    public void aCustomLeaderTypesTheTableExceptWhatAndroidTakes() {
        // Ctrl+Shift: leader+Space is Ctrl+Shift+Space, which Android takes; leader+Shift+N is
        // the same keys as leader+N, so the sends clash with the goes and the goes keep them.
        TerminalKeyBindingResolver resolver = under("custom", "ctrl+shift", true);
        int meta = KeyEvent.META_CTRL_ON | SHIFT;
        assertEquals("pane.new", tool(resolver, KeyEvent.KEYCODE_ENTER, meta));
        assertEquals("pane.fullscreen", tool(resolver, KeyEvent.KEYCODE_F, meta));
        assertEquals("overview.toggle", tool(resolver, KeyEvent.KEYCODE_TAB, meta));
        assertEquals("workspace.go.3", tool(resolver, KeyEvent.KEYCODE_3, meta));
        assertNull(tool(resolver, KeyEvent.KEYCODE_SPACE, meta));
        assertTrue(resolver.getConflicts().containsKey("ctrl+shift+space"));
    }

    @Test
    public void ctrlAltShiftIsNotAltTabSoOverviewKeepsItsKey() {
        TerminalKeyBindingResolver resolver = under("custom", "ctrl+alt+shift", true);
        int meta = KeyEvent.META_CTRL_ON | KeyEvent.META_ALT_ON | SHIFT;
        assertEquals("overview.toggle", tool(resolver, KeyEvent.KEYCODE_TAB, meta));
        assertEquals("pane.tab", tool(resolver, KeyEvent.KEYCODE_G, meta));
    }

    @Test
    public void aClashIsShownInSettingsAndLeftOutOfTheTable() {
        // Custom Ctrl+Shift: leader+Space is Ctrl+Shift+Space, which Android takes.
        TerminalKeyBindingResolver resolver = under("custom", "ctrl+shift", true);
        TerminalKeyBindingResolver.DroppedDefault dropped = resolver.droppedDefault("bar.search");
        assertNotNull(dropped);
        assertEquals("ctrl+alt+space", dropped.stored);
        assertFalse(dropped.reason.isEmpty());
        assertFalse("the hint card lists only what is bound",
            resolver.holdersByStoredStroke().containsKey("ctrl+alt+space"));
        assertNull(resolver.droppedDefault("window.new"));
    }

    @Test
    public void aPrefixCustomLeaderTypesTheTable() {
        TerminalKeyBindingResolver resolver = under("custom", "ctrl+b", true);
        assertEquals(TerminalKeyBindingResolver.Step.Kind.PENDING,
            resolver.advance(key(KeyEvent.KEYCODE_B, KeyEvent.META_CTRL_ON), CONTEXT).kind);
        TerminalKeyBindingResolver.Step step = resolver.advance(key(KeyEvent.KEYCODE_F, 0), CONTEXT);
        assertEquals("pane.fullscreen", step.match.toolName);
    }

    @Test
    public void v1sTableIsUnchangedWithTheSwitchOff() {
        TerminalKeyBindingResolver resolver = under("terl", null, false);
        int meta = KeyEvent.META_CTRL_ON | KeyEvent.META_ALT_ON;
        assertEquals("pane.split", tool(resolver, KeyEvent.KEYCODE_ENTER, meta));
        assertEquals("window.new", tool(resolver, KeyEvent.KEYCODE_C, meta));
        assertEquals("pane.close_focused", tool(resolver, KeyEvent.KEYCODE_W, meta));
        assertEquals("workspace.next", tool(resolver, KeyEvent.KEYCODE_N, meta));
        assertNull("the Terl-only Float has no v1 chord", tool(resolver, KeyEvent.KEYCODE_F, meta));
        assertNull(tool(resolver, KeyEvent.KEYCODE_Q, meta));
        assertNull(tool(resolver, KeyEvent.KEYCODE_TAB, meta));
    }

    @Test
    public void switchingTheDesktopOnRebuildsEvenWithCtrlAltStored() {
        int meta = KeyEvent.META_CTRL_ON | KeyEvent.META_ALT_ON;
        assertEquals("window.new", tool(under("ctrl+alt", null, false), KeyEvent.KEYCODE_C, meta));
        assertEquals("pane.float", tool(under("ctrl+alt", null, true), KeyEvent.KEYCODE_V, meta));
        assertEquals("window.new", tool(under("ctrl+alt", null, false), KeyEvent.KEYCODE_C, meta));
    }

    @Test
    public void theTerlTableReplacesV1sCtrlAltDefaultsWholly() {
        TerminalKeyBindingResolver resolver = under("ctrl+alt", null, true);
        int meta = KeyEvent.META_CTRL_ON | KeyEvent.META_ALT_ON;
        assertNull("v1's scratchpad is not bound under Terl", tool(resolver, KeyEvent.KEYCODE_GRAVE, meta));
        assertNull(tool(resolver, KeyEvent.KEYCODE_H, meta));
        assertNull("v1's window.new is not bound under Terl", tool(resolver, KeyEvent.KEYCODE_C, meta));
        for (java.util.Map.Entry<String, TerminalKeyBindingResolver.Hint> held
                : resolver.holdersByStoredStroke().entrySet())
            if (held.getKey().startsWith("ctrl+alt+"))
                assertTrue(held.getValue().toolName,
                    TerlDefaultBindings.tools().contains(held.getValue().toolName));
        assertEquals("clipboard.paste", tool(resolver, KeyEvent.KEYCODE_V,
            KeyEvent.META_CTRL_ON | SHIFT));
    }

    @Test
    public void aUsersFileStillAddsToTheTerlTable() {
        under("ctrl+alt", null, true);
        TerminalKeyBindingResolver.installConfigForTesting(TerminalBindingConfig.parse(
            "map ctrl+alt+h terminal.reset\n", LauncherToolRegistry.getInstance(), true));
        TerminalKeyBindingResolver resolver = TerminalKeyBindingResolver.getInstance();
        int meta = KeyEvent.META_CTRL_ON | KeyEvent.META_ALT_ON;
        assertEquals("terminal.reset", tool(resolver, KeyEvent.KEYCODE_H, meta));
        assertEquals("pane.close_focused", tool(resolver, KeyEvent.KEYCODE_W, meta));
    }

    @Test
    public void theTerlToolsAreListedOnlyWhileTheSwitchIsOn() {
        under("ctrl+alt", null, false);
        assertFalse(LauncherToolRegistry.getInstance().getUiTools().stream()
            .anyMatch(t -> t.name.equals("workspace.go.1")));
        under("ctrl+alt", null, true);
        assertTrue(LauncherToolRegistry.getInstance().getUiTools().stream()
            .anyMatch(t -> t.name.equals("workspace.go.1")));
    }

    @Test
    public void theTableFollowsTheRunningDesktopNotTheSwitchAlone() {
        TerminalKeyBindingResolver.getInstance();
        int meta = KeyEvent.META_CTRL_ON | KeyEvent.META_ALT_ON;
        TerminalKeyBindingResolver.setLeader(Leader.CTRL_ALT, true, false);
        assertEquals("window.new", tool(TerminalKeyBindingResolver.getInstance(), KeyEvent.KEYCODE_C, meta));
        TerminalKeyBindingResolver.setLeader(Leader.CTRL_ALT, true, true);
        assertEquals("pane.float", tool(TerminalKeyBindingResolver.getInstance(), KeyEvent.KEYCODE_V, meta));
    }

    @Test
    public void rebindingCloseToAnotherKeyLeavesOnlyThatKeyAndNeverUnmapsV1sDefault() {
        under("ctrl+alt", null, true);
        java.util.List<String> lines = new java.util.ArrayList<>();
        TerminalBindingConfigWriter.Edit moved = TerminalBindingConfigWriter.move(lines,
            "ctrl+alt+k", "pane.close_focused", java.util.Collections.singletonList("ctrl+alt+w"));
        assertTrue(moved.lines.toString(), moved.lines.contains("unmap ctrl+alt+w"));
        TerminalKeyBindingResolver.installConfigForTesting(TerminalBindingConfig.parse(
            String.join("\n", moved.lines), LauncherToolRegistry.getInstance(), true));
        TerminalKeyBindingResolver resolver = TerminalKeyBindingResolver.getInstance();
        int meta = KeyEvent.META_CTRL_ON | KeyEvent.META_ALT_ON;
        assertEquals("pane.close_focused", tool(resolver, KeyEvent.KEYCODE_K, meta));
        assertNull(tool(resolver, KeyEvent.KEYCODE_W, meta));
        // Moving Float off leader+V unmaps the Terl default on that key (the table in force).
        TerminalBindingConfigWriter.Edit float_ = TerminalBindingConfigWriter.move(new java.util.ArrayList<>(),
            "ctrl+alt+j", "pane.float", java.util.Collections.singletonList("ctrl+alt+v"));
        assertTrue(float_.lines.toString(), float_.lines.contains("unmap ctrl+alt+v"));
    }

    @Test
    public void reservationIsOnlyForCustomLeaders() {
        assertNull(TerlDefaultBindings.reservation(Leader.TERL_KEY, "ctrl+alt+tab"));
        assertNull(TerlDefaultBindings.reservation(Leader.CTRL_ALT, "ctrl+alt+tab"));
        assertNull(TerlDefaultBindings.reservation(Leader.CTRL_ALT, "ctrl+alt+space"));
    }
}
