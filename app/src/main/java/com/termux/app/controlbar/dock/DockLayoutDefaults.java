package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.ControlBarTool;
import com.termux.app.controlbar.ControlBarToolOrder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The layouts that ship (spec "Shipped layouts equal today's Dock"): the Dock before ADR 0051, as
 * rows of items, with no key rows anywhere. Terminal is one row; Linux apps ships linked to it, so a
 * Linux window gets the mouse button a terminal gets too (the developer accepted that). Home is built
 * from three flags the caller reads from settings.
 */
public final class DockLayoutDefaults {

    /** The place chip's width in cells; the Status item's chip takes the same ({@link StatusPieces}). */
    static final int CHIP_CELLS = 2;
    /** Navigation and Search: one pill of two buttons at the end of a row. */
    private static final int TRAILING_CELLS = 2;
    private static final int FIRST_PILL = 1;
    private static final int SECOND_PILL = 2;

    private DockLayoutDefaults() {}

    /** The shipped layouts: Home from the flags, Terminal, Linux apps linked, no named buttons. */
    @NonNull
    public static DockLayouts shipped(boolean statusInDock, boolean drawerTool, boolean azCarried) {
        return DockLayouts.linked(home(statusInDock, drawerTool, azCarried), terminal());
    }

    /**
     * Terminal's one row, shown always and on every page: the place chip, a pill of New window and
     * Mouse mode, then at the end a pill of Navigation and Search. Today's Workspace row gives
     * terminals New window and Linux windows New window and Mouse mode; the mouse button shows on
     * both here. Its row holds the place block, so it keeps the Workspace row's own 52 dp height and
     * does not take {@link DockLayout#rowHeightDp()}, which is for rows of buttons only.
     */
    @NonNull
    public static DockLayout terminal() {
        int cells = DockLayout.DEFAULT_CELLS;
        List<DockItem> items = new ArrayList<>();
        items.add(DockItem.block(DockBlock.PLACE, 0, CHIP_CELLS));
        items.add(tool(ControlBarTool.NEW_TERMINAL, CHIP_CELLS, FIRST_PILL));
        items.add(tool(ControlBarTool.MOUSE_MODE, CHIP_CELLS + 1, FIRST_PILL));
        addTrailing(items, cells - TRAILING_CELLS, SECOND_PILL);
        return DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, true, items)));
    }

    /**
     * Home's rows, top to bottom. The status row (the place chip, which on Home is the Home mark,
     * the marks, then the readings) is there when the status is in the Dock and shows with the
     * keyboard down. The apps row always shows: the Drawer action first when {@code drawerTool}, the
     * Pinned apps block filling the rest, then Navigation and Search as a pill, as today's Home
     * bottom row has them. The A-Z strip follows when {@code azCarried}. Every shipped row stays on
     * every page, so a button row the user adds can have pages without the apps turning away.
     */
    @NonNull
    public static DockLayout home(boolean statusInDock, boolean drawerTool, boolean azCarried) {
        int cells = DockLayout.DEFAULT_CELLS;
        List<DockRow> rows = new ArrayList<>();
        if (statusInDock) rows.add(statusRow(cells));
        List<DockItem> apps = new ArrayList<>();
        int first = 0;
        if (drawerTool) {
            apps.add(tool(ControlBarTool.DRAWER, first, DockItem.NO_PILL));
            first++;
        }
        apps.add(DockItem.block(DockBlock.PINNED_APPS, first, cells - TRAILING_CELLS - first));
        addTrailing(apps, cells - TRAILING_CELLS, FIRST_PILL);
        rows.add(DockRow.of(DockRow.Show.ALWAYS, true, apps));
        if (azCarried) {
            rows.add(DockRow.of(DockRow.Show.ALWAYS, true,
                Collections.singletonList(DockItem.block(DockBlock.AZ, 0, cells))));
        }
        return DockLayout.of(rows);
    }

    /**
     * The shipped status row across {@code cells}: the place chip, the marks, then the processor,
     * memory, weather and battery, a cell each; shown with the keyboard down. Where the cells run
     * short the marks keep their least width and the first readings go, the battery last.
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

    private static void addTrailing(@NonNull List<DockItem> items, int first, int pill) {
        items.add(tool(ControlBarTool.NAVIGATION, first, pill));
        items.add(tool(ControlBarTool.SEARCH, first + 1, pill));
    }

    @NonNull
    private static DockItem tool(@NonNull ControlBarTool tool, int first, int pill) {
        return DockItem.button(DockButton.of(DockAct.action(ControlBarToolOrder.id(tool))), first, 1, pill);
    }
}
