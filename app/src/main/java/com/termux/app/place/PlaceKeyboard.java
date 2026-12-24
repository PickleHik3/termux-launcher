package com.termux.app.place;

import androidx.annotation.NonNull;
import com.termux.app.page.PageKind;


/**
 * Whether the keyboard comes up on a page of the wall, which is not dress (the glossary's
 * <b>Dress</b>): each half keeps its own rule. A window remembers whether its keyboard was up,
 * and minimal mode puts it away ({@link MinimalMode#keyboardOnEnter}). Home remembers too, and
 * is also up while <b>always on</b>, the Home layout's keyboard element shown, which also gives
 * it rows of the widget grid.
 *
 * <p>Pure, so the answers are read and tested without a window.
 */
public final class PlaceKeyboard {

    private PlaceKeyboard() {}

    /**
     * Whether the keyboard comes up as the wall lands on the page. Home comes back as it was
     * left, and always up while the Home layout's keyboard element is shown (always on); minimal
     * mode is the Terminal's and leaves Home alone. A window comes back as it was left, unless
     * minimal mode puts it away.
     */
    public static boolean keyboardOnEnter(@NonNull PageKind page, boolean remembered,
                                          boolean minimal, boolean alwaysOn) {
        if (page == PageKind.HOME) return alwaysOn || remembered;
        return MinimalMode.keyboardOnEnter(remembered, minimal);
    }

    /**
     * Whether a tap on a Home terminal widget's terminal takes the keyboard back from a stale
     * "external text field has the keyboard" flag. A widget's terminal is the typing target once
     * tapped; with the flag left set (by a sheet or field that never reported its end) the in-app
     * keyboard keeps its container hidden on Home however often it is asked to show. A tap in a
     * pane of the Terminal keeps the flag, as before.
     */
    public static boolean tapReclaimsFromExternalInput(boolean externalInputActive,
                                                       boolean homeTerminalWidgetFocused) {
        return externalInputActive && homeTerminalWidgetFocused;
    }

    /**
     * Whether the end of an editor session takes down the keyboard the editor raised for itself.
     * On Home with always on it stays: always on wants it up there, and turned on while the editor
     * was open, the arrangement pass found it already up (the editor's) and left it, so taking it
     * down at Done would leave Home without the keyboard until the next launch. Anywhere else, and
     * on Home without always on, the editor's keyboard goes as it came.
     */
    public static boolean editorEndKeepsKeyboard(@NonNull PageKind page, boolean alwaysOn) {
        return page == PageKind.HOME && keyboardOnEnter(page, false, false, alwaysOn);
    }

    /**
     * What a place is recorded as leaving with. A keyboard the drawer's search raised is the
     * drawer's, not the place's: it is never written as the place's open memory, so the place
     * keeps what it had before the drawer and does not bring that keyboard up on every return.
     */
    public static boolean keyboardToRemember(boolean keyboardUp, boolean drawerHoldsKeyboard,
                                             boolean priorOpen) {
        return drawerHoldsKeyboard ? priorOpen : keyboardUp;
    }

    /**
     * Whether Back puts the keyboard down: on Home, with the keyboard up and not held by always
     * on, once nothing raised over the page has taken the press. The Terminal's and the Display's
     * Back keep their own meaning.
     */
    public static boolean backClosesKeyboard(@NonNull PageKind page, boolean keyboardUp,
                                             boolean alwaysOn) {
        return page == PageKind.HOME && keyboardUp && !alwaysOn;
    }

    /**
     * Whether a Home page has its keyboard up as it comes to rest (the crossing rule's Q1): on Home
     * the keyboard is an overlay owned by one page, kept per page, and only a page that holds a
     * floating or widget terminal keeps it up. Always on keeps it up on every Home page.
     */
    public static boolean homePageKeyboardUp(boolean alwaysOn, boolean remembered,
                                             boolean pageHoldsTerminal) {
        return alwaysOn || (remembered && pageHoldsTerminal);
    }

    /**
     * What a Home page is recorded as leaving with: up only where the page holds a terminal to
     * type into, so a page without one never brings the keyboard back.
     */
    public static boolean homePageKeyboardToRemember(boolean keyboardUp, boolean pageHoldsTerminal) {
        return keyboardUp && pageHoldsTerminal;
    }

    /** An end of a crossing whose keyboard is its side's rest. */
    public static final int PAGE_REST = 0;
    /** An end whose own page has its keyboard up, whatever its side's rest says. */
    public static final int PAGE_UP = 1;
    /** An end whose own page has its keyboard down. */
    public static final int PAGE_DOWN = 2;

    /** A page's own keyboard as a crossing end carries it. */
    public static int pageKeyboard(boolean up) {
        return up ? PAGE_UP : PAGE_DOWN;
    }

    /**
     * The keyboard the far end of a crossing from Home carries. Every page that is not Home's shares
     * that end, at the Terminal's rest, so a crossing toward one whose own rest has the keyboard the
     * other way carries that page's keyboard instead. {@code arrivingRestKeyboardUp} is the arriving
     * page's rest, the one answer the travel's reveal ends on and the landing applies, so the
     * keyboard travels in only where the landing raises it. Every other crossing, and an end whose
     * rest already agrees, reads its rest.
     */
    public static int windowEndKeyboard(boolean fromHome, boolean toHome, boolean windowRestUp,
                                        boolean arrivingRestKeyboardUp) {
        if (!fromHome || toHome || windowRestUp == arrivingRestKeyboardUp) return PAGE_REST;
        return pageKeyboard(arrivingRestKeyboardUp);
    }

    /**
     * How many of the grid's rows always on gives the keyboard: as many whole rows as the keyboard
     * covers, from a grid {@code gridHeightPx} tall cut into {@code gridRows} rows. Zero when the
     * grid or the keyboard is not measured yet, or when nothing would be left of the grid.
     */
    public static int keyboardRows(int keyboardPx, int gridHeightPx, int gridRows) {
        if (keyboardPx <= 0 || gridHeightPx <= 0 || gridRows <= 1) return 0;
        float rowPx = gridHeightPx / (float) gridRows;
        int rows = (int) Math.ceil(keyboardPx / rowPx - 1e-3f);
        return Math.max(0, Math.min(gridRows - 1, rows));
    }
}
