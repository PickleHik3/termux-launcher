package com.termux.app.controlbar;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockButton;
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
    /** One of the launcher's own actions: its glyph is new to people, so a hold says what it does. */
    EXPLAINS,
    /** Any other key, text or app: it says what it is, and a hold does nothing of its own. */
    PLAIN,
    /** The text field: it takes no hold. */
    NONE;

    @NonNull
    static DockHold of(@NonNull DockButton button) {
        DockAct tap = button.tap();
        switch (tap.kind()) {
            case MODIFIER:
                return LOCKS;
            case KEY:
                if (DockKeys.isCombination(tap.value())) return PLAIN;
                switch (ExtraKeyPressPolicy.kindOf(DockKeys.name(tap.value()), true)) {
                    case MODIFIER: return LOCKS;
                    case REPEAT: return REPEATS;
                    default: return PLAIN;
                }
            case ACTION:
                return EXPLAINS;
            case TEXT_FIELD:
                return NONE;
            default:
                return PLAIN;
        }
    }
}
