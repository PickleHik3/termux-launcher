package com.termux.app.terminal.inappkeyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.terminal.inappkeyboard.KeyboardOwner.Away;
import com.termux.app.terminal.inappkeyboard.KeyboardOwner.Do;
import com.termux.app.terminal.inappkeyboard.KeyboardOwner.Event;
import com.termux.app.terminal.inappkeyboard.KeyboardOwner.Memory;
import com.termux.app.terminal.inappkeyboard.KeyboardOwner.Raiser;
import com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard.HideReason;
import com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard.ShowReason;

import org.junit.Test;

/**
 * The keyboard model (project-docs/active/keyboard-model-2026-12-03.md), line by line: whoever
 * raised the keyboard lowers it. Each test drives an owner the way the keyboard does (an event,
 * then the show or hide it answers, which the keyboard reports back).
 */
public class KeyboardOwnerTest {

    /** An owner and the keyboard it answers for, up or down. */
    private static final class Board {
        final KeyboardOwner owner = new KeyboardOwner();
        boolean up;

        Do on(Event event) {
            Do answer = owner.on(event, up);
            if (answer == Do.SHOW) show(ShowReason.RETURN);
            else if (answer == Do.HIDE) {
                boolean parks = event == Event.HOME_ARRIVED || event == Event.DRAWER_SCROLLED;
                hide(parks ? HideReason.PARKED : HideReason.USER_EVENT);
            }
            invariant(event.name());
            return answer;
        }

        void show(ShowReason reason) {
            owner.shown(reason, up);
            up = true;
            invariant(reason.name());
        }

        void hide(HideReason reason) {
            owner.hidden(reason);
            up = false;
            invariant(reason.name());
        }

        /** An owner is set exactly while the keyboard is up or parked. */
        void invariant(String after) {
            assertEquals("owner set <=> up or parked, after " + after,
                up || owner.away() != Away.NONE, owner.owner() != null);
        }
    }

    private static Board raisedByYou() {
        Board b = new Board();
        b.show(ShowReason.TERMINAL_TAP);
        return b;
    }

    // ---- Raised by you -----------------------------------------------------------------------

    @Test public void aTerminalTapAPullUpAndTheKeyboardKeyAreYouRaisingIt() {
        for (ShowReason reason : new ShowReason[] {ShowReason.TERMINAL_TAP, ShowReason.KEYBOARD_ACTION, ShowReason.TOOL}) {
            Board b = new Board();
            b.show(reason);
            assertEquals(reason.name(), Raiser.USER, b.owner.owner());
        }
        Board b = new Board();
        assertEquals(Do.SHOW, b.on(Event.PULL_UP));
        assertEquals(Raiser.USER, b.owner.owner());
        Board tap = new Board();
        assertEquals(Do.SHOW, tap.on(Event.TERMINAL_TAP));
        assertEquals(Raiser.USER, tap.owner.owner());
    }

    @Test public void raisedByYouItStaysUpThroughEverythingThatIsNotYouLoweringIt() {
        Event[] nobodyLowers = {Event.WINDOW_CLOSED, Event.SHELL_EXITED, Event.FOCUS_MOVED,
            Event.LEFT_LAUNCHER, Event.RETURNED, Event.FIELD_LEFT, Event.ENTRY_CLOSED,
            Event.DRAWER_SEARCH_ENDED, Event.DRAWER_CLOSED, Event.HOME_LEFT, Event.FIELD_FOCUSED,
            Event.ENTRY_OPENED, Event.DRAWER_SEARCH_OPENED};
        for (Event event : nobodyLowers) {
            Board b = raisedByYou();
            assertEquals(event.name(), Do.NOTHING, b.on(event));
            assertTrue(event.name(), b.up);
            assertEquals(event.name(), Raiser.USER, b.owner.owner());
        }
    }

    @Test public void onlyYouLowerIt() {
        Board b = raisedByYou();
        assertEquals("handle, Back, hide key, popup close", Do.HIDE, b.on(Event.PUT_AWAY));
        assertFalse(b.up);
        assertNull(b.owner.owner());
        // Back and the hide key run the keyboard's own hide: the same.
        for (HideReason reason : new HideReason[] {HideReason.USER_EVENT, HideReason.KEYBOARD_ACTION, HideReason.TOOL}) {
            Board c = raisedByYou();
            c.hide(reason);
            assertNull(reason.name(), c.owner.owner());
        }
    }

    // ---- Raised by something else ------------------------------------------------------------

    @Test public void raisedBySomethingElseItGoesWhenThatThingEnds() {
        Object[][] table = {
            {Event.FIELD_FOCUSED, Event.FIELD_LEFT, Raiser.FIELD},
            {Event.ENTRY_OPENED, Event.ENTRY_CLOSED, Raiser.ENTRY},
            {Event.DRAWER_SEARCH_OPENED, Event.DRAWER_SEARCH_ENDED, Raiser.DRAWER_SEARCH},
        };
        for (Object[] row : table) {
            Board b = new Board();
            assertEquals(Do.SHOW, b.on((Event) row[0]));
            assertEquals(row[2], b.owner.owner());
            assertEquals(row[1].toString(), Do.HIDE, b.on((Event) row[1]));
            assertFalse(b.up);
            assertNull(b.owner.owner());
        }
    }

    @Test public void theShowReasonNamesTheRaiser() {
        assertEquals(Raiser.FIELD, KeyboardOwner.raiserFor(ShowReason.FOCUS));
        assertEquals(Raiser.ENTRY, KeyboardOwner.raiserFor(ShowReason.TEXT_ENTRY));
        assertEquals(Raiser.DRAWER_SEARCH, KeyboardOwner.raiserFor(ShowReason.DRAWER_SEARCH));
        assertNull(KeyboardOwner.raiserFor(ShowReason.FIRST_ENABLE));
        assertNull(KeyboardOwner.raiserFor(ShowReason.RETURN));
    }

    @Test public void unlessYouRaisedItYourselfMeanwhile() {
        for (ShowReason claim : new ShowReason[] {ShowReason.TERMINAL_TAP, ShowReason.KEYBOARD_ACTION}) {
            Board b = new Board();
            b.on(Event.FIELD_FOCUSED);
            b.show(claim);
            assertEquals(claim.name(), Do.NOTHING, b.on(Event.FIELD_LEFT));
            assertTrue(claim.name(), b.up);
        }
        Board pulled = new Board();
        pulled.on(Event.ENTRY_OPENED);
        assertEquals("a pull-up on a keyboard up claims it", Do.NOTHING, pulled.on(Event.PULL_UP));
        assertEquals(Do.NOTHING, pulled.on(Event.ENTRY_CLOSED));
        assertTrue(pulled.up);
    }

    @Test public void somethingElseAskingForAKeyboardAlreadyUpOwnsNothing() {
        Board b = raisedByYou();
        assertEquals(Do.NOTHING, b.on(Event.FIELD_FOCUSED));
        assertEquals(Raiser.USER, b.owner.owner());
        assertEquals(Do.NOTHING, b.on(Event.FIELD_LEFT));
        assertTrue(b.up);
    }

    @Test public void aFieldLeftForAnotherWindowGoesToo() {
        // E23: focus moving to another window is the field ending (the policy reports it).
        Board b = new Board();
        b.on(Event.FIELD_FOCUSED);
        b.on(Event.FOCUS_MOVED);
        assertTrue("focus moving alone lowers nothing", b.up);
        assertEquals(Do.HIDE, b.on(Event.FIELD_LEFT));
    }

    // ---- Down by you is away for now ---------------------------------------------------------

    @Test public void downByYouATapAFieldOrAPullUpBringsItBack() {
        for (Event back : new Event[] {Event.TERMINAL_TAP, Event.FIELD_FOCUSED, Event.PULL_UP}) {
            Board b = raisedByYou();
            b.on(Event.PUT_AWAY);
            assertEquals(back.name(), Do.SHOW, b.on(back));
            assertTrue(back.name(), b.up);
        }
    }

    // ---- Places ------------------------------------------------------------------------------

    @Test public void workspaceToHomeToWorkspaceSlidesDownAndComesBack() {
        Board b = raisedByYou();
        assertEquals(Do.HIDE, b.on(Event.HOME_ARRIVED));
        assertFalse(b.up);
        assertEquals(Away.HOME, b.owner.away());
        assertEquals("still yours while away", Raiser.USER, b.owner.owner());
        assertEquals(Do.SHOW, b.on(Event.HOME_LEFT));
        assertTrue(b.up);
        assertEquals(Away.NONE, b.owner.away());
    }

    @Test public void aKeyboardDownOnTheWayHomeStaysDownOnTheWayBack() {
        Board b = new Board();
        assertEquals(Do.NOTHING, b.on(Event.HOME_ARRIVED));
        assertEquals(Do.NOTHING, b.on(Event.HOME_LEFT));
        assertFalse(b.up);
        Board put = raisedByYou();
        put.on(Event.HOME_ARRIVED);
        put.on(Event.PUT_AWAY);
        assertEquals("put away on Home: nothing comes back", Do.NOTHING, put.on(Event.HOME_LEFT));
    }

    @Test public void theDrawersScrollPutsItAwayAndItsCloseBringsBackAKeyboardYouRaised() {
        Board b = raisedByYou();
        assertEquals(Do.HIDE, b.on(Event.DRAWER_SCROLLED));
        assertEquals("Home's return is not the drawer's", Do.NOTHING, b.on(Event.HOME_LEFT));
        assertEquals(Do.SHOW, b.on(Event.DRAWER_CLOSED));
        assertTrue(b.up);
        Board search = new Board();
        search.on(Event.DRAWER_SEARCH_OPENED);
        search.on(Event.DRAWER_SCROLLED);
        assertEquals(Do.NOTHING, search.on(Event.DRAWER_SEARCH_ENDED));
        assertEquals("the search's keyboard does not come back", Do.NOTHING, search.on(Event.DRAWER_CLOSED));
        assertFalse(search.up);
    }

    @Test public void aTapWhileAwayMakesItUpHereAndNothingComesBackTwice() {
        Board b = raisedByYou();
        b.on(Event.HOME_ARRIVED);
        b.on(Event.TERMINAL_TAP);
        assertTrue(b.up);
        assertEquals(Away.NONE, b.owner.away());
        assertEquals(Do.NOTHING, b.on(Event.HOME_LEFT));
    }

    // ---- Restart -----------------------------------------------------------------------------

    @Test public void aRestartRemembersUpOrDown() {
        Board up = raisedByYou();
        assertEquals(Memory.UP, up.owner.memory(up.up));
        Board down = raisedByYou();
        down.on(Event.PUT_AWAY);
        assertEquals(Memory.DOWN, down.owner.memory(down.up));
        Board home = raisedByYou();
        home.on(Event.HOME_ARRIVED);
        assertEquals(Memory.UP_AWAY_HOME, home.owner.memory(home.up));
        Board drawer = raisedByYou();
        drawer.on(Event.DRAWER_SCROLLED);
        assertEquals("the drawer does not outlive a restart", Memory.UP, drawer.owner.memory(drawer.up));
        Board field = new Board();
        field.on(Event.FIELD_FOCUSED);
        assertEquals("a field's keyboard goes with the field", Memory.DOWN, field.owner.memory(field.up));
    }

    @Test public void aRestartBringsBackWhatItRemembered() {
        KeyboardOwner owner = new KeyboardOwner();
        assertTrue(owner.restore(Memory.UP));
        assertEquals(Raiser.USER, owner.owner());
        assertFalse(owner.restore(Memory.DOWN));
        assertNull(owner.owner());
        assertFalse("down on Home", owner.restore(Memory.UP_AWAY_HOME));
        assertEquals(Away.HOME, owner.away());
        assertEquals("back with the Workspace", Do.SHOW, owner.on(Event.HOME_LEFT, false));
    }

    // ---- Review round 2 -----------------------------------------------------------------------

    @Test public void aPlaceParksAnyKeyboardAndItsRaiserEndingWhileParkedDropsIt() {
        for (Event raise : new Event[] {Event.FIELD_FOCUSED, Event.ENTRY_OPENED, Event.DRAWER_SEARCH_OPENED}) {
            Board b = new Board();
            b.on(raise);
            assertEquals(raise.name(), Do.HIDE, b.on(Event.DRAWER_SCROLLED));
            assertFalse(raise.name(), b.up);
            assertEquals(raise.name() + ": still its owner", Away.DRAWER, b.owner.away());
            assertEquals(raise.name() + ": back with the drawer", Do.SHOW, b.on(Event.DRAWER_CLOSED));
            assertTrue(raise.name(), b.up);
        }
        Event[][] ends = {
            {Event.FIELD_FOCUSED, Event.FIELD_LEFT}, {Event.ENTRY_OPENED, Event.ENTRY_CLOSED},
            {Event.DRAWER_SEARCH_OPENED, Event.DRAWER_SEARCH_ENDED}};
        for (Event[] row : ends) {
            Board home = new Board();
            home.on(row[0]);
            assertEquals(Do.HIDE, home.on(Event.HOME_ARRIVED));
            assertEquals(Do.NOTHING, home.on(row[1]));
            assertEquals(row[1].name() + " while parked: nothing returns", Do.NOTHING, home.on(Event.HOME_LEFT));
            assertFalse(row[1].name(), home.up);
        }
    }

    @Test public void aShowThatNamesNobodyIsYours() {
        for (ShowReason reason : new ShowReason[] {ShowReason.FIRST_ENABLE, ShowReason.HEIGHT_ADJUSTMENT}) {
            Board b = new Board();
            b.show(reason);
            assertEquals(reason.name(), Raiser.USER, b.owner.owner());
        }
        Board field = new Board();
        field.on(Event.FIELD_FOCUSED);
        field.hide(HideReason.WALL_PAGE);
        field.show(ShowReason.RETURN);
        assertEquals("a return with nobody parked is yours", Raiser.USER, field.owner.owner());
    }

    @Test public void everyHideButAParkClearsTheOwner() {
        for (HideReason reason : new HideReason[] {HideReason.KEYBOARD_ACTION, HideReason.USER_EVENT,
                HideReason.TOOL, HideReason.FOCUS, HideReason.DRAWER_SEARCH, HideReason.WALL_PAGE,
                HideReason.DESTROYED}) {
            Board b = raisedByYou();
            b.hide(reason);
            assertNull(reason.name(), b.owner.owner());
            b.show(ShowReason.FIRST_ENABLE);
            assertEquals(reason.name() + ": undone, it is yours", Raiser.USER, b.owner.owner());
        }
    }

    @Test public void aHardwareKeyboardOrTheSettingOffParksAndTheReturnKeepsTheRaiser() {
        HideReason[] reasons = {HideReason.HARDWARE_KEYBOARD, HideReason.PREFERENCE_DISABLED};
        Away[] aways = {Away.HARDWARE, Away.OFF};
        for (int i = 0; i < reasons.length; i++) {
            Board b = new Board();
            b.on(Event.FIELD_FOCUSED);
            b.hide(reasons[i]);
            assertEquals(Raiser.FIELD, b.owner.owner());
            assertEquals(aways[i], b.owner.away());
            b.show(ShowReason.FIRST_ENABLE);
            assertEquals("a field's keyboard stays a field's", Raiser.FIELD, b.owner.owner());
            assertEquals(Away.NONE, b.owner.away());
            assertEquals(Do.HIDE, b.on(Event.FIELD_LEFT));
        }
        Board yours = raisedByYou();
        yours.hide(HideReason.HARDWARE_KEYBOARD);
        assertEquals("never written down for a hardware keyboard", Memory.UP, yours.owner.memory(yours.up));
    }

    @Test public void aPersonsHideOfAParkedKeyboardEndsTheParkToo() {
        for (HideReason reason : new HideReason[] {HideReason.KEYBOARD_ACTION, HideReason.USER_EVENT, HideReason.TOOL}) {
            Board b = raisedByYou();
            b.on(Event.HOME_ARRIVED);
            b.hide(reason);
            assertNull(reason.name(), b.owner.owner());
            assertEquals(Away.NONE, b.owner.away());
            assertEquals("nothing comes back", Do.NOTHING, b.on(Event.HOME_LEFT));
            assertFalse(b.up);
        }
        Board landing = raisedByYou();
        landing.on(Event.DRAWER_SCROLLED);
        landing.hide(HideReason.PARKED);
        assertEquals("the place's own landing hide keeps the park", Do.SHOW, landing.on(Event.DRAWER_CLOSED));
    }

    @Test public void restoreKeepsOnlyAKeyboardYouRaised() {
        KeyboardOwner o = new KeyboardOwner();
        for (Raiser raiser : new Raiser[] {Raiser.FIELD, Raiser.ENTRY, Raiser.DRAWER_SEARCH}) {
            for (Away away : Away.values()) {
                assertFalse(raiser + "/" + away, o.restoreState(raiser, away));
                assertNull(o.owner());
                assertEquals(Away.NONE, o.away());
            }
        }
        assertTrue(o.restoreState(Raiser.USER, Away.NONE));
        assertTrue("the drawer is gone", o.restoreState(Raiser.USER, Away.DRAWER));
        assertEquals(Away.NONE, o.away());
        assertTrue("a hardware keyboard is looked at again", o.restoreState(Raiser.USER, Away.HARDWARE));
        assertTrue(o.restoreState(Raiser.USER, Away.OFF));
        assertFalse(o.restoreState(Raiser.USER, Away.HOME));
        assertEquals(Away.HOME, o.away());
        assertFalse(o.restoreState(null, Away.NONE));
        assertNull(o.owner());
    }

    @Test public void aKeyboardAnEntryRaisedIsDownAfterARestart() {
        Board entry = new Board();
        entry.on(Event.ENTRY_OPENED);
        assertEquals(Memory.DOWN, entry.owner.memory(entry.up));
        Board away = raisedByYou();
        away.on(Event.HOME_ARRIVED);
        assertEquals("yours still comes back", Memory.UP_AWAY_HOME, away.owner.memory(away.up));
    }

    @Test public void focusMovingFromAFieldRaisedWindowToATerminalTapKeepsTheKeyboardAsYours() {
        Board b = new Board();
        b.on(Event.FIELD_FOCUSED);
        b.on(Event.FOCUS_MOVED);
        // The terminal tap that takes the focus claims the keyboard (it is up already).
        assertEquals(Do.NOTHING, b.on(Event.TERMINAL_TAP));
        assertEquals(Raiser.USER, b.owner.owner());
        // The field's window then loses focus: it ended, and the keyboard stays.
        assertEquals(Do.NOTHING, b.on(Event.FIELD_LEFT));
        assertTrue(b.up);
        assertEquals(Raiser.USER, b.owner.owner());
        assertEquals(Memory.UP, b.owner.memory(b.up));
    }
}
