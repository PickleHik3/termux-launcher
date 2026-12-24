package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.editmode.EditModeController.Card;

import org.junit.Test;

import java.util.function.IntPredicate;

public class EditPlacesTest {

    private static final IntPredicate NONE = n -> false;

    private static IntPredicate only(int... numbers) {
        return n -> {
            for (int number : numbers) if (number == n) return true;
            return false;
        };
    }

    @Test
    public void workspaceAndKeyboardAreEditedOnAWorkspace() {
        assertTrue(EditPlaces.onWorkspace(Card.WINDOWS));
        assertTrue(EditPlaces.onWorkspace(Card.KEYBOARD));
        for (Card card : new Card[] {Card.GLOBAL, Card.WALLPAPER, Card.HOME, Card.BAR}) {
            assertFalse(card.name(), EditPlaces.onWorkspace(card));
        }
    }

    @Test
    public void globalStaysOnTheWorkspaceItWasOpenedOn() {
        assertEquals(EditPlaces.STAY, EditPlaces.target(Card.GLOBAL, 2, 2, 3, only(2), only(2)));
        assertEquals(EditPlaces.STAY,
            EditPlaces.target(Card.GLOBAL, EditPlaces.HOME, 2, 3, only(2), only(2)));
    }

    @Test
    public void homeSideChipsBringHomeBack() {
        for (Card card : new Card[] {Card.WALLPAPER, Card.HOME}) {
            assertEquals(card.name(), EditPlaces.HOME, EditPlaces.target(card, 2, 2, 3, only(2), only(2)));
            assertEquals(card.name(), EditPlaces.STAY,
                EditPlaces.target(card, EditPlaces.HOME, 2, 3, only(2), only(2)));
        }
    }

    @Test
    public void dockDoorKeepsFrontWorkspace() {
        // The Dock of the page in front is the one edited: a Workspace's door stays on it.
        assertEquals(EditPlaces.STAY, EditPlaces.target(Card.BAR, 2, 2, 3, only(2), only(2)));
        assertEquals(EditPlaces.STAY, EditPlaces.target(Card.BAR, EditPlaces.HOME, 2, 3, only(2), only(2)));
    }

    @Test
    public void workspaceChipStaysOnAWorkspaceWithPanes() {
        assertEquals(EditPlaces.STAY, EditPlaces.target(Card.WINDOWS, 2, 1, 3, only(1, 2), NONE));
    }

    @Test
    public void workspaceChipGoesToTheLastUsedFromHome() {
        assertEquals(3, EditPlaces.target(Card.WINDOWS, EditPlaces.HOME, 3, 4, only(1, 3), NONE));
    }

    @Test
    public void workspaceChipLeavesAnEmptyWorkspaceForOneWithPanes() {
        // The waiting Workspace (4) holds nothing; the last used one has gone empty too.
        assertEquals(1, EditPlaces.target(Card.WINDOWS, 4, 2, 4, only(1), NONE));
    }

    @Test
    public void lastUsedPastTheEndIsIgnored() {
        assertEquals(1, EditPlaces.target(Card.WINDOWS, EditPlaces.HOME, 5, 2, only(1), NONE));
    }

    @Test
    public void keyboardChipPrefersAWorkspaceWithATerminal() {
        // Workspace 1 holds only a Linux app; 2 holds a terminal.
        assertEquals(2, EditPlaces.target(Card.KEYBOARD, 1, 1, 3, only(1, 2), only(2)));
        assertEquals(EditPlaces.STAY, EditPlaces.target(Card.KEYBOARD, 2, 1, 3, only(1, 2), only(2)));
    }

    @Test
    public void keyboardChipTakesAnyPanesWithoutATerminal() {
        assertEquals(1, EditPlaces.target(Card.KEYBOARD, EditPlaces.HOME, EditPlaces.HOME, 2, only(1), NONE));
    }

    @Test
    public void noWorkspaceWithPanesStaysWhereItIs() {
        assertEquals(EditPlaces.STAY, EditPlaces.target(Card.WINDOWS, EditPlaces.HOME, 0, 1, NONE, NONE));
        assertEquals(EditPlaces.STAY, EditPlaces.target(Card.KEYBOARD, EditPlaces.HOME, 0, 1, NONE, NONE));
        assertEquals(EditPlaces.STAY, EditPlaces.target(Card.KEYBOARD, 1, 1, 1, NONE, NONE));
    }

    @Test
    public void aStepGoesRoundThePlacesThereAre() {
        assertEquals(1, EditPlaces.next(0, 0, 3));
        assertEquals("the last goes round", 0, EditPlaces.next(2, 0, 3));
        assertEquals("Workspaces count from 1", 1, EditPlaces.next(3, 1, 3));
        // The empty Workspace waiting past the end is in front: on to the first.
        assertEquals(1, EditPlaces.next(4, 1, 3));
        assertEquals(EditPlaces.STAY, EditPlaces.next(0, 0, 1));
        assertEquals(EditPlaces.STAY, EditPlaces.next(1, 1, 0));
    }

    @Test
    public void leavingGoesBackToWhereEditModeOpened() {
        assertEquals(EditPlaces.HOME, EditPlaces.back(EditPlaces.HOME, 2, 2, 3));
        assertEquals(3, EditPlaces.back(3, EditPlaces.HOME, EditPlaces.HOME, 3));
    }

    @Test
    public void leavingStaysWhenEditModeNeverMovedOrTheUserMovedOn() {
        assertEquals(EditPlaces.STAY, EditPlaces.back(EditPlaces.HOME, EditPlaces.STAY, EditPlaces.HOME, 3));
        assertEquals(EditPlaces.STAY, EditPlaces.back(EditPlaces.HOME, 2, 1, 3));
        // Moved away and back again by chips: already Home.
        assertEquals(EditPlaces.STAY, EditPlaces.back(EditPlaces.HOME, EditPlaces.HOME, EditPlaces.HOME, 3));
    }

    @Test
    public void leavingStaysWhenTheStartWorkspaceIsGone() {
        assertEquals(EditPlaces.STAY, EditPlaces.back(4, EditPlaces.HOME, EditPlaces.HOME, 3));
    }
}
