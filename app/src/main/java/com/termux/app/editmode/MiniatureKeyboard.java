package com.termux.app.editmode;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The launcher's keyboard while edit mode draws it in the miniature: the one note of what edit mode did to it, so it is
 * put back ({@link #putBack}) before edit mode leaves, or shows a place whose keyboard is another. All Workspaces share
 * one, up or down; Home and the Assistant have their own.
 */
final class MiniatureKeyboard {

    @NonNull private final EditModeController.Host mHost;
    /** Whether it was up before edit mode, or the palette it shows, raised or lowered it; null while neither did. */
    @Nullable private Boolean mFound;
    /** Raised with the preview's button: Back lowers it before it leaves. The Keyboard card's stays until then. */
    private boolean mByButton;

    MiniatureKeyboard(@NonNull EditModeController.Host host) {
        mHost = host;
    }

    /** Notes how it stands, before something of edit mode's moves it: the palette's preview raises one by itself. */
    void note() {
        if (mFound == null) mFound = mHost.isKeyboardShown();
    }

    /** The Keyboard card shows the keyboard it edits. */
    void raiseForCard() {
        if (mHost.isKeyboardShown()) return;
        note();
        mByButton = false;
        raise();
    }

    /** The preview's button: the other way round, whoever raised it. */
    void toggle() {
        note();
        mByButton = !mHost.isKeyboardShown();
        if (mByButton) raise();
        else if (mHost instanceof EditModeController.MiniatureHost)
            ((EditModeController.MiniatureHost) mHost).previewKeyboard(false);
        else mHost.hideKeyboard();
    }

    /** Whether edit mode raised the one that is up. */
    boolean raised() {
        return Boolean.FALSE.equals(mFound) && mHost.isKeyboardShown();
    }

    /** Lowers the one edit mode raised; one that was up stays. */
    void lowerRaised() {
        if (raised()) putBack();
    }

    /** Back's step: lowers the one the preview's button raised. */
    boolean back() {
        if (!mByButton || !raised()) return false;
        putBack();
        return true;
    }

    /** The keyboard as edit mode found it. */
    void putBack() {
        Boolean found = mFound;
        if (found != null && found != mHost.isKeyboardShown()) {
            if (found) raise();
            else mHost.hideKeyboard();
        }
        mFound = null;
        mByButton = false;
    }

    /** Raises it: the user's own again where they had one up, else one that is edit mode's. */
    private void raise() {
        if (Boolean.TRUE.equals(mFound) && mHost instanceof EditModeController.MiniatureHost)
            ((EditModeController.MiniatureHost) mHost).previewKeyboard(true);
        else mHost.showKeyboard();
    }
}
