package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.launcherctl.LauncherToolRegistry;
import com.termux.shared.termux.tools.ToolAliases;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

/** The one catalogue of Dock buttons: every button is real, has a face, and shares it with no other. */
public class DockCatalogueTest {

    @Test
    public void everyActionIsOneTheLauncherRunsUnderItsOwnName() {
        LauncherToolRegistry registry = LauncherToolRegistry.getInstance();
        for (DockCatalogue.Button button : DockCatalogue.buttons()) {
            String action = button.action();
            if (action == null || DockAct.isToolAction(action)) continue;
            String id = button.value == DockCatalogue.Value.NUMBER ? action + 1 : action;
            assertEquals(id + " is not an old id", id, ToolAliases.canonical(id));
            assertFalse(id + " is retired", ToolAliases.isRetired(id));
            LauncherToolRegistry.ToolMetadata tool = registry.getTool(id);
            assertNotNull(id + " is a launcher action", tool);
            assertTrue(id + " has a title", tool.titleRes != 0);
            assertFalse(id + " is offered", LauncherToolRegistry.isPaletteOnly(id));
        }
    }

    @Test
    public void everyNumberButtonRunsForEachNumber() {
        LauncherToolRegistry registry = LauncherToolRegistry.getInstance();
        int numbered = 0;
        for (DockCatalogue.Button button : DockCatalogue.buttons()) {
            if (button.value != DockCatalogue.Value.NUMBER) continue;
            numbered++;
            for (int n = 1; n <= DockCatalogue.MAX_NUMBER; n++) {
                assertNotNull(button.action() + n, registry.getTool(button.action() + n));
                assertSame(button, DockCatalogue.ofAction(button.action() + n));
                assertEquals(n, DockCatalogue.numberOf(button.action() + n));
            }
        }
        assertEquals("Go to pane, Go to Workspace, Send pane to Workspace", 3, numbered);
        assertEquals(-1, DockCatalogue.numberOf("pane.new"));
        assertEquals(-1, DockCatalogue.numberOf("pane.go.0"));
    }

    /** A key cap is its own face; everything else draws a glyph, and no two buttons draw the same one. */
    @Test
    public void everyButtonHasAGlyphOfItsOwn() {
        Map<Integer, String> seen = new HashMap<>();
        for (DockCatalogue.Button button : DockCatalogue.buttons()) {
            boolean cap = button.id.startsWith("key:") || button.id.startsWith("mod:");
            if (cap) {
                assertEquals(button.id + " reads by its cap", 0, button.glyph);
                continue;
            }
            assertTrue(button.id + " has a glyph", button.glyph != 0);
            String other = seen.put(button.glyph, button.id);
            assertNull(button.id + " shares its glyph with " + other, other);
        }
    }

    @Test
    public void anOldIdFindsItsSuccessorsButtonAndACutOneFindsNone() {
        assertSame(DockCatalogue.of("action:pane.close_focused"), DockCatalogue.ofAction("window.close"));
        assertSame(DockCatalogue.of("action:pane.go."), DockCatalogue.ofAction("window.go.3"));
        assertNull("Root shell is not offered", DockCatalogue.ofAction("pane.root_shell"));
        assertNull(DockCatalogue.ofAction("wall.go:terminal"));
        assertNotNull("a Dock tool", DockCatalogue.of("action:drawer"));
        assertNotNull(DockCatalogue.of("key:esc"));
    }

    @Test
    public void theOfferedLauncherActionsLeaveTheDocksOwnToolsOut() {
        assertTrue(DockCatalogue.launcherActions().contains("pane.new"));
        assertTrue(DockCatalogue.launcherActions().contains("pane.go.1"));
        assertFalse(DockCatalogue.launcherActions().contains("drawer"));
        assertFalse(DockCatalogue.launcherActions().contains("pane.go."));
    }
}
