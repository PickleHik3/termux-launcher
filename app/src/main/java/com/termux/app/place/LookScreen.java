package com.termux.app.place;

import androidx.annotation.NonNull;

import com.termux.app.page.PageKind;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/** Which page's look values (ADR 0013, ADR 0015) a page wears. Pure. */
public final class LookScreen {

    private LookScreen() {}

    /** The kind of screen a page is, for its look values: Home's or the Terminal's. */
    @NonNull
    public static PageKind screenOf(@NonNull PageKind page) {
        return page == PageKind.HOME ? PageKind.HOME : PageKind.TERMINAL;
    }

    /**
     * The page whose look the Appearance editor shows over {@code page}: Home for Home and for the
     * AI page, which wears Home's look (ADR 0025), while Home is shown ({@code homeShown}). With
     * no Home page (Use as Terminal only) the AI page stays {@link PageKind#ASSISTANT}: the look
     * it wears is the Global one, which no page card edits, so a page-led door opens the
     * Look/Global card there ({@code EditorDoor}); the editor's own screen is then
     * {@link #screenOf} of it. Else {@link #screenOf}. The editor's layout half keeps
     * {@link #screenOf} of the page: the AI page wears the Workspace's layout.
     */
    @NonNull
    public static PageKind editorLookScreenOf(@NonNull PageKind page, boolean homeShown) {
        if (page == PageKind.ASSISTANT)
            return homeShown ? PageKind.HOME : PageKind.ASSISTANT;
        return screenOf(page);
    }

    /**
     * The id a page's look values are read under: the wall (Global) for Home's pages, which hold no
     * look of their own, and the Terminal page's id for any other page.
     */
    public static int idOf(@NonNull PageKind page, int terminalPageId) {
        return page == PageKind.HOME ? TermuxAppSharedPreferences.PAGE_WALL
            : terminalPageId;
    }

    /**
     * The id a surface's look values are read under (ADR 0015 §6): the page it stands on. Home's
     * pages read the Home page's own ({@code homePageId}, the wall while none is known); a window
     * reads its own page's ({@code ownPageId}, the AI page's) or else the Terminal page's. A page
     * holding no overrides reads Global through its id.
     *
     * @param page the kind of page the surface stands on
     */
    public static int idOf(@NonNull PageKind page, int homePageId, int ownPageId,
                           int terminalPageId) {
        if (page == PageKind.HOME)
            return homePageId >= 0 ? homePageId : TermuxAppSharedPreferences.PAGE_WALL;
        return ownPageId >= 0 ? ownPageId : terminalPageId;
    }
}
