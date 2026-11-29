package com.termux.app.controlbar;

import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.PopupMenu;

import androidx.annotation.NonNull;

import com.termux.R;


/**
 * The Workspace's menu (#420), opened by a hold on the control bar's place badge: Save Workspace
 * (#431) when it has windows. There is no Layout row: Auto is the one layout (ADR 0045). The
 * Workspace list (#429) and the window menu (#425) add their rows here.
 */
final class WorkspaceMenu {

    /** What a chosen row asks for. */
    interface Choice {
        /** Save Workspace was chosen. */
        void onSaveChosen();
    }

    private static final int GROUP_SAVE = 2;

    private WorkspaceMenu() {}

    /**
     * Shows the menu over {@code anchor}, Save Workspace only when {@code canSave} (it has
     * windows); nothing when it would be empty. {@code onDismiss} runs as it goes. False when
     * nothing was shown.
     */
    static boolean show(@NonNull View anchor, boolean canSave, @NonNull Choice choice,
                        @NonNull Runnable onDismiss) {
        if (!canSave) return false;
        PopupMenu popup = new PopupMenu(anchor.getContext(), anchor, Gravity.START);
        Menu menu = popup.getMenu();
        menu.add(GROUP_SAVE, 0, 0, R.string.workspace_menu_save);
        popup.setOnMenuItemClickListener(item -> {
            if (item.getGroupId() != GROUP_SAVE) return false;
            choice.onSaveChosen();
            return true;
        });
        popup.setOnDismissListener(menu1 -> onDismiss.run());
        popup.show();
        return true;
    }
}
