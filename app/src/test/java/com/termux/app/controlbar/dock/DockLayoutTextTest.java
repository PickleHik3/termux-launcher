package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockDivider;
import com.termux.app.controlbar.dock.model.DockGroup;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.controlbar.dock.model.DockTrim;
import com.termux.app.controlbar.dock.model.MediaLook;
import com.termux.app.page.UseAs;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The line form of the Dock layouts: exact round trips, the grammar, and every problem. */
public class DockLayoutTextTest {

    /** The lines a valid layout set needs around the one a test is about. */
    private static Map<String, String> lines(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("bar.home.cells", "10");
        map.put("bar.terminal.cells", "10");
        map.put("bar.linux_apps", "follow");
        for (int i = 0; i < pairs.length; i += 2) map.put(pairs[i], pairs[i + 1]);
        return map;
    }

    private static DockLayoutText.Result parse(Map<String, String> lines) {
        return DockLayoutText.parse(lines);
    }

    private static DockLayouts parsed(Map<String, String> lines) {
        DockLayoutText.Result result = parse(lines);
        assertTrue(result.problems().toString(), result.ok());
        return result.layouts();
    }

    private static DockLayoutText.Problem only(Map<String, String> lines) {
        DockLayoutText.Result result = parse(lines);
        assertFalse(result.ok());
        assertNull(result.layouts());
        assertEquals(result.problems().toString(), 1, result.problems().size());
        return result.problems().get(0);
    }

    /**
     * A Dock stored before Search and Command palette became one button: a Command palette in a
     * Dock row reads as the Search tool and is written back as it; one standing in a Dock row
     * beside a Search on the top row is dropped, the top row's kept, and the rest of the Dock loads.
     */
    @Test
    public void aStoredCommandPaletteIsTheSearchButtonAndStandsOnce() {
        DockItem palette = DockItem.button(DockButton.of(DockAct.action("search")), DockTestKit.C, DockTestKit.C);
        DockItem keyboard = DockItem.button(DockButton.of(DockAct.action("keyboard")), 0, DockTestKit.C);
        DockLayout plain = DockLayout.of(Collections.singletonList(
            DockRow.of(DockRow.Show.ALWAYS, false, Arrays.asList(keyboard, palette))));
        Map<String, String> text = DockLayoutText.format(DockLayouts.linked(plain, plain));
        Map<String, String> old = new LinkedHashMap<>();
        for (Map.Entry<String, String> line : text.entrySet())
            old.put(line.getKey(), line.getValue().replace("search", "action:app.command_palette"));
        assertFalse("the old id is in the stored lines", old.equals(text));
        DockLayouts read = parsed(old);
        assertEquals(plain, read.of(DockLayoutKind.TERMINAL));
        assertEquals(text, DockLayoutText.format(read));

        DockItem onTop = DockItem.button(DockButton.of(DockAct.action("search")), 0, DockTestKit.C);
        DockLayout both = DockLayout.of(Arrays.asList(
            DockRow.of(DockRow.Show.TOP, false, Collections.singletonList(onTop)),
            DockRow.of(DockRow.Show.ALWAYS, false, Arrays.asList(keyboard, palette))));
        assertEquals(DockLimits.Reason.BUTTON_TWICE, DockLimits.check(both).reason());
        Map<String, String> stored = DockLayoutText.format(DockLayouts.linked(plain, both));
        DockLayout kept = parsed(stored).of(DockLayoutKind.TERMINAL);
        // The lines put the top row after the Dock's rows.
        assertEquals(DockLayout.of(Arrays.asList(
            DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(keyboard)),
            DockRow.of(DockRow.Show.TOP, false, Collections.singletonList(onTop)))), kept);
    }

    /** Terminal first's set, whose tool group stands off the cell grid, comes back exactly. */
    @org.junit.Test
    public void terminalHomeScreensSetRoundTrips() {
        for (String at : Arrays.asList(com.termux.app.controlbar.StatusPlacement.TOP,
            com.termux.app.controlbar.StatusPlacement.DOCK, com.termux.app.controlbar.StatusPlacement.HIDDEN)) {
            assertRoundTrip(DockLayoutDefaults.sets(UseAs.TERMINAL_HOME, at, false, false));
        }
    }

    private static void assertRoundTrip(DockLayouts layouts) {
        assertFalse(DockLimits.all(layouts).toString(), DockLimits.check(layouts).isProblem());
        Map<String, String> text = DockLayoutText.format(layouts);
        DockLayoutText.Result result = DockLayoutText.parse(text);
        assertTrue(text + " -> " + result.problems(), result.ok());
        assertEquals(layouts, result.layouts());
        assertEquals(layouts.hashCode(), result.layouts().hashCode());
        assertEquals(text, DockLayoutText.format(result.layouts()));
    }

    private static final DockLayoutText.Names NAMES = new DockLayoutText.Names() {
        private final Set<String> mKeys = new HashSet<>(Arrays.asList("esc", "tab", "c", "f5", "up", "enter"));
        private final Set<String> mActions = new HashSet<>(Arrays.asList("palette.open",
            "assistant.chats", "assistant.new_chat", "assistant.share_terminal"));

        @Override
        public boolean isKey(String name) {
            return mKeys.contains(name);
        }

        @Override
        public boolean isAction(String id) {
            return mActions.contains(id);
        }
    };

    // ---- the shipped layouts ----------------------------------------------------------------

    @Test
    public void theShippedLayoutsRoundTripForEveryFlag() {
        for (int flags = 0; flags < 8; flags++) {
            assertRoundTrip(DockLayoutDefaults.shipped((flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0));
        }
    }

    // ---- format 3 reads onto units, format 4 round trips ----------------------------------------

    private static final java.util.regex.Pattern WIDTH = java.util.regex.Pattern.compile("(\\.?)\\*(\\d+(?:\\.\\d+)?)%");

    /** A row line of format 4 written on a line of ten cells: every {@code *W%} becomes {@code W / 10} cells. */
    private static String onTenCells(String row) {
        java.util.regex.Matcher m = WIDTH.matcher(row);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            double cells = Double.parseDouble(m.group(2)) / 10.0;
            int n = (int) Math.rint(cells);
            assertEquals(row, cells, n, 1e-9);
            String text = m.group(1).isEmpty() ? "*" + n : String.join(" ", Collections.nCopies(n, "."));
            m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(text));
        }
        m.appendTail(out);
        return out.toString();
    }

    /** A line of tokens with no width at all shares the ten cells evenly: each token's share, written out. */
    private static String withTheWidthsLeftOut(String row) {
        if (row.contains("%") || row.isEmpty()) return row;
        String[] tokens = row.split(" ");
        if (10 % tokens.length != 0) return row;
        StringBuilder out = new StringBuilder();
        for (String token : tokens) {
            if (out.length() > 0) out.append(' ');
            out.append(token.matches("[A-Za-z0-9_.:+]+") ? token + "*" + (100 / tokens.length) + "%" : token);
        }
        return out.toString();
    }

    /** A row line of format 4 as format 3 wrote it on ten cells: one-cell widths left out. */
    private static String inCells(String row) {
        return onTenCells(row).replaceAll("\\*1(?=[ )]|$)", "");
    }

    /**
     * {@code layouts} written the way format 3 wrote them: the same rows counted in the cells of a
     * ten-cell line, with a cells line and a row height line for every layout that has its own lines.
     */
    private static Map<String, String> asFormatThree(DockLayouts layouts) {
        Map<String, String> old = new LinkedHashMap<>();
        for (Map.Entry<String, String> line : DockLayoutText.format(layouts).entrySet()) {
            String id = line.getKey();
            boolean rowLine = id.matches("bar\\.(home|terminal|linux_apps)\\.(row\\.\\d+(\\.page\\.\\d+)?(\\.line\\.\\d+)?|top)");
            old.put(id, rowLine ? onTenCells(withTheWidthsLeftOut(line.getValue())) : line.getValue());
            if (id.matches("bar\\.(home|terminal|linux_apps)\\.row\\.1") && !old.containsKey(id.replace("row.1", "cells"))) {
                old.put(id.replace("row.1", "cells"), "10");
                old.put(id.replace("row.1", "row_height"), "44");
            }
        }
        return old;
    }

    /**
     * Every shipped set, written in the old form with its cells line, reads back as itself on units.
     * {@code DockLayoutDefaults} draws each set in ten cells and puts it onto units through
     * {@link DockCellLayouts#toUnits}, so equal to the shipped set is equal to its cell layout converted.
     */
    @Test
    public void everyShippedSetInTheOldFormReadsBackAsItsCellLayoutOnUnits() {
        for (int flags = 0; flags < 8; flags++) {
            DockLayouts linked = DockLayoutDefaults.shipped((flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0);
            for (DockLayouts shipped : Arrays.asList(linked, linked.split())) {
                Map<String, String> old = asFormatThree(shipped);
                assertTrue(old.toString(), old.containsKey("bar.terminal.cells"));
                DockLayoutText.Result result = DockLayoutText.parse(old);
                assertTrue("flags " + flags + " " + result.problems(), result.ok());
                for (DockLayoutKind kind : DockLayoutKind.values()) {
                    assertEquals("flags " + flags + " " + kind, shipped.of(kind), result.layouts().of(kind));
                }
            }
        }
    }

    @Test
    public void anOldFormLayoutReadsItsWidthsInCellsOfItsOwnLine() {
        // Twelve cells across: a button is a twelfth of the line, the empty cell too.
        Map<String, String> old = lines("bar.terminal.cells", "12", "bar.terminal.row_height", "50",
            "bar.terminal.row.1", "esc . apps*8 tab");
        List<DockItem> items = parsed(old).of(DockLayoutKind.TERMINAL).rows().get(0).itemsOf(0);
        int cell = DockLayout.UNITS / 12;
        assertEquals(0, items.get(0).first());
        assertEquals(cell, items.get(0).width());
        assertEquals(2 * cell, items.get(1).first());
        assertEquals(8 * cell, items.get(1).width());
        assertEquals(10 * cell, items.get(2).first());
        // Written again it is format 4: no cells or row height line.
        Map<String, String> text = DockLayoutText.format(parsed(old));
        assertFalse(text.containsKey("bar.terminal.cells"));
        assertFalse(text.containsKey("bar.terminal.row_height"));
    }

    @Test
    public void formatFourWritesWidthsAsPercentsAndLeavesThemOutOnlyWhenOneWidthFillsTheLine() {
        DockLayout fill = DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, false, Arrays.asList(
            DockItem.button(DockButton.of(DockAct.key("a")), 0, DockLayout.UNITS / 2),
            DockItem.button(DockButton.of(DockAct.key("b")), DockLayout.UNITS / 2, DockLayout.UNITS / 2)))));
        assertEquals("a b", DockLayoutText.format(DockLayouts.linked(fill, fill)).get("bar.terminal.row.1"));
        DockLayout uneven = DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, false, Arrays.asList(
            DockItem.button(DockButton.of(DockAct.key("a")), 0, DockLayout.UNITS / 4),
            DockItem.button(DockButton.of(DockAct.key("b")), DockLayout.UNITS / 2, DockLayout.UNITS / 4)))));
        assertEquals("a*25% .*25% b*25%", DockLayoutText.format(DockLayouts.linked(uneven, uneven)).get("bar.terminal.row.1"));
    }

    @Test
    public void aLayoutWithUnevenWidthsEmptyRoomATallItemAndAGroupRoundTripsExactly() {
        DockItem a = DockItem.button(DockButton.of(DockAct.key("a")), 0, 300);
        DockItem b = DockItem.button(DockButton.of(DockAct.key("b")), 450, 777);
        DockItem tall = DockItem.block(DockBlock.CLOCK, 1400, 500).withHeight(2);
        DockItem c = DockItem.button(DockButton.of(DockAct.key("c")), 0, 421).withLine(1);
        DockRow row = TestGroups.grouped(new DockRow(Collections.singletonList(Arrays.asList(a, b, tall, c)),
            DockRow.Show.KEYBOARD_DOWN, true, 2), 0, TestGroups.group(0, 0, 1227));
        DockLayout layout = DockLayout.of(Collections.singletonList(row));
        assertRoundTrip(DockLayouts.linked(layout, layout));
        // A page of its own, and a steady layout, keep their widths too.
        DockRow turning = new DockRow(Arrays.asList(Collections.singletonList(a),
            Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("d")), 1000, 1111))),
            DockRow.Show.ALWAYS, false);
        assertRoundTrip(DockLayouts.linked(layout.withSteady(true), DockLayout.of(Collections.singletonList(turning))));
    }

    // ---- a layout with every token kind ---------------------------------------------------------

    /** A key one cell wide: {@code everything()} is drawn in cells, then put onto units. */
    private static DockItem cellKey(String name, int first) {
        return DockItem.button(DockButton.of(DockAct.key(name)), first);
    }

    private static DockLayouts everything() {
        DockButton gs = new DockButton(DockAct.text("git status", true),
            DockAct.text("git stash", true), "gs", "gs");
        DockButton quoted = new DockButton(DockAct.text("echo \"a, b\" \\ c", false), null, null, "say");
        DockButton labelled = new DockButton(DockAct.key("ctrl+c"), DockAct.key("ctrl+d"), "stop, now", "stop");
        DockButton palette = new DockButton(DockAct.action("palette.open"), null, "Palette", "palette");
        DockButton browser = new DockButton(DockAct.app("org.mozilla.firefox", ".App"), DockAct.action("search"),
            null, "web");
        DockButton ctrl = new DockButton(DockAct.modifier("ctrl"), null, null, "ctl");
        DockButton field = new DockButton(DockAct.textField(), null, "Type", "typing");
        DockButton spare = new DockButton(DockAct.text("unused", false), null, null, "spare");
        List<DockItem> first = new ArrayList<>(Arrays.asList(
            DockItem.block(DockBlock.PLACE, 0, 2),
            DockItem.block(DockBlock.MARKS, 2, 2),
            DockItem.block(DockBlock.CPU, 4, 2)));
        DockRow top = TestGroups.grouped(new DockRow(Collections.singletonList(first), DockRow.Show.ALWAYS, true),
            0, TestGroups.group(0, 2, 4));
        List<DockItem> keys = Arrays.asList(
            cellKey("esc", 0), cellKey("tab", 1), cellKey("ctrl+c", 2),
            DockItem.button(DockButton.of(DockAct.modifier("alt")), 4),
            DockItem.button(DockButton.of(DockAct.modifier("fn")), 5, 1),
            DockItem.button(DockButton.of(DockAct.action("window_menu")), 6, 1),
            DockItem.button(DockButton.of(DockAct.action("mouse_mode")), 7),
            DockItem.button(DockButton.of(DockAct.action("keyboard")), 8, 2),
            DockItem.button(DockButton.of(DockAct.action("app.command_palette")), 11));
        DockRow keyRow = new DockRow(Arrays.asList(keys, Arrays.asList(
            cellKey("f1", 0), cellKey("f2", 1), cellKey("f5", 2)),
            Collections.<DockItem>emptyList(),
            Arrays.asList(cellKey("pgup", 9))), DockRow.Show.KEYBOARD_DOWN, false)
            .withTrim(0, DockTrim.of(Arrays.asList(TestGroups.group(0, 5, 2), TestGroups.group(0, 8, 2)),
                Collections.<DockDivider>emptyList()));
        DockRow named = DockRow.of(DockRow.Show.TYPING, false, Arrays.asList(
            DockItem.button(gs, 0, 2), DockItem.button(quoted, 2), DockItem.button(labelled, 3),
            DockItem.button(palette, 4, 1), DockItem.button(browser, 5, 2),
            DockItem.button(ctrl, 7), DockItem.button(field, 8, 2)));
        named = TestGroups.grouped(named, 0, TestGroups.group(0, 4, 3));
        DockRow apps = DockRow.of(DockRow.Show.ALWAYS, false, Arrays.asList(
            DockItem.button(DockButton.of(DockAct.app("com.termux", "com.termux.app.TermuxActivity")), 0),
            DockItem.button(DockButton.of(DockAct.textField()), 2),
            DockItem.block(DockBlock.PINNED_APPS, 4, 6)));
        DockLayout home = DockCellLayouts.toUnits(DockLayout.of(Arrays.asList(top, keyRow, named)), 12);
        DockLayout terminal = DockCellLayouts.toUnits(
            DockLayout.of(Arrays.asList(top.withShow(DockRow.Show.KEYBOARD_DOWN), apps)), 10);
        DockLayout linux = DockCellLayouts.toUnits(DockLayout.of(Collections.singletonList(
            DockRow.of(DockRow.Show.ALWAYS, true, Arrays.asList(cellKey("esc", 0), cellKey("tab", 1))))), 6);
        Map<String, DockButton> buttons = new LinkedHashMap<>();
        for (DockButton button : Arrays.asList(gs, quoted, labelled, palette, browser, ctrl, field, spare)) {
            buttons.put(button.name(), button);
        }
        return new DockLayouts(home, terminal, linux, buttons);
    }

    @Test
    public void aLayoutUsingEveryTokenKindRoundTripsExactly() {
        assertRoundTrip(everything());
    }

    @Test
    public void thePlaceReelRoundTripsAtEverySize() {
        // One cell one line (square), two cells (wide, as a stored chip stays) and two lines tall.
        DockRow ones = DockRow.of(DockRow.Show.ALWAYS, false, Arrays.asList(
            DockItem.block(DockBlock.PLACE, 0, 1), cellKey("esc", 1)));
        DockRow wide = DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(
            DockItem.block(DockBlock.PLACE, 0, 2)));
        DockRow tall = new DockRow(Collections.singletonList(Arrays.asList(
            DockItem.block(DockBlock.PLACE, 0, 1).withHeight(2), cellKey("esc", 1))),
            DockRow.Show.ALWAYS, false, 2);
        for (DockRow row : Arrays.asList(ones, wide, tall)) {
            DockLayout home = DockCellLayouts.toUnits(DockLayout.of(Collections.singletonList(row)), 12);
            assertRoundTrip(new DockLayouts(home, home, home, Collections.<String, DockButton>emptyMap()));
        }
    }

    @Test
    public void aLinkedAndASplitLayoutRoundTrip() {
        DockLayouts shipped = DockLayoutDefaults.shipped(true, false, false);
        assertRoundTrip(shipped);
        assertRoundTrip(shipped.split());
        assertRoundTrip(shipped.split().with(DockLayoutKind.LINUX_APPS, DockLayout.empty()));
    }

    @Test
    public void aLayoutWithNoRowsRoundTripsAndShowsNoDock() {
        DockLayouts none = DockLayouts.linked(DockLayout.empty(), DockLayout.empty());
        assertRoundTrip(none);
        Map<String, String> text = DockLayoutText.format(none);
        assertFalse(text.containsKey("bar.terminal.row.1"));
        assertTrue(parsed(text).of(DockLayoutKind.TERMINAL).rows().isEmpty());
    }

    @Test
    public void everyLineOfTheLayoutsFollowsItsKeysOrder() {
        List<String> keys = new ArrayList<>(DockLayoutText.format(everything()).keySet());
        assertFalse("no grid line is written", keys.contains("bar.home.cells"));
        assertTrue(keys.indexOf("bar.home.row.1") < keys.indexOf("bar.home.row.2"));
        assertTrue(keys.indexOf("bar.home.row.2.page.3") < keys.indexOf("bar.home.row.3"));
        assertTrue(keys.indexOf("bar.home.row.3") < keys.indexOf("bar.terminal.row.1"));
        assertTrue(keys.indexOf("bar.terminal.row.2") < keys.indexOf("bar.linux_apps.row.1"));
        assertTrue(keys.indexOf("bar.linux_apps.row.1") < keys.indexOf("bar.button.gs"));
        assertTrue(DockLayoutText.format(everything()).containsKey("bar.home.row.2.page.4"));
    }

    // ---- the grammar -------------------------------------------------------------------------

    @Test
    public void theSpecsExampleLinesParse() {
        Map<String, String> map = lines(
            "bar.terminal.cells", "10",
            "bar.terminal.row.1", "new apps*6 (navigation search keyboard)",
            "bar.terminal.row.1.show", "always, every page",
            "bar.terminal.row.2", "esc tab ctrl+c . left down up right . enter",
            "bar.terminal.row.2.show", "keyboard down",
            "bar.terminal.row.2.page.2", "f1 f2 f3 f4 f5 f6 f7 f8 f9 f10",
            "bar.button.gs", "type \"git status\" enter, up: type \"git stash\" enter, label \"gs\"");
        DockLayout terminal = parsed(map).of(DockLayoutKind.TERMINAL);
        assertEquals(DockLayoutDefaults.terminal(), terminal.withRows(terminal.rows().subList(0, 1)));
        assertEquals(2, terminal.rows().size());
        DockRow keys = terminal.rows().get(1);
        assertEquals(DockRow.Show.KEYBOARD_DOWN, keys.show());
        assertFalse(keys.everyPage());
        assertEquals(2, keys.pageCount());
        assertEquals(8, keys.itemsOf(0).size());
        assertEquals(10, keys.itemsOf(1).size());
        assertEquals(DockAct.key("ctrl+c"), keys.itemsOf(0).get(2).button().tap());
        assertEquals(4 * DockTestKit.C, keys.itemsOf(0).get(3).first());
        DockButton gs = parsed(map).buttons().get("gs");
        assertEquals(DockAct.text("git status", true), gs.tap());
        assertEquals(DockAct.text("git stash", true), gs.up());
        assertEquals("gs", gs.label());
        assertEquals("gs", gs.name());
    }

    @Test
    public void aTokenIsResolvedBlockThenDefinedNameThenModifierThenActionThenAppThenFieldThenKey() {
        Map<String, String> map = lines(
            "bar.terminal.row.1", "chip*2 esc ctrl search app:org.a/.B field up mine",
            "bar.button.mine", "key tab");
        List<DockItem> items = parsed(map).of(DockLayoutKind.TERMINAL).rows().get(0).itemsOf(0);
        assertEquals(DockBlock.PLACE, items.get(0).block());
        assertEquals(DockAct.key("esc"), items.get(1).button().tap());
        assertEquals(DockAct.modifier("ctrl"), items.get(2).button().tap());
        assertEquals(DockAct.action("search"), items.get(3).button().tap());
        assertEquals(DockAct.app("org.a", ".B"), items.get(4).button().tap());
        assertEquals(DockAct.textField(), items.get(5).button().tap());
        assertEquals(DockAct.key("up"), items.get(6).button().tap());
        assertEquals("mine", items.get(7).button().name());
        assertEquals(DockAct.key("tab"), items.get(7).button().tap());
    }

    @Test
    public void aDefinedNameBeatsAModifierAnActionAndAKeyButNotABlock() {
        Map<String, String> map = lines(
            "bar.terminal.row.1", "ctrl search esc",
            "bar.button.ctrl", "key tab",
            "bar.button.search", "type \"s\"",
            "bar.button.esc", "key f5");
        List<DockItem> items = parsed(map).of(DockLayoutKind.TERMINAL).rows().get(0).itemsOf(0);
        assertEquals(DockAct.key("tab"), items.get(0).button().tap());
        assertEquals(DockAct.text("s", false), items.get(1).button().tap());
        assertEquals(DockAct.key("f5"), items.get(2).button().tap());
        DockLayoutText.Problem problem = only(lines("bar.button.chip", "key tab"));
        assertEquals("bar.button.chip", problem.id());
    }

    @Test
    public void theShortToolNamesAndTheLongOnesAreTheSameAction() {
        List<DockItem> items = parsed(lines("bar.terminal.row.1", "new new_terminal mouse mouse_mode menu window_menu"))
            .of(DockLayoutKind.TERMINAL).rows().get(0).itemsOf(0);
        assertEquals(DockAct.action("new_terminal"), items.get(0).button().tap());
        assertEquals(items.get(0).button(), items.get(1).button());
        assertEquals(items.get(2).button(), items.get(3).button());
        assertEquals(DockAct.action("window_menu"), items.get(4).button().tap());
        assertEquals(items.get(4).button(), items.get(5).button());
    }

    @Test
    public void emptyCellsWidthsAndPillsPlaceTheItems() {
        List<DockItem> items = parsed(lines("bar.terminal.row.1", ". a*2 (b c) . (d)"))
            .of(DockLayoutKind.TERMINAL).rows().get(0).itemsOf(0);
        int c = DockTestKit.C;
        assertEquals(Arrays.asList(c, 3 * c, 4 * c, 6 * c), Arrays.asList(items.get(0).first(), items.get(1).first(),
            items.get(2).first(), items.get(3).first()));
        assertEquals(2 * c, items.get(0).width());
        assertEquals(Arrays.asList(new DockGroup(0, 3 * c, 1, 2 * c), new DockGroup(0, 6 * c, 1, c)),
            parsed(lines("bar.terminal.row.1", ". a*2 (b c) . (d)")).of(DockLayoutKind.TERMINAL).rows().get(0).trim(0).groups());
    }

    @Test
    public void aParenthesisNeedsNoSpaceAroundIt() {
        List<DockItem> items = parsed(lines("bar.terminal.row.1", "(a b)(c)d"))
            .of(DockLayoutKind.TERMINAL).rows().get(0).itemsOf(0);
        assertEquals(4, items.size());
        int c = DockTestKit.C;
        assertEquals(Arrays.asList(new DockGroup(0, 0, 1, 2 * c), new DockGroup(0, 2 * c, 1, c)),
            parsed(lines("bar.terminal.row.1", "(a b)(c)d")).of(DockLayoutKind.TERMINAL).rows().get(0).trim(0).groups());
    }

    @Test
    public void showDefaultsToAlwaysAndReadsEveryValue() {
        assertEquals(DockRow.Show.ALWAYS,
            parsed(lines("bar.terminal.row.1", "a")).of(DockLayoutKind.TERMINAL).rows().get(0).show());
        String[][] cases = {
            {"always", "ALWAYS", "false"}, {"keyboard down", "KEYBOARD_DOWN", "false"},
            {"typing", "TYPING", "false"}, {"always, every page", "ALWAYS", "true"},
            {"Keyboard   Down , Every Page", "KEYBOARD_DOWN", "true"}, {"typing,every page", "TYPING", "true"}};
        for (String[] test : cases) {
            DockRow row = parsed(lines("bar.terminal.row.1", "a", "bar.terminal.row.1.show", test[0]))
                .of(DockLayoutKind.TERMINAL).rows().get(0);
            assertEquals(test[0], DockRow.Show.valueOf(test[1]), row.show());
            assertEquals(test[0], Boolean.parseBoolean(test[2]), row.everyPage());
        }
    }

    @Test
    public void aTextRoundTripsItsQuotesBackslashesAndCommas() {
        DockButton button = parsed(lines("bar.terminal.row.1", "x",
            "bar.button.x", "type \"say \\\"hi, you\\\" \\\\ now\", label \"a, b\""))
            .buttons().get("x");
        assertEquals(DockAct.text("say \"hi, you\" \\ now", false), button.tap());
        assertEquals("a, b", button.label());
    }

    @Test
    public void otherBarSettingsAreIgnored() {
        Map<String, String> map = lines("bar.search", "x", "bar.status", "y", "terl.desktop", "true");
        assertTrue(parse(map).ok());
    }

    @Test
    public void aLayoutWithNoLinesComesFromTheFallback() {
        DockLayouts fallback = DockLayoutDefaults.shipped(true, true, true);
        Map<String, String> map = new LinkedHashMap<>();
        map.put("bar.terminal.cells", "8");
        DockLayoutText.Result result = DockLayoutText.parse(map, fallback, null);
        assertTrue(result.problems().toString(), result.ok());
        assertEquals(fallback.of(DockLayoutKind.HOME), result.layouts().of(DockLayoutKind.HOME));
        // A layout with a cells line and no row lines is one with no rows, as the old form wrote it.
        assertTrue(result.layouts().of(DockLayoutKind.TERMINAL).rows().isEmpty());
        assertEquals(fallback.of(DockLayoutKind.LINUX_APPS), result.layouts().of(DockLayoutKind.LINUX_APPS));
    }

    // ---- names -------------------------------------------------------------------------------

    @Test
    public void unknownKeysAndActionsPassWithoutNamesAndAreProblemsWithThem() {
        Map<String, String> map = lines("bar.terminal.row.1", "esc ctrl+c xyzzy zz+c palette.open");
        DockLayoutText.Result open = parse(map);
        assertTrue(open.problems().toString(), open.ok());
        DockLayoutText.Result closed = DockLayoutText.parse(map, null, NAMES);
        assertFalse(closed.ok());
        assertEquals(2, closed.problems().size());
        assertTrue(closed.problems().get(0).message().contains("xyzzy"));
        assertTrue(closed.problems().get(1).message().contains("zz+c"));
        // The names' own action is an action, not a key, and its bare word is action:<id>.
        DockLayoutText.Result known = DockLayoutText.parse(
            lines("bar.terminal.row.1", "palette.open ctrl+c action:palette.open"), null, NAMES);
        assertTrue(known.problems().toString(), known.ok());
        List<DockItem> items = known.layouts().of(DockLayoutKind.TERMINAL).rows().get(0).itemsOf(0);
        assertEquals(DockAct.action("palette.open"), items.get(0).button().tap());
        assertEquals(DockAct.key("ctrl+c"), items.get(1).button().tap());
        assertEquals(items.get(0).button(), items.get(2).button());
        // Without names the same word is a key; action:<id> reads the same either way.
        assertEquals(DockAct.key("palette.open"), parsed(lines("bar.terminal.row.1", "palette.open"))
            .of(DockLayoutKind.TERMINAL).rows().get(0).itemsOf(0).get(0).button().tap());
        assertEquals(DockAct.action("palette.open"), parsed(lines("bar.terminal.row.1", "action:palette.open"))
            .of(DockLayoutKind.TERMINAL).rows().get(0).itemsOf(0).get(0).button().tap());
        assertEquals("bar.terminal.row.1", DockLayoutText.parse(
            lines("bar.terminal.row.1", "action:nothing"), null, NAMES).problems().get(0).id());
        assertEquals("bar.terminal.row.1", only(lines("bar.terminal.row.1", "action:")).id());
    }

    @Test
    public void definitionsAreCheckedAgainstTheNamesToo() {
        assertTrue(parse(lines("bar.button.a", "key nope", "bar.button.b", "action nothing")).ok());
        DockLayoutText.Result result = DockLayoutText.parse(
            lines("bar.button.a", "key nope", "bar.button.b", "action nothing", "bar.button.c", "key esc",
                "bar.button.d", "action search", "bar.button.e", "action palette.open"), null, NAMES);
        assertEquals(result.problems().toString(), 2, result.problems().size());
        assertEquals("bar.button.a", result.problems().get(0).id());
        assertEquals("bar.button.b", result.problems().get(1).id());
    }

    // ---- problems ----------------------------------------------------------------------------

    @Test
    public void aMissingLayoutIsAProblem() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("bar.terminal.cells", "10");
        DockLayoutText.Result result = parse(map);
        assertFalse(result.ok());
        List<String> ids = new ArrayList<>();
        for (DockLayoutText.Problem problem : result.problems()) ids.add(problem.id());
        assertEquals(Arrays.asList("bar.home", "bar.linux_apps"), ids);
    }

    @Test
    public void aLineThatIsNotOneOfOursIsAProblem() {
        assertEquals("bar.terminal.colour", only(lines("bar.terminal.colour", "red")).id());
        assertEquals("bar.terminal.row.1.hide", only(lines("bar.terminal.row.1", "a", "bar.terminal.row.1.hide", "x")).id());
    }

    @Test
    public void aLineAfterAGapIsAProblemAndNotDropped() {
        DockLayoutText.Problem row = only(lines("bar.terminal.row.1", "a", "bar.terminal.row.3", "b"));
        assertEquals("bar.terminal.row.3", row.id());
        assertTrue(row.message().contains("gap"));
        assertEquals("bar.terminal.row.2.show", only(lines("bar.terminal.row.1", "a",
            "bar.terminal.row.2.show", "typing")).id());
        assertEquals("bar.terminal.row.1.page.3", only(lines("bar.terminal.row.1", "a",
            "bar.terminal.row.1.page.3", "b")).id());
        assertEquals("bar.terminal.row.1.page.1", only(lines("bar.terminal.row.1", "a",
            "bar.terminal.row.1.page.1", "b")).id());
    }

    @Test
    public void aBadShowIsAProblem() {
        assertEquals("bar.terminal.row.1.show",
            only(lines("bar.terminal.row.1", "a", "bar.terminal.row.1.show", "sometimes")).id());
        assertEquals("bar.terminal.row.1.show",
            only(lines("bar.terminal.row.1", "a", "bar.terminal.row.1.show", "always, loudly")).id());
        assertEquals("bar.terminal.row.1.show",
            only(lines("bar.terminal.row.1", "a", "bar.terminal.row.1.show", "always, every page, again")).id());
    }

    @Test
    public void badRowTokensAreProblemsNamingTheLine() {
        String[] bad = {"((a))", "(a", "a)", "()", "(a)x0", "a*", "*2", "a*0", "a*b", "a*2*3", "a*99999999999",
            "bad,key", "key*2x"};
        for (String row : bad) {
            DockLayoutText.Result result = parse(lines("bar.terminal.row.1", row));
            assertFalse(row, result.ok());
            assertEquals(row, "bar.terminal.row.1", result.problems().get(0).id());
        }
    }

    @Test
    public void followWithOwnLinesOrAnotherWordIsAProblem() {
        assertEquals("bar.linux_apps", only(lines("bar.linux_apps", "follow", "bar.linux_apps.cells", "8")).id());
        assertEquals("bar.linux_apps", only(lines("bar.linux_apps", "terminal")).id());
        Map<String, String> own = lines("bar.linux_apps.cells", "8");
        own.remove("bar.linux_apps");
        assertFalse(parsed(own).isLinked());
        assertTrue(parsed(lines("bar.linux_apps", " Follow  Terminal ")).isLinked());
    }

    @Test
    public void badButtonDefinitionsAreProblemsNamingTheButton() {
        String[] bad = {"", "frobnicate", "key", "key two words", "type", "type text", "type \"unclosed",
            "type \"a\" now", "type \"a\\q\"", "type \"\"", "action", "app", "app /Main", "key a, up:",
            "key a, up: key b, up: key c", "key a, label \"x\", label \"y\"", "key a, label x",
            "key a, label \"x\" y", "key a, colour red", "key a,, label \"x\"", "key a, label \"unclosed"};
        for (String definition : bad) {
            DockLayoutText.Result result = parse(lines("bar.button.t", definition));
            assertFalse(definition, result.ok());
            assertEquals(definition, "bar.button.t", result.problems().get(0).id());
        }
        assertEquals("bar.button.Bad", only(lines("bar.button.Bad", "key a")).id());
        assertEquals("bar.button.", only(lines("bar.button.", "key a")).id());
    }

    @Test
    public void theLimitsComeBackAsProblemsOnTheRightLine() {
        assertEquals("bar.terminal.cells", only(lines("bar.terminal.cells", "13")).id());
        assertEquals("bar.terminal.row.1", only(lines("bar.terminal.row.1", "a*11")).id());
        assertEquals("bar.terminal.row.1.page.2",
            only(lines("bar.terminal.row.1", "a", "bar.terminal.row.1.page.2", "a*11")).id());
        Map<String, String> five = lines();
        for (int n = 1; n <= 5; n++) {
            five.put("bar.terminal.row." + n, "a");
            five.put("bar.terminal.row." + n + ".show", "keyboard down");
        }
        DockLayoutText.Problem problem = only(five);
        assertEquals("bar.terminal.row.5", problem.id());
        assertTrue(problem.message().contains("4"));
    }

    @Test
    public void rejectsWidthThatOverflowsEnd() {
        Map<String, String> text = lines("bar.home.row.1", ". esc*2147483647");
        DockLayoutText.Result result = parse(text);
        assertFalse(result.ok());
        assertTrue(result.problems().toString(), result.problems().get(0).id().startsWith("bar.home.row.1"));
    }

    @Test
    public void redefinesButtonUsedByFallbackLayout() {
        DockButton old = DockButton.of(DockAct.key("tab")).withName("a");
        DockLayout home = DockTestKit.layout(DockTestKit.always(DockItem.button(old, 3 * DockTestKit.C, DockTestKit.C)));
        Map<String, DockButton> defined = new LinkedHashMap<>();
        defined.put("a", old);
        DockLayouts fallback = new DockLayouts(home, home, null, defined);
        Map<String, String> text = new LinkedHashMap<>();
        text.put("bar.linux_apps", "follow");
        text.put("bar.button.a", "key f5");
        DockLayoutText.Result result = DockLayoutText.parse(text, fallback, null);
        assertTrue(result.problems().toString(), result.ok());
        DockItem placed = result.layouts().of(DockLayoutKind.HOME).itemsOf(0, 0).get(0);
        assertEquals(3 * DockTestKit.C, placed.first());
        assertEquals("f5", placed.button().tap().value());
        assertTrue(DockLimits.all(result.layouts()).isEmpty());
    }

    @Test
    public void quoteKeyIsEitherEncodableOrRejected() {
        // Chosen: rejected. A quote or backslash is not a word of a bare operand, so DockLimits
        // refuses the button and no text form is ever written for it.
        for (String bad : new String[] {"\"", "\\", "a\"b"}) {
            DockButton button = DockButton.of(DockAct.key(bad)).withName("q");
            DockLayout home = DockTestKit.layout(DockTestKit.always(DockItem.button(button, 0, DockTestKit.C)));
            Map<String, DockButton> defined = new LinkedHashMap<>();
            defined.put("q", button);
            DockLayouts layouts = new DockLayouts(home, home, null, defined);
            assertFalse(bad, DockLimits.all(layouts).isEmpty());
        }
    }

    @Test
    public void keySharingActionIdRoundTripsWithNames() {
        DockLayoutText.Names both = new DockLayoutText.Names() {
            @Override public boolean isKey(String name) { return NAMES.isKey(name) || "palette.open".equals(name); }
            @Override public boolean isAction(String id) { return NAMES.isAction(id); }
        };
        DockButton shared = DockButton.of(DockAct.key("palette.open"));
        DockLayout home = DockTestKit.layout(DockTestKit.always(DockItem.button(shared, 0, DockLayout.UNITS)));
        DockLayouts layouts = DockTestKit.linked(home, home);
        Map<String, String> text = DockLayoutText.format(layouts, both);
        assertEquals("key:palette.open", text.get("bar.home.row.1"));
        DockLayoutText.Result result = DockLayoutText.parse(text, null, both);
        assertTrue(result.problems().toString(), result.ok());
        assertEquals(DockAct.key("palette.open"), result.layouts().of(DockLayoutKind.HOME).itemsOf(0, 0).get(0).button().tap());
        // A word that is only an action stays the action.
        DockLayoutText.Result action = DockLayoutText.parse(lines("bar.home.row.1", "palette.open"), null, both);
        assertTrue(action.ok());
        assertEquals(DockAct.action("palette.open"),
            action.layouts().of(DockLayoutKind.HOME).itemsOf(0, 0).get(0).button().tap());
    }

    /** A Dock stored before the Assistant had one has no line for it: the shipped one stands. */
    @Test
    public void theAssistantsDockIsWrittenReadBackAndShippedWhereNoLineNamesIt() {
        Map<String, String> before = lines("bar.home.row.1", "esc");
        DockLayoutText.Result old = DockLayoutText.parse(before, null, NAMES);
        assertTrue(old.problems().toString(), old.ok());
        assertEquals(DockLayoutDefaults.assistant(), old.layouts().of(DockLayoutKind.ASSISTANT));
        Map<String, String> text = DockLayoutText.format(old.layouts(), NAMES);
        assertTrue(text.toString(), text.get("bar.assistant.row.1").contains("assistant:model"));
        assertEquals(old.layouts(), DockLayoutText.parse(text, null, NAMES).layouts());
        text.put("bar.assistant.row.1", "tab");
        DockLayoutText.Result own = DockLayoutText.parse(text, null, NAMES);
        assertTrue(own.problems().toString(), own.ok());
        assertEquals(DockAct.key("tab"), own.layouts().of(DockLayoutKind.ASSISTANT).itemsOf(0, 0).get(0).button().tap());
        assertEquals(old.layouts().of(DockLayoutKind.HOME), own.layouts().of(DockLayoutKind.HOME));
    }

    /** A Dock that ships beside a button of the user's own called as one of its words: theirs stands in it. */
    @Test
    public void aWordTheUserGaveAButtonIsThatButtonInADockThatShipsToo() {
        DockLayouts theirs = parsed(lines("bar.home.row.1", "search", "bar.button.search", "type \"s\""));
        DockLayout ships = parsed(lines("bar.home.row.1", "search")).of(DockLayoutKind.HOME);
        DockButton own = theirs.of(DockLayoutKind.HOME).itemsOf(0, 0).get(0).button();
        assertEquals("search", own.name());
        assertEquals(own, DockLayouts.beside(ships, theirs.buttons()).itemsOf(0, 0).get(0).button());
    }

    @Test
    public void explicitKeyBypassesDefinedButton() {
        Map<String, String> lines = lines("bar.button.esc", "type \"exit\" enter, label \"quit\"",
            "bar.home.row.1", "esc key:esc");
        for (DockLayoutText.Names names : new DockLayoutText.Names[] {null, NAMES}) {
            DockLayoutText.Result result = DockLayoutText.parse(lines, null, names);
            assertTrue(result.problems().toString(), result.ok());
            List<DockItem> items = result.layouts().of(DockLayoutKind.HOME).itemsOf(0, 0);
            assertEquals("esc", items.get(0).button().name());
            assertEquals(DockAct.text("exit", true), items.get(0).button().tap());
            assertNull(items.get(1).button().name());
            assertEquals(DockAct.key("esc"), items.get(1).button().tap());
            Map<String, String> text = DockLayoutText.format(result.layouts(), names);
            assertEquals("esc*10% key:esc*10%", text.get("bar.home.row.1"));
            DockLayoutText.Result again = DockLayoutText.parse(text, null, names);
            assertTrue(again.problems().toString(), again.ok());
            assertEquals(result.layouts(), again.layouts());
        }
    }

    @Test
    public void rejectsTrailingEmptyCellsPastGridWidth() {
        parsed(lines("bar.home.row.1", "a . . . . . . . . ."));
        parsed(lines("bar.home.row.1", ". . . . . . . . . ."));
        parsed(lines("bar.home.row.1", "a*10"));
        DockLayoutText.Problem problem = only(lines("bar.home.row.1", ". . . . . . . . . . ."));
        assertEquals("bar.home.row.1", problem.id());
        only(lines("bar.home.row.1", "a", "bar.home.row.1.page.2", "a . . . . . . . . . ."));
        DockLayoutText.Problem paged = only(lines("bar.home.row.1", "a", "bar.home.row.1.page.2", "a . . . . . . . . . ."));
        assertEquals("bar.home.row.1.page.2", paged.id());
    }

    // ---- key sequences ------------------------------------------------------------------------

    @Test
    public void aKeySequenceRoundTripsAsTapAndSecondKey() {
        Map<String, String> in = lines("bar.home.row.1", "detach esc",
            "bar.button.detach", "keys ctrl+b d, up: keys ctrl+b c, label \"detach\"");
        DockLayoutText.Result result = DockLayoutText.parse(in, null, DockNames.INSTANCE);
        assertTrue(result.problems().toString(), result.ok());
        DockButton button = result.layouts().buttons().get("detach");
        assertEquals(DockAct.keys(Arrays.asList("ctrl+b", "d")), button.tap());
        assertEquals(Arrays.asList("ctrl+b", "d"), button.tap().parts());
        assertEquals(DockAct.keys(Arrays.asList("ctrl+b", "c")), button.up());
        assertTrue(button.needsTerminal());
        assertEquals("keys ctrl+b d, up: keys ctrl+b c, label \"detach\"",
            DockLayoutText.format(result.layouts()).get("bar.button.detach"));
        assertFalse(DockLimits.check(result.layouts()).isProblem());
    }

    @Test
    public void aRetiredActionIdInALineReadsAsItsSuccessor() {
        DockLayoutText.Result result = DockLayoutText.parse(lines("bar.home.row.1", "x action:session.browser",
            "bar.button.x", "action window.float"), null, DockNames.INSTANCE);
        assertTrue(result.problems().toString(), result.ok());
        assertEquals(DockAct.action("pane.float"), result.layouts().buttons().get("x").tap());
    }

    /** A cut action with no successor (Root shell, a classic layout step) is refused as any unknown word is. */
    @Test
    public void aCutActionWithNoSuccessorIsRefusedLikeAnUnknownWord() {
        DockLayoutText.Result unknown = DockLayoutText.parse(lines("bar.home.row.1", "x",
            "bar.button.x", "action no.such_action"), null, DockNames.INSTANCE);
        assertFalse(unknown.ok());
        for (String cut : new String[] {"pane.root_shell", "pane.rotate", "window.centre"}) {
            DockLayoutText.Result result = DockLayoutText.parse(lines("bar.home.row.1", "x",
                "bar.button.x", "action " + cut), null, DockNames.INSTANCE);
            assertFalse(cut, result.ok());
            assertEquals(cut, unknown.problems().get(0).message().replace("no.such_action", cut),
                result.problems().get(0).message());
        }
    }

    @Test
    public void oneKeyAfterKeysIsRefusedInPlainWords() {
        DockLayoutText.Result result = DockLayoutText.parse(lines("bar.home.row.1", "x",
            "bar.button.x", "keys ctrl+b"), null, DockNames.INSTANCE);
        assertFalse(result.ok());
        assertTrue(result.problems().get(0).message(), result.problems().get(0).message().contains("two or more keys"));
        assertFalse(DockLayoutText.parse(lines("bar.home.row.1", "x", "bar.button.x", "keys"), null, null).ok());
        assertFalse(DockLayoutText.parse(lines("bar.home.row.1", "x", "bar.button.x", "keys ctrl+b nonsense"),
            null, DockNames.INSTANCE).ok());
    }

    @Test
    public void pasteAndScrollAreKeysAndCannotBeMistaken() {
        assertTrue(DockNames.INSTANCE.isKey("paste"));
        assertTrue(DockNames.INSTANCE.isKey("scroll"));
        assertFalse(DockNames.INSTANCE.isAction("paste"));
        assertFalse(DockNames.INSTANCE.isAction("scroll"));
        assertNull(DockBlock.ofId("paste"));
        assertFalse(DockAct.isToolAction("paste") || DockAct.isToolAction("scroll"));
        DockLayouts layouts = parsedWith(lines("bar.home.row.1", "paste scroll"));
        List<DockItem> items = layouts.of(DockLayoutKind.HOME).itemsOf(0, 0);
        assertEquals(DockAct.key("paste"), items.get(0).button().tap());
        assertEquals(DockAct.key("scroll"), items.get(1).button().tap());
        assertEquals("paste scroll", inCells(DockLayoutText.format(layouts, DockNames.INSTANCE).get("bar.home.row.1")));
    }

    private static DockLayouts parsedWith(Map<String, String> lines) {
        DockLayoutText.Result result = DockLayoutText.parse(lines, null, DockNames.INSTANCE);
        assertTrue(result.problems().toString(), result.ok());
        return result.layouts();
    }

    /** A group is written around the cells it holds, empty ones too, with its height when it is taller than a line. */
    @Test
    public void groupsAndDividersReadAndWriteBack() {
        Map<String, String> lines = lines("bar.terminal.row.1", "(a . b)x2 c divider d",
            "bar.terminal.row.1.line.2", ". e . divider (f g)");
        DockLayouts layouts = parsed(lines);
        DockRow row = layouts.of(DockLayoutKind.TERMINAL).rows().get(0);
        assertEquals(2, row.lines());
        int c = DockTestKit.C;
        assertEquals(Arrays.asList(new DockGroup(0, 0, 2, 3 * c), new DockGroup(1, 3 * c, 1, 2 * c)), row.trim(0).groups());
        assertEquals(Arrays.asList(new DockDivider(0, 4 * c), new DockDivider(1, 3 * c)), row.trim(0).dividers());
        assertEquals(1, row.itemAt(0, 1, c).line());
        assertFalse(DockLimits.all(layouts).toString(), DockLimits.check(layouts).isProblem());
        Map<String, String> written = DockLayoutText.format(layouts, null);
        assertEquals("(a . b)x2 c divider d", inCells(written.get("bar.terminal.row.1")));
        assertEquals(". e . divider (f g)", inCells(written.get("bar.terminal.row.1.line.2")));
        assertEquals(layouts, parsed(written));
    }

    /** A group of empty cells past the last item is still written, and a page has its own. */
    @Test
    public void aGroupOfFreeCellsAndAPagesOwnGroupsAreKept() {
        DockLayouts layouts = parsed(lines("bar.terminal.row.1", "a . (. .)", "bar.terminal.row.1.page.2", "(b c)"));
        DockRow row = layouts.of(DockLayoutKind.TERMINAL).rows().get(0);
        int c = DockTestKit.C;
        assertEquals(Arrays.asList(new DockGroup(0, 2 * c, 1, 2 * c)), row.trim(0).groups());
        assertEquals(Arrays.asList(new DockGroup(0, 0, 1, 2 * c)), row.trim(1).groups());
        Map<String, String> written = DockLayoutText.format(layouts, null);
        assertEquals("a . (. .)", inCells(written.get("bar.terminal.row.1")));
        assertEquals("(b c)", inCells(written.get("bar.terminal.row.1.page.2")));
    }

    /** A group that cuts an item, or a divider at a row's end, is a problem and nothing is kept. */
    @Test
    public void aGroupThatCutsAnItemIsRefused() {
        assertFalse(parse(lines("bar.terminal.row.1", "(a b)x2", "bar.terminal.row.1.line.2", "c*3")).ok());
        assertFalse(parse(lines("bar.terminal.row.1", "divider a")).ok());
        assertFalse(parse(lines("bar.terminal.row.1", "(a b)x2")).ok());
        assertTrue(parse(lines("bar.terminal.row.1", "(a b)x2", "bar.terminal.row.1.line.2", "c d")).ok());
    }

    /** What is wrong in the top row is said at its own line, which has no number. */
    @Test
    public void aProblemInTheTopRowNamesItsLine() {
        DockLayoutText.Result result = parse(lines("bar.home.row.1", "apps*8", "bar.home.top", "clock*2 . cpu*0"));
        assertFalse(result.ok());
        assertEquals("bar.home.top", result.problems().get(0).id());
        result = parse(lines("bar.home.row.1", "apps*8", "bar.home.top", "clock*2 clock*2"));
        assertFalse(result.ok());
        for (DockLayoutText.Problem problem : result.problems()) assertEquals("bar.home.top", problem.id());
    }

    /** The top row is a Dock row: keys, a group and a divider on its line are kept, as written. */
    @Test
    public void theTopRowKeepsKeysGroupsAndDividers() {
        DockLayouts layouts = parsed(lines("bar.home.row.1", "apps*8", "bar.home.top", "(esc tab) divider cpu"));
        DockLayout home = layouts.of(DockLayoutKind.HOME);
        DockRow top = home.rows().get(StatusItems.topIndex(home));
        assertEquals(3, top.itemsOf(0).size());
        assertEquals(1, top.trim(0).groups().size());
        assertEquals(1, top.trim(0).dividers().size());
        assertEquals("(esc tab) divider cpu", inCells(DockLayoutText.format(layouts, null).get("bar.home.top")));
    }

    /** A divider after the last item stands where the item ends, and comes back. */
    @Test
    public void aDividerAfterTheLastItemIsKept() {
        DockLayouts layouts = parsed(lines("bar.terminal.row.1", "esc divider ."));
        DockRow row = layouts.of(DockLayoutKind.TERMINAL).rows().get(0);
        assertEquals(Collections.singletonList(new DockDivider(0, DockTestKit.C)), row.trim(0).dividers());
        // The width the item is written with says where the divider stands: no empty room is written after it.
        assertEquals("esc divider", inCells(DockLayoutText.format(layouts).get("bar.terminal.row.1")));
    }

    /** A button a user named divider keeps the word: the row still holds the button. */
    @Test
    public void aButtonNamedDividerIsStillAButton() {
        DockLayouts layouts = parsed(lines("bar.terminal.row.1", "esc divider tab",
            "bar.button.divider", "type \"---\", label \"Divider\""));
        DockRow row = layouts.of(DockLayoutKind.TERMINAL).rows().get(0);
        assertEquals(3, row.itemsOf(0).size());
        assertTrue(row.trim(0).dividers().isEmpty());
        assertEquals(layouts, parsed(DockLayoutText.format(layouts)));
    }

    /** The Assistant's widget took its button's place: a saved Dock has it where the button was, as wide. */
    @Test public void aSavedGoToAssistantButtonIsTheAssistantsWidget() {
        DockLayouts layouts = parsed(lines("bar.home.row.1", "esc (action:wall.assistant*2 tab) weather*2",
            "bar.terminal.row.1", "action:wall.assistant esc"));
        DockItem item = layouts.of(DockLayoutKind.HOME).rows().get(0).itemsOf(0).get(1);
        assertEquals(DockBlock.ASSISTANT, item.block());
        assertEquals(layouts.of(DockLayoutKind.HOME).rows().get(0).itemsOf(0).get(3).width(), item.width());
        assertEquals("each Dock has its own", DockBlock.ASSISTANT,
            layouts.of(DockLayoutKind.TERMINAL).rows().get(0).itemsOf(0).get(0).block());
        assertEquals(layouts, parsed(DockLayoutText.format(layouts)));
    }

    /** A button may be four lines tall and a widget three: the saved Dock is read all the same. */
    @Test public void aTallGoToAssistantButtonIsAWidgetAsTallAsOneMayBe() {
        for (String first : new String[] {"action:wall.assistant*2x4 a", "(action:wall.assistant*2)x4 a", "(action:wall.assistant*2x4 a)x4"}) {
            DockLayoutText.Result read = parse(lines("bar.terminal.row.1.show", "keyboard down",
                "bar.terminal.row.1", first, "bar.terminal.row.1.line.2", ". . b",
                "bar.terminal.row.1.line.3", ". . c", "bar.terminal.row.1.line.4", ". . d"));
            assertTrue(first + read.problems(), read.ok());
            DockItem item = read.layouts().of(DockLayoutKind.TERMINAL).rows().get(0).itemsOf(0).get(0);
            assertEquals(DockBlock.ASSISTANT, item.block());
            assertEquals(first.contains("*2x4") ? DockLimits.mostLines(DockBlock.ASSISTANT) : 1, item.height());
            assertFalse(first, DockLimits.check(read.layouts()).isProblem());
            assertEquals(read.layouts(), parsed(DockLayoutText.format(read.layouts())));
        }
    }

    /** The Dock has one of each widget: a second button, and one the user named, stay buttons, also read again. */
    @Test public void aSecondGoToAssistantButtonStaysAButton() {
        DockLayouts layouts = parsed(lines("bar.home.row.1", "action:wall.assistant esc action:wall.assistant"));
        assertFalse(DockLimits.all(layouts).toString(), DockLimits.check(layouts).isProblem());
        for (DockLayouts read : new DockLayouts[] {layouts, parsed(DockLayoutText.format(layouts))}) {
            java.util.List<DockItem> items = read.of(DockLayoutKind.HOME).rows().get(0).itemsOf(0);
            assertEquals(DockBlock.ASSISTANT, items.get(0).block());
            assertEquals(DockAct.action(DockLayoutText.ASSISTANT_ACTION), items.get(2).button().tap());
        }
        DockLayouts named = parsed(lines("bar.home.row.1", "ai esc", "bar.button.ai", "action wall.assistant, up: action drawer"));
        assertFalse(named.of(DockLayoutKind.HOME).rows().get(0).itemsOf(0).get(0).isBlock());
    }

    /** The Text size item is retired: a Dock saved with one holds the Switch text size button in its place. */
    @Test public void aSavedTextSizeItemIsTheSwitchTextSizeButton() {
        DockLayouts layouts = parsed(lines("bar.home.row.1", "esc text_size tab"));
        DockItem item = layouts.of(DockLayoutKind.HOME).rows().get(0).itemsOf(0).get(1);
        assertFalse(item.isBlock());
        assertEquals(DockAct.action(DockLayoutText.TEXT_SIZE_ACTION), item.button().tap());
        for (String line : DockLayoutText.format(layouts).values()) assertFalse(line, line.contains("text_size"));
    }

    /**
     * The Dock has one of each button: a saved Text size item beside the Switch text size button,
     * or a second Text size item, only leaves its room, so the layout still passes the limits
     * (review 2026-12-12).
     */
    @Test public void aSavedTextSizeItemNeverDoublesTheButton() {
        DockLayouts beside = parsed(lines("bar.home.top", "text_size", "bar.home.row.1",
            "esc action:" + DockLayoutText.TEXT_SIZE_ACTION + " tab"));
        assertFalse(DockLimits.all(beside).toString(), DockLimits.check(beside).isProblem());
        int buttons = 0;
        for (DockRow row : beside.of(DockLayoutKind.HOME).rows()) {
            for (DockItem item : row.itemsOf(0)) {
                if (!item.isBlock() && DockAct.action(DockLayoutText.TEXT_SIZE_ACTION).equals(item.button().tap())) buttons++;
            }
        }
        assertEquals(1, buttons);
        DockLayouts twice = parsed(lines("bar.home.top", "text_size", "bar.home.row.1", "esc text_size tab"));
        assertFalse(DockLimits.all(twice).toString(), DockLimits.check(twice).isProblem());
    }

    /** A player stored before its look could be picked keeps its buttons; every look reads back as written. */
    @Test
    public void nowPlayingsLookIsWrittenAfterItsName() {
        DockLayouts old = parsed(lines("bar.terminal.row.1", "media*4"));
        assertEquals(MediaLook.BUTTONS, old.of(DockLayoutKind.TERMINAL).rows().get(0).itemsOf(0).get(0).media());
        for (MediaLook look : Arrays.asList(MediaLook.BUTTONS, MediaLook.ADDED, MediaLook.ADDED.withBars(true).withHides(true),
            MediaLook.BUTTONS.withHides(true))) {
            DockItem player = DockItem.block(DockBlock.MEDIA, 0, 4 * DockTestKit.C).withMedia(look);
            DockLayouts layouts = DockTestKit.linked(DockTestKit.layout(DockTestKit.always(player)),
                DockTestKit.layout(DockTestKit.always(DockTestKit.key("esc", 0))));
            assertEquals(layouts, parsed(DockLayoutText.format(layouts)));
        }
        assertFalse(parse(lines("bar.terminal.row.1", "media:titel*4")).ok());
    }

    /** The Apps item's last page is part of its name, so it goes where the item goes; a plain one has none. */
    @Test
    public void theAppsWithTheirFrequentPageReadBackAsWritten() {
        assertFalse(parsed(lines("bar.terminal.row.1", "apps*4")).of(DockLayoutKind.TERMINAL).rows().get(0).itemsOf(0)
            .get(0).frequentPage());
        DockItem apps = DockItem.block(DockBlock.PINNED_APPS, 0, 4 * DockTestKit.C).withFrequentPage(true);
        DockLayouts layouts = DockTestKit.linked(DockTestKit.layout(DockTestKit.always(apps)),
            DockTestKit.layout(DockTestKit.always(apps.withFirst(2 * DockTestKit.C))));
        String text = DockLayoutText.format(layouts).toString();
        assertTrue(text, text.contains("apps:frequent"));
        assertEquals(layouts, parsed(DockLayoutText.format(layouts)));
    }
}
