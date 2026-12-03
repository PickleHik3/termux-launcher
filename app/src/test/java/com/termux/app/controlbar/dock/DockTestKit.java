package com.termux.app.controlbar.dock;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Short builders for the Dock model's tests. */
final class DockTestKit {

    private DockTestKit() {}

    static DockItem key(String name, int first) {
        return DockItem.button(DockButton.of(DockAct.key(name)), first);
    }

    static DockItem key(String name, int first, int width, int pill) {
        return DockItem.button(DockButton.of(DockAct.key(name)), first, width, pill);
    }

    static DockItem block(DockBlock block, int first, int width) {
        return DockItem.block(block, first, width);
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
