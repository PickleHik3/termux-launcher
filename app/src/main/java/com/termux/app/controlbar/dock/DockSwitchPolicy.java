package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.ControlBarTool;
import com.termux.app.controlbar.ControlBarToolOrder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What flipping Settings' Drawer item and A-Z edge switches does to a Home layout the user has
 * already edited (ADR 0041: the settings store is the truth). Unstored layouts need none of this:
 * they derive from the switches ({@link DockShippedLayouts}). Pure: a stored Home layout and the
 * two switches in, the layout out; every item the switch does not own keeps its place.
 */
public final class DockSwitchPolicy {

    /** The two switches: the Drawer item sits in the Dock, and the A-Z strip is carried. */
    public static final class Switches {
        public final boolean drawerItem;
        public final boolean azStrip;

        public Switches(boolean drawerItem, boolean azStrip) {
            this.drawerItem = drawerItem;
            this.azStrip = azStrip;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Switches && ((Switches) other).drawerItem == drawerItem
                && ((Switches) other).azStrip == azStrip;
        }

        @Override
        public int hashCode() {
            return (drawerItem ? 2 : 0) + (azStrip ? 1 : 0);
        }
    }

    private DockSwitchPolicy() {}

    /**
     * {@code home} after the switches went from {@code before} to {@code after}; the same layout
     * when neither changed or the change has nowhere to land.
     */
    @NonNull
    public static DockLayout apply(@NonNull DockLayout home, @NonNull Switches before,
                                   @NonNull Switches after) {
        DockLayout out = home;
        if (before.drawerItem != after.drawerItem) {
            out = after.drawerItem ? withDrawer(out) : withoutDrawer(out);
        }
        if (before.azStrip != after.azStrip) {
            out = after.azStrip ? withAz(out) : withoutAz(out);
        }
        return out;
    }

    private static boolean isDrawer(@NonNull DockItem item) {
        if (item.isBlock()) return false;
        DockAct tap = item.button().tap();
        return tap.kind() == DockAct.Kind.ACTION
            && tap.value().equals(ControlBarToolOrder.id(ControlBarTool.DRAWER));
    }

    @NonNull
    private static DockLayout withoutDrawer(@NonNull DockLayout home) {
        List<DockRow> rows = new ArrayList<>(home.rows());
        boolean changed = false;
        for (int r = 0; r < rows.size(); r++) {
            DockRow row = rows.get(r);
            List<List<DockItem>> pages = new ArrayList<>();
            boolean rowChanged = false;
            for (List<DockItem> page : row.pages()) {
                List<DockItem> kept = new ArrayList<>(page.size());
                for (DockItem item : page) if (!isDrawer(item)) kept.add(item);
                rowChanged |= kept.size() != page.size();
                pages.add(kept);
            }
            if (rowChanged) {
                rows.set(r, row.withPages(pages));
                changed = true;
            }
        }
        return changed ? home.withRows(rows) : home;
    }

    /**
     * The Drawer action where the shipped Home puts it: the first cell of the row that holds the
     * Pinned apps block, on the apps' first line. A taken cell gives way to the first free cell
     * ({@link DockCells}: a column on a line) on that line, then on the band's other lines top to
     * bottom; a band with no free cell gives one cell from the left of the Pinned apps block, as the
     * shipped row does. A result {@link DockLimits} would refuse for this change leaves the layout as it was.
     */
    @NonNull
    private static DockLayout withDrawer(@NonNull DockLayout home) {
        int rowIndex = -1;
        for (int r = 0; r < home.rows().size(); r++) {
            DockRow row = home.rows().get(r);
            if (row.holds(DockBlock.PINNED_APPS)) rowIndex = r;
            for (List<DockItem> page : row.pages()) {
                for (DockItem item : page) if (isDrawer(item)) return home;
            }
        }
        if (rowIndex < 0) return home;
        DockRow row = home.rows().get(rowIndex);
        List<DockItem> page = new ArrayList<>(row.pages().get(0));
        int cells = home.cells();
        DockItem apps = null;
        for (DockItem item : page) if (item.isBlock() && item.block() == DockBlock.PINNED_APPS) apps = item;
        int appsLine = apps == null ? 0 : Math.max(0, Math.min(apps.line(), row.lines() - 1));
        DockItem drawer = null;
        for (int i = -1; i < row.lines() && drawer == null; i++) {
            // The apps' own line first, then every line of the band top to bottom.
            int line = i < 0 ? appsLine : i;
            if (i == appsLine) continue;
            int slot = DockCells.firstFreeRun(page, cells, 1, line, null);
            if (slot >= 0) drawer = drawerAt(slot).withLine(line);
        }
        if (drawer == null) {
            if (apps == null || apps.width() <= DockBlock.PINNED_APPS.minCells()) return home;
            page.set(page.indexOf(apps), apps.withFirst(apps.first() + 1).withWidth(apps.width() - 1));
            drawer = drawerAt(apps.first()).withLine(appsLine);
        }
        page.add(drawer);
        List<DockRow> rows = new ArrayList<>(home.rows());
        rows.set(rowIndex, row.withPage(0, page));
        DockLayout out = home.withRows(rows);
        // Only a problem this change brings keeps the layout as it was.
        return DockLimits.check(out).isProblem() && !DockLimits.check(home).isProblem() ? home : out;
    }

    @NonNull
    private static DockItem drawerAt(int first) {
        return DockItem.button(DockButton.of(DockAct.action(ControlBarToolOrder.id(ControlBarTool.DRAWER))),
            first, 1, DockItem.NO_PILL);
    }

    @NonNull
    private static DockLayout withAz(@NonNull DockLayout home) {
        boolean apps = false;
        for (DockRow row : home.rows()) {
            if (row.isAzStrip()) return home;
            apps |= row.holds(DockBlock.PINNED_APPS);
        }
        if (!apps) return home;
        List<DockRow> rows = new ArrayList<>(home.rows());
        rows.add(DockRow.of(DockRow.Show.ALWAYS, true,
            Collections.singletonList(DockItem.block(DockBlock.AZ, 0, home.cells()))));
        return home.withRows(rows);
    }

    @NonNull
    private static DockLayout withoutAz(@NonNull DockLayout home) {
        List<DockRow> rows = new ArrayList<>(home.rows());
        boolean changed = false;
        for (int i = rows.size() - 1; i >= 0; i--) {
            if (rows.get(i).isAzStrip()) {
                rows.remove(i);
                changed = true;
            }
        }
        return changed ? home.withRows(rows) : home;
    }
}
