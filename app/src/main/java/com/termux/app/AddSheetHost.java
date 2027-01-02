package com.termux.app;

import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockLayoutKind;

final class AddSheetHost implements com.termux.app.editmode.add.AddSheetController.Host {
    @NonNull private final TermuxActivity mActivity;

    AddSheetHost(@NonNull TermuxActivity activity) {
        mActivity = activity;
    }

    // Carries over edit mode's miniature land where they are released on the picture.
    @Override public boolean toDesktop(float rawX, float rawY, @NonNull float[] out) {
        return mActivity.mEditMode.toDesktop(rawX, rawY, out);
    }

    @Nullable private Runnable mLookChanged;
    private final com.termux.app.look.TrmxLookStore.Listener mLook = () -> {
        if (mLookChanged != null) mLookChanged.run();
    };

    @NonNull @Override public android.content.Context context() {
        return mActivity;
    }

    @Nullable @Override public ViewGroup layer() {
        return com.termux.app.window.WindowLayers.host(mActivity,
            com.termux.app.window.WindowLayer.EDITOR);
    }

    @Nullable @Override public com.termux.app.surfaces.EditSurfaceLook.Glass glass() {
        return mActivity.editSheetGlass();
    }

    @Nullable @Override public com.termux.app.launcher.widget.WidgetAddSource widgets() {
        return mActivity.mWidgetPaneController == null ? null : mActivity.mWidgetPaneController.addSource();
    }

    @NonNull @Override public java.util.List<com.termux.app.things.AddItem> dockItems() {
        // While the Dock is being arranged, the layout it edits owns the catalogue.
        java.util.List<com.termux.app.things.AddItem> staged = mActivity.mDockThings.addItems(mActivity);
        if (staged != null) return staged;
        com.termux.app.controlbar.ControlBar bar = mActivity.mControlBar;
        return com.termux.app.controlbar.dock.editor.DockAddEntries.shelf(mActivity, null,
            bar != null ? bar.frontLayoutKind() : DockLayoutKind.HOME);
    }

    @NonNull @Override public java.util.List<com.termux.app.things.AddItem> apps() {
        java.util.List<com.termux.app.things.AddItem> out = new java.util.ArrayList<>();
        for (com.termux.app.launcher.model.LauncherAppEntry entry
            : com.termux.app.launcher.data.LauncherAppDataProvider.getInstance(mActivity).getAllApps()) {
            out.add(new com.termux.app.things.AddItem(com.termux.app.things.AddItem.KIND_APP,
                entry.appRef.packageName + "/" + entry.appRef.activityName, entry.label, entry));
        }
        return out;
    }

    @Nullable @Override public android.graphics.drawable.Drawable iconOf(
            @NonNull com.termux.app.things.AddItem item) {
        if (item.payload instanceof com.termux.app.controlbar.dock.edit.DockPickerCatalogue.Entry) {
            // A Dock action shows its glyph on its cap; keys and the rest show their name.
            DockButton button =
                ((com.termux.app.controlbar.dock.edit.DockPickerCatalogue.Entry) item.payload).button;
            if (button == null || button.tap().kind() != DockAct.Kind.ACTION) return null;
            return com.termux.app.controlbar.ControlBar.toolGlyph(mActivity, button.tap());
        }
        if (!(item.payload instanceof com.termux.app.launcher.model.LauncherAppEntry)) return null;
        return com.termux.app.launcher.data.LauncherAppDataProvider.artworkFor(mActivity,
            (com.termux.app.launcher.model.LauncherAppEntry) item.payload,
            com.termux.app.surfaces.EditSurfaceLook.ink(mActivity));
    }

    @NonNull @Override public java.util.List<com.termux.app.things.ThingProvider> providers() {
        return mActivity.mEditMode.providers();
    }

    @Nullable @Override public com.termux.app.things.ThingProvider providerOf(@Nullable String thingId) {
        return mActivity.mEditMode.providerOf(thingId);
    }

    @Override public void select(@NonNull String thingId) {
        mActivity.mEditMode.select(thingId);
    }

    @Override public void searchFocus(@Nullable View editor) {
        mActivity.handSystemImeToSearch(editor);
    }

    @Override public void listenLook(@Nullable Runnable changed) {
        if (changed == null) mActivity.trmxLooks().removeListener(mLook);
        else if (mLookChanged == null) mActivity.trmxLooks().addListener(mLook);
        mLookChanged = changed;
    }

    @Override public void notice(@NonNull String message) {
        android.widget.Toast.makeText(mActivity, message, android.widget.Toast.LENGTH_SHORT).show();
    }
}
