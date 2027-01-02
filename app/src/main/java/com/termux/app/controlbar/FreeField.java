package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.models.LauncherToolRegistry;
import com.termux.shared.termux.tools.ToolAliases;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Whether the Assistant's page needs its Dock drawn at all (ADR 0099), pure. A Dock that holds only buttons and the model
 * is not: the page's field stands free, and carries them. One with an item that draws itself (apps, a clock, the
 * battery) is drawn as anywhere else, and the field stands over its rows.
 */
final class FreeField {

    private FreeField() {
    }

    /** {@code layout} null: nothing of the user's is in it. */
    static boolean carries(@Nullable DockLayout layout) {
        for (DockItem item : items(layout)) if (item.isBlock() && item.block() != DockBlock.MODEL) return false;
        return true;
    }

    /** The user's own buttons, in their order: all but those the field has a place of its own for. */
    @NonNull
    static List<DockButton> own(@Nullable DockLayout layout) {
        List<DockButton> own = new ArrayList<>();
        for (DockItem item : items(layout)) {
            if (item.isBlock() || is(item.button(), LauncherToolRegistry.TOOL_ASSISTANT_CHATS)
                || is(item.button(), LauncherToolRegistry.TOOL_ASSISTANT_SHARE_TERMINAL)
                || is(item.button(), LauncherToolRegistry.TOOL_ASSISTANT_MODEL)) continue;
            own.add(item.button());
        }
        return own;
    }

    /** Whether it has the way to the chats. */
    static boolean leadsToChats(@Nullable DockLayout layout) {
        if (layout == null) return true;
        for (DockItem item : items(layout)) if (!item.isBlock() && is(item.button(), LauncherToolRegistry.TOOL_ASSISTANT_CHATS)) return true;
        return false;
    }

    private static boolean is(@NonNull DockButton button, @NonNull String action) {
        // One the user gave a second key is theirs, and keeps both.
        return button.up() == null && button.tap().kind() == DockAct.Kind.ACTION && action.equals(ToolAliases.canonical(button.tap().value()));
    }

    /** What the Dock's own rows hold, the top bar's left out. */
    @NonNull
    private static List<DockItem> items(@Nullable DockLayout layout) {
        if (layout == null) return Collections.emptyList();
        List<DockItem> all = new ArrayList<>();
        for (DockRow row : layout.rows()) {
            if (row.isTop()) continue;
            for (List<DockItem> page : row.pages()) all.addAll(page);
        }
        return all;
    }
}
