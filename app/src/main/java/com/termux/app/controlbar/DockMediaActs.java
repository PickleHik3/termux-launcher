package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.statusbar.TopPaneFeed;
import com.termux.app.statusbar.TopPaneMediaState;

/** What a tap on a Now playing item does to what plays: a button's act, anywhere else play or pause. */
final class DockMediaActs {

    private DockMediaActs() {}

    /** Runs {@code target} on {@code state}; false when nothing plays or the session took nothing. */
    static boolean run(@NonNull DockMediaLayout.Target target, @Nullable TopPaneMediaState state) {
        if (state == null) return false;
        switch (target) {
            case PREVIOUS:
                return TopPaneFeed.skipPrevious();
            case NEXT:
                return TopPaneFeed.skipNext();
            case PLAY:
            case ELSEWHERE:
            default:
                return TopPaneFeed.togglePlayPause(!state.playing);
        }
    }
}
