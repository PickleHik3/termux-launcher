package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.ControlBarToolOrder;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A Home layout the Dock tests stand on: an optional status row (the place chip, the marks and
 * three readings, shown with the keyboard down), the apps row (Drawer, pinned apps, Search last)
 * and an optional A-Z strip. It was the shipped Home until 2026-12-13; the tests that only need a
 * Home with a status row and an apps row keep it so their row indexes hold.
 */
public final class DockTestHomes {

    private static final int CELLS = DockCellLayouts.SHIPPED_CELLS;

    private DockTestHomes() {}

    @NonNull
    public static DockLayout home(boolean statusInDock, boolean drawerTool, boolean azCarried) {
        List<DockRow> rows = new ArrayList<>();
        if (statusInDock) rows.add(DockLayoutDefaults.statusRow(CELLS));
        List<DockItem> apps = new ArrayList<>();
        int first = 0;
        if (drawerTool) apps.add(tool(ControlBarTool.DRAWER, first++));
        apps.add(DockItem.block(DockBlock.PINNED_APPS, first, CELLS - 1 - first));
        apps.add(tool(ControlBarTool.SEARCH, CELLS - 1));
        rows.add(DockCellLayouts.toUnits(DockRow.of(DockRow.Show.ALWAYS, true, apps), CELLS));
        if (azCarried) {
            rows.add(DockCellLayouts.toUnits(DockRow.of(DockRow.Show.ALWAYS, true,
                Collections.singletonList(DockItem.block(DockBlock.AZ, 0, CELLS))), CELLS));
        }
        return DockLayout.of(rows);
    }

    @NonNull
    private static DockItem tool(@NonNull ControlBarTool tool, int first) {
        return DockItem.button(DockButton.of(DockAct.action(ControlBarToolOrder.id(tool))), first, 1);
    }
}
