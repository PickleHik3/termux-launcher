package com.termux.app.place;

import androidx.annotation.NonNull;

import com.termux.app.place.PlaceLayout.Edge;

/**
 * One movable piece of the chrome as releases before 2.0 stored it: what an upgrade compares and
 * folds, and what the {@code layouts} documents still name. The Dock's own pieces are the Dock's.
 */
public enum Element {

    /** The status bar. */
    STATUS("status_bar"),
    /** The pinned apps: the row along an edge, or the rail standing in a column. */
    APPS("apps_row"),
    /** The alphabets index. While the apps row stands along the bottom it rides that row. */
    AZ("az_bar");

    @NonNull private final String mStorageKey;

    Element(@NonNull String storageKey) {
        mStorageKey = storageKey;
    }

    /** The unscoped preference key this element's placement is stored under. */
    @NonNull
    public String storageKey() {
        return mStorageKey;
    }

    /**
     * Whether this element may stand under the keyboard, on the bottom edge's far side of it: the
     * dock's own rows may — the pinned apps and the alphabets index. The status bar
     * may not; along the bottom it is the band that touches the canvas or one of the dock's, never
     * a bar the keyboard stands on.
     */
    boolean underKeyboardAllowed() {
        return this != STATUS;
    }

    /**
     * Where this element stands in an edge's stack before anyone has re-ordered it — 0 outermost,
     * against the screen edge: the status bar, the letters, then the pinned apps on the top; the
     * status bar, the apps, then the letters on a side; the letters, the apps, then the status bar
     * along the bottom.
     */
    int defaultOrder(@NonNull Edge edge) {
        switch (edge) {
            case TOP:
                switch (this) {
                    case STATUS: return 0;
                    case AZ: return 1;
                    case APPS: return 2;
                    default: return 3;
                }
            case BOTTOM:
                switch (this) {
                    case AZ: return 1;
                    case APPS: return 2;
                    default: return 3;
                }
            case LEFT:
            case RIGHT:
            default:
                switch (this) {
                    case STATUS: return 0;
                    case APPS: return 1;
                    default: return 3;
                }
        }
    }
}
