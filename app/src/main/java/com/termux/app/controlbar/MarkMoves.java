package com.termux.app.controlbar;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.tiling.desktop.WindowMove;

/**
 * A mark's screen-reader actions beside its window menu's rows (grill 12-02): which window moves
 * the menu already holds, and what is said once a menu row ran.
 */
final class MarkMoves {
    private MarkMoves() {}

    /** Whether the window menu already offers {@code kind}: its state tiles float and tile, its Send to chips move. */
    static boolean inMenu(@NonNull WindowMove.Kind kind) {
        return kind == WindowMove.Kind.FLOAT || kind == WindowMove.Kind.TILE || kind == WindowMove.Kind.TO_WORKSPACE;
    }

    /**
     * What a screen reader is told once {@code row} ran: "Floating", "Back in the tiles", "Moved to
     * Workspace 2", "Pinned to every Workspace", "Unpinned"; null for a row that asks first, opens
     * something or says its own result (Close, Rename, Scale, the rest).
     */
    @Nullable
    static String spoken(@NonNull Context context, @NonNull WindowMenu.Row row) {
        switch (row.action) {
            case STATE:
                if (row.lit || row.state == null) return null;
                if (row.state == WindowMenu.State.FLOATING) return context.getString(R.string.window_floating);
                if (row.state == WindowMenu.State.TILED) return context.getString(R.string.window_tiled);
                return null;
            case FLOAT:
                return context.getString(R.string.window_floating);
            case TILE:
                return context.getString(R.string.window_tiled);
            case PIN:
            case FLOAT_AND_PIN:
                return context.getString(R.string.window_pinned);
            case UNPIN:
                return context.getString(R.string.window_unpinned);
            case MOVE:
                if (row.place == null || row.here) return null;
                if (row.place.isHome()) return context.getString(R.string.window_moved_home);
                return WindowMove.toWorkspace(row.place.workspaceNumber(), row.shownNumber).done(context.getResources());
            default:
                return null;
        }
    }
}
