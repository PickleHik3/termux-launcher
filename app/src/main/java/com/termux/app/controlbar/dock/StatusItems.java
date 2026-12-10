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
        DockBlock.CPU, DockBlock.MEMORY, DockBlock.WEATHER));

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

    /**
     * Whether {@code row} may be the top row: one line on one page, as any Dock row of that size,
     * with no A-Z strip and no older status form (those load as items before they reach here).
     */
    public static boolean fitsTop(@NonNull DockRow row) {
        // The A-Z strip stands in the Dock or on a side of Home, never on top (a one-line rule).
        if (row.lines() != 1 || row.pages().size() != 1 || row.isAzStrip() || row.holds(DockBlock.AZ)) return false;
        for (DockItem item : row.itemsOf(0)) {
            DockBlock block = item.block();
            // The pinned apps' deck is taller than the top's line (its icons and page dots).
            if (block != null && (block == DockBlock.AZ || block == DockBlock.PINNED_APPS
                || block.isLegacyStatus())) {
                return false;
            }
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
     * {@code layout}'s top row as a layout of its own, the row an ordinary one ({@code ALWAYS}), so
     * the top spot draws it as the Dock draws any row; null when the top row is missing or empty.
     */
    @Nullable
    public static DockLayout topAsDock(@Nullable DockLayout layout) {
        int index = topIndex(layout);
        if (index < 0) return null;
        DockRow top = layout.rows().get(index);
        if (top.itemsOf(0).isEmpty()) return null;
        return layout.withRows(Collections.singletonList(top.withShow(DockRow.Show.ALWAYS)));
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
     * A layout as it is always held: with one top row, empty when nothing stands on top, as its last
     * row. Every layout has one: Home's stands over Home, a Workspace's over its windows. The same layout when it is already so. An empty top row shows nowhere outside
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
     * Every layout as it is always held: each with one top row, last ({@link #withTopRow}); a linked
     * Linux apps follows Terminal's. The same layouts when they already are so.
     */
    @NonNull
    public static DockLayouts withTopRows(@NonNull DockLayouts layouts) {
        DockLayouts out = layouts;
        for (DockLayoutKind kind : DockLayoutKind.values()) {
            if (kind == DockLayoutKind.LINUX_APPS && out.isLinked()) continue;
            DockLayout layout = out.of(kind);
            DockLayout topped = withTopRow(layout);
            if (topped != layout) out = out.with(kind, topped);
        }
        return out;
    }

    /**
     * {@code layout} with every older form turned into items in the same cells: a one-piece Status
     * becomes its chip, marks and readings ({@link StatusPieces#expand}), and a readings cluster
     * becomes one item per shipped reading in {@code shown}, a cell each, standing at the end of
     * the cluster's cells as the cluster did; a reading with no cell left is not placed, and Now
     * playing is never (the table offers it). The same layout when it holds neither.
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
            List<DockItem> pieces = new ArrayList<>(StatusPieces.expand(item));
            makeRoom(pieces, shown);
            for (DockItem piece : pieces) {
                if (piece.block() == DockBlock.READINGS) addReadings(out, piece, shown);
                else out.add(piece);
            }
        }
        return out;
    }

    /**
     * A one-piece Status gave its readings a few cells, which held every reading on one line. As
     * items they take a cell each, so the marks right before them give up cells down to their
     * least width until the readings shown fit.
     */
    private static void makeRoom(@NonNull List<DockItem> pieces, @NonNull List<DockBlock> shown) {
        for (int i = 1; i < pieces.size(); i++) {
            DockItem readings = pieces.get(i);
            DockItem marks = pieces.get(i - 1);
            if (readings.block() != DockBlock.READINGS || marks.block() != DockBlock.MARKS) continue;
            if (marks.end() != readings.first() || marks.line() != readings.line()) continue;
            List<DockBlock> wanted = carried(shown);
            int give = Math.min(cells(wanted) - readings.width(), marks.width() - DockBlock.MARKS.minCells());
            if (give <= 0) continue;
            pieces.set(i - 1, DockItem.block(DockBlock.MARKS, marks.first(), marks.width() - give, marks.pill())
                .withLine(marks.line()));
            pieces.set(i, DockItem.block(DockBlock.READINGS, readings.first() - give, readings.width() + give,
                readings.pill()).withLine(readings.line()));
        }
    }

    /** One item a cell wide per reading carried ({@link #carried}), ending where {@code cluster} ends. */
    private static void addReadings(@NonNull List<DockItem> out, @NonNull DockItem cluster, @NonNull List<DockBlock> shown) {
        List<DockBlock> kept = carried(shown);
        int room = cluster.width();
        // The readings give way from the start when the cells run out, the battery last.
        while (cells(kept) > room && !kept.isEmpty()) kept.remove(0);
        int first = cluster.end() - cells(kept);
        for (DockBlock block : kept) {
            out.add(DockItem.block(block, first, block.minCells(), cluster.pill()).withLine(cluster.line()));
            first += block.minCells();
        }
    }

    /**
     * The readings an older cluster becomes: the four it could carry that are in {@code shown}, in
     * the order it shipped them. Now playing showed only while something played and is two cells wide, so it
     * is left on the table.
     */
    @NonNull
    private static List<DockBlock> carried(@NonNull List<DockBlock> shown) {
        List<DockBlock> out = new ArrayList<>(CLUSTER_READINGS.size());
        for (DockBlock block : CLUSTER_READINGS) if (shown.contains(block)) out.add(block);
        return out;
    }

    /** The four readings an older cluster could carry, in the order it shipped them: a user's Battery stays theirs. */
    private static final List<DockBlock> CLUSTER_READINGS = Collections.unmodifiableList(java.util.Arrays.asList(
        DockBlock.CPU, DockBlock.MEMORY, DockBlock.WEATHER, DockBlock.BATTERY));

    private static int cells(@NonNull List<DockBlock> blocks) {
        int cells = 0;
        for (DockBlock block : blocks) cells += block.minCells();
        return cells;
    }

    /**
     * Home's layout after the one place status stood in ({@code bar.status_place}) went: on top,
     * the status items of every row move to the top row, in their cells (a second row's items
     * take the cells the first left free, and a part already up there stays in its first place);
     * hidden, they are let go (the table offers them again); in the Dock, nothing moves. A row
     * left empty goes with them. The same layout when nothing moves.
     */
    @NonNull
    public static DockLayout placed(@NonNull DockLayout home, boolean top, boolean hidden) {
        if ((!top && !hidden) || !top(home).isEmpty()) return home;
        List<DockRow> next = new ArrayList<>();
        List<DockItem> status = new ArrayList<>();
        boolean moved = false;
        for (DockRow row : home.rows()) {
            if (row.isTop()) {
                next.add(row);
                continue;
            }
            List<DockItem> rest = new ArrayList<>();
            boolean had = false;
            for (DockItem item : row.itemsOf(0)) {
                if (!item.isBlock() || !item.block().isStatus()) {
                    rest.add(item);
                    continue;
                }
                had = true;
                DockItem up = item.withLine(0).withHeight(1);
                boolean fits = true;
                for (DockItem taken : status) fits &= taken.block() != up.block() && !taken.overlaps(up);
                if (fits) status.add(up);
            }
            if (!had) {
                next.add(row);
                continue;
            }
            moved = true;
            DockRow kept = row.withPage(0, rest);
            if (!kept.isEmpty()) next.add(kept);
        }
        if (!moved) return home;
        DockLayout out = home.withRows(next);
        return top ? withTop(out, status) : out;
    }
}
