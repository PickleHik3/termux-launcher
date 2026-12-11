package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.shared.termux.extrakeys.ExtraKeyIcons;

import org.junit.Test;

/** The Bare look's legends and states (design review, 2026-12-03), without pixels. */
public class DockButtonLookTest {

    private static DockButton key(String name) {
        return DockButton.of(DockAct.key(name));
    }

    /** The design boards' legends: title case words, arrows as arrows, no icon for a word. */
    @Test
    public void keysReadAsWords() {
        assertEquals(ExtraKeyIcons.string(ExtraKeyIcons.ARROW_LEFT), DockButtonLook.legend(key("left")));
        assertEquals(ExtraKeyIcons.string(ExtraKeyIcons.ARROW_UP), DockButtonLook.legend(key("up")));
        assertEquals("Esc", DockButtonLook.legend(key("esc")));
        // An alias resolves first.
        assertEquals("Esc", DockButtonLook.legend(key("escape")));
        assertEquals("Tab", DockButtonLook.legend(key("tab")));
        assertEquals("Enter", DockButtonLook.legend(key("enter")));
        assertEquals("Bksp", DockButtonLook.legend(key("bksp")));
        assertEquals("Bksp", DockButtonLook.legend(key("backspace")));
        assertEquals("Del", DockButtonLook.legend(key("del")));
        assertEquals("Ins", DockButtonLook.legend(key("ins")));
        assertEquals("Home", DockButtonLook.legend(key("home")));
        assertEquals("End", DockButtonLook.legend(key("end")));
        assertEquals("PgUp", DockButtonLook.legend(key("pgup")));
        assertEquals("PgDn", DockButtonLook.legend(key("page_down")));
        assertEquals("F1", DockButtonLook.legend(key("f1")));
        assertEquals("F12", DockButtonLook.legend(key("F12")));
        assertEquals(".", DockButtonLook.legend(key(".")));
        assertEquals("Ctrl+C", DockButtonLook.legend(key("ctrl+c")));
        assertEquals("Ctrl+Alt+Del", DockButtonLook.legend(key("ctrl+alt+del")));
        assertEquals("Ctrl", DockButtonLook.legend(DockButton.of(DockAct.modifier("ctrl"))));
        assertEquals("Alt", DockButtonLook.legend(DockButton.of(DockAct.modifier("alt"))));
        assertEquals("Shift", DockButtonLook.legend(DockButton.of(DockAct.modifier("shift"))));
        assertEquals("Fn", DockButtonLook.legend(DockButton.of(DockAct.modifier("fn"))));
        // A button's own label still wins.
        assertEquals("ESC", DockButtonLook.legend(new DockButton(DockAct.key("esc"), null, "ESC", "e")));
    }

    @Test
    public void oneCharacterAndSymbolsAreLargeWordsSmallTextInMonospace() {
        assertEquals(DockButtonLook.Size.SYMBOL, size(key("left")));
        assertEquals(DockButtonLook.Size.SYMBOL, size(key("/")));
        assertEquals(DockButtonLook.Size.WORD, size(key("esc")));
        assertEquals(DockButtonLook.Size.WORD, size(key("ctrl+c")));
        assertEquals(DockButtonLook.Size.TEXT, size(DockButton.of(DockAct.text("git status", true))));
        assertEquals(15.5f, DockButtonLook.sp(DockButtonLook.Size.SYMBOL), 0f);
        assertEquals(12f, DockButtonLook.sp(DockButtonLook.Size.WORD), 0f);
        assertEquals(12.5f, DockButtonLook.sp(DockButtonLook.Size.TEXT), 0f);
    }

    @Test
    public void aButtonsOwnLabelWins() {
        DockButton gs = new DockButton(DockAct.text("git status", true), null, "gs", "gs");
        assertEquals("gs", DockButtonLook.legend(gs));
        assertEquals(DockButtonLook.Size.WORD, DockButtonLook.size(gs, "gs"));
        DockButton labelledApp = new DockButton(DockAct.app("org.example.mail"), null, "M", "m");
        assertEquals(DockButtonLook.Face.LEGEND, DockButtonLook.face(labelledApp));
        assertEquals("git status", DockButtonLook.legend(DockButton.of(DockAct.text("git status", true))));
    }

    @Test
    public void aToolCellDrawsItsLabelAsItsFaceAndKeepsTheToolAndItsGestures() {
        DockAct split = DockAct.action(ControlBarToolOrder.id(ControlBarTool.SPLIT));
        DockButton bare = DockButton.of(split);
        DockButton labelled = bare.withLabel("\uf002");
        assertEquals(null, DockButtonLook.toolCellLabel(bare));
        assertEquals(null, DockButtonLook.toolCellLabel(bare.withLabel("")));
        assertEquals("\uf002", DockButtonLook.toolCellLabel(labelled));
        // Still the tool's button: it stays in the tool cells.
        assertEquals(ControlBarTool.SPLIT, DockButtonLook.toolOf(labelled.tap()));
    }

    @Test
    public void theSecondKeyIsItsDisplayName() {
        assertNull(DockButtonLook.upLegend(key("esc")));
        assertEquals("Tab", DockButtonLook.upLegend(key("esc").withUp(DockAct.key("tab"))));
        assertEquals("F5", DockButtonLook.upLegend(key("f1").withUp(DockAct.key("f5"))));
    }

    @Test
    public void actionsDrawTheToolsGlyphAppsTheirIcon() {
        assertEquals(DockButtonLook.Face.TOOL_GLYPH,
            DockButtonLook.face(DockButton.of(DockAct.action(ControlBarToolOrder.id(ControlBarTool.SPLIT)))));
        assertEquals(ControlBarTool.SPLIT,
            DockButtonLook.toolOf(DockAct.action(ControlBarToolOrder.id(ControlBarTool.SPLIT))));
        assertEquals(DockButtonLook.Face.TOOL_GLYPH, DockButtonLook.face(DockButton.of(DockAct.textField())));
        assertEquals(DockButtonLook.Face.APP_ICON, DockButtonLook.face(DockButton.of(DockAct.app("org.example.mail"))));
        assertEquals(DockButtonLook.Face.LEGEND, DockButtonLook.face(key("esc")));
        // An action with no icon says its title; an unknown id says nothing.
        assertEquals(DockButtonLook.Face.LEGEND, DockButtonLook.face(DockButton.of(DockAct.action("no.such.action"))));
    }

    @Test
    public void modifierStatesPaintTheirPlates() {
        DockButton ctrl = DockButton.of(DockAct.modifier("ctrl"));
        assertEquals(0, DockButtonLook.modifierIndex(ctrl));
        assertEquals(-1, DockButtonLook.modifierIndex(key("esc")));

        DockButtonLook.State armed = DockButtonLook.state(ctrl, DockButtonLook.State.ARMED);
        assertEquals(DockButtonLook.State.ARMED, armed);
        assertEquals(DockButtonLook.Plate.ACCENT_FAINT, DockButtonLook.plate(armed));
        assertEquals(DockButtonLook.Ink.ACCENT, DockButtonLook.ink(armed, false));
        assertFalse(DockButtonLook.underline(armed));

        DockButtonLook.State locked = DockButtonLook.state(ctrl, DockButtonLook.State.LOCKED);
        assertEquals(DockButtonLook.Plate.ACCENT, DockButtonLook.plate(locked));
        assertEquals(DockButtonLook.Ink.ON_ACCENT, DockButtonLook.ink(locked, false));
        assertTrue(DockButtonLook.underline(locked));

        // At rest there is no plate; a key never wears a modifier's state.
        assertEquals(DockButtonLook.State.REST, DockButtonLook.state(ctrl, null));
        assertEquals(DockButtonLook.State.REST, DockButtonLook.state(key("esc"), DockButtonLook.State.LOCKED));
        assertEquals(DockButtonLook.Plate.NONE, DockButtonLook.plate(DockButtonLook.State.REST));
        assertEquals(DockButtonLook.Plate.INK_FAINT, DockButtonLook.plate(DockButtonLook.State.PRESSED));
    }

    @Test
    public void keysWithNoWindowInFrontAreDimmedInPlace() {
        assertTrue(DockButtonLook.dimmed(key("esc"), false));
        assertFalse(DockButtonLook.dimmed(key("esc"), true));
        com.termux.app.controlbar.dock.DockButton display = com.termux.app.controlbar.dock.DockButton.of(
            com.termux.app.controlbar.dock.DockAct.action("wall.display"));
        assertTrue("Go to Display dims with no display open", DockButtonLook.looksDimmed(display, true, false));
        assertFalse(DockButtonLook.looksDimmed(display, true, true));
        assertFalse("its tap still says why", DockButtonLook.dimmed(display, true));
        assertFalse(DockButtonLook.looksDimmed(key("esc"), true, false));
        assertFalse(DockButtonLook.dimmed(
            DockButton.of(DockAct.action(ControlBarToolOrder.id(ControlBarTool.SPLIT))), false));
        assertEquals(DockButtonLook.Ink.DIM, DockButtonLook.ink(DockButtonLook.State.REST, true));
        assertEquals(DockButtonLook.Ink.INK, DockButtonLook.ink(DockButtonLook.State.REST, false));
        assertEquals(0.45f, DockButtonLook.DIM_INK, 0f);
    }

    private static DockButtonLook.Size size(DockButton button) {
        return DockButtonLook.size(button, DockButtonLook.legend(button));
    }

    @Test
    public void aKeySequenceReadsItsPartsJoinedBySpaces() {
        DockButton seq = DockButton.of(DockAct.keys(java.util.Arrays.asList("ctrl+b", "d")));
        assertEquals("Ctrl+B d", DockButtonLook.legend(seq));
        assertEquals("Go", DockButtonLook.legend(seq.withLabel("Go")));
    }

    /** A tool tap with a launcher action up: the up legend is a glyph or nothing, never an id. */
    @Test
    public void upActionNeverShowsItsId() {
        DockButton button = DockButton.of(DockAct.action("keyboard")).withUp(DockAct.action("window.new"));
        assertNull(DockButtonLook.upLegend(button));
        DockButton tool = DockButton.of(DockAct.key("esc")).withUp(DockAct.action("search"));
        assertNull(DockButtonLook.upLegend(tool));
        assertTrue(DockButtonLook.upIcon(tool) != 0);
    }

    /** No launcher action the picker offers has its id as a legend, up legend or spoken fallback. */
    @Test
    public void noActionIdIsALegend() {
        java.util.List<String> ids = new java.util.ArrayList<>(
            com.termux.app.controlbar.dock.DockNames.INSTANCE.actionIds());
        ids.addAll(DockAct.TOOL_ACTIONS);
        for (String id : ids) {
            if (!DockAct.isWord(id)) continue;
            DockAct act = DockAct.action(id);
            assertFalse(id, id.equals(DockButtonLook.legend(act)));
            assertFalse(id, id.equals(DockButtonLook.legend(DockButton.of(act))));
            assertFalse(id, id.equals(DockButtonLook.upLegend(DockButton.of(DockAct.key("esc")).withUp(act))));
        }
    }
}
