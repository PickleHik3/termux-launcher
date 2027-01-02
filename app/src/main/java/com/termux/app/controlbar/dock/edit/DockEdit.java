package com.termux.app.controlbar.dock.edit;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockButtonNaming;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockLimits;
import com.termux.app.controlbar.dock.DockRefusal;
import com.termux.app.controlbar.dock.StatusItems;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockCells;
import com.termux.app.controlbar.dock.model.DockDivider;
import com.termux.app.controlbar.dock.model.DockGroup;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.controlbar.dock.model.DockTrim;
import com.termux.app.controlbar.dock.model.FrequentShow;
import com.termux.app.controlbar.dock.model.MediaLook;
import com.termux.app.controlbar.dock.model.PinnedLook;

import java.util.ArrayList;
import java.util.Collections;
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

    /** A button's width when it is added, in units: a standard item's until the user stretches it. */
    public static final int DEFAULT_BUTTON_WIDTH = DockLayout.STANDARD_WIDTH;
    /** The widest a button replacing a block comes out: a standard item's, never a stretched block's. */
    static final int REPLACING_BUTTON_MAX_WIDTH = DockLayout.STANDARD_WIDTH;

    /** The refusal when an edit would leave a block on a later page, where its row stops turning and hides it. */
    public static final String BLOCK_FIRST_PAGE = DockRefusal.BLOCK_FIRST_PAGE.english;
    /** {@link #move}'s line for "where it was": its own line in its row, the first line in another. */
    public static final int KEEP_LINE = -1;
    /** Why rows that show or turn apart take no group across them. */
    public static final String GROUP_ROWS_APART = DockRefusal.GROUP_ROWS_APART.english;
    public static final String GROUPS_OVERLAP = DockRefusal.GROUPS_OVERLAP.english;
    public static final String GROUP_TOO_SMALL = DockRefusal.GROUP_TOO_SMALL.english;
    public static final String NO_DIVIDER_THERE = DockRefusal.NO_DIVIDER_THERE.english;
    public static final String TOP_ONE_PAGE = DockRefusal.TOP_ONE_PAGE.english;
    public static final String TOO_BIG_FOR_TOP = DockRefusal.TOO_BIG_FOR_TOP.english;
    public static final String AZ_NOT_ON_TOP = DockRefusal.AZ_NOT_ON_TOP.english;

    /** A tall item dropped where its lines run past the row's last line. */
    public static final String TOO_TALL_THERE = DockRefusal.TOO_TALL_THERE.english;
    /** Stretching down past the last row. */
    public static final String NO_ROW_UNDER = DockRefusal.NO_ROW_UNDER.english;
    /** Stretching down into a row that shows or turns differently. */
    public static final String ROWS_SHOW_APART = DockRefusal.ROWS_SHOW_APART.english;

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

    private static final Object[] NO_ARGS = new Object[0];

    /** The new layouts, or a refusal. */
    public static final class Result {
        @Nullable private final DockLayouts mLayouts;
        @Nullable private final DockRefusal mReason;
        @NonNull private final Object[] mArgs;
        @Nullable private final Spot mSpot;

        private Result(@Nullable DockLayouts layouts, @Nullable DockRefusal reason, @NonNull Object[] args,
                       @Nullable Spot spot) {
            mLayouts = layouts;
            mReason = reason;
            mArgs = args;
            mSpot = spot;
        }

        @NonNull
        static Result ok(@NonNull DockLayouts layouts, @Nullable Spot spot) {
            return new Result(layouts, null, NO_ARGS, spot);
        }

        @NonNull
        public static Result refused(@NonNull DockRefusal reason, @NonNull Object... args) {
            return new Result(null, reason, args, null);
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
            return mReason == null ? null : mReason.say(mArgs);
        }

        /** Why it was refused; null when it worked. */
        @Nullable
        public DockRefusal reason() {
            return mReason;
        }

        /** What {@link #reason()} names: the block's title, a number; empty for most. */
        @NonNull
        public Object[] args() {
            return mArgs.clone();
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
        if (next == null) return Result.refused(DockRefusal.NO_LAYOUT);
        return check(next, null);
    }

    /** Adds {@code button} (named when it needs a name) into the first run of free cells in the row and page. */
    @NonNull
    public static Result add(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, int row, int page,
                             @Nullable DockButton button) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        if (button == null) return Result.refused(DockRefusal.NO_LAYOUT);
        DockButtonNaming.Named named = DockButtonNaming.named(layouts, button);
        return addItem(named.layouts, kind, row, page, DEFAULT_BUTTON_WIDTH, DockItem.button(named.button, 0));
    }

    /** Adds {@code block} at its smallest width into the first run of free cells in the row and page. */
    @NonNull
    public static Result add(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, int row, int page,
                             @Nullable DockBlock block) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        if (block == null) return Result.refused(DockRefusal.NO_LAYOUT);
        return addItem(layouts, kind, row, page, block.addWidth(), DockItem.added(block, 0, block.addWidth()));
    }

    /**
     * What stops the A-Z letters being added: one to a layout, and never in the top row. Every
     * layout may hold them, Home's and a Workspace's. Null for anything else.
     */
    @Nullable
    private static Result azGuard(@NonNull DockLayouts layouts, @NonNull DockLayoutKind kind, int row,
                                  @NonNull DockItem template) {
        if (template.block() != DockBlock.AZ) return null;
        DockLayout layout = layouts.of(kind);
        DockRow target = row(layout, row);
        if (target != null && target.isTop()) return Result.refused(DockRefusal.AZ_NOT_ON_TOP);
        if (hasAzStrip(layout, 0)) return Result.refused(DockRefusal.BLOCK_TWICE_HERE);
        return null;
    }

    @NonNull
    private static Result addItem(@NonNull DockLayouts layouts, @NonNull DockLayoutKind kind, int row, int page,
                                  int width, @NonNull DockItem template) {
        DockLayout layout = layouts.of(kind);
        List<DockItem> items = pageOf(layout, row, page);
        if (items == null) return Result.refused(row(layout, row) == null ? DockRefusal.NO_ROW : DockRefusal.NO_PAGE);
        Result azGuard = azGuard(layouts, kind, row, template);
        if (azGuard != null) return azGuard;
        // The first-page rule is named before "no room": a full later page would hide the real reason.
        if (template.isBlock() && page > 0) return Result.refused(DockRefusal.BLOCK_FIRST_PAGE);
        // The first line of the band with room, top to bottom.
        int lines = layout.rows().get(row).lines();
        // Its own width where that fits, else its least: the first free room, top line first.
        for (int w : new int[] {width, Math.min(width, leastWidth(template))}) {
            for (int line = 0; line < Math.max(1, lines); line++) {
                int first = DockCells.firstFreeRun(items, w, line, null);
                if (first < 0) continue;
                List<DockItem> next = new ArrayList<>(items);
                next.add(template.withFirst(first).withWidth(w).withLine(line));
                return finish(layouts, kind, setPage(layout, row, page, next), Spot.of(row, page, first, line));
            }
        }
        return Result.refused(DockRefusal.NO_ROOM);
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
        if (button == null || at == null) return Result.refused(DockRefusal.NO_LAYOUT);
        DockButtonNaming.Named named = DockButtonNaming.named(layouts, button);
        return addItemAt(named.layouts, kind, at, DEFAULT_BUTTON_WIDTH, DockItem.button(named.button, 0));
    }

    /**
     * {@link #addAt} for an item {@code width} units wide: centred on the spot's unit (the place a tap
     * on free room names), held inside the free room around it and as wide as that room allows down
     * to the item's least; refused on a taken unit.
     */
    @NonNull
    public static Result addItemAt(@NonNull DockLayouts layouts, @NonNull DockLayoutKind kind, @NonNull Spot at,
                                   int width, @NonNull DockItem template) {
        DockLayout layout = layouts.of(kind);
        List<DockItem> items = pageOf(layout, at.row, at.page);
        if (items == null) return Result.refused(row(layout, at.row) == null ? DockRefusal.NO_ROW : DockRefusal.NO_PAGE);
        Result azGuard = azGuard(layouts, kind, at.row, template);
        if (azGuard != null) return azGuard;
        if (template.isBlock() && at.page > 0) return Result.refused(DockRefusal.BLOCK_FIRST_PAGE);
        if (at.line < 0 || at.line >= layout.rows().get(at.row).lines()) return Result.refused(DockRefusal.NO_ROOM_THERE);
        if (at.first < 0 || at.first >= DockLayout.UNITS || !DockCells.isFree(items, at.line, at.first)) {
            return Result.refused(DockRefusal.NO_ROOM_THERE);
        }
        // The free room around the spot on its line.
        int from = 0;
        int to = DockLayout.UNITS;
        for (DockItem item : items) {
            if (at.line < item.line() || at.line >= item.lineEnd()) continue;
            if (item.end() <= at.first) from = Math.max(from, item.end());
            else if (item.first() > at.first) to = Math.min(to, item.first());
        }
        int fit = Math.min(width, to - from);
        if (fit < leastWidth(template)) return Result.refused(DockRefusal.NO_ROOM_THERE);
        int first = Math.max(from, Math.min(at.first - fit / 2, to - fit));
        DockItem placed = template.withFirst(first).withWidth(fit).withLine(at.line);
        List<DockItem> next = new ArrayList<>(items);
        next.add(placed);
        return finish(layouts, kind, setPage(layout, at.row, at.page, next), Spot.of(at.row, at.page, first, at.line));
    }

    /**
     * Adds {@code button} or {@code block} (one of them) where it is let go: its first unit at
     * {@code at}'s on that line, the others there parting for it ({@link #land}), at its own width or
     * else its least.
     */
    @NonNull
    public static Result addOnto(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, @Nullable Spot at,
                                 @Nullable DockButton button, @Nullable DockBlock block) {
        return addAmong(layouts, kind, at, button, block, false);
    }

    /**
     * Adds {@code button} or {@code block} (one of them) to a full line beside the Apps item of that
     * row and page, which gives up the width it takes; refused where there is none or it is at its
     * least. For a tap on the table, which names no place.
     */
    @NonNull
    public static Result addBesideApps(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, int row, int page,
                                       @Nullable DockButton button, @Nullable DockBlock block) {
        List<DockItem> items = layouts == null || kind == null ? null : pageOf(layouts.of(kind), row, page);
        if (items == null) return Result.refused(DockRefusal.NO_PAGE);
        for (DockItem item : items) {
            if (item.block() != DockBlock.PINNED_APPS) continue;
            return addAmong(layouts, kind, Spot.of(row, page, item.end(), item.line()), button, block, true);
        }
        return Result.refused(DockRefusal.NO_ROOM);
    }

    @NonNull
    private static Result addAmong(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, @Nullable Spot at,
                                   @Nullable DockButton button, @Nullable DockBlock block, boolean besideApps) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        if (at == null || (button == null) == (block == null)) return Result.refused(DockRefusal.NO_LAYOUT);
        DockItem template;
        if (block != null) {
            template = DockItem.added(block, 0, block.addWidth());
        } else {
            DockButtonNaming.Named named = DockButtonNaming.named(layouts, button);
            layouts = named.layouts;
            template = DockItem.button(named.button, 0, DEFAULT_BUTTON_WIDTH);
        }
        DockLayout layout = layouts.of(kind);
        List<DockItem> items = pageOf(layout, at.row, at.page);
        if (items == null) return Result.refused(row(layout, at.row) == null ? DockRefusal.NO_ROW : DockRefusal.NO_PAGE);
        Result azGuard = azGuard(layouts, kind, at.row, template);
        if (azGuard != null) return azGuard;
        if (block != null && at.page > 0) return Result.refused(DockRefusal.BLOCK_FIRST_PAGE);
        DockRow onto = layout.rows().get(at.row);
        int line = Math.max(0, at.line);
        if (line >= onto.lines()) return Result.refused(DockRefusal.NO_ROOM_THERE);
        for (int width : new int[] {template.width(), Math.min(template.width(), leastWidth(template))}) {
            // Beside the Apps item it goes right after it, whatever plate stands there.
            Landed landed = land(onto, at.page, items, template.withFirst(at.first).withWidth(width).withLine(line),
                null, !besideApps);
            if (landed == null) continue;
            return finish(layouts, kind, setRow(layout, at.row, landed.row),
                Spot.of(at.row, at.page, landed.first, line));
        }
        return Result.refused(besideApps ? DockRefusal.NO_ROOM : DockRefusal.NO_ROOM_THERE);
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
        if (at < 0) return Result.refused(DockRefusal.NO_ITEM);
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
        if (spots == null || spots.isEmpty()) return Result.refused(DockRefusal.NO_ITEM);
        DockLayout layout = layouts.of(kind);
        // Row -> page -> the items that go, all resolved against the layout before the change.
        java.util.TreeMap<Integer, java.util.Map<Integer, Set<DockItem>>> going = new java.util.TreeMap<>();
        for (Spot spot : spots) {
            int at = indexOf(layout, spot);
            if (at < 0) return Result.refused(DockRefusal.NO_ITEM);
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
     * Makes the item at {@code spot} {@code height} lines tall. Reaching past its row's last line joins the rows under it into one band, only rows
     * that show and turn as its own; shrinking splits the band wherever no item crosses any more.
     * Buttons, the Pinned apps, the place chip and the sized items grow, each to its
     * {@link DockLimits#mostLines}.
     */
    @NonNull
    public static Result setHeight(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, @Nullable Spot spot,
                                   int height) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        int at = indexOf(layout, spot);
        if (at < 0) return Result.refused(DockRefusal.NO_ITEM);
        DockItem item = pageOf(layout, spot.row, spot.page).get(at);
        if (height < 1) return Result.refused(DockRefusal.ONE_ROW_LEAST);
        // A button has no block: it grows until no row is under it, as the loop below finds.
        int most = item.isBlock() ? DockLimits.mostLines(item.block()) : Integer.MAX_VALUE;
        if (height > most) {
            return most <= 1 ? Result.refused(DockRefusal.ONE_ROW_TALL, blockName(item.block()))
                : Result.refused(DockRefusal.MOST_ROWS_TALL, blockName(item.block()), most);
        }
        List<DockRow> rows = new ArrayList<>(layout.rows());
        DockRow band = rows.get(spot.row);
        while (band.lines() < item.line() + height) {
            if (band.isTop()) {
                // Nothing stands under the top row: it takes a line more, up to its most.
                if (band.lines() >= StatusItems.MAX_TOP_LINES) return Result.refused(DockRefusal.BAD_TOP_ROW);
                band = band.withLines(band.lines() + 1);
                continue;
            }
            int below = spot.row + 1;
            if (below >= rows.size() || rows.get(below).holdsOnlyAz()) return Result.refused(DockRefusal.NO_ROW_UNDER);
            // An empty row turns nothing, so only its Show must match; it takes the band's marks.
            DockRow under = rows.get(below);
            if (!band.joinsWith(under) && !(under.isEmpty() && under.show() == band.show())) {
                return Result.refused(DockRefusal.ROWS_SHOW_APART);
            }
            band = band.joinedWith(rows.remove(below));
        }
        List<DockItem> items = new ArrayList<>(band.pages().get(spot.page));
        int index = items.indexOf(item);
        DockItem taller = item.withHeight(height);
        for (int i = 0; i < items.size(); i++) {
            if (i != index && items.get(i).overlaps(taller)) return Result.refused(DockRefusal.NO_ROOM_HEIGHT);
        }
        items.set(index, taller);
        rows.set(spot.row, healed(band.withPage(spot.page, items), spot.page, DockLayout.UNITS));
        return finish(layouts, kind, layout.withRows(rows), Spot.at(spot.row, spot.page, item));
    }

    /**
     * {@link #setHeight} as Edit Dock's top edge asks it: the Dock grows by the lines the item needs, so
     * the bottom row can grow too, and a row the item shrank out of goes when nothing stands in it. On
     * a Dock with no room for more rows, the item grows into the ones under it.
     */
    @NonNull
    public static Result pullHeight(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind,
                                    @Nullable Spot spot, int height) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        int at = indexOf(layout, spot);
        if (at < 0) return Result.refused(DockRefusal.NO_ITEM);
        DockItem item = pageOf(layout, spot.row, spot.page).get(at);
        DockRow band = layout.rows().get(spot.row);
        if (height <= item.height() || band.isTop()) {
            return withoutEmptied(setHeight(layouts, kind, spot, height), layouts, kind);
        }
        DockLayouts base = layouts;
        for (int lines = band.lines(); lines < item.line() + height; lines++) {
            Result added = addRow(base, kind, spot.row, band.show());
            if (!added.isOk()) {
                Result under = setHeight(layouts, kind, spot, height);
                return under.isOk() ? under : added;
            }
            base = added.layouts();
        }
        return setHeight(base, kind, spot, height);
    }

    /**
     * {@code next}, the layout a change made of {@code before}, with each band cut between two lines
     * an item crossed in {@code before} and none crosses now: the step every change ends with, so a
     * band holds together only while something spans it. Bands are matched by index, which a change
     * of items keeps; a change of rows (added, removed, joined by a growing item) takes no crossing
     * away and settles nothing (nor does the top row, one row whatever its lines hold): no path both removes a crossing and changes the row count (the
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
            List<DockRow> cut = was.lines() != now.lines() || now.isTop() ? Collections.singletonList(now)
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
     * Moves the item to unit {@code toFirst} of another place: onto free room (its own counts as
     * free), or among others, which part to let it in ({@link #land}; the Apps item narrows where the
     * line is full). Where they cannot, an item of the same size swaps places with it. It belongs to
     * the group whose room it lands in, and leaves the one it moved off. The result's spot is where
     * it landed, beside {@code toFirst} when its neighbours held it there.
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
        if (at < 0) return Result.refused(DockRefusal.NO_ITEM);
        List<DockItem> source = new ArrayList<>(pageOf(layout, spot.row, spot.page));
        DockItem item = source.get(at);
        DockLayout stood = layout;
        boolean samePage = spot.row == toRow && spot.page == toPage;
        List<DockItem> target;
        if (samePage) {
            target = source;
        } else {
            List<DockItem> there = pageOf(layout, toRow, toPage);
            if (there == null) return Result.refused(row(layout, toRow) == null ? DockRefusal.NO_ROW : DockRefusal.NO_PAGE);
            target = new ArrayList<>(there);
        }
        // A block carried from the first page to a later one is refused for that, before any room is weighed.
        if (item.isBlock() && spot.page == 0 && toPage > 0) return Result.refused(DockRefusal.BLOCK_FIRST_PAGE);
        int width = item.width();
        if (toFirst < 0 || (long) toFirst + width > DockLayout.UNITS) return Result.refused(DockRefusal.NO_ROOM_THERE);
        // It keeps its height and lands on the line asked for, all its lines inside the row.
        DockItem landed = landing(item, spot, toRow, toFirst, toLine);
        toLine = landed.line();
        if (landed.lineEnd() > layout.rows().get(toRow).lines()) return Result.refused(DockRefusal.TOO_TALL_THERE);
        // Out of a group's middle, what is left of the group closes up behind it.
        DockGroup left = layout.rows().get(spot.row).trim(spot.page).groupAt(item.line(), item.first());
        if (left != null && !(samePage && left.equals(joined(layout.rows().get(toRow), toPage, landed)))) {
            DockRow closed = closedUp(layout.rows().get(spot.row), spot.page, left, item);
            if (closed != null) {
                layout = setRow(layout, spot.row, closed);
                source = new ArrayList<>(closed.pages().get(spot.page));
                at = source.indexOf(item);
                if (samePage) target = source;
            }
        }
        boolean clear = true;
        for (int i = 0; i < target.size(); i++) {
            if (!(samePage && i == at) && target.get(i).overlaps(landed)) clear = false;
        }
        DockLayout next;
        if (clear) {
            if (samePage) {
                source.set(at, landed);
                layout = followedBy(layout, spot.row, spot.page, item, landed);
            } else {
                source.remove(at);
                target.add(landed);
            }
            next = setPage(layout, spot.row, spot.page, source);
            if (!samePage) next = setPage(next, toRow, toPage, target);
            return finish(layouts, kind, next, Spot.of(toRow, toPage, toFirst, toLine));
        }
        List<DockItem> rest = without(source, at);
        DockLayout without = samePage ? layout : setPage(layout, spot.row, spot.page, rest);
        Landed among = land(without.rows().get(toRow), toPage, samePage ? rest : target, landed,
            samePage && toLine == item.line() ? item : null, true);
        if (among != null) {
            return finish(layouts, kind, setRow(without, toRow, among.row),
                Spot.of(toRow, toPage, among.first, toLine));
        }
        // No room to part in: the one under it, of its size, takes its place, a group's rest as it stood.
        layout = stood;
        source = new ArrayList<>(pageOf(layout, spot.row, spot.page));
        at = source.indexOf(item);
        target = samePage ? source : new ArrayList<>(pageOf(layout, toRow, toPage));
        int middle = landed.first() + width / 2;
        int under = -1;
        for (int i = 0; i < target.size(); i++) {
            DockItem over = target.get(i);
            if (!(samePage && i == at) && over.overlaps(landed) && over.first() <= middle && middle < over.end()) under = i;
        }
        DockItem other = under < 0 ? null : target.get(under);
        if (other == null || other.width() != width || other.line() != toLine || other.height() != item.height()) {
            return Result.refused(DockRefusal.NO_ROOM_THERE);
        }
        source.set(at, other.withFirst(item.first()).withLine(item.line()));
        target.set(under, landed.withFirst(other.first()));
        next = setPage(layout, spot.row, spot.page, source);
        if (!samePage) next = setPage(next, toRow, toPage, target);
        return finish(layouts, kind, next, Spot.of(toRow, toPage, other.first(), toLine));
    }

    /** The group of page {@code page} that {@code item} joins where it stands: the one its middle is over; or null. */
    @Nullable
    private static DockGroup joined(@NonNull DockRow row, int page, @NonNull DockItem item) {
        return row.trim(page).groupAt(item.line(), item.first() + item.width() / 2);
    }

    /**
     * {@code row} with the items of {@code group} after {@code leaving} moved up by its width, so no
     * hole is left inside the plate; {@code leaving} itself stays for the caller to take out. Null when
     * it leaves no hole (it stood at an end), or the group is taller than one line.
     */
    @Nullable
    private static DockRow closedUp(@NonNull DockRow row, int page, @NonNull DockGroup group, @NonNull DockItem leaving) {
        if (group.lines() > 1) return null;
        List<DockItem> items = row.pages().get(page);
        List<DockItem> kept = new ArrayList<>();
        List<DockItem> moved = new ArrayList<>();
        boolean before = false;
        boolean after = false;
        for (DockItem item : items) {
            DockItem to = item;
            if (group.holds(item) && !item.equals(leaving)) {
                before |= item.end() <= leaving.first();
                after |= item.first() >= leaving.end();
                if (item.first() >= leaving.end()) to = item.withFirst(item.first() - leaving.width());
            }
            if (item.equals(leaving)) continue;
            kept.add(item);
            moved.add(to);
        }
        if (!before || !after) return null;
        DockTrim trim = row.trim(page);
        List<DockGroup> groups = new ArrayList<>(trim.groups());
        groups.remove(group);
        groups.add(new DockGroup(group.line(), group.first(), group.lines(), group.width() - leaving.width()));
        List<DockDivider> dividers = new ArrayList<>();
        for (DockDivider divider : trim.dividers()) {
            dividers.add(onPlate(divider, group) ? carriedAlong(divider, kept, moved) : divider);
        }
        moved.add(leaving);
        return row.withPage(page, moved).withTrim(page, DockTrim.of(groups, dividers));
    }

    /** The item of {@code layout} that starts at {@code spot}, or null. */
    @Nullable
    public static DockItem itemAt(@Nullable DockLayout layout, @Nullable Spot spot) {
        int at = indexOf(layout, spot);
        return at < 0 ? null : pageOf(layout, spot.row, spot.page).get(at);
    }

    /**
     * {@code layout} without the item at {@code spot}, or without the whole {@code group} covering it,
     * and all else where it stands: the Dock under something carried. For showing, never for saving.
     */
    @NonNull
    public static DockLayout lifted(@NonNull DockLayout layout, @NonNull Spot spot, boolean group) {
        DockRow row = row(layout, spot.row);
        if (row == null || spot.page < 0 || spot.page >= row.pages().size()) return layout;
        DockGroup plate = group ? groupAt(layout, spot) : null;
        List<DockItem> kept = new ArrayList<>();
        for (DockItem item : row.pages().get(spot.page)) {
            boolean gone = plate != null ? plate.holds(item) : item.first() == spot.first && item.line() == spot.line;
            if (!gone) kept.add(item);
        }
        DockRow under = row.withPage(spot.page, kept);
        if (plate != null) {
            DockTrim trim = row.trim(spot.page);
            List<DockGroup> groups = new ArrayList<>(trim.groups());
            groups.remove(plate);
            List<DockDivider> dividers = new ArrayList<>();
            for (DockDivider divider : trim.dividers()) if (!onPlate(divider, plate)) dividers.add(divider);
            under = under.withTrim(spot.page, DockTrim.of(groups, dividers));
        }
        return setRow(layout, spot.row, under);
    }

    @NonNull
    private static List<DockItem> without(@NonNull List<DockItem> items, int at) {
        List<DockItem> out = new ArrayList<>(items);
        out.remove(at);
        return out;
    }

    /** A row after something was let go among its items, and the unit it landed on. */
    private static final class Landed {
        @NonNull final DockRow row;
        final int first;

        Landed(@NonNull DockRow row, int first) {
            this.row = row;
            this.first = first;
        }
    }

    /**
     * {@code onto} with {@code item} let go where it says among {@code others}, the page's items
     * without it: they part ({@link DockParting}), each group moving as one piece with what stands on
     * it. Over a group's plate ({@code joins}) it goes in among that group's items and the plate
     * grows to hold it. {@code was} is the item where it was lifted from on this page, null for one
     * from elsewhere. Null when there is no room.
     */
    @Nullable
    private static Landed land(@NonNull DockRow onto, int page, @NonNull List<DockItem> others, @NonNull DockItem item,
                               @Nullable DockItem was, boolean joins) {
        int want = Math.max(0, Math.min(DockLayout.UNITS - item.width(), item.first()));
        int source = was == null ? -1 : was.first();
        // One from elsewhere parts the others round its middle; pushed against an end of the line, it goes there.
        int round = want == 0 ? 0 : want + item.width() == DockLayout.UNITS ? 2 * DockLayout.UNITS : 2 * want + item.width();
        DockGroup plate = joins ? joined(onto, page, item.withFirst(want)) : null;
        DockParting.Body carried = body(item, want);
        if (plate == null) {
            DockRow parted = parted(onto, page, others, null, carried, want,
                was == null ? round : DockParting.BY_SOURCE, source);
            if (parted == null) return null;
            List<DockItem> items = new ArrayList<>(parted.pages().get(page));
            // Carried onto a full line, the Apps item gives the width itself.
            items.add(item.withFirst(carried.first).withWidth(carried.width));
            return new Landed(healed(parted.withPage(page, items), page, DockLayout.UNITS), carried.first);
        }
        List<DockItem> members = new ArrayList<>();
        List<DockParting.Body> inner = new ArrayList<>();
        for (DockItem other : others) {
            if (!plate.holds(other)) continue;
            members.add(other);
            inner.add(new DockParting.Body(other.line(), other.height(), other.first(), other.width(), other.width()));
        }
        // Inside the plate as it is where it fits, else the plate grows by the item's width.
        DockParting.Body in = new DockParting.Body(item.line(), item.height(), want, item.width(), item.width());
        int from = was != null && plate.holds(was) ? was.first() : -1;
        int pivot = from >= 0 ? DockParting.BY_SOURCE : round;
        if (!DockParting.place(inner, in, want, pivot, from, plate.first(), plate.end())
            && !DockParting.place(inner, in, want, pivot, from, plate.first(), plate.end() + item.width())) {
            return null;
        }
        int first = in.first;
        int end = in.end();
        for (DockParting.Body member : inner) {
            first = Math.min(first, member.first);
            end = Math.max(end, member.end());
        }
        int top = Math.min(plate.line(), item.line());
        DockParting.Body whole = new DockParting.Body(top, Math.max(plate.bottom(), item.lineEnd()) - top, first,
            end - first, end - first);
        boolean grew = end > plate.end();
        DockRow parted = parted(onto, page, others, plate, whole, grew ? first + want - in.first : first,
            plate.first() + plate.end(), grew ? source : -1);
        if (parted == null) return null;
        int by = whole.first - first;
        List<DockItem> items = new ArrayList<>(parted.pages().get(page));
        DockItem landed = item.withFirst(in.first + by);
        items.add(landed);
        DockGroup wrapped = new DockGroup(landed.line(), landed.first(), landed.height(), landed.width());
        for (int i = 0; i < members.size(); i++) {
            DockItem member = members.get(i).withFirst(inner.get(i).first + by);
            items.add(member);
            wrapped = wrapped.grownOver(member);
        }
        DockTrim trim = parted.trim(page);
        List<DockGroup> groups = new ArrayList<>(trim.groups());
        groups.add(wrapped);
        List<DockDivider> dividers = new ArrayList<>(trim.dividers());
        for (DockDivider divider : onto.trim(page).dividers()) {
            if (onPlate(divider, plate)) dividers.add(carriedAlong(divider, members, items));
        }
        DockRow row = parted.withPage(page, items).withTrim(page, DockTrim.of(groups, dividers));
        return new Landed(healed(row, page, DockLayout.UNITS), landed.first());
    }

    @NonNull
    private static DockParting.Body body(@NonNull DockItem item, int first) {
        // Only the app items give up width: a pin that no longer fits goes to the next page, and the
        // Frequent apps show as many as fit.
        int least = item.block() == DockBlock.PINNED_APPS || item.block() == DockBlock.FREQUENT_APPS
            ? leastWidth(item) : item.width();
        return new DockParting.Body(item.line(), item.height(), first, item.width(), least);
    }

    private static boolean onPlate(@NonNull DockDivider divider, @NonNull DockGroup plate) {
        return divider.line() >= plate.line() && divider.line() < plate.bottom()
            && divider.cell() > plate.first() && divider.cell() < plate.end();
    }

    /**
     * Page {@code page} of {@code row} holding {@code others}, parted for {@code carried} and without
     * it: what stood on {@code skip}, and that plate, are left out for the caller to place. Null when
     * there is no room.
     */
    @Nullable
    private static DockRow parted(@NonNull DockRow row, int page, @NonNull List<DockItem> others, @Nullable DockGroup skip,
                                  @NonNull DockParting.Body carried, int want, int pivot, int source) {
        DockTrim trim = row.trim(page);
        List<DockGroup> plates = new ArrayList<>();
        for (DockGroup group : trim.groups()) {
            // The plate the item left wraps what it still holds, or goes.
            DockGroup now = group.equals(skip) ? null : group.wrapping(others);
            if (now != null) plates.add(now);
        }
        List<DockItem> loose = new ArrayList<>();
        List<DockParting.Body> bodies = new ArrayList<>();
        for (DockGroup group : plates) {
            bodies.add(new DockParting.Body(group.line(), group.lines(), group.first(), group.width(), group.width()));
        }
        List<DockItem> kept = new ArrayList<>();
        for (DockItem item : others) {
            if (skip != null && skip.holds(item)) continue;
            kept.add(item);
            boolean held = false;
            for (DockGroup group : plates) held |= group.holds(item);
            if (held) continue;
            loose.add(item);
            bodies.add(body(item, item.first()));
        }
        if (!DockParting.place(bodies, carried, want, pivot, source, 0, DockLayout.UNITS)) return null;
        List<DockItem> items = new ArrayList<>();
        List<DockGroup> groups = new ArrayList<>();
        for (DockItem item : kept) {
            int at = loose.indexOf(item);
            if (at >= 0) {
                DockParting.Body body = bodies.get(plates.size() + at);
                items.add(item.withFirst(body.first).withWidth(body.width));
                continue;
            }
            for (int g = 0; g < plates.size(); g++) {
                if (!plates.get(g).holds(item)) continue;
                items.add(item.withFirst(item.first() + bodies.get(g).first - plates.get(g).first()));
                break;
            }
        }
        for (int g = 0; g < plates.size(); g++) {
            groups.add(plates.get(g).at(plates.get(g).line(), bodies.get(g).first));
        }
        List<DockDivider> dividers = new ArrayList<>();
        for (DockDivider divider : trim.dividers()) {
            if (skip == null || !onPlate(divider, skip)) dividers.add(carriedAlong(divider, kept, items));
        }
        return row.withPage(page, items).withTrim(page, DockTrim.of(groups, dividers));
    }

    /**
     * {@code divider} after the items beside it went from {@code before} to {@code after} (the same
     * items, in the same order): it keeps against the end of the one before it, else its distance
     * from the one after it.
     */
    @NonNull
    private static DockDivider carriedAlong(@NonNull DockDivider divider, @NonNull List<DockItem> before,
                                            @NonNull List<DockItem> after) {
        int left = -1;
        int right = -1;
        for (int i = 0; i < before.size(); i++) {
            DockItem item = before.get(i);
            if (divider.line() < item.line() || divider.line() >= item.lineEnd()) continue;
            if (item.end() <= divider.cell()) {
                if (left < 0 || item.end() > before.get(left).end()) left = i;
            } else if (item.first() >= divider.cell() && (right < 0 || item.first() < before.get(right).first())) {
                right = i;
            }
        }
        int cell = divider.cell();
        if (left >= 0 && before.get(left).end() == cell) cell = after.get(left).end();
        else if (right >= 0) cell += after.get(right).first() - before.get(right).first();
        else if (left >= 0) cell += after.get(left).end() - before.get(left).end();
        return new DockDivider(divider.line(), Math.max(1, Math.min(DockLayout.UNITS - 1, cell)));
    }

    /**
     * {@code layout} with the plate {@code item} stood on grown over where it moved to,
     * {@code moved}, when that is on the plate or against its edge: a nudge takes the plate along
     * ({@link #healed} then wraps it to its items). Moved away with room between, it leaves the group.
     * Unchanged where the plate would leave the row, run into another group or take in an item
     * that stood outside it.
     */
    @NonNull
    private static DockLayout followedBy(@NonNull DockLayout layout, int row, int page, @NonNull DockItem item,
                                         @NonNull DockItem moved) {
        DockRow at = layout.rows().get(row);
        DockTrim trim = at.trim(page);
        List<DockGroup> groups = new ArrayList<>(trim.groups());
        for (int g = 0; g < groups.size(); g++) {
            DockGroup group = groups.get(g);
            if (!group.holds(item) || group.holds(moved) || !(group.touches(moved) || group.borders(moved))) continue;
            DockGroup grown = group.grownOver(moved);
            if (grown.end() > DockLayout.UNITS || grown.bottom() > at.lines()) return layout;
            for (int o = 0; o < groups.size(); o++) if (o != g && groups.get(o).overlaps(grown)) return layout;
            for (DockItem other : at.pages().get(page)) {
                if (other != item && !group.holds(other) && grown.touches(other)) return layout;
            }
            groups.set(g, grown);
            return setRow(layout, row, at.withTrim(page, trim.withGroups(groups)));
        }
        return layout;
    }

    @NonNull
    private static DockItem landing(@NonNull DockItem item, @NonNull Spot spot, int toRow, int toFirst, int toLine) {
        int line = toLine >= 0 ? toLine : spot.row == toRow ? item.line() : 0;
        return item.withFirst(toFirst).withLine(line);
    }

    /**
     * The least width {@code item} may have, in units: its block's least, or a button's
     * ({@link DockLayout#LEAST_WIDTH}).
     */
    public static int leastWidth(@NonNull DockItem item) {
        return item.isBlock() ? item.block().leastWidth() : DockLayout.LEAST_WIDTH;
    }

    /** Gives the item the units {@code first} to {@code first + width - 1}: free room inside the line. */
    @NonNull
    public static Result resize(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, @Nullable Spot spot,
                                int first, int width) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        int at = indexOf(layout, spot);
        if (at < 0) return Result.refused(DockRefusal.NO_ITEM);
        List<DockItem> items = new ArrayList<>(pageOf(layout, spot.row, spot.page));
        DockItem item = items.get(at);
        if (width < leastWidth(item)) {
            return item.isBlock()
                ? Result.refused(DockRefusal.BLOCK_WIDTH, blockName(item.block()))
                : Result.refused(DockRefusal.BUTTON_WIDTH);
        }
        if (first < 0 || (long) first + width > DockLayout.UNITS) {
            return Result.refused(DockRefusal.ROW_WIDTH);
        }
        DockItem resized = item.withFirst(first).withWidth(width);
        for (int i = 0; i < items.size(); i++) {
            if (i == at) continue;
            if (items.get(i).overlaps(resized)) return Result.refused(DockRefusal.NO_ROOM_WIDTH);
        }
        items.set(at, resized);
        return finish(layouts, kind, setPage(layout, spot.row, spot.page, items),
            Spot.of(spot.row, spot.page, first, item.line()));
    }

    /**
     * Makes a group of the rectangle of cells between two corners, given in any order: cells of
     * one page, in one row or across rows. Rows it spans become one band, so they must show and
     * turn alike ({@link #GROUP_ROWS_APART}). It widens to hold whole any item it would cut, takes
     * the place of a group lying inside it, and is refused where it would cut another group.
     * A rectangle of one cell makes nothing.
     */
    @NonNull
    public static Result group(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, @Nullable Spot from,
                               @Nullable Spot to) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        if (from == null || to == null) return Result.refused(DockRefusal.NO_ITEM);
        // Rows on different pages turn apart.
        if (from.page != to.page) return Result.refused(DockRefusal.GROUP_ROWS_APART);
        DockLayout layout = layouts.of(kind);
        Spot upper = from.row < to.row || (from.row == to.row && from.line <= to.line) ? from : to;
        Spot lower = upper == from ? to : from;
        Band band = band(layout, upper.row, lower.row);
        if (band == null) return Result.refused(row(layout, upper.row) == null || row(layout, lower.row) == null
            ? DockRefusal.NO_ROW : DockRefusal.GROUP_ROWS_APART);
        if (band.row.holdsOnlyAz()) return Result.refused(DockRefusal.GROUP_NOT_THERE);
        if (upper.page < 0 || upper.page >= band.row.pages().size()) return Result.refused(DockRefusal.NO_PAGE);
        int lowerLine = band.lineOf(lower.row) + lower.line;
        if (upper.line < 0 || lowerLine >= band.row.lines() || Math.min(from.first, to.first) < 0
            || Math.max(from.first, to.first) >= DockLayout.UNITS) {
            return Result.refused(DockRefusal.NO_ITEM);
        }
        DockGroup group = DockGroup.between(upper.line, from.first, lowerLine, to.first);
        List<DockItem> items = band.row.pages().get(upper.page);
        for (int pass = 0; pass <= items.size(); pass++) {
            DockGroup before = group;
            for (DockItem item : items) if (group.touches(item) && !group.holds(item)) group = group.grownOver(item);
            if (group.equals(before)) break;
        }
        // The plate wraps what it holds, no free cells past them (the developer, 2026-12-12).
        DockGroup wrapped = group.wrapping(items);
        if (wrapped == null || tooSmall(wrapped, items)) return Result.refused(DockRefusal.GROUP_TOO_SMALL);
        group = wrapped;
        DockTrim trim = band.row.trim(upper.page);
        List<DockGroup> groups = new ArrayList<>();
        for (DockGroup other : trim.groups()) {
            if (group.covers(other)) continue;
            if (group.overlaps(other)) return Result.refused(DockRefusal.GROUPS_OVERLAP);
            groups.add(other);
        }
        groups.add(group);
        List<DockRow> rows = new ArrayList<>(band.rows);
        rows.set(upper.row, band.row.withTrim(upper.page, trim.withGroups(groups)));
        DockLayout joined = layout.withRows(band.rows);
        return finish(layouts.with(kind, joined), kind, layout.withRows(rows),
            Spot.of(upper.row, upper.page, group.first(), group.line()));
    }

    /**
     * Whether {@code group} holds too little to stand: a group holds two items, or one item that
     * stands taller than a line or wider than a standard one. One made so is refused; one that
     * items leave until it is so goes by itself ({@link #healed}).
     */
    static boolean tooSmall(@NonNull DockGroup group, @NonNull List<DockItem> items) {
        int held = 0;
        for (DockItem item : items) if (group.holds(item)) held++;
        return held == 0 || (held == 1 && group.lines() < 2 && group.width() <= DockLayout.STANDARD_WIDTH);
    }

    /**
     * Whether {@code divider} stands between two items of {@code items}: one ending at it and one
     * starting at it on its line, nothing across it. One that an item covers, or with free room on
     * either side (its neighbour left or moved), does not.
     */
    static boolean standsBetween(@NonNull DockDivider divider, @NonNull List<DockItem> items) {
        int line = divider.line();
        int cell = divider.cell();
        boolean left = false;
        boolean right = false;
        for (DockItem item : items) {
            if (line < item.line() || line >= item.lineEnd()) continue;
            if (item.first() < cell && item.end() > cell) return false;
            if (item.end() == cell) left = true;
            if (item.first() == cell) right = true;
        }
        return left && right;
    }

    /** Takes apart the group that covers {@code spot}'s cell; what stood on it stays where it is. */
    @NonNull
    public static Result ungroup(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, @Nullable Spot spot) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        DockGroup group = groupAt(layout, spot);
        if (group == null) return Result.refused(DockRefusal.NOT_GROUPED);
        DockRow found = layout.rows().get(spot.row);
        DockTrim trim = found.trim(spot.page);
        List<DockGroup> groups = new ArrayList<>(trim.groups());
        groups.remove(group);
        return finish(layouts, kind, setRow(layout, spot.row, found.withTrim(spot.page, trim.withGroups(groups))), spot);
    }

    /**
     * The item standing right against the one at {@code spot}, on its first line: the one before it
     * ({@code left}) or after it. Null with free room there, or nothing at {@code spot}.
     */
    @Nullable
    public static Spot beside(@Nullable DockLayout layout, @Nullable Spot spot, boolean left) {
        DockRow found = layout == null || spot == null ? null : row(layout, spot.row);
        if (found == null || spot.page < 0 || spot.page >= found.pages().size()) return null;
        DockItem item = found.itemAt(spot.page, spot.line, spot.first);
        if (item == null) return null;
        int cell = left ? item.first() - 1 : item.end();
        if (cell < 0 || cell >= DockLayout.UNITS) return null;
        DockItem next = found.itemAt(spot.page, item.line(), cell);
        return next == null ? null : Spot.of(spot.row, spot.page, next.first(), next.line());
    }

    /**
     * Groups the item at {@code spot} with the one beside it, each bringing the group it stands in;
     * or parts them again, where what is left on either side stays a group while it holds two.
     */
    @NonNull
    public static Result groupWithBeside(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind,
                                         @Nullable Spot spot, boolean left, boolean together) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        Spot beside = beside(layout, spot, left);
        if (beside == null) return Result.refused(DockRefusal.NO_ITEM);
        DockRow found = layout.rows().get(spot.row);
        if (together) {
            DockGroup all = plateOf(found, spot).spanning(plateOf(found, beside));
            return group(layouts, kind, Spot.of(spot.row, spot.page, all.first(), all.line()),
                Spot.of(spot.row, spot.page, all.end() - 1, all.bottom() - 1));
        }
        DockTrim trim = found.trim(spot.page);
        DockGroup plate = trim.groupAt(spot.line, spot.first);
        if (plate == null || !plate.contains(beside.line, beside.first)) return Result.refused(DockRefusal.NOT_GROUPED);
        int cut = Math.max(spot.first, beside.first);
        List<DockItem> items = found.pages().get(spot.page);
        List<DockGroup> groups = new ArrayList<>(trim.groups());
        groups.remove(plate);
        for (DockGroup side : new DockGroup[] {
            new DockGroup(plate.line(), plate.first(), plate.lines(), cut - plate.first()),
            new DockGroup(plate.line(), cut, plate.lines(), plate.end() - cut)}) {
            // An item over the cut, on another line of a tall group, leaves neither side a plate; nor does one left alone.
            DockGroup kept = crosses(items, plate, cut) ? null : side.wrapping(items);
            int held = 0;
            for (DockItem item : items) if (kept != null && kept.holds(item)) held++;
            if (held > 1) groups.add(kept);
        }
        return finish(layouts, kind, setRow(layout, spot.row, found.withTrim(spot.page, trim.withGroups(groups))), spot);
    }

    /** The group at {@code spot}, or the cells of the item there as one. */
    @NonNull
    private static DockGroup plateOf(@NonNull DockRow row, @NonNull Spot spot) {
        DockGroup group = row.trim(spot.page).groupAt(spot.line, spot.first);
        if (group != null) return group;
        DockItem item = row.itemAt(spot.page, spot.line, spot.first);
        return new DockGroup(item.line(), item.first(), item.height(), item.width());
    }

    private static boolean crosses(@NonNull List<DockItem> items, @NonNull DockGroup plate, int cell) {
        for (DockItem item : items) if (plate.holds(item) && item.first() < cell && item.end() > cell) return true;
        return false;
    }

    /** The group covering {@code spot}'s cell, or null. */
    @Nullable
    public static DockGroup groupAt(@Nullable DockLayout layout, @Nullable Spot spot) {
        if (layout == null || spot == null) return null;
        DockRow found = row(layout, spot.row);
        return found == null ? null : found.trim(spot.page).groupAt(spot.line, spot.first);
    }

    /**
     * Moves the group covering {@code spot}'s cell, with every item on it, so that its first cell
     * is {@code toFirst} on line {@code toLine} of row {@code toRow}, on the same page. The cells
     * it lands on must be free (its own count as free) and outside every other group; rows it
     * reaches into become one band with {@code toRow}, as for a tall item.
     */
    @NonNull
    public static Result moveGroup(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, @Nullable Spot spot,
                                   int toRow, int toLine, int toFirst) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        DockGroup group = groupAt(layout, spot);
        if (group == null) return Result.refused(DockRefusal.NOT_GROUPED);
        DockRow target = row(layout, toRow);
        if (target == null || target.holdsOnlyAz()) {
            return Result.refused(target == null ? DockRefusal.NO_ROW : DockRefusal.NO_ROOM_THERE);
        }
        if (toLine < 0 || toLine >= target.lines() || toFirst < 0 || toFirst + group.width() > DockLayout.UNITS) {
            return Result.refused(DockRefusal.NO_ROOM_THERE);
        }
        // The rows under the target that the plate reaches into join it first; the source's place follows.
        int last = toRow;
        int reach = target.lines() - toLine;
        while (reach < group.lines()) {
            last++;
            if (last >= layout.rows().size()) return Result.refused(DockRefusal.NO_ROW_UNDER);
            reach += layout.rows().get(last).lines();
        }
        Band band = band(layout, toRow, last);
        if (band == null) return Result.refused(DockRefusal.ROWS_SHOW_APART);
        int joinedRows = last - toRow;
        int fromRow = spot.row;
        int fromLineShift = 0;
        if (spot.row > toRow && spot.row <= last) {
            fromRow = toRow;
            fromLineShift = band.lineOf(spot.row);
        } else if (spot.row > last) {
            fromRow = spot.row - joinedRows;
        }
        List<DockRow> rows = new ArrayList<>(band.rows);
        DockRow source = rows.get(fromRow);
        DockGroup old = group.at(group.line() + fromLineShift, group.first());
        int page = spot.page;
        int toPage = fromRow == toRow ? page : rows.get(toRow).everyPage() ? 0 : page;
        if (toPage >= rows.get(toRow).pages().size() || (source.everyPage() != rows.get(toRow).everyPage() && page != 0)) {
            return Result.refused(DockRefusal.NO_PAGE);
        }
        DockGroup placed = old.at(toLine, toFirst);
        if (fromRow == toRow && placed.equals(old)) return Result.ok(layouts, spot);
        // Lift the plate and what stands on it.
        List<DockItem> left = new ArrayList<>();
        List<DockItem> carried = new ArrayList<>();
        for (DockItem item : source.pages().get(page)) (old.holds(item) ? carried : left).add(item);
        List<DockGroup> sourceGroups = new ArrayList<>(source.trim(page).groups());
        sourceGroups.remove(old);
        // The dividers between its own items ride on the plate too.
        List<DockDivider> sourceDividers = new ArrayList<>();
        List<DockDivider> riding = new ArrayList<>();
        for (DockDivider divider : source.trim(page).dividers()) {
            boolean inside = divider.line() >= old.line() && divider.line() < old.line() + old.lines()
                && divider.cell() > old.first() && divider.cell() < old.end();
            (inside ? riding : sourceDividers).add(divider);
        }
        source = source.withPage(page, left).withTrim(page,
            source.trim(page).withGroups(sourceGroups).withDividers(sourceDividers));
        // The page it left heals: a divider that stood by a carried item goes with the room it left.
        source = healed(source, page, DockLayout.UNITS);
        rows.set(fromRow, source);
        DockRow onto = rows.get(toRow);
        List<DockItem> there = new ArrayList<>(onto.pages().get(toPage));
        boolean clear = true;
        for (DockItem item : there) clear &= !placed.touches(item);
        for (DockGroup other : onto.trim(toPage).groups()) clear &= !placed.overlaps(other);
        if (!clear) {
            // The others part for the plate as they do for one item.
            DockParting.Body plate = new DockParting.Body(placed.line(), placed.lines(), toFirst, placed.width(),
                placed.width());
            boolean here = fromRow == toRow && page == toPage;
            onto = parted(onto, toPage, there, null, plate, toFirst,
                here ? DockParting.BY_SOURCE : 2 * toFirst + placed.width(), here ? old.first() : -1);
            if (onto == null) return Result.refused(DockRefusal.NO_ROOM_THERE);
            toFirst = plate.first;
            placed = old.at(toLine, toFirst);
            there = new ArrayList<>(onto.pages().get(toPage));
        }
        for (DockItem item : carried) {
            if (item.isBlock() && toPage > 0) return Result.refused(DockRefusal.BLOCK_FIRST_PAGE);
            there.add(item.withLine(item.line() - old.line() + toLine).withFirst(item.first() - old.first() + toFirst));
        }
        List<DockGroup> groups = new ArrayList<>(onto.trim(toPage).groups());
        groups.add(placed);
        List<DockDivider> dividers = new ArrayList<>(onto.trim(toPage).dividers());
        for (DockDivider divider : riding) {
            dividers.add(new DockDivider(divider.line() - old.line() + toLine, divider.cell() - old.first() + toFirst));
        }
        rows.set(toRow, healed(onto.withPage(toPage, there).withTrim(toPage,
            onto.trim(toPage).withGroups(groups).withDividers(dividers)), toPage, DockLayout.UNITS));
        return finish(layouts.with(kind, layout.withRows(band.rows)), kind, layout.withRows(rows),
            Spot.of(toRow, toPage, toFirst, toLine));
    }

    /**
     * Puts a divider on the line before {@code spot}'s cell, on its line of its row and page, or
     * takes away the one that is there.
     */
    @NonNull
    public static Result toggleDivider(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, @Nullable Spot spot) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        DockRow found = spot == null ? null : row(layout, spot.row);
        if (found == null) return Result.refused(DockRefusal.NO_ROW);
        if (found.holdsOnlyAz()) return Result.refused(DockRefusal.NO_DIVIDER_THERE);
        if (spot.page < 0 || spot.page >= found.pages().size()) return Result.refused(DockRefusal.NO_PAGE);
        if (spot.line < 0 || spot.line >= found.lines() || spot.first < 1 || spot.first >= DockLayout.UNITS) {
            return Result.refused(DockRefusal.NO_DIVIDER_THERE);
        }
        // Inside one item there is no line to stand on.
        DockItem left = found.itemAt(spot.page, spot.line, spot.first - 1);
        if (left != null && left == found.itemAt(spot.page, spot.line, spot.first)) return Result.refused(DockRefusal.NO_DIVIDER_THERE);
        DockTrim trim = found.trim(spot.page);
        List<DockDivider> dividers = new ArrayList<>(trim.dividers());
        DockDivider divider = new DockDivider(spot.line, spot.first);
        if (!dividers.remove(divider)) {
            if (!standsBetween(divider, found.pages().get(spot.page))) return Result.refused(DockRefusal.NO_DIVIDER_THERE);
            dividers.add(divider);
        }
        return finish(layouts, kind, setRow(layout, spot.row, found.withTrim(spot.page, trim.withDividers(dividers))), spot);
    }

    /** Rows {@code from} to {@code to} of a layout as one band at index {@code from}, and the rows that makes. */
    private static final class Band {
        @NonNull final List<DockRow> rows;
        @NonNull final DockRow row;
        /** The first line in the band of each row joined, counted from {@code from}. */
        @NonNull private final int[] mLines;
        private final int mFrom;

        Band(@NonNull List<DockRow> rows, @NonNull DockRow row, int from, @NonNull int[] lines) {
            this.rows = rows;
            this.row = row;
            mFrom = from;
            mLines = lines;
        }

        int lineOf(int row) {
            return mLines[row - mFrom];
        }
    }

    /**
     * Rows {@code from} to {@code to} joined into one band, as a tall item joins them: only rows
     * that show and turn alike, an empty one taking its neighbour's turning. Null when a row is
     * missing or they cannot be one band (the top row and the A-Z strip never join).
     */
    @Nullable
    private static Band band(@NonNull DockLayout layout, int from, int to) {
        if (from < 0 || to < from || to >= layout.rows().size()) return null;
        List<DockRow> rows = new ArrayList<>(layout.rows());
        DockRow band = rows.get(from);
        int[] lines = new int[to - from + 1];
        if (to > from && (band.isTop() || band.holdsOnlyAz())) return null;
        for (int r = from + 1; r <= to; r++) {
            DockRow under = rows.get(from + 1);
            if (under.isTop() || under.holdsOnlyAz() || under.show() != band.show()) return null;
            if (!band.joinsWith(under)) {
                if (band.isEmpty() && !band.hasTrim()) band = band.withEveryPage(under.everyPage());
                else if (!(under.isEmpty() && !under.hasTrim())) return null;
            }
            lines[r - from] = band.lines();
            band = band.joinedWith(rows.remove(from + 1));
        }
        rows.set(from, band);
        return new Band(rows, band, from, lines);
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
        if (button == null) return Result.refused(DockRefusal.NO_LAYOUT);
        DockLayout layout = layouts.of(kind);
        int at = indexOf(layout, spot);
        if (at < 0) return Result.refused(DockRefusal.NO_ITEM);
        List<DockItem> items = new ArrayList<>(pageOf(layout, spot.row, spot.page));
        DockItem old = items.get(at);
        if (old.isBlock()) return Result.refused(DockRefusal.BLOCK_TAP);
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
        if ((button == null) == (block == null)) return Result.refused(DockRefusal.NO_LAYOUT);
        DockLayout layout = layouts.of(kind);
        int at = indexOf(layout, spot);
        if (at < 0) return Result.refused(DockRefusal.NO_ITEM);
        List<DockItem> items = new ArrayList<>(pageOf(layout, spot.row, spot.page));
        DockItem old = items.get(at);
        if (button != null && !old.isBlock()) return setButton(layouts, kind, Spot.at(spot.row, spot.page, old), button);
        if (block != null && spot.page > 0) return Result.refused(DockRefusal.BLOCK_FIRST_PAGE);
        if (block == DockBlock.AZ) {
            // Replacing the A-Z with itself is no second one: the guard sees the layout without it.
            List<DockItem> rest = new ArrayList<>(items);
            rest.remove(at);
            DockLayouts without = old.block() == DockBlock.AZ
                ? layouts.with(kind, setPage(layout, spot.row, spot.page, rest)) : layouts;
            Result azGuard = azGuard(without, kind, spot.row, DockItem.block(block, 0, block.leastWidth()));
            if (azGuard != null) return azGuard;
        }
        DockLayouts base = layouts;
        DockItem template;
        if (button != null) {
            DockButtonNaming.Named named = DockButtonNaming.named(layouts, button);
            base = named.layouts;
            // Only a block gets here: its width carries over, up to what a button takes in a block's place.
            template = DockItem.button(named.button, 0, Math.min(old.width(), REPLACING_BUTTON_MAX_WIDTH));
        } else {
            int width = Math.max(block.leastWidth(), old.width());
            template = DockItem.added(block, 0, width);
        }
        int first = Math.max(0, Math.min(old.first(), DockLayout.UNITS - template.width()));
        DockItem placed = template.withFirst(first).withLine(old.line());
        items.remove(at);
        if (placed.end() > DockLayout.UNITS || !DockCells.fits(items, placed, null)) return Result.refused(DockRefusal.NO_ROOM_THERE);
        items.add(placed);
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
        if (afterRow < -1 || afterRow >= layout.rows().size() || show == null) return Result.refused(DockRefusal.NO_ROW);
        List<DockRow> rows = new ArrayList<>(layout.rows());
        rows.add(afterRow + 1, DockRow.of(show, false, Collections.<DockItem>emptyList()));
        return finish(layouts, kind, layout.withRows(rows), Spot.of(afterRow + 1, 0, 0));
    }

    /** In place of a row's index: the place for a new line under the top row's last ({@link #addRowBefore}, {@link #moveToNewRow}). */
    public static final int UNDER_TOP = -2;

    /** Whether the top bar takes a line more under its last one ({@link StatusItems#takesLine}). */
    public static boolean takesTopLine(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind) {
        return guard(layouts, kind) == null && StatusItems.takesLine(layouts.of(kind));
    }

    /** The first line on top that waits empty for its first item, below or over others; null with none. */
    @Nullable
    public static Spot waitingTopLine(@NonNull DockLayout layout) {
        int top = StatusItems.topIndex(layout);
        if (top < 0 || layout.rows().get(top).isEmpty()) return null;
        for (int line = 0; line < layout.rows().get(top).lines(); line++) {
            if (layout.rows().get(top).lineIsEmpty(line)) return Spot.of(top, 0, 0, line);
        }
        return null;
    }

    /** {@code layout} without the lines on top that still wait empty: what leaving Edit Dock keeps. The same layout with none. */
    @NonNull
    public static DockLayout withoutWaitingTopLines(@NonNull DockLayout layout) {
        for (Spot waiting = waitingTopLine(layout); waiting != null; waiting = waitingTopLine(layout)) {
            DockRow row = layout.rows().get(waiting.row);
            DockRow less = row.withoutLine(waiting.line);
            if (less == row) break;
            layout = setRow(layout, waiting.row, less);
        }
        return layout;
    }

    /** {@code lines} empty lines under the top row's last; the spot is the first of them. */
    @NonNull
    private static Result addTopLines(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, int lines) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        int top = StatusItems.topIndex(layout);
        if (top < 0) return Result.refused(DockRefusal.NO_ROW);
        DockRow row = layout.rows().get(top);
        return check(layouts.with(kind, setRow(layout, top, row.withLines(row.lines() + Math.max(1, lines)))),
            Spot.of(top, 0, 0, row.lines()));
    }

    /**
     * An empty row before row {@code before}, {@code lines} lines tall and with pages up to {@code page}:
     * what a place between the rows makes. The rows from {@code before} on are one further down after it.
     * {@link #UNDER_TOP} makes the lines under the top row's last instead, and no row moves.
     */
    @NonNull
    public static Result addRowBefore(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, int before,
                                      @Nullable DockRow.Show show, int lines, int page) {
        if (before == UNDER_TOP) return addTopLines(layouts, kind, lines);
        Result made = addRow(layouts, kind, before - 1, show);
        if (!made.isOk()) return made;
        DockLayout layout = made.layouts().of(kind);
        List<DockRow> rows = new ArrayList<>(layout.rows());
        DockRow row = rows.get(before).withLines(Math.max(1, lines));
        while (row.pageCount() <= page) row = row.withPage(row.pageCount(), Collections.<DockItem>emptyList());
        rows.set(before, row);
        return check(made.layouts().with(kind, layout.withRows(rows)), Spot.of(before, page, 0));
    }

    /** Whether {@code kind}'s Dock can be changed and takes a row more: the places between its rows then show. */
    public static boolean takesRow(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind) {
        return guard(layouts, kind) == null && DockLimits.takesRow(layouts.of(kind));
    }

    /**
     * Moves the item at {@code spot}, or with {@code group} the whole group there, into a row of its own
     * made before row {@code before}, its first unit at {@code toFirst}. The new row shows when the old one
     * does and turns as it does; one from a row shown always settles for the keyboard down where no row more
     * fits while typing. A row left empty goes in the same step.
     */
    @NonNull
    public static Result moveToNewRow(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind,
                                      @Nullable Spot spot, boolean group, int before, int toFirst) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        int at = indexOf(layout, spot);
        DockGroup plate = group ? groupAt(layout, spot) : null;
        if (group ? plate == null : at < 0) return Result.refused(DockRefusal.NO_ITEM);
        DockItem item = group ? null : pageOf(layout, spot.row, spot.page).get(at);
        DockRow from = layout.rows().get(spot.row);
        int lines = group ? plate.lines() : item.height();
        if (before == UNDER_TOP) {
            Result made = addTopLines(layouts, kind, lines);
            if (!made.isOk()) return made;
            Spot at0 = made.spot();
            Result moved = group ? moveGroup(made.layouts(), kind, spot, at0.row, at0.line, toFirst)
                : move(made.layouts(), kind, spot, at0.row, 0, toFirst, at0.line);
            return withoutEmptied(moved, made.layouts(), kind);
        }
        if (!from.isTop() && standsAlone(from, spot.page, plate, item)) {
            // Alone in its row, the row itself moves: it keeps all it is set to, and no row is made.
            int to = before > spot.row ? before - 1 : before;
            Result moved = to == spot.row ? Result.ok(layouts, null) : moveRow(layouts, kind, spot.row, to);
            if (!moved.isOk()) return moved;
            Spot there = spot.withRow(to);
            return group ? moveGroup(moved.layouts(), kind, there, to, plate.line(), toFirst)
                : move(moved.layouts(), kind, there, to, spot.page, toFirst, item.line());
        }
        boolean always = from.isTop() || from.show() == DockRow.Show.ALWAYS;
        Result made = addRowBefore(layouts, kind, before, always ? DockRow.Show.ALWAYS : from.show(), lines, spot.page);
        if (!made.isOk() && always) {
            made = addRowBefore(layouts, kind, before, DockRow.Show.KEYBOARD_DOWN, lines, spot.page);
        }
        // What stood on every page stands on every page again.
        if (made.isOk() && !from.isTop() && (from.everyPage() || from.holdsBlock())) made = setEveryPage(made.layouts(), kind, before, true);
        if (!made.isOk()) return made;
        Spot source = spot.row >= before ? spot.withRow(spot.row + 1) : spot;
        Result moved = group ? moveGroup(made.layouts(), kind, source, before, 0, toFirst)
            : move(made.layouts(), kind, source, before, spot.page, toFirst, 0);
        return withoutEmptied(moved, made.layouts(), kind);
    }

    /** Whether {@code row} holds nothing but {@code item}, or what stands on {@code plate}, and is no taller. */
    private static boolean standsAlone(@NonNull DockRow row, int page, @Nullable DockGroup plate, @Nullable DockItem item) {
        if (row.lines() != (plate != null ? plate.lines() : item.height())) return false;
        for (int p = 0; p < row.pageCount(); p++) {
            for (DockItem each : row.itemsOf(p)) {
                if (p != page || (plate != null ? !plate.holds(each) : !each.equals(item))) return false;
            }
        }
        return true;
    }

    /**
     * {@code step} without the rows it left empty: those empty now that were not waiting empty in
     * {@code before}, except the top row and the last row the Dock has. Rows are told by their lines:
     * a step joins and parts rows, so their numbers change, but it keeps every line in its order. A row
     * it adds goes on top; one made anywhere else is in {@code before} too. The top row stays, without the
     * lines it was left empty on.
     */
    @NonNull
    public static Result withoutEmptied(@NonNull Result step, @NonNull DockLayouts before, @NonNull DockLayoutKind kind) {
        if (!step.isOk()) return step;
        List<Boolean> waiting = new ArrayList<>();
        for (DockRow row : before.of(kind).rows()) {
            for (int line = 0; line < row.lines(); line++) waiting.add(row.isTop() ? row.lineIsEmpty(line) : row.isEmpty());
        }
        List<DockRow> rows = step.layouts().of(kind).rows();
        // From the last line up, so a row taken out moves none still to come.
        int end = waiting.size();
        for (int r = rows.size() - 1; r >= 0; r--) {
            DockRow row = rows.get(r);
            int first = end - row.lines();
            boolean waited = first >= 0 && !waiting.subList(first, end).contains(false);
            if (row.isTop()) step = withoutTopLines(step, kind, r, first, waiting);
            else if (row.isEmpty() && !waited) step = withoutRow(step, kind, r);
            end = Math.max(0, first);
        }
        return step;
    }

    /** {@code step} without the lines of its top row {@code top} that are empty and did not wait so: {@code waiting} from {@code from} on. */
    @NonNull
    private static Result withoutTopLines(@NonNull Result step, @NonNull DockLayoutKind kind, int top, int from,
                                          @NonNull List<Boolean> waiting) {
        DockLayout layout = step.layouts().of(kind);
        DockRow row = layout.rows().get(top);
        Spot spot = step.spot();
        for (int line = row.lines() - 1; line >= 0; line--) {
            boolean waited = from + line >= 0 && from + line < waiting.size() && waiting.get(from + line);
            if (waited || !row.lineIsEmpty(line)) continue;
            DockRow less = row.withoutLine(line);
            if (less == row) continue;
            row = less;
            if (spot != null && spot.row == top && spot.line > line) spot = Spot.of(top, spot.page, spot.first, spot.line - 1);
        }
        return row == layout.rows().get(top) ? step
            : Result.ok(step.layouts().with(kind, setRow(layout, top, row)), spot);
    }

    /** {@code step} without row {@code row}; the step itself while no other row stands on the board. */
    @NonNull
    private static Result withoutRow(@NonNull Result step, @NonNull DockLayoutKind kind, int row) {
        DockLayout layout = step.layouts().of(kind);
        int others = 0;
        for (int r = 0; r < layout.rows().size(); r++) {
            DockRow each = layout.rows().get(r);
            if (r != row && !each.isTop() && layout.standsOnBoard(each)) others++;
        }
        if (others == 0) return step;
        Result gone = removeRow(step.layouts(), kind, row);
        Spot spot = step.spot();
        return !gone.isOk() ? step
            : Result.ok(gone.layouts(), spot == null || spot.row < row ? spot : spot.withRow(spot.row - 1));
    }

    @NonNull
    public static Result removeRow(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, int row) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        if (row(layout, row) == null) return Result.refused(DockRefusal.NO_ROW);
        List<DockRow> rows = new ArrayList<>(layout.rows());
        // A layout always holds its top row: removing it leaves nothing on top.
        if (rows.get(row).isTop()) rows.set(row, DockRow.of(DockRow.Show.TOP, false, Collections.<DockItem>emptyList()));
        else rows.remove(row);
        return finish(layouts, kind, layout.withRows(rows), null);
    }

    /** Moves row {@code from} so it is row {@code to} (both indexes of the rows now). */
    @NonNull
    public static Result moveRow(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, int from, int to) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        if (row(layout, from) == null || row(layout, to) == null) return Result.refused(DockRefusal.NO_ROW);
        if (from == to) return Result.ok(layouts, null);
        if (layout.rows().get(to).isTop()) return toTop(layouts, kind, layout, from, null);
        if (layout.rows().get(from).isTop()) return fromTop(layouts, kind, layout, to, null);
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
        if (found == null || show == null) return Result.refused(DockRefusal.NO_ROW);
        if (found.show() == show) return Result.ok(layouts, null);
        // On top is a place, not a keyboard state: a row goes up, or comes down to the Dock's end.
        if (show == DockRow.Show.TOP) return toTop(layouts, kind, layout, row, null);
        if (found.isTop()) return fromTop(layouts, kind, layout, dockEnd(layout), show);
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
        if (found == null) return Result.refused(DockRefusal.NO_ROW);
        if (found.isTop()) return Result.refused(DockRefusal.TOP_ONE_PAGE);
        return finish(layouts, kind, setRow(layout, row, found.withEveryPage(everyPage)), null);
    }

    /**
     * Row {@code from} of the Dock goes on top, whole, with its groups and dividers, under the lines
     * that stand there; refused with no lines left for it ({@link StatusItems#MAX_TOP_LINES}). Only a
     * row on one page fits there.
     */
    @NonNull
    private static Result toTop(@NonNull DockLayouts layouts, @NonNull DockLayoutKind kind, @NonNull DockLayout layout,
                                int from, @Nullable Spot spot) {
        DockRow up = layout.rows().get(from);
        if (up.holds(DockBlock.AZ)) return Result.refused(DockRefusal.AZ_NOT_ON_TOP);
        if (!StatusItems.fitsTop(up)) return Result.refused(DockRefusal.TOO_BIG_FOR_TOP);
        int top = StatusItems.topIndex(layout);
        List<DockRow> rows = new ArrayList<>(layout.rows());
        DockRow stood = top < 0 || isBare(rows.get(top)) ? null : rows.get(top);
        if (stood != null && stood.lines() + up.lines() > StatusItems.MAX_TOP_LINES) {
            return Result.refused(DockRefusal.BAD_TOP_ROW);
        }
        if (top >= 0) rows.remove(top);
        rows.remove(from);
        // The top row is held last (StatusItems.withTopRow).
        DockRow goes = up.withShow(DockRow.Show.TOP).withEveryPage(false);
        rows.add(stood != null ? stood.joinedWith(goes) : goes);
        return check(layouts.with(kind, layout.withRows(rows)), spot);
    }

    /**
     * The top row comes down into the Dock as row {@code to} and on, a row for each line nothing stands across (showing {@code show}, or in both
     * keyboard states), and the top is left empty. An empty top row has nothing to bring down.
     */
    @NonNull
    private static Result fromTop(@NonNull DockLayouts layouts, @NonNull DockLayoutKind kind, @NonNull DockLayout layout,
                                  int to, @Nullable DockRow.Show show) {
        int top = StatusItems.topIndex(layout);
        DockRow row = layout.rows().get(top);
        if (isBare(row)) return Result.refused(DockRefusal.NO_ITEM);
        List<DockRow> rows = new ArrayList<>(layout.rows());
        rows.remove(top);
        rows.addAll(Math.min(to, rows.size()), row.withShow(show == null ? DockRow.Show.ALWAYS : show).splitAtOpenLines());
        rows.add(DockRow.of(DockRow.Show.TOP, false, Collections.<DockItem>emptyList()));
        return check(layouts.with(kind, layout.withRows(rows)), null);
    }

    /**
     * Where each row index of {@code layout} goes when {@link #moveRow} moves row {@code from} to
     * {@code to} (-1: gone), so a selection follows its row. A row moved on top joins the top row.
     */
    @NonNull
    public static java.util.function.IntUnaryOperator rowsAfterMove(@NonNull DockLayout layout, int from, int to) {
        int size = layout.rows().size();
        if (from < 0 || to < 0 || from >= size || to >= size || from == to) return row -> row;
        if (layout.rows().get(to).isTop()) return rowsAfterTop(layout, from);
        if (layout.rows().get(from).isTop()) return rowsAfterDown(layout, to);
        return row -> {
            if (row == from) return to;
            if (from < to && row > from && row <= to) return row - 1;
            if (from > to && row >= to && row < from) return row + 1;
            return row;
        };
    }

    /** Where each row index goes when {@link #setShow} gives row {@code row} {@code show} (-1: gone). */
    @NonNull
    public static java.util.function.IntUnaryOperator rowsAfterShow(@NonNull DockLayout layout, int row,
                                                                     @NonNull DockRow.Show show) {
        if (row < 0 || row >= layout.rows().size() || layout.rows().get(row).show() == show) return r -> r;
        if (show == DockRow.Show.TOP) return rowsAfterTop(layout, row);
        if (layout.rows().get(row).isTop()) return rowsAfterDown(layout, dockEnd(layout));
        return r -> r;
    }

    /** {@link #toTop}'s indexes: the row goes into the top row, held last. */
    @NonNull
    private static java.util.function.IntUnaryOperator rowsAfterTop(@NonNull DockLayout layout, int from) {
        int top = StatusItems.topIndex(layout);
        int last = layout.rows().size() - 1;
        boolean bare = top >= 0 && isBare(layout.rows().get(top));
        return row -> {
            if (row == from) return top >= 0 ? last - 1 : last;
            if (row == top) return bare ? -1 : last - 1;
            int shift = (row > from ? 1 : 0) + (top >= 0 && row > top ? 1 : 0);
            return row - shift;
        };
    }

    /** {@link #fromTop}'s indexes: the top row lands at {@code to}, and a new empty top row goes last. */
    @NonNull
    private static java.util.function.IntUnaryOperator rowsAfterDown(@NonNull DockLayout layout, int to) {
        int top = StatusItems.topIndex(layout);
        int at = Math.min(to, layout.rows().size() - 1);
        int parts = layout.rows().get(top).splitAtOpenLines().size();
        return row -> {
            if (row == top) return at;
            int left = row > top ? row - 1 : row;
            return left >= at ? left + parts : left;
        };
    }

    /**
     * Where a row coming down from the top lands: after the Dock's last row, the A-Z strip
     * included, so it never comes between the Apps row and its strip ({@link #hasAzStrip}).
     */
    private static int dockEnd(@NonNull DockLayout layout) {
        List<DockRow> rows = layout.rows();
        int end = 0;
        for (int i = 0; i < rows.size(); i++) if (!rows.get(i).isTop()) end = i + 1;
        return end;
    }

    /** A row with nothing in it: no item and no group or divider. */
    private static boolean isBare(@NonNull DockRow row) {
        return row.isEmpty() && !row.hasTrim();
    }

    /**
     * Whether the layout holds the A-Z anywhere: a row of its own, an item beside others, or the
     * side row. The Apps row's A–Z option reads this, so it is on wherever the letters stand.
     */
    public static boolean hasAzStrip(@NonNull DockLayout layout, int appsRow) {
        if (appsRow < 0) return false;
        for (DockRow row : layout.rows()) if (row.holds(DockBlock.AZ)) return true;
        return false;
    }

    /**
     * The Apps row's A–Z option: on puts an A-Z strip right under row {@code appsRow}, shown as
     * that row is, and is a no-op when the layout already holds one anywhere (one A-Z per layout);
     * off takes every A-Z in the layout away. Refused when the row holds no Pinned apps.
     */
    @NonNull
    public static Result setAzStrip(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, int appsRow,
                                    boolean on) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        DockRow apps = row(layout, appsRow);
        if (apps == null || !apps.holds(DockBlock.PINNED_APPS)) return Result.refused(DockRefusal.NO_ROW);
        if (hasAzStrip(layout, appsRow) == on) return Result.ok(layouts, null);
        List<DockRow> rows = new ArrayList<>(layout.rows());
        if (on) {
            rows.add(appsRow + 1, DockRow.of(apps.show(), true,
                Collections.singletonList(DockItem.block(DockBlock.AZ, 0, DockLayout.UNITS))));
        } else {
            for (int i = rows.size() - 1; i >= 0; i--) {
                DockRow row = rows.get(i);
                if (!row.holds(DockBlock.AZ)) continue;
                if (row.holdsOnlyAz()) {
                    rows.remove(i);
                    continue;
                }
                DockRow kept = row;
                for (int page = 0; page < row.pageCount(); page++) {
                    List<DockItem> items = new ArrayList<>(row.itemsOf(page));
                    boolean changed = false;
                    for (int k = items.size() - 1; k >= 0; k--) {
                        if (items.get(k).block() == DockBlock.AZ) {
                            items.remove(k);
                            changed = true;
                        }
                    }
                    if (changed) kept = healed(kept.withPage(page, items), page, DockLayout.UNITS);
                }
                rows.set(i, kept);
            }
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
        if (found == null) return Result.refused(DockRefusal.NO_ROW);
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
        if (found == null) return Result.refused(DockRefusal.NO_ROW);
        if (page < 0 || page >= found.pages().size()) return Result.refused(DockRefusal.NO_PAGE);
        if (found.pages().size() < 2) return Result.refused(DockRefusal.ONE_PAGE);
        return finish(layouts, kind, setRow(layout, row, found.withoutPage(page)), null);
    }

    // ----------------------------------------------------------------------------------------
    // The layout
    // ----------------------------------------------------------------------------------------

    /** The Dock keeps its keyboard-down rows while a keyboard is up ({@link DockLayout#steady}), or swaps again. */
    @NonNull
    public static Result setSteady(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, boolean steady) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        return finish(layouts, kind, layouts.of(kind).withSteady(steady), null);
    }

    /** The Pinned apps item's Reflection and Background switches of {@code kind}'s layout. */
    @NonNull
    public static Result setPinnedLook(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind,
                                       @NonNull PinnedLook look) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        return finish(layouts, kind, layouts.of(kind).withLook(look), null);
    }

    /** Which apps {@code kind}'s Frequent apps item shows; the layout's usual is kept as no choice. */
    @NonNull
    public static Result setFrequentShow(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind,
                                         @NonNull FrequentShow show) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        boolean usual = show == FrequentShow.usual(kind);
        return finish(layouts, kind, layouts.of(kind).withFrequent(usual ? null : show), null);
    }

    /**
     * The frequent apps become the last page of the Apps item at {@code apps}. An item of their own at
     * {@code from} goes into it, and the Apps item takes its room where the two touched; null for one from
     * the list. The result's spot is the Apps item's.
     */
    @NonNull
    public static Result frequentInto(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, @Nullable Spot from,
                                      @Nullable Spot apps) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        int at = indexOf(layout, apps);
        DockItem onto = at < 0 ? null : pageOf(layout, apps.row, apps.page).get(at);
        if (onto == null || onto.block() != DockBlock.PINNED_APPS) return Result.refused(DockRefusal.NO_ITEM);
        if (layout.rows().get(apps.row).isTop()) return Result.refused(DockRefusal.NO_ROOM_THERE);
        DockItem now = onto.withFrequentPage(true);
        if (from != null) {
            int own = indexOf(layout, from);
            DockItem gone = own < 0 ? null : pageOf(layout, from.row, from.page).get(own);
            if (gone == null || gone.block() != DockBlock.FREQUENT_APPS) return Result.refused(DockRefusal.NO_ITEM);
            List<DockItem> left = new ArrayList<>(pageOf(layout, from.row, from.page));
            left.remove(own);
            layout = setPage(layout, from.row, from.page, left);
            boolean beside = from.row == apps.row && from.page == apps.page && gone.line() == onto.line()
                && gone.height() == onto.height() && (gone.end() == onto.first() || gone.first() == onto.end());
            if (beside) now = now.withFirst(Math.min(onto.first(), gone.first())).withWidth(onto.width() + gone.width());
        }
        List<DockItem> items = new ArrayList<>(pageOf(layout, apps.row, apps.page));
        items.set(items.indexOf(onto), now);
        return finish(layouts, kind, setPage(layout, apps.row, apps.page, items), Spot.at(apps.row, apps.page, now));
    }

    /**
     * Gives the Apps item at {@code spot} its page of the frequent apps, or takes it away. Given, an item of
     * their own in this Dock goes into it ({@link #frequentInto}), since the Dock shows them once.
     */
    @NonNull
    public static Result setFrequentPage(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind, @Nullable Spot spot,
                                         boolean on) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        if (on) return frequentInto(layouts, kind, spotOf(layout, DockBlock.FREQUENT_APPS), spot);
        int at = indexOf(layout, spot);
        if (at < 0) return Result.refused(DockRefusal.NO_ITEM);
        List<DockItem> items = new ArrayList<>(pageOf(layout, spot.row, spot.page));
        items.set(at, items.get(at).withFrequentPage(false));
        return finish(layouts, kind, setPage(layout, spot.row, spot.page, items), spot);
    }

    /** Where the first {@code block} of {@code layout} stands; null without one. */
    @Nullable
    private static Spot spotOf(@NonNull DockLayout layout, @NonNull DockBlock block) {
        for (int row = 0; row < layout.rows().size(); row++) {
            List<List<DockItem>> pages = layout.rows().get(row).pages();
            for (int page = 0; page < pages.size(); page++) {
                for (DockItem item : pages.get(page)) if (item.block() == block) return Spot.at(row, page, item);
            }
        }
        return null;
    }

    /** How the Now playing item at {@code spot} looks and behaves. */
    @NonNull
    public static Result setMediaLook(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind,
                                      @Nullable Spot spot, @NonNull MediaLook look) {
        Result guard = guard(layouts, kind);
        if (guard != null) return guard;
        DockLayout layout = layouts.of(kind);
        int at = indexOf(layout, spot);
        if (at < 0) return Result.refused(DockRefusal.NO_ITEM);
        List<DockItem> items = new ArrayList<>(pageOf(layout, spot.row, spot.page));
        items.set(at, items.get(at).withMedia(look));
        return finish(layouts, kind, setPage(layout, spot.row, spot.page, items), spot);
    }

    /** Linux apps follows Terminal's arrangement again; its own is dropped. */
    @NonNull
    public static Result link(@Nullable DockLayouts layouts) {
        if (layouts == null) return Result.refused(DockRefusal.NO_LAYOUT);
        if (layouts.isLinked()) return Result.refused(DockRefusal.ALREADY_LINKED);
        return Result.ok(layouts.link(), null);
    }

    /** Linux apps gets a copy of Terminal's arrangement to change on its own. */
    @NonNull
    public static Result unlink(@Nullable DockLayouts layouts) {
        if (layouts == null) return Result.refused(DockRefusal.NO_LAYOUT);
        if (!layouts.isLinked()) return Result.refused(DockRefusal.ALREADY_OWN);
        return Result.ok(layouts.split(), null);
    }

    /**
     * {@code kind}'s layout back to {@code shipped}'s (Linux apps linked again when shipped is
     * linked). Named buttons already defined stay, as spare definitions.
     */
    @NonNull
    public static Result reset(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind,
                               @Nullable DockLayouts shipped) {
        if (layouts == null || kind == null || shipped == null) return Result.refused(DockRefusal.NO_LAYOUT);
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
        return block.title();
    }

    @Nullable
    private static Result guard(@Nullable DockLayouts layouts, @Nullable DockLayoutKind kind) {
        if (layouts == null || kind == null) return Result.refused(DockRefusal.NO_LAYOUT);
        if (kind == DockLayoutKind.LINUX_APPS && layouts.isLinked()) return Result.refused(DockRefusal.LINKED);
        return null;
    }

    @NonNull
    private static Result finish(@NonNull DockLayouts base, @NonNull DockLayoutKind kind, @NonNull DockLayout next,
                                 @Nullable Spot spot) {
        // One rule for every edit (add, drop, move, swap, resize, group): a block makes its row stay on every
        // page, so no block may sit on a page after the first. Checked on the layout the edit would produce,
        // and only when it is the edit that breaks it, so a Dock already carrying one can still be mended.
        if (blocksAfterFirstPage(next) > blocksAfterFirstPage(base.of(kind))) return Result.refused(DockRefusal.BLOCK_FIRST_PAGE);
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
        if (problem.isProblem()) {
            // The A-Z on top is named as that, not as the top row's general shape.
            if (problem.reason() == DockLimits.Reason.BAD_TOP_ROW && problem.layout() != null
                && problem.row() >= 0 && problem.row() < next.of(problem.layout()).rows().size()
                && next.of(problem.layout()).rows().get(problem.row()).holds(DockBlock.AZ)) {
                return Result.refused(DockRefusal.AZ_NOT_ON_TOP);
            }
            return Result.refused(problem.refusal(), problem.args());
        }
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
        return setRow(layout, row, healed(layout.rows().get(row).withPage(page, items), page, DockLayout.UNITS));
    }

    /**
     * {@code row} with the groups of {@code page} made whole again after its items changed: a group
     * an item now stands half on grows to hold it, and is taken apart when it cannot (it would
     * leave the row or run into another group). Growing an item past its plate's edge widens the
     * plate. Then each plate wraps what stands on it and no more, so it follows its items (the
     * developer, 2026-12-12): nudged aside, they take the plate with them.
     */
    @NonNull
    public static DockRow healed(@NonNull DockRow row, int page, int cells) {
        List<DockItem> items = row.pages().get(page);
        // A divider goes when it no longer stands between two items: one now covers it, or the
        // item beside it left (the developer, 2026-12-11).
        List<DockDivider> dividers = new ArrayList<>();
        for (DockDivider divider : row.trim(page).dividers()) {
            if (standsBetween(divider, items)) dividers.add(divider);
        }
        if (dividers.size() != row.trim(page).dividers().size()) row = row.withTrim(page, row.trim(page).withDividers(dividers));
        DockTrim trim = row.trim(page);
        if (trim.groups().isEmpty()) return row;
        List<DockGroup> groups = new ArrayList<>(trim.groups());
        boolean changed = false;
        for (int g = 0; g < groups.size(); g++) {
            DockGroup group = groups.get(g);
            DockGroup grown = group;
            // Each pass takes in at least one more item, so the passes end with the items.
            for (int pass = 0; pass <= items.size(); pass++) {
                DockGroup before = grown;
                for (DockItem item : items) if (grown.touches(item) && !grown.holds(item)) grown = grown.grownOver(item);
                if (grown.equals(before)) break;
            }
            DockGroup wrapped = grown.wrapping(items);
            if (wrapped != null) grown = wrapped;
            if (grown.equals(group)) continue;
            changed = true;
            boolean fits = grown.line() >= 0 && grown.first() >= 0 && grown.bottom() <= row.lines() && grown.end() <= cells;
            for (int o = 0; fits && o < groups.size(); o++) {
                if (o != g && groups.get(o) != null && groups.get(o).overlaps(grown)) fits = false;
            }
            groups.set(g, fits ? grown : null);
        }
        // A group its items left until it holds too little goes by itself (the developer, 2026-12-11).
        for (int g = 0; g < groups.size(); g++) {
            if (groups.get(g) != null && tooSmall(groups.get(g), items)) {
                groups.set(g, null);
                changed = true;
            }
        }
        if (!changed) return row;
        List<DockGroup> kept = new ArrayList<>();
        for (DockGroup group : groups) if (group != null) kept.add(group);
        return row.withTrim(page, trim.withGroups(kept));
    }
}
