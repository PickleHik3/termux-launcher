package com.termux.app.page;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * What a Dock says over its rows wherever the user is but on the Assistant's page: one view, as tall as it asks to be.
 * The Dock grows by it, and the Workspaces get what is left. Main thread.
 */
public interface PlaceLine {

    /** Who gives the view, and hears where it stands. */
    interface Seat {
        /** The Dock's ink and accent, which it wears there. */
        void wear(int ink, int accent);

        /** Whether a Dock along the bottom holds it; a side one has no room for it. */
        void stands(boolean inDock);
    }

    /** {@code line} stands over the rows from now on; null takes the one there away. */
    void setLine(@Nullable View line);

    void setSeat(@NonNull Seat seat);
}
