package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.ControlBarToolOrder;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockCells;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;

import java.util.ArrayList;
import java.util.List;

/**
 * What flipping Settings' Drawer item switch does to a Home layout the user has
 * already edited (ADR 0041: the settings store is the truth). Unstored layouts need none of this:
 * they derive from the switches ({@link DockShippedLayouts}). Pure: a stored Home layout and the
 * switch in, the layout out; every item the switch does not own keeps its place.
 */
public final class DockSwitchPolicy {

    /** The one switch: the Drawer item sits in the Dock. (The A-Z strip is the layout's own.) */
    public static final class Switches {
        public final boolean drawerItem;

        public Switches(boolean drawerItem) {
            this.drawerItem = drawerItem;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Switches && ((Switches) other).drawerItem == drawerItem;
        }

        @Override
        public int hashCode() {
            return drawerItem ? 1 : 0;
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
     * The Drawer action where the shipped Home puts it: the start of the row that holds the Pinned
     * apps block, on the apps' first line, a shipped key wide ({@link DockCellLayouts#SHIPPED_KEY_WIDTH}).
     * Taken room gives way to the first free run that wide ({@link DockCells#firstFreeRun}) on that
     * line, then on the band's other lines top to bottom; a band with no such run gives that width
     * from the left of the Pinned apps block, as the shipped row does. A result {@link DockLimits} would refuse for this change leaves the layout as it was.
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
        int width = DockCellLayouts.SHIPPED_KEY_WIDTH;
        DockItem apps = null;
        for (DockItem item : page) if (item.isBlock() && item.block() == DockBlock.PINNED_APPS) apps = item;
        int appsLine = apps == null ? 0 : Math.max(0, Math.min(apps.line(), row.lines() - 1));
        DockItem drawer = null;
        for (int i = -1; i < row.lines() && drawer == null; i++) {
            // The apps' own line first, then every line of the band top to bottom.
            int line = i < 0 ? appsLine : i;
            if (i == appsLine) continue;
            int slot = DockCells.firstFreeRun(page, width, line, null);
            if (slot >= 0) drawer = drawerAt(slot).withLine(line);
        }
        if (drawer == null) {
            if (apps == null || apps.width() - width < DockBlock.PINNED_APPS.leastWidth()) return home;
            page.set(page.indexOf(apps), apps.withFirst(apps.first() + width).withWidth(apps.width() - width));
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
            first, DockCellLayouts.SHIPPED_KEY_WIDTH);
    }
}
