package com.termux.app.editmode;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.surfaces.EditorCard;

/**
 * The edit mode card each door into the looks opens ({@link EditorCard} is what a door names).
 * Anything without a card of its own opens Global.
 */
public final class AppearanceDoorMap {

    private AppearanceDoorMap() { }

    /** The card for the object {@code card} names (null for a door that names none). */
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
