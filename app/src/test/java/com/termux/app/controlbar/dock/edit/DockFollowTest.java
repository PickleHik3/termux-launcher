package com.termux.app.controlbar.dock.edit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * {@link DockFollow} against every kind of single edit, forwards and back, with each button's own number
 * known to the test: where all differ it is always found, and where many look alike it is found or let go,
 * never taken for another.
 */
public class DockFollowTest {

    private static final int C = DockLayout.UNITS / 10;

    /** A button by its own number, at a cell. */
    private static final class One {
        final int id;
        final int cell;
        final boolean changed;

        One(int id, int cell, boolean changed) {
            this.id = id;
            this.cell = cell;
            this.changed = changed;
        }
    }

    @Test
    public void aPickIsNeverTakenForAnother() {
        Random random = new Random(7);
        int followed = 0;
        for (int n = 0; n < 20000; n++) {
            List<List<One>> before = some(random);
            List<List<One>> after = edited(before, random);
            if (after.isEmpty()) continue;
            boolean back = random.nextBoolean();
            List<List<One>> from = back ? after : before;
            List<List<One>> to = back ? before : after;
            for (int kinds : new int[]{1, 2, 100}) {
                for (int r = 0; r < from.size(); r++) {
                    for (One one : from.get(r)) {
                        if (kinds < 100 && besideATwin(from.get(r), one, kinds)) continue;
                        DockEdit.Spot found = DockFollow.item(layout(from, kinds), layout(to, kinds),
                            DockEdit.Spot.of(r, 0, one.cell * C));
                        DockEdit.Spot stands = stands(to, one.id);
                        String told = show(from, kinds) + " -> " + show(to, kinds) + ", row " + r + " cell " + one.cell;
                        if (kinds == 100) assertEquals(told, stands, found);
                        else assertTrue(told + ": " + found, found == null || isIt(layout(to, kinds), stands, found));
                        if (kinds < 100 && found != null) followed++;
                    }
                }
            }
        }
        assertTrue("letting everything go is no answer", followed > 20000);
    }

    /** It, or its double on a row equal to its own in everything, which is the same to everybody. */
    private static boolean isIt(DockLayout in, DockEdit.Spot stands, DockEdit.Spot found) {
        return stands != null && found.first == stands.first
            && in.rows().get(found.row).equals(in.rows().get(stands.row));
    }

    /** Two alike on one row that pass each other cannot be told apart from the layouts alone. */
    private static boolean besideATwin(List<One> row, One one, int kinds) {
        for (One other : row) if (other != one && other.id % kinds == one.id % kinds) return true;
        return false;
    }

    private static List<List<One>> some(Random random) {
        List<List<One>> rows = new ArrayList<>();
        int id = 0;
        for (int r = 0, count = 1 + random.nextInt(4); r < count; r++) {
            List<One> row = new ArrayList<>();
            for (int cell = 0; cell < 3; cell++) if (random.nextBoolean()) row.add(new One(id++, cell, false));
            if (row.isEmpty()) row.add(new One(id++, random.nextInt(3), false));
            rows.add(row);
        }
        return rows;
    }

    /** {@code rows} after one edit: a row moved, or a button moved, taken off, put on, or changed. */
    private static List<List<One>> edited(List<List<One>> rows, Random random) {
        List<List<One>> out = new ArrayList<>();
        for (List<One> row : rows) out.add(new ArrayList<>(row));
        int edit = random.nextInt(6);
        int r = random.nextInt(out.size());
        if (edit == 0) {
            out.add(random.nextInt(out.size()), out.remove(r));
            return out;
        }
        if (edit == 1) {
            out.add(0, new ArrayList<>(Collections.singletonList(new One(50 + random.nextInt(2), random.nextInt(3), false))));
            return out;
        }
        List<One> row = out.get(r);
        int i = random.nextInt(row.size());
        One one = row.get(i);
        if (edit == 2) {
            row.set(i, new One(one.id, one.cell, true));
            return out;
        }
        row.remove(i);
        if (edit == 3) {
            // Onto New row.
            out.add(0, new ArrayList<>(Collections.singletonList(new One(one.id, random.nextInt(3), false))));
        } else if (edit == 4) {
            List<One> to = out.get(random.nextInt(out.size()));
            int cell = random.nextInt(3);
            for (One other : to) if (other.cell == cell) return Collections.emptyList();
            to.add(new One(one.id, cell, false));
            to.sort((a, b) -> a.cell - b.cell);
        }
        out.removeIf(List::isEmpty);
        return out;
    }

    private static DockEdit.Spot stands(List<List<One>> rows, int id) {
        for (int r = 0; r < rows.size(); r++) {
            for (One one : rows.get(r)) if (one.id == id) return DockEdit.Spot.of(r, 0, one.cell * C);
        }
        return null;
    }

    /** What a button shows: one of {@code kinds}; a changed one shows the next, which others may show too. */
    private static String name(One one, int kinds) {
        return "k" + (one.changed ? kinds == 100 ? one.id + 100 : one.id % kinds + 1 : one.id % kinds);
    }

    private static DockLayout layout(List<List<One>> rows, int kinds) {
        List<DockRow> out = new ArrayList<>();
        for (List<One> row : rows) {
            List<DockItem> items = new ArrayList<>();
            for (One one : row) items.add(DockItem.button(DockButton.of(DockAct.key(name(one, kinds))), one.cell * C, C));
            out.add(DockRow.of(DockRow.Show.ALWAYS, false, items));
        }
        return DockLayout.of(out);
    }

    private static String show(List<List<One>> rows, int kinds) {
        StringBuilder out = new StringBuilder();
        for (List<One> row : rows) {
            out.append('[');
            for (One one : row) out.append(one.cell).append(':').append(name(one, kinds)).append('#').append(one.id).append(' ');
            out.append(']');
        }
        return out.toString();
    }
}
