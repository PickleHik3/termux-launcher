package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Status as separate items (spec "Status", 2026-12-08): the place chip, the window marks, each
 * reading, the notifications mark, the text size and the clock are each a block that stands once,
 * in the Dock or in the top row. Pure: the items the table offers ({@link #ITEMS}), the top row of
 * a layout ({@link #top}, {@link #withTop}, {@link #withTopRow}), and the two readings of older layouts: a one-piece
 * Status or a readings cluster becomes its items in the same cells ({@link #split}), and a status
 * row that stood on top or was hidden goes where it stood ({@link #placed}).
 */
public final class StatusItems {

    private StatusItems() {}

    /** Every status item, in the order the table lists them. */
    public static final List<DockBlock> ITEMS = Collections.unmodifiableList(java.util.Arrays.asList(
        DockBlock.PLACE, DockBlock.MARKS, DockBlock.CPU, DockBlock.MEMORY, DockBlock.GPU, DockBlock.BATTERY,
        DockBlock.WEATHER, DockBlock.NOTIFICATIONS, DockBlock.TEXT_SIZE, DockBlock.CLOCK, DockBlock.MEDIA));

    /** The readings a cluster showed, in the order they stood along it. */
    public static final List<DockBlock> CLUSTER = Collections.unmodifiableList(java.util.Arrays.asList(
        DockBlock.CPU, DockBlock.MEMORY, DockBlock.BATTERY, DockBlock.WEATHER, DockBlock.MEDIA));

    /** The readings a shipped row holds after the chip and the marks. */
    static final List<DockBlock> SHIPPED_READINGS = Collections.unmodifiableList(java.util.Arrays.asList(
        DockBlock.CPU, DockBlock.MEMORY, DockBlock.WEATHER, DockBlock.BATTERY));

    /** The item that shows {@code kind}, as the bar's reading slot names its readings. */
    @NonNull
    public static DockBlock blockOf(@NonNull com.termux.app.controlbar.ReadingKind kind) {
        switch (kind) {
            case CPU: return DockBlock.CPU;
            case RAM: return DockBlock.MEMORY;
            case BATTERY: return DockBlock.BATTERY;
            case WEATHER: return DockBlock.WEATHER;
            default: return DockBlock.MEDIA;
        }
    }

    /** Whether {@code row} may be the top row: one line, one page, status items only, none an older form. */
    public static boolean fitsTop(@NonNull DockRow row) {
        if (row.lines() != 1 || row.pages().size() != 1) return false;
        for (DockItem item : row.itemsOf(0)) {
            DockBlock block = item.block();
            if (block == null || !block.isStatus() || block.isLegacyStatus()) return false;
        }
        return true;
    }

    /** The index of {@code layout}'s top row, or -1. */
    public static int topIndex(@Nullable DockLayout layout) {
        if (layout == null) return -1;
        List<DockRow> rows = layout.rows();
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).isTop()) return i;
        return -1;
    }

    /** The items of {@code layout}'s top row; none when it has no top row. */
    @NonNull
    public static List<DockItem> top(@Nullable DockLayout layout) {
        int index = topIndex(layout);
        return index < 0 ? Collections.<DockItem>emptyList() : layout.rows().get(index).itemsOf(0);
    }

    /**
     * {@code layout} with {@code items} as its top row, which is its last row: an edit never
     * moves the Dock's own rows, and the board shows the top row above them.
     */
    @NonNull
    public static DockLayout withTop(@NonNull DockLayout layout, @NonNull List<DockItem> items) {
        List<DockRow> rows = new ArrayList<>(layout.rows().size() + 1);
        for (DockRow row : layout.rows()) if (!row.isTop()) rows.add(row);
        rows.add(DockRow.of(DockRow.Show.TOP, false, items));
        return layout.withRows(rows);
    }

    /**
     * Home's layout as it is always held: with one top row, empty when nothing stands on top, as
     * its last row. The same layout when it is already so. An empty top row shows nowhere outside
     * the editor, where it is the board's place to drop a status item.
     */
    @NonNull
    public static DockLayout withTopRow(@NonNull DockLayout home) {
        List<DockRow> rows = home.rows();
        int tops = 0;
        for (DockRow row : rows) if (row.isTop()) tops++;
        if (tops == 1 && rows.get(rows.size() - 1).isTop()) return home;
        return withTop(home, top(home));
    }

    /**
     * {@code layout} with every older form turned into items in the same cells: a one-piece Status
     * becomes its chip, marks and readings ({@link StatusPieces#expand}), and a readings cluster
     * becomes one item per reading in {@code shown}, a cell each, standing at the end of the
     * cluster's cells as the cluster did; a reading with no cell left is not placed. The same
     * layout when it holds neither.
     */
    @NonNull
    public static DockLayout split(@NonNull DockLayout layout, @NonNull List<DockBlock> shown) {
        List<DockRow> rows = null;
        for (int r = 0; r < layout.rows().size(); r++) {
            DockRow row = layout.rows().get(r);
            List<List<DockItem>> pages = null;
            for (int p = 0; p < row.pages().size(); p++) {
                List<DockItem> page = row.pages().get(p);
                List<DockItem> next = splitPage(page, shown);
                if (next == page) continue;
                if (pages == null) pages = new ArrayList<>(row.pages());
                pages.set(p, next);
            }
            if (pages == null) continue;
            if (rows == null) rows = new ArrayList<>(layout.rows());
            rows.set(r, row.withPages(pages));
        }
        return rows == null ? layout : layout.withRows(rows);
    }

    @NonNull
    private static List<DockItem> splitPage(@NonNull List<DockItem> page, @NonNull List<DockBlock> shown) {
        boolean any = false;
        for (DockItem item : page) any |= item.isBlock() && item.block().isLegacyStatus();
        if (!any) return page;
        List<DockItem> out = new ArrayList<>(page.size() + 6);
        for (DockItem item : page) {
            for (DockItem piece : StatusPieces.expand(item)) {
                if (piece.block() == DockBlock.READINGS) addReadings(out, piece, shown);
                else out.add(piece);
            }
        }
        return out;
    }

    /** One item a cell wide per reading in {@code shown}, ending where {@code cluster} ends; the first ones give way when the cells run out. */
    private static void addReadings(@NonNull List<DockItem> out, @NonNull DockItem cluster, @NonNull List<DockBlock> shown) {
        List<DockBlock> kept = new ArrayList<>(shown.size());
        for (DockBlock block : shown) if (block.isReading() && !kept.contains(block)) kept.add(block);
        int room = cluster.width();
        // Now playing is two cells at least: it gives way first, then the readings from the start.
        while (cells(kept) > room && !kept.isEmpty()) {
            if (kept.contains(DockBlock.MEDIA)) kept.remove(DockBlock.MEDIA);
            else kept.remove(0);
        }
        int first = cluster.end() - cells(kept);
        for (DockBlock block : kept) {
            out.add(DockItem.block(block, first, block.minCells(), cluster.pill()).withLine(cluster.line()));
            first += block.minCells();
        }
    }

    private static int cells(@NonNull List<DockBlock> blocks) {
        int cells = 0;
        for (DockBlock block : blocks) cells += block.minCells();
        return cells;
    }

    /**
     * Home's layout after the one place status stood in ({@code bar.status_place}) went: on top,
     * the status items of the first row holding any move to the top row, in their cells; hidden,
     * those items are let go (the table offers them again); in the Dock, nothing moves. A row left
     * empty goes with them. The same layout when nothing moves.
     */
    @NonNull
    public static DockLayout placed(@NonNull DockLayout home, boolean top, boolean hidden) {
        if ((!top && !hidden) || !top(home).isEmpty()) return home;
        List<DockRow> rows = home.rows();
        for (int r = 0; r < rows.size(); r++) {
            DockRow row = rows.get(r);
            List<DockItem> page = row.itemsOf(0);
            List<DockItem> status = new ArrayList<>();
            List<DockItem> rest = new ArrayList<>();
            for (DockItem item : page) {
                if (item.isBlock() && item.block().isStatus()) status.add(item.withLine(0).withHeight(1).withPill(DockItem.NO_PILL));
                else rest.add(item);
            }
            if (status.isEmpty()) continue;
            List<DockRow> next = new ArrayList<>(rows);
            DockRow kept = row.withPage(0, rest);
            if (kept.isEmpty()) next.remove(r);
            else next.set(r, kept);
            DockLayout out = home.withRows(next);
            return top ? withTop(out, status) : out;
        }
        return home;
    }
}
