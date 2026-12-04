package com.termux.app.editmode;

import androidx.annotation.Nullable;

/**
 * What edit mode carries over a rebuilt window. A rebuild (a colour scheme or theme pick) stops the
 * old window before it saves its state, and the stop closes edit mode, which drops the carry; so a
 * stop inside a rebuild keeps the visit as it stood.
 */
public final class EditModeCarry {

    private EditModeCarry() { }

    /**
     * The carry to hold after the window stops: during a rebuild with edit mode open, the visit as it
     * is now (falling back to the one already taken); otherwise nothing, as every other leave clears it.
     */
    @Nullable
    public static String afterStop(boolean rebuilding, boolean editModeOpen,
                                   @Nullable String carriedNow, @Nullable String alreadyCarried) {
        if (!rebuilding || !editModeOpen) return null;
        return carriedNow != null ? carriedNow : alreadyCarried;
    }
}
