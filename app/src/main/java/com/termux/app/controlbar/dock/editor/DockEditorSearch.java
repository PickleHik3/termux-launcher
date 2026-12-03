package com.termux.app.controlbar.dock.editor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.edit.DockPickerCatalogue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** The "Add button" sheet's search: an entry stays when its legend, name or id holds the text. Pure. */
final class DockEditorSearch {

    private DockEditorSearch() {}

    /** The text to look for: trimmed and lower-cased; empty matches everything. */
    @NonNull
    static String query(@Nullable CharSequence typed) {
        return typed == null ? "" : typed.toString().trim().toLowerCase(Locale.ROOT);
    }

    /** Whether any of {@code fields} holds {@code query} (already made by {@link #query}), ignoring case. */
    static boolean matches(@NonNull String query, @Nullable CharSequence... fields) {
        if (query.isEmpty()) return true;
        for (CharSequence field : fields) {
            if (field != null && field.toString().toLowerCase(Locale.ROOT).contains(query)) return true;
        }
        return false;
    }

    /** The entries whose legend ({@code legendOf}) or id holds {@code query}, in order. */
    @NonNull
    static List<DockPickerCatalogue.Entry> filter(@NonNull List<DockPickerCatalogue.Entry> entries,
                                                  @NonNull String query,
                                                  @NonNull Function<DockPickerCatalogue.Entry, CharSequence> legendOf) {
        if (query.isEmpty()) return entries;
        List<DockPickerCatalogue.Entry> out = new ArrayList<>();
        for (DockPickerCatalogue.Entry entry : entries) {
            if (matches(query, legendOf.apply(entry), entry.id)) out.add(entry);
        }
        return out;
    }
}
