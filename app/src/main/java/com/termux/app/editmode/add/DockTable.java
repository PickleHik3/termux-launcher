package com.termux.app.editmode.add;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.things.AddItem;

import java.util.ArrayList;
import java.util.List;

/**
 * The Add sheet's Dock buttons as a table of key caps under small headers, one per catalogue group.
 * Pure: which cells a search leaves, and how many caps fit across.
 */
final class DockTable {

    private DockTable() { }

    /** The narrowest a cap is drawn, dp: the columns are as many as fit. */
    static final int MIN_CAP_DP = 80;

    /** The catalogue group whose caps carry their name under the glyph (actions' glyphs repeat). */
    static final String NAMED_GROUP = "ACTIONS";

    /** Quick add's short list (spec "Quick add"): the Dock part's first page, caps named, no header. */
    static final String QUICK_GROUP = "QUICK";
    /** Custom's page: Text and App shortcut, caps named, no header. */
    static final String CUSTOM_GROUP = "CUSTOM";
    /** The Back cap at the top of Extra keys or Custom: it turns the list back to the short list. */
    static final String BACK_GROUP = "BACK";
    static final String BACK_KEY = "page:back";
    /** The doors on the short list and the pages they open. */
    static final String DOOR_KEYS = "page:keys";
    static final String DOOR_CUSTOM = "page:custom";
    static final String PAGE_KEYS = "keys";
    static final String PAGE_CUSTOM = "custom";

    /** The page a door's key opens, or null when {@code key} is not a door. */
    @Nullable
    static String pageOpenedBy(@Nullable String key) {
        if (DOOR_KEYS.equals(key)) return PAGE_KEYS;
        if (DOOR_CUSTOM.equals(key)) return PAGE_CUSTOM;
        return null;
    }

    /** Whether a cap of {@code group} carries its name under its glyph. */
    static boolean named(@Nullable String group) {
        return NAMED_GROUP.equals(group) || QUICK_GROUP.equals(group) || CUSTOM_GROUP.equals(group)
            || BACK_GROUP.equals(group);
    }

    /** Whether {@code group} gets a small header over its caps: only the Extra keys groups do. */
    private static boolean headed(@Nullable String group) {
        return group != null && !QUICK_GROUP.equals(group) && !CUSTOM_GROUP.equals(group) && !BACK_GROUP.equals(group);
    }

    /** The page an item of {@code group} stands on: null for the short list, else Extra keys or Custom. */
    @Nullable
    private static String pageOf(@Nullable String group) {
        if (group == null || QUICK_GROUP.equals(group)) return null;
        return CUSTOM_GROUP.equals(group) ? PAGE_CUSTOM : PAGE_KEYS;
    }

    /**
     * Quick add's cells for {@code items} (every page, the catalogue's order) on {@code page} (null
     * for the short list): a page other than the short list starts with a Back cap reading
     * {@code back}. A search looks through every page's entries, doors left out, so a key is found
     * without turning to Extra keys.
     */
    @NonNull
    static List<Cell> quickCells(@NonNull List<AddItem> items, @Nullable String query, @Nullable String page,
                                 @NonNull String back) {
        boolean searching = query != null && !query.trim().isEmpty();
        List<AddItem> shown = new ArrayList<>(items.size());
        for (AddItem item : items) {
            if (searching ? pageOpenedBy(item.key) == null : java.util.Objects.equals(pageOf(item.group), page)) {
                shown.add(item);
            }
        }
        List<Cell> out = new ArrayList<>(shown.size() + 4);
        if (!searching && page != null) {
            out.add(new Cell(BACK_GROUP, new AddItem(AddItem.KIND_DOCK, BACK_KEY, back, null, BACK_GROUP)));
        }
        out.addAll(cells(shown, searching ? query : null));
        return out;
    }

    /** One cell: a group's header ({@link #item} null) or a cap. */
    static final class Cell {
        @Nullable final String group;
        @Nullable final AddItem item;

        private Cell(@Nullable String group, @Nullable AddItem item) {
            this.group = group;
            this.item = item;
        }

        boolean isHeader() {
            return item == null;
        }
    }

    /** How many caps fit across {@code widthDp}: at least one. */
    static int columns(float widthDp) {
        return Math.max(1, (int) (widthDp / MIN_CAP_DP));
    }

    /** Whether {@code item} survives {@code query}: every word is in its name or in what it sends. */
    static boolean matches(@NonNull AddItem item, @Nullable String query) {
        int colon = item.key.lastIndexOf(':');
        return AddSheetPolicy.matches(query, item.label + " " + item.key.substring(colon + 1));
    }

    /**
     * The cells for {@code items} (the catalogue's order) under {@code query}: a header where the
     * group changes, then its caps; a group with no cap left has no header.
     */
    @NonNull
    static List<Cell> cells(@NonNull List<AddItem> items, @Nullable String query) {
        List<Cell> out = new ArrayList<>(items.size() + 6);
        String shown = null;
        for (AddItem item : items) {
            if (!matches(item, query)) continue;
            String group = item.group;
            if (headed(group) && !group.equals(shown)) {
                out.add(new Cell(group, null));
                shown = group;
            }
            out.add(new Cell(group, item));
        }
        return out;
    }
}
