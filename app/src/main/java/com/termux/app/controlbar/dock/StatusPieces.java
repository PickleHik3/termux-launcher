package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Status as one Dock item (spec "Quick add"): its pieces (the place chip, the marks, the readings)
 * are options of the one {@link DockBlock#STATUS} block. Pure: the pieces as bits and their line
 * form ({@code status} for all, {@code status:chip+readings} for some), how a Status item's cells
 * split among the pieces it shows ({@link #split}, {@link #expand}: the bars draw the pieces), and
 * the merge that turns an older Home layout's separate chip, marks and readings into one Status item
 * ({@link #merged}).
 */
public final class StatusPieces {

    /** The place chip (on Home, the Home mark). */
    public static final int CHIP = 1;
    /** The window marks. */
    public static final int MARKS = 2;
    /** The readings. */
    public static final int READINGS = 4;
    /** Every piece: a Status item as it is added. */
    public static final int ALL = CHIP | MARKS | READINGS;

    /** The pieces in the order they stand along the item. */
    private static final int[] ORDER = {CHIP, MARKS, READINGS};

    /** The line form of a Status that shows some of its pieces: this, then the pieces joined by {@code +}. */
    public static final String TOKEN_PREFIX = "status:";
    private static final String JOIN = "+";

    /** The cells the chip takes. */
    static final int CHIP_CELLS = 2;
    /** The cells the readings take at most beside the marks. */
    static final int READINGS_CELLS = 3;

    private StatusPieces() {}

    /** {@code pieces} with nothing outside {@link #ALL}; none reads as all, so a Status always shows something. */
    public static int valid(int pieces) {
        int kept = pieces & ALL;
        return kept == 0 ? ALL : kept;
    }

    public static boolean has(int pieces, int piece) {
        return (pieces & piece) != 0;
    }

    /** {@code pieces} with {@code piece} turned on or off; the last piece shown stays on. */
    public static int toggled(int pieces, int piece, boolean on) {
        int next = on ? pieces | piece : pieces & ~piece;
        return (next & ALL) == 0 ? pieces : next;
    }

    /** The block a single piece is drawn as. */
    @NonNull
    public static DockBlock blockOf(int piece) {
        switch (piece) {
            case CHIP: return DockBlock.PLACE;
            case MARKS: return DockBlock.MARKS;
            default: return DockBlock.READINGS;
        }
    }

    /** The piece a separate status block stands for; 0 for any other block. */
    public static int pieceOf(@Nullable DockBlock block) {
        if (block == DockBlock.PLACE) return CHIP;
        if (block == DockBlock.MARKS) return MARKS;
        if (block == DockBlock.READINGS) return READINGS;
        return 0;
    }

    /** The token of a Status showing {@code pieces}: {@code status}, or {@code status:chip+marks}. */
    @NonNull
    public static String token(int pieces) {
        int shown = valid(pieces);
        if (shown == ALL) return DockBlock.STATUS.id();
        StringBuilder sb = new StringBuilder(TOKEN_PREFIX);
        boolean first = true;
        for (int piece : ORDER) {
            if (!has(shown, piece)) continue;
            if (!first) sb.append(JOIN);
            sb.append(blockOf(piece).id());
            first = false;
        }
        return sb.toString();
    }

    /** The pieces {@code names} lists ({@code chip+marks}); 0 when a name is not a piece or none is given. */
    public static int parse(@Nullable String names) {
        if (names == null || names.isEmpty()) return 0;
        int pieces = 0;
        for (String name : names.split("\\+", -1)) {
            int piece = pieceOf(DockBlock.ofId(name.trim().toLowerCase(Locale.ROOT)));
            if (piece == 0) return 0;
            pieces |= piece;
        }
        return pieces;
    }

    /**
     * The blocks {@code item} stands for in the "each block once" rule: a Status item each piece it
     * shows and itself; any other block itself; a button none.
     */
    @NonNull
    public static Set<DockBlock> standsFor(@NonNull DockItem item) {
        DockBlock block = item.block();
        if (block == null) return Collections.emptySet();
        if (block != DockBlock.STATUS) return EnumSet.of(block);
        Set<DockBlock> out = EnumSet.of(DockBlock.STATUS);
        for (int piece : ORDER) if (has(item.pieces(), piece)) out.add(blockOf(piece));
        return out;
    }

    /**
     * The cells each piece of a Status {@code width} cells wide takes, written into {@code out} as
     * chip, marks, readings (0 for a piece not shown or with no room). The chip takes
     * {@link #CHIP_CELLS}; with the marks beside them the readings take up to {@link #READINGS_CELLS}
     * and give up cells before the marks do, as the three blocks were laid out before; a piece alone
     * after the chip takes the rest. Allocates nothing.
     */
    public static void split(int pieces, int width, @NonNull int[] out) {
        int shown = valid(pieces);
        int room = Math.max(0, width);
        int chip = has(shown, CHIP) ? Math.min(CHIP_CELLS, room) : 0;
        int rest = room - chip;
        boolean marks = has(shown, MARKS);
        boolean readings = has(shown, READINGS);
        int readingCells;
        if (marks && readings) {
            int spare = rest - DockBlock.MARKS.minCells();
            readingCells = spare >= DockBlock.READINGS.minCells() ? Math.min(READINGS_CELLS, spare) : 0;
        } else {
            readingCells = readings ? rest : 0;
        }
        out[0] = chip;
        out[1] = marks ? rest - readingCells : 0;
        out[2] = readingCells;
    }

    /**
     * {@code item} as the bars draw it: a Status item becomes its pieces as separate blocks in its
     * cells, line, height and pill; any other item comes back alone.
     */
    @NonNull
    public static List<DockItem> expand(@NonNull DockItem item) {
        if (item.block() != DockBlock.STATUS) return Collections.singletonList(item);
        int[] cells = new int[3];
        split(item.pieces(), item.width(), cells);
        List<DockItem> out = new ArrayList<>(3);
        int first = item.first();
        for (int i = 0; i < ORDER.length; i++) {
            if (cells[i] <= 0) continue;
            out.add(DockItem.block(blockOf(ORDER[i]), first, cells[i], item.pill())
                .withLine(item.line()).withHeight(item.height()));
            first += cells[i];
        }
        return out;
    }

    /** {@code items} with every Status item expanded into its pieces; the same list when none is a Status. */
    @NonNull
    public static List<DockItem> expandAll(@NonNull List<DockItem> items) {
        boolean any = false;
        for (DockItem item : items) any |= item.block() == DockBlock.STATUS;
        if (!any) return items;
        List<DockItem> out = new ArrayList<>(items.size() + 2);
        for (DockItem item : items) out.addAll(expand(item));
        return out;
    }

    /** {@code row} with every Status item on every page expanded into its pieces; the same row when none is. */
    @NonNull
    public static DockRow expandRow(@NonNull DockRow row) {
        if (!row.holds(DockBlock.STATUS)) {
            boolean later = false;
            for (List<DockItem> page : row.pages()) for (DockItem item : page) later |= item.block() == DockBlock.STATUS;
            if (!later) return row;
        }
        List<List<DockItem>> pages = new ArrayList<>(row.pages().size());
        for (List<DockItem> page : row.pages()) pages.add(expandAll(page));
        return row.withPages(pages);
    }

    /**
     * Home's layout with its separate status pieces merged into one Status item: on the first page
     * of a row, a run of separate chip, marks and readings standing cell after cell on one line, one
     * line tall, each at most once, becomes one Status item over their combined cells showing those
     * pieces (under the first piece's pill when they shared one, else none). Merged only when the
     * layout holds no Status item yet, and only the first such run: pieces apart from each other, or
     * a second run, stay as they are (the bars still draw them). The same instance when nothing merges.
     */
    @NonNull
    public static DockLayout merged(@NonNull DockLayout home) {
        for (DockRow row : home.rows()) if (row.holds(DockBlock.STATUS)) return home;
        List<DockRow> rows = home.rows();
        for (int r = 0; r < rows.size(); r++) {
            DockRow row = rows.get(r);
            List<DockItem> page = row.itemsOf(0);
            for (int i = 0; i < page.size(); i++) {
                DockItem start = page.get(i);
                if (!isLoosePiece(start)) continue;
                int pieces = pieceOf(start.block());
                boolean samePill = true;
                int end = start.end();
                int last = i;
                for (int k = i + 1; k < page.size(); k++) {
                    DockItem next = page.get(k);
                    if (!isLoosePiece(next) || next.line() != start.line() || next.first() != end
                        || has(pieces, pieceOf(next.block()))) {
                        break;
                    }
                    pieces |= pieceOf(next.block());
                    samePill &= next.pill() == start.pill();
                    end = next.end();
                    last = k;
                }
                List<DockItem> kept = new ArrayList<>(page.size());
                for (int k = 0; k < page.size(); k++) if (k < i || k > last) kept.add(page.get(k));
                kept.add(DockItem.block(DockBlock.STATUS, start.first(), end - start.first(),
                    samePill ? start.pill() : DockItem.NO_PILL).withLine(start.line()).withPieces(pieces));
                List<DockRow> next = new ArrayList<>(rows);
                next.set(r, row.withPage(0, kept));
                return home.withRows(next);
            }
        }
        return home;
    }

    private static boolean isLoosePiece(@NonNull DockItem item) {
        return item.isBlock() && item.block().isStatusPiece() && item.height() == 1;
    }
}
