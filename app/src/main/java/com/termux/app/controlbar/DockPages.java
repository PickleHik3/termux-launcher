package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;

import java.util.List;

/**
 * The Dock's pages (ADR 0051, "Rows, the grid and pages"), pure: which rows turn, how many pages
 * the layout in front has, the page a sideways swipe settles on and where a page's cells stand
 * while the finger moves. The view applies the answer.
 *
 * <p>A row turns when it is not marked "every page" ({@link DockRow#everyPage()}) and holds no
 * block: a block (the app deck, the marks, the A–Z strip) keeps its own place and its own
 * gestures, so its row stays on page 1 in this slice. Every turning row of the layout turns
 * together, through as many pages as the row with the most; a row with fewer shows its cells
 * empty on the later pages ({@link DockRow#itemsOf}).</p>
 */
public final class DockPages {

    private DockPages() {}

    /** Whether {@code row} turns with the page. */
    public static boolean turns(@NonNull DockRow row) {
        return !row.everyPage() && !row.holdsBlock();
    }

    /** How many pages {@code layout}'s turning rows go through; at least 1, and 1 for no layout. */
    public static int pageCount(@Nullable DockLayout layout) {
        if (layout == null) return 1;
        int pages = 1;
        for (DockRow row : layout.rows()) {
            if (turns(row)) pages = Math.max(pages, row.pages().size());
        }
        return pages;
    }

    /**
     * How many pages the turning rows that show in the keyboard state {@code typing} go through; a
     * row hidden in that state adds none.
     */
    public static int pageCount(@Nullable DockLayout layout, boolean typing) {
        if (layout == null) return 1;
        int pages = 1;
        for (DockRow row : layout.rows()) {
            if (turns(row) && row.shows(typing)) pages = Math.max(pages, row.pages().size());
        }
        return pages;
    }

    /** How many pages the turning rows Edit Dock shows go through ({@link DockLayout#standsOnBoard}). */
    public static int boardPageCount(@Nullable DockLayout layout) {
        if (layout == null) return 1;
        int pages = 1;
        for (DockRow row : layout.rows()) {
            if (turns(row) && layout.standsOnBoard(row)) pages = Math.max(pages, row.pages().size());
        }
        return pages;
    }

    /** Whether a sideways swipe turns pages: more than one page and a turning row among {@code shown}. */
    static boolean swipes(@NonNull List<DockRow> shown, int pages) {
        if (pages <= 1) return false;
        for (int i = 0; i < shown.size(); i++) if (turns(shown.get(i))) return true;
        return false;
    }

    /**
     * The page to show for {@code kept}, the page last in front: kept while it exists, else page 1
     * (0-based 0), as when the layout loses the page it was on.
     */
    public static int pageOf(int kept, int pages) {
        return kept >= 0 && kept < pages ? kept : 0;
    }

    /** The page {@code row} shows while page {@code page} is in front: a row that stays shows its first. */
    public static int rowPage(@NonNull DockRow row, int page) {
        return turns(row) ? page : 0;
    }

    /**
     * Where the turning rows stand while a swipe has travelled {@code dragPx} from {@code page}, in
     * pages: the app deck's own rule ({@link AppDeckLayout#dragPosition}).
     */
    static float dragPosition(int page, float dragPx, float spanPx, int pages) {
        return AppDeckLayout.dragPosition(page, dragPx, spanPx, pages);
    }

    /**
     * The page a swipe that travelled {@code dragPx} in {@code durationMs} settles on: the app
     * deck's thresholds ({@link AppDeckLayout#settlePage}), so both swipes feel the same.
     */
    static int settle(int page, float dragPx, float spanPx, long durationMs, float slopPx, int pages) {
        return AppDeckLayout.settlePage(page, dragPx, spanPx, durationMs, slopPx, pages);
    }

    /**
     * How far along the row page {@code page}'s cells stand from where they stand in front, px,
     * while the rows are at page position {@code position}: one row's span per page.
     */
    static float offsetPx(int page, float position, float spanPx) {
        return (page - position) * spanPx;
    }

    /** The pages placed while a swipe is under way from {@code page}: it and its neighbours. */
    static int firstPlaced(int page) {
        return Math.max(0, page - 1);
    }

    /** The last page placed while a swipe is under way from {@code page} of {@code pages}. */
    static int lastPlaced(int page, int pages) {
        return Math.min(pages - 1, page + 1);
    }
}
