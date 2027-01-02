package com.termux.app.controlbar.dock.editor;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.model.DockLayoutKind;

/** Tests outside this package reaching the Dock editor's model the way a tap on the board does. */
public final class ArrangeTestHooks {
    private ArrangeTestHooks() { }

    /** A tap on the free cell {@code cell} of row {@code row} while Arrange stands. */
    public static void tapFree(@NonNull DockThings things, int row, int cell) {
        DockEditorController controller = things.controller();
        if (controller == null) throw new IllegalStateException("no visit");
        controller.tap(new DockEditorGestures.Target(DockEditorGestures.Kind.EMPTY_CELL, row, cell, null));
    }

    /** Removes what the model has selected (the row picked by a tap on its free cell). */
    public static void removeSelected(@NonNull DockThings things) {
        DockEditorController controller = things.controller();
        if (controller != null) controller.removeSelected();
    }

    /** Puts {@code kind}'s layout on the board, as the head's Home | Terminal switch does. */
    public static void chooseKind(@NonNull DockThings things, @NonNull DockLayoutKind kind) {
        DockEditorController controller = things.controller();
        if (controller != null) controller.chooseKind(kind);
    }
}
