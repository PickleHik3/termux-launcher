package com.termux.app.controlbar.dock.edit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockLimits;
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

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Dropping a Dock item among others: they part for it, groups in one piece, and Apps gives width on a full line. */
public class DockPartingTest {

    private static final DockLayoutKind T = DockLayoutKind.TERMINAL;
    private static final int C = DockLayout.UNITS / 10;

    private static DockItem key(String name, int first) {
        return DockItem.button(DockButton.of(DockAct.key(name)), first * C, C);
    }

    private static DockItem apps(int first, int width) {
        return DockItem.block(DockBlock.PINNED_APPS, first * C, width * C);
    }

    private static DockLayouts of(DockRow... rows) {
        DockLayout terminal = DockLayout.of(Arrays.asList(rows));
        return DockLayouts.linked(DockLayout.of(Collections.<DockRow>emptyList()), terminal);
    }

    private static DockRow row(DockItem... items) {
        return DockRow.of(DockRow.Show.ALWAYS, false, Arrays.asList(items));
    }

    private static DockRow grouped(DockRow row, int first, int width) {
        return row.withTrim(0, DockTrim.of(Collections.singletonList(new DockGroup(0, first * C, 1, width * C)),
            Collections.<DockDivider>emptyList()));
    }

    /** The Terminal Dock as it ships in shape: esc, Apps, and up down tab on one plate, with no free room. */
    private static DockLayouts full() {
        return of(grouped(row(key("esc", 0), apps(1, 6), key("up", 7), key("down", 8), key("tab", 9)), 7, 3));
    }

    private static DockLayouts ok(DockEdit.Result result) {
        assertTrue("refused: " + result.message(), result.isOk());
        assertFalse(String.valueOf(DockLimits.all(result.layouts())), DockLimits.check(result.layouts()).isProblem());
        return result.layouts();
    }

    private static String line(DockLayouts layouts, int row) {
        StringBuilder out = new StringBuilder();
        for (DockItem item : layouts.of(T).rows().get(row).pages().get(0)) {
            if (out.length() > 0) out.append(' ');
            out.append(item.isBlock() ? "apps" : item.button().tap().value()).append('@').append(item.first() / (float) C);
            if (item.width() != C) out.append('*').append(item.width() / (float) C);
        }
        return out.toString();
    }

    private static List<DockGroup> groups(DockLayouts layouts, int row) {
        return layouts.of(T).rows().get(row).trim(0).groups();
    }

    private static DockEdit.Spot spot(int row, int first) {
        return DockEdit.Spot.of(row, 0, first * C);
    }

    private static DockEdit.Result move(DockLayouts from, int row, int first, int toRow, float to) {
        return DockEdit.move(from, T, spot(row, first), toRow, 0, Math.round(to * C));
    }

    @Test
    public void aButtonPastTheMiddleOfAppsGoesToItsOtherSideOnAFullLine() {
        DockEdit.Result result = move(full(), 0, 0, 0, 5f);
        DockLayouts next = ok(result);
        assertEquals("apps@0.0*6.0 esc@6.0 up@7.0 down@8.0 tab@9.0", line(next, 0));
        assertEquals("the spot is where it landed, not where the finger was", spot(0, 6), result.spot());
        assertEquals("the plate beside it stands as it was",
            Collections.singletonList(new DockGroup(0, 7 * C, 1, 3 * C)), groups(next, 0));
    }

    @Test
    public void withFreeRoomBeyondItStillTakesThePlaceUnderTheFinger() {
        DockLayouts layouts = of(row(key("esc", 0), key("tab", 1), key("up", 2)));
        assertEquals("tab@0.0 up@1.0 esc@2.0", line(ok(move(layouts, 0, 0, 0, 2f)), 0));
        // Most of the way past the last one it stands beside it, and nothing else moves.
        assertEquals("tab@1.0 up@2.0 esc@3.0", line(ok(move(layouts, 0, 0, 0, 2.8f)), 0));
    }

    @Test
    public void appsPassesANarrowButtonAtTheLinesEnd() {
        assertEquals("apps@0.0*6.0 esc@6.0 up@7.0 down@8.0 tab@9.0", line(ok(move(full(), 0, 1, 0, 0f)), 0));
    }

    @Test
    public void shortOfItsMiddleNothingMoves() {
        assertEquals(line(full(), 0), line(ok(move(full(), 0, 0, 0, 2f)), 0));
    }

    @Test
    public void aButtonMovesAmongItsGroupsOwn() {
        DockLayouts next = ok(move(full(), 0, 7, 0, 8.8f));
        assertEquals("esc@0.0 apps@1.0*6.0 down@7.0 tab@8.0 up@9.0", line(next, 0));
        assertEquals(Collections.singletonList(new DockGroup(0, 7 * C, 1, 3 * C)), groups(next, 0));
    }

    @Test
    public void aButtonLeavesItsGroupAndAnotherJoinsIt() {
        DockLayouts out = ok(move(full(), 0, 8, 0, 0.2f));
        assertEquals("down@0.0 esc@1.0 apps@2.0*6.0 up@8.0 tab@9.0", line(out, 0));
        assertEquals(Collections.singletonList(new DockGroup(0, 8 * C, 1, 2 * C)), groups(out, 0));

        DockLayouts in = ok(move(full(), 0, 0, 0, 7.6f));
        assertEquals("apps@0.0*6.0 up@6.0 esc@7.0 down@8.0 tab@9.0", line(in, 0));
        assertEquals(Collections.singletonList(new DockGroup(0, 6 * C, 1, 4 * C)), groups(in, 0));
    }

    @Test
    public void aGroupPartsTheOthersInOnePiece() {
        DockEdit.Result result = DockEdit.moveGroup(full(), T, spot(0, 7), 0, 0, C);
        DockLayouts next = ok(result);
        assertEquals("esc@0.0 up@1.0 down@2.0 tab@3.0 apps@4.0*6.0", line(next, 0));
        assertEquals(Collections.singletonList(new DockGroup(0, C, 1, 3 * C)), groups(next, 0));
        assertEquals(spot(0, 1), result.spot());
    }

    @Test
    public void appsGivesTheWidthAFullLineLacks() {
        DockLayouts two = of(full().of(T).rows().get(0), row(key("left", 0)));
        assertEquals("esc@0.0 left@1.0 apps@2.0*5.0 up@7.0 down@8.0 tab@9.0", line(ok(move(two, 1, 0, 0, 1f)), 0));
        assertEquals("esc@0.0 apps@1.0*5.0 left@6.0 up@7.0 down@8.0 tab@9.0", line(ok(move(two, 1, 0, 0, 5.4f)), 0));
    }

    @Test
    public void aLineNothingCanGiveOnTakesASwapOrRefuses() {
        DockItem[] keys = new DockItem[10];
        String[] names = {"esc", "tab", "up", "down", "left", "right", "home", "end", "pgup", "pgdn"};
        for (int i = 0; i < 10; i++) keys[i] = key(names[i], i);
        DockLayouts layouts = of(row(keys), row(key("enter", 0), key("space", 5)));
        DockLayouts swapped = ok(move(layouts, 1, 0, 0, 3.4f));
        assertTrue(line(swapped, 0).contains("enter@3.0"));
        assertEquals("down@0.0 space@5.0", line(swapped, 1));
        DockLayouts wide = ok(DockEdit.resize(layouts, T, spot(1, 5), 5 * C, 2 * C));
        assertFalse(move(wide, 1, 5, 0, 3f).isOk());

        // Out of a group's middle it swaps too: the rest of the group keeps its places.
        DockLayouts group = of(row(keys), grouped(row(key("enter", 0), key("space", 1), key("a", 2)), 0, 3));
        assertEquals("enter@0.0 down@1.0 a@2.0", line(ok(move(group, 1, 1, 0, 3.4f)), 1));
    }

    @Test
    public void aNewButtonLandsWhereItIsLetGoAndATapPutsItBesideApps() {
        DockButton home = DockButton.of(DockAct.key("home"));
        int wide = DockEdit.DEFAULT_BUTTON_WIDTH;
        DockLayouts dropped = ok(DockEdit.addOnto(full(), T, spot(0, 1), home, null));
        DockItem first = dropped.of(T).rows().get(0).pages().get(0).get(1);
        assertEquals("home", first.button().tap().value());
        assertEquals(C, first.first());
        assertEquals(6 * C - wide, dropped.of(T).rows().get(0).pages().get(0).get(2).width());

        DockEdit.Result tapped = DockEdit.addBesideApps(full(), T, 0, 0, home, null);
        assertEquals(DockEdit.Spot.of(0, 0, 7 * C - wide), tapped.spot());
        assertEquals("outside the plate that stands there",
            Collections.singletonList(new DockGroup(0, 7 * C, 1, 3 * C)), groups(ok(tapped), 0));
    }

    @Test
    public void aDividerStaysBesideTheItemItFollowed() {
        DockLayouts layouts = of(row(key("esc", 0), key("tab", 1), key("up", 2), key("down", 5)));
        layouts = ok(DockEdit.toggleDivider(layouts, T, spot(0, 2)));
        DockLayouts next = ok(move(layouts, 0, 5, 0, 0.3f));
        assertEquals("down@0.0 esc@1.0 tab@2.0 up@3.0", line(next, 0));
        assertEquals(Collections.singletonList(new DockDivider(0, 3 * C)),
            next.of(T).rows().get(0).trim(0).dividers());
    }
}
