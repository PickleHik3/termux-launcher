package com.termux.app.wall;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.termux.app.page.PageKind;

/**
 * The wall's row as a list of pages (ADR 0008): Home page 1 … Home page n, then the Terminal's
 * windows, the display window among them while a display was up (before ADR 0015 A3b). Pure, so the
 * seam, the insertion of a new window, Start in and the saved position read as arithmetic.
 *
 * <p>The wall does not hold a view per page. Home's pages are the widget grid's own pages, paged
 * by a plain swipe inside the grid; the windows are the terminal's, shown one at a time in its
 * pane host and paged by the border drag. The wall slides between the three views
 * ({@link PageKind}), and a step inside one of them is that view's own page change. A
 * {@link Position} names a page by its kind and its index within that kind.
 */
public final class WallRow {

    /** Saved-state value of a Home page. */
    public static final String HALF_HOME = "home";
    /** Saved-state value of no page at all: Terminal only. */
    public static final String HALF_TERMINAL = "workspace";
    /** Saved-state value of the AI page. */
    public static final String HALF_ASSISTANT = "assistant";

    /** Start in: a cold start shows Home page 1. The default. */
    public static final String START_IN_HOME = "home";
    /** Start in: a cold start shows the Terminal, with one fresh shell window if it has none. */
    public static final String START_IN_TERMINAL = "workspace";
    /**
     * Start in: a cold start shows the display window, which starts with the launcher. Only while
     * that is on; see {@link StartInPolicy}.
     */
    public static final String START_IN_DISPLAY = "display";
    /** Start in when the Assistant page is home. */
    public static final String START_IN_ASSISTANT = "assistant";

    private WallRow() {}

    /** The saved-state value of a page of {@code kind}. */
    @NonNull
    public static String halfOf(@NonNull PageKind kind) {
        return kind == PageKind.HOME ? HALF_HOME : kind == PageKind.ASSISTANT ? HALF_ASSISTANT : HALF_TERMINAL;
    }

    /**
     * The seam from Home: a plain swipe forward on Home page {@code homePage} leaves Home only
     * from the last Home page, and only when the swipe has somewhere to go ({@code rowContinues}:
     * a cell after Home, the empty Terminal page's included). Otherwise the swipe stays with Home,
     * which pages or stops at its end. Backward never leaves Home: Home page 1 is the row's first
     * page.
     */
    public static boolean swipeLeavesHome(int homePage, int homeCount, int direction,
                                          boolean rowContinues) {
        return direction > 0 && rowContinues && homePage >= Math.max(1, homeCount) - 1;
    }

    // ---- Slots (ADR 0015, A2a): Home runs anywhere on the row -------------------------------

    /**
     * {@link #swipeLeavesHome} for any order: a swipe in {@code direction} leaves the Home run at
     * the run's edge on that side, when a slot lies on that side ({@code slotOnSide}). Inside the
     * run the swipe stays with Home, which pages. For the default order (no slot before the first
     * Home page) this is {@code swipeLeavesHome}.
     */
    public static boolean swipeLeavesRun(int pageInRun, int runLength, int direction,
                                         boolean slotOnSide) {
        if (!slotOnSide || direction == 0) return false;
        int last = Math.max(1, runLength) - 1;
        return direction > 0 ? pageInRun >= last : pageInRun <= 0;
    }

    /**
     * Where a new window goes in the current session's list: right after the current window, so
     * related windows sit together. The first window of an empty session is window 1.
     */
    public static int insertionIndex(int currentWindow, int windowCount) {
        if (windowCount <= 0) return 0;
        return Math.max(0, Math.min(windowCount, currentWindow + 1));
    }

    /**
     * The page kind a cold start shows, by the Start in preference; Home for anything unknown.
     * The display window is one of the Terminal's windows, so Display lands there too.
     */
    @NonNull
    public static PageKind coldStart(@Nullable String startIn) {
        return START_IN_TERMINAL.equals(startIn) || START_IN_DISPLAY.equals(startIn)
            ? PageKind.TERMINAL : PageKind.HOME;
    }

    /**
     * The kind of page the wall opens on, known before anything is laid out: the half a
     * recreation saved ({@code savedHalf}, {@link #HALF_HOME} or {@link #HALF_TERMINAL}), else
     * the page Start in names. Only the half matters to what the chrome wears (the Dress),
     * so a Terminal half is the window page whatever window comes back in front. A half this version
     * does not know opens Home.
     */
    @NonNull
    public static PageKind openingKind(@Nullable String savedHalf, @Nullable String startIn) {
        if (savedHalf == null) return coldStart(startIn);
        return HALF_TERMINAL.equals(savedHalf) ? PageKind.TERMINAL : PageKind.HOME;
    }

    /**
     * Whether an activity that finds the terminal service with no shell starts one. Only a cold
     * start does — the process has not started its first shell yet, so the bootstrap, Welcome and
     * the first-boot tour get theirs — or a launch that asks for a shell by name (New session,
     * failsafe). After that an empty service is the user's empty Terminal, and Home stays.
     */
    public static boolean startsShellOnConnect(boolean sessionsEmpty, boolean firstShellStarted,
                                               boolean launchAsksForSession) {
        return sessionsEmpty && (!firstShellStarted || launchAsksForSession);
    }

    /**
     * What closing the Terminal's last shell — the last window, the last Home float, or an
     * {@code exit} in either — leaves on screen: Home's last page ({@code true}), or nothing, the
     * activity finishing as plain Termux does ({@code false}). Home stays whenever there is a Home
     * to show: the wall has Home pages ({@code hasHomePages}), or the launcher is the phone's home
     * app ({@code isHomeApp}), whose home press would only bring it straight back. Only a launcher
     * with no Home at all ends with its last shell.
     *
     * <p>The terminal service stops itself when it holds no shell and the activity finishes when
     * its service goes, so this is also whether the service keeps running with no shell.
     */
    public static boolean lastShellClosedShowsHome(boolean hasHomePages, boolean isHomeApp) {
        return hasHomePages || isHomeApp;
    }
}
