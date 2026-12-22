package com.termux.app.controlbar;

import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.PopupMenu;

import androidx.annotation.NonNull;

import com.termux.R;


/**
 * The Workspace's menu (#420), opened by a hold on the control bar's place badge: the Auto tile
 * row first (ADR 0050) and the Fit panes row (ADR 0068), tick rows showing and flipping the
 * Workspace's switches, then Save Workspace (#431) when it has panes. It always opens on a Workspace. There is no Layout row: Auto is the
 * one layout (ADR 0045). The Workspace list (#429) and the pane menu (#425) add their rows here.
 */
final class WorkspaceMenu {

    /** What a chosen row asks for. */
    interface Choice {
        /** The Auto tile switch was flipped to {@code on}. */
        void onAutoTileChosen(boolean on);

        /** The Fit panes switch was flipped to {@code on}. */
        void onFitPanesChosen(boolean on);

        /** Save Workspace was chosen. */
        void onSaveChosen();
    }

    private static final int GROUP_AUTO_TILE = 1;
    private static final int GROUP_SAVE = 2;
    private static final int GROUP_FIT_PANES = 3;

    private WorkspaceMenu() {}

    /**
     * Shows the menu over {@code anchor}: the Auto tile switch first, showing {@code autoTile}
     * (ADR 0050), the Fit panes switch, showing {@code fitPanes} (ADR 0068), then Save Workspace when {@code canSave} (it has panes). {@code onDismiss}
     * runs as it goes (and is the only signal that the menu closed).
     */
    static void show(@NonNull View anchor, boolean canSave, boolean autoTile, boolean fitPanes,
                        @NonNull Choice choice,
                        @NonNull Runnable onDismiss) {
        PopupMenu popup = new PopupMenu(anchor.getContext(), anchor, Gravity.START);
        Menu menu = popup.getMenu();
        populate(menu, canSave, autoTile, fitPanes);
        popup.setOnMenuItemClickListener(item -> {
            if (item.getGroupId() == GROUP_AUTO_TILE) {
                choice.onAutoTileChosen(!item.isChecked());
                return true;
            }
            if (item.getGroupId() == GROUP_FIT_PANES) {
                choice.onFitPanesChosen(!item.isChecked());
                return true;
            }
            if (item.getGroupId() != GROUP_SAVE) return false;
            choice.onSaveChosen();
            return true;
        });
        popup.setOnDismissListener(menu1 -> onDismiss.run());
        popup.show();
    }

    /** The rows: Auto tile and Fit panes as checkable (tick) rows carrying the Workspace's state, then Save. */
    static void populate(@NonNull Menu menu, boolean canSave, boolean autoTile, boolean fitPanes) {
        MenuItem auto = menu.add(GROUP_AUTO_TILE, 0, 0, R.string.workspace_menu_auto_tile);
        auto.setCheckable(true);
        auto.setChecked(autoTile);
        MenuItem fit = menu.add(GROUP_FIT_PANES, 0, 1, R.string.tool_pane_fit);
        fit.setCheckable(true);
        fit.setChecked(fitPanes);
        if (canSave) menu.add(GROUP_SAVE, 0, 2, R.string.workspace_menu_save);
    }
}
