package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

/** What runs in a terminal pane, kept with it so a saved Workspace or a restart starts it again (#366, #367). */
public class PaneProgramTest {

    private static PaneProgram program(String... argv) {
        return PaneProgram.of(Arrays.asList(argv), null, null);
    }

    // ---- the value ------------------------------------------------------------------------------

    @Test
    public void anIdleShellHasNoProgram() {
        assertNull(PaneProgram.of(Collections.<String>emptyList(), null, null));
    }

    @Test
    public void anAgentsConversationIsKeptOnlyWhileThatAgentRuns() {
        PaneProgram claude = PaneProgram.of(Arrays.asList("claude"), "claude", "id-1");
        assertEquals("claude", claude.agent);
        assertEquals("id-1", claude.agentSession);
        PaneProgram other = PaneProgram.of(Arrays.asList("nvim"), "claude", "id-1");
        assertEquals(Arrays.asList("nvim"), other.command);
        assertNull(other.agent);
        assertNull(other.agentSession);
        assertNull(PaneProgram.of(Arrays.asList("claude"), "claude", "bad id").agentSession);
    }

    @Test
    public void aCommandTooLongOrNotPlainTextIsNotKept() {
        List<String> many = new ArrayList<>();
        for (int i = 0; i <= PaneProgram.MAX_ARGUMENTS; i++) many.add("a");
        assertNull(PaneProgram.of(many, null, null));
        assertNull(program("", "x"));
        assertNull(program("nvim", "a\0b"));
        char[] huge = new char[PaneProgram.MAX_LENGTH + 1];
        Arrays.fill(huge, 'a');
        assertNull(program("nvim", new String(huge)));
    }

    // ---- the stack's readings -------------------------------------------------------------------

    @Test
    public void eachReadingReplacesThePanesProgramAndAnIdleOneClearsIt() {
        TilingStack stack = TilingStack.firstStart(1, "/home");
        assertTrue(stack.noteProgram(1, program("htop")));
        assertEquals(program("htop"), stack.pane(1).program());
        assertFalse("the same program again changes nothing", stack.noteProgram(1, program("htop")));
        assertTrue(stack.noteProgram(1, null));
        assertNull(stack.pane(1).program());
    }

    @Test
    public void aRestartedProgramIsKeptUntilTheShellIsSeenRunningSomething() {
        TilingStack stack = TilingStack.firstStart(1, "/home");
        stack.noteProgram(1, program("claude"));
        stack.programStarting(1);
        // The shell reads idle while its login runs, before the program has the terminal.
        assertFalse(stack.noteProgram(1, null));
        assertEquals(program("claude"), stack.pane(1).program());
        assertTrue(stack.noteProgram(1, program("claude", "--resume", "id")));
        assertTrue("from then on an idle shell clears it", stack.noteProgram(1, null));
        assertNull(stack.pane(1).program());
    }

    @Test
    public void onlyATerminalPaneKeepsAProgram() {
        TilingStack stack = TilingStack.firstStart(1, "/home");
        long app = stack.openIn(Place.workspace(1), PaneSpec.linuxApp("org.gimp", "GIMP"), false);
        assertFalse(stack.noteProgram(app, program("gimp")));
        assertNull(stack.pane(app).program());
        assertFalse(stack.noteProgram(99, program("htop")));
    }

    // ---- the saved forms ------------------------------------------------------------------------

    @Test
    public void theProgramAndItsConversationRoundTripThroughTheStacksForm() throws Exception {
        TilingStack stack = TilingStack.firstStart(1, "/proj");
        stack.noteProgram(1, PaneProgram.of(Arrays.asList("claude", "--model", "x"), "claude", "id-1"));
        TilingStack back = TilingStack.fromJson(new JSONObject(stack.toJson().toString()));
        PaneProgram program = back.pane(1).program();
        assertNotNull(program);
        assertEquals(Arrays.asList("claude", "--model", "x"), program.command);
        assertEquals("claude", program.agent);
        assertEquals("id-1", program.agentSession);
    }

    @Test
    public void aFileWrittenBeforeProgramsWereKeptOpensPlainShells() throws Exception {
        TilingStack stack = TilingStack.firstStart(1, "/proj");
        JSONObject json = stack.toJson();
        assertNull(TilingStack.fromJson(json).pane(1).program());
    }

    @Test
    public void aHandEditedProgramIsReadOnlyAsFarAsItIsSound() throws Exception {
        TilingStack stack = TilingStack.firstStart(1, "/proj");
        stack.noteProgram(1, PaneProgram.of(Arrays.asList("claude"), "claude", "id-1"));
        JSONObject json = stack.toJson();
        JSONObject pane = firstPane(json);
        pane.getJSONObject("program").put("session", "x; rm -rf ~");
        PaneProgram read = TilingStack.fromJson(json).pane(1).program();
        assertEquals("the command stays", Arrays.asList("claude"), read.command);
        assertNull("an id that is not a plain id goes", read.agentSession);
        pane.put("program", new JSONObject().put("argv", new JSONArray()));
        assertNull(TilingStack.fromJson(json).pane(1).program());
        pane.put("program", "claude");
        assertNull(TilingStack.fromJson(json).pane(1).program());
    }

    @Test
    public void aSavedWorkspaceKeepsEachPanesProgramAndNamesItsAgents() {
        TilingStack source = TilingStack.empty(1);
        long claude = source.openIn(Place.workspace(1), PaneSpec.shell("/proj"), false);
        long codex = source.openIn(Place.workspace(1), PaneSpec.shell("/proj"), false);
        long again = source.openIn(Place.workspace(1), PaneSpec.shell("/proj"), false);
        long htop = source.openIn(Place.workspace(1), PaneSpec.shell("/proj"), true);
        source.noteProgram(claude, PaneProgram.of(Arrays.asList("claude"), "claude", "id-1"));
        source.noteProgram(codex, program("codex"));
        source.noteProgram(again, program("claude"));
        source.noteProgram(htop, program("htop"));

        SavedWorkspace saved = SavedWorkspace.decode(
            SavedWorkspace.of(source, 1, new HashMap<>()).encode());
        assertNotNull(saved);
        assertEquals(Arrays.asList("claude", "codex"), saved.agents());

        TilingStack target = TilingStack.firstStart(1, "/home");
        SavedWorkspace.Loaded loaded = saved.loadInto(target, "dev");
        assertEquals("id-1", target.pane(loaded.ids.get(claude)).program().agentSession);
        assertEquals(program("htop"), target.pane(loaded.ids.get(htop)).program());
    }

    @Test
    public void theDesktopsOwnFileKeepsPrograms() {
        TilingStack stack = TilingStack.firstStart(1, "/proj");
        stack.noteProgram(1, program("npm", "run", "dev"));
        TilingDesktopStore.Saved saved = TilingDesktopStore.decode(
            TilingDesktopStore.encode(stack, new HashMap<>()));
        assertEquals(program("npm", "run", "dev"), saved.stack.pane(1).program());
    }

    private static JSONObject firstPane(JSONObject stack) throws Exception {
        JSONArray workspaces = stack.getJSONArray("workspaces");
        return workspaces.getJSONObject(0).getJSONArray("groups").getJSONObject(0)
            .getJSONArray("windows").getJSONObject(0);
    }
}
