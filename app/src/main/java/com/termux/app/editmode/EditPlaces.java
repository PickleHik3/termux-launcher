package com.termux.app.editmode;

import androidx.annotation.NonNull;

import java.util.function.IntPredicate;

/**
 * Which place edit mode stands on for a card (#503): the Workspace and Keyboard cards edit what is
 * on a Workspace, so their chips move edit mode to one with real panes (the Keyboard's to one
 * with a terminal where there is one); the Wallpaper and Home chips bring Home back. The Global
 * card stays where it was opened, so a Look is judged against the Workspace in front, and the Dock
 * card stays too: the Dock edited is the one of the page in front (Home, the Assistant, Terminal, Linux apps).
 * Leaving goes back to the place edit mode was opened on, when it is still where edit mode put it.
 *
 * <p>A place is a number: {@link #HOME} for Home, a Workspace's number (from 1) for a Workspace.
 * With no Workspace holding a pane, a Workspace card stays where it is (the fallback: nothing is
 * opened for it, so nothing is left behind). Pure.
 */
public final class EditPlaces {

    /** Home. */
    public static final int HOME = 0;
    /** Stay on the place in front. */
    public static final int STAY = -1;
    /** The Assistant's page, left of Home: Home to every card but the Dock's, whose Dock it has its own of. */
    public static final int ASSISTANT = -2;

    private EditPlaces() {}

    /** Whether {@code card}'s surface is edited on a Workspace rather than on Home. */
    public static boolean onWorkspace(@NonNull EditModeController.Card card) {
        return card == EditModeController.Card.WINDOWS || card == EditModeController.Card.KEYBOARD;
    }

    /**
     * Where a chip for {@code card} moves edit mode: {@link #STAY}, {@link #HOME} or a Workspace.
     *
     * @param front the place in front
     * @param last the Workspace last in front, {@link #HOME} for none
     * @param count how many Workspaces there are
     * @param holdsPane whether Workspace {@code n} holds a pane
     * @param holdsTerminal whether Workspace {@code n} holds a terminal pane
     */
    public static int target(@NonNull EditModeController.Card card, int front, int last, int count,
                             @NonNull IntPredicate holdsPane, @NonNull IntPredicate holdsTerminal) {
        // Global's Look is worn everywhere: it is judged on the place in front.
        if (card == EditModeController.Card.GLOBAL) return STAY;
        // The Dock edited is the one of the page in front: its door keeps that page.
        if (card == EditModeController.Card.BAR) return STAY;
        if (!onWorkspace(card)) return front == HOME ? STAY : HOME;
        if (card == EditModeController.Card.KEYBOARD) {
            int terminal = pick(front, last, count, holdsTerminal);
            if (terminal != STAY) return terminal == front ? STAY : terminal;
        }
        int any = pick(front, last, count, holdsPane);
        return any == front ? STAY : any;
    }

    /** The front Workspace, else the last one, else the first, that {@code fits}; STAY for none. */
    private static int pick(int front, int last, int count, @NonNull IntPredicate fits) {
        if (front > HOME && front <= count && fits.test(front)) return front;
        if (last > HOME && last <= count && fits.test(last)) return last;
        for (int number = 1; number <= count; number++) if (fits.test(number)) return number;
        return STAY;
    }

    /**
     * The place after {@code at} among {@code count} numbered from {@code first}, round to the first;
     * {@link #STAY} with no other.
     */
    public static int next(int at, int first, int count) {
        if (count < 2) return STAY;
        int from = at - first;
        return from < 0 || from >= count - 1 ? first : at + 1;
    }

    /**
     * Where leaving edit mode goes: back to {@code start} (the place it was opened on) when edit
     * mode moved to {@code movedTo} and that is still in front; {@link #STAY} when it never moved,
     * the user moved on since, or {@code start}'s Workspace is gone.
     */
    public static int back(int start, int movedTo, int front, int count) {
        if (movedTo == STAY || start == STAY || front != movedTo || start == front) return STAY;
        if (start != HOME && start > count) return STAY;
        return start;
    }
}
