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

    /** The list's grid: how many columns stand across it on a phone, and how many a button takes. */
    public static final int COLUMNS = 12;
    static final int BUTTON_SPAN = 3;
    /** Roughly a phone's width, dp: a list twice as wide has twice the columns, so tiles keep their size. */
    private static final float PHONE_DP = 400f;

    /** The headings of the widgets' two groups. */
    static final String WIDGETS_APPS = "WIDGETS_APPS";
    static final String WIDGETS_SYSTEM = "WIDGETS_SYSTEM";
    private static final java.util.Map<String, Integer> APPS_SPANS = new java.util.HashMap<>();
    static {
        // The five fill two rows: 7 and 5, then 5, 4 and 3.
        APPS_SPANS.put("block:apps", 7);
        APPS_SPANS.put("block:frequent", 5);
        APPS_SPANS.put("block:media", 5);
        APPS_SPANS.put("block:chip", 4);
        APPS_SPANS.put("block:marks", 3);
    }

    /** How many columns the widget keyed {@code key} takes. */
    static int widgetSpan(@NonNull String key) {
        Integer apps = APPS_SPANS.get(key);
        return apps != null ? apps : "block:az".equals(key) ? 6 : 4;
    }

    /** Whether the widget keyed {@code key} shows more the wider it is, so it takes what its row has left. */
    static boolean widgetGrows(@NonNull String key) {
        return "block:apps".equals(key) || "block:frequent".equals(key) || "block:media".equals(key)
            || "block:az".equals(key);
    }

    /** Whether the widget keyed {@code key} is drawn as wide as its tile; a chip or marks stand at their own width in it. */
    static boolean widgetFills(@NonNull String key) {
        return !"block:chip".equals(key) && !"block:marks".equals(key);
    }

    /** The heading a widget keyed {@code key} stands under. */
    @NonNull
    static String widgetGroup(@NonNull String key) {
        return APPS_SPANS.containsKey(key) ? WIDGETS_APPS : WIDGETS_SYSTEM;
    }

    /** The columns of a list {@code widthDp} wide. */
    static int columns(float widthDp) {
        return COLUMNS * Math.max(1, Math.round(widthDp / PHONE_DP));
    }

    private DockShelf() {}

    /** The section of what fits the Dock edited best, before any other; its tiles are other sections' own. */
    public static final String SUGGESTED = "SUGGESTED";

    /** A section's heading: its name in the table's words. */
    @NonNull
    static String groupName(@NonNull Context context, String group) {
        if (group == null) return "";
        switch (group) {
            case "ITEMS": return context.getString(R.string.dock_table_items);
            case WIDGETS_APPS: return context.getString(R.string.dock_table_widgets_apps);
            case WIDGETS_SYSTEM: return context.getString(R.string.dock_table_widgets_system);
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
     * heading but the widgets' two, and those of no section. Under a query: the tiles of every section whose name or id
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
            } else if (com.termux.app.controlbar.dock.editor.DockAddEntries.ITEMS.equals(item.group)) {
                String group = widgetGroup(item.key);
                if (!group.equals(headed)) out.add(DockTable.headerOf(group));
                headed = group;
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

    /**
     * Fits tiles into rows of {@code columns}: tile {@code i} takes {@code spans[i]} columns, 0 a row of
     * its own. A tile that does not fit starts the next row, and what a row has left goes to its widest
     * tile that {@code grows}, as far as a phone's whole row. The spans are widened in place; each tile's
     * first column and row go into {@code column} and {@code row}. Returns how many rows there are.
     */
    static int fit(@NonNull int[] spans, @NonNull boolean[] grows, int count, int columns, @NonNull int[] column,
                   @NonNull int[] row) {
        int at = 0;
        int in = 0;
        int from = 0;
        for (int i = 0; i < count; i++) {
            boolean whole = spans[i] <= 0;
            if (at > 0 && (whole || at + spans[i] > columns)) {
                widen(spans, grows, from, i, columns - at, column);
                in++;
                at = 0;
            }
            if (at == 0) from = i;
            column[i] = at;
            row[i] = in;
            at = whole ? columns : at + spans[i];
        }
        if (at > 0) widen(spans, grows, from, count, columns - at, column);
        return count == 0 ? 0 : in + 1;
    }

    private static void widen(@NonNull int[] spans, @NonNull boolean[] grows, int from, int to, int left,
                              @NonNull int[] column) {
        int widest = -1;
        for (int i = from; i < to; i++) {
            if (grows[i] && spans[i] > 0 && (widest < 0 || spans[i] > spans[widest])) widest = i;
        }
        if (widest < 0) return;
        int more = Math.min(left, COLUMNS - spans[widest]);
        if (more <= 0) return;
        spans[widest] += more;
        for (int i = widest + 1; i < to; i++) column[i] += more;
    }

    /** Where {@code column} starts across {@code width}, {@code gap} between columns; the end of the last for {@code columns}. */
    static int columnStart(int width, int gap, int columns, int column) {
        return Math.round(column * (width + gap) / (float) columns);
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
