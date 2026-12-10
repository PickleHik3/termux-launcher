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
        return pageTopInsetPx(page, terminalTopInsetPx, homeTopInsetPx, 0);
    }

    /**
     * As {@link #pageTopInsetPx(PageKind, int, int)}, with the AI page also clearing the top
     * status bar ({@code assistantBarClearPx}, the clearance Home's inset holds: the AI page
     * stands left of Home 1 under the same bar): the Terminal's inset or the bar's, the larger.
     */
    public static int pageTopInsetPx(@Nullable PageKind page, int terminalTopInsetPx,
                                     int homeTopInsetPx, int assistantBarClearPx) {
        return pageTopInsetPx(page, terminalTopInsetPx, homeTopInsetPx, assistantBarClearPx, 0);
    }

    /**
     * As {@link #pageTopInsetPx(PageKind, int, int, int)}, with a Workspace's page also clearing its
     * own top status bar ({@code workspaceBarClearPx}, 0 while it has none or a keyboard is up):
     * the Terminal's inset or the bar's, the larger.
     */
    public static int pageTopInsetPx(@Nullable PageKind page, int terminalTopInsetPx,
                                     int homeTopInsetPx, int assistantBarClearPx, int workspaceBarClearPx) {
        if (page == PageKind.HOME) return Math.max(0, homeTopInsetPx);
        if (page == PageKind.ASSISTANT)
            return Math.max(Math.max(0, terminalTopInsetPx), Math.max(0, assistantBarClearPx));
        return Math.max(Math.max(0, terminalTopInsetPx), Math.max(0, workspaceBarClearPx));
    }

    /**
     * The top status bar's clearance the AI page keeps: {@code barClearPx} only while Terl's
     * control bar is installed ({@code barInstalled}); a saved Top place with Terl off leaves the
     * legacy Assistant page at the Terminal's inset.
     */
    public static int assistantBarClearPx(boolean barInstalled, int barClearPx) {
        return barInstalled ? Math.max(0, barClearPx) : 0;
    }
}
