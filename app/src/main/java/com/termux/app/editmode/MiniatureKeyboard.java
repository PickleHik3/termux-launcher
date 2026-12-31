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
    /** Whether it was up before edit mode raised or lowered it; null while it did neither. */
    @Nullable private Boolean mFound;
    /** Raised with the preview's button: Back lowers it before it leaves. The Keyboard card's stays until then. */
    private boolean mByButton;

    MiniatureKeyboard(@NonNull EditModeController.Host host) {
        mHost = host;
    }

    /** The Keyboard card shows the keyboard it edits. */
    void raiseForCard() {
        if (mHost.isKeyboardShown()) return;
        mByButton = false;
        show(true);
    }

    /** The preview's button: the other way round, whoever raised it. */
    void toggle() {
        boolean up = !mHost.isKeyboardShown();
        mByButton = up;
        show(up);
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
        if (found != null && found != mHost.isKeyboardShown()) show(found);
        mFound = null;
        mByButton = false;
    }

    private void show(boolean up) {
        if (mFound == null) mFound = !up;
        if (Boolean.TRUE.equals(mFound) && mHost instanceof EditModeController.MiniatureHost) {
            // The user's own keyboard: the host lowers it whoever raised it, and raises it again.
            ((EditModeController.MiniatureHost) mHost).previewKeyboard(up);
        } else if (up) {
            mHost.showKeyboard();
        } else {
            mHost.hideKeyboard();
        }
    }
}
