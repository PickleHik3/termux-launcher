package com.termux.app.editmode;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.surfaces.EditorCard;

/**
 * Where a door that opens the Appearance editor leads while the Trmx desktop is on: edit mode, on
 * the card that holds what the Appearance card held. Anything without a counterpart opens Global.
 */
public final class AppearanceDoorMap {

    private AppearanceDoorMap() { }

    /** The edit-mode card for the Appearance editor's {@code card} (null for a door with none). */
    @NonNull
    public static EditModeController.Card cardFor(@Nullable EditorCard card) {
        if (card == null) return EditModeController.Card.GLOBAL;
        switch (card) {
            case HOME:
                return EditModeController.Card.HOME;
            case DOCK:
            case STATUS:
                return EditModeController.Card.BAR;
            case KEYBOARD:
                return EditModeController.Card.KEYBOARD;
            case TERMINAL:
                return EditModeController.Card.WINDOWS;
            case APPEARANCE:
            default:
                return EditModeController.Card.GLOBAL;
        }
    }
}
