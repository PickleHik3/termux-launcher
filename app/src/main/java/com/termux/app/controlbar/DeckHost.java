package com.termux.app.controlbar;

import android.graphics.Rect;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.folder.DockFolderDeck;
import com.termux.app.launcher.items.FolderTransfer;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.widget.HomeAppDrop;
import com.termux.app.notice.TerminalDress;

/**
 * What the App deck needs from the activity to lift a pinned app off it ({@link DeckCarry}): Home
 * to put it down on, where the Remove and Uninstall targets stand, and the held app's menu to put
 * away; and a dock folder's popup and menu to open. Given to the bar with {@link ControlBar#setDeckHost}; without one a lift has no Home.
 */
public interface DeckHost {

    /** No activity: nothing to put a lifted app down on. */
    DeckHost NONE = new DeckHost() { };

    /** Home, to put an app lifted off the deck down on; null where there is none. */
    @Nullable
    default HomeAppDrop.Target homeAppDropTarget() {
        return null;
    }

    /** Where the Remove and Uninstall targets stand while an app is lifted, on screen. */
    default boolean dropTargetBand(@NonNull Rect outOnScreen) {
        return false;
    }

    /** What the terminal is wearing, for those targets to wear the notice pill's dress. */
    @Nullable
    default TerminalDress.Source dropTargetDress() {
        return null;
    }

    /** Whether a lifted app's targets come up without moving. */
    default boolean liftReducedMotion() {
        return false;
    }

    /** The held pinned app's menu goes: the icon was lifted off the deck. */
    default void dismissAppMenu() {
    }

    /** Asks the system to uninstall {@code app}, let go over Uninstall. */
    default void requestUninstall(@NonNull AppRef app) {
    }

    /**
     * A tap on dock folder {@code folderId}'s tile: its apps in a popup over {@code anchor}, which
     * writes its changes and hands an app dragged out of it to {@code deck}.
     */
    default void openFolder(@NonNull String folderId, @NonNull android.view.View anchor,
                            @NonNull DockFolderDeck deck) {
    }

    /** Whether the popup of dock folder {@code folderId} is open. */
    default boolean isFolderOpen(@NonNull String folderId) {
        return false;
    }

    /** The open dock folder popup's tile moved to {@code anchor}: the popup is placed against it again. */
    default void folderMoved(@NonNull android.view.View anchor) {
    }

    /** The open dock folder popup's tile left the bar: the popup closes. */
    default void closeFolder() {
    }

    /** A hold on dock folder {@code folderId}'s tile: its menu over {@code anchor}, writing through {@code deck}. */
    default void holdFolder(@NonNull String folderId, @NonNull android.view.View anchor,
                            @NonNull DockFolderDeck deck) {
    }

    /** Whether a lifted icon is carried on Home now, so a dock pin can join it (multi-pick). */
    default boolean homeCarryPickOpen() {
        return false;
    }

    /** Whether the dock pin keyed {@code key} is in the carry held on Home. */
    default boolean homeCarryPicked(@NonNull String key) {
        return false;
    }

    /**
     * The dock pin keyed {@code key}, app {@code app}, joins the carry held on Home through
     * {@code pick}; picked already, it leaves it ({@code pick} may then be null). True when either
     * happened.
     */
    default boolean toggleHomeCarryPick(@NonNull String key,
                                        @NonNull com.termux.app.launcher.model.AppRef app,
                                        @androidx.annotation.Nullable
                                        com.termux.app.launcher.widget.WidgetPaneController.DockPick pick) {
        return false;
    }

    /**
     * Puts {@code app} on Home, on the page in front when it has room (a screen reader's Move to
     * Home on a pin), offering an Undo that pins it back through {@code undone} and then takes it
     * off Home. False when Home could not take it.
     */
    default boolean placeOnHome(@NonNull LauncherAppEntry app,
                                @NonNull com.termux.app.launcher.items.ItemUndo.PutBack undone) {
        return false;
    }

    /**
     * Puts {@code folder} on Home, on the page in front when it has room (a screen reader's Move
     * to Home on a folder tile), offering an Undo that pins it back through {@code undone} as Home
     * holds it then and takes it off Home. False when Home could not take it.
     */
    default boolean placeFolderOnHome(@NonNull FolderTransfer.HomeFolder folder,
                                      @NonNull FolderTransfer.PutBack undone) {
        return false;
    }
}
