package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.terminal.extrakeys.ExtraKeyPressPolicy;

/**
 * The kinds of Dock buttons, by what holding one does. The press ({@link DockButtonPress}), the
 * hint ({@link DockHintText}) and a screen reader's actions all read a button's kind here.
 */
enum DockHold {
    /** Ctrl, Alt, Shift and Fn: held, it stays on. */
    LOCKS,
    /** The arrows, Backspace, Delete, Page Up and Page Down: held, it repeats. */
    REPEATS,
    /** Any other key, text, action or app: a hold does nothing of its own, so it only says what the button does. */
    EXPLAINS,
    /** The text field: it takes no hold. */
    NONE;

    @NonNull
    static DockHold of(@NonNull DockButton button) {
        DockAct tap = button.tap();
        switch (tap.kind()) {
            case MODIFIER:
                return LOCKS;
            case KEY:
                if (DockKeys.isCombination(tap.value())) return EXPLAINS;
                switch (ExtraKeyPressPolicy.kindOf(DockKeys.name(tap.value()), true)) {
                    case MODIFIER: return LOCKS;
                    case REPEAT: return REPEATS;
                    default: return EXPLAINS;
                }
            case TEXT_FIELD:
                return NONE;
            default:
                return EXPLAINS;
        }
    }
}
