package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockTestHomes;
import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;

/**
 * The Dock a test bar stands in front of: the shipped layout of the place in front, placed on its
 * grid, as the activity installs it. A bar with no layout is no Dock.
 */
final class DockTestRows {

    private DockTestRows() {}

    /** A layout for {@code rows}' place on its grid: a Home with its status and app rows ({@code DockTestHomes}), or a Workspace's status row over its tools row. */
    @NonNull
    static DockButtonRows shippedFor(@NonNull ControlBarRows rows) {
        if (rows.home) {
            return DockButtonRows.of(DockTestHomes.home(true, rows.tools.contains(ControlBarTool.DRAWER), false),
                ControlBarPlacement.Place.HOME);
        }
        // A Workspace's status row (the chip, the window marks, the readings) over its tools row.
        java.util.List<DockRow> grid = new java.util.ArrayList<>();
        grid.add(DockTestHomes.home(true, false, false).rows().get(0));
        grid.addAll(DockLayoutDefaults.terminal().rows());
        return DockButtonRows.of(DockLayout.of(grid),
            ControlBarPlacement.Place.WORKSPACE);
    }

    /** {@code view.setRows(rows)}, with the shipped layout of that place on its grid. */
    static void setRows(@NonNull ControlBarView view, @NonNull ControlBarRows rows) {
        view.setRows(rows);
        view.setButtonRows(shippedFor(rows));
    }

    /** A bar fed the shipped layouts, as the activity feeds it. */
    static void installShipped(@NonNull ControlBar bar) {
        bar.setDockLayouts(DockLayoutDefaults.shipped(true, false, false));
    }
}
