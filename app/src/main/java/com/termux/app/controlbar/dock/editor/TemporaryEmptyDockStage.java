package com.termux.app.controlbar.dock.editor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockLayoutKind;

/**
 * TEMPORARY: stands in for the control bar until it implements {@link DockEditorStage} (the next
 * slice). It places nothing and answers an empty geometry, so the editor shows its strip and
 * context row over the untouched Dock and draws nothing on it. Replace it at
 * {@code TermuxActivity.openDockEditor()} with the bar's own stage, then delete this class.
 */
public final class TemporaryEmptyDockStage implements DockEditorStage {

    @Override
    public void show(@NonNull DockLayoutKind kind, boolean typing, int page) { }

    @Override
    public void clear() { }

    @NonNull
    @Override
    public Geometry geometry() {
        return Geometry.EMPTY;
    }

    @Override
    public void setListener(@Nullable Listener listener) { }
}
