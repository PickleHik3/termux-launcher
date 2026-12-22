package com.termux.app.editmode.add;

import android.content.Context;
import android.view.MotionEvent;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.things.AddItem;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Arrange's shelf (spec "Arrange: the Dock as a board"): the Dock entries the Add sheet offers,
 * as the same tiles, in the sheet while nothing on the board is selected. One catalogue: the
 * entries are the Dock's one catalogue, one section at a time under a chip per section.
 */
public final class DockShelf {

    /** How many tiles stand across the table, whatever its width. */
    public static final int COLUMNS = 4;

    private DockShelf() {}

    /** The section of what fits the Dock edited best, before any other; its tiles are other sections' own. */
    public static final String SUGGESTED = "SUGGESTED";

    /** A section's heading: its name in the table's words. */
    @NonNull
    static String groupName(@NonNull Context context, String group) {
        if (group == null) return "";
        switch (group) {
            case "ITEMS": return context.getString(R.string.dock_table_items);
            case "MULTIPLEXER": return context.getString(R.string.dock_table_multiplexer);
            case "LAUNCHER": return context.getString(R.string.dock_table_launcher);
            case "TERMINAL": return context.getString(R.string.dock_table_terminal);
            case "EXTRA_KEYS": return context.getString(R.string.dock_table_extra_keys);
            case "MACRO": return context.getString(R.string.dock_table_macro);
            default: return group;
        }
    }

    /** A section's chip: its short name. */
    @NonNull
    static String chipName(@NonNull Context context, String group) {
        if (group == null) return "";
        switch (group) {
            case SUGGESTED: return context.getString(R.string.dock_chip_suggested);
            case "ITEMS": return context.getString(R.string.dock_chip_items);
            case "MULTIPLEXER": return context.getString(R.string.dock_chip_multiplexer);
            case "LAUNCHER": return context.getString(R.string.dock_table_launcher);
            case "TERMINAL": return context.getString(R.string.dock_chip_terminal);
            case "EXTRA_KEYS": return context.getString(R.string.dock_chip_extra_keys);
            case "MACRO": return context.getString(R.string.dock_chip_macro);
            default: return group;
        }
    }

    /**
     * The table's sections, one chip each: the groups of {@code items} in their order, less any
     * that {@code placeable} leaves empty. An entry with no section has no chip.
     */
    @NonNull
    public static List<String> sections(@NonNull List<AddItem> items, @NonNull Predicate<AddItem> placeable) {
        return sections(items, placeable, java.util.Collections.<String>emptyList());
    }

    /** As above, {@link #SUGGESTED} first while one of the entries keyed {@code suggested} is offered. */
    @NonNull
    public static List<String> sections(@NonNull List<AddItem> items, @NonNull Predicate<AddItem> placeable,
                                        @NonNull List<String> suggested) {
        List<String> out = new ArrayList<>();
        if (!suggested(items, placeable, suggested).isEmpty()) out.add(SUGGESTED);
        for (AddItem item : items) {
            if (item.group == null || out.contains(item.group) || !placeable.test(item)) continue;
            out.add(item.group);
        }
        return out;
    }

    /** The entries of {@code items} keyed {@code suggested}, in that order, that {@code placeable} lets through. */
    @NonNull
    static List<AddItem> suggested(@NonNull List<AddItem> items, @NonNull Predicate<AddItem> placeable,
                                   @NonNull List<String> suggested) {
        List<AddItem> out = new ArrayList<>(suggested.size());
        for (String key : suggested) {
            for (AddItem item : items) {
                if (!item.key.equals(key)) continue;
                if (placeable.test(item)) out.add(item);
                break;
            }
        }
        return out;
    }

    /** The section shown: {@code kept} while the table offers it, else the first; null when there is none. */
    @Nullable
    public static String shown(@NonNull List<String> sections, @Nullable String kept) {
        if (kept != null && sections.contains(kept)) return kept;
        return sections.isEmpty() ? null : sections.get(0);
    }

    /**
     * The table's cells. With no {@code query}: the tiles of {@code section} alone, with no
     * heading, and those of no section. Under a query: the tiles of every section whose name or id
     * holds every word, a heading where the section changes; a section with no tile left has none.
     * Only what {@code placeable} lets through stands.
     */
    @NonNull
    public static List<DockTable.Cell> cells(@NonNull List<AddItem> items, @NonNull Predicate<AddItem> placeable,
                                             @Nullable String query, @Nullable String section) {
        boolean searching = query != null && !query.trim().isEmpty();
        List<DockTable.Cell> out = new ArrayList<>(items.size() + 6);
        String headed = null;
        for (AddItem item : items) {
            if (!placeable.test(item)) continue;
            if (searching) {
                if (!DockTable.matches(item, query)) continue;
                if (item.group != null && !item.group.equals(headed)) {
                    out.add(DockTable.headerOf(item.group));
                    headed = item.group;
                }
            } else if (item.group != null && !item.group.equals(section)) {
                continue;
            }
            out.add(DockTable.cellOf(item));
        }
        return out;
    }

    /** The cells of {@code items} in their order, no headings: what is suggested. */
    @NonNull
    static List<DockTable.Cell> cells(@NonNull List<AddItem> items, @NonNull Predicate<AddItem> placeable) {
        List<DockTable.Cell> out = new ArrayList<>(items.size());
        for (AddItem item : items) if (placeable.test(item)) out.add(DockTable.cellOf(item));
        return out;
    }

    /** A tile's width when {@link #COLUMNS} of them and the gaps between share {@code width}. */
    public static int columnWidth(int width, int gap) {
        return Math.max(0, (width - (COLUMNS - 1) * gap) / COLUMNS);
    }

    /**
     * The table's flow: tiles left to right in rows that wrap at {@code maxWidth}, {@code hGap}
     * between tiles and {@code vGap} between rows; a tile of width {@code -1} (a heading) takes a
     * row of its own, the whole width. Each tile's left and top go into {@code out}, two per tile;
     * returns the height of all rows.
     */
    public static int flow(@NonNull int[] widths, @NonNull int[] heights, int count, int maxWidth, int hGap,
                           int vGap, @NonNull int[] out) {
        int x = 0;
        int y = 0;
        int rowHeight = 0;
        for (int i = 0; i < count; i++) {
            boolean whole = widths[i] < 0;
            int width = whole ? maxWidth : widths[i];
            if (x > 0 && (whole || x + width > maxWidth)) {
                y += rowHeight + vGap;
                x = 0;
                rowHeight = 0;
            }
            out[2 * i] = x;
            out[2 * i + 1] = y;
            rowHeight = Math.max(rowHeight, heights[i]);
            x = whole ? maxWidth : x + width + hGap;
        }
        return count == 0 ? 0 : y + rowHeight;
    }

    /**
     * The shelf's frame: while a tile is carried onto the board, every event of that finger goes to
     * the carry, not the list (the card's scroll does not take it either).
     */
    static final class Frame extends FrameLayout {
        @Nullable private Consumer<MotionEvent> mCarry;

        Frame(@NonNull Context context) {
            super(context);
        }

        /** Hands the rest of this gesture to {@code sink}; the list's own touch is cancelled. */
        void forwardCarryTo(@NonNull Consumer<MotionEvent> sink) {
            mCarry = sink;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            MotionEvent cancel = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_CANCEL, 0f, 0f, 0);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            Consumer<MotionEvent> carry = mCarry;
            if (carry == null) return super.dispatchTouchEvent(event);
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) mCarry = null;
            carry.accept(event);
            return true;
        }
    }
}
