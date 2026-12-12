package com.termux.app.wall;

import androidx.annotation.Nullable;

import com.termux.app.page.PageKind;

/** Where a wall page starts below the canvas's top; the bands themselves come from place. */
public final class PageTopInset {

    private PageTopInset() {}

    /**
     * Where {@code page} starts below the canvas's top: a Home page at Home's inset; every
     * Terminal page ({@code null} is one the wall does not know, the display window's) at the
     * Terminal's inset.
     */
    public static int pageTopInsetPx(@Nullable PageKind page, int terminalTopInsetPx,
                                     int homeTopInsetPx) {
        return pageTopInsetPx(page, terminalTopInsetPx, homeTopInsetPx, false);
    }

    /**
     * As {@link #pageTopInsetPx(PageKind, int, int)}, with the AI page starting where Home 1 does
     * while it follows Home ({@code aiPageFollowsHome}: under Trmx, where it is a page of Home left
     * of Home 1, under the same top row); with Trmx off v1's Assistant page is a Workspace page
     * (ADR 0025) and starts at the Terminal's inset.
     */
    public static int pageTopInsetPx(@Nullable PageKind page, int terminalTopInsetPx,
                                     int homeTopInsetPx, boolean aiPageFollowsHome) {
        if (page == PageKind.HOME || (page == PageKind.ASSISTANT && aiPageFollowsHome))
            return Math.max(0, homeTopInsetPx);
        return Math.max(0, terminalTopInsetPx);
    }
}
