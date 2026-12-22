package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * A Workspace's Dock under the Minimal Look: the arrangement without its readings, apps and
 * letters, and without the window marks while there is one window to mark. The place chip stays: it
 * is the way Home. It is worked out where the Dock is drawn and never stored, so another Look shows
 * the whole arrangement again. Pure.
 */
public final class MinimalDock {

    private MinimalDock() {}

    private static final Set<DockBlock> AWAY = EnumSet.of(DockBlock.CPU, DockBlock.MEMORY, DockBlock.GPU,
        DockBlock.BATTERY, DockBlock.WEATHER, DockBlock.MEDIA, DockBlock.PINNED_APPS, DockBlock.FREQUENT_APPS,
        DockBlock.AZ);

    /** {@code layout} as Minimal draws it; {@code alone} while the Workspace holds one pane at most. */
    @NonNull
    public static DockLayout of(@NonNull DockLayout layout, boolean alone) {
        List<DockRow> rows = new ArrayList<>();
        boolean dock = false;
        for (DockRow row : layout.rows()) {
            DockRow kept = quiet(row, alone);
            if (kept.isEmpty() && !row.isEmpty()) {
                // The top row is always there, empty or not.
                if (row.isTop()) rows.add(kept);
                continue;
            }
            dock |= !kept.isTop() && !kept.isEmpty() && kept.shows(false);
            rows.add(kept);
        }
        if (dock) return layout.withRows(rows);
        // A Dock with nothing else while the keyboard is down keeps it: Search and the keyboard are never all there is to lose.
        rows.clear();
        for (DockRow row : layout.rows()) rows.add(row.isTop() ? quiet(row, alone) : row);
        return layout.withRows(rows);
    }

    @NonNull
    private static DockRow quiet(@NonNull DockRow row, boolean alone) {
        DockRow out = row;
        for (int page = 0; page < row.pages().size(); page++) {
            List<DockItem> items = row.pages().get(page);
            List<DockItem> kept = new ArrayList<>(items);
            kept.removeIf(item -> item.isBlock()
                && (AWAY.contains(item.block()) || alone && item.block() == DockBlock.MARKS));
            if (kept.size() == items.size()) continue;
            // A plate or a divider left with nothing on it goes too.
            List<DockGroup> groups = new ArrayList<>(row.trim(page).groups());
            groups.removeIf(group -> kept.stream().noneMatch(group::holds));
            DockTrim trim = row.trim(page).withGroups(groups);
            out = out.withPage(page, kept).withTrim(page, kept.isEmpty() ? DockTrim.NONE
                : trim.withDividers(new ArrayList<>()));
        }
        return out;
    }
}
