package com.termux.app.place;

import androidx.annotation.NonNull;
import com.termux.app.page.PageKind;


/**
 * Whether the keyboard comes up on a page of the wall, each half by its own
 * rule. A window remembers whether its keyboard was up.
 * Home remembers too. The Assistant's page stands beside every one of them and keeps the
 * keyboard as the place left for it has it (decided 1 January).
 *
 * <p>Pure, so the answers are read and tested without a window.
 */
public final class PlaceKeyboard {

    private PlaceKeyboard() {}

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
     * Whether the page the wall leaves was left with its keyboard up. One a field, an entry or the drawer's search
     * holds up is not the user's; and behind a Workspace the keyboard on screen is the Workspace's, while the page was
     * left when that came in front. The Assistant takes the keyboard along. A page comes back from either
     * ({@code goesAway}) with its keyboard down, as its terminal comes back without the focus.
     */
    public static boolean leftUp(boolean keyboardUp, boolean heldByPageRaiser, boolean goesAway) {
        return keyboardUp && !heldByPageRaiser && !goesAway;
    }

    /**
     * Whether the Assistant's page comes with its keyboard up: as it stands in the place left for it, a Workspace or a
     * page of Home, so it does not move on the way. One a field, an entry or a mode holds up goes with that.
     */
    public static boolean staysForAssistant(boolean keyboardUp, boolean yours) {
        return keyboardUp && yours;
    }

    /**
     * Whether {@code arriving} puts a keyboard it does not want away for now, to come back with the Workspace, and not
     * for good: Home's page does, come to from the Assistant beside a Workspace, whose keyboard it is too.
     */
    public static boolean onlyAwayForHome(@NonNull PageKind arriving, boolean yours, boolean assistantStoodByWorkspace) {
        return arriving == PageKind.HOME && yours && assistantStoodByWorkspace;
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
     * Whether Back puts the keyboard down: on Home, with the keyboard up, once nothing raised over the page has taken the press. The Terminal's and the Display's
     * Back keep their own meaning.
     */
    public static boolean backClosesKeyboard(@NonNull PageKind page, boolean keyboardUp) {
        return page == PageKind.HOME && keyboardUp;
    }

    /**
     * Whether a Home page has its keyboard up as it comes to rest (the crossing rule's Q1): on Home
     * the keyboard is an overlay owned by one page, kept per page, and only a page that holds a
     * floating or widget terminal keeps it up.
     */
    public static boolean homePageKeyboardUp(boolean remembered, boolean pageHoldsTerminal) {
        return remembered && pageHoldsTerminal;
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
}
