package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * One row of a {@link DockLayout}: pages of placed items, when it shows, whether it stays when
 * the page turns, and its height in lines. Immutable. Page 1 is always there; a row built with no
 * page gets one empty page.
 *
 * <p>A row is a band of {@link #lines()} lines (spec "Rows × columns and tall items"): the user sees
 * each line as a row of the grid, and an item may be several lines tall. Show, every page and the
 * pages belong to the band, so a tall item never straddles lines that show or turn differently.
 *
 * <p>Each page is kept sorted by line, then first cell, and wears its own groups and dividers
 * ({@link DockTrim}), so two arrangements that look alike are equal and a row reads back from its line.
 * Pages are 0-based here ({@code .page.2} in a line is index 1).
 */
public final class DockRow {

    /** When a row shows. */
    public enum Show {
        /** In both keyboard states. */
        ALWAYS,
        /** With the keyboard down (a hardware keyboard counts as down). */
        KEYBOARD_DOWN,
        /** While typing, with the launcher keyboard or the phone's own. */
        TYPING,
        /**
         * Never in the Dock: this is the top row, drawn at the top of the screen. It holds status
         * items only, on one line and one page, and a layout has at most one ({@link StatusItems}).
         */
        TOP,
        /**
         * Never in the Dock: the A-Z strip's row, standing on Home's left edge. Only the strip's
         * row may stand here, and a layout has at most one such row ({@link #isSide()}).
         */
        LEFT,
        /** {@link #LEFT}, on Home's right edge. */
        RIGHT
    }

    private static final Comparator<DockItem> BY_FIRST_CELL = new Comparator<DockItem>() {
        @Override
        public int compare(DockItem a, DockItem b) {
            int byLine = Integer.compare(a.line(), b.line());
            return byLine != 0 ? byLine : Integer.compare(a.first(), b.first());
        }
    };

    private final List<List<DockItem>> mPages;
    /** One per page: the page's groups and dividers. */
    private final List<DockTrim> mTrims;
    private final Show mShow;
    private final boolean mEveryPage;
    private final int mLines;

    /**
     * A new row one line tall. An existing row is rebuilt through its {@code with...} methods
     * ({@link #withPages}, {@link #withPage}), which keep its height in lines.
     */
    public DockRow(@NonNull List<List<DockItem>> pages, @NonNull Show show, boolean everyPage) {
        this(pages, show, everyPage, 1);
    }

    public DockRow(@NonNull List<List<DockItem>> pages, @NonNull Show show, boolean everyPage, int lines) {
        this(pages, Collections.<DockTrim>emptyList(), show, everyPage, lines);
    }

    /**
     * {@code trims} holds each page's groups and dividers, page by page; a page past its end has
     * none. An item that still carries a pill number (the saved format before groups) gives its
     * pill to the page as a one-line group and stands under no number after.
     */
    public DockRow(@NonNull List<List<DockItem>> pages, @NonNull List<DockTrim> trims, @NonNull Show show,
                   boolean everyPage, int lines) {
        List<List<DockItem>> own = new ArrayList<>(Math.max(1, pages.size()));
        List<DockTrim> ownTrims = new ArrayList<>(Math.max(1, pages.size()));
        for (int p = 0; p < pages.size(); p++) {
            List<DockItem> sorted = new ArrayList<>(pages.get(p));
            Collections.sort(sorted, BY_FIRST_CELL);
            DockTrim trim = p < trims.size() && trims.get(p) != null ? trims.get(p) : DockTrim.NONE;
            ownTrims.add(trim.plus(pillsAsGroups(sorted)));
            own.add(Collections.unmodifiableList(sorted));
        }
        if (own.isEmpty()) {
            own.add(Collections.<DockItem>emptyList());
            ownTrims.add(DockTrim.NONE);
        }
        mPages = Collections.unmodifiableList(own);
        mTrims = Collections.unmodifiableList(ownTrims);
        mShow = show;
        mEveryPage = everyPage;
        mLines = lines;
    }

    /** A row of one page. */
    @NonNull
    public static DockRow of(@NonNull Show show, boolean everyPage, @NonNull List<DockItem> items) {
        return new DockRow(Collections.singletonList(items), show, everyPage);
    }

    /**
     * The groups the pill numbers in {@code sorted} stand for, one per number over the cells its
     * items cover; the numbers are taken off the items in place.
     */
    @NonNull
    private static DockTrim pillsAsGroups(@NonNull List<DockItem> sorted) {
        Map<Integer, DockGroup> byPill = null;
        for (int i = 0; i < sorted.size(); i++) {
            DockItem item = sorted.get(i);
            if (item.pill() == DockItem.NO_PILL) continue;
            if (byPill == null) byPill = new HashMap<>();
            DockGroup group = byPill.get(item.pill());
            byPill.put(item.pill(), group == null
                ? new DockGroup(item.line(), item.first(), item.height(), item.width()) : group.grownOver(item));
            sorted.set(i, item.withPill(DockItem.NO_PILL));
        }
        if (byPill == null) return DockTrim.NONE;
        return DockTrim.of(new ArrayList<>(byPill.values()), Collections.<DockDivider>emptyList());
    }

    /** Every page, at least one; the row's own pages even when {@link #everyPage()} ignores them. */
    @NonNull
    public List<List<DockItem>> pages() {
        return mPages;
    }

    @NonNull
    public Show show() {
        return mShow;
    }

    /** Whether the row stays when the page turns, always showing its page 1. */
    public boolean everyPage() {
        return mEveryPage;
    }

    /** The row's height in lines: each line is a row of the grid the user sees. */
    public int lines() {
        return mLines;
    }

    /** The groups and dividers of the row's own {@code page} (0-based); none past its last. */
    @NonNull
    public DockTrim trim(int page) {
        return page < 0 || page >= mTrims.size() ? DockTrim.NONE : mTrims.get(page);
    }

    /** What the Dock's {@code page} wears: as {@link #itemsOf}, a row that stays gives its page 1's. */
    @NonNull
    public DockTrim trimOf(int page) {
        return trim(mEveryPage ? 0 : page);
    }

    /** Whether any page wears a group or a divider. */
    public boolean hasTrim() {
        for (DockTrim trim : mTrims) if (!trim.isEmpty()) return true;
        return false;
    }

    /** This row with {@code trim} as what its own {@code page} wears; the page must be there. */
    @NonNull
    public DockRow withTrim(int page, @NonNull DockTrim trim) {
        if (page < 0 || page >= mPages.size()) return this;
        List<DockTrim> trims = new ArrayList<>(mTrims);
        trims.set(page, trim);
        return new DockRow(mPages, trims, mShow, mEveryPage, mLines);
    }

    /** Whether no page holds an item. */
    public boolean isEmpty() {
        for (List<DockItem> page : mPages) if (!page.isEmpty()) return false;
        return true;
    }

    /** Whether an item or a group on any page covers both line {@code line - 1} and line {@code line} ({@link DockCells#crosses}). */
    public boolean crosses(int line) {
        for (List<DockItem> page : mPages) if (DockCells.crosses(page, line)) return true;
        for (DockTrim trim : mTrims) if (trim.crosses(line)) return true;
        return false;
    }

    /**
     * The item on the row's own {@code page} (0-based) covering {@code cell} on {@code line}, or
     * null when that cell is free or the page is not there ({@link DockCells}).
     */
    @androidx.annotation.Nullable
    public DockItem itemAt(int page, int line, int cell) {
        if (page < 0 || page >= mPages.size()) return null;
        return DockCells.at(mPages.get(page), line, cell);
    }

    /** Whether {@code cell} on {@code line} of the row's own {@code page} is a cell of the row that nothing covers. */
    public boolean isFree(int page, int line, int cell) {
        return line >= 0 && line < mLines && itemAt(page, line, cell) == null;
    }

    /**
     * This row and {@code below} as one band: this row's lines on top, {@code below}'s under them,
     * page by page (the shorter row's missing pages are empty). Show and every page are this row's;
     * the caller joins only rows whose marks match ({@link #joinsWith}).
     */
    @NonNull
    public DockRow joinedWith(@NonNull DockRow below) {
        int pages = Math.max(mPages.size(), below.mPages.size());
        List<List<DockItem>> joined = new ArrayList<>(pages);
        List<DockTrim> trims = new ArrayList<>(pages);
        for (int p = 0; p < pages; p++) {
            List<DockItem> items = new ArrayList<>();
            if (p < mPages.size()) items.addAll(mPages.get(p));
            if (p < below.mPages.size()) {
                for (DockItem item : below.mPages.get(p)) items.add(item.withLine(item.line() + mLines));
            }
            joined.add(items);
            trims.add(trim(p).plus(below.trim(p).shifted(mLines)));
        }
        return new DockRow(joined, trims, mShow, mEveryPage, mLines + below.mLines);
    }

    /** Whether {@code other} shows and turns as this row does, so the two may be one band. */
    public boolean joinsWith(@NonNull DockRow other) {
        return mShow == other.mShow && mEveryPage == other.mEveryPage;
    }

    /**
     * This band cut at every line no item crosses, top to bottom: the row itself when every line is
     * crossed, a one-line row per line when none is. Every part keeps the band's marks and its
     * page count, so pages that turn together still do.
     */
    @NonNull
    public List<DockRow> splitAtOpenLines() {
        return splitAt(line -> !crosses(line));
    }

    /**
     * This band cut between line {@code line - 1} and line {@code line} for every {@code line}
     * (1 to {@link #lines()} - 1) {@code cut} answers true for, top to bottom; the row itself when it
     * answers none. Every part keeps the band's marks and its page count.
     */
    @NonNull
    public List<DockRow> splitAt(@NonNull java.util.function.IntPredicate cut) {
        List<DockRow> parts = new ArrayList<>();
        int top = 0;
        for (int line = 1; line <= mLines; line++) {
            if (line < mLines && !cut.test(line)) continue;
            parts.add(slice(top, line));
            top = line;
        }
        return parts;
    }

    /** Lines {@code from} (inclusive) to {@code to} (exclusive) as a row of their own. */
    @NonNull
    private DockRow slice(int from, int to) {
        if (from == 0 && to == mLines) return this;
        List<List<DockItem>> pages = new ArrayList<>(mPages.size());
        for (List<DockItem> page : mPages) {
            List<DockItem> items = new ArrayList<>();
            for (DockItem item : page) {
                if (item.line() >= from && item.line() < to) items.add(item.withLine(item.line() - from));
            }
            pages.add(items);
        }
        List<DockTrim> trims = new ArrayList<>(mTrims.size());
        for (DockTrim trim : mTrims) trims.add(trim.slice(from, to));
        return new DockRow(pages, trims, mShow, mEveryPage, to - from);
    }

    /** How many pages the row turns through: 1 when it stays on every page. */
    public int pageCount() {
        return mEveryPage ? 1 : mPages.size();
    }

    /**
     * The items on {@code page} (0-based) of the Dock: a row that stays gives its page 1 whatever
     * the page; a turning row gives its own page, and nothing past its last, so its place stays
     * empty while another row has more pages.
     */
    @NonNull
    public List<DockItem> itemsOf(int page) {
        if (mEveryPage) return mPages.get(0);
        if (page < 0 || page >= mPages.size()) return Collections.emptyList();
        return mPages.get(page);
    }

    /** Whether the row shows while {@code typing} or with the keyboard down. */
    public boolean shows(boolean typing) {
        return mShow == Show.ALWAYS || mShow == (typing ? Show.TYPING : Show.KEYBOARD_DOWN);
    }

    /** Whether this is the top row: it stands at the top of the screen and never in the Dock. */
    public boolean isTop() {
        return mShow == Show.TOP;
    }

    /** Whether this row stands on a side of Home, not in the Dock: only the A-Z strip does. */
    public boolean isSide() {
        return mShow == Show.LEFT || mShow == Show.RIGHT;
    }

    /**
     * Whether the row counts toward the Dock's row limit. A row holding only a block that takes no
     * row of its own (the A-Z strip, {@link DockBlock#countsAsRow()}) does not.
     */
    public boolean countsAsRow() {
        return !isAzStrip() || DockBlock.AZ.countsAsRow();
    }

    /**
     * Whether this is the A-Z strip: a row of one page holding only the A-Z block. It is not
     * counted toward the row limit.
     */
    public boolean isAzStrip() {
        if (mLines != 1 || mPages.size() != 1 || mPages.get(0).size() != 1) return false;
        return mPages.get(0).get(0).block() == DockBlock.AZ;
    }

    /** Whether any page holds a block: such a row keeps the block's own height, not the layout's row height. */
    public boolean holdsBlock() {
        for (List<DockItem> page : mPages) {
            for (DockItem item : page) if (item.isBlock()) return true;
        }
        return false;
    }

    /** Whether any page holds {@code block}. */
    public boolean holds(@NonNull DockBlock block) {
        for (List<DockItem> page : mPages) {
            for (DockItem item : page) if (item.block() == block) return true;
        }
        return false;
    }

    @NonNull
    public DockRow withShow(@NonNull Show show) {
        return new DockRow(mPages, mTrims, show, mEveryPage, mLines);
    }

    @NonNull
    public DockRow withEveryPage(boolean everyPage) {
        return new DockRow(mPages, mTrims, mShow, everyPage, mLines);
    }

    /** This row with {@code items} as page {@code page}; a page past the last adds pages. */
    @NonNull
    public DockRow withPage(int page, @NonNull List<DockItem> items) {
        List<List<DockItem>> pages = new ArrayList<>(mPages);
        while (pages.size() <= page) pages.add(Collections.<DockItem>emptyList());
        pages.set(page, items);
        return new DockRow(pages, mTrims, mShow, mEveryPage, mLines);
    }

    /** This row with {@code pages} as its pages, keeping its marks and its height in lines. */
    @NonNull
    public DockRow withPages(@NonNull List<List<DockItem>> pages) {
        return new DockRow(pages, mTrims.subList(0, Math.min(mTrims.size(), pages.size())), mShow, mEveryPage, mLines);
    }

    /** This row without page {@code page}, each page left keeping its own groups and dividers. */
    @NonNull
    public DockRow withoutPage(int page) {
        if (page < 0 || page >= mPages.size()) return this;
        List<List<DockItem>> pages = new ArrayList<>(mPages);
        pages.remove(page);
        List<DockTrim> trims = new ArrayList<>(mTrims);
        if (page < trims.size()) trims.remove(page);
        return new DockRow(pages, trims, mShow, mEveryPage, mLines);
    }

    /** This row {@code lines} lines tall. */
    @NonNull
    public DockRow withLines(int lines) {
        return new DockRow(mPages, mTrims, mShow, mEveryPage, lines);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof DockRow)) return false;
        DockRow that = (DockRow) other;
        return mShow == that.mShow && mEveryPage == that.mEveryPage && mLines == that.mLines
            && mPages.equals(that.mPages) && mTrims.equals(that.mTrims);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mPages, mTrims, mShow, mEveryPage, mLines);
    }

    @Override
    public String toString() {
        return "DockRow{" + mShow + (mEveryPage ? ", every page" : "") + (mLines == 1 ? "" : ", " + mLines + " lines")
            + " " + mPages + (hasTrim() ? " " + mTrims : "") + "}";
    }
}
