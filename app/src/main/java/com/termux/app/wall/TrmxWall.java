package com.termux.app.wall;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.PageKind;

/**
 * The wall under the tiling desktop: Home's pages, and the
 * AI page left of Home 1 while it is on (ADR 0043), ordered when the wall is laid out and never
 * written into the wall's pages. Terminals and the Display are windows of the
 * **Workspace** stack below Home, so the wall lays out no Terminal or Display page; the wall's
 * Assistant page is the AI page, laid out only while it is on. Home's page glyph row is always off
 * (the control bar shows a dot per Home page).
 *
 * <p>Pure: the answers come out of what goes in.
 */
public final class TrmxWall {

    private TrmxWall() {}

    /**
     * Settings › Home › Page indicator as the Home grid wears it: under Trmx always off,
     * never v1's choice.
     */
    @androidx.annotation.NonNull
    public static com.termux.app.launcher.home.HomePageIndicator indicator(
            @androidx.annotation.NonNull com.termux.app.launcher.home.HomePageIndicator chosen,
            boolean trmx) {
        return trmx ? com.termux.app.launcher.home.HomePageIndicator.OFF : chosen;
    }

    /** Whether the wall lays out a page of {@code kind}: under Trmx only Home's (the AI page off). */
    public static boolean laysOut(@Nullable PageKind kind, boolean trmx) {
        return laysOut(kind, trmx, false);
    }

    /**
     * Whether the wall lays out a page of {@code kind}: under Trmx Home's, and the Assistant page
     * while the AI page ({@code aiPage}) is on.
     */
    public static boolean laysOut(@Nullable PageKind kind, boolean trmx, boolean aiPage) {
        return !trmx || kind == PageKind.HOME || (aiPage && kind == PageKind.ASSISTANT);
    }

    /**
     * The id the AI page's cell goes by: the wall's own Assistant page when it has one (its chats
     * are the Assistant's either way, ADR 0022), else a kind id of the wall's. Nothing is written
     * into the wall's pages for it: v1's order stays the user's (ADR 0043 §6).
     */
    public static int aiPageId(@Nullable WallPages pages) {
        WallPages.Page assistant = pages == null ? null : pages.assistant();
        return assistant != null ? assistant.id : PaneWallLayout.kindPageId(PageKind.ASSISTANT);
    }

    /**
     * The ids the wall lays out, in order: Home's pages, with the AI page first while
     * {@code aiPage} is on. The order is the
     * layout's alone; the pages are never changed.
     */
    @NonNull
    public static java.util.List<Integer> laidOutIds(@NonNull WallPages pages,
                                                      boolean aiPage) {
        java.util.List<Integer> ids = new java.util.ArrayList<>();
        if (aiPage) ids.add(aiPageId(pages));
        for (WallPages.Page page : pages.pages()) {
            if (page.kind != PageKind.HOME) continue;
            ids.add(page.id);
        }
        return ids;
    }

    /**
     * How many stops the wallpaper's row spans under Trmx: every Home page, and the AI page left
     * of Home 1 while it is on. The windows are the Workspace stack's, not the row's.
     */
    public static int rowCount(int homeCount, boolean aiPage) {
        return Math.max(1, homeCount) + (aiPage ? 1 : 0);
    }

    /**
     * Where a page stands on the wallpaper's row under Trmx: the AI page is stop 0 while it is on,
     * Home page {@code index} follows it (held at the last Home page). Home 1's stop is the
     * anchor of the wallpaper's pan, so the AI page is the page left of it.
     */
    public static int rowIndex(@NonNull PageKind kind, int index, int homeCount, boolean aiPage) {
        if (kind == PageKind.ASSISTANT) return 0;
        int homes = Math.max(1, homeCount);
        return Math.max(0, Math.min(index, homes - 1)) + (aiPage ? 1 : 0);
    }
}
