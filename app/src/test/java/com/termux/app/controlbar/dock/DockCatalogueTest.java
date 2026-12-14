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

    /** A keyboard layout or type is the button's value: carried as the tool key's argument, read back the same. */
    @Test
    public void aValuedButtonCarriesItsValueAsTheToolsArgument() {
        DockCatalogue.Button form = DockCatalogue.ofAction("keyboard.set_form");
        assertNotNull(form);
        assertEquals(DockCatalogue.Value.FORM, form.value);
        assertEquals("keyboard.set_form:form=split", form.carrying("split"));
        assertSame(form, DockCatalogue.ofAction("keyboard.set_form:form=split"));
        assertEquals("split", form.valueIn("keyboard.set_form:form=split"));
        assertNull("no value carried", form.valueIn("keyboard.set_form"));
        assertNotNull(form.defaultValue());
        DockCatalogue.Button layout = DockCatalogue.ofAction("keyboard.select_layout");
        assertNotNull(layout);
        assertEquals(DockCatalogue.Value.LAYOUT, layout.value);
        assertEquals("qwerty", layout.valueIn(layout.carrying("qwerty")));
        assertTrue(DockAct.isWord(layout.carrying("user-my-layout")));
        DockCatalogue.Button plain = DockCatalogue.ofAction("window.new");
        assertNotNull(plain);
        assertNull(plain.argument());
        assertEquals("window.new", plain.carrying("x"));
    }

    /** Where the Dock says it differently from the palette, the catalogue names it. */
    @Test
    public void theDockNamesItsOwnWhereThePaletteDiffers() {
        assertEquals(com.termux.R.string.dock_quick_drawer, DockCatalogue.ofAction("drawer").name);
        assertEquals(com.termux.R.string.dock_name_go_workspace, DockCatalogue.ofAction("wall.terminal").name);
        assertEquals("the registry's title", 0, DockCatalogue.ofAction("window.new").name);
        assertEquals("New window is the plain plus the app uses", com.termux.R.drawable.ic_rl_add,
            DockCatalogue.ofAction("window.new").glyph);
    }

    /**
     * One button opens the command palette: the bar's Search tool, wearing the magnifier. A
     * Command palette placed before, or one a keybinding or the extra keys name, is that button.
     */
    @Test
    public void theCommandPaletteIsTheSearchToolsOneButton() {
        DockCatalogue.Button palette = DockCatalogue.of("action:search");
        assertNotNull(palette);
        assertEquals(com.termux.R.drawable.ic_ms_search, palette.glyph);
        for (DockCatalogue.Button button : DockCatalogue.buttons())
            assertFalse("no second button for the palette", button.id.equals("action:app.command_palette"));
        assertSame(palette, DockCatalogue.of("action:app.command_palette"));
        assertEquals("search", DockAct.action("app.command_palette").value());
        assertEquals("search", DockAct.action("search").value());
    }

    @Test
    public void anOldIdFindsItsSuccessorsButtonAndACutOneFindsNone() {
        assertSame(DockCatalogue.of("action:pane.close_focused"), DockCatalogue.ofAction("window.close"));
        assertSame(DockCatalogue.of("action:pane.go."), DockCatalogue.ofAction("window.go.3"));
        assertNull("Root shell is not offered", DockCatalogue.ofAction("pane.root_shell"));
        assertNull("New pane is Split's", DockCatalogue.ofAction("pane.new"));
        assertNull(DockCatalogue.ofAction("keyboard.show"));
        assertNull(DockCatalogue.ofAction("app.page_switcher"));
        assertNull("the Text field sent nothing", DockCatalogue.of(DockCatalogue.FIELD));
        assertNull(DockCatalogue.ofAction("wall.go:terminal"));
        assertNotNull("a Dock tool", DockCatalogue.of("action:drawer"));
        assertNotNull(DockCatalogue.of("key:esc"));
    }
}
