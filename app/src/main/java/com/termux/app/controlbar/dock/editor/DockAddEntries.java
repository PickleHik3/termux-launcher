package com.termux.app.controlbar.dock.editor;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockCatalogue;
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

    /** The group of the table's first section, the blocks; every other group is a {@link DockCatalogue.Section}'s name. */
    public static final String ITEMS = "ITEMS";

    /**
     * The Layout tab's table ({@link DockPickerCatalogue#table}): the blocks under {@link #ITEMS},
     * then every button of the catalogue under its section's name. A number button offers the next
     * number {@code editing} does not hold.
     */
    @NonNull
    public static List<AddItem> shelf(@NonNull Context context, @Nullable DockLayout editing,
                                      @NonNull DockLayoutKind kind, @Nullable String statusPlace) {
        List<DockPickerCatalogue.Entry> table = DockPickerCatalogue.table(editing, kind, statusPlace);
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
    static int blockGlyph(@androidx.annotation.NonNull com.termux.app.controlbar.dock.DockBlock block) {
        switch (block) {
            case MARKS: return com.termux.R.drawable.ic_ms_more_horiz;
            case CPU: return com.termux.R.drawable.ic_reading_cpu_outline;
            case GPU: return com.termux.R.drawable.ic_ms_speed;
            case MEMORY: return com.termux.R.drawable.ic_reading_ram_outline;
            case BATTERY: return com.termux.R.drawable.ic_reading_battery_outline;
            case WEATHER: return com.termux.R.drawable.ic_reading_cloud;
            case NOTIFICATIONS: return com.termux.R.drawable.ic_rl_bell;
            case TEXT_SIZE: return com.termux.R.drawable.ic_dk_font_size_toggle;
            case CLOCK: return com.termux.R.drawable.ic_ms_schedule;
            case MEDIA: return com.termux.R.drawable.ic_ms_music_note;
            default: return com.termux.R.drawable.ic_rl_home;
        }
    }

    /** An entry's glyph in the surface's ink; null for a key, which reads by its words. */
    @androidx.annotation.Nullable
    static android.graphics.drawable.Drawable glyphOf(@androidx.annotation.NonNull android.content.Context context,
                                                      @androidx.annotation.NonNull DockPickerCatalogue.Entry entry) {
        DockCatalogue.Button listed = entry.section == null ? null : DockCatalogue.of(entry.id);
        if (listed != null) return listed.glyph == 0 ? null : glyph(context, listed.glyph);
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
        if (entry.block != null) return glyph(context, blockGlyph(entry.block));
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
