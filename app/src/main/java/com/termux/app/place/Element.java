package com.termux.app.place;

import androidx.annotation.NonNull;

import com.termux.app.place.PlaceLayout.Edge;

/**
 * One movable piece of a place's chrome. Everything a user can lift off the Layout page's
 * miniature and drop on another edge is one of these three; the terminal canvas, the widget grid
 * and the keyboard are content, not chrome, and have no slot.
 *
 * <p>Each element names the preference key its placement has always been stored under, so the new
 * ordering key can be spelled beside it rather than in a second table
 * ({@link PlaceLayoutStore#orderKeyName}).
 */
public enum Element {

    /**
     * The status bar. It moves and it hides like the rest: the wall's paging used to ride its
     * swipe, which is what kept it on screen, and paging is the border drag now.
     */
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
     * Whether a user may put this element away entirely. Every one of them: the status bar was
     * the one exception while the wall's pager rode its swipe, and that gesture is the border
     * drag now, so a layout with no status bar is a layout like any other.
     */
    public boolean hideAllowed() {
        return true;
    }

    /**
     * Whether this element may stand under the keyboard, on the bottom edge's far side of it: the
     * dock's own rows may — the pinned apps and the alphabets index. The status bar
     * may not; along the bottom it is the band that touches the canvas or one of the dock's, never
     * a bar the keyboard stands on.
     */
    public boolean underKeyboardAllowed() {
        return this != STATUS;
    }

    /**
     * Where this element stands in an edge's stack before anyone has re-ordered it — 0 outermost,
     * against the screen edge: the status bar, the letters, then the pinned apps on the top; the
     * status bar, the apps, then the letters on a side; the letters, the apps, then the status bar
     * along the bottom.
     */
    public int defaultOrder(@NonNull Edge edge) {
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
