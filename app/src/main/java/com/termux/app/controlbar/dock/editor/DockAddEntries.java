package com.termux.app.controlbar.dock.editor;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockCatalogue;
import com.termux.app.controlbar.dock.edit.DockPickerCatalogue;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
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

    /** The group of the table's first section, the blocks; every other group is a {@link DockCatalogue.Section}'s name. */
    public static final String ITEMS = "ITEMS";

    /**
     * The Layout tab's table ({@link DockPickerCatalogue#table}): the blocks under {@link #ITEMS},
     * then every button of the catalogue under its section's name. A number button offers the next
     * number {@code editing} does not hold.
     */
    @NonNull
    public static List<AddItem> shelf(@NonNull Context context, @Nullable DockLayout editing,
                                      @NonNull DockLayoutKind kind) {
        List<DockPickerCatalogue.Entry> table = DockPickerCatalogue.table(editing, kind);
        List<AddItem> out = new ArrayList<>(table.size());
        for (DockPickerCatalogue.Entry entry : table) {
            out.add(new AddItem(AddItem.KIND_DOCK, entry.id, DockEditorCards.entryName(context, entry), entry,
                entry.section == null ? ITEMS : entry.section.name()));
        }
        return out;
    }

    /** The glyph of a Dock entry's tile in the surface's ink, or null when its kind has none. */
    @Nullable
    public static android.graphics.drawable.Drawable glyphOf(@NonNull Context context, @NonNull AddItem item) {
        return item.payload instanceof DockPickerCatalogue.Entry
            ? glyphOf(context, (DockPickerCatalogue.Entry) item.payload) : null;
    }

    /** The glyph a block's tile wears. */
    @androidx.annotation.DrawableRes
    static int blockGlyph(@androidx.annotation.NonNull DockBlock block) {
        return block.glyphRes();
    }

    /** An entry's glyph in the surface's ink; null for a key, which reads by its words. */
    @androidx.annotation.Nullable
    static android.graphics.drawable.Drawable glyphOf(@androidx.annotation.NonNull android.content.Context context,
                                                      @androidx.annotation.NonNull DockPickerCatalogue.Entry entry) {
        // A number or valued button's entry carries its value in its id: its action finds the listing.
        DockCatalogue.Button listed = entry.section == null ? null
            : entry.button != null && entry.button.tap().kind() == DockAct.Kind.ACTION
            ? DockCatalogue.ofAction(entry.button.tap().value()) : DockCatalogue.of(entry.id);
        if (listed != null) return listed.glyph == 0 ? null : glyph(context, listed.glyph);
        if (entry.block != null) return glyph(context, blockGlyph(entry.block));
        if (entry.button != null && entry.button.tap().kind() == DockAct.Kind.ACTION) {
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
