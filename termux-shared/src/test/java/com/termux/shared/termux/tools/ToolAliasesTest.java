package com.termux.shared.termux.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Map;

/** The one table of retired action ids (action-set-2026-12-08.md). */
public class ToolAliasesTest {

    @Test
    public void aRetiredIdReadsAsItsSuccessorAndTodaysIdsAsThemselves() {
        assertEquals("pane.width_increase", ToolAliases.canonical("window.wider"));
        assertEquals("pane.height_decrease", ToolAliases.canonical("window.shorter"));
        assertEquals("pane.split", ToolAliases.canonical("pane.split_vertical"));
        assertEquals("workspace.next", ToolAliases.canonical("session.next"));
        assertEquals("overview.toggle", ToolAliases.canonical("app.open_drawer"));
        assertEquals("pane.split", ToolAliases.canonical("pane.split"));
        assertEquals("wall.go", ToolAliases.canonical("wall.go"));
        assertNull(ToolAliases.canonical(null));
    }

    @Test
    public void theNumberedFamiliesMoveToPane() {
        assertEquals("pane.go.3", ToolAliases.canonical("window.go.3"));
        assertEquals("pane.send.10", ToolAliases.canonical("window.send.10"));
        assertEquals("workspace.go.2", ToolAliases.canonical("workspace.go.2"));
    }

    @Test
    public void noSuccessorIsItselfRetired() {
        for (Map.Entry<String, String> entry : ToolAliases.table().entrySet())
            assertFalse(entry.getKey() + " -> " + entry.getValue(), ToolAliases.isRetired(entry.getValue()));
    }

    @Test
    public void aDirectionalToolBecomesItsDirectionsAction() {
        assertEquals("pane.focus_left", ToolAliases.canonical("pane.focus_direction", "left"));
        assertEquals("pane.move_down", ToolAliases.canonical("pane.move_to_edge", "down"));
        assertEquals("pane.width_increase", ToolAliases.canonical("pane.resize", "right"));
        assertEquals("pane.height_increase", ToolAliases.canonical("pane.resize", "up"));
        assertEquals("no direction, no successor", "pane.resize", ToolAliases.canonical("pane.resize", null));
        assertEquals("pane.resize", ToolAliases.canonical("pane.resize", "grow"));
        assertTrue(ToolAliases.isRetired("pane.focus_direction"));
        assertEquals("direction", ToolAliases.directionArgument("pane.focus_direction"));
        assertEquals("edge", ToolAliases.directionArgument("pane.move_to_edge"));
        assertNull(ToolAliases.directionArgument("pane.split"));
    }

    @Test
    public void aKeySpecKeepsItsArgumentsAndLosesAnOldId() {
        assertEquals("tool:pane.split", ToolAliases.canonicalSpec("tool:window.split"));
        assertEquals("tool:pane.float", ToolAliases.canonicalSpec("tool:pane.toggle_float"));
        assertEquals("tool:wall.go:place=terminal", ToolAliases.canonicalSpec("tool:wall.go:place=terminal"));
        assertEquals("tool:pane.focus_up", ToolAliases.canonicalSpec("tool:pane.focus_direction:direction=up"));
        assertEquals("tool:pane.focus_up", ToolAliases.canonicalSpec("tool:pane.focus_direction:up"));
        assertEquals("tool:pane.move_left", ToolAliases.canonicalSpec("tool:pane.move_to_edge:edge=left"));
        assertEquals("ESC", ToolAliases.canonicalSpec("ESC"));
    }
}
