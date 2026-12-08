package com.termux.app.controlbar.dock.editor;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockNames;
import com.termux.app.controlbar.dock.edit.DockPickerCatalogue;
import com.termux.app.editmode.add.DockShelf;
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

    /**
     * Arrange's shelf: every thing the Dock can hold as its own tile (group {@link DockShelf#GROUP}),
     * first the blocks that can be placed, then each action with a glyph of its own, then the doors
     * (Extra keys, Macro, App, Custom); then {@link #items} whole, which the doors' pages turn to.
     */
    @NonNull
    public static List<AddItem> shelf(@NonNull Context context, @Nullable DockLayout editing,
                                      @NonNull DockLayoutKind kind, @Nullable String statusPlace) {
        List<AddItem> pages = items(context, editing, kind, statusPlace);
        List<String> actions = LauncherDockEditorHost.withFace(context, DockNames.INSTANCE.actionIds());
        List<DockPickerCatalogue.Entry> quick = DockPickerCatalogue.quick(editing, actions, kind, statusPlace);
        List<DockPickerCatalogue.Entry> all = DockPickerCatalogue.entries(editing, actions, kind, statusPlace);
        List<AddItem> out = new ArrayList<>(pages.size() + 24);
        // Every block the layout can still place (Marks and Readings on a Workspace too), under the
        // short list's name where it has one.
        for (DockPickerCatalogue.Entry entry : all) {
            if (entry.group != DockPickerCatalogue.Group.BLOCKS) continue;
            DockPickerCatalogue.Entry named = entry;
            for (DockPickerCatalogue.Entry q : quick) if (q.id.equals(entry.id)) named = q;
            out.add(tile(context, named));
        }
        for (DockPickerCatalogue.Entry entry : all) {
            if (entry.group != DockPickerCatalogue.Group.ACTIONS || entry.button == null
                || entry.button.tap().kind() != DockAct.Kind.ACTION
                || com.termux.app.controlbar.ControlBar.toolGlyph(context, entry.button.tap()) == null) continue;
            out.add(tile(context, entry));
        }
        for (String door : new String[] {DockPickerCatalogue.PAGE_KEYS, DockPickerCatalogue.FORM_MACRO,
            DockPickerCatalogue.FORM_APP, DockPickerCatalogue.PAGE_CUSTOM}) {
            for (DockPickerCatalogue.Entry entry : quick) {
                if (entry.id.equals(door)) out.add(tile(context, entry));
            }
        }
        out.addAll(pages);
        return out;
    }

    /** One shelf tile: the entry under the plain name of its kind (a door without its arrow or dots). */
    @NonNull
    private static AddItem tile(@NonNull Context context, @NonNull DockPickerCatalogue.Entry entry) {
        String name;
        switch (entry.id) {
            case DockPickerCatalogue.PAGE_KEYS: name = context.getString(R.string.dock_shelf_extra_keys); break;
            case DockPickerCatalogue.FORM_MACRO: name = context.getString(R.string.dock_shelf_macro); break;
            case DockPickerCatalogue.FORM_APP: name = context.getString(R.string.dock_shelf_app); break;
            case DockPickerCatalogue.PAGE_CUSTOM: name = context.getString(R.string.dock_shelf_custom); break;
            default: name = DockEditorCards.entryName(context, entry); break;
        }
        return new AddItem(AddItem.KIND_DOCK, entry.id, name, entry, DockShelf.GROUP);
    }

    /** The glyph of a Dock entry's tile in the surface's ink, or null when its kind has none. */
    @Nullable
    public static android.graphics.drawable.Drawable glyphOf(@NonNull Context context, @NonNull AddItem item) {
        return item.payload instanceof DockPickerCatalogue.Entry
            ? glyphOf(context, (DockPickerCatalogue.Entry) item.payload) : null;
    }

    /** An entry's glyph in the surface's ink; null for a key, which reads by its words. */
    @androidx.annotation.Nullable
    static android.graphics.drawable.Drawable glyphOf(@androidx.annotation.NonNull android.content.Context context,
                                                      @androidx.annotation.NonNull DockPickerCatalogue.Entry entry) {
        switch (entry.id) {
            case DockPickerCatalogue.PAGE_KEYS: return glyph(context, com.termux.R.drawable.ic_ms_keyboard);
            case DockPickerCatalogue.PAGE_CUSTOM: return glyph(context, com.termux.R.drawable.ic_rl_edit);
            case DockPickerCatalogue.FORM_MACRO: return glyph(context, com.termux.R.drawable.ic_ms_keyboard_command_key);
            case DockPickerCatalogue.FORM_TEXT: return glyph(context, com.termux.R.drawable.ic_ms_text_fields);
            case DockPickerCatalogue.FORM_APP: return glyph(context, com.termux.R.drawable.ic_ms_apps);
            default: break;
        }
        if (entry.block == com.termux.app.controlbar.dock.DockBlock.PINNED_APPS) {
            return glyph(context, com.termux.R.drawable.ic_rl_apps);
        }
        if (entry.block != null) return glyph(context, com.termux.R.drawable.ic_rl_home);
        if (entry.button != null && entry.button.tap().kind() == com.termux.app.controlbar.dock.DockAct.Kind.ACTION) {
            android.graphics.drawable.Drawable tool =
                com.termux.app.controlbar.ControlBar.toolGlyph(context, entry.button.tap());
            return tool == null ? null : tool.mutate();
        }
        return null;
    }

    @androidx.annotation.Nullable
    private static android.graphics.drawable.Drawable glyph(@androidx.annotation.NonNull android.content.Context context,
                                                            int id) {
        android.graphics.drawable.Drawable drawable = androidx.core.content.ContextCompat.getDrawable(context, id);
        return drawable == null ? null : drawable.mutate();
    }
}
