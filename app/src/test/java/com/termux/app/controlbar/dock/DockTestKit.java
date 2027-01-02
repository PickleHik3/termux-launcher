package com.termux.app.controlbar.dock;

import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Short builders for the Dock model's tests. */
final class DockTestKit {

    /** One cell of the shipped ten-cell grid, in units: the builders below count in these cells. */
    static final int C = DockLayout.UNITS / 10;

    private DockTestKit() {}

    /** A key one cell wide, standing at cell {@code first} of the shipped ten. */
    static DockItem key(String name, int first) {
        return DockItem.button(DockButton.of(DockAct.key(name)), first * C, C);
    }

    /** A key {@code width} cells wide at cell {@code first}. */
    static DockItem key(String name, int first, int width) {
        return DockItem.button(DockButton.of(DockAct.key(name)), first * C, width * C);
    }

    /** A block {@code width} cells wide at cell {@code first}. */
    static DockItem block(DockBlock block, int first, int width) {
        return DockItem.block(block, first * C, width * C);
    }

    static DockRow row(DockRow.Show show, boolean everyPage, DockItem... items) {
        return DockRow.of(show, everyPage, Arrays.asList(items));
    }

    static DockRow always(DockItem... items) {
        return row(DockRow.Show.ALWAYS, false, items);
    }

    static DockLayout layout(DockRow... rows) {
        return DockLayout.of(Arrays.asList(rows));
    }

    /** A layout of {@code count} rows, each holding one key, all shown as {@code show}. */
    static DockLayout rowsOf(int count, DockRow.Show show) {
        List<DockRow> rows = new ArrayList<>();
        for (int i = 0; i < count; i++) rows.add(row(show, false, key("esc", 0)));
        return DockLayout.of(rows);
    }

    static DockLayouts linked(DockLayout home, DockLayout terminal) {
        return DockLayouts.linked(home, terminal);
    }

    static List<DockItem> items(DockItem... items) {
        return Arrays.asList(items);
    }

    static List<DockItem> none() {
        return Collections.emptyList();
    }
}
