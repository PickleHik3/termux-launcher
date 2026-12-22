package com.termux.app.controlbar;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.controlbar.dock.DockLayoutStore;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.editor.DockRefusals;
import com.termux.app.notice.AppNotice;

/** Stores what was moved on the Dock itself, and offers to put it back. */
public final class DockItemMoves implements ControlBar.ItemMoves {

    @NonNull private final Context mContext;

    public DockItemMoves(@NonNull Context context) {
        mContext = context;
    }

    @Override
    public boolean moved(@NonNull DockLayouts before, @NonNull DockLayouts after) {
        DockLayoutStore store = DockLayoutStore.shared(mContext);
        String refused = store.update(after);
        if (refused != null) {
            AppNotice.show(mContext, refused);
            return false;
        }
        // As the store reads it back, which may not be the very layouts handed to it.
        DockLayouts stored = store.current();
        AppNotice.undoable(mContext, mContext.getString(R.string.dock_button_moved),
            mContext.getString(R.string.home_item_removed_undo_hint), () -> {
                // Changed since (Edit Dock, another move): that is not this step's to take back.
                if (store.current().equals(stored)) store.update(before);
            });
        return true;
    }

    @Override
    public void refused(@NonNull DockEdit.Result why) {
        AppNotice.show(mContext, DockRefusals.say(mContext, why));
    }
}
