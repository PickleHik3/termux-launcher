package com.termux.launcherctl;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class LauncherToolRegistryTest {

    private LauncherToolRegistry registry;

    @Before
    public void setUp() {
        LauncherToolRegistry.resetForTesting();
        registry = LauncherToolRegistry.getInstance();
    }

    @Test
    public void agentOnlyTools_haveNoUiMetadata() {
        String[] agentOnly = {"workspace.save", "workspace.load", "workspace.list", "workspace.delete",
            "pane.list", "pane.open", "pane.focus", "pane.close", "pane.write", "pane.read"};
        for (String name : agentOnly) {
            LauncherToolRegistry.ToolMetadata tool = registry.getTool(name);
            assertNotNull(name, tool);
            assertFalse(name, tool.hasUiMetadata());
            assertNull(name, tool.category);
            assertEquals(name, 0, tool.titleRes);
            assertTrue(name, tool.defaultBindings.isEmpty());
        }
    }

    @Test
    public void terminalActions_areRegisteredWithUiMetadata() {
        String[] terminalTools = {"terminal.state", "pane.split", "pane.split_vertical", "pane.split_horizontal",
            "pane.focus_direction", "pane.resize", "pane.kill_focused", "window.new", "window.close",
            "window.next", "window.previous", "session.new", "session.next", "session.previous",
            "session.close_current", "session.browser", "session.panel", "session.clone_current",
            "pane.equalize", "pane.rotate", "pane.next_layout", "pane.toggle_float",
            "terminal.toggle_scratchpad", "workspace.picker", "workspace.save_prompt",
            "extrakeys.edit", "pane.layout", "pane.move_to_edge", "wall.go"};
        for (String name : terminalTools) {
            LauncherToolRegistry.ToolMetadata tool = registry.getTool(name);
            assertNotNull(name, tool);
            assertEquals(name, LauncherToolRegistry.ToolExecutor.TERMINAL, tool.executor);
            assertNotNull(name, tool.category);
            assertTrue(name, tool.hasUiMetadata());
        }
        // Bumped from 60 by pane.rename and pane.rename_prompt, which split the shell rename out of
        // session.rename when the rename vocabulary was straightened out, then by extrakeys.edit,
        // the row editor's in-terminal entry, then by terminal.select_at_cursor and
        // terminal.select_all, which gave selection an entry point outside a long-press, and
        // then by the keyboard layout pair, then by the four keyboard-type and
        // keyboard-visibility tools, and finally by pane.layout, pane.move_to_edge and wall.go,
        // whose one enum argument the palette and the extra-keys picker both offer as a row per
        // value rather than as a prompt, and by app.open_help, the command palette's door to help,
        // and by keyboard.clipboard, the keyboard's clipboard panel on a key or a chord, and by
        // keyboard.toggle_enabled, which turns the keyboard off so a tap no longer raises it, and by
        // voice.dictate, the Dictate key that starts a dictation on any place, and by window.move
        // with its palette pair window.move_left and window.move_right, which reorder the row, and
        // by pane.consume and pane.expel, Niri's column moves on the row, and by minimal.toggle,
        // the palette's door to minimal mode, and by wall.assistant, the Assistant key, and by
        // pane.root_shell and the three device.restart tools, which need root.
        // terminal.font_size_toggle_compact, the font toggle, makes 97. The Terl desktop's 27 (#439:
        // float, full screen, move up and down, tab group, search, edit mode, go to and send to
        // Workspace 1 to 10; round 3: a new full-screen window, split, and the chord table's twenty: the
        // other split, join or leave a column, widths and heights, focus up/down/first/last, the
        // Workspace steps, Workspace 10, pop out, full width, centre; ADR 0050: Auto tile) are listed
        // only with the switch on, and the three pane splits are not (every shell is a window,
        // ADR 0037).
        LauncherToolRegistry.setTerlDesktop(false);
        assertEquals(97, registry.getUiTools().size());
        assertEquals(152, registry.getUiTools(true).size());
        // window.new_left is retired like the splits: in no list, yet it still resolves by name.
        assertTrue(LauncherToolRegistry.isRetiredUnderTerl(LauncherToolRegistry.TOOL_WINDOW_NEW_LEFT));
        assertNotNull(registry.getTool(LauncherToolRegistry.TOOL_WINDOW_NEW_LEFT));
        for (LauncherToolRegistry.ToolMetadata tool : registry.getUiTools(true))
            assertFalse(tool.name, LauncherToolRegistry.TOOL_WINDOW_NEW_LEFT.equals(tool.name));
        for (LauncherToolRegistry.ToolMetadata tool : registry.getUiTools())
            assertFalse(tool.name, LauncherToolRegistry.isTerlOnlyTool(tool.name));
        for (java.util.List<LauncherToolRegistry.ToolMetadata> group : registry.getUiToolsByCategory().values())
            for (LauncherToolRegistry.ToolMetadata tool : group)
                assertFalse(tool.name, LauncherToolRegistry.isTerlOnlyTool(tool.name));
        LauncherToolRegistry.setTerlDesktop(true);
        try {
            assertEquals(152, registry.getUiTools().size());
            for (java.util.List<LauncherToolRegistry.ToolMetadata> group : registry.getUiToolsByCategory().values())
                for (LauncherToolRegistry.ToolMetadata tool : group)
                    assertFalse(tool.name, LauncherToolRegistry.isRetiredUnderTerl(tool.name));
        } finally {
            LauncherToolRegistry.setTerlDesktop(false);
        }
    }

    @Test
    public void windowMove_isRemoteAndItsOneStepPairIsThePalettes() {
        LauncherToolRegistry.ToolMetadata move = registry.getTool("window.move");
        assertNotNull(move);
        assertEquals("to", move.schema.optJSONArray("required").optString(0));
        // Titled like every action ("Move window to…"); its one free-text argument is what the
        // palette's argument row asks for.
        assertEquals(com.termux.R.string.tool_window_move, move.titleRes);
        for (String name : new String[]{"window.move", "window.move_left", "window.move_right"}) {
            LauncherToolRegistry.ToolMetadata tool = registry.getTool(name);
            assertNotNull(name, tool);
            assertEquals(name, LauncherToolRegistry.ToolExecutor.TERMINAL, tool.executor);
            // Workspace only: Home has no row of windows to reorder.
            assertTrue(name, tool.terminalOnly);
        }
        for (String name : new String[]{"window.move_left", "window.move_right"}) {
            LauncherToolRegistry.ToolMetadata tool = registry.getTool(name);
            assertTrue(name + " needs a titleRes", tool.titleRes != 0);
            assertEquals(name, null, tool.schema.optJSONArray("required"));
        }
    }

    @Test
    public void pageTools_narrateThemselves() {
        // The page slides in; the pill names nothing (it used to read "Go to Widgets" over Home).
        for (String name : new String[] {"wall.go", "wall.widgets", "wall.terminal", "wall.display",
            "wall.assistant"}) {
            LauncherToolRegistry.ToolMetadata tool = registry.getTool(name);
            assertNotNull(name, tool);
            assertEquals(name, LauncherToolRegistry.CATEGORY_WALL, tool.category);
            assertTrue(name + " is self-evident", tool.selfEvident);
        }
    }

    @Test
    public void openingTheAppDrawer_narratesItself() {
        // The drawer coming up is the read-out: an "App drawer" pill over its search field for
        // the length of the hint was clutter over the thing it named (pong, 2026-11-20).
        LauncherToolRegistry.ToolMetadata tool =
            registry.getTool(LauncherToolRegistry.TOOL_APP_OPEN_APP_DRAWER);
        assertNotNull(tool);
        assertTrue(tool.selfEvident);
    }

    @Test
    public void consumeAndExpel_arePlainPaneRowsOnNiriKeys() {
        String[][] tools = {{"pane.consume", "from", "ctrl+alt+,"}, {"pane.expel", "to", "ctrl+alt+."}};
        for (String[] spec : tools) {
            LauncherToolRegistry.ToolMetadata tool = registry.getTool(spec[0]);
            assertNotNull(spec[0], tool);
            assertEquals(spec[0], LauncherToolRegistry.ToolExecutor.TERMINAL, tool.executor);
            assertEquals(spec[0], LauncherToolRegistry.CATEGORY_PANE, tool.category);
            assertTrue(spec[0] + " needs a titleRes", tool.titleRes != 0);
            assertTrue(spec[0], tool.terminalOnly);
            assertTrue(spec[0], tool.selfEvident);
            // The side is optional, right by default, so the palette offers one plain row.
            assertNull(spec[0], tool.schema.optJSONArray("required"));
            JSONObject side = tool.schema.optJSONObject("properties").optJSONObject(spec[1]);
            assertNotNull(spec[0], side);
            assertEquals(spec[0], 2, side.optJSONArray("enum").length());
            assertEquals(spec[0], 1, tool.defaultBindings.size());
            assertEquals(spec[0], spec[2], tool.defaultBindings.get(0).stroke);
        }
    }

    @Test
    public void sessionRenameAtIndex_requiresIndexBeforeNameAndClaimsNoStroke() {
        LauncherToolRegistry.ToolMetadata tool = registry.getTool("session.rename_at_index");
        assertNotNull(tool);

        // Positional invocation fills required arguments in order, so `session.rename_at_index 1
        // work` has to mean session 1 named "work" and not the reverse.
        JSONArray required = tool.schema.optJSONArray("required");
        assertNotNull(required);
        assertEquals(2, required.length());
        assertEquals("index", required.optString(0));
        assertEquals("name", required.optString(1));

        // No default binding: renaming an arbitrary session is a palette action, and Ctrl+Alt+R is
        // already split between the two rename prompts.
        assertTrue(tool.defaultBindings.isEmpty());
        assertEquals(LauncherToolRegistry.ToolExecutor.TERMINAL, tool.executor);
        assertTrue(tool.hasUiMetadata());
    }

    @Test
    public void conditionalBindings_coverTheModeDependentStrokes() {
        // Ctrl+Alt+V is claimed twice under conditions that cannot both hold.
        assertEquals(LauncherToolRegistry.BindingCondition.SPLITS_ON,
            registry.getTool("pane.split_vertical").defaultBindings.get(0).condition);
        assertEquals(LauncherToolRegistry.BindingCondition.SPLITS_OFF,
            registry.getTool("clipboard.paste").defaultBindings.get(0).condition);
        assertEquals("ctrl+alt+v", registry.getTool("clipboard.paste").defaultBindings.get(0).stroke);
        // The desktop terminal paste stroke, unconditional, so a hardware keyboard pastes.
        assertEquals("ctrl+shift+v", registry.getTool("clipboard.paste").defaultBindings.get(1).stroke);
        assertEquals(LauncherToolRegistry.BindingCondition.ALWAYS,
            registry.getTool("clipboard.paste").defaultBindings.get(1).condition);
        // Ctrl+Alt+r renames the window with splits on and the pane with them off; the shifted
        // Ctrl+Alt+R renames the session. Each case names a different thing, so no two of the three
        // rename prompts are ever synonyms.
        assertEquals(LauncherToolRegistry.BindingCondition.SPLITS_ON,
            registry.getTool("window.rename_prompt").defaultBindings.get(0).condition);
        assertEquals("ctrl+alt+r",
            registry.getTool("window.rename_prompt").defaultBindings.get(0).stroke);
        LauncherToolRegistry.ToolMetadata sessionRename = registry.getTool("session.rename_prompt");
        assertEquals(1, sessionRename.defaultBindings.size());
        assertEquals("ctrl+alt+shift+r", sessionRename.defaultBindings.get(0).stroke);
        assertEquals(LauncherToolRegistry.BindingCondition.SPLITS_ON,
            sessionRename.defaultBindings.get(0).condition);
        LauncherToolRegistry.ToolMetadata paneRename = registry.getTool("pane.rename_prompt");
        assertEquals(1, paneRename.defaultBindings.size());
        assertEquals("ctrl+alt+r", paneRename.defaultBindings.get(0).stroke);
        assertEquals(LauncherToolRegistry.BindingCondition.SPLITS_OFF,
            paneRename.defaultBindings.get(0).condition);
    }

    @Test
    public void commandPaletteIsBoundAndPromptVariantsExist() {
        assertEquals("ctrl+alt+shift+p",
            registry.getTool("app.command_palette").defaultBindings.get(0).stroke);
        assertEquals("ctrl+alt+space>p",
            registry.getTool("app.command_palette").defaultBindings.get(1).stroke);
        assertNotNull(registry.getTool("window.rename_prompt"));
        assertNotNull(registry.getTool("session.rename_prompt"));
        assertNotNull(registry.getTool("pane.rename_prompt"));
        // The argument-taking variants remain, for callers that know the name.
        assertNotNull(registry.getTool("window.rename").schema.optJSONArray("required"));
        assertNull(registry.getTool("window.rename_prompt").schema.optJSONArray("required"));
    }

    @Test
    public void uiProjectionCarriesBindingConditions() throws Exception {
        JSONObject ui = registry.getTool("clipboard.paste").toUiJson();
        JSONArray bindings = ui.getJSONArray("defaultBindings");
        assertEquals(2, bindings.length());
        assertEquals("ctrl+alt+v", bindings.getJSONObject(0).getString("stroke"));
        assertEquals("splits-off", bindings.getJSONObject(0).getString("condition"));
        assertEquals("ctrl+shift+v", bindings.getJSONObject(1).getString("stroke"));
        assertEquals("always", bindings.getJSONObject(1).getString("condition"));
    }

    @Test
    public void terminalActions_followRiskConvention() {
        // Navigation is LOW and unconfirmed; spawning a shell is MEDIUM and
        // confirmed; terminating one is HIGH and confirmed.
        String[] navigation = {"terminal.state", "pane.focus_direction", "pane.resize",
            "window.next", "window.previous", "session.next", "session.previous",
            "pane.layout", "pane.equalize", "pane.rotate", "pane.move_to_edge",
            "pane.next_layout", "session.browser", "wall.go"};
        for (String name : navigation) {
            LauncherToolRegistry.ToolMetadata tool = registry.getTool(name);
            assertEquals(name, LauncherToolRegistry.ToolRisk.LOW, tool.risk);
            assertFalse(name, tool.requiresConfirmation);
        }

        String[] spawning = {"pane.split_vertical", "pane.split_horizontal", "window.new", "session.new",
            "session.clone_current"};
        for (String name : spawning) {
            LauncherToolRegistry.ToolMetadata tool = registry.getTool(name);
            assertEquals(name, LauncherToolRegistry.ToolRisk.MEDIUM, tool.risk);
            assertTrue(name, tool.requiresConfirmation);
        }

        String[] terminating = {"pane.kill_focused", "window.close", "session.close_current"};
        for (String name : terminating) {
            LauncherToolRegistry.ToolMetadata tool = registry.getTool(name);
            assertEquals(name, LauncherToolRegistry.ToolRisk.HIGH, tool.risk);
            assertTrue(name, tool.requiresConfirmation);
        }
    }

    @Test
    public void workspaceActions_haveExplicitSchemasAndConservativeRisk() {
        LauncherToolRegistry.ToolMetadata save = registry.getTool("workspace.save");
        LauncherToolRegistry.ToolMetadata load = registry.getTool("workspace.load");
        LauncherToolRegistry.ToolMetadata list = registry.getTool("workspace.list");
        LauncherToolRegistry.ToolMetadata delete = registry.getTool("workspace.delete");
        assertNotNull(save);
        assertNotNull(load);
        assertNotNull(list);
        assertNotNull(delete);
        assertEquals(LauncherToolRegistry.ToolRisk.MEDIUM, save.risk);
        assertEquals(LauncherToolRegistry.ToolRisk.HIGH, load.risk);
        assertEquals(LauncherToolRegistry.ToolRisk.LOW, list.risk);
        assertEquals(LauncherToolRegistry.ToolRisk.HIGH, delete.risk);
        assertTrue(save.requiresConfirmation);
        assertTrue(load.requiresConfirmation);
        assertFalse(list.requiresConfirmation);
        assertTrue(delete.requiresConfirmation);
        assertEquals("name", save.schema.optJSONArray("required").optString(0));
        assertEquals(2, load.schema.optJSONObject("properties")
            .optJSONObject("mode").optJSONArray("enum").length());
    }

    @Test
    public void automaticLayoutActions_haveBoundedSchemasAndUiMetadataWhereUsable() {
        LauncherToolRegistry.ToolMetadata layout = registry.getTool("pane.layout");
        LauncherToolRegistry.ToolMetadata equalize = registry.getTool("pane.equalize");
        LauncherToolRegistry.ToolMetadata rotate = registry.getTool("pane.rotate");
        LauncherToolRegistry.ToolMetadata move = registry.getTool("pane.move_to_edge");
        assertNotNull(layout);
        assertNotNull(equalize);
        assertNotNull(rotate);
        assertNotNull(move);
        assertEquals(7, layout.schema.optJSONObject("properties")
            .optJSONObject("layout").optJSONArray("enum").length());
        assertEquals("layout", layout.schema.optJSONArray("required").optString(0));
        assertEquals(4, move.schema.optJSONObject("properties")
            .optJSONObject("edge").optJSONArray("enum").length());
        assertEquals("edge", move.schema.optJSONArray("required").optString(0));
        // A bounded enum is offerable: both surfaces that bind an action list a row per value,
        // so these two carry UI metadata despite their required argument.
        assertTrue(layout.hasUiMetadata());
        assertTrue(move.hasUiMetadata());
        assertTrue(equalize.hasUiMetadata());
        assertTrue(rotate.hasUiMetadata());
        assertFalse(equalize.requiresConfirmation);
        assertFalse(rotate.requiresConfirmation);

        // next_layout takes no argument, so unlike pane.layout it needs no chosen value on the
        // row that runs it. It is the only layout action bound by default.
        LauncherToolRegistry.ToolMetadata next = registry.getTool("pane.next_layout");
        assertNotNull(next);
        assertTrue(next.hasUiMetadata());
        assertFalse(next.requiresConfirmation);
        assertEquals(0, next.schema.optJSONObject("properties").length());
        assertEquals(1, next.defaultBindings.size());
        assertEquals("ctrl+alt+l", next.defaultBindings.get(0).stroke);
        assertEquals(LauncherToolRegistry.BindingCondition.SPLITS_ON,
            next.defaultBindings.get(0).condition);
        assertTrue(equalize.defaultBindings.isEmpty());
        assertTrue(rotate.defaultBindings.isEmpty());
    }

    /**
     * Two tools may share a stroke only when their conditions cannot both be active — the
     * SPLITS_ON / SPLITS_OFF pairs are deliberate. Anything else means one binding shadows the
     * other and whichever the resolver happens to reach first wins.
     */
    @Test
    public void defaultBindings_neverCollideUnderSimultaneouslyActiveConditions() {
        Map<String, String> claims = new HashMap<>();
        for (LauncherToolRegistry.ToolMetadata tool : registry.getTools()) {
            for (LauncherToolRegistry.Binding binding : tool.defaultBindings) {
                for (LauncherToolRegistry.BindingCondition overlapping
                        : overlappingConditions(binding.condition)) {
                    String key = binding.stroke + "@" + overlapping;
                    String previous = claims.get(key);
                    assertNull(binding.stroke + " is claimed by both " + previous + " and "
                        + tool.name + " while " + overlapping + " is active", previous);
                }
                claims.put(binding.stroke + "@" + binding.condition, tool.name);
            }
        }
    }

    private static List<LauncherToolRegistry.BindingCondition> overlappingConditions(
            LauncherToolRegistry.BindingCondition condition) {
        if (condition == LauncherToolRegistry.BindingCondition.ALWAYS) {
            return Arrays.asList(LauncherToolRegistry.BindingCondition.ALWAYS,
                LauncherToolRegistry.BindingCondition.SPLITS_ON,
                LauncherToolRegistry.BindingCondition.SPLITS_OFF);
        }
        return Arrays.asList(condition, LauncherToolRegistry.BindingCondition.ALWAYS);
    }

    @Test
    public void paletteVisibleTools_haveTitleResources() {
        // A titleRes is what marks a tool user-facing. terminal.state is an
        // introspection tool and must stay out of the palette.
        String[] userFacing = {"pane.split_vertical", "pane.split_horizontal", "pane.focus_direction",
            "pane.resize", "pane.kill_focused", "window.new", "window.close", "window.next",
            "window.previous", "session.new", "session.next", "session.previous",
            "session.close_current", "session.browser", "session.clone_current"};
        for (String name : userFacing) {
            assertTrue(name + " needs a titleRes", registry.getTool(name).titleRes != 0);
        }
        assertEquals(0, registry.getTool("terminal.state").titleRes);
    }

    @Test
    public void toolsWithRequiredArguments_areKeyboardOnly() {
        // The palette cannot prompt for arguments, so anything with a required
        // field must be reachable another way (a directional keybind).
        for (String name : new String[]{"pane.focus_direction", "pane.resize"}) {
            LauncherToolRegistry.ToolMetadata tool = registry.getTool(name);
            assertNotNull(tool.schema.optJSONArray("required"));
            assertFalse(name + " must keep a binding", tool.defaultBindings.isEmpty());
        }
    }

    /** Test double for availability predicates. */
    private static LauncherToolRegistry.ActionContext context(boolean splits, boolean session) {
        return context(splits, session, false);
    }

    private static LauncherToolRegistry.ActionContext context(boolean splits, boolean session,
                                                             boolean selection) {
        return context(splits, session, selection, false);
    }

    private static LauncherToolRegistry.ActionContext context(boolean splits, boolean session,
                                                             boolean selection,
                                                             boolean inAppKeyboard) {
        return new LauncherToolRegistry.ActionContext() {
            @Override public boolean isSplitPanesEnabled() { return splits; }
            @Override public boolean hasCurrentSession() { return session; }
            @Override public boolean hasSelectedText() { return selection; }
            @Override public boolean isInAppKeyboardEnabled() { return inAppKeyboard; }
        };
    }

    @Test
    public void terminalViewActions_areRegistered() {
        String[] viewActions = {"terminal.toggle_soft_keyboard", "terminal.toggle_toolbar",
            "terminal.font_size_increase", "terminal.font_size_decrease",
            "terminal.font_size_toggle_compact", "terminal.select_url",
            "terminal.hints", "terminal.search_scrollback",
            "terminal.share_transcript", "clipboard.paste"};
        for (String name : viewActions) {
            LauncherToolRegistry.ToolMetadata tool = registry.getTool(name);
            assertNotNull(name, tool);
            assertEquals(name, LauncherToolRegistry.ToolExecutor.TERMINAL, tool.executor);
            assertTrue(name + " needs a titleRes", tool.titleRes != 0);
            assertNotNull(name, tool.availability);
        }
        assertEquals("clipboard", registry.getTool("clipboard.paste").category);
        assertEquals("terminal", registry.getTool("terminal.select_url").category);
        assertEquals("terminal", registry.getTool("terminal.hints").category);
        assertEquals("terminal", registry.getTool("terminal.search_scrollback").category);
    }

    @Test
    public void dataEgressActions_areConfirmed() {
        // Sharing sends scrollback to another app; pasting writes clipboard text
        // into a live shell. Both must be confirmed.
        for (String name : new String[]{"terminal.share_transcript", "clipboard.paste"}) {
            LauncherToolRegistry.ToolMetadata tool = registry.getTool(name);
            assertEquals(name, LauncherToolRegistry.ToolRisk.MEDIUM, tool.risk);
            assertTrue(name + " must require confirmation", tool.requiresConfirmation);
        }
    }

    @Test
    public void splitDependentActions_areUnavailableWithoutSplits() {
        LauncherToolRegistry.ActionContext off = context(false, true);
        LauncherToolRegistry.ActionContext on = context(true, true);
        String[] needSplits = {"pane.split_vertical", "pane.split_horizontal", "pane.focus_direction",
            "pane.resize", "window.new", "window.close", "window.next", "window.previous"};
        for (String name : needSplits) {
            LauncherToolRegistry.ToolMetadata tool = registry.getTool(name);
            assertFalse(name + " must be unavailable in compatibility mode",
                tool.availabilityIn(off).available);
            assertTrue(name + " needs a reason string", tool.availabilityIn(off).reasonRes != 0);
            assertTrue(name + " must be available with splits on", tool.availabilityIn(on).available);
        }
    }

    @Test
    public void rootShell_isAPaneToolThatNeedsRoot() {
        LauncherToolRegistry.ToolMetadata tool = registry.getTool("pane.root_shell");
        assertNotNull(tool);
        assertEquals("pane", tool.category);
        assertEquals(LauncherToolRegistry.ToolRisk.MEDIUM, tool.risk);
        assertFalse(tool.requiresConfirmation);
        assertTrue(tool.defaultBindings.isEmpty());
        assertTrue(tool.titleRes != 0);
        LauncherToolRegistry.Availability noRoot = tool.availabilityIn(context(true, true));
        assertFalse("no root shell without root", noRoot.available);
        assertTrue(noRoot.reasonRes != 0);
    }

    @Test
    public void restartTools_areConfirmedUnboundAndNeedRoot() {
        for (String name : new String[]{"device.restart", "device.restart_recovery",
                "device.restart_bootloader"}) {
            LauncherToolRegistry.ToolMetadata tool = registry.getTool(name);
            assertNotNull(name, tool);
            assertTrue(name, tool.requiresConfirmation);
            assertEquals(name, LauncherToolRegistry.ToolRisk.HIGH, tool.risk);
            assertTrue(name + " has no default key", tool.defaultBindings.isEmpty());
            assertFalse(name + " needs root", tool.availabilityIn(context(true, true)).available);
        }
    }

    @Test
    public void sessionDependentActions_areUnavailableWithoutSession() {
        LauncherToolRegistry.ActionContext none = context(true, false);
        LauncherToolRegistry.ActionContext present = context(true, true);
        String[] needSession = {"pane.kill_focused", "session.close_current",
            "terminal.toggle_soft_keyboard", "terminal.select_url", "terminal.hints",
            "terminal.search_scrollback", "terminal.share_transcript",
            "clipboard.paste"};
        for (String name : needSession) {
            LauncherToolRegistry.ToolMetadata tool = registry.getTool(name);
            assertFalse(name + " must be unavailable without a session",
                tool.availabilityIn(none).available);
            assertTrue(name + " must be available with a session",
                tool.availabilityIn(present).available);
        }
    }

    @Test
    public void toolsWithoutPredicate_areAlwaysAvailable() {
        // Non-UI tools carry no predicate and must not be gated.
        LauncherToolRegistry.ToolMetadata tool = registry.getTool("workspace.list");
        assertNull(tool.availability);
        assertTrue(tool.availabilityIn(context(false, false)).available);
        assertEquals(0, tool.availabilityIn(context(false, false)).reasonRes);
    }

    @Test
    public void availabilityIsEvaluatedPerCall_notAtRegistration() {
        LauncherToolRegistry.ToolMetadata tool = registry.getTool("window.new");
        assertTrue(tool.availabilityIn(context(true, true)).available);
        assertFalse(tool.availabilityIn(context(false, true)).available);
        assertTrue(tool.availabilityIn(context(true, true)).available);
    }

    @Test
    public void argumentTakingActions_areRegisteredAndKeyboardOrRemoteOnly() {
        // window.select / window.rename / session.rename all need a value the
        // palette cannot prompt for, so they must declare it required.
        for (String name : new String[]{"window.select", "window.rename", "session.rename"}) {
            LauncherToolRegistry.ToolMetadata tool = registry.getTool(name);
            assertNotNull(name, tool);
            assertEquals(name, LauncherToolRegistry.ToolExecutor.TERMINAL, tool.executor);
            assertNotNull(name + " must declare a required argument",
                tool.schema.optJSONArray("required"));
            assertTrue(name + " needs a titleRes", tool.titleRes != 0);
        }
        assertEquals("index",
            registry.getTool("window.select").schema.optJSONArray("required").optString(0));
        assertEquals("name",
            registry.getTool("window.rename").schema.optJSONArray("required").optString(0));
        assertEquals("name",
            registry.getTool("session.rename").schema.optJSONArray("required").optString(0));
    }

    @Test
    public void resetTerminal_isConfirmedAndTakesNoArguments() {
        LauncherToolRegistry.ToolMetadata tool = registry.getTool("terminal.reset");
        assertNotNull(tool);
        assertEquals(LauncherToolRegistry.ToolRisk.MEDIUM, tool.risk);
        assertTrue(tool.requiresConfirmation);
        assertNull(tool.schema.optJSONArray("required"));
        assertFalse(tool.availabilityIn(context(true, false)).available);
    }

    @Test
    public void appearanceAndAppActions_areRegisteredWithoutSessionRequirement() {
        // These act on the app, not a shell, so they must stay usable with no session.
        String[] appLevel = {"appearance.set_wallpaper", "appearance.toggle_wallpaper",
            "appearance.surface_editor", "app.open_settings", "app.open_look_and_feel",
            "app.open_apps_bar"};
        LauncherToolRegistry.ActionContext noSession = context(false, false);
        for (String name : appLevel) {
            LauncherToolRegistry.ToolMetadata tool = registry.getTool(name);
            assertNotNull(name, tool);
            assertTrue(name + " needs a titleRes", tool.titleRes != 0);
            assertTrue(name + " must not require a session",
                tool.availabilityIn(noSession).available);
            assertNull(name + " takes no arguments", tool.schema.optJSONArray("required"));
        }
        assertEquals("appearance", registry.getTool("appearance.surface_editor").category);
        // The legacy alias still resolves.
        assertEquals("appearance", registry.getTool("appearance.glass_lab").category);
        assertEquals("app", registry.getTool("app.open_settings").category);
    }

    @Test
    public void wallpaperToggle_isConfirmedBecauseItPersists() {
        LauncherToolRegistry.ToolMetadata tool = registry.getTool("appearance.toggle_wallpaper");
        assertEquals(LauncherToolRegistry.ToolRisk.MEDIUM, tool.risk);
        assertTrue(tool.requiresConfirmation);
        // Opening the picker changes nothing by itself.
        assertFalse(registry.getTool("appearance.set_wallpaper").requiresConfirmation);
    }

    @Test
    public void selectionActions_trackTheLiveSelection() {
        for (String name : new String[]{"terminal.share_selected", "clipboard.copy_selected"}) {
            LauncherToolRegistry.ToolMetadata tool = registry.getTool(name);
            assertNotNull(name, tool);
            assertTrue(name + " needs a titleRes", tool.titleRes != 0);
            assertFalse(name + " must be unavailable with no selection",
                tool.availabilityIn(context(true, true, false)).available);
            assertTrue(name + " must be available with a selection",
                tool.availabilityIn(context(true, true, true)).available);
            assertTrue(name + " needs a reason string",
                tool.availabilityIn(context(true, true, false)).reasonRes != 0);
        }
        // Sharing leaves the device; copying stays on it.
        assertTrue(registry.getTool("terminal.share_selected").requiresConfirmation);
        assertFalse(registry.getTool("clipboard.copy_selected").requiresConfirmation);
    }

    @Test
    public void keyboardFormTools_areUserFacingUnboundAndNeedTheInAppKeyboard() {
        // Unbound by default on purpose: the type is a choice most installs make once, and the
        // key is offered on the extra-keys row and in the keyboard's own catalogue instead.
        for (String name : new String[]{"keyboard.cycle_form", "keyboard.set_form",
                "keyboard.show", "keyboard.hide"}) {
            LauncherToolRegistry.ToolMetadata tool = registry.getTool(name);
            assertNotNull(name, tool);
            assertEquals(name, LauncherToolRegistry.CATEGORY_KEYBOARD, tool.category);
            assertTrue(name + " needs a titleRes", tool.titleRes != 0);
            assertTrue(name + " needs a descriptionRes", tool.descriptionRes != 0);
            assertEquals(name, LauncherToolRegistry.ToolRisk.LOW, tool.risk);
            assertFalse(name, tool.requiresConfirmation);
            assertTrue(name + " must stay unbound", tool.defaultBindings.isEmpty());
            assertFalse(name + " needs the in-app keyboard",
                tool.availabilityIn(context(true, true)).available);
            assertTrue(name + " is available with it",
                tool.availabilityIn(context(true, true, false, true)).available);
        }
    }

    @Test
    public void voiceDictate_isUserFacingUnboundAndNeedsNoLauncherKeyboard() {
        LauncherToolRegistry.ToolMetadata tool = registry.getTool("voice.dictate");
        assertNotNull(tool);
        assertEquals(LauncherToolRegistry.CATEGORY_KEYBOARD, tool.category);
        assertTrue(tool.titleRes != 0);
        assertTrue(tool.descriptionRes != 0);
        assertEquals(LauncherToolRegistry.ToolRisk.LOW, tool.risk);
        assertFalse(tool.requiresConfirmation);
        assertTrue(tool.defaultBindings.isEmpty());
        // Home, Display and Android's keyboard are what it is for.
        assertTrue(tool.availabilityIn(context(true, false, false, false)).available);
        // The pill is its readout; naming it in a notice too would be clutter.
        assertTrue(tool.selfEvident);
    }

    @Test
    public void keyboardFormSchemas_constrainTheirValues() {
        JSONObject cycle = registry.getTool("keyboard.cycle_form").schema;
        JSONArray direction = cycle.optJSONObject("properties")
            .optJSONObject("direction").optJSONArray("enum");
        assertEquals(2, direction.length());
        assertNull("a direction-less cycle steps forward", cycle.optJSONArray("required"));

        LauncherToolRegistry.ToolMetadata set = registry.getTool("keyboard.set_form");
        assertEquals("form", set.schema.optJSONArray("required").optString(0));
        assertEquals(3, set.schema.optJSONObject("properties")
            .optJSONObject("form").optJSONArray("enum").length());

        for (String name : new String[]{"keyboard.show", "keyboard.hide"}) {
            JSONObject schema = registry.getTool(name).schema;
            assertNull(name + " asks for nothing", schema.optJSONArray("required"));
            JSONArray source = schema.optJSONObject("properties")
                .optJSONObject("source").optJSONArray("enum");
            assertEquals(name, 2, source.length());
            assertEquals(name, "manual", schema.optJSONObject("properties")
                .optJSONObject("source").optString("default"));
        }
    }

    @Test
    public void killAction_isNotDuplicated() {
        // pane.kill_focused already terminates the focused shell; a separate
        // session.kill would be the same call under a second name.
        assertNotNull(registry.getTool("pane.kill_focused"));
        assertNull(registry.getTool("session.kill"));
    }

    @Test
    public void terminalActions_groupByCategory() {
        java.util.Map<String, List<LauncherToolRegistry.ToolMetadata>> grouped = registry.getUiToolsByCategory();
        assertEquals(10, grouped.size());
        // Exact per-group counts churn with every added action; assert the
        // invariant instead: every grouped tool is a UI tool and vice versa.
        int total = 0;
        for (List<LauncherToolRegistry.ToolMetadata> group : grouped.values()) total += group.size();
        assertEquals(registry.getUiTools().size(), total);
    }

    @Test
    public void directionSchemas_constrainToFourDirections() {
        for (String name : new String[]{"pane.focus_direction", "pane.resize"}) {
            JSONObject schema = registry.getTool(name).schema;
            JSONObject direction = schema.optJSONObject("properties").optJSONObject("direction");
            assertNotNull(name, direction);
            assertEquals(name, 4, direction.optJSONArray("enum").length());
            assertTrue(name, schema.optJSONArray("required").toString().contains("direction"));
        }
    }

    @Test
    public void sessionNewSchema_hasOptionalNameAndFailsafe() {
        JSONObject schema = registry.getTool("session.new").schema;
        JSONObject properties = schema.optJSONObject("properties");
        assertNotNull(properties);
        assertTrue(properties.has("name"));
        assertEquals("boolean", properties.optJSONObject("failsafe").optString("type"));
        assertNull(schema.optJSONArray("required"));
    }

    @Test
    public void terminalStateSchema_canResetPerformanceCounters() {
        JSONObject schema = registry.getTool("terminal.state").schema;
        JSONObject reset = schema.optJSONObject("properties").optJSONObject("resetPerformance");
        assertNotNull(reset);
        assertEquals("boolean", reset.optString("type"));
        assertFalse(reset.optBoolean("default", true));
    }

    @Test
    public void terminalActions_carryDefaultBindings() {
        assertEquals(1, registry.getTool("pane.split_vertical").defaultBindings.size());
        assertEquals("ctrl+alt+v", registry.getTool("pane.split_vertical").defaultBindings.get(0).stroke);
        assertEquals(LauncherToolRegistry.BindingCondition.SPLITS_ON,
            registry.getTool("pane.split_vertical").defaultBindings.get(0).condition);
        assertEquals(4, registry.getTool("pane.focus_direction").defaultBindings.size());
        assertEquals(4, registry.getTool("pane.resize").defaultBindings.size());
        // terminal.state has no keybind today.
        assertTrue(registry.getTool("terminal.state").defaultBindings.isEmpty());
        // Session switching records its legacy letter plus the prefixed down arrow, which means
        // the same thing in both modes now that pane focus sits on the unprefixed Ctrl+Arrow. The
        // space bar swipe is not here: swipes live in the keyboard layout file as tool: keys, not
        // as strokes in this table.
        assertEquals(2, registry.getTool("session.next").defaultBindings.size());
        assertEquals("ctrl+alt+n", registry.getTool("session.next").defaultBindings.get(0).stroke);
        assertEquals(LauncherToolRegistry.BindingCondition.ALWAYS,
            registry.getTool("session.next").defaultBindings.get(0).condition);
        assertEquals("ctrl+alt+down", registry.getTool("session.next").defaultBindings.get(1).stroke);
        assertEquals(LauncherToolRegistry.BindingCondition.ALWAYS,
            registry.getTool("session.next").defaultBindings.get(1).condition);
        // The three navigation levels, each on its own chord: Alt+Arrow inside the window (never
        // Ctrl+Arrow, which is word motion in every line editor), prefixed arrows across windows
        // and sessions, digits for direct picks.
        for (LauncherToolRegistry.Binding binding
                : registry.getTool("pane.focus_direction").defaultBindings)
            assertTrue(binding.stroke, binding.stroke.startsWith("alt+")
                && !binding.stroke.contains("ctrl"));
        assertEquals(9, registry.getTool("window.select").defaultBindings.size());
        assertEquals(18, registry.getTool("session.activate_by_index").defaultBindings.size());
        // No default binding anywhere names a keyboard gesture any more.
        for (LauncherToolRegistry.ToolMetadata tool : registry.getTools())
            for (LauncherToolRegistry.Binding binding : tool.defaultBindings)
                assertFalse(binding.stroke, binding.stroke.contains("kbd:"));
    }

    @Test
    public void uiMetadata_isExposedThroughUiProjection() throws Exception {
        LauncherToolRegistry.ToolMetadata tool = new LauncherToolRegistry.ToolMetadata(
            "pane.split_vertical",
            "Split the focused pane into two side-by-side panes.",
            new JSONObject(),
            LauncherToolRegistry.ToolRisk.LOW,
            false,
            LauncherToolRegistry.ToolExecutor.TERMINAL,
            LauncherToolRegistry.CATEGORY_PANE,
            0x7f0a0001,
            0x7f0a0002,
            LauncherToolRegistry.Binding.all("ctrl+alt+v", "ctrl+alt+shift+v"));

        assertTrue(tool.hasUiMetadata());
        assertEquals("terminal", tool.executor.label);

        JSONObject ui = tool.toUiJson();
        assertEquals("pane", ui.getString("category"));
        assertEquals(0x7f0a0001, ui.getInt("titleRes"));
        assertEquals(0x7f0a0002, ui.getInt("descriptionRes"));
        assertEquals(2, ui.getJSONArray("defaultBindings").length());
        assertEquals("ctrl+alt+v",
            ui.getJSONArray("defaultBindings").getJSONObject(0).getString("stroke"));
    }

    @Test
    public void defaultBindings_areImmutableAndNeverNull() {
        LauncherToolRegistry.ToolMetadata noBindings = new LauncherToolRegistry.ToolMetadata(
            "session.rename", "Rename the current session.", new JSONObject(),
            LauncherToolRegistry.ToolRisk.LOW, false, LauncherToolRegistry.ToolExecutor.TERMINAL,
            LauncherToolRegistry.CATEGORY_SESSION, 0x7f0a0003, 0, null);
        assertNotNull(noBindings.defaultBindings);
        assertTrue(noBindings.defaultBindings.isEmpty());

        List<LauncherToolRegistry.Binding> mutable = new ArrayList<>();
        mutable.add(LauncherToolRegistry.Binding.of("ctrl+alt+r"));
        LauncherToolRegistry.ToolMetadata withBindings = new LauncherToolRegistry.ToolMetadata(
            "window.rename", "Rename the current window.", new JSONObject(),
            LauncherToolRegistry.ToolRisk.LOW, false, LauncherToolRegistry.ToolExecutor.TERMINAL,
            LauncherToolRegistry.CATEGORY_WINDOW, 0x7f0a0004, 0, mutable);
        mutable.add(LauncherToolRegistry.Binding.of("ctrl+alt+shift+r"));
        assertEquals(1, withBindings.defaultBindings.size());
        try {
            withBindings.defaultBindings.add(LauncherToolRegistry.Binding.of("ctrl+alt+q"));
            fail("defaultBindings must be unmodifiable");
        } catch (UnsupportedOperationException expected) {
            // expected
        }
    }

    @Test
    public void terminalExecutor_isRegisteredForHierarchyActions() {
        assertEquals("terminal", LauncherToolRegistry.ToolExecutor.TERMINAL.label);
        for (LauncherToolRegistry.ToolExecutor executor : LauncherToolRegistry.ToolExecutor.values()) {
            assertNotNull(executor.label);
            assertFalse(executor.label.isEmpty());
        }
    }
}
