package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import java.util.List;

/**
 * The App deck's place among the Dock's pins. The deck shows only the pins it can draw (folders,
 * and apps the catalogue knows), so an index on the deck is not a rank on the Dock: a pin put at
 * deck index {@code i} lands next to the pin the deck shows there, and every pin the deck does not
 * show keeps its place.
 *
 * <p>A pin is named by its key: an app's stable id, or {@link #folderKey} of a folder's id.
 */
public final class DeckPins {

    private DeckPins() {}

    private static final String FOLDER_PREFIX = "folder:";

    /** The key a folder's pin goes by: never an app's stable id. */
    @NonNull
    public static String folderKey(@NonNull String folderId) {
        return FOLDER_PREFIX + folderId;
    }

    /**
     * The rank a pin put at deck index {@code deckIndex} takes among the pins keyed {@code stored},
     * in order, while the deck shows {@code shown}.
     */
    public static int rankOf(@NonNull List<String> stored, @NonNull List<String> shown,
                             int deckIndex) {
        if (deckIndex >= 0 && deckIndex < shown.size()) {
            int at = stored.indexOf(shown.get(deckIndex));
            if (at >= 0) return at;
        }
        for (int i = Math.min(deckIndex, shown.size()) - 1; i >= 0; i--) {
            int at = stored.indexOf(shown.get(i));
            if (at >= 0) return at + 1;
        }
        return stored.size();
    }
}
