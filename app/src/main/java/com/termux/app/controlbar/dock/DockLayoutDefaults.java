package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.ControlBarTool;
import com.termux.app.controlbar.ControlBarToolOrder;
import com.termux.app.controlbar.StatusPlacement;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The Docks that ship (spec project-docs/active/dock-defaults-2026-12-10.md): two sets, chosen by
 * Use as. The Home screen set gives Home its pinned apps and Search, and each Workspace its pinned
 * apps too; the Terminal only set gives each Workspace its place and window marks. Linux apps ship
 * as their own layout in both sets, the one Dock with Mouse mode. No key rows, no All apps button
 * and no A-Z strip ship: those two follow their own switches. Status stands where its setting says:
 * a top row, a row over the Dock row shown with the keyboard down, or nowhere.
 */
public final class DockLayoutDefaults {

    /** The place chip's width in cells. */
    static final int CHIP_CELLS = 2;
    /** Navigation, Search and Keyboard: one group of three buttons at the end of a Workspace's row. */
    private static final int TOOL_PILL_CELLS = 3;
    /** A Workspace's window marks beside the place chip, Terminal only (Linux apps gives one to Mouse mode). */
    private static final int MARKS_CELLS = 4;
    /** The marks' least width in cells ({@link DockBlock#MARKS}'s least). */
    private static final int MARKS_LEAST_CELLS = DockBlock.MARKS.leastWidth() / DockLayout.LEAST_WIDTH;

    /** The cells the sets are drawn on; each set passes through {@link DockCellLayouts#toUnits} once. */
    private static final int CELLS = DockCellLayouts.SHIPPED_CELLS;

    private DockLayoutDefaults() {}

    @NonNull
    private static DockLayout units(@NonNull DockLayout cells) {
        return DockCellLayouts.toUnits(cells, CELLS);
    }

    /**
     * The Home screen set with status in the Dock ({@code statusInDock}) or nowhere: Home from the
     * two switches, its Workspace layouts beside it, no named buttons.
     */
    @NonNull
    public static DockLayouts shipped(boolean statusInDock, boolean drawerTool, boolean azCarried) {
        return sets(false, statusInDock ? StatusPlacement.DOCK : StatusPlacement.HIDDEN, drawerTool, azCarried);
    }

    /**
     * The set for Use as ({@code terminalOnly}: the Terminal only set), with status at {@code place}
     * ({@link StatusPlacement}) and Home's Drawer item and A-Z strip as their switches say.
     */
    @NonNull
    public static DockLayouts sets(boolean terminalOnly, @NonNull String place, boolean drawerTool,
                                   boolean azCarried) {
        String at = StatusPlacement.of(place);
        DockLayout home = withStatus(homeRows(drawerTool, azCarried), statusRowCells(CELLS).itemsOf(0), at);
        // A Workspace's status holds the place and marks only where its Dock row does not.
        List<DockItem> workspace = terminalOnly ? readings(CELLS)
            : statusRowCells(CELLS).itemsOf(0);
        DockLayout terminal = withStatus(terminalOnly ? terminalOnlyRowCells() : terminalCells(), workspace, at);
        DockLayout linux = withStatus(terminalOnly ? terminalOnlyLinuxRowCells() : linuxAppsCells(), workspace, at);
        return new DockLayouts(units(home), units(terminal), units(linux), Collections.<String, DockButton>emptyMap());
    }

    /**
     * The Home screen set's Workspace: New window, the pinned apps, then one pill of Navigation,
     * Search and Keyboard. Its row is shown always and on every page.
     */
    @NonNull
    public static DockLayout terminal() {
        return units(terminalCells());
    }

    @NonNull
    private static DockLayout terminalCells() {
        List<DockItem> items = new ArrayList<>();
        items.add(tool(ControlBarTool.NEW_TERMINAL, 0));
        int pill = CELLS - TOOL_PILL_CELLS;
        items.add(DockItem.block(DockBlock.PINNED_APPS, 1, pill - 1));
        addToolPill(items, pill);
        return DockLayout.of(Collections.singletonList(toolRow(items, pill)));
    }

    /** The Home screen set's Linux apps: as {@link #terminal}, with Mouse mode after New window. */
    @NonNull
    public static DockLayout linuxApps() {
        return units(linuxAppsCells());
    }

    @NonNull
    private static DockLayout linuxAppsCells() {
        List<DockItem> items = new ArrayList<>();
        items.add(tool(ControlBarTool.NEW_TERMINAL, 0));
        items.add(tool(ControlBarTool.MOUSE_MODE, 1));
        int pill = CELLS - TOOL_PILL_CELLS;
        items.add(DockItem.block(DockBlock.PINNED_APPS, 2, pill - 2));
        addToolPill(items, pill);
        return DockLayout.of(Collections.singletonList(toolRow(items, pill)));
    }

    /** The Terminal only set's Workspace: the place chip, the window marks, New window, the tool pill. */
    @NonNull
    public static DockLayout terminalOnlyRow() {
        return units(terminalOnlyRowCells());
    }

    @NonNull
    private static DockLayout terminalOnlyRowCells() {
        List<DockItem> items = new ArrayList<>();
        items.add(DockItem.block(DockBlock.PLACE, 0, CHIP_CELLS));
        items.add(DockItem.block(DockBlock.MARKS, CHIP_CELLS, MARKS_CELLS));
        items.add(tool(ControlBarTool.NEW_TERMINAL, CHIP_CELLS + MARKS_CELLS));
        addToolPill(items, CELLS - TOOL_PILL_CELLS);
        return DockLayout.of(Collections.singletonList(toolRow(items, CELLS - TOOL_PILL_CELLS)));
    }

    /** The Terminal only set's Linux apps: as {@link #terminalOnlyRow}, one mark cell given to Mouse mode. */
    @NonNull
    public static DockLayout terminalOnlyLinuxRow() {
        return units(terminalOnlyLinuxRowCells());
    }

    @NonNull
    private static DockLayout terminalOnlyLinuxRowCells() {
        List<DockItem> items = new ArrayList<>();
        items.add(DockItem.block(DockBlock.PLACE, 0, CHIP_CELLS));
        int marks = MARKS_CELLS - 1;
        items.add(DockItem.block(DockBlock.MARKS, CHIP_CELLS, marks));
        items.add(tool(ControlBarTool.NEW_TERMINAL, CHIP_CELLS + marks));
        items.add(tool(ControlBarTool.MOUSE_MODE, CHIP_CELLS + marks + 1));
        addToolPill(items, CELLS - TOOL_PILL_CELLS);
        return DockLayout.of(Collections.singletonList(toolRow(items, CELLS - TOOL_PILL_CELLS)));
    }

    /**
     * Home's rows, top to bottom: the status row when the status is in the Dock (shown with the
     * keyboard down), then the apps row, shown always: the Drawer action first when
     * {@code drawerTool}, the pinned apps filling the rest, Search last. The A-Z strip follows when
     * {@code azCarried}. Every row stays on every page.
     */
    @NonNull
    public static DockLayout home(boolean statusInDock, boolean drawerTool, boolean azCarried) {
        DockLayout rows = homeRows(drawerTool, azCarried);
        return units(statusInDock ? withStatus(rows, statusRowCells(CELLS).itemsOf(0), StatusPlacement.DOCK) : rows);
    }

    @NonNull
    private static DockLayout homeRows(boolean drawerTool, boolean azCarried) {
        int cells = CELLS;
        List<DockRow> rows = new ArrayList<>();
        List<DockItem> apps = new ArrayList<>();
        int first = 0;
        if (drawerTool) {
            apps.add(tool(ControlBarTool.DRAWER, first));
            first++;
        }
        apps.add(DockItem.block(DockBlock.PINNED_APPS, first, cells - 1 - first));
        apps.add(tool(ControlBarTool.SEARCH, cells - 1));
        rows.add(DockRow.of(DockRow.Show.ALWAYS, true, apps));
        if (azCarried) {
            rows.add(DockRow.of(DockRow.Show.ALWAYS, true,
                Collections.singletonList(DockItem.block(DockBlock.AZ, 0, cells))));
        }
        return DockLayout.of(rows);
    }

    /**
     * {@code layout} with {@code status} where status stands: a row over its first, shown with the
     * keyboard down ({@link StatusPlacement#DOCK}); its top row ({@link StatusPlacement#TOP}); or
     * nowhere.
     */
    @NonNull
    private static DockLayout withStatus(@NonNull DockLayout layout, @NonNull List<DockItem> status,
                                         @NonNull String place) {
        if (StatusPlacement.TOP.equals(place)) return StatusItems.withTop(layout, status);
        if (!StatusPlacement.DOCK.equals(place)) return layout;
        List<DockRow> rows = new ArrayList<>(layout.rows().size() + 1);
        rows.add(DockRow.of(DockRow.Show.KEYBOARD_DOWN, true, status));
        rows.addAll(layout.rows());
        return layout.withRows(rows);
    }

    /**
     * The shipped status row across {@code cells}: the place chip, the marks, then the processor,
     * memory and weather, a cell each; shown with the keyboard down. Where the cells run short the
     * marks keep their least width and the first readings go, the weather last.
     */
    @NonNull
    public static DockRow statusRow(int cells) {
        return DockCellLayouts.toUnits(statusRowCells(cells), cells);
    }

    @NonNull
    private static DockRow statusRowCells(int cells) {
        List<DockItem> items = new ArrayList<>();
        items.add(DockItem.block(DockBlock.PLACE, 0, CHIP_CELLS));
        List<DockBlock> shipped = StatusItems.SHIPPED_READINGS;
        int readings = Math.max(0, Math.min(shipped.size(), cells - CHIP_CELLS - MARKS_LEAST_CELLS));
        items.add(DockItem.block(DockBlock.MARKS, CHIP_CELLS, cells - CHIP_CELLS - readings));
        int first = cells - readings;
        for (DockBlock block : shipped.subList(shipped.size() - readings, shipped.size())) {
            items.add(DockItem.block(block, first++, 1));
        }
        return DockRow.of(DockRow.Show.KEYBOARD_DOWN, true, items);
    }

    /** The shipped readings alone, a cell each at the end of {@code cells}. */
    @NonNull
    private static List<DockItem> readings(int cells) {
        List<DockBlock> shipped = StatusItems.SHIPPED_READINGS;
        List<DockItem> items = new ArrayList<>(shipped.size());
        int first = cells - shipped.size();
        for (DockBlock block : shipped) items.add(DockItem.block(block, first++, 1));
        return items;
    }

    /** Navigation, Search and Keyboard from {@code first}; {@link #toolRow} groups them. */
    private static void addToolPill(@NonNull List<DockItem> items, int first) {
        items.add(tool(ControlBarTool.NAVIGATION, first));
        items.add(tool(ControlBarTool.SEARCH, first + 1));
        items.add(tool(ControlBarTool.KEYBOARD, first + 2));
    }

    /** A row shown always and on every page holding {@code items}, the three tools from {@code first} on one group's plate. */
    @NonNull
    private static DockRow toolRow(@NonNull List<DockItem> items, int first) {
        DockTrim trim = DockTrim.of(Collections.singletonList(new DockGroup(0, first, 1, TOOL_PILL_CELLS)),
            Collections.<DockDivider>emptyList());
        return new DockRow(Collections.singletonList(items), Collections.singletonList(trim), DockRow.Show.ALWAYS, true, 1);
    }

    @NonNull
    private static DockItem tool(@NonNull ControlBarTool tool, int first) {
        return DockItem.button(DockButton.of(DockAct.action(ControlBarToolOrder.id(tool))), first, 1);
    }
}
