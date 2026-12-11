package com.termux.app.controlbar.dock.editor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.edit.DockEdit;

/** Tests outside this package reaching the Dock editor's model the way a tap on the board does. */
public final class ArrangeTestHooks {
    private ArrangeTestHooks() { }

    /** A tap on the free cell {@code cell} of row {@code row} while Arrange stands. */
    public static void aimAt(@NonNull DockThings things, int row, int cell) {
        DockEditorController controller = things.controller();
        if (controller == null) throw new IllegalStateException("no visit");
        controller.aimAt(new DockEditorGestures.Target(DockEditorGestures.Kind.EMPTY_CELL, row, cell, null));
    }

    /** The cell the shelf aims at, or null. */
    @Nullable
    public static DockEdit.Spot aim(@NonNull DockThings things) {
        DockEditorController controller = things.controller();
        return controller == null ? null : controller.addAim();
    }

    /** Removes what the model has selected (the aimed row after a tap on its free cell). */
    public static void removeSelected(@NonNull DockThings things) {
        DockEditorController controller = things.controller();
        if (controller != null) controller.removeSelected();
    }

    /** Puts {@code kind}'s layout on the board, as the head's Home | Terminal switch does. */
    public static void chooseKind(@NonNull DockThings things, @NonNull com.termux.app.controlbar.dock.DockLayoutKind kind) {
        DockEditorController controller = things.controller();
        if (controller != null) controller.chooseKind(kind);
    }
}
