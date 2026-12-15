package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Whether a text field inside a program running in a pane (a web browser drawn in the pane)
 * raises or lowers the launcher's keyboard. Same rules as the Linux windows' policy
 * ({@code LinuxTextFieldPolicy}), without its phone-keyboard paths:
 *
 * <ul>
 *   <li>A field focused in the focused, visible pane raises the keyboard, if "Auto keyboard" is
 *       on and the keyboard is not already up.</li>
 *   <li>A field left lowers it only if a field raised it; the lowering waits one main-thread
 *       turn ({@link Action#LOWER_SOON}) so a blur followed by a focus does not flicker.</li>
 *   <li>Focus moving to another pane, or the pane being hidden, forgets the field without
 *       lowering: the keyboard stays as the user has it.</li>
 * </ul>
 *
 * Owners are pane ids. Not thread-safe: the dispatcher calls it on the main thread.
 */
final class PaneTextFieldPolicy {

    enum Action {
        NONE,
        /** Raise the launcher's keyboard, as {@code keyboard.show} with source focus does. */
        RAISE,
        /** Post a {@link #lowerDue} turn: the keyboard goes down unless a field takes focus first. */
        LOWER_SOON,
        /** Lower the keyboard now. */
        LOWER
    }

    @Nullable private String fieldOwner;
    private boolean raised;
    private boolean lowerPending;

    /**
     * Pane {@code owner}'s page reports a field with focus. {@code front}: the pane is focused
     * and visible. {@code keyboardUp}: the keyboard is already up. {@code autoShow}: the "Auto
     * keyboard" setting.
     */
    Action focused(@Nullable String owner, boolean front, boolean keyboardUp, boolean autoShow) {
        if (owner == null) return Action.NONE;
        if (fieldOwner != null && !fieldOwner.equals(owner)) {
            // Focus moved from another pane's field: that one is forgotten, nothing is lowered.
            lowerPending = false;
            raised = false;
        }
        if (!front) {
            if (owner.equals(fieldOwner)) forget(owner);
            return Action.NONE;
        }
        fieldOwner = owner;
        // A blur straight followed by this focus keeps what the first one held.
        lowerPending = false;
        if (keyboardUp || !autoShow) return Action.NONE;
        raised = true;
        return Action.RAISE;
    }

    /** Pane {@code owner}'s field lost focus; {@code front} as above. */
    Action blurred(@Nullable String owner, boolean front) {
        if (owner == null || !owner.equals(fieldOwner)) return Action.NONE;
        fieldOwner = null;
        if (!front) {
            raised = false;
            lowerPending = false;
            return Action.NONE;
        }
        if (!raised) return Action.NONE;
        lowerPending = true;
        return Action.LOWER_SOON;
    }

    /** The turn after {@link Action#LOWER_SOON}: lower if no field took the keyboard since. */
    Action lowerDue(boolean keyboardUp) {
        if (!lowerPending) return Action.NONE;
        lowerPending = false;
        boolean wasRaised = raised;
        raised = false;
        // The owner hears every end of a field that asked for the keyboard, down or not: one parked
        // for it (a hardware keyboard attached) must not come back for a field that is gone.
        return wasRaised ? Action.LOWER : Action.NONE;
    }

    /**
     * Pane {@code owner}'s session ended: its field is gone. {@link Action#LOWER} when that field
     * raised the keyboard (the owner hears the field's end, down or not, as {@link #lowerDue}
     * reports it), else {@link Action#NONE}.
     */
    Action ended(@NonNull String owner) {
        if (!owner.equals(fieldOwner)) return Action.NONE;
        boolean wasRaised = raised;
        forget(owner);
        return wasRaised ? Action.LOWER : Action.NONE;
    }

    /** Pane {@code owner} lost focus or went off screen: forget its field. */
    void forget(@NonNull String owner) {
        if (!owner.equals(fieldOwner)) return;
        fieldOwner = null;
        raised = false;
        lowerPending = false;
    }
}
