package com.termux.app.launcher.folder;

import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;

import com.termux.app.launcher.model.AppRef;

import java.util.List;

/**
 * Trmx's App deck, as the dock folder popup and menu opened from it reach it: they write their
 * changes through the deck (which reads the pins back at once), and an app dragged out of the popup
 * carries on as a drag on the deck. A folder opened elsewhere shows the same popup without one.
 */
public interface DockFolderDeck {

    /**
     * App {@code app} of folder {@code folderId} was let go in another slot of the popup, whose apps
     * now stand in the order {@code shown}. The folder can hold more: the popup leaves out an app
     * the catalogue does not list.
     */
    void reorder(@NonNull String folderId, @NonNull AppRef app, @NonNull List<AppRef> shown);

    /** The folder menu's Delete: the folder leaves the deck, with an Undo. */
    void delete(@NonNull String folderId);

    /**
     * App {@code app} of folder {@code folderId} was dragged out of the popup, which closes: it is
     * carried on as {@code picture}, {@code sizePx} square, its corner at ({@code dx}, {@code dy})
     * from the finger at ({@code rawX}, {@code rawY}). False when it cannot be carried.
     */
    boolean liftOut(@NonNull String folderId, @NonNull AppRef app, @NonNull String label,
                    @NonNull Drawable picture, int sizePx, float dx, float dy, float rawX, float rawY);

    /** The carrying finger moved to ({@code rawX}, {@code rawY}). */
    void carry(float rawX, float rawY);

    /** The carrying finger let go at ({@code rawX}, {@code rawY}), or its stream was cancelled. */
    void drop(float rawX, float rawY, boolean canceled);
}
