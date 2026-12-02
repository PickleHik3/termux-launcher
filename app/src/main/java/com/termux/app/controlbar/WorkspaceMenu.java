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
 * row first (ADR 0050), a tick row showing and flipping the Workspace's switch, then Save Workspace
 * (#431) when it has windows. It always opens on a Workspace. There is no Layout row: Auto is the
 * one layout (ADR 0045). The Workspace list (#429) and the window menu (#425) add their rows here.
 */
final class WorkspaceMenu {

    /** What a chosen row asks for. */
    interface Choice {
        /** The Auto tile switch was flipped to {@code on}. */
        void onAutoTileChosen(boolean on);

        /** Save Workspace was chosen. */
        void onSaveChosen();
    }

    private static final int GROUP_AUTO_TILE = 1;
    private static final int GROUP_SAVE = 2;

    private WorkspaceMenu() {}

    /**
     * Shows the menu over {@code anchor}: the Auto tile switch first, showing {@code autoTile}
     * (ADR 0050), then Save Workspace when {@code canSave} (it has windows). {@code onDismiss}
     * runs as it goes (and is the only signal that the menu closed).
     */
    static void show(@NonNull View anchor, boolean canSave, boolean autoTile, @NonNull Choice choice,
                        @NonNull Runnable onDismiss) {
        PopupMenu popup = new PopupMenu(anchor.getContext(), anchor, Gravity.START);
        Menu menu = popup.getMenu();
        populate(menu, canSave, autoTile);
        popup.setOnMenuItemClickListener(item -> {
            if (item.getGroupId() == GROUP_AUTO_TILE) {
                choice.onAutoTileChosen(!item.isChecked());
                return true;
            }
            if (item.getGroupId() != GROUP_SAVE) return false;
            choice.onSaveChosen();
            return true;
        });
        popup.setOnDismissListener(menu1 -> onDismiss.run());
        popup.show();
    }

    /** The rows: Auto tile as a checkable (tick) row carrying the Workspace's state, then Save. */
    static void populate(@NonNull Menu menu, boolean canSave, boolean autoTile) {
        MenuItem auto = menu.add(GROUP_AUTO_TILE, 0, 0, R.string.workspace_menu_auto_tile);
        auto.setCheckable(true);
        auto.setChecked(autoTile);
        if (canSave) menu.add(GROUP_SAVE, 0, 1, R.string.workspace_menu_save);
    }
}
