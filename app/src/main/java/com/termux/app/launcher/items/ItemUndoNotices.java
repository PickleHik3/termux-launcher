package com.termux.app.launcher.items;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.notice.AppNotice;

/** {@link ItemUndo}'s notices as the app's notice pill raises them ({@link AppNotice#undoable}). */
public final class ItemUndoNotices implements ItemUndo.Notices {

    @NonNull private final Context context;

    public ItemUndoNotices(@NonNull Context context) {
        this.context = context;
    }

    @Override
    public void undoable(@NonNull String label, boolean removal, @NonNull Runnable onUndo) {
        AppNotice.undoable(context, label, context.getString(R.string.home_item_removed_undo_hint),
            onUndo, ItemUndo.HOLD_MS, removal ? R.drawable.ic_rl_delete : R.drawable.ic_rl_undo);
    }

    @Override
    public void refused() {
        AppNotice.show(context, R.string.item_undo_moved_since);
    }
}
