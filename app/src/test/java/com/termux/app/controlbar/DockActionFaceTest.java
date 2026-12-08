package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.launcherctl.LauncherToolRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** What every launcher action looks and is called like on a Dock button (ADR 0051). */
@RunWith(RobolectricTestRunner.class)
public class DockActionFaceTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();

    private static DockButton action(String id) {
        return DockButton.of(DockAct.action(id));
    }

    @Test
    public void anActionWithAnIconDrawsItAndIsSpokenByItsTitle() {
        DockButton button = action("window.new");
        assertTrue(DockActionFace.icon(button.tap()) != 0);
        assertEquals(DockButtonLook.Face.ACTION_ICON, DockButtonLook.face(button));
        String title = ControlBar.actionName(mContext, "window.new");
        assertNotNull(title);
        assertEquals(mContext.getString(LauncherToolRegistry.getInstance().getTool("window.new").titleRes), title);
        assertNotNull(ControlBar.toolGlyph(mContext, button.tap()));
    }

    @Test
    public void theSecondKeyDrawsAnyActionsIconAndNothingWithout() {
        DockButton button = DockButton.of(DockAct.key("esc")).withUp(DockAct.action("window.new"));
        assertTrue(DockButtonLook.upIcon(button) != 0);
        assertNull(DockButtonLook.upLegend(button));
        assertEquals(0, DockButtonLook.upIcon(
            DockButton.of(DockAct.key("esc")).withUp(DockAct.action("no.such.action"))));
    }

    @Test
    public void anActionWithATitleAndNoIconShowsItsTitle() {
        boolean found = false;
        for (LauncherToolRegistry.ToolMetadata tool : LauncherToolRegistry.getInstance().getTools()) {
            if (tool.titleRes == 0 || !DockAct.isWord(tool.name)) continue;
            DockButton button = action(tool.name);
            if (DockButtonLook.toolOf(button.tap()) != null || DockActionFace.icon(button.tap()) != 0) continue;
            assertEquals(DockButtonLook.Face.LEGEND, DockButtonLook.face(button));
            assertEquals(mContext.getString(tool.titleRes), DockButtonLook.legend(mContext, button));
            found = true;
            break;
        }
        assertTrue("an action with a title and no icon", found);
    }

    @Test
    public void iconlessSecondActionShowsItsTitle() {
        for (LauncherToolRegistry.ToolMetadata tool : LauncherToolRegistry.getInstance().getTools()) {
            if (tool.titleRes == 0 || !DockAct.isWord(tool.name)) continue;
            DockAct act = DockAct.action(tool.name);
            if (DockButtonLook.toolOf(act) != null || DockActionFace.icon(act) != 0) continue;
            DockButton button = DockButton.of(DockAct.key("esc")).withUp(act);
            assertEquals(mContext.getString(tool.titleRes), DockButtonLook.upLegend(mContext, button));
            assertEquals(0, DockButtonLook.upIcon(button));
            return;
        }
        org.junit.Assert.fail("an action with a title and no icon");
    }

    @Test
    public void anUnknownIdShowsNothingAndIsSpokenAction() {
        DockButton button = action("no.such.action");
        assertEquals(DockButtonLook.Face.LEGEND, DockButtonLook.face(button));
        assertEquals("", DockButtonLook.legend(mContext, button));
        assertNull(DockActionFace.name(mContext, "no.such.action"));
        assertEquals("Hi", DockButtonLook.legend(mContext, button.withLabel("Hi")));
    }

    @Test
    public void noActionIdIsALegendUpLegendOrSpokenName() {
        for (LauncherToolRegistry.ToolMetadata tool : LauncherToolRegistry.getInstance().getTools()) {
            String id = tool.name;
            if (!DockAct.isWord(id)) continue;
            DockAct act = DockAct.action(id);
            String legend = DockButtonLook.legend(mContext, DockButton.of(act));
            String up = DockButtonLook.upLegend(DockButton.of(DockAct.key("esc")).withUp(act));
            String name = DockActionFace.name(mContext, id);
            assertFalse(id, legend.contains(id));
            assertFalse(id, up != null && up.contains(id));
            assertFalse(id, name != null && name.contains(id));
        }
    }

    @Test
    public void everyActionTheAddSheetOffersHasAGlyphAndNeverFallsBackToText() {
        java.util.List<String> bare = new java.util.ArrayList<>();
        for (String id : com.termux.app.controlbar.dock.DockNames.INSTANCE.actionIds()) {
            if (LauncherToolRegistry.isPaletteOnly(id)) continue;
            // The sheet offers what has a name or a glyph (nothing nameless).
            DockAct act = DockAct.action(id);
            if (ControlBar.actionName(mContext, id) == null && ControlBar.toolGlyph(mContext, act) == null) continue;
            if (DockActionFace.icon(act) == 0) bare.add(id);
        }
        // Glyphless families still owed (window and workspace motion, the Terl desktop's pane
        // actions, numbered); nothing else may be bare.
        java.util.List<String> unexpected = new java.util.ArrayList<>();
        for (String id : bare) {
            if (!id.startsWith("window.") && !id.startsWith("workspace.")
                && !LauncherToolRegistry.isTerlOnlyTool(id) && !"bar.search".equals(id)
                && !"edit_mode.open".equals(id)) unexpected.add(id);
        }
        assertTrue("actions with no glyph: " + unexpected, unexpected.isEmpty());
    }

    /** A number button's face carries its number; an old id says its successor's. */
    @Test
    public void aNumberButtonSaysItsNumber() {
        assertEquals("3", DockButtonDrawer.numberOf(DockAct.action("pane.go.3")));
        assertEquals("12", DockButtonDrawer.numberOf(DockAct.action("workspace.go.12")));
        assertEquals("4", DockButtonDrawer.numberOf(DockAct.action("window.send.4")));
        assertNull(DockButtonDrawer.numberOf(DockAct.action("pane.new")));
        assertNull(DockButtonDrawer.numberOf(DockAct.key("3")));
    }

    /** The Text field wears its own glyph, not the keyboard's. */
    @Test
    public void theTextFieldHasItsOwnGlyph() {
        assertEquals(com.termux.R.drawable.ic_dk_text_field, DockActionFace.icon(DockAct.textField()));
        assertTrue(DockActionFace.icon(DockAct.action("keyboard")) != DockActionFace.icon(DockAct.textField()));
    }
}
