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

    /** The size words' box as last drawn, then the selected item's ring: {@code [l, t, r, b, l, t, r, b]}. */
    @NonNull
    public static float[] sizeBoxAndRing(@NonNull DockThings things) {
        DockEditorOverlay overlay = things.overlay();
        if (overlay == null) throw new IllegalStateException("no overlay");
        android.graphics.RectF box = overlay.sizeBox();
        android.graphics.RectF ring = overlay.singleRing();
        return new float[] {box.left, box.top, box.right, box.bottom, ring.left, ring.top, ring.right, ring.bottom};
    }

    /** Removes what the model has selected (the aimed row after a tap on its free cell). */
    public static void removeSelected(@NonNull DockThings things) {
        DockEditorController controller = things.controller();
        if (controller != null) controller.removeSelected();
    }
}
