package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * What a Dock layout may be (spec "Rows, the grid and pages"): the cells and row height ranges, at
 * most {@link #MAX_ROWS_KEYBOARD_DOWN} counted rows with the keyboard down and
 * {@link #MAX_ROWS_TYPING} while typing (rows are lines: a band of two lines counts as two, a row
 * marked always counts in both, and the A-Z strip is not counted), every item inside the cells and
 * lines of its row, no item taller than {@link #mostLines}, no two items on one cell, a pill's items touching in one
 * row, and every button something a line can say. The editor calls {@link #check} to refuse a
 * change; {@link #all} lists every problem. Neither throws.
 */
public final class DockLimits {

    /** The most counted rows that show with the keyboard down. */
    public static final int MAX_ROWS_KEYBOARD_DOWN = 4;
    /** The most counted rows that show while typing. */
    public static final int MAX_ROWS_TYPING = 3;
    /**
     * The most rows a layout can hold: every counted row shows with the keyboard down or while
     * typing, and the A-Z strip is the one row that counts in neither.
     */
    public static final int MOST_ROWS = MAX_ROWS_KEYBOARD_DOWN + MAX_ROWS_TYPING + 1;

    private static final int NONE = -1;

    /** Why a layout is refused. */
    public enum Reason {
        /** No problem. */
        NONE,
        CELLS_OUT_OF_RANGE,
        ROW_HEIGHT_OUT_OF_RANGE,
        /** A row past {@link #MAX_ROWS_KEYBOARD_DOWN} shows with the keyboard down. */
        TOO_MANY_ROWS_KEYBOARD_DOWN,
        /** A row past {@link #MAX_ROWS_TYPING} shows while typing. */
        TOO_MANY_ROWS_TYPING,
        /** An item is less than one cell wide or one line tall. */
        BAD_WIDTH,
        /** A row is less than one line tall. */
        BAD_LINES,
        /**
         * A block spans more lines than it may ({@link #mostLines}): one for the marks, the old
         * readings cluster and the A-Z strip, three for a sized item.
         */
        ONE_LINE,
        /** An item reaches before the first cell or past the last. */
        ITEM_OUTSIDE_CELLS,
        /** Two items share a cell. */
        ITEMS_OVERLAP,
        /** A pill's items are not touching neighbours, or one pill number is used twice apart. */
        /** A group outside its row, across another group, cutting an item, or in a row that takes none. */
        BAD_GROUP,
        /** A divider that is not on a line between two cells of its row. */
        BAD_DIVIDER,
        /** An act that cannot be stored: an empty or multi-word key, text with a line break. */
        BAD_ACT,
        /** The A-Z block shares its row with another item, or sits on a later page: it is a strip alone. */
        AZ_NOT_ALONE,
        /** The A-Z strip shows where no row of Pinned apps shows with it: in a keyboard state, or on a page. */
        AZ_NEEDS_APPS,
        /** A block shows twice at once: in one keyboard state, on one page. The Dock has one of each. */
        BLOCK_TWICE,
        /** The top row has a second page or line, holds the A-Z strip, or there are two. */
        BAD_TOP_ROW,
        /** The pinned apps stand on the top row: their deck is taller than its line. */
        PINS_ON_TOP,
        /** A button on the top row stands in a row of the Dock too: each item stands once. */
        BUTTON_TWICE,
        /** A button name that a line cannot carry. */
        BAD_NAME,
        /** A named button that is not the definition of its name. */
        NAME_MISMATCH,
        /** A button a bare word cannot say (text, a second key, a label, an unknown action) has no name. */
        UNNAMED_BUTTON
    }

    /** The first thing wrong: a reason and where. */
    public static final class Problem {
        private static final Problem OK = new Problem(null, Reason.NONE, NONE, NONE, NONE, null);

        @Nullable private final DockLayoutKind mLayout;
        @NonNull private final Reason mReason;
        private final int mRow;
        private final int mPage;
        private final int mItem;
        @Nullable private final String mName;
        private final int mOtherRow;

        Problem(@Nullable DockLayoutKind layout, @NonNull Reason reason, int row, int page, int item,
                @Nullable String name) {
            this(layout, reason, row, page, item, name, NONE);
        }

        Problem(@Nullable DockLayoutKind layout, @NonNull Reason reason, int row, int page, int item,
                @Nullable String name, int otherRow) {
            mOtherRow = otherRow;
            mLayout = layout;
            mReason = reason;
            mRow = row;
            mPage = page;
            mItem = item;
            mName = name;
        }

        /** The answer for a layout with nothing wrong. */
        @NonNull
        public static Problem none() {
            return OK;
        }

        public boolean isProblem() {
            return mReason != Reason.NONE;
        }

        @NonNull
        public Reason reason() {
            return mReason;
        }

        /** The layout, when the check was of {@link DockLayouts}; otherwise null. */
        @Nullable
        public DockLayoutKind layout() {
            return mLayout;
        }

        /** The row's index in {@link DockLayout#rows()}, or -1. */
        public int row() {
            return mRow;
        }

        /** The page, 0-based, or -1. */
        public int page() {
            return mPage;
        }

        /** The item's index on its page, or -1. */
        public int item() {
            return mItem;
        }

        /** The button name concerned, or for {@link Reason#BLOCK_TWICE} the block's id; else null. */
        @Nullable
        public String name() {
            return mName;
        }

        /** For {@link Reason#BLOCK_TWICE}, the row index the block first shows in (may be {@link #row()}); else -1. */
        public int otherRow() {
            return mOtherRow;
        }

        /** What is wrong in plain words, with no place. */
        @NonNull
        public String message() {
            switch (mReason) {
                case CELLS_OUT_OF_RANGE:
                    return "The cells across must be from " + DockLayout.MIN_CELLS + " to " + DockLayout.MAX_CELLS + ".";
                case ROW_HEIGHT_OUT_OF_RANGE:
                    return "The row height must be from " + DockLayout.MIN_ROW_HEIGHT_DP + " to "
                        + DockLayout.MAX_ROW_HEIGHT_DP + " dp.";
                case TOO_MANY_ROWS_KEYBOARD_DOWN:
                    return "At most " + MAX_ROWS_KEYBOARD_DOWN + " rows can show with the keyboard down.";
                case TOO_MANY_ROWS_TYPING:
                    return "At most " + MAX_ROWS_TYPING + " rows can show while typing.";
                case BAD_WIDTH: {
                    DockBlock block = DockBlock.ofId(mName);
                    if (block == DockBlock.STATUS) {
                        return "The Status must be wide enough for the pieces it shows.";
                    }
                    if (block != null) {
                        return "The " + blockTitle(mName) + " must be at least " + block.minCells() + " cells wide.";
                    }
                    return "A button or block must be at least one cell wide.";
                }
                case ITEM_OUTSIDE_CELLS:
                    return "It does not fit inside the cells of the row.";
                case BAD_LINES:
                    return "A row is at least one line tall.";
                case ONE_LINE: {
                    DockBlock block = DockBlock.ofId(mName);
                    int most = block == null ? 1 : mostLines(block);
                    return most <= 1 ? "The " + blockTitle(mName) + " is one row tall."
                        : "The " + blockTitle(mName) + " is at most " + most + " rows tall.";
                }
                case ITEMS_OVERLAP:
                    return "Two things share a cell.";
                case BAD_GROUP:
                    return "A group is a rectangle of cells inside its row, apart from other groups, holding each thing whole.";
                case BAD_DIVIDER:
                    return "A divider goes on the line between two cells.";
                case BAD_ACT:
                    return "What it does cannot be stored: a key is one word, and typed text and a label are one line, and a named action is not a short name.";
                case AZ_NEEDS_APPS:
                    return "The A-Z strip needs the Pinned apps row to show whenever it does, on every page it stays on.";
                case BLOCK_TWICE: {
                    String rows = mOtherRow == mRow ? "twice in row " + (mRow + 1)
                        : "in row " + (mOtherRow + 1) + " and row " + (mRow + 1);
                    return "The " + blockTitle(mName) + " would show " + rows + " at once, and the Dock has"
                        + " one: keep it in one row, or show those rows at different times or on different pages.";
                }
                case AZ_NOT_ALONE:
                    return "The A-Z strip is a row of its own, on one page.";
                case BAD_TOP_ROW:
                    return "The top row is one line on one page.";
                case PINS_ON_TOP:
                    return "The pinned apps are too tall for the top row.";
                case BUTTON_TWICE:
                    return "That button already stands in the Dock.";
                case BAD_NAME:
                    return "A button's name uses lower case letters, digits, _ and - and is not a block's name.";
                case NAME_MISMATCH:
                    return "A button's name is not defined as that button.";
                case UNNAMED_BUTTON:
                    return "A button with typed text, a second key, a label or an action of its own needs a name.";
                default:
                    return "";
            }
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Problem)) return false;
            Problem that = (Problem) other;
            return mLayout == that.mLayout && mReason == that.mReason && mRow == that.mRow
                && mPage == that.mPage && mItem == that.mItem && Objects.equals(mName, that.mName)
                && mOtherRow == that.mOtherRow;
        }

        @Override
        public int hashCode() {
            return Objects.hash(mLayout, mReason, mRow, mPage, mItem, mName, mOtherRow);
        }

        @Override
        public String toString() {
            return "Problem{" + (mLayout == null ? "" : mLayout + " ") + mReason + " row " + mRow
                + " page " + mPage + " item " + mItem + (mName == null ? "" : " name " + mName) + "}";
        }
    }

    private DockLimits() {}

    /**
     * The first problem of one layout, or {@link Problem#none()}. Covers what the layout holds
     * alone: not the named buttons, which {@link #check(DockLayouts)} also checks.
     */
    @NonNull
    public static Problem check(@NonNull DockLayout layout) {
        List<Problem> problems = all(layout);
        return problems.isEmpty() ? Problem.none() : problems.get(0);
    }

    /** The first problem of the layouts and their named buttons, or {@link Problem#none()}. */
    @NonNull
    public static Problem check(@NonNull DockLayouts layouts) {
        List<Problem> problems = all(layouts);
        return problems.isEmpty() ? Problem.none() : problems.get(0);
    }

    /** Every problem of one layout, in layout, row, page, item order. */
    @NonNull
    public static List<Problem> all(@NonNull DockLayout layout) {
        List<Problem> out = new ArrayList<>();
        collect(layout, null, out);
        return out;
    }

    /** Every problem of the layouts that have an arrangement of their own, then of the named buttons. */
    @NonNull
    public static List<Problem> all(@NonNull DockLayouts layouts) {
        List<Problem> out = new ArrayList<>();
        Map<String, DockButton> defined = layouts.buttons();
        for (DockLayoutKind kind : DockLayoutKind.values()) {
            if (kind == DockLayoutKind.LINUX_APPS && layouts.isLinked()) continue;
            DockLayout layout = layouts.of(kind);
            collect(layout, kind, out);
            checkNames(layout, kind, defined, out);
        }
        for (Map.Entry<String, DockButton> entry : defined.entrySet()) {
            DockButton button = entry.getValue();
            String name = entry.getKey();
            if (!DockButton.isValidName(name)) {
                out.add(new Problem(null, Reason.BAD_NAME, NONE, NONE, NONE, name));
            } else if (!name.equals(button.name())) {
                out.add(new Problem(null, Reason.NAME_MISMATCH, NONE, NONE, NONE, name));
            }
            if (!isValid(button)) out.add(new Problem(null, Reason.BAD_ACT, NONE, NONE, NONE, name));
        }
        return out;
    }

    private static void checkNames(@NonNull DockLayout layout, @NonNull DockLayoutKind kind,
                                   @NonNull Map<String, DockButton> defined, @NonNull List<Problem> out) {
        Set<String> names = defined.keySet();
        for (int r = 0; r < layout.rows().size(); r++) {
            List<List<DockItem>> pages = layout.rows().get(r).pages();
            for (int p = 0; p < pages.size(); p++) {
                List<DockItem> items = pages.get(p);
                for (int i = 0; i < items.size(); i++) {
                    DockButton button = items.get(i).button();
                    if (button == null) continue;
                    String name = button.name();
                    if (name != null) {
                        if (!button.equals(defined.get(name))) {
                            out.add(new Problem(kind, Reason.NAME_MISMATCH, r, p, i, name));
                        }
                    } else if (isValid(button) && DockLayoutText.bareToken(button, names) == null) {
                        out.add(new Problem(kind, Reason.UNNAMED_BUTTON, r, p, i, null));
                    }
                }
            }
        }
    }

    private static boolean isValid(@NonNull DockButton button) {
        if (!button.tap().isValid() || (button.up() != null && !button.up().isValid())) return false;
        String label = button.label();
        if (label != null && (label.indexOf('\n') >= 0 || label.indexOf('\r') >= 0)) return false;
        // A named button's definition says "action <id>", where a short name would read back as its target.
        if (button.name() != null
            && (DockLayoutText.collidesWithShortName(button.tap())
                || (button.up() != null && DockLayoutText.collidesWithShortName(button.up())))) {
            return false;
        }
        return true;
    }

    private static void collect(@NonNull DockLayout layout, @Nullable DockLayoutKind kind,
                                @NonNull List<Problem> out) {
        if (layout.cells() < DockLayout.MIN_CELLS || layout.cells() > DockLayout.MAX_CELLS) {
            out.add(new Problem(kind, Reason.CELLS_OUT_OF_RANGE, NONE, NONE, NONE, null));
        }
        if (layout.rowHeightDp() < DockLayout.MIN_ROW_HEIGHT_DP
            || layout.rowHeightDp() > DockLayout.MAX_ROW_HEIGHT_DP) {
            out.add(new Problem(kind, Reason.ROW_HEIGHT_OUT_OF_RANGE, NONE, NONE, NONE, null));
        }
        int down = 0;
        int typing = 0;
        int tops = 0;
        boolean downReported = false;
        boolean typingReported = false;
        for (int r = 0; r < layout.rows().size(); r++) {
            DockRow row = layout.rows().get(r);
            if (row.holds(DockBlock.AZ) && !row.isAzStrip()) {
                out.add(new Problem(kind, Reason.AZ_NOT_ALONE, r, NONE, NONE, null));
            }
            if (row.lines() < 1) out.add(new Problem(kind, Reason.BAD_LINES, r, NONE, NONE, null));
            if (row.isTop()) {
                if (row.holds(DockBlock.PINNED_APPS)) {
                    out.add(new Problem(kind, Reason.PINS_ON_TOP, r, NONE, NONE, null));
                } else if (tops++ > 0 || !StatusItems.fitsTop(row)) {
                    out.add(new Problem(kind, Reason.BAD_TOP_ROW, r, NONE, NONE, null));
                }
            }
            if (!row.isAzStrip()) {
                if (row.shows(false)) down += Math.max(1, row.lines());
                if (row.shows(true)) typing += Math.max(1, row.lines());
                if (down > MAX_ROWS_KEYBOARD_DOWN && !downReported) {
                    downReported = true;
                    out.add(new Problem(kind, Reason.TOO_MANY_ROWS_KEYBOARD_DOWN, r, NONE, NONE, null));
                }
                if (typing > MAX_ROWS_TYPING && !typingReported) {
                    typingReported = true;
                    out.add(new Problem(kind, Reason.TOO_MANY_ROWS_TYPING, r, NONE, NONE, null));
                }
            }
            if (row.isAzStrip() && !azHasApps(layout, row)) {
                out.add(new Problem(kind, Reason.AZ_NEEDS_APPS, r, NONE, NONE, null));
            }
            for (int p = 0; p < row.pages().size(); p++) {
                collectPage(layout.cells(), row.lines(), row.pages().get(p), kind, r, p, out);
                collectTrim(layout.cells(), row, p, kind, r, out);
            }
        }
        collectBlocksTwice(layout, kind, out);
        collectButtonsTwice(layout, kind, out);
    }

    /**
     * A button on the top row that also stands in a row of the Dock: an item stands once across
     * the two (the Dock's own rows may still repeat a key, one for each keyboard state).
     */
    private static void collectButtonsTwice(@NonNull DockLayout layout, @Nullable DockLayoutKind kind,
                                            @NonNull List<Problem> out) {
        int top = StatusItems.topIndex(layout);
        if (top < 0) return;
        List<DockItem> onTop = layout.rows().get(top).itemsOf(0);
        if (onTop.isEmpty()) return;
        for (int r = 0; r < layout.rows().size(); r++) {
            if (r == top) continue;
            for (List<DockItem> page : layout.rows().get(r).pages()) {
                for (DockItem item : page) {
                    DockButton button = item.button();
                    if (button == null) continue;
                    for (DockItem there : onTop) {
                        if (button.equals(there.button())) {
                            out.add(new Problem(kind, Reason.BUTTON_TWICE, top, NONE, NONE, button.name()));
                            return;
                        }
                    }
                }
            }
        }
    }

    /**
     * A block on screen twice at once: among the rows that show in one keyboard state, on one page
     * of the Dock (a row that stays gives its page 1 on every page), each block once. Reported once
     * per block, at the later row.
     */
    private static void collectBlocksTwice(@NonNull DockLayout layout, @Nullable DockLayoutKind kind,
                                           @NonNull List<Problem> out) {
        Set<DockBlock> reported = EnumSet.noneOf(DockBlock.class);
        Map<DockBlock, Integer> first = new EnumMap<>(DockBlock.class);
        for (int s = 0; s < 2; s++) {
            boolean typing = s == 1;
            int pages = 1;
            for (DockRow row : layout.rows()) if (row.shows(typing)) pages = Math.max(pages, row.pageCount());
            for (int page = 0; page < pages; page++) {
                first.clear();
                for (int r = 0; r < layout.rows().size(); r++) {
                    DockRow row = layout.rows().get(r);
                    // The top row stands in every keyboard state, beside whichever rows show.
                    if (!row.shows(typing) && !row.isTop()) continue;
                    for (DockItem item : row.itemsOf(page)) {
                        DockBlock block = item.block();
                        if (block == null) continue;
                        // Status stands for each piece it shows: a separate one beside it is twice.
                        for (DockBlock each : StatusPieces.standsFor(item)) {
                            Integer earlier = first.get(each);
                            if (earlier == null) {
                                first.put(each, r);
                            } else if (reported.add(each)) {
                                out.add(new Problem(kind, Reason.BLOCK_TWICE, r, NONE, NONE, each.id(), earlier));
                            }
                        }
                    }
                }
            }
        }
    }

    /** A block as the Dock editor names it, in a sentence. */
    @NonNull
    private static String blockTitle(@Nullable String id) {
        DockBlock block = DockBlock.ofId(id);
        if (block == null) return "block";
        switch (block) {
            case PINNED_APPS: return "Pinned apps";
            case AZ: return "A-Z strip";
            case PLACE: return "place chip";
            case MARKS: return "marks";
            case READINGS: return "readings";
            case STATUS: return "Status";
            case CPU: return "CPU";
            case MEMORY: return "memory";
            case GPU: return "GPU";
            case BATTERY: return "battery";
            case WEATHER: return "weather";
            case NOTIFICATIONS: return "notifications";
            case TEXT_SIZE: return "text size";
            case CLOCK: return "clock";
            case MEDIA: return "Now playing";
            default: return "block";
        }
    }

    /**
     * Whether, in each keyboard state the strip shows in, every page the strip shows on has a
     * showing row holding the Pinned apps block.
     */
    private static boolean azHasApps(@NonNull DockLayout layout, @NonNull DockRow strip) {
        for (int s = 0; s < 2; s++) {
            boolean typing = s == 1;
            if (!strip.shows(typing)) continue;
            int pages = 1;
            if (strip.everyPage()) {
                for (DockRow row : layout.rows()) if (row.shows(typing)) pages = Math.max(pages, row.pageCount());
            }
            for (int page = 0; page < pages; page++) {
                boolean found = false;
                for (DockRow row : layout.rows()) {
                    if (!row.shows(typing)) continue;
                    for (DockItem item : row.itemsOf(page)) {
                        if (item.block() == DockBlock.PINNED_APPS) found = true;
                    }
                }
                if (!found) return false;
            }
        }
        return true;
    }

    /**
     * One page: items are sorted by line, then first cell ({@link DockRow}), so neighbours in a
     * line are list neighbours.
     */
    private static void collectPage(int cells, int lines, @NonNull List<DockItem> items,
                                    @Nullable DockLayoutKind kind, int row, int page, @NonNull List<Problem> out) {
        int previousEnd = Integer.MIN_VALUE;
        int line = Integer.MIN_VALUE;
        for (int i = 0; i < items.size(); i++) {
            DockItem item = items.get(i);
            if (item.line() != line) {
                line = item.line();
                previousEnd = Integer.MIN_VALUE;
            }
            DockBlock narrow = item.block();
            if (item.width() < 1 || item.height() < 1) {
                out.add(new Problem(kind, Reason.BAD_WIDTH, row, page, i, null));
            } else if (narrow != null && item.width() < StatusPieces.minCells(item)) {
                out.add(new Problem(kind, Reason.BAD_WIDTH, row, page, i, narrow.id()));
            } else if (item.first() < 0 || item.end() > cells || item.line() < 0 || item.lineEnd() > lines) {
                out.add(new Problem(kind, Reason.ITEM_OUTSIDE_CELLS, row, page, i, null));
            } else if (narrow != null && item.height() > mostLines(narrow)) {
                out.add(new Problem(kind, Reason.ONE_LINE, row, page, i, narrow.id()));
            }
            DockButton button = item.button();
            if (button != null) {
                if (!isValid(button)) out.add(new Problem(kind, Reason.BAD_ACT, row, page, i, button.name()));
                if (button.name() != null && !DockButton.isValidName(button.name())) {
                    out.add(new Problem(kind, Reason.BAD_NAME, row, page, i, button.name()));
                }
            }
            if (overlapsEarlier(items, i)) out.add(new Problem(kind, Reason.ITEMS_OVERLAP, row, page, i, null));
            previousEnd = Math.max(previousEnd, item.end());
        }
    }

    /** One page's groups and dividers ({@link DockTrim}). */
    private static void collectTrim(int cells, @NonNull DockRow row, int page, @Nullable DockLayoutKind kind, int r,
                                    @NonNull List<Problem> out) {
        DockTrim trim = row.trim(page);
        if (trim.isEmpty()) return;
        boolean none = row.isAzStrip();
        List<DockItem> items = row.pages().get(page);
        List<DockGroup> groups = trim.groups();
        for (int g = 0; g < groups.size(); g++) {
            DockGroup group = groups.get(g);
            boolean bad = none || group.lines() < 1 || group.width() < 1 || group.line() < 0 || group.first() < 0
                || group.bottom() > row.lines() || group.end() > cells;
            for (int o = 0; !bad && o < g; o++) bad = groups.get(o).overlaps(group);
            for (int i = 0; !bad && i < items.size(); i++) bad = group.touches(items.get(i)) && !group.holds(items.get(i));
            if (bad) out.add(new Problem(kind, Reason.BAD_GROUP, r, page, NONE, null));
        }
        for (DockDivider divider : trim.dividers()) {
            boolean bad = none || divider.line() < 0 || divider.line() >= row.lines() || divider.cell() < 1
                || divider.cell() >= cells;
            if (!bad) {
                DockItem left = DockCells.at(items, divider.line(), divider.cell() - 1);
                bad = left != null && left == DockCells.at(items, divider.line(), divider.cell());
            }
            if (bad) out.add(new Problem(kind, Reason.BAD_DIVIDER, r, page, NONE, null));
        }
    }

    /** Whether item {@code i} shares a cell with an item before it on the page: a tall one above reaches down. */
    private static boolean overlapsEarlier(@NonNull List<DockItem> items, int i) {
        DockItem item = items.get(i);
        for (int k = 0; k < i; k++) if (items.get(k).overlaps(item)) return true;
        return false;
    }

    /** The most lines a sized item stands: its forms are drawn for one, two and three. */
    public static final int SIZED_ITEM_LINES = 3;

    /**
     * The most lines an item may stand tall: a button ({@code block} null), the Pinned apps and the
     * place chip as many as the rows that can show with the keyboard down, a {@link #sized} item
     * {@link #SIZED_ITEM_LINES}, any other block one.
     */
    public static int mostLines(@Nullable DockBlock block) {
        if (block == null || block == DockBlock.PINNED_APPS || block == DockBlock.PLACE) return MAX_ROWS_KEYBOARD_DOWN;
        return sized(block) ? SIZED_ITEM_LINES : 1;
    }

    /** Whether {@code block} may be more than one line tall. */
    public static boolean mayBeTall(@NonNull DockBlock block) {
        return mostLines(block) > 1;
    }

    /**
     * Whether {@code block} is a sized item (spec dock-items-by-size-2026-12-09): it takes one to
     * {@link #SIZED_ITEM_LINES} lines and shows the richest form its cells hold.
     */
    public static boolean sized(@NonNull DockBlock block) {
        switch (block) {
            case CLOCK:
            case WEATHER:
            case MEDIA:
            case NOTIFICATIONS:
            case CPU:
            case MEMORY:
            case GPU:
            case BATTERY:
                return true;
            default:
                return false;
        }
    }
}
