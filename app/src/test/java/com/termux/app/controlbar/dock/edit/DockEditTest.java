package com.termux.app.controlbar.dock.edit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockTestHomes;
import com.termux.app.controlbar.dock.DockLayoutText;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockLimits;
import com.termux.app.controlbar.dock.DockNames;
import com.termux.app.controlbar.dock.DockRefusal;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockGroup;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.controlbar.dock.model.MediaLook;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** The Dock editor's operations: each works, each refusal says why, and nothing returns a layout the limits refuse. */
public class DockEditTest {

    private static final DockLayoutKind T = DockLayoutKind.TERMINAL;
    /** One cell of the shipped ten-cell grid, in units: the helpers below count in these. */
    private static final int C = DockLayout.UNITS / 10;

    private static DockItem key(String name, int first) {
        return DockItem.button(DockButton.of(DockAct.key(name)), first * C, C);
    }

    private static DockItem key(String name, int first, int width) {
        return DockItem.button(DockButton.of(DockAct.key(name)), first * C, width * C);
    }

    private static DockLayout layout(DockRow... rows) {
        return DockLayout.of(Arrays.asList(rows));
    }

    /**
     * Terminal: row 0 (always) esc, tab, up*2 at cells 2-3, down at 7; row 1 (keyboard down) on two
     * pages, left and right. Home: one row of the Pinned apps block, 8 cells wide. Linux apps linked.
     */
    private static DockLayouts base() {
        DockRow keys = DockRow.of(DockRow.Show.ALWAYS, false,
            Arrays.asList(key("esc", 0), key("tab", 1), key("up", 2, 2), key("down", 7)));
        DockRow pages = new DockRow(Arrays.asList(Arrays.asList(key("left", 0)), Arrays.asList(key("right", 0))),
            DockRow.Show.KEYBOARD_DOWN, false);
        DockRow apps = DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(DockBlock.PINNED_APPS, 0, 8 * C)));
        return DockLayouts.linked(layout(apps), layout(keys, pages));
    }

    private static final DockLayoutKind H = DockLayoutKind.HOME;

    /** Home with one row of two keys (the A-Z letters are drawn on Home only); Terminal as in {@link #base()}. */
    private static DockLayouts homeBase() {
        DockRow keys = DockRow.of(DockRow.Show.ALWAYS, false, Arrays.asList(key("esc", 0), key("tab", 1)));
        return DockLayouts.linked(layout(keys), base().of(T));
    }

    private static DockLayouts ok(DockEdit.Result result) {
        assertTrue("refused: " + result.message(), result.isOk());
        assertNull(result.message());
        assertFalse(String.valueOf(DockLimits.all(result.layouts())), DockLimits.check(result.layouts()).isProblem());
        return result.layouts();
    }

    private static String refused(DockEdit.Result result) {
        assertFalse("should have been refused", result.isOk());
        assertNull(result.layouts());
        String message = result.message();
        assertNotNull(message);
        assertFalse(message.isEmpty());
        // Plain words: no reason codes or class names.
        assertFalse(message, message.matches(".*[A-Z]{3,}_[A-Z_]+.*"));
        return message;
    }

    private static DockLayout term(DockLayouts layouts) {
        return layouts.of(T);
    }

    private static List<DockItem> items(DockLayouts layouts, int row, int page) {
        return term(layouts).rows().get(row).pages().get(page);
    }

    private static DockEdit.Spot spot(int row, int page, int first) {
        return DockEdit.Spot.of(row, page, first * C);
    }

    // ---- add ----

    @Test
    public void addButtonLandsInTheFirstFreeRun() {
        DockEdit.Result result = DockEdit.add(base(), T, 0, 0, DockButton.of(DockAct.key("home")));
        DockLayouts next = ok(result);
        assertEquals(spot(0, 0, 4), result.spot());
        assertEquals(5, items(next, 0, 0).size());
        assertEquals(DockLayout.STANDARD_WIDTH, items(next, 0, 0).get(3).width());
    }

    @Test
    public void addIntoAFullRowIsRefusedSayingThereIsNoRoom() {
        DockLayouts layouts = base();
        for (int i = 0; i < 20; i++) {
            DockEdit.Result result = DockEdit.add(layouts, T, 0, 0, DockButton.of(DockAct.key("home")));
            if (!result.isOk()) {
                assertTrue(refused(result).contains("no room"));
                return;
            }
            layouts = ok(result);
        }
        throw new AssertionError("the row never filled");
    }

    @Test
    public void addToAMissingRowOrPageIsRefused() {
        refused(DockEdit.add(base(), T, 5, 0, DockButton.of(DockAct.key("home"))));
        refused(DockEdit.add(base(), T, -1, 0, DockButton.of(DockAct.key("home"))));
        refused(DockEdit.add(base(), T, 0, 3, DockButton.of(DockAct.key("home"))));
    }

    @Test
    public void addABlockTheModelRefusesPassesTheModelsWords() {
        // A layout holds one A-Z item.
        DockLayouts withStrip = ok(DockEdit.add(homeBase(), H, 0, 0, DockBlock.AZ));
        DockLayouts room = ok(DockEdit.addRow(withStrip, H, 0, DockRow.Show.ALWAYS));
        String message = refused(DockEdit.add(room, H, 1, 0, DockBlock.AZ));
        assertTrue(message, message.contains("A-Z"));
        // The Pinned apps block twice at once.
        DockLayouts withApps = ok(DockEdit.add(base(), T, 0, 0, DockBlock.PINNED_APPS));
        assertTrue(refused(DockEdit.add(withApps, T, 1, 0, DockBlock.PINNED_APPS)).contains("Apps"));
    }

    @Test
    public void theAzItemIsAddedLikeAnyBlockAndSharesItsRow() {
        DockLayouts withAz = ok(DockEdit.add(homeBase(), H, 0, 0, DockBlock.AZ));
        DockRow row = withAz.of(H).rows().get(0);
        assertTrue(row.holds(DockBlock.AZ));
        // It takes half the line where the row has the room, beside the row's own items.
        for (DockItem item : row.itemsOf(0)) {
            if (item.block() == DockBlock.AZ) assertEquals(DockBlock.AZ.addWidth(), item.width());
        }
        // The table offers it until the layout holds one.
        assertTrue(DockPickerCatalogue.addable(homeBase().of(H), H, DockBlock.AZ));
        assertFalse(DockPickerCatalogue.addable(withAz.of(H), H, DockBlock.AZ));
        // It is never narrower than the fold's least, and grows by cells like any block.
        DockItem az = null;
        for (DockItem item : row.itemsOf(0)) if (item.block() == DockBlock.AZ) az = item;
        assertNotNull(az);
        refused(DockEdit.resize(withAz, H, spot(0, 0, az.first()), az.first(), DockBlock.AZ.leastWidth() - 1));
    }

    @Test
    public void theAzItemOfItsOwnRowTakesTheRowsShowAndNeverStandsOnTop() {
        // A row of nothing but the item: a side of Home is a Show it may take, and back.
        DockLayouts layouts = ok(DockEdit.addRow(homeBase(), H, 0, DockRow.Show.ALWAYS));
        layouts = ok(DockEdit.add(layouts, H, 1, 0, DockBlock.AZ));
        DockLayouts left = ok(DockEdit.setShow(layouts, H, 1, DockRow.Show.LEFT));
        assertTrue(left.of(H).rows().get(1).isSide());
        ok(DockEdit.setShow(left, H, 1, DockRow.Show.ALWAYS));
        // It stands in the Dock or beside Home, never on top.
        assertEquals(DockEdit.AZ_NOT_ON_TOP, refused(DockEdit.setShow(layouts, H, 1, DockRow.Show.TOP)));
        // Beside others the row is no side column.
        DockLayouts shared = ok(DockEdit.add(homeBase(), H, 0, 0, DockBlock.AZ));
        refused(DockEdit.setShow(shared, H, 0, DockRow.Show.LEFT));
    }

    @Test
    public void theAzItemIsOfferedAndAddedOnTerminalAndLinuxAppsOnceEach() {
        assertTrue(DockPickerCatalogue.addable(base().of(T), T, DockBlock.AZ));
        assertTrue(DockPickerCatalogue.addable(base().of(T), DockLayoutKind.LINUX_APPS, DockBlock.AZ));
        boolean offered = false;
        for (DockPickerCatalogue.Entry entry : DockPickerCatalogue.table(base().of(T), T)) {
            offered |= entry.id.equals("block:" + DockBlock.AZ.id());
        }
        assertTrue(offered);
        DockLayouts withAz = ok(DockEdit.add(base(), T, 0, 0, DockBlock.AZ));
        assertTrue(withAz.of(T).rows().get(0).holds(DockBlock.AZ));
        assertFalse(DockPickerCatalogue.addable(withAz.of(T), T, DockBlock.AZ));
        assertEquals(DockRefusal.BLOCK_TWICE_HERE.english, refused(DockEdit.add(withAz, T, 0, 0, DockBlock.AZ)));
    }

    @Test
    public void addingTheAzItemToTheTopRowIsRefusedByName() {
        DockRow keys = DockRow.of(DockRow.Show.ALWAYS, false, Arrays.asList(key("esc", 0), key("tab", 1)));
        DockRow top = DockRow.of(DockRow.Show.TOP, false, Collections.<DockItem>emptyList());
        DockLayouts withTop = DockLayouts.linked(layout(keys, top), base().of(T));
        assertEquals(DockEdit.AZ_NOT_ON_TOP, refused(DockEdit.add(withTop, H, 1, 0, DockBlock.AZ)));
    }

    @Test
    public void addATextButtonCreatesANameThatRoundTrips() {
        DockButton text = DockButton.of(DockAct.text("ls -la", true));
        DockEdit.Result result = DockEdit.add(base(), T, 0, 0, text);
        DockLayouts next = ok(result);
        DockButton placed = items(next, 0, 0).get(3).button();
        assertNotNull(placed.name());
        assertEquals(placed, next.buttons().get(placed.name()));
        assertRoundTrips(next);
        // The same text again reuses the name.
        DockLayouts twice = ok(DockEdit.add(next, T, 0, 0, text));
        assertEquals(1, twice.buttons().size());
    }

    @Test
    public void addTolerantOfNulls() {
        refused(DockEdit.add(null, T, 0, 0, DockButton.of(DockAct.key("home"))));
        refused(DockEdit.add(base(), null, 0, 0, DockButton.of(DockAct.key("home"))));
        refused(DockEdit.add(base(), T, 0, 0, (DockButton) null));
        refused(DockEdit.add(base(), T, 0, 0, (DockBlock) null));
    }

    @Test
    public void shippedLayoutsSurviveAddThenRemoveForEveryFlagSet() {
        int added = 0;
        for (int flags = 0; flags < 8; flags++) {
            DockLayouts shipped = DockLayoutDefaults.shipped((flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0);
            for (DockLayoutKind kind : new DockLayoutKind[]{DockLayoutKind.HOME, T}) {
                DockLayout layout = shipped.of(kind);
                for (int r = 0; r < layout.rows().size(); r++) {
                    for (int p = 0; p < layout.rows().get(r).pages().size(); p++) {
                        // The shipped rows fill their line: the last item of the page makes room.
                        List<DockItem> page = layout.rows().get(r).pages().get(p);
                        if (page.isEmpty()) continue;
                        DockItem last = page.get(page.size() - 1);
                        DockEdit.Result cleared = DockEdit.remove(shipped, kind, DockEdit.Spot.of(r, p, last.first(), last.line()));
                        if (!cleared.isOk()) continue;
                        DockLayouts roomy = ok(cleared);
                        DockEdit.Result add = DockEdit.add(roomy, kind, r, p, DockButton.of(DockAct.key("home")));
                        if (!add.isOk()) {
                            refused(add);
                            continue;
                        }
                        added++;
                        DockLayouts after = ok(add);
                        assertEquals("flags " + flags + " " + kind + " row " + r, roomy,
                            ok(DockEdit.remove(after, kind, add.spot())));
                    }
                }
            }
        }
        assertTrue("some shipped row had room", added > 0);
    }

    // ---- remove ----

    @Test
    public void removeTakesTheItemOut() {
        DockLayouts next = ok(DockEdit.remove(base(), T, spot(0, 0, 1)));
        assertEquals(3, items(next, 0, 0).size());
    }

    @Test
    public void removeFindsAWideItemByAnyOfItsCells() {
        DockLayouts next = ok(DockEdit.remove(base(), T, spot(0, 0, 3)));
        assertEquals(3, items(next, 0, 0).size());
    }

    @Test
    public void removingTheLastItemOfAPageKeepsTheEmptyPage() {
        DockLayouts next = ok(DockEdit.remove(base(), T, spot(1, 1, 0)));
        assertEquals(2, term(next).rows().get(1).pages().size());
        assertTrue(items(next, 1, 1).isEmpty());
    }

    @Test
    public void removingLastItemKeepsLaterPagesAligned() {
        DockRow a = new DockRow(Arrays.asList(Arrays.asList(key("esc", 0)), Arrays.asList(key("tab", 0)),
            Arrays.asList(key("up", 0))), DockRow.Show.ALWAYS, false);
        DockRow b = new DockRow(Arrays.asList(Arrays.asList(key("left", 0)), Arrays.asList(key("right", 0)),
            Arrays.asList(key("down", 0))), DockRow.Show.ALWAYS, false);
        DockLayouts layouts = DockLayouts.linked(layout(DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(DockBlock.PINNED_APPS, 0, 8 * C)))), layout(a, b));
        DockLayouts next = ok(DockEdit.remove(layouts, T, spot(0, 1, 0)));
        assertEquals(3, term(next).rows().get(0).pages().size());
        assertTrue(items(next, 0, 1).isEmpty());
        assertEquals(items(layouts, 0, 2), items(next, 0, 2));
        assertEquals(term(layouts).rows().get(1), term(next).rows().get(1));
    }

    @Test
    public void rejectsNonRoundTrippableAppSpec() {
        refused(DockEdit.add(base(), T, 0, 0, DockButton.of(DockAct.app("org.example.app\u0000"))));
        refused(DockEdit.add(base(), T, 0, 0, DockButton.of(DockAct.key("a\u0000"))));
    }

    @Test
    public void removingTheLastItemOfAOnePageRowKeepsTheRow() {
        DockLayouts one = ok(DockEdit.remove(base(), T, spot(1, 1, 0)));
        DockLayouts next = ok(DockEdit.remove(one, T, spot(1, 0, 0)));
        assertEquals(2, term(next).rows().size());
        assertTrue(items(next, 1, 0).isEmpty());
    }

    @Test
    public void removeWhatIsNotThereIsRefused() {
        refused(DockEdit.remove(base(), T, spot(0, 0, 5)));
        refused(DockEdit.remove(base(), T, spot(9, 0, 0)));
        refused(DockEdit.remove(base(), T, null));
    }

    @Test
    public void theStripNeedsNoPinnedApps() {
        DockLayout home = DockTestHomes.home(false, false, true);
        DockLayouts layouts = DockLayouts.linked(home, term(base()));
        // Row 0 is the apps row, row 1 the strip: the fan is the floating strip, not the apps row.
        DockEdit.Spot apps = spot(0, 0, 0);
        ok(DockEdit.remove(layouts, DockLayoutKind.HOME, apps));
    }

    // ---- rows and pages ----

    @Test
    public void addRowInsertsAnEmptyRowAndItRoundTrips() {
        DockEdit.Result result = DockEdit.addRow(base(), T, 0, DockRow.Show.TYPING);
        DockLayouts next = ok(result);
        assertEquals(3, term(next).rows().size());
        assertEquals(DockRow.Show.TYPING, term(next).rows().get(1).show());
        assertTrue(items(next, 1, 0).isEmpty());
        assertEquals(spot(1, 0, 0), result.spot());
        assertRoundTrips(next);
        DockLayouts top = ok(DockEdit.addRow(base(), T, -1, DockRow.Show.ALWAYS));
        assertTrue(items(top, 0, 0).isEmpty());
    }

    @Test
    public void addRowPastTheRowLimitIsRefused() {
        DockLayouts layouts = base();
        // Two counted rows show with the keyboard down already.
        layouts = ok(DockEdit.addRow(layouts, T, 1, DockRow.Show.ALWAYS));
        layouts = ok(DockEdit.addRow(layouts, T, 1, DockRow.Show.ALWAYS));
        String message = refused(DockEdit.addRow(layouts, T, 1, DockRow.Show.ALWAYS));
        assertTrue(message, message.startsWith("At most"));
        refused(DockEdit.addRow(base(), T, 7, DockRow.Show.ALWAYS));
        refused(DockEdit.addRow(base(), T, 0, null));
    }

    /** Home: the Pinned apps over a, then two keys in one group, on a row of the keyboard down. */
    private static DockLayouts appsOverAGroup() {
        DockRow apps = DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(DockBlock.PINNED_APPS, 0, 10 * C)));
        DockRow tools = DockRow.of(DockRow.Show.KEYBOARD_DOWN, false,
            Arrays.asList(key("a", 0), key("home", 6), key("end", 7, 2)));
        tools = tools.withTrim(0, tools.trim(0).withGroups(Collections.singletonList(
            new DockGroup(0, 6 * C, 1, 3 * C))));
        return DockLayouts.linked(layout(apps, tools), base().of(T));
    }

    private static String names(DockLayouts layouts, DockLayoutKind kind) {
        StringBuilder out = new StringBuilder();
        for (DockRow row : layouts.of(kind).rows()) {
            out.append('[');
            String gap = "";
            for (DockItem item : row.itemsOf(0)) {
                out.append(gap).append(item.isBlock() ? "apps" : item.button().tap().value());
                gap = " ";
            }
            out.append(']');
        }
        return out.toString();
    }

    @Test
    public void oneOfAGroupGoesUnderItsOldRowAndTheOtherStaysPut() {
        DockLayouts before = appsOverAGroup();
        DockEdit.Result result = DockEdit.moveToNewRow(before, H, spot(1, 0, 7), false, 2, 7 * C);
        DockLayouts next = ok(result);
        assertTrue(names(next, H), names(next, H).startsWith("[apps][a home][end]"));
        assertEquals("the other stands where it did", 6 * C, next.of(H).rows().get(1).itemsOf(0).get(1).first());
        assertEquals("the new row shows when the old one does", DockRow.Show.KEYBOARD_DOWN, next.of(H).rows().get(2).show());
        assertEquals(spot(2, 0, 7), result.spot());
    }

    @Test
    public void aGroupGoesToARowOfItsOwnWhole() {
        DockLayouts next = ok(DockEdit.moveToNewRow(appsOverAGroup(), H, spot(1, 0, 6), true, 1, 0));
        assertTrue(names(next, H), names(next, H).startsWith("[apps][home end][a]"));
        DockRow made = next.of(H).rows().get(1);
        assertEquals(1, made.trim(0).groups().size());
        assertEquals(0, made.trim(0).groups().get(0).first());
        assertTrue("nothing is left of it where it was", next.of(H).rows().get(2).trim(0).groups().isEmpty());
    }

    /** On a Dock with every row in use, a thing alone in its row still changes place: its row moves. */
    @Test
    public void aThingAloneInItsRowTakesTheRowAlongEvenOnAFullDock() {
        List<DockRow> rows = new java.util.ArrayList<>();
        for (String name : new String[] {"a", "b", "c", "d"}) {
            rows.add(DockRow.of(DockRow.Show.KEYBOARD_DOWN, false, Collections.singletonList(key(name, 2))));
        }
        DockLayouts full = DockLayouts.linked(base().of(H), DockLayout.of(rows));
        DockLayouts next = ok(DockEdit.moveToNewRow(full, T, spot(3, 0, 2), false, 1, 5 * C));
        assertTrue(names(next, T), names(next, T).startsWith("[a][d][b][c]"));
        assertEquals(5 * C, items(next, 1, 0).get(0).first());
        // One of two in a row needs a row more, which there is no room for: nothing changes.
        rows.set(0, DockRow.of(DockRow.Show.KEYBOARD_DOWN, false, Arrays.asList(key("a", 2), key("e", 4))));
        refused(DockEdit.moveToNewRow(DockLayouts.linked(base().of(H), DockLayout.of(rows)), T, spot(0, 0, 4), false, 4, 0));
    }

    /** What stands on a later page keeps its page, and what turns with none stays on every page. */
    @Test
    public void aNewRowTurnsAsTheOldOneDid() {
        DockRow turning = new DockRow(Arrays.asList(Arrays.asList(key("a", 0)), Arrays.asList(key("b", 0), key("c", 1))),
            DockRow.Show.KEYBOARD_DOWN, false);
        DockRow still = DockRow.of(DockRow.Show.KEYBOARD_DOWN, true, Arrays.asList(key("d", 0), key("e", 1)));
        DockLayouts layouts = DockLayouts.linked(base().of(H), layout(turning, still));
        DockLayouts next = ok(DockEdit.moveToNewRow(layouts, T, spot(0, 1, 1), false, 0, 0));
        assertTrue(items(next, 0, 0).isEmpty());
        assertEquals("c", items(next, 0, 1).get(0).button().tap().value());
        next = ok(DockEdit.moveToNewRow(layouts, T, spot(1, 0, 1), false, 0, 0));
        assertTrue(term(next).rows().get(0).everyPage());
    }

    @Test
    public void removeRowAndMoveRow() {
        DockLayouts next = ok(DockEdit.removeRow(base(), T, 0));
        assertEquals(1, term(next).rows().size());
        DockLayouts moved = ok(DockEdit.moveRow(base(), T, 0, 1));
        assertEquals(term(base()).rows().get(0), term(moved).rows().get(1));
        assertEquals(term(base()).rows().get(1), term(moved).rows().get(0));
        refused(DockEdit.removeRow(base(), T, 2));
        refused(DockEdit.moveRow(base(), T, 0, 2));
        refused(DockEdit.moveRow(base(), T, -1, 0));
    }

    @Test
    public void setShowAndEveryPage() {
        DockLayouts next = ok(DockEdit.setShow(base(), T, 0, DockRow.Show.TYPING));
        assertEquals(DockRow.Show.TYPING, term(next).rows().get(0).show());
        DockLayouts every = ok(DockEdit.setEveryPage(base(), T, 1, true));
        assertTrue(term(every).rows().get(1).everyPage());
        refused(DockEdit.setShow(base(), T, 4, DockRow.Show.ALWAYS));
        refused(DockEdit.setShow(base(), T, 0, null));
        refused(DockEdit.setEveryPage(base(), T, 4, true));
    }

    @Test
    public void addPageAndRemovePage() {
        DockEdit.Result result = DockEdit.addPage(base(), T, 0);
        DockLayouts next = ok(result);
        assertEquals(2, term(next).rows().get(0).pages().size());
        assertEquals(spot(0, 1, 0), result.spot());
        DockLayouts back = ok(DockEdit.removePage(next, T, 0, 1));
        assertEquals(base(), back);
        DockLayouts fewer = ok(DockEdit.removePage(base(), T, 1, 0));
        assertEquals(1, term(fewer).rows().get(1).pages().size());
        assertEquals("right", items(fewer, 1, 0).get(0).button().tap().value());
    }

    @Test
    public void aRowKeepsAtLeastOnePage() {
        assertTrue(refused(DockEdit.removePage(base(), T, 0, 0)).contains("at least one page"));
        refused(DockEdit.removePage(base(), T, 1, 5));
        refused(DockEdit.removePage(base(), T, 7, 0));
        refused(DockEdit.addPage(base(), T, 7));
    }

    // ---- move ----

    @Test
    public void moveToFreeCells() {
        DockEdit.Result result = DockEdit.move(base(), T, spot(0, 0, 0), 0, 0, 5 * C);
        DockLayouts next = ok(result);
        assertEquals(spot(0, 0, 5), result.spot());
        assertEquals("esc", items(next, 0, 0).get(2).button().tap().value());
    }

    @Test
    public void moveCountsItsOwnCellsAsFree() {
        // up spans 2-3; shifting it one cell onto 3-4 overlaps only itself and a free cell.
        DockLayouts next = ok(DockEdit.move(base(), T, spot(0, 0, 2), 0, 0, 3 * C));
        assertEquals(3 * C, items(next, 0, 0).get(2).first());
        assertEquals(2 * C, items(next, 0, 0).get(2).width());
    }

    @Test
    public void anItemLetGoOnAnotherRowsItemPartsThatRow() {
        DockLayouts next = ok(DockEdit.move(base(), T, spot(0, 0, 0), 1, 1, 0));
        assertEquals("tab", items(next, 0, 0).get(0).button().tap().value());
        assertEquals("esc", items(next, 1, 1).get(0).button().tap().value());
        assertEquals("right", items(next, 1, 1).get(1).button().tap().value());
    }

    @Test
    public void moveAtTheGridsEdges() {
        // The wide item cannot start on the last cell, nor before the first.
        refused(DockEdit.move(base(), T, spot(0, 0, 2), 0, 0, 9 * C));
        refused(DockEdit.move(base(), T, spot(0, 0, 2), 0, 0, -1));
        // It can end exactly on the last cell.
        DockLayouts next = ok(DockEdit.move(base(), T, spot(0, 0, 2), 0, 0, 8 * C));
        assertEquals(DockLayout.UNITS, items(next, 0, 0).get(3).end());
        // A button can sit on the very first and very last cell.
        ok(DockEdit.move(base(), T, spot(0, 0, 7), 0, 0, 9 * C));
        refused(DockEdit.move(base(), T, spot(0, 0, 7), 0, 0, 10 * C));
    }

    @Test
    public void moveToAnotherRowAndPage() {
        DockLayouts next = ok(DockEdit.move(base(), T, spot(0, 0, 0), 1, 0, 4 * C));
        assertEquals(3, items(next, 0, 0).size());
        assertEquals(2, items(next, 1, 0).size());
        refused(DockEdit.move(base(), T, spot(0, 0, 0), 1, 9, 4 * C));
        refused(DockEdit.move(base(), T, spot(0, 0, 0), 9, 0, 4 * C));
    }

    @Test
    public void aBlockMovedToAnotherRowObeysTheBlockRules() {
        // The place chip shows with the keyboard down in row 0 and while typing in row 1.
        DockLayouts layouts = ok(DockEdit.setShow(base(), T, 0, DockRow.Show.KEYBOARD_DOWN));
        layouts = ok(DockEdit.add(layouts, T, 0, 0, DockBlock.PLACE));
        layouts = ok(DockEdit.setShow(layouts, T, 1, DockRow.Show.TYPING));
        layouts = ok(DockEdit.add(layouts, T, 1, 0, DockBlock.PLACE));
        layouts = ok(DockEdit.addRow(layouts, T, 1, DockRow.Show.ALWAYS));
        DockEdit.Spot chip = spot(1, 0, 1);
        // Into a row shown in both states it would show twice at once with row 0.
        assertTrue(refused(DockEdit.move(layouts, T, chip, 2, 0, 0)).contains("place chip"));
        // Into a row shown at the same time as no other chip, it moves.
        DockLayouts typing = ok(DockEdit.setShow(layouts, T, 2, DockRow.Show.TYPING));
        DockLayouts moved = ok(DockEdit.move(typing, T, chip, 2, 0, 0));
        assertEquals(DockBlock.PLACE, items(moved, 2, 0).get(0).block());
    }

    @Test
    public void moveNothingIsRefused() {
        refused(DockEdit.move(base(), T, spot(0, 0, 6), 0, 0, 5 * C));
        refused(DockEdit.move(base(), T, null, 0, 0, 5 * C));
    }

    // ---- resize ----

    @Test
    public void resizeWithinFreeCells() {
        DockEdit.Result result = DockEdit.resize(base(), T, spot(0, 0, 7), 7 * C, 3 * C);
        DockLayouts next = ok(result);
        assertEquals(DockLayout.UNITS, items(next, 0, 0).get(3).end());
        DockLayouts leftward = ok(DockEdit.resize(base(), T, spot(0, 0, 7), 4 * C, 4 * C));
        assertEquals(4 * C, items(leftward, 0, 0).get(3).first());
        assertEquals(spot(0, 0, 4), DockEdit.resize(base(), T, spot(0, 0, 7), 4 * C, 4 * C).spot());
    }

    @Test
    public void resizeRefusalsAtTheEdges() {
        assertEquals("past the line's end", "It cannot be wider than the row.", refused(DockEdit.resize(base(), T, spot(0, 0, 7), 7 * C, 4 * C)));
        refused(DockEdit.resize(base(), T, spot(0, 0, 7), -1, 2 * C));
        refused(DockEdit.resize(base(), T, spot(0, 0, 0), 0, 2 * C));
        refused(DockEdit.resize(base(), T, spot(0, 0, 7), 7 * C, 0));
        refused(DockEdit.resize(base(), T, spot(0, 0, 6), 6 * C, 2 * C));
        refused(DockEdit.resize(base(), T, null, 0, 2 * C));
    }

    @Test
    public void aBlockResizesFromItsMinimumToTheRow() {
        DockLayouts layouts = base();
        DockEdit.Spot apps = spot(0, 0, 0);
        DockLayouts narrow = ok(DockEdit.resize(layouts, DockLayoutKind.HOME, apps, 0, DockBlock.PINNED_APPS.leastWidth()));
        assertEquals(DockBlock.PINNED_APPS.leastWidth(), narrow.of(DockLayoutKind.HOME).rows().get(0).pages().get(0).get(0).width());
        ok(DockEdit.resize(layouts, DockLayoutKind.HOME, apps, 0, 10 * C));
        assertEquals("The Apps item cannot be narrower.", refused(DockEdit.resize(layouts, DockLayoutKind.HOME, apps, 0, 2 * C)));
        refused(DockEdit.resize(layouts, DockLayoutKind.HOME, apps, 0, 0));
    }

    // ---- pills ----

    // ---- setButton ----

    @Test
    public void setButtonCreatesAndReusesANameAndRoundTrips() {
        DockButton text = new DockButton(DockAct.text("git stash", true), null, "Stash", null);
        DockLayouts first = ok(DockEdit.setButton(base(), T, spot(0, 0, 0), text));
        DockButton placed = items(first, 0, 0).get(0).button();
        assertEquals("stash", placed.name());
        assertRoundTrips(first);
        DockLayouts second = ok(DockEdit.setButton(first, T, spot(0, 0, 1), text));
        assertEquals(placed, items(second, 0, 0).get(1).button());
        assertEquals(1, second.buttons().size());
        // A different button with the same label gets its own name.
        DockButton other = new DockButton(DockAct.text("git log", true), null, "Status", null);
        DockLayouts third = ok(DockEdit.setButton(second, T, spot(0, 0, 3), other));
        assertEquals(2, third.buttons().size());
        assertRoundTrips(third);
    }

    @Test
    public void aSecondKeyAndALabelNeedNames() {
        DockButton withUp = new DockButton(DockAct.key("tab"), DockAct.key("esc"), null, null);
        DockLayouts next = ok(DockEdit.setButton(base(), T, spot(0, 0, 0), withUp));
        assertNotNull(items(next, 0, 0).get(0).button().name());
        assertRoundTrips(next);
        DockButton labelled = new DockButton(DockAct.key("tab"), null, "Tabby", null);
        DockLayouts labelledNext = ok(DockEdit.setButton(base(), T, spot(0, 0, 0), labelled));
        assertNotNull(items(labelledNext, 0, 0).get(0).button().name());
        assertRoundTrips(labelledNext);
    }

    @Test
    public void aKeySequenceAndAnAppRoundTrip() {
        DockButton sequence = DockButton.of(DockAct.keys(Arrays.asList("ctrl+b", "d")));
        DockLayouts next = ok(DockEdit.setButton(base(), T, spot(0, 0, 0), sequence));
        assertRoundTrips(next);
        DockButton app = DockButton.of(DockAct.app("org.mozilla.firefox", null));
        assertRoundTrips(ok(DockEdit.add(next, T, 0, 0, app)));
    }

    @Test
    public void setButtonRefusals() {
        refused(DockEdit.setButton(base(), T, spot(0, 0, 6), DockButton.of(DockAct.key("end"))));
        refused(DockEdit.setButton(base(), T, spot(0, 0, 0), null));
        refused(DockEdit.setButton(base(), T, null, DockButton.of(DockAct.key("end"))));
        refused(DockEdit.setButton(base(), DockLayoutKind.HOME, spot(0, 0, 0), DockButton.of(DockAct.key("end"))));
        // A key that cannot be stored.
        refused(DockEdit.setButton(base(), T, spot(0, 0, 0), DockButton.of(DockAct.key("two words"))));
    }

    // ---- the layout ----

    // ---- link ----

    @Test
    public void editingLinuxAppsWhileLinkedTellsTheCallerToUnlink() {
        String message = refused(DockEdit.add(base(), DockLayoutKind.LINUX_APPS, 0, 0, DockButton.of(DockAct.key("home"))));
        assertTrue(message, message.contains("Unlink"));
        refused(DockEdit.remove(base(), DockLayoutKind.LINUX_APPS, spot(0, 0, 0)));
        refused(DockEdit.addRow(base(), DockLayoutKind.LINUX_APPS, 0, DockRow.Show.ALWAYS));
    }

    @Test
    public void unlinkThenEditLinuxAppsAloneThenLinkDropsIt() {
        DockLayouts split = ok(DockEdit.unlink(base()));
        assertFalse(split.isLinked());
        assertEquals(term(base()), split.of(DockLayoutKind.LINUX_APPS));
        DockLayouts edited = ok(DockEdit.add(split, DockLayoutKind.LINUX_APPS, 0, 0, DockButton.of(DockAct.key("home"))));
        assertEquals(term(base()), edited.of(T));
        assertEquals(5, edited.of(DockLayoutKind.LINUX_APPS).rows().get(0).pages().get(0).size());
        DockLayouts joined = ok(DockEdit.link(edited));
        assertTrue(joined.isLinked());
        assertEquals(term(base()), joined.of(DockLayoutKind.LINUX_APPS));
        refused(DockEdit.link(joined));
        refused(DockEdit.unlink(split));
    }

    // ---- reset ----

    @Test
    public void resetPutsOneKindBackToShipped() {
        DockLayouts shipped = DockLayoutDefaults.shipped(true, false, false);
        // The shipped rows fill their line: the last item of the first makes room for the key.
        DockLayouts roomy = ok(DockEdit.remove(shipped, T, spot(0, 0, 9)));
        DockLayouts edited = ok(DockEdit.add(roomy, T, 0, 0, DockButton.of(DockAct.key("home"))));
        edited = ok(DockEdit.addRow(edited, DockLayoutKind.HOME, 0, DockRow.Show.TYPING));
        edited = ok(DockEdit.add(edited, DockLayoutKind.HOME, 1, 0, DockButton.of(DockAct.key("tab"))));
        DockLayouts back = ok(DockEdit.reset(edited, T, shipped));
        assertEquals(shipped.of(T), back.of(T));
        assertEquals(edited.of(DockLayoutKind.HOME), back.of(DockLayoutKind.HOME));
        DockLayouts home = ok(DockEdit.reset(edited, DockLayoutKind.HOME, shipped));
        assertEquals(shipped.of(DockLayoutKind.HOME), home.of(DockLayoutKind.HOME));
    }

    @Test
    public void resettingLinuxAppsRelinksItWhenShippedIsLinked() {
        DockLayouts own = DockLayoutDefaults.shipped(true, false, false);
        DockLayouts shipped = DockLayouts.linked(own.of(DockLayoutKind.HOME), own.of(T));
        DockLayouts split = ok(DockEdit.unlink(shipped));
        DockLayouts back = ok(DockEdit.reset(split, DockLayoutKind.LINUX_APPS, shipped));
        assertTrue(back.isLinked());
        refused(DockEdit.reset(null, T, shipped));
        refused(DockEdit.reset(split, T, null));
    }

    // ---- helpers ----

    private static void assertRoundTrips(DockLayouts layouts) {
        Map<String, String> lines = DockLayoutText.format(layouts, DockNames.INSTANCE);
        DockLayoutText.Result parsed = DockLayoutText.parse(lines);
        assertTrue(String.valueOf(parsed.problems()), parsed.problems().isEmpty());
        assertEquals(layouts, parsed.layouts());
    }

    @Test
    public void everyBlockIsAddedAtItsOwnSmallestWidthAndNoNarrower() {
        for (DockBlock block : DockBlock.values()) {
            // The A-Z letters are drawn on Home only; every other block goes into Terminal.
            DockLayoutKind kind = block == DockBlock.AZ ? H : T;
            DockLayouts layouts = block == DockBlock.AZ ? ok(DockEdit.addRow(homeBase(), H, 0, DockRow.Show.TYPING))
                : ok(DockEdit.addRow(base(), T, 1, DockRow.Show.TYPING));
            int at = block == DockBlock.AZ ? 1 : 2;
            DockEdit.Result added = DockEdit.add(layouts, kind, at, 0, block);
            DockLayouts next = ok(added);
            DockItem item = next.of(kind).rows().get(at).pages().get(0).get(0);
            // Status is added with room for its three pieces; it can still be narrowed to its least.
            assertEquals(block.toString(), block.addWidth(), item.width());
            if (block.leastWidth() > 1) {
                refused(DockEdit.resize(next, kind, added.spot(), item.first(), block.leastWidth() - 1));
            }
        }
    }

    @Test
    public void theAppsRowsAzSwitchSeesAnAzItemThatSharesARow() {
        int cells = 10;
        DockRow shared = DockRow.of(DockRow.Show.ALWAYS, true, Arrays.asList(
            DockItem.block(DockBlock.PINNED_APPS, 0, (cells - 3) * C),
            DockItem.block(DockBlock.AZ, (cells - 3) * C, 3 * C)));
        DockLayouts layouts = DockLayouts.linked(layout(shared), DockLayoutDefaults.terminal());
        DockLayoutKind home = DockLayoutKind.HOME;
        assertTrue(DockEdit.hasAzStrip(layouts.of(home), 0));
        // Turning it on with one standing changes nothing; turning it off takes the item away.
        DockEdit.Result on = DockEdit.setAzStrip(layouts, home, 0, true);
        assertTrue(on.isOk());
        assertEquals(layouts.of(home), on.layouts().of(home));
        DockLayouts off = ok(DockEdit.setAzStrip(layouts, home, 0, false));
        assertFalse(DockEdit.hasAzStrip(off.of(home), 0));
        assertTrue(off.of(home).rows().get(0).holds(DockBlock.PINNED_APPS));
    }

    /** The Pinned apps card's A-Z chip on a Workspace: the strip goes under its pinned apps (2026-12-13). */
    @Test
    public void theAzChipPutsTheStripUnderAWorkspacesPinnedApps() {
        DockLayouts layouts = DockLayouts.linked(DockLayoutDefaults.home(false, false), DockLayoutDefaults.terminal());
        DockLayoutKind terminal = DockLayoutKind.TERMINAL;
        assertTrue(layouts.of(terminal).rows().get(0).holds(DockBlock.PINNED_APPS));
        DockLayouts on = ok(DockEdit.setAzStrip(layouts, terminal, 0, true));
        assertTrue(DockEdit.hasAzStrip(on.of(terminal), 0));
        assertTrue(on.of(terminal).rows().get(1).holdsOnlyAz());
        assertFalse(DockLimits.check(on).isProblem());
        DockLayouts off = ok(DockEdit.setAzStrip(on, terminal, 0, false));
        assertFalse(DockEdit.hasAzStrip(off.of(terminal), 0));
    }

    @Test
    public void nowPlayingsLookGoesWithTheItemWhereverItIsMoved() {
        MediaLook look = MediaLook.ADDED.withBars(true);
        DockLayouts layouts = DockLayouts.linked(layout(DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.added(DockBlock.MEDIA, 0, 4 * C)))), base().of(T));
        DockEdit.Result set = DockEdit.setMediaLook(layouts, H, DockEdit.Spot.of(0, 0, 0), look);
        assertTrue(set.message(), set.isOk());
        DockEdit.Result moved = DockEdit.move(set.layouts(), H, DockEdit.Spot.of(0, 0, 0), 0, 0, 5 * C, 0);
        assertTrue(moved.message(), moved.isOk());
        assertEquals(look, DockEdit.itemAt(moved.layouts().of(H), moved.spot()).media());
    }

    /** Dropped into the apps beside them, the frequent apps leave the row with no hole: the apps take their room. */
    @Test
    public void theFrequentAppsLetGoIntoTheAppsBecomeTheirLastPage() {
        DockItem apps = DockItem.block(DockBlock.PINNED_APPS, 0, 5 * C);
        DockItem frequent = DockItem.block(DockBlock.FREQUENT_APPS, 5 * C, 5 * C);
        DockLayouts beside = DockLayouts.linked(layout(DockRow.of(DockRow.Show.ALWAYS, false, Arrays.asList(apps, frequent))),
            base().of(T));
        DockEdit.Result in = DockEdit.frequentInto(beside, H, DockEdit.Spot.of(0, 0, 5 * C), DockEdit.Spot.of(0, 0, 0));
        assertTrue(in.message(), in.isOk());
        assertEquals(Collections.singletonList(apps.withWidth(10 * C).withFrequentPage(true)),
            in.layouts().of(H).rows().get(0).itemsOf(0));
        assertEquals(DockEdit.Spot.of(0, 0, 0), in.spot());
        // The card's switch does the same with the item wherever it stands, and off gives a plain item back.
        DockLayouts over = DockLayouts.linked(layout(DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(frequent)), DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(apps))),
            base().of(T));
        DockLayouts on = ok(DockEdit.setFrequentPage(over, H, DockEdit.Spot.of(1, 0, 0), true));
        assertFalse("shown once", on.of(H).holds(DockBlock.FREQUENT_APPS));
        assertTrue(on.of(H).rows().get(1).frequentPage());
        assertEquals("not beside: they keep their width", 5 * C, on.of(H).rows().get(1).itemsOf(0).get(0).width());
        assertFalse(ok(DockEdit.setFrequentPage(on, H, DockEdit.Spot.of(1, 0, 0), false)).of(H).rows().get(1).frequentPage());
    }

    @Test
    public void theTopRowsAppsTakeNoFrequentPage() {
        DockLayouts top = DockLayouts.linked(layout(DockRow.of(DockRow.Show.TOP, false,
            Collections.singletonList(DockItem.block(DockBlock.PINNED_APPS, 0, 5 * C)))), base().of(T));
        assertFalse(DockEdit.frequentInto(top, H, null, DockEdit.Spot.of(0, 0, 0)).isOk());
    }
}
