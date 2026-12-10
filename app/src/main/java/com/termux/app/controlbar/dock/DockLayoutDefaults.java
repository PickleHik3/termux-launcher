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

    /** The place chip's width in cells; the Status item's chip takes the same ({@link StatusPieces}). */
    static final int CHIP_CELLS = 2;
    /** Navigation, Search and Keyboard: one pill of three buttons at the end of a Workspace's row. */
    private static final int TOOL_PILL_CELLS = 3;
    /** A Workspace's window marks beside the place chip, Terminal only (Linux apps gives one to Mouse mode). */
    private static final int MARKS_CELLS = 4;
    private static final int TOOL_PILL = 1;

    private DockLayoutDefaults() {}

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
        DockLayout home = withStatus(homeRows(drawerTool, azCarried), statusRow(DockLayout.DEFAULT_CELLS).itemsOf(0), at);
        // A Workspace's status holds the place and marks only where its Dock row does not.
        List<DockItem> workspace = terminalOnly ? readings(DockLayout.DEFAULT_CELLS)
            : statusRow(DockLayout.DEFAULT_CELLS).itemsOf(0);
        DockLayout terminal = withStatus(terminalOnly ? terminalOnlyRow() : terminal(), workspace, at);
        DockLayout linux = withStatus(terminalOnly ? terminalOnlyLinuxRow() : linuxApps(), workspace, at);
        return new DockLayouts(home, terminal, linux, Collections.<String, DockButton>emptyMap());
    }

    /**
     * The Home screen set's Workspace: New window, the pinned apps, then one pill of Navigation,
     * Search and Keyboard. Its row is shown always and on every page.
     */
    @NonNull
    public static DockLayout terminal() {
        List<DockItem> items = new ArrayList<>();
        items.add(tool(ControlBarTool.NEW_TERMINAL, 0, DockItem.NO_PILL));
        int pill = DockLayout.DEFAULT_CELLS - TOOL_PILL_CELLS;
        items.add(DockItem.block(DockBlock.PINNED_APPS, 1, pill - 1));
        addToolPill(items, pill);
        return DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, true, items)));
    }

    /** The Home screen set's Linux apps: as {@link #terminal}, with Mouse mode after New window. */
    @NonNull
    public static DockLayout linuxApps() {
        List<DockItem> items = new ArrayList<>();
        items.add(tool(ControlBarTool.NEW_TERMINAL, 0, DockItem.NO_PILL));
        items.add(tool(ControlBarTool.MOUSE_MODE, 1, DockItem.NO_PILL));
        int pill = DockLayout.DEFAULT_CELLS - TOOL_PILL_CELLS;
        items.add(DockItem.block(DockBlock.PINNED_APPS, 2, pill - 2));
        addToolPill(items, pill);
        return DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, true, items)));
    }

    /** The Terminal only set's Workspace: the place chip, the window marks, New window, the tool pill. */
    @NonNull
    public static DockLayout terminalOnlyRow() {
        List<DockItem> items = new ArrayList<>();
        items.add(DockItem.block(DockBlock.PLACE, 0, CHIP_CELLS));
        items.add(DockItem.block(DockBlock.MARKS, CHIP_CELLS, MARKS_CELLS));
        items.add(tool(ControlBarTool.NEW_TERMINAL, CHIP_CELLS + MARKS_CELLS, DockItem.NO_PILL));
        addToolPill(items, DockLayout.DEFAULT_CELLS - TOOL_PILL_CELLS);
        return DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, true, items)));
    }

    /** The Terminal only set's Linux apps: as {@link #terminalOnlyRow}, one mark cell given to Mouse mode. */
    @NonNull
    public static DockLayout terminalOnlyLinuxRow() {
        List<DockItem> items = new ArrayList<>();
        items.add(DockItem.block(DockBlock.PLACE, 0, CHIP_CELLS));
        int marks = MARKS_CELLS - 1;
        items.add(DockItem.block(DockBlock.MARKS, CHIP_CELLS, marks));
        items.add(tool(ControlBarTool.NEW_TERMINAL, CHIP_CELLS + marks, DockItem.NO_PILL));
        items.add(tool(ControlBarTool.MOUSE_MODE, CHIP_CELLS + marks + 1, DockItem.NO_PILL));
        addToolPill(items, DockLayout.DEFAULT_CELLS - TOOL_PILL_CELLS);
        return DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, true, items)));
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
        return statusInDock ? withStatus(rows, statusRow(rows.cells()).itemsOf(0), StatusPlacement.DOCK) : rows;
    }

    @NonNull
    private static DockLayout homeRows(boolean drawerTool, boolean azCarried) {
        int cells = DockLayout.DEFAULT_CELLS;
        List<DockRow> rows = new ArrayList<>();
        List<DockItem> apps = new ArrayList<>();
        int first = 0;
        if (drawerTool) {
            apps.add(tool(ControlBarTool.DRAWER, first, DockItem.NO_PILL));
            first++;
        }
        apps.add(DockItem.block(DockBlock.PINNED_APPS, first, cells - 1 - first));
        apps.add(tool(ControlBarTool.SEARCH, cells - 1, DockItem.NO_PILL));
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
        List<DockItem> items = new ArrayList<>();
        items.add(DockItem.block(DockBlock.PLACE, 0, CHIP_CELLS));
        List<DockBlock> shipped = StatusItems.SHIPPED_READINGS;
        int readings = Math.max(0, Math.min(shipped.size(), cells - CHIP_CELLS - DockBlock.MARKS.minCells()));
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

    /**
     * {@code home} with the shipped status row put back as its first row, the shipped position;
     * the same layout when it already holds a status block or the rows are at their limit. Used
     * once for layouts saved before the status row lived in Home's layout under every place.
     */
    @NonNull
    public static DockLayout withStatusRow(@NonNull DockLayout home) {
        for (DockRow row : home.rows()) {
            for (List<DockItem> page : row.pages()) {
                for (DockItem item : page) if (item.isBlock() && item.block().isStatus()) return home;
            }
        }
        List<DockRow> rows = new ArrayList<>(home.rows().size() + 1);
        rows.add(statusRow(home.cells()));
        rows.addAll(home.rows());
        return home.withRows(rows);
    }

    /** Navigation, Search and Keyboard as one pill from {@code first}. */
    private static void addToolPill(@NonNull List<DockItem> items, int first) {
        items.add(tool(ControlBarTool.NAVIGATION, first, TOOL_PILL));
        items.add(tool(ControlBarTool.SEARCH, first + 1, TOOL_PILL));
        items.add(tool(ControlBarTool.KEYBOARD, first + 2, TOOL_PILL));
    }

    @NonNull
    private static DockItem tool(@NonNull ControlBarTool tool, int first, int pill) {
        return DockItem.button(DockButton.of(DockAct.action(ControlBarToolOrder.id(tool))), first, 1, pill);
    }
}
