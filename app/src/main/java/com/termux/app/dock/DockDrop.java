package com.termux.app.dock;

import androidx.annotation.NonNull;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedFolderItem;

/**
 * The dock's pinned row as a place to put down an app icon carried in from Home. Every point is on
 * screen; the row works out the slot under it ({@link DockDropPolicy}). Only the row lying down
 * on a pinned page takes one: a rail, the A–Z row or a typed line's suggestions answer false.
 * A folder carried in from Home is taken only by a row that holds folders as pins (Terl's App
 * deck); every other row refuses it, and it goes back.
 */
public interface DockDrop {

    /**
     * An icon is carried at ({@code rawX}, {@code rawY}). True while the row is under it and takes
     * it: a gap opens at the finger, and a rest at either end of the row turns its page. False
     * elsewhere, with any gap closed again.
     */
    boolean hoverApp(float rawX, float rawY);

    /** The icon went elsewhere or the drag ended: the gap closes and the ends stop turning pages. */
    void leave();

    /**
     * The icon was let go there: {@code app} goes into the row at the slot under the finger,
     * makes a folder with the icon under it, or joins the folder under it. True when the row took
     * it; false when it did not (it was already there, or the folder is full), and the row has
     * said why.
     */
    boolean dropApp(@NonNull AppRef app, float rawX, float rawY);

    /** Whether this row takes a folder carried in from Home at all. */
    default boolean takesFolders() {
        return false;
    }

    /**
     * A folder is carried at ({@code rawX}, {@code rawY}): as {@link #hoverApp}, except that no
     * pin is ever armed to take it (a folder never goes into a folder), so the row only parts.
     */
    default boolean hoverFolder(float rawX, float rawY) {
        return false;
    }

    /**
     * The folder was let go there: {@code folder} goes into the row at the slot under the finger,
     * as it is (its name, apps, look and id). True when the row took it; false, and it goes back,
     * when it did not.
     */
    default boolean dropFolder(@NonNull PinnedFolderItem folder, float rawX, float rawY) {
        return false;
    }

    /** Puts {@code folder} after the row's last pin (sent without a finger). False when it did not go. */
    default boolean appendFolder(@NonNull PinnedFolderItem folder) {
        return false;
    }

    /**
     * Takes folder {@code folderId} off the row again, with no Undo of its own (the Undo of a move
     * onto the row). False when it is not there.
     */
    default boolean unpinFolder(@NonNull String folderId) {
        return false;
    }
}
