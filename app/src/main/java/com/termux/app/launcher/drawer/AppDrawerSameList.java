package com.termux.app.launcher.drawer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.SuggestionBarView;
import com.termux.app.launcher.model.LauncherAppEntry;

import java.util.List;

/**
 * Tells a list handed to one of the drawer's lists again from a new one.
 *
 * <p>Every open hands each list what it already shows: the Dock, the metrics, the catalogue. A
 * list that rebinds for that recycles and rebinds a screenful of cells on the frame the finger
 * starts moving, so each list asks here first and does nothing for a repeat.
 *
 * <p>App entries and category buckets are immutable and the catalogue hands out the same ones
 * until it reloads, so the same instances in the same order are the same cells. A folder can
 * change inside while keeping its id, so a folder row is only ever the same <em>place</em>: the
 * list rebinds its folder rows and nothing else.
 */
final class AppDrawerSameList {

    private AppDrawerSameList() {}

    /** The same entries, by instance, in the same order. */
    static boolean entries(@NonNull List<LauncherAppEntry> shown,
                           @NonNull List<LauncherAppEntry> next) {
        if (shown.size() != next.size()) return false;
        for (int i = 0; i < shown.size(); i++) if (shown.get(i) != next.get(i)) return false;
        return true;
    }

    /** The same rows: each app the same instance, each folder the same folder in the same place. */
    static boolean rows(@NonNull List<AppDrawerItem> shown, @NonNull List<AppDrawerItem> next) {
        if (shown.size() != next.size()) return false;
        for (int i = 0; i < shown.size(); i++) {
            AppDrawerItem a = shown.get(i);
            AppDrawerItem b = next.get(i);
            if (a.kind != b.kind || a.app != b.app) return false;
            if (a.kind == AppDrawerItem.Kind.FOLDER && !a.stableId.equals(b.stableId)) return false;
        }
        return true;
    }

    /**
     * The same categories in the same order, under the same names, each with the same apps and the
     * same previews.
     */
    static boolean buckets(@NonNull List<AppDrawerCategoryBucket> shown,
                           @NonNull List<AppDrawerCategoryBucket> next) {
        if (shown.size() != next.size()) return false;
        for (int i = 0; i < shown.size(); i++) {
            AppDrawerCategoryBucket a = shown.get(i);
            AppDrawerCategoryBucket b = next.get(i);
            if (a == b) continue;
            if (!a.category.equals(b.category)
                || !java.util.Objects.equals(a.category.title, b.category.title)
                || !entries(a.entries(), b.entries())
                || !entries(a.previews(), b.previews())) return false;
        }
        return true;
    }

    /**
     * What a cell takes from the Dock when it binds, as one number to compare: the Dock's
     * {@link SuggestionBarView#cellLookRevision()}, or -1 with no Dock.
     */
    static int lookOf(@Nullable SuggestionBarView dock) {
        return dock == null ? -1 : dock.cellLookRevision();
    }
}
