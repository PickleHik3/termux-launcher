package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.shared.termux.extrakeys.ExtraKeysConstants;
import com.termux.shared.termux.extrakeys.ExtraKeysInfo;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** The old extra keys joining the Terminal layout as rows of buttons. */
@RunWith(RobolectricTestRunner.class)
public class DockExtraKeysImportTest {

    private static final String STOCK =
        "[['ESC','/','-','HOME','UP','END','PGUP'],['TAB','CTRL','ALT','LEFT','DOWN','RIGHT','PGDN']]";

    private static ExtraKeysInfo info(String value) throws Exception {
        return new ExtraKeysInfo(value, "default", ExtraKeysConstants.CONTROL_CHARS_ALIASES);
    }

    private static DockLayouts shipped() {
        return DockLayoutDefaults.shipped(false, false, false);
    }

    private static DockLayout terminal(DockExtraKeysImport.Result result) {
        return result.layouts().of(DockLayoutKind.TERMINAL);
    }

    private static List<DockItem> page(DockLayout layout, int row, int page) {
        return layout.rows().get(row).pages().get(page);
    }

    private static List<String> acts(List<DockItem> items) {
        List<String> out = new ArrayList<>();
        for (DockItem item : items) out.add(item.button().tap().toString());
        return out;
    }

    private static void assertSound(DockLayouts layouts) {
        assertEquals(Collections.emptyList(), DockLimits.all(layouts));
        Map<String, String> lines = DockLayoutText.format(layouts);
        DockLayoutText.Result back = DockLayoutText.parse(lines, null, DockNames.INSTANCE);
        assertTrue(back.problems().toString(), back.ok());
        assertEquals(layouts, back.layouts());
    }

    @Test
    public void stockKeysLandAsTwoAlwaysRowsAfterTheShippedRow() throws Exception {
        DockLayouts before = shipped();
        DockExtraKeysImport.Result result = DockExtraKeysImport.apply(before, info(STOCK), null);
        assertTrue(result.changed());
        assertEquals(14, result.added());
        assertTrue(result.leftOut().isEmpty());
        DockLayout layout = terminal(result);
        assertEquals(3, layout.rows().size());
        assertEquals(before.of(DockLayoutKind.TERMINAL).rows().get(0), layout.rows().get(0));
        for (int r = 1; r <= 2; r++) {
            DockRow row = layout.rows().get(r);
            assertEquals(DockRow.Show.ALWAYS, row.show());
            assertFalse(row.everyPage());
            assertEquals(1, row.pages().size());
            List<DockItem> items = row.pages().get(0);
            assertEquals(7, items.size());
            // The line's units shared evenly over 7 keys: 2520 / 7 = 360 each, none over.
            assertEquals(0, items.get(0).first());
            assertEquals(DockLayout.UNITS / 7, items.get(0).width());
            assertEquals(6 * DockLayout.UNITS / 7, items.get(6).first());
            assertEquals(DockLayout.UNITS, items.get(6).end());
        }
        assertEquals("KEY:esc", acts(page(layout, 1, 0)).get(0));
        assertEquals("MODIFIER:ctrl", acts(page(layout, 2, 0)).get(1));
        assertSound(result.layouts());
    }

    @Test
    public void keysShareTheCellsAndTheOddOneGoesToTheEnd() throws Exception {
        DockExtraKeysImport.Result result = DockExtraKeysImport.apply(shipped(),
            info("[['ESC','TAB','CTRL']]"), null);
        List<DockItem> items = page(terminal(result), 1, 0);
        // The units shared three ways, a third of the line each.
        assertEquals(0, items.get(0).first());
        assertEquals(DockLayout.UNITS / 3, items.get(0).width());
        assertEquals(2 * DockLayout.UNITS / 3, items.get(2).first());
        assertEquals(DockLayout.UNITS, items.get(2).end());
        assertSound(result.layouts());
    }

    @Test
    public void aTwoKeyRowFillsTheGridWithNoGap() throws Exception {
        DockExtraKeysImport.Result result = DockExtraKeysImport.apply(shipped(),
            info("[['ESC','TAB']]"), null);
        List<DockItem> items = page(terminal(result), 1, 0);
        assertEquals(DockLayout.UNITS / 2, items.get(0).width());
        assertEquals(DockLayout.UNITS / 2, items.get(1).first());
    }

    @Test
    public void popupBecomesTheSecondKey() throws Exception {
        DockExtraKeysImport.Result result = DockExtraKeysImport.apply(shipped(),
            info("[[{key: '-', popup: '|'}, ESC]]"), null);
        DockButton button = page(terminal(result), 1, 0).get(0).button();
        assertEquals(DockAct.key("-"), button.tap());
        assertEquals(DockAct.key("|"), button.up());
        assertNotNull(button.name());
        assertEquals(button, result.layouts().buttons().get(button.name()));
        assertSound(result.layouts());
    }

    @Test
    public void aMacroOfModifiersAndOneKeyBecomesANamedCombinationWithItsLabel() throws Exception {
        DockExtraKeysImport.Result result = DockExtraKeysImport.apply(shipped(),
            info("[[{macro: 'CTRL c', display: 'stop'}, {macro: 'CTRL ALT DEL'}]]"), null);
        List<DockItem> items = page(terminal(result), 1, 0);
        DockButton stop = items.get(0).button();
        assertEquals(DockAct.key("ctrl+c"), stop.tap());
        assertEquals("stop", stop.label());
        assertEquals("stop", stop.name());
        assertTrue(DockButton.isValidName(stop.name()));
        // No label, no second key: a bare word says it.
        DockButton chord = items.get(1).button();
        assertEquals(DockAct.key("ctrl+alt+del"), chord.tap());
        assertNull(chord.name());
        assertSound(result.layouts());
    }

    @Test
    public void aStyleGlyphIsNotACustomLabel() throws Exception {
        DockExtraKeysImport.Result result = DockExtraKeysImport.apply(shipped(),
            info("[['LEFT','UP']]"), null);
        for (DockItem item : page(terminal(result), 1, 0)) {
            assertNull(item.button().label());
            assertNull(item.button().name());
        }
    }

    @Test
    public void textKeysAndUppercaseLettersAreTypedText() throws Exception {
        DockExtraKeysImport.Result result = DockExtraKeysImport.apply(shipped(),
            info("[['git','A','-_-', '(']]"), null);
        List<DockItem> items = page(terminal(result), 1, 0);
        assertEquals(DockAct.text("git", false), items.get(0).button().tap());
        assertEquals("git", items.get(0).button().name());
        assertEquals(DockAct.text("A", false), items.get(1).button().tap());
        assertEquals(DockAct.text("-_-", false), items.get(2).button().tap());
        assertEquals(DockAct.text("(", false), items.get(3).button().tap());
        assertEquals(4, new java.util.HashSet<>(Arrays.asList(items.get(0).button().name(),
            items.get(1).button().name(), items.get(2).button().name(),
            items.get(3).button().name())).size());
        assertSound(result.layouts());
    }

    @Test
    public void toolAndSpecialKeysBecomeActionsAndKeysAndTheRestIsListed() throws Exception {
        DockExtraKeysImport.Result result = DockExtraKeysImport.apply(shipped(),
            info("[[KEYBOARD, DRAWER, PASTE, SCROLL, 'tool:pane.split', 'tool:nothing.here',"
                + " 'tool:pane.move_to_edge:edge=left', {key: 'tool:mouse.toggle', display: 'M'}]]"), null);
        List<DockItem> items = page(terminal(result), 1, 0);
        assertEquals(Arrays.asList("ACTION:keyboard", "ACTION:overview.toggle", "KEY:paste", "KEY:scroll",
            "ACTION:pane.split", "ACTION:pane.move_left", "ACTION:mouse.toggle"), acts(items));
        assertEquals(Arrays.asList("tool:nothing.here"), result.leftOut());
        assertEquals(7, result.added());
        assertEquals("M", items.get(6).button().label());
        assertSound(result.layouts());
    }

    @Test
    public void aSequenceMacroIsKeptInOrder() throws Exception {
        DockExtraKeysImport.Result result = DockExtraKeysImport.apply(shipped(),
            info("[[ESC, {macro: 'CTRL f d', display: 'tmux exit'}, {macro: 'CTRL a ENTER b'}, {macro: 'CTRL c'}]]"), null);
        List<DockItem> items = page(terminal(result), 1, 0);
        assertEquals(4, items.size());
        assertEquals(DockAct.keys(Arrays.asList("ctrl+f", "d")), items.get(1).button().tap());
        assertEquals("tmux exit", items.get(1).button().label());
        assertNotNull(items.get(1).button().name());
        assertEquals(DockAct.keys(Arrays.asList("ctrl+a", "enter", "b")), items.get(2).button().tap());
        assertEquals(DockAct.key("ctrl+c"), items.get(3).button().tap());
        assertTrue(result.leftOut().isEmpty());
        assertEquals(4, result.added());
        assertSound(result.layouts());
    }

    @Test
    public void aSequenceMacroAsAPopupIsTheSecondKey() throws Exception {
        DockExtraKeysImport.Result result = DockExtraKeysImport.apply(shipped(),
            info("[[{key: ESC, popup: {macro: 'CTRL f d', display: 'tmux exit'}}]]"), null);
        DockButton button = page(terminal(result), 1, 0).get(0).button();
        assertEquals(DockAct.key("esc"), button.tap());
        assertEquals(DockAct.keys(Arrays.asList("ctrl+f", "d")), button.up());
        assertNotNull(button.name());
        assertTrue(result.leftOut().isEmpty());
        assertSound(result.layouts());
    }

    @Test
    public void rowsBeyondTheRoomContinueOnNextPagesOfTheSameRows() throws Exception {
        // One shipped row leaves room for two more; five old rows make three pages.
        String five = "[[ESC],[TAB],[HOME],[END],[UP]]";
        DockExtraKeysImport.Result result = DockExtraKeysImport.apply(shipped(), info(five), null);
        DockLayout layout = terminal(result);
        assertEquals(3, layout.rows().size());
        assertEquals(3, layout.rows().get(1).pages().size());
        assertEquals(Arrays.asList("KEY:esc"), acts(page(layout, 1, 0)));
        assertEquals(Arrays.asList("KEY:home"), acts(page(layout, 1, 1)));
        assertEquals(Arrays.asList("KEY:up"), acts(page(layout, 1, 2)));
        assertEquals(Arrays.asList("KEY:tab"), acts(page(layout, 2, 0)));
        assertEquals(Arrays.asList("KEY:end"), acts(page(layout, 2, 1)));
        assertTrue(page(layout, 2, 2).isEmpty());
        assertSound(result.layouts());
    }

    @Test
    public void aRowWiderThanTheGridContinuesOnTheNextPage() throws Exception {
        DockExtraKeysImport.Result result = DockExtraKeysImport.apply(shipped(),
            info("[['F1','F2','F3','F4','F5','F6','F7','F8','F9','F10','F11','F12'],[ESC,TAB]]"), null);
        DockLayout layout = terminal(result);
        assertEquals(2, layout.rows().get(1).pages().size());
        assertEquals(10, page(layout, 1, 0).size());
        assertEquals(Arrays.asList("KEY:f11", "KEY:f12"), acts(page(layout, 1, 1)));
        // The other row has nothing on the second page.
        assertEquals(2, page(layout, 2, 0).size());
        assertTrue(page(layout, 2, 1).isEmpty());
        assertSound(result.layouts());
    }

    @Test
    public void theSecondPageFollowsAsFurtherPages() throws Exception {
        DockExtraKeysImport.Result result = DockExtraKeysImport.apply(shipped(),
            info("[[ESC],[TAB]]"), info("[[F1,F2]]"));
        DockLayout layout = terminal(result);
        assertEquals(3, layout.rows().size());
        assertEquals(2, layout.rows().get(1).pages().size());
        assertEquals(Arrays.asList("KEY:f1", "KEY:f2"), acts(page(layout, 1, 1)));
        assertTrue(page(layout, 2, 1).isEmpty());
        assertSound(result.layouts());
    }

    @Test
    public void aSecondPageAloneIsEnough() throws Exception {
        DockExtraKeysImport.Result result = DockExtraKeysImport.apply(shipped(), null, info("[[ESC]]"));
        assertTrue(result.changed());
        assertEquals(1, result.added());
    }

    @Test
    public void rowsAlreadyThereTakeRoomFromTheImport() throws Exception {
        DockLayouts full = shipped();
        DockLayout base = full.of(DockLayoutKind.TERMINAL);
        List<DockRow> rows = new ArrayList<>(base.rows());
        rows.add(DockTestKit.row(DockRow.Show.TYPING, false, DockTestKit.key("esc", 0)));
        full = full.with(DockLayoutKind.TERMINAL, base.withRows(rows));
        // Typing now shows two rows, so one more always row fits.
        DockExtraKeysImport.Result result = DockExtraKeysImport.apply(full, info("[[ESC],[TAB]]"), null);
        assertEquals(3, terminal(result).rows().size());
        assertEquals(2, terminal(result).rows().get(2).pages().size());
        assertSound(result.layouts());
    }

    @Test
    public void noRoomChangesNothingAndSaysSo() throws Exception {
        DockLayouts full = shipped();
        DockLayout base = full.of(DockLayoutKind.TERMINAL);
        List<DockRow> rows = new ArrayList<>(base.rows());
        for (int i = 0; i < 2; i++) rows.add(DockTestKit.row(DockRow.Show.ALWAYS, false, DockTestKit.key("esc", 0)));
        full = full.with(DockLayoutKind.TERMINAL, base.withRows(rows));
        DockExtraKeysImport.Result result = DockExtraKeysImport.apply(full, info(STOCK), null);
        assertFalse(result.changed());
        assertTrue(result.noRoom());
        assertEquals(0, result.added());
        assertEquals(full, result.layouts());
    }

    @Test
    public void nothingToImportChangesNothing() throws Exception {
        DockLayouts before = shipped();
        for (DockExtraKeysImport.Result result : Arrays.asList(
            DockExtraKeysImport.apply(before, null, null),
            DockExtraKeysImport.apply(before, info("[]"), null),
            DockExtraKeysImport.apply(before, info("[[],[]]"), info("[]")),
            DockExtraKeysImport.apply(before, info("[['tool:nothing.here']]"), null))) {
            assertFalse(result.changed());
            assertFalse(result.noRoom());
            assertEquals(before, result.layouts());
        }
    }

    @Test
    public void linkedLinuxAppsStaysLinkedAndHomeIsUntouched() throws Exception {
        // The shipped Linux apps is its own layout, so link it by hand.
        DockLayouts own = shipped();
        DockLayouts before = DockLayouts.linked(own.of(DockLayoutKind.HOME), own.of(DockLayoutKind.TERMINAL));
        DockExtraKeysImport.Result result = DockExtraKeysImport.apply(before, info(STOCK), null);
        assertTrue(result.layouts().isLinked());
        assertEquals(before.of(DockLayoutKind.HOME), result.layouts().of(DockLayoutKind.HOME));
        assertEquals(terminal(result), result.layouts().of(DockLayoutKind.LINUX_APPS));
    }

    @Test
    public void splitLinuxAppsKeepsItsOwnArrangement() throws Exception {
        DockLayouts before = shipped().split();
        DockExtraKeysImport.Result result = DockExtraKeysImport.apply(before, info(STOCK), null);
        assertFalse(result.layouts().isLinked());
        assertEquals(before.ownLinuxApps(), result.layouts().ownLinuxApps());
        assertSound(result.layouts());
    }

    @Test
    public void importingTwiceAddsTheRowsTwiceWithoutThrowing() throws Exception {
        String keys = "[[{macro: 'CTRL c', display: 'stop'}, 'git', {key: '-', popup: '|'}]]";
        DockExtraKeysImport.Result first = DockExtraKeysImport.apply(shipped(), info(keys), null);
        DockExtraKeysImport.Result second = DockExtraKeysImport.apply(first.layouts(), info(keys), null);
        assertTrue(second.changed());
        assertEquals(3, terminal(second).rows().size());
        // The equal named buttons are reused, not defined again under new names.
        assertEquals(first.layouts().buttons(), second.layouts().buttons());
        assertSound(second.layouts());
    }

    @Test
    public void namesAreUniqueAndNeverReadAsKeysOrActions() throws Exception {
        DockExtraKeysImport.Result result = DockExtraKeysImport.apply(shipped(),
            info("[[{key: ESC, display: 'tab'}, {key: TAB, display: 'tab'}, {key: UP, display: 'new'},"
                + " {key: DOWN, display: '↓↓'}]]"), null);
        for (String name : result.layouts().buttons().keySet()) {
            assertTrue(name, DockButton.isValidName(name));
            assertFalse(name, DockNames.INSTANCE.isKey(name));
        }
        assertEquals(4, result.layouts().buttons().size());
        assertSound(result.layouts());
    }

    @Test
    public void aKeyOfAStylingOtherThanDefaultStillComesOverWithoutLabel() throws Exception {
        ExtraKeysInfo arrows = new ExtraKeysInfo("[[LEFT,{key: UP, display: 'north'}]]", "arrows-all",
            ExtraKeysConstants.CONTROL_CHARS_ALIASES);
        DockExtraKeysImport.Result result = DockExtraKeysImport.apply(shipped(), arrows, null);
        List<DockItem> items = page(terminal(result), 1, 0);
        assertNull(items.get(0).button().label());
        assertEquals("north", items.get(1).button().label());
    }
}
