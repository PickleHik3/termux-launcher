package com.termux.app.controlbar.dock.edit;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.StatusPieces;
import com.termux.app.controlbar.dock.DockButtonNaming;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockCells;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockLimits;
import com.termux.app.controlbar.dock.DockRow;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Every change a user can make to a Dock layout, as a pure operation on {@link DockLayouts}. Each
 * takes the current layouts, the {@link DockLayoutKind} being edited and its arguments, and
 * returns a {@link Result}: the new layouts, or a refusal in plain words. An operation never
 * returns layouts {@link DockLimits} refuses, a spot or row that does not exist is a refusal, and
 * nothing here throws for bad input or touches the store.
 *
 * <p>An item is addressed by a {@link Spot}: its row, its page (both 0-based) and a cell it
 * covers (normally its first). A pill whose items stop touching, or stop being one height, after a
 * change is dissolved rather than refused, so a move never fails for the pill's sake.
 *
 * <p>Every change ends in one step ({@link #settledParts}): a band is cut between two of its lines
 * where the change took the last item crossing them, however it went (removed, moved out, shrunk,
 * its page removed, replaced), and the spot the change answers is the same place in the settled
 * rows. Lines nothing crossed before the change (a band read back as stored) are left as they are,
 * so a change that takes no crossing away moves no row, and steps built from several changes keep
 * their places.
 */
public final class DockEdit {

    /** A button's width when it is added: one cell until the user stretches it. */
    public static final int DEFAULT_BUTTON_WIDTH = 1;
    /** The widest a button replacing a block comes out: a block's least width is two or three cells, never a stretched button. */
    static final int REPLACING_BUTTON_MAX_WIDTH = 2;

    static final String LINKED = "Linux apps follows Terminal. Unlink it first to change it on its own.";
    private static final String NO_LAYOUT = "There is nothing to change.";
    private static final String NO_ROW = "That row is not there.";
    private static final String NO_PAGE = "That page is not there.";
    private static final String NO_ITEM = "There is nothing in that place.";
    /** The refusal when an edit would leave a block on a later page, where its row stops turning and hides it. */
    public static final String BLOCK_FIRST_PAGE = "Blocks go on the first page.";
    private static final String NO_ROOM = "There is no room for it in that row: make a cell free or use another page.";
    private static final String NO_ROOM_THERE = "There is no room there: drop it on free cells, or on something as wide to swap places.";
    private static final String NO_ROOM_WIDTH = "There is no room to make it that wide.";
    /** {@link #move}'s line for "where it was": its own line in its row, the first line in another. */
    public static final int KEEP_LINE = -1;
    /** A tall item dropped where its lines run past the row's last line. */
    public static final String TOO_TALL_THERE = "It is too tall to stand there: drop it higher, or make it shorter first.";
    private static final String NO_ROOM_HEIGHT = "There is no room to make it that tall.";
    private static final String ONE_ROW_LEAST = "It must be at least one row tall.";
    /** Stretching down past the last row. */
    public static final String NO_ROW_UNDER = "There is no row under it: add a row first.";
    /** Stretching down into a row that shows or turns differently. */
    public static final String ROWS_SHOW_APART = "It can reach only into a row that shows and turns like its own.";

    private static final Comparator<DockItem> BY_FIRST_CELL = new Comparator<DockItem>() {
        @Override
        public int compare(DockItem a, DockItem b) {
            int byLine = Integer.compare(a.line(), b.line());
            return byLine != 0 ? byLine : Integer.compare(a.first(), b.first());
        }
    };

    private DockEdit() {}

    // ----------------------------------------------------------------------------------------
    // Values
    // ----------------------------------------------------------------------------------------

    /** Where an item sits: row, page, a cell it covers and the line of its row that cell is on. */
    public static final class Spot {
        public final int row;
        public final int page;
        public final int first;
        /** The line inside the row (a band of lines), 0-based; 0 for a one-line row. */
        public final int line;

        public Spot(int row, int page, int first) {
            this(row, page, first, 0);
        }

        public Spot(int row, int page, int first, int line) {
            this.row = row;
            this.page = page;
            this.first = first;
            this.line = line;
        }

        @NonNull
        public static Spot of(int row, int page, int first) {
            return new Spot(row, page, first, 0);
        }

        @NonNull
        public static Spot of(int row, int page, int first, int line) {
            return new Spot(row, page, first, line);
        }

        /** Where {@code item} stands on {@code page} of {@code row}: its first cell and its first line. */
        @NonNull
        public static Spot at(int row, int page, @NonNull DockItem item) {
            return new Spot(row, page, item.first(), item.line());
        }

        /** This spot in row {@code row}, on the same page, cell and line. */
        @NonNull
        public Spot withRow(int row) {
            return new Spot(row, page, first, line);
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Spot)) return false;
            Spot that = (Spot) other;
            return row == that.row && page == that.page && first == that.first && line == that.line;
        }

        @Override
        public int hashCode() {
            return Objects.hash(row, page, first, line);
        }

        @Override
        public String toString() {
            return "Spot{row " + row + " page " + page + " cell " + first + (line == 0 ? "" : " line " + line) + "}";
        }
    }

    /** The new layouts, or a refusal. */
    public static final class Result {
        @Nullable private final DockLayouts mLayouts;
        @Nullable private final String mMessage;
        @Nullable private final Spot mSpot;

        private Result(@Nullable DockLayouts layouts, @Nullable String message, @Nullable Spot spot) {
            mLayouts = layouts;
            mMessage = message;
            mSpot = spot;
        }

        @NonNull
        static Result ok(@NonNull DockLayouts layouts, @Nullable Spot spot) {
            return new Result(layouts, null, spot);
        }

        @NonNull
        public static Result refused(@NonNull String message) {
            return new Result(null, message, null);
        }

        public boolean isOk() {
            return mLayouts != null;
        }

        /** The new layouts; null when refused. */
        @Nullable
        public DockLayouts layouts() {
            return mLayouts;
        }

        /** The plain-words refusal; null when it worked. */
        @Nullable
        public String message() {
            return mMessage;
        }

        /** Where the added, moved or resized item now is, for the screen to select; else null. */
        @Nullable
        public Spot spot() {
            return mSpot;
        }
    }

    // ----------------------------------------------------------------------------------------
    // Items
    // ----------------------------------------------------------------------------------------

    /**
     * Whole layouts as one step, for what a bulk change built (the extra-keys import): checked by
     * {@link DockLimits} like every other step; null layouts are refused.
     */
    @NonNull
    public static Result whole(@Nullable DockLayouts next) {
        if (next == null) return Result.refused(NO_LAYOUT);
        return check(next, null);
    }

    /** Adds {@code button} (named when it needs a name) into the first run of free cells in the row and page. */
    @NonNull
    public static Result add(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, int row, int page,
                             @Nullable DockButton button) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        if (button == null) return Result.refused(NO_LAYOUT);
        DockButtonNaming.Named named = DockButtonNaming.named(layouts, button);
        return addItem(named.layouts, kind, row, page, DEFAULT_BUTTON_WIDTH, DockItem.button(named.button, 0));
    }

    /** Adds {@code block} at its smallest width into the first run of free cells in the row and page. */
    @NonNull
    public static Result add(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, int row, int page,
                             @Nullable DockBlock block) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        if (block == null) return Result.refused(NO_LAYOUT);
        return addItem(layouts, kind, row, page, block.addCells(), DockItem.block(block, 0, block.addCells()));
    }

    @NonNull
    private static Result addItem(@NonNull DockLayouts layouts, @NonNull DockLayoutKind kind, int row, int page,
                                  int width, @NonNull DockItem template) {
        DockLayout layout = layouts.of(kind);
        List<DockItem> items = pageOf(layout, row, page);
        if (items == null) return Result.refused(row(layout, row) == null ? NO_ROW : NO_PAGE);
        // The first-page rule is named before "no room": a full later page would hide the real reason.
        if (template.isBlock() && page > 0) return Result.refused(BLOCK_FIRST_PAGE);
        // The first line of the band with room, top to bottom.
        int lines = layout.rows().get(row).lines();
        for (int line = 0; line < Math.max(1, lines); line++) {
            int first = DockCells.firstFreeRun(items, layout.cells(), width, line, null);
            if (first < 0) continue;
            List<DockItem> next = new ArrayList<>(items);
            next.add(template.withFirst(first).withWidth(width).withLine(line));
            return finish(layouts, kind, setPage(layout, row, page, next), Spot.of(row, page, first, line));
        }
        return Result.refused(NO_ROOM);
    }

    /**
     * Adds {@code button} (named when it needs a name) at {@code at}: its cell and line, one cell
     * wide; refused when the cell is taken. The tap on an empty cell in edit mode.
     */
    @NonNull
    public static Result addAt(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, @Nullable Spot at,
                               @Nullable DockButton button) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        if (button == null || at == null) return Result.refused(NO_LAYOUT);
        DockButtonNaming.Named named = DockButtonNaming.named(layouts, button);
        return addItemAt(named.layouts, kind, at, DEFAULT_BUTTON_WIDTH, DockItem.button(named.button, 0));
    }

    /** Adds {@code block} at {@code at}, at its smallest width; refused when those cells are not free. */
    @NonNull
    public static Result addAt(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, @Nullable Spot at,
                               @Nullable DockBlock block) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        if (block == null || at == null) return Result.refused(NO_LAYOUT);
        return addItemAt(layouts, kind, at, block.addCells(), DockItem.block(block, 0, block.addCells()));
    }

    /** {@link #addAt} for an item {@code width} cells wide: at the spot's cell, or ending at the row's last cell when it would pass it. */
    @NonNull
    public static Result addItemAt(@NonNull DockLayouts layouts, @NonNull DockLayoutKind kind, @NonNull Spot at,
                                   int width, @NonNull DockItem template) {
        DockLayout layout = layouts.of(kind);
        List<DockItem> items = pageOf(layout, at.row, at.page);
        if (items == null) return Result.refused(row(layout, at.row) == null ? NO_ROW : NO_PAGE);
        if (template.isBlock() && at.page > 0) return Result.refused(BLOCK_FIRST_PAGE);
        if (at.line < 0 || at.line >= layout.rows().get(at.row).lines()) return Result.refused(NO_ROOM_THERE);
        int first = Math.max(0, Math.min(at.first, layout.cells() - width));
        DockItem placed = template.withFirst(first).withWidth(width).withLine(at.line);
        if (placed.end() > layout.cells() || !placed.covers(at.line, at.first)) return Result.refused(NO_ROOM_THERE);
        if (!DockCells.fits(items, placed, null)) return Result.refused(NO_ROOM_THERE);
        List<DockItem> next = new ArrayList<>(items);
        next.add(placed);
        return finish(layouts, kind, setPage(layout, at.row, at.page, next), Spot.of(at.row, at.page, first, at.line));
    }

    /**
     * Removes the item. An emptied page stays, so the later pages keep their place, and so does an
     * emptied row; {@link #removePage} removes a page.
     */
    @NonNull
    public static Result remove(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, @Nullable Spot spot) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        int at = indexOf(layout, spot);
        if (at < 0) return Result.refused(NO_ITEM);
        List<DockItem> next = new ArrayList<>(pageOf(layout, spot.row, spot.page));
        next.remove(at);
        return finish(layouts, kind, setPage(layout, spot.row, spot.page, next), null);
    }

    /**
     * Removes every item at {@code spots} as one change: each is found in the layout as it stands
     * before any goes, and the bands settle once all are gone, so a split never moves one still to
     * come. Refused, removing nothing, when a spot names no item.
     */
    @NonNull
    public static Result removeAll(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind,
                                   @Nullable List<Spot> spots) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        if (spots == null || spots.isEmpty()) return Result.refused(NO_ITEM);
        DockLayout layout = layouts.of(kind);
        // Row -> page -> the items that go, all resolved against the layout before the change.
        java.util.TreeMap<Integer, java.util.Map<Integer, Set<DockItem>>> going = new java.util.TreeMap<>();
        for (Spot spot : spots) {
            int at = indexOf(layout, spot);
            if (at < 0) return Result.refused(NO_ITEM);
            DockItem item = pageOf(layout, spot.row, spot.page).get(at);
            java.util.Map<Integer, Set<DockItem>> pages = going.get(spot.row);
            if (pages == null) going.put(spot.row, pages = new java.util.HashMap<>());
            Set<DockItem> items = pages.get(spot.page);
            if (items == null) pages.put(spot.page, items = new HashSet<>());
            items.add(item);
        }
        DockLayout next = layout;
        for (java.util.Map.Entry<Integer, java.util.Map<Integer, Set<DockItem>>> row : going.entrySet()) {
            for (java.util.Map.Entry<Integer, Set<DockItem>> page : row.getValue().entrySet()) {
                List<DockItem> kept = new ArrayList<>(pageOf(next, row.getKey(), page.getKey()));
                kept.removeAll(page.getValue());
                next = setPage(next, row.getKey(), page.getKey(), kept);
            }
        }
        return finish(layouts, kind, next, null);
    }

    /**
     * Makes the item at {@code spot} {@code height} lines tall (spec "Rows × columns and tall
     * items"). Reaching past its row's last line joins the rows under it into one band, only rows
     * that show and turn as its own; shrinking splits the band wherever no item crosses any more.
     * Only buttons and the Pinned apps grow.
     */
    @NonNull
    public static Result setHeight(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, @Nullable Spot spot,
                                   int height) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        int at = indexOf(layout, spot);
        if (at < 0) return Result.refused(NO_ITEM);
        DockItem item = pageOf(layout, spot.row, spot.page).get(at);
        if (height < 1) return Result.refused(ONE_ROW_LEAST);
        if (height > 1 && item.isBlock() && !DockLimits.mayBeTall(item.block())) {
            return Result.refused("The " + blockName(item.block()) + " is one row tall.");
        }
        List<DockRow> rows = new ArrayList<>(layout.rows());
        DockRow band = rows.get(spot.row);
        while (band.lines() < item.line() + height) {
            int below = spot.row + 1;
            if (below >= rows.size() || rows.get(below).isAzStrip()) return Result.refused(NO_ROW_UNDER);
            // An empty row turns nothing, so only its Show must match; it takes the band's marks.
            DockRow under = rows.get(below);
            if (!band.joinsWith(under) && !(under.isEmpty() && under.show() == band.show())) {
                return Result.refused(ROWS_SHOW_APART);
            }
            band = band.joinedWith(rows.remove(below));
        }
        List<DockItem> items = new ArrayList<>(band.pages().get(spot.page));
        int index = items.indexOf(item);
        DockItem taller = item.withHeight(height);
        for (int i = 0; i < items.size(); i++) {
            if (i != index && items.get(i).overlaps(taller)) return Result.refused(NO_ROOM_HEIGHT);
        }
        items.set(index, taller);
        rows.set(spot.row, band.withPage(spot.page, healPills(items)));
        return finish(layouts, kind, layout.withRows(rows), Spot.at(spot.row, spot.page, item));
    }

    /**
     * {@code next}, the layout a change made of {@code before}, with each band cut between two lines
     * an item crossed in {@code before} and none crosses now: the step every change ends with, so a
     * band holds together only while something spans it. Bands are matched by index, which a change
     * of items keeps; a change of rows (added, removed, joined by a growing item) takes no crossing
     * away and settles nothing: no path both removes a crossing and changes the row count (the
     * row-count paths, addRow, removeRow and a join by growing, leave every other band's items alone).
     * Null when nothing splits.
     */
    @Nullable
    static List<List<DockRow>> settledParts(@NonNull DockLayout before, @NonNull DockLayout next) {
        if (before.rows().size() != next.rows().size()) return null;
        List<List<DockRow>> parts = new ArrayList<>(next.rows().size());
        boolean split = false;
        for (int r = 0; r < next.rows().size(); r++) {
            DockRow was = before.rows().get(r);
            DockRow now = next.rows().get(r);
            List<DockRow> cut = was.lines() != now.lines() ? Collections.singletonList(now)
                : now.splitAt(line -> was.crosses(line) && !now.crosses(line));
            split |= cut.size() > 1;
            parts.add(cut);
        }
        return split ? parts : null;
    }

    /** Where {@code spot}, a place in the unsettled rows, stands among {@code parts}: the same cell of the grid. */
    @NonNull
    private static Spot settledSpot(@NonNull List<List<DockRow>> parts, @NonNull Spot spot) {
        if (spot.row < 0 || spot.row >= parts.size()) return spot;
        int row = 0;
        for (int r = 0; r < spot.row; r++) row += parts.get(r).size();
        int line = spot.line;
        List<DockRow> cut = parts.get(spot.row);
        for (int p = 0; p < cut.size() - 1 && line >= cut.get(p).lines(); p++) {
            line -= cut.get(p).lines();
            row++;
        }
        return Spot.of(row, spot.page, spot.first, line);
    }

    /**
     * Moves the item to {@code toFirst} of another place: onto free cells (its own cells count as
     * free), or onto an item of the same width, which swaps places with it. A pill is kept only
     * for a move inside one page, and only while its items still touch.
     */
    @NonNull
    public static Result move(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, @Nullable Spot spot,
                              int toRow, int toPage, int toFirst) {
        return move(layouts, kind, spot, toRow, toPage, toFirst, KEEP_LINE);
    }

    /**
     * Moves the item as above onto line {@code toLine} of row {@code toRow}: a tall item keeps its
     * height and must fit its lines there, else the move is refused ({@link #TOO_TALL_THERE}).
     * {@link #KEEP_LINE} keeps its line in its own row and takes the first line in another.
     */
    @NonNull
    public static Result move(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, @Nullable Spot spot,
                              int toRow, int toPage, int toFirst, int toLine) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        int at = indexOf(layout, spot);
        if (at < 0) return Result.refused(NO_ITEM);
        List<DockItem> source = new ArrayList<>(pageOf(layout, spot.row, spot.page));
        DockItem item = source.get(at);
        boolean samePage = spot.row == toRow && spot.page == toPage;
        List<DockItem> target;
        if (samePage) {
            target = source;
        } else {
            List<DockItem> there = pageOf(layout, toRow, toPage);
            if (there == null) return Result.refused(row(layout, toRow) == null ? NO_ROW : NO_PAGE);
            target = new ArrayList<>(there);
        }
        // A block carried from the first page to a later one is refused for that, before any room is weighed.
        if (item.isBlock() && spot.page == 0 && toPage > 0) return Result.refused(BLOCK_FIRST_PAGE);
        int width = item.width();
        if (toFirst < 0 || (long) toFirst + width > layout.cells()) return Result.refused(NO_ROOM_THERE);
        // It keeps its height and lands on the line asked for, all its lines inside the row.
        DockItem landed = landing(item, spot, toRow, toFirst, toLine);
        toLine = landed.line();
        if (landed.lineEnd() > layout.rows().get(toRow).lines()) return Result.refused(TOO_TALL_THERE);
        int hit = -1;
        int hits = 0;
        for (int i = 0; i < target.size(); i++) {
            if (samePage && i == at) continue;
            DockItem other = target.get(i);
            if (other.overlaps(landed)) {
                hit = i;
                hits++;
            }
        }
        DockLayout next;
        if (hits == 0) {
            DockItem moved = landed.withPill(samePage ? item.pill() : DockItem.NO_PILL);
            if (samePage) {
                source.set(at, moved);
            } else {
                source.remove(at);
                target.add(moved);
            }
            next = setPage(layout, spot.row, spot.page, source);
            if (!samePage) next = setPage(next, toRow, toPage, target);
        } else if (hits == 1 && target.get(hit).width() == width && target.get(hit).first() == toFirst
            && target.get(hit).line() == toLine && target.get(hit).height() == item.height()) {
            DockItem other = target.get(hit);
            int itemPill = samePage ? item.pill() : DockItem.NO_PILL;
            int otherPill = samePage ? other.pill() : DockItem.NO_PILL;
            source.set(at, other.withFirst(item.first()).withLine(item.line()).withPill(itemPill));
            target.set(hit, landed.withPill(otherPill));
            next = setPage(layout, spot.row, spot.page, source);
            if (!samePage) next = setPage(next, toRow, toPage, target);
        } else {
            return Result.refused(NO_ROOM_THERE);
        }
        return finish(layouts, kind, next, Spot.of(toRow, toPage, toFirst, toLine));
    }

    /**
     * The item at {@code spot} as {@link #move} would land it at {@code toFirst} on line
     * {@code toLine} of row {@code toRow} ({@link #KEEP_LINE} resolved): the cells and lines it
     * would take there, for a caller weighing the drop first. Null when nothing is at {@code spot}.
     */
    @Nullable
    public static DockItem landing(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, @Nullable Spot spot,
                                   int toRow, int toFirst, int toLine) {
        if (layouts == null || kind == null) return null;
        int at = indexOf(layouts.of(kind), spot);
        if (at < 0) return null;
        return landing(pageOf(layouts.of(kind), spot.row, spot.page).get(at), spot, toRow, toFirst, toLine);
    }

    @NonNull
    private static DockItem landing(@NonNull DockItem item, @NonNull Spot spot, int toRow, int toFirst, int toLine) {
        int line = toLine >= 0 ? toLine : spot.row == toRow ? item.line() : 0;
        return item.withFirst(toFirst).withLine(line);
    }

    /** Gives the item the cells {@code first} to {@code first + width - 1}: free cells inside the grid. */
    @NonNull
    public static Result resize(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, @Nullable Spot spot,
                                int first, int width) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        int at = indexOf(layout, spot);
        if (at < 0) return Result.refused(NO_ITEM);
        List<DockItem> items = new ArrayList<>(pageOf(layout, spot.row, spot.page));
        DockItem item = items.get(at);
        int least = item.isBlock() ? StatusPieces.minCells(item) : DEFAULT_BUTTON_WIDTH;
        if (width < least) {
            return Result.refused(item.isBlock()
                ? "The " + blockName(item.block()) + " must be at least " + least + " cells wide."
                : "A button must be at least one cell wide.");
        }
        if (first < 0 || (long) first + width > layout.cells()) {
            return Result.refused("It cannot be wider than the row: the row has " + layout.cells() + " cells.");
        }
        DockItem resized = item.withFirst(first).withWidth(width);
        for (int i = 0; i < items.size(); i++) {
            if (i == at) continue;
            if (items.get(i).overlaps(resized)) return Result.refused(NO_ROOM_WIDTH);
        }
        items.set(at, resized);
        return finish(layouts, kind, setPage(layout, spot.row, spot.page, items),
            Spot.of(spot.row, spot.page, first, item.line()));
    }

    /**
     * Puts the items under one pill. They must sit next to each other, touching, in one row and
     * page. Any pill they already belong to is joined whole.
     */
    @NonNull
    public static Result group(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind,
                               @Nullable List<Spot> spots) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        String together = "Pick things that sit next to each other in one row, with no gap between them.";
        if (spots == null || spots.size() < 2) return Result.refused("Pick at least two things to put under one pill.");
        DockLayout layout = layouts.of(kind);
        Spot head = spots.get(0);
        if (head == null) return Result.refused(NO_ITEM);
        List<DockItem> items = pageOf(layout, head.row, head.page);
        if (items == null) return Result.refused(NO_ITEM);
        Set<Integer> picked = new HashSet<>();
        for (Spot spot : spots) {
            if (spot == null || spot.row != head.row || spot.page != head.page) return Result.refused(together);
            int at = indexOf(layout, spot);
            if (at < 0) return Result.refused(NO_ITEM);
            picked.add(at);
        }
        if (picked.size() < 2) return Result.refused("Pick at least two things to put under one pill.");
        Set<Integer> pills = new HashSet<>();
        int newest = 0;
        for (DockItem item : items) newest = Math.max(newest, item.pill());
        for (int at : picked) if (items.get(at).pill() != DockItem.NO_PILL) pills.add(items.get(at).pill());
        List<DockItem> next = new ArrayList<>(items);
        List<Integer> members = new ArrayList<>();
        for (int i = 0; i < next.size(); i++) {
            if (picked.contains(i) || (next.get(i).pill() != DockItem.NO_PILL && pills.contains(next.get(i).pill()))) {
                members.add(i);
            }
        }
        for (int m = 1; m < members.size(); m++) {
            DockItem before = next.get(members.get(m - 1));
            DockItem after = next.get(members.get(m));
            if (members.get(m) != members.get(m - 1) + 1 || after.first() != before.end() || after.line() != before.line()) {
                return Result.refused(together);
            }
        }
        for (int i : members) next.set(i, next.get(i).withPill(newest + 1));
        return finish(layouts, kind, setPage(layout, head.row, head.page, next), Spot.at(head.row, head.page, items.get(members.get(0))));
    }

    /** Takes the item's whole pill apart. */
    @NonNull
    public static Result ungroup(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, @Nullable Spot spot) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        int at = indexOf(layout, spot);
        if (at < 0) return Result.refused(NO_ITEM);
        List<DockItem> items = new ArrayList<>(pageOf(layout, spot.row, spot.page));
        int pill = items.get(at).pill();
        if (pill == DockItem.NO_PILL) return Result.refused("That is not under a pill.");
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).pill() == pill) items.set(i, items.get(i).withPill(DockItem.NO_PILL));
        }
        return finish(layouts, kind, setPage(layout, spot.row, spot.page, items), spot);
    }

    /**
     * Replaces what the button at {@code spot} does. A button that needs a name gets one: the
     * definition that already does the same, or a new one. The other placed copies of the old
     * definition are not touched.
     */
    @NonNull
    public static Result setButton(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, @Nullable Spot spot,
                                   @Nullable DockButton button) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        if (button == null) return Result.refused(NO_LAYOUT);
        DockLayout layout = layouts.of(kind);
        int at = indexOf(layout, spot);
        if (at < 0) return Result.refused(NO_ITEM);
        List<DockItem> items = new ArrayList<>(pageOf(layout, spot.row, spot.page));
        DockItem old = items.get(at);
        if (old.isBlock()) return Result.refused("A block has no tap to change.");
        DockButtonNaming.Named named = DockButtonNaming.named(layouts, button);
        items.set(at, old.withButton(named.button));
        DockLayout next = setPage(named.layouts.of(kind), spot.row, spot.page, items);
        return finish(named.layouts, kind, next, spot);
    }

    /**
     * Puts {@code button} or {@code block} (exactly one) in the place of the item at {@code spot}
     * (the Add sheet's replace): a button over a button changes only what it does
     * ({@link #setButton}); anything else goes out and the new one stands at its first cell and line,
     * one line tall, as wide as the old one (a block at least its least width; a button at most {@link #REPLACING_BUTTON_MAX_WIDTH}), as one change. The
     * bands settle after, so the new item keeps its place on the grid even when the old one was its
     * band's last crossing.
     */
    @NonNull
    public static Result replace(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, @Nullable Spot spot,
                                 @Nullable DockButton button, @Nullable DockBlock block) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        if ((button == null) == (block == null)) return Result.refused(NO_LAYOUT);
        DockLayout layout = layouts.of(kind);
        int at = indexOf(layout, spot);
        if (at < 0) return Result.refused(NO_ITEM);
        List<DockItem> items = new ArrayList<>(pageOf(layout, spot.row, spot.page));
        DockItem old = items.get(at);
        if (button != null && !old.isBlock()) return setButton(layouts, kind, Spot.at(spot.row, spot.page, old), button);
        if (block != null && spot.page > 0) return Result.refused(BLOCK_FIRST_PAGE);
        DockLayouts base = layouts;
        DockItem template;
        if (button != null) {
            DockButtonNaming.Named named = DockButtonNaming.named(layouts, button);
            base = named.layouts;
            // Only a block gets here: its width carries over, up to what a button takes in a block's place.
            template = DockItem.button(named.button, 0, Math.min(old.width(), REPLACING_BUTTON_MAX_WIDTH),
                DockItem.NO_PILL);
        } else {
            int width = Math.max(block.minCells(), old.width());
            template = DockItem.block(block, 0, width);
        }
        int first = Math.max(0, Math.min(old.first(), layout.cells() - template.width()));
        DockItem placed = template.withFirst(first).withLine(old.line());
        items.remove(at);
        if (placed.end() > layout.cells() || !DockCells.fits(items, placed, null)) return Result.refused(NO_ROOM_THERE);
        items.add(placed);
        // The new item is under no pill; a pill the old one was in that is left with one member is dissolved.
        if (old.pill() != DockItem.NO_PILL) {
            int members = 0;
            for (DockItem each : items) if (each.pill() == old.pill()) members++;
            if (members < 2) {
                for (int i = 0; i < items.size(); i++) {
                    if (items.get(i).pill() == old.pill()) items.set(i, items.get(i).withPill(DockItem.NO_PILL));
                }
            }
        }
        return finish(base, kind, setPage(base.of(kind), spot.row, spot.page, items),
            Spot.of(spot.row, spot.page, first, old.line()));
    }

    // ----------------------------------------------------------------------------------------
    // Rows and pages
    // ----------------------------------------------------------------------------------------

    /**
     * Adds an empty row below {@code afterRow} ({@code -1} for the top). An empty row is stored and
     * read back like any other, so it can wait for its first item.
     */
    @NonNull
    public static Result addRow(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, int afterRow,
                                @Nullable DockRow.Show show) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        if (afterRow < -1 || afterRow >= layout.rows().size() || show == null) return Result.refused(NO_ROW);
        List<DockRow> rows = new ArrayList<>(layout.rows());
        rows.add(afterRow + 1, DockRow.of(show, false, Collections.<DockItem>emptyList()));
        return finish(layouts, kind, layout.withRows(rows), Spot.of(afterRow + 1, 0, 0));
    }

    @NonNull
    public static Result removeRow(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, int row) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        if (row(layout, row) == null) return Result.refused(NO_ROW);
        List<DockRow> rows = new ArrayList<>(layout.rows());
        rows.remove(row);
        return finish(layouts, kind, layout.withRows(rows), null);
    }

    /** Moves row {@code from} so it is row {@code to} (both indexes of the rows now). */
    @NonNull
    public static Result moveRow(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, int from, int to) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        if (row(layout, from) == null || row(layout, to) == null) return Result.refused(NO_ROW);
        List<DockRow> rows = new ArrayList<>(layout.rows());
        rows.add(to, rows.remove(from));
        // Rows change places whole: no item leaves a line, and the bands' indexes no longer match
        // the layout before, so nothing settles (finish would read another row's crossings).
        return check(layouts.with(kind, layout.withRows(rows)), null);
    }

    /** When the row shows. */
    @NonNull
    public static Result setShow(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, int row,
                                 @Nullable DockRow.Show show) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        DockRow found = row(layout, row);
        if (found == null || show == null) return Result.refused(NO_ROW);
        return finish(layouts, kind, setRow(layout, row, found.withShow(show)), null);
    }

    /** Whether the row stays when the page turns. */
    @NonNull
    public static Result setEveryPage(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, int row,
                                      boolean everyPage) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        DockRow found = row(layout, row);
        if (found == null) return Result.refused(NO_ROW);
        return finish(layouts, kind, setRow(layout, row, found.withEveryPage(everyPage)), null);
    }

    /** Shows {@code pieces} on the Status item at {@code spot} (its card's piece switches); the last piece stays on. */
    @NonNull
    public static Result setStatusPieces(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind,
                                         @Nullable Spot spot, int pieces) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        int at = indexOf(layout, spot);
        if (at < 0) return Result.refused(NO_ITEM);
        List<DockItem> items = new ArrayList<>(pageOf(layout, spot.row, spot.page));
        DockItem old = items.get(at);
        if (old.block() != DockBlock.STATUS) return Result.refused(NO_ITEM);
        DockItem shown = old.withPieces(pieces);
        int least = StatusPieces.minCells(shown);
        if (shown.width() < least) {
            // A piece turned on needs its room: the Status grows to the right when the cells are free.
            shown = shown.withWidth(least);
            boolean room = shown.end() <= layout.cells();
            for (int i = 0; room && i < items.size(); i++) if (i != at && items.get(i).overlaps(shown)) room = false;
            if (!room) return Result.refused("The Status needs " + least + " cells for those pieces, and there is no room beside it.");
        }
        items.set(at, shown);
        return finish(layouts, kind, setPage(layout, spot.row, spot.page, items), spot);
    }

    /** Whether the row right under row {@code appsRow} is the A-Z strip: the Apps row's A–Z option is on. */
    public static boolean hasAzStrip(@NonNull DockLayout layout, int appsRow) {
        int under = appsRow + 1;
        return appsRow >= 0 && under < layout.rows().size() && layout.rows().get(under).isAzStrip();
    }

    /**
     * The Apps row's A–Z option: on puts the A-Z strip right under row {@code appsRow} (a strip
     * standing anywhere else moves there), shown as that row is; off takes the strip under it away.
     * Refused when the row holds no Pinned apps.
     */
    @NonNull
    public static Result setAzStrip(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, int appsRow,
                                    boolean on) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        DockRow apps = row(layout, appsRow);
        if (apps == null || !apps.holds(DockBlock.PINNED_APPS)) return Result.refused(NO_ROW);
        if (hasAzStrip(layout, appsRow) == on) return Result.ok(layouts, null);
        List<DockRow> rows = new ArrayList<>(layout.rows());
        if (on) {
            int index = appsRow;
            for (int i = rows.size() - 1; i >= 0; i--) {
                if (!rows.get(i).isAzStrip()) continue;
                rows.remove(i);
                if (i < index) index--;
            }
            rows.add(index + 1, DockRow.of(apps.show(), true,
                Collections.singletonList(DockItem.block(DockBlock.AZ, 0, layout.cells()))));
        } else {
            rows.remove(appsRow + 1);
        }
        return check(layouts.with(kind, layout.withRows(rows)), null);
    }

    /** Adds an empty page after the row's last. */
    @NonNull
    public static Result addPage(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, int row) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        DockRow found = row(layout, row);
        if (found == null) return Result.refused(NO_ROW);
        List<List<DockItem>> pages = new ArrayList<>(found.pages());
        pages.add(Collections.<DockItem>emptyList());
        return finish(layouts, kind, setRow(layout, row, found.withPages(pages)),
            Spot.of(row, pages.size() - 1, 0));
    }

    /** Removes a page and what is on it; a row keeps at least one page. */
    @NonNull
    public static Result removePage(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, int row, int page) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        DockRow found = row(layout, row);
        if (found == null) return Result.refused(NO_ROW);
        if (page < 0 || page >= found.pages().size()) return Result.refused(NO_PAGE);
        if (found.pages().size() < 2) return Result.refused("A row keeps at least one page.");
        List<List<DockItem>> pages = new ArrayList<>(found.pages());
        pages.remove(page);
        return finish(layouts, kind, setRow(layout, row, found.withPages(pages)), null);
    }

    // ----------------------------------------------------------------------------------------
    // The layout
    // ----------------------------------------------------------------------------------------

    /** Sets the cells across; refused, naming the row, when something would fall outside. */
    @NonNull
    public static Result setCells(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, int cells) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        if (cells >= DockLayout.MIN_CELLS && cells <= DockLayout.MAX_CELLS) {
            for (int r = 0; r < layout.rows().size(); r++) {
                for (List<DockItem> page : layout.rows().get(r).pages()) {
                    for (DockItem item : page) {
                        if (item.end() > cells) {
                            return Result.refused("Row " + (r + 1) + " has something that would not fit in " + cells
                                + " cells: move or shrink it first.");
                        }
                    }
                }
            }
        }
        return finish(layouts, kind, layout.withCells(cells), null);
    }

    @NonNull
    public static Result setRowHeight(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, int dp) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        return finish(layouts, kind, layouts.of(kind).withRowHeightDp(dp), null);
    }

    /** Linux apps follows Terminal's arrangement again; its own is dropped. */
    @NonNull
    public static Result link(@Nullable DockLayouts layouts) {
        if (layouts == null) return Result.refused(NO_LAYOUT);
        if (layouts.isLinked()) return Result.refused("Linux apps already follows Terminal.");
        return Result.ok(layouts.link(), null);
    }

    /** Linux apps gets a copy of Terminal's arrangement to change on its own. */
    @NonNull
    public static Result unlink(@Nullable DockLayouts layouts) {
        if (layouts == null) return Result.refused(NO_LAYOUT);
        if (!layouts.isLinked()) return Result.refused("Linux apps already has its own arrangement.");
        return Result.ok(layouts.split(), null);
    }

    /**
     * {@code kind}'s layout back to {@code shipped}'s (Linux apps linked again when shipped is
     * linked). Named buttons already defined stay, as spare definitions.
     */
    @NonNull
    public static Result reset(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind,
                               @Nullable DockLayouts shipped) {
        if (layouts == null || kind == null || shipped == null) return Result.refused(NO_LAYOUT);
        DockLayouts next = layouts;
        for (DockButton button : shipped.buttons().values()) {
            if (!button.equals(next.buttons().get(button.name()))) next = next.withButton(button);
        }
        if (kind == DockLayoutKind.LINUX_APPS && shipped.isLinked()) {
            next = next.link();
        } else {
            next = next.with(kind, shipped.of(kind));
        }
        return check(next, null);
    }

    // ----------------------------------------------------------------------------------------
    // Helpers
    // ----------------------------------------------------------------------------------------

    @NonNull
    private static String blockName(@NonNull DockBlock block) {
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

    @Nullable
    private static Result guard(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind) {
        if (layouts == null || kind == null) return Result.refused(NO_LAYOUT);
        if (kind == DockLayoutKind.LINUX_APPS && layouts.isLinked()) return Result.refused(LINKED);
        return null;
    }

    @NonNull
    private static Result finish(@NonNull DockLayouts base, @NonNull DockLayoutKind kind, @NonNull DockLayout next,
                                 @Nullable Spot spot) {
        // One rule for every edit (add, drop, move, swap, resize, group): a block makes its row stay on every
        // page, so no block may sit on a page after the first. Checked on the layout the edit would produce,
        // and only when it is the edit that breaks it, so a Dock already carrying one can still be mended.
        if (blocksAfterFirstPage(next) > blocksAfterFirstPage(base.of(kind))) return Result.refused(BLOCK_FIRST_PAGE);
        List<List<DockRow>> parts = settledParts(base.of(kind), next);
        if (parts == null) return check(base.with(kind, next), spot);
        List<DockRow> rows = new ArrayList<>();
        for (List<DockRow> part : parts) rows.addAll(part);
        return check(base.with(kind, next.withRows(rows)), spot == null ? null : settledSpot(parts, spot));
    }

    /**
     * How many blocks {@code layout}'s rows hold on pages after their first. An edit may not add to
     * them, so a Dock that already holds one stays editable but never hides another.
     */
    private static int blocksAfterFirstPage(@NonNull DockLayout layout) {
        int count = 0;
        for (DockRow row : layout.rows()) {
            List<List<DockItem>> pages = row.pages();
            for (int page = 1; page < pages.size(); page++) {
                for (DockItem item : pages.get(page)) if (item.isBlock()) count++;
            }
        }
        return count;
    }

    @NonNull
    private static Result check(@NonNull DockLayouts next, @Nullable Spot spot) {
        DockLimits.Problem problem = DockLimits.check(next);
        if (problem.isProblem()) return Result.refused(problem.message());
        return Result.ok(next, spot);
    }

    @Nullable
    private static DockRow row(@NonNull DockLayout layout, int row) {
        return row < 0 || row >= layout.rows().size() ? null : layout.rows().get(row);
    }

    /** The items of a page, or null when the row or page is not there. */
    @Nullable
    private static List<DockItem> pageOf(@NonNull DockLayout layout, int row, int page) {
        DockRow found = row(layout, row);
        if (found == null || page < 0 || page >= found.pages().size()) return null;
        return found.pages().get(page);
    }

    /** The index on its page of the item that covers {@code spot.first} on {@code spot.line}, or -1. */
    private static int indexOf(@NonNull DockLayout layout, @Nullable Spot spot) {
        if (spot == null) return -1;
        List<DockItem> items = pageOf(layout, spot.row, spot.page);
        return items == null ? -1 : DockCells.indexAt(items, spot.line, spot.first);
    }

    @NonNull
    private static DockLayout setRow(@NonNull DockLayout layout, int row, @NonNull DockRow next) {
        List<DockRow> rows = new ArrayList<>(layout.rows());
        rows.set(row, next);
        return layout.withRows(rows);
    }

    @NonNull
    private static DockLayout setPage(@NonNull DockLayout layout, int row, int page, @NonNull List<DockItem> items) {
        return setRow(layout, row, layout.rows().get(row).withPage(page, healPills(items)));
    }

    /**
     * {@code items} with every pill whose items no longer touch one after another on one line, or no
     * longer share one height, taken apart: growing one member of a pill ungroups it.
     */
    @NonNull
    private static List<DockItem> healPills(@NonNull List<DockItem> items) {
        List<DockItem> sorted = new ArrayList<>(items);
        Collections.sort(sorted, BY_FIRST_CELL);
        Set<Integer> broken = new HashSet<>();
        Set<Integer> closed = new HashSet<>();
        int open = DockItem.NO_PILL;
        int previousEnd = Integer.MIN_VALUE;
        int line = Integer.MIN_VALUE;
        int height = 0;
        for (DockItem item : sorted) {
            int pill = item.pill();
            if (item.line() != line) {
                // A new line closes the pill open on the line above.
                line = item.line();
                if (open != DockItem.NO_PILL) closed.add(open);
                open = DockItem.NO_PILL;
                previousEnd = Integer.MIN_VALUE;
            }
            if (pill != open) {
                if (open != DockItem.NO_PILL) closed.add(open);
                open = pill;
                height = item.height();
                if (pill != DockItem.NO_PILL && closed.contains(pill)) broken.add(pill);
            } else if (pill != DockItem.NO_PILL && (item.first() != previousEnd || item.height() != height)) {
                broken.add(pill);
            }
            previousEnd = item.end();
        }
        if (broken.isEmpty()) return sorted;
        for (int i = 0; i < sorted.size(); i++) {
            if (broken.contains(sorted.get(i).pill())) sorted.set(i, sorted.get(i).withPill(DockItem.NO_PILL));
        }
        return sorted;
    }
}
