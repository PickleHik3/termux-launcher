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
            if (group != null && !group.equals(shown)) {
                out.add(new Cell(group, null));
                shown = group;
            }
            out.add(new Cell(group, item));
        }
        return out;
    }
}
