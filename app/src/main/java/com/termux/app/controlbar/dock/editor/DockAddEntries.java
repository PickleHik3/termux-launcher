package com.termux.app.controlbar.dock.editor;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockNames;
import com.termux.app.controlbar.dock.edit.DockPickerCatalogue;
import com.termux.app.things.AddItem;

import java.util.ArrayList;
import java.util.List;

/**
 * The Dock's catalogue as the one Add sheet's entries: each {@link AddItem#payload} is the
 * {@link DockPickerCatalogue.Entry}, its key the entry's id. Status blocks follow the catalogue's
 * own rule (only the bar that holds the row offers them); blocks already placed are left for the
 * Dock's {@code AddTarget} to refuse.
 */
public final class DockAddEntries {

    private DockAddEntries() { }

    @NonNull
    public static List<AddItem> items(@NonNull Context context, @NonNull DockLayoutKind kind,
                                      @Nullable String statusPlace) {
        return items(context, null, kind, statusPlace);
    }

    /**
     * Quick add's entries, every page ({@link DockPickerCatalogue#quick}): the sheet's Dock part shows
     * the short list first and turns to Extra keys or Custom through their doors. Each item's group is
     * its catalogue group's name. Blocks {@code editing} already holds are left out.
     */
    @NonNull
    public static List<AddItem> items(@NonNull Context context, @Nullable DockLayout editing,
                                      @NonNull DockLayoutKind kind, @Nullable String statusPlace) {
        List<String> actions = LauncherDockEditorHost.withFace(context, DockNames.INSTANCE.actionIds());
        List<AddItem> out = new ArrayList<>();
        for (DockPickerCatalogue.Entry entry : DockPickerCatalogue.quick(editing, actions, kind, statusPlace)) {
            out.add(new AddItem(AddItem.KIND_DOCK, entry.id, DockEditorCards.entryName(context, entry), entry,
                entry.group.name()));
        }
        return out;
    }
}
