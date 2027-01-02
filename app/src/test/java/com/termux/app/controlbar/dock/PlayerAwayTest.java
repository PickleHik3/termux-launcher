package com.termux.app.controlbar.dock;

import static com.termux.app.controlbar.dock.DockTestKit.always;
import static com.termux.app.controlbar.dock.DockTestKit.block;
import static com.termux.app.controlbar.dock.DockTestKit.key;
import static com.termux.app.controlbar.dock.DockTestKit.layout;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockDivider;
import com.termux.app.controlbar.dock.model.DockGroup;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.controlbar.dock.model.DockTrim;
import com.termux.app.controlbar.dock.model.MediaLook;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** The Dock with nothing playing: the player that goes away then, and who takes its room. */
public class PlayerAwayTest {

    private static final int C = DockTestKit.C;

    private static DockItem player(int first, int width) {
        return block(DockBlock.MEDIA, first, width).withMedia(MediaLook.ADDED.withHides(true));
    }

    private static List<DockItem> left(DockItem... items) {
        return PlayerAway.without(layout(always(items))).rows().get(0).itemsOf(0);
    }

    @Test
    public void theAppsBesideItTakeItsRoomWhicheverSideTheyAreOn() {
        assertEquals(Arrays.asList(block(DockBlock.CLOCK, 0, 2), block(DockBlock.FREQUENT_APPS, 2, 8)),
            left(block(DockBlock.CLOCK, 0, 2), player(2, 3), block(DockBlock.FREQUENT_APPS, 5, 5)));
        assertEquals(Arrays.asList(block(DockBlock.PINNED_APPS, 0, 7), block(DockBlock.CLOCK, 7, 3)),
            left(block(DockBlock.PINNED_APPS, 0, 4), player(4, 3), block(DockBlock.CLOCK, 7, 3)));
    }

    @Test
    public void withoutAppsItsLeftDoesAndAtTheRowsStartItsRight() {
        assertEquals(Arrays.asList(key("esc", 0, 4), key("tab", 4)), left(key("esc", 0), player(1, 3), key("tab", 4)));
        assertEquals(Collections.singletonList(key("tab", 0, 4)), left(player(0, 3), key("tab", 3)));
    }

    @Test
    public void whatStandsApartKeepsItsSize() {
        assertEquals(Arrays.asList(key("esc", 0), key("tab", 8)), left(key("esc", 0), player(3, 3), key("tab", 8)));
    }

    @Test
    public void besideATallPlayerEachLinesItemWidensAndATallerOneDoesNot() {
        DockItem tall = player(1, 3).withHeight(2);
        DockItem above = key("esc", 0);
        DockItem below = key("tab", 0).withLine(1);
        DockRow row = always(above, below, tall).withLines(2);
        assertEquals(Arrays.asList(key("esc", 0, 4), key("tab", 0, 4).withLine(1)),
            PlayerAway.without(layout(row)).rows().get(0).itemsOf(0));
        DockItem taller = key("esc", 0).withHeight(2);
        DockRow beside = always(taller, player(1, 3), key("tab", 1).withLine(1)).withLines(2);
        assertEquals(Arrays.asList(taller, key("tab", 1).withLine(1)),
            PlayerAway.without(layout(beside)).rows().get(0).itemsOf(0));
    }

    @Test
    public void aGroupFollowsWhatWidenedAndADividerItCoversGoes() {
        DockTrim trim = DockTrim.of(Arrays.asList(TestGroups.group(0, 0, 2 * C), TestGroups.group(0, 5 * C, 2 * C)),
            Arrays.asList(new DockDivider(0, 2 * C), new DockDivider(0, 5 * C)));
        DockRow row = always(key("a", 0), key("b", 1), player(2, 3), key("c", 5), key("d", 6)).withTrim(0, trim);
        DockTrim after = PlayerAway.without(layout(row)).rows().get(0).trim(0);
        assertEquals(Arrays.asList(TestGroups.group(0, 0, 5 * C), TestGroups.group(0, 5 * C, 2 * C)), after.groups());
        assertEquals(Collections.singletonList(new DockDivider(0, 5 * C)), after.dividers());
    }

    @Test
    public void aRowItHadToItselfIsNotDrawnAndTheOthersKeepTheirPlace() {
        DockRow apps = always(block(DockBlock.PINNED_APPS, 0, 10));
        DockRow top = DockRow.of(DockRow.Show.TOP, false,
            Arrays.asList(block(DockBlock.CLOCK, 0, 3), player(0, 10).withLine(1))).withLines(2);
        DockLayout away = PlayerAway.without(layout(always(player(0, 10)), apps, top));
        assertEquals(3, away.rows().size());
        assertTrue(away.rows().get(0).isEmpty());
        assertSame(apps, away.rows().get(1));
        assertEquals("the top bar is one row high", 1, StatusItems.topRows(away, false).size());
    }

    @Test
    public void aPlayerThatStaysChangesNothing() {
        DockLayout stays = layout(always(block(DockBlock.MEDIA, 0, 3), key("esc", 3)));
        assertSame(stays, PlayerAway.without(stays));
    }

    /** Rows of any make, with a player somewhere: the rest stays, only ever wider, over nobody, in its group. */
    @Test
    public void inAnyRowTheOthersStayAndNeverOverlap() {
        Random random = new Random(27);
        int widened = 0;
        for (int n = 0; n < 20000; n++) {
            DockRow row = some(random);
            DockRow left = PlayerAway.without(layout(row)).rows().get(0);
            String told = row + " -> " + left;
            List<DockItem> before = new ArrayList<>(row.itemsOf(0));
            before.removeIf(item -> item.block() == DockBlock.MEDIA);
            assertEquals(told, before.size(), left.itemsOf(0).size());
            for (DockItem was : before) {
                DockItem is = named(left.itemsOf(0), was);
                assertTrue(told, is.first() <= was.first() && is.end() >= was.end() && is.height() <= was.height());
                assertTrue(told, is.first() >= 0 && is.end() <= DockLayout.UNITS && is.lineEnd() <= left.lines());
                if (is.width() > was.width()) widened++;
                for (DockItem other : left.itemsOf(0)) assertFalse(told, other != is && other.overlaps(is));
                assertEquals(told, grouped(row, was), grouped(left, is));
            }
            List<DockGroup> groups = left.trim(0).groups();
            for (DockGroup group : groups) {
                for (DockItem item : left.itemsOf(0)) assertTrue(told, !group.touches(item) || group.holds(item));
                for (DockGroup other : groups) assertFalse(told, other != group && other.overlaps(group));
            }
        }
        assertTrue("" + widened, widened > 5000);
    }

    private static boolean grouped(DockRow row, DockItem item) {
        for (DockGroup group : row.trim(0).groups()) if (group.holds(item)) return true;
        return false;
    }

    /** The same button: each has a name of its own. */
    private static DockItem named(List<DockItem> items, DockItem like) {
        for (DockItem item : items) if (item.isBlock() == like.isBlock() && item.withFirst(0).withWidth(C).withLine(0).withHeight(1)
            .equals(like.withFirst(0).withWidth(C).withLine(0).withHeight(1))) return item;
        throw new AssertionError(like + " is gone from " + items);
    }

    private static DockRow some(Random random) {
        int lines = 1 + random.nextInt(3);
        List<DockItem> items = new ArrayList<>();
        place(items, player(0, 1), lines, random);
        for (int tries = 0; tries < 12; tries++) {
            place(items, tries == 0 ? block(DockBlock.PINNED_APPS, 0, 1) : key("k" + tries, 0), lines, random);
        }
        List<DockGroup> groups = new ArrayList<>();
        for (int tries = 0; tries < 6; tries++) {
            int first = random.nextInt(10);
            int line = random.nextInt(lines);
            DockGroup group = new DockGroup(line, first * C, 1 + random.nextInt(lines - line), (1 + random.nextInt(10 - first)) * C);
            boolean fits = items.stream().allMatch(item -> !group.touches(item) || group.holds(item))
                && groups.stream().noneMatch(group::overlaps);
            if (fits) groups.add(group);
        }
        items.sort((a, b) -> a.line() != b.line() ? a.line() - b.line() : a.first() - b.first());
        return always(items.toArray(new DockItem[0])).withLines(lines)
            .withTrim(0, DockTrim.of(groups, Collections.emptyList()));
    }

    private static void place(List<DockItem> items, DockItem item, int lines, Random random) {
        int first = random.nextInt(10);
        int line = random.nextInt(lines);
        DockItem placed = item.withFirst(first * C).withWidth((1 + random.nextInt(Math.min(4, 10 - first))) * C)
            .withLine(line).withHeight(1 + random.nextInt(lines - line));
        if (items.stream().noneMatch(placed::overlaps)) items.add(placed);
    }
}
