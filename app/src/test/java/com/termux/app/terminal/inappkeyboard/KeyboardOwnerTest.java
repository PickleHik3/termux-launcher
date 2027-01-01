package com.termux.app.terminal.inappkeyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.terminal.TerminalFocus.Cause;
import com.termux.app.terminal.inappkeyboard.KeyboardOwner.Away;
import com.termux.app.terminal.inappkeyboard.KeyboardOwner.Do;
import com.termux.app.terminal.inappkeyboard.KeyboardOwner.Event;
import com.termux.app.terminal.inappkeyboard.KeyboardOwner.Memory;
import com.termux.app.terminal.inappkeyboard.KeyboardOwner.Outcome;
import com.termux.app.terminal.inappkeyboard.KeyboardOwner.PageChange;
import com.termux.app.terminal.inappkeyboard.KeyboardOwner.Raiser;
import com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard.HideReason;
import com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard.ShowReason;

import org.junit.Test;

import java.util.Random;

/**
 * The keyboard model (project-docs/active/keyboard-model-2026-12-03.md), line by line: whoever
 * raised the keyboard lowers it. Each test drives an owner the way the keyboard does (an event,
 * then the show or hide it answers, which the keyboard reports back).
 */
public class KeyboardOwnerTest {

    /**
     * An owner and the keyboard it answers for, the way {@link TermuxInAppKeyboard} drives it: an
     * event's answer is run and confirmed, by default as applied at once.
     */
    private static final class Board {
        final KeyboardOwner owner = new KeyboardOwner();

        boolean up() {
            return owner.up();
        }

        Do on(Event event) {
            return on(event, Outcome.APPLIED);
        }

        Do on(Event event, Outcome outcome) {
            Do answer = owner.on(event);
            if (answer == Do.SHOW) {
                owner.showDone(KeyboardOwner.raiserOf(event), false, outcome);
            } else if (answer == Do.HIDE) {
                Away place = KeyboardOwner.parksAt(event);
                owner.hideDone(place != Away.NONE ? HideReason.PARKED : endsWith(event), place, outcome);
            }
            invariant(event.name());
            return answer;
        }

        /** The reason the launcher hides the keyboard with for {@code event}. */
        private static HideReason endsWith(Event event) {
            switch (event) {
                case PUT_AWAY: return HideReason.KEYBOARD_ACTION;
                case ENTRY_CLOSED: return HideReason.TOOL;
                case FIELD_LEFT: return HideReason.FOCUS;
                case DRAWER_SEARCH_ENDED: return HideReason.DRAWER_SEARCH;
                default: return HideReason.USER_EVENT;
            }
        }

        void show(ShowReason reason) {
            show(reason, Outcome.APPLIED);
        }

        void show(ShowReason reason, Outcome outcome) {
            owner.showDone(KeyboardOwner.raiserFor(reason), KeyboardOwner.claims(reason), outcome);
            invariant(reason.name());
        }

        void hide(HideReason reason) {
            hide(reason, Away.NONE, Outcome.APPLIED);
        }

        void hide(HideReason reason, Away parkTo, Outcome outcome) {
            owner.hideDone(reason, reason == HideReason.HARDWARE_KEYBOARD ? Away.HARDWARE : parkTo, outcome);
            invariant(reason.name());
        }

        void invariant(String after) {
            KeyboardOwnerTest.invariant(owner, after);
        }
    }

    /** Invariants A and C (the class's Javadoc), after {@code after}. */
    static void invariant(KeyboardOwner owner, String after) {
        boolean parked = owner.away() != Away.NONE;
        assertEquals("A: owner set <=> up or parked, after " + after,
            owner.up() || parked, owner.owner() != null);
        assertFalse("A: parked means down, after " + after, parked && owner.up());
        Memory memory = owner.memory();
        assertTrue("C: only yours is remembered up, after " + after,
            memory == Memory.DOWN || owner.owner() == Raiser.USER || owner.lent());
        assertEquals("C: away for Home is remembered as such, after " + after,
            owner.lent() && owner.owner() != Raiser.USER || owner.owner() == Raiser.USER && owner.away() == Away.HOME,
            memory == Memory.UP_AWAY_HOME);
        assertFalse("a lent keyboard is somebody's and not at its park, after " + after,
            owner.lent() && (owner.owner() == null || owner.away() == Away.HOME));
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
            assertTrue(event.name(), b.up());
            assertEquals(event.name(), Raiser.USER, b.owner.owner());
        }
    }

    @Test public void onlyYouLowerIt() {
        Board b = raisedByYou();
        assertEquals("handle, Back, hide key, popup close", Do.HIDE, b.on(Event.PUT_AWAY));
        assertFalse(b.up());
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
            {Event.MOUSE_MODE_RAISED, Event.MOUSE_MODE_ENDED, Raiser.MOUSE_MODE},
            {Event.EDITOR_OPENED, Event.EDITOR_CLOSED, Raiser.EDITOR},
        };
        for (Object[] row : table) {
            Board b = new Board();
            assertEquals(Do.SHOW, b.on((Event) row[0]));
            assertEquals(row[2], b.owner.owner());
            assertEquals(row[1].toString(), Do.HIDE, b.on((Event) row[1]));
            assertFalse(b.up());
            assertNull(b.owner.owner());
        }
    }

    /** Round 9 (Codex) #4: a place coming back while disabled forgets its park; up when enabled again. */
    @Test public void aPlaceComingBackWhileDisabledForgetsItsPark() {
        Object[][] rows = {{Event.HOME_ARRIVED, Event.HOME_LEFT}, {Event.DRAWER_SCROLLED, Event.DRAWER_CLOSED}};
        for (Object[] row : rows) {
            Board b = raisedByYou();
            assertEquals(Do.HIDE, b.on((Event) row[0]));
            b.owner.hideDone(HideReason.PREFERENCE_DISABLED, Away.NONE, Outcome.APPLIED);
            assertNotNull("disabling keeps a park", b.owner.owner());
            b.owner.onWhileDisabled((Event) row[1]);
            assertNull(row[1].toString(), b.owner.owner());
            assertEquals(Away.NONE, b.owner.away());
            assertFalse("nothing goes up while disabled", b.up());
            assertTrue("up when switched on again", b.owner.enabledAgain(false, false));
        }
        // Still on Home: the park stays, and switching it on keeps it away.
        Board home = raisedByYou();
        home.on(Event.HOME_ARRIVED);
        home.owner.onWhileDisabled(Event.FOCUS_MOVED);
        home.owner.onWhileDisabled(Event.PULL_UP);
        assertEquals(Away.HOME, home.owner.away());
        assertFalse(home.owner.enabledAgain(false, false));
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
            assertTrue(claim.name(), b.up());
        }
        Board pulled = new Board();
        pulled.on(Event.ENTRY_OPENED);
        assertEquals("a pull-up on a keyboard up claims it", Do.NOTHING, pulled.on(Event.PULL_UP));
        assertEquals(Do.NOTHING, pulled.on(Event.ENTRY_CLOSED));
        assertTrue(pulled.up());
    }

    @Test public void aFieldLeftForAnotherWindowGoesToo() {
        // E23: focus moving to another window is the field ending (the policy reports it).
        Board b = new Board();
        b.on(Event.FIELD_FOCUSED);
        b.on(Event.FOCUS_MOVED);
        assertTrue("focus moving alone lowers nothing", b.up());
        assertEquals(Do.HIDE, b.on(Event.FIELD_LEFT));
    }

    // ---- Down by you is away for now ---------------------------------------------------------

    @Test public void downByYouATapAFieldOrAPullUpBringsItBack() {
        for (Event back : new Event[] {Event.TERMINAL_TAP, Event.FIELD_FOCUSED, Event.PULL_UP}) {
            Board b = raisedByYou();
            b.on(Event.PUT_AWAY);
            assertEquals(back.name(), Do.SHOW, b.on(back));
            assertTrue(back.name(), b.up());
        }
    }

    // ---- Places ------------------------------------------------------------------------------

    @Test public void workspaceToHomeToWorkspaceSlidesDownAndComesBack() {
        Board b = raisedByYou();
        assertEquals(Do.HIDE, b.on(Event.HOME_ARRIVED));
        assertFalse(b.up());
        assertEquals(Away.HOME, b.owner.away());
        assertEquals("still yours while away", Raiser.USER, b.owner.owner());
        assertEquals(Do.SHOW, b.on(Event.HOME_LEFT));
        assertTrue(b.up());
        assertEquals(Away.NONE, b.owner.away());
    }

    @Test public void whatRaisesAKeyboardAwayForHomeLowersItThereAndTheWorkspaceGetsItBack() {
        Event[][] raises = {{Event.DRAWER_SEARCH_OPENED, Event.DRAWER_SEARCH_ENDED},
            {Event.ENTRY_OPENED, Event.ENTRY_CLOSED}, {Event.FIELD_FOCUSED, Event.FIELD_LEFT}};
        for (Event[] raise : raises) {
            Board b = raisedByYou();
            b.on(Event.HOME_ARRIVED);
            assertEquals(Do.SHOW, b.on(raise[0]));
            assertEquals("its raiser's while Home is in front", KeyboardOwner.raiserOf(raise[0]), b.owner.owner());
            assertEquals("a restart keeps it for the Workspace", Memory.UP_AWAY_HOME, b.owner.memory());
            // The close runs as a move, whose landing is confirmed as the same hide again.
            assertEquals("goes with what raised it", Do.HIDE, b.on(raise[1], Outcome.DEFERRED));
            b.hide(Board.endsWith(raise[1]));
            assertEquals(raise[0].name(), Away.HOME, b.owner.away());
            assertEquals("the Workspace gets it back", Do.SHOW, b.on(Event.HOME_LEFT));
            assertEquals(Raiser.USER, b.owner.owner());
        }
        // The drawer's list scrolled it away before the drawer closed.
        Board scrolled = raisedByYou();
        scrolled.on(Event.HOME_ARRIVED);
        scrolled.on(Event.DRAWER_SEARCH_OPENED);
        scrolled.on(Event.DRAWER_SCROLLED);
        scrolled.on(Event.DRAWER_SEARCH_ENDED);
        assertEquals("Home stays without it", Do.NOTHING, scrolled.on(Event.DRAWER_CLOSED));
        assertEquals(Do.SHOW, scrolled.on(Event.HOME_LEFT));
        // Home left with it still up: it is where you had it.
        Board left = raisedByYou();
        left.on(Event.HOME_ARRIVED);
        left.on(Event.DRAWER_SEARCH_OPENED);
        assertEquals(Do.NOTHING, left.on(Event.HOME_LEFT));
        assertEquals(Raiser.USER, left.owner.owner());
        assertEquals("the search's end leaves it", Do.NOTHING, left.on(Event.DRAWER_SEARCH_ENDED));
        assertTrue(left.up());
        // The keyboard key on Home: down for good.
        Board key = raisedByYou();
        key.on(Event.HOME_ARRIVED);
        key.on(Event.DRAWER_SEARCH_OPENED);
        key.on(Event.PUT_AWAY);
        assertEquals(Do.NOTHING, key.on(Event.HOME_LEFT));
    }

    /** It comes along to the Assistant beside a Workspace, lent: what puts it down there, the Workspace gets it back. */
    @Test public void theAssistantBesideAWorkspaceOnlyBorrowsTheKeyboardItComesWith() {
        for (HideReason lower : new HideReason[] {HideReason.USER_EVENT, HideReason.TOOL, HideReason.FOCUS, HideReason.WALL_PAGE}) {
            Board b = raisedByYou();
            assertEquals(Do.NOTHING, b.on(Event.ASSISTANT_ARRIVED));
            assertTrue("it stays up", b.up());
            b.hide(lower);
            assertEquals(lower.name(), Do.SHOW, b.on(Event.HOME_LEFT));
        }
        // Left with it up, it is the Workspace's as before; Home in between parks it.
        Board up = raisedByYou();
        up.on(Event.ASSISTANT_ARRIVED);
        assertEquals(Do.NOTHING, up.on(Event.HOME_LEFT));
        assertFalse(up.owner.lent());
        Board home = raisedByYou();
        home.on(Event.ASSISTANT_ARRIVED);
        assertEquals(Do.HIDE, home.on(Event.HOME_ARRIVED));
        assertEquals(Do.SHOW, home.on(Event.HOME_LEFT));
        // Reached from the drawer whose list had put it away, or with a hardware keyboard: it comes up there, lent.
        for (Event[] away : new Event[][] {{Event.DRAWER_SCROLLED, Event.DRAWER_CLOSED}, {null, Event.HARDWARE_KEYBOARD_GONE}}) {
            Board parked = raisedByYou();
            if (away[0] != null) parked.on(away[0]);
            else parked.hide(HideReason.HARDWARE_KEYBOARD);
            parked.on(Event.ASSISTANT_ARRIVED);
            assertEquals(Do.SHOW, parked.on(away[1]));
            parked.hide(HideReason.USER_EVENT);
            assertEquals(away[1].name(), Do.SHOW, parked.on(Event.HOME_LEFT));
        }
        // The keyboard key there, and one that was down or a field's: nothing comes back.
        Board key = raisedByYou();
        key.on(Event.ASSISTANT_ARRIVED);
        key.on(Event.PUT_AWAY);
        assertEquals(Do.NOTHING, key.on(Event.HOME_LEFT));
        Board field = new Board();
        field.on(Event.ASSISTANT_ARRIVED);
        field.on(Event.FIELD_FOCUSED);
        field.hide(HideReason.USER_EVENT);
        assertEquals(Do.NOTHING, field.on(Event.HOME_LEFT));
    }

    /** What you raise on Home is Home's: whatever puts it down there, the Workspace gets its own back. */
    @Test public void whatYouRaiseOnHomeGoesDownThereAndTheWorkspaceGetsItsOwnBack() {
        Event[][] raises = {{Event.TERMINAL_TAP}, {Event.PULL_UP}, {Event.FIELD_FOCUSED, Event.TERMINAL_TAP},
            {Event.DRAWER_SEARCH_OPENED, Event.PULL_UP}, {Event.FIELD_FOCUSED}, {Event.ENTRY_OPENED}};
        HideReason[] lowers = {HideReason.WALL_PAGE, HideReason.USER_EVENT, HideReason.TOOL, HideReason.FOCUS};
        for (Event[] raise : raises) for (HideReason lower : lowers) for (boolean moves : new boolean[] {false, true}) {
            String at = java.util.Arrays.toString(raise) + " " + lower + (moves ? " as a move" : "");
            Board b = raisedByYou();
            b.on(Event.HOME_ARRIVED);
            for (Event event : raise) b.on(event);
            assertTrue(at, b.up());
            b.hide(lower, Away.NONE, moves ? Outcome.DEFERRED : Outcome.APPLIED);
            if (moves) b.hide(lower);
            assertFalse(at, b.up());
            assertEquals(at, Do.SHOW, b.on(Event.HOME_LEFT));
            assertTrue(at, b.up());
            assertEquals(at, Raiser.USER, b.owner.owner());
            // With the Workspace's down it is Home's alone, and ends with it.
            Board down = new Board();
            down.on(Event.HOME_ARRIVED);
            for (Event event : raise) down.on(event);
            down.hide(lower, Away.NONE, moves ? Outcome.DEFERRED : Outcome.APPLIED);
            if (moves) down.hide(lower);
            assertEquals(at, Do.NOTHING, down.on(Event.HOME_LEFT));
            assertFalse(at, down.up());
        }
        // Raised on Home twice over, and a tap beside the terminal between.
        Board twice = raisedByYou();
        twice.on(Event.HOME_ARRIVED);
        twice.on(Event.TERMINAL_TAP);
        twice.on(Event.HOME_TERMINAL_PUT_AWAY);
        twice.on(Event.TERMINAL_TAP);
        twice.hide(HideReason.WALL_PAGE);
        assertEquals(Do.SHOW, twice.on(Event.HOME_LEFT));
        // Put down again before the first move landed (Back twice): still the Workspace's.
        for (HideReason again : new HideReason[] {HideReason.USER_EVENT, HideReason.TOOL}) {
            Board quick = raisedByYou();
            quick.on(Event.HOME_ARRIVED);
            quick.on(Event.TERMINAL_TAP);
            quick.hide(HideReason.USER_EVENT, Away.NONE, Outcome.DEFERRED);
            quick.hide(again, Away.NONE, Outcome.DEFERRED);
            quick.hide(again);
            assertEquals(again.name(), Do.SHOW, quick.on(Event.HOME_LEFT));
        }
        // And Back while it still slides down for Home's arrival.
        Board early = raisedByYou();
        early.on(Event.HOME_ARRIVED, Outcome.DEFERRED);
        early.hide(HideReason.USER_EVENT, Away.NONE, Outcome.DEFERRED);
        early.hide(HideReason.USER_EVENT);
        assertEquals(Do.SHOW, early.on(Event.HOME_LEFT));
        // Landed, a hide by you is one of its own, and ends the park.
        Board landed = raisedByYou();
        landed.on(Event.HOME_ARRIVED, Outcome.DEFERRED);
        landed.hide(HideReason.PARKED, Away.HOME, Outcome.APPLIED);
        landed.hide(HideReason.USER_EVENT);
        assertEquals(Do.NOTHING, landed.on(Event.HOME_LEFT));
        // Home left with it up: the Workspace's from then on, and down for good when it goes down there.
        Board left = raisedByYou();
        left.on(Event.HOME_ARRIVED);
        left.on(Event.TERMINAL_TAP);
        assertEquals(Do.NOTHING, left.on(Event.HOME_LEFT));
        left.hide(HideReason.USER_EVENT);
        assertNull(left.owner.owner());
        // The keyboard key on Home: down for good.
        Board key = raisedByYou();
        key.on(Event.HOME_ARRIVED);
        key.on(Event.TERMINAL_TAP);
        key.on(Event.PUT_AWAY);
        assertEquals(Do.NOTHING, key.on(Event.HOME_LEFT));
    }

    @Test public void aKeyboardDownOnTheWayHomeStaysDownOnTheWayBack() {
        Board b = new Board();
        assertEquals(Do.NOTHING, b.on(Event.HOME_ARRIVED));
        assertEquals(Do.NOTHING, b.on(Event.HOME_LEFT));
        assertFalse(b.up());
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
        assertTrue(b.up());
        Board search = new Board();
        search.on(Event.DRAWER_SEARCH_OPENED);
        search.on(Event.DRAWER_SCROLLED);
        assertEquals(Do.NOTHING, search.on(Event.DRAWER_SEARCH_ENDED));
        assertEquals("the search's keyboard does not come back", Do.NOTHING, search.on(Event.DRAWER_CLOSED));
        assertFalse(search.up());
    }

    @Test public void aTapWhileAwayMakesItUpHereAndNothingComesBackTwice() {
        Board b = raisedByYou();
        b.on(Event.HOME_ARRIVED);
        b.on(Event.TERMINAL_TAP);
        assertTrue(b.up());
        assertEquals(Away.NONE, b.owner.away());
        assertEquals(Do.NOTHING, b.on(Event.HOME_LEFT));
    }

    // ---- Restart -----------------------------------------------------------------------------

    @Test public void aRestartRemembersUpOrDown() {
        Board up = raisedByYou();
        assertEquals(Memory.UP, up.owner.memory());
        Board down = raisedByYou();
        down.on(Event.PUT_AWAY);
        assertEquals(Memory.DOWN, down.owner.memory());
        Board home = raisedByYou();
        home.on(Event.HOME_ARRIVED);
        assertEquals(Memory.UP_AWAY_HOME, home.owner.memory());
        Board drawer = raisedByYou();
        drawer.on(Event.DRAWER_SCROLLED);
        assertEquals("the drawer does not outlive a restart", Memory.UP, drawer.owner.memory());
        Board field = new Board();
        field.on(Event.FIELD_FOCUSED);
        assertEquals("a field's keyboard goes with the field", Memory.DOWN, field.owner.memory());
    }

    @Test public void aRestartBringsBackWhatItRemembered() {
        KeyboardOwner owner = new KeyboardOwner();
        assertTrue(owner.restore(Memory.UP));
        assertEquals(Raiser.USER, owner.owner());
        assertFalse(owner.restore(Memory.DOWN));
        assertNull(owner.owner());
        assertFalse("down on Home", owner.restore(Memory.UP_AWAY_HOME));
        assertEquals(Away.HOME, owner.away());
        assertEquals("back with the Workspace", Do.SHOW, owner.on(Event.HOME_LEFT));
    }

    // ---- Review round 2 -----------------------------------------------------------------------

    @Test public void aPlaceParksAnyKeyboardAndItsRaiserEndingWhileParkedDropsIt() {
        for (Event raise : new Event[] {Event.FIELD_FOCUSED, Event.ENTRY_OPENED, Event.DRAWER_SEARCH_OPENED}) {
            Board b = new Board();
            b.on(raise);
            assertEquals(raise.name(), Do.HIDE, b.on(Event.DRAWER_SCROLLED));
            assertFalse(raise.name(), b.up());
            assertEquals(raise.name() + ": still its owner", Away.DRAWER, b.owner.away());
            assertEquals(raise.name() + ": back with the drawer", Do.SHOW, b.on(Event.DRAWER_CLOSED));
            assertTrue(raise.name(), b.up());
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
            assertFalse(row[1].name(), home.up());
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

    @Test public void aHardwareKeyboardParksAndItsGoingKeepsTheRaiser() {
        Board b = new Board();
        b.on(Event.FIELD_FOCUSED);
        b.hide(HideReason.HARDWARE_KEYBOARD);
        assertEquals(Raiser.FIELD, b.owner.owner());
        assertEquals(Away.HARDWARE, b.owner.away());
        assertEquals(Do.SHOW, b.on(Event.HARDWARE_KEYBOARD_GONE));
        assertEquals("a field's keyboard stays a field's", Raiser.FIELD, b.owner.owner());
        assertEquals(Away.NONE, b.owner.away());
        assertEquals(Do.HIDE, b.on(Event.FIELD_LEFT));
        Board yours = raisedByYou();
        yours.hide(HideReason.HARDWARE_KEYBOARD);
        assertEquals("never written down for a hardware keyboard", Memory.UP, yours.owner.memory());
    }

    /** Review dbeb8 #5: Home arriving over a hardware park makes it away for Home. */
    @Test public void homeArrivingOverAHardwareParkMakesItAwayForHome() {
        Board b = raisedByYou();
        b.hide(HideReason.HARDWARE_KEYBOARD);
        assertEquals(Do.NOTHING, b.on(Event.HOME_ARRIVED));
        assertEquals(Away.HOME, b.owner.away());
        assertEquals(Memory.UP_AWAY_HOME, b.owner.memory());
        assertEquals("unplugged on Home: stays down", Do.NOTHING, b.on(Event.HARDWARE_KEYBOARD_GONE));
        assertFalse(b.up());
        assertEquals("the Workspace's return brings it back", Do.SHOW, b.on(Event.HOME_LEFT));
        assertTrue(b.up());
        assertEquals(Raiser.USER, b.owner.owner());
    }

    @Test public void theSettingOffIsAnEndNotAPark() {
        // Round 6: disabling the keyboard in settings is a person's choice, like switching it off.
        Board b = new Board();
        b.on(Event.FIELD_FOCUSED);
        b.hide(HideReason.PREFERENCE_DISABLED);
        assertNull(b.owner.owner());
        assertEquals(Away.NONE, b.owner.away());
        assertEquals(Memory.DOWN, b.owner.memory());
    }

    @Test public void aPersonsHideOfAParkedKeyboardEndsTheParkToo() {
        for (HideReason reason : new HideReason[] {HideReason.KEYBOARD_ACTION, HideReason.USER_EVENT, HideReason.TOOL}) {
            Board b = raisedByYou();
            b.on(Event.HOME_ARRIVED);
            b.hide(reason);
            assertNull(reason.name(), b.owner.owner());
            assertEquals(Away.NONE, b.owner.away());
            assertEquals("nothing comes back", Do.NOTHING, b.on(Event.HOME_LEFT));
            assertFalse(b.up());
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
                assertFalse(raiser + "/" + away, o.restoreState(raiser, away, false));
                assertNull(o.owner());
                assertEquals(Away.NONE, o.away());
            }
        }
        assertTrue(o.restoreState(Raiser.USER, Away.NONE, false));
        assertTrue("the drawer is gone", o.restoreState(Raiser.USER, Away.DRAWER, false));
        assertEquals(Away.NONE, o.away());
        assertTrue("a hardware keyboard is looked at again", o.restoreState(Raiser.USER, Away.HARDWARE, false));
        assertFalse(o.restoreState(Raiser.USER, Away.HOME, false));
        assertEquals(Away.HOME, o.away());
        assertFalse(o.restoreState(null, Away.NONE, false));
        assertNull(o.owner());
    }

    @Test public void aKeyboardAnEntryRaisedIsDownAfterARestart() {
        Board entry = new Board();
        entry.on(Event.ENTRY_OPENED);
        assertEquals(Memory.DOWN, entry.owner.memory());
        Board away = raisedByYou();
        away.on(Event.HOME_ARRIVED);
        assertEquals("yours still comes back", Memory.UP_AWAY_HOME, away.owner.memory());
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
        assertTrue(b.up());
        assertEquals(Raiser.USER, b.owner.owner());
        assertEquals(Memory.UP, b.owner.memory());
    }

    // ---- Round 6: one record, two phases -----------------------------------------------------

    @Test public void aHideThatIsNotAPersonsOfAParkedKeyboardKeepsThePark() {
        // Review 5d222a84b #1: the Display's focus signal, a tool's focus hide, the wall, the
        // setting off and the teardown run hides of a keyboard already down.
        for (HideReason reason : new HideReason[] {HideReason.FOCUS, HideReason.DRAWER_SEARCH,
                HideReason.WALL_PAGE, HideReason.PREFERENCE_DISABLED, HideReason.DESTROYED,
                HideReason.HARDWARE_KEYBOARD, HideReason.PARKED}) {
            Board b = raisedByYou();
            b.on(Event.HOME_ARRIVED);
            b.hide(reason);
            assertEquals(reason.name(), Away.HOME, b.owner.away());
            assertEquals(reason.name(), Memory.UP_AWAY_HOME, b.owner.memory());
            assertEquals(reason.name(), Do.SHOW, b.on(Event.HOME_LEFT));
            assertTrue(reason.name(), b.up());
        }
    }

    @Test public void aHardwareParkWhoseRaiserEndedBringsNothingBack() {
        // Review 5d222a84b #2.
        Board b = new Board();
        b.on(Event.FIELD_FOCUSED);
        b.hide(HideReason.HARDWARE_KEYBOARD);
        assertEquals(Do.NOTHING, b.on(Event.FIELD_LEFT));
        assertNull(b.owner.owner());
        assertEquals(Away.NONE, b.owner.away());
        assertEquals("nothing comes back with the hardware keyboard gone", Do.NOTHING,
            b.on(Event.HARDWARE_KEYBOARD_GONE));
        assertFalse(b.up());
    }

    @Test public void aParkedKeyboardYouRaisedStaysYoursWhoeverBringsItBack() {
        // Review 8c37 #2: raise, drawer, scroll it away, tap search: still yours.
        Board b = raisedByYou();
        assertEquals(Do.HIDE, b.on(Event.DRAWER_SCROLLED));
        assertEquals(Do.SHOW, b.on(Event.DRAWER_SEARCH_OPENED));
        assertTrue(b.up());
        assertEquals(Raiser.USER, b.owner.owner());
        assertEquals(Away.NONE, b.owner.away());
        assertEquals("search's end leaves it", Do.NOTHING, b.on(Event.DRAWER_SEARCH_ENDED));
        assertEquals(Do.NOTHING, b.on(Event.DRAWER_CLOSED));
        assertTrue(b.up());
        assertEquals(Memory.UP, b.owner.memory());
        // A field's park is not promoted: the search brings it up as the search's.
        Board f = new Board();
        f.on(Event.FIELD_FOCUSED);
        f.on(Event.DRAWER_SCROLLED);
        f.on(Event.DRAWER_SEARCH_OPENED);
        assertEquals(Raiser.DRAWER_SEARCH, f.owner.owner());
    }

    @Test public void anAutomaticShowKeptOutForAHardwareKeyboardIsParkedForItsRaiser() {
        // Review 5d222a84b #3: the gate refusing keeps the owner true to the screen.
        Board b = new Board();
        assertEquals(Do.SHOW, b.on(Event.FIELD_FOCUSED, Outcome.REFUSED_FOR_HARDWARE));
        assertFalse(b.up());
        assertEquals(Raiser.FIELD, b.owner.owner());
        assertEquals(Away.HARDWARE, b.owner.away());
        assertEquals(Memory.DOWN, b.owner.memory());
        assertEquals(Do.SHOW, b.on(Event.HARDWARE_KEYBOARD_GONE));
        assertEquals("the field's, not promoted to yours", Raiser.FIELD, b.owner.owner());
        assertEquals(Do.HIDE, b.on(Event.FIELD_LEFT));
        Board up = raisedByYou();
        up.show(ShowReason.FOCUS, Outcome.REFUSED_FOR_HARDWARE);
        assertTrue("one up already stays up and yours", up.up());
        assertEquals(Raiser.USER, up.owner.owner());
        assertEquals(Away.NONE, up.owner.away());
    }

    @Test public void aRefusedShowOrASkippedHideChangesNothing() {
        // Review 5d222a84b #4: the height editor holds the keyboard up through a place's park.
        Board b = raisedByYou();
        assertEquals(Do.HIDE, b.on(Event.HOME_ARRIVED, Outcome.SKIPPED));
        assertTrue(b.up());
        assertEquals(Away.NONE, b.owner.away());
        assertEquals(Memory.UP, b.owner.memory());
        Board off = raisedByYou();
        off.on(Event.HOME_ARRIVED);
        assertEquals(Do.SHOW, off.on(Event.FIELD_FOCUSED, Outcome.REFUSED));
        assertEquals("switched off: the park stays as it was", Away.HOME, off.owner.away());
        assertEquals(Raiser.USER, off.owner.owner());
    }

    @Test public void aMoveTakenIsConfirmedAsTheWayItHeads() {
        Board b = new Board();
        b.on(Event.PULL_UP, Outcome.DEFERRED);
        assertTrue(b.up());
        assertEquals(Memory.UP, b.owner.memory());
        b.on(Event.HOME_ARRIVED, Outcome.DEFERRED);
        assertEquals(Away.HOME, b.owner.away());
        // The move lands: its own hide, of a keyboard the owner has down and parked already.
        b.hide(HideReason.PARKED, Away.HOME, Outcome.APPLIED);
        assertEquals(Away.HOME, b.owner.away());
        assertEquals(Do.SHOW, b.on(Event.HOME_LEFT));
    }

    @Test public void switchingTheKeyboardOffIsAnEnd() {
        // Review 5d222a84b #5: the toggle hides as the keyboard key does, a person's hide.
        Board b = raisedByYou();
        b.on(Event.HOME_ARRIVED);
        b.hide(HideReason.KEYBOARD_ACTION);
        assertNull(b.owner.owner());
        assertEquals(Do.NOTHING, b.on(Event.HOME_LEFT));
        KeyboardOwner start = new KeyboardOwner();
        start.restore(Memory.UP_AWAY_HOME);
        assertFalse(start.started(true, false));
        assertNull("off at start: nobody's", start.owner());
        assertEquals(Away.NONE, start.away());
    }

    @Test public void theSettingOnAgainKeepsAParkForHomeOrTheDrawer() {
        // Review 5d222a84b #5: enabledAgain respects an existing park.
        for (Event park : new Event[] {Event.HOME_ARRIVED, Event.DRAWER_SCROLLED}) {
            Board b = raisedByYou();
            b.on(park);
            Away place = b.owner.away();
            b.hide(HideReason.PREFERENCE_DISABLED);
            assertFalse(park.name(), b.owner.enabledAgain(false, false));
            assertEquals(park.name(), place, b.owner.away());
            assertEquals(park.name(), Raiser.USER, b.owner.owner());
            invariant(b.owner, park.name());
        }
        Board up = raisedByYou();
        up.hide(HideReason.PREFERENCE_DISABLED);
        assertTrue("whoever switched it on is about to type", up.owner.enabledAgain(false, false));
        assertEquals(Raiser.USER, up.owner.owner());
        Board hardware = raisedByYou();
        hardware.hide(HideReason.PREFERENCE_DISABLED);
        assertFalse(hardware.owner.enabledAgain(false, true));
        assertEquals(Away.HARDWARE, hardware.owner.away());
        Board off = raisedByYou();
        off.on(Event.HOME_ARRIVED);
        off.hide(HideReason.PREFERENCE_DISABLED);
        assertFalse(off.owner.enabledAgain(true, false));
        assertNull("switched off meanwhile: an end", off.owner.owner());
        invariant(off.owner, "off");
    }

    @Test public void aStartWithAHardwareKeyboardParksAnUpKeyboardForIt() {
        KeyboardOwner o = new KeyboardOwner();
        o.restore(null);
        assertFalse(o.started(false, true));
        assertEquals(Raiser.USER, o.owner());
        assertEquals(Away.HARDWARE, o.away());
        assertEquals(Memory.UP, o.memory());
        KeyboardOwner home = new KeyboardOwner();
        home.restore(Memory.UP_AWAY_HOME);
        assertFalse(home.started(false, true));
        assertEquals("Home's park stays Home's", Away.HOME, home.away());
    }

    // ---- A wall page change ends what something else raised for the page left -----------------

    private static final Event[] PAGE_RAISERS = {Event.FIELD_FOCUSED, Event.ENTRY_OPENED, Event.DRAWER_SEARCH_OPENED};
    private static final String HOME = "home";
    private static final String AI = "ai";

    /** A board whose raises are stamped from {@link #at}: a place at rest, null while the wall moves. */
    private static final class Wall {
        final Board b = new Board();
        String at = HOME;

        Wall() {
            b.owner.setPlaceSource(() -> at);
        }

        void slide() {
            at = null;
        }

        /** The wall rests on {@code page}; from another page it commits, the rest wanting the keyboard or not. */
        PageChange settle(String left, String page, boolean wants) {
            at = page;
            b.owner.onWallSettled(page);
            if (left.equals(page)) return null;
            PageChange change = b.owner.onPageCommitted(left, page, wants);
            // The place's rest: one not wanting the keyboard takes it down (applyPlaceKeyboard).
            if (change == PageChange.PLACE && !wants && b.up()) b.hide(HideReason.WALL_PAGE);
            b.invariant("settle " + page);
            return change;
        }
    }

    @Test public void aPageChangeEndsWhatAFieldAnEntryOrTheDrawerSearchRaisedOnThePageLeft() {
        for (Event raise : PAGE_RAISERS) {
            Wall w = new Wall();
            w.b.on(raise);
            assertEquals(raise.name(), HOME, w.b.owner.raisedOn());
            assertTrue("not the page's to remember up", w.b.owner.heldByPageRaiser());
            w.slide();
            assertEquals(raise.name(), PageChange.PLACE, w.settle(HOME, AI, false));
            assertFalse(raise.name(), w.b.up());
            assertNull(raise.name(), w.b.owner.owner());
            assertEquals(Memory.DOWN, w.b.owner.memory());
        }
    }

    @Test public void aCancelledSlideThenAJumpStillEndsThePageLeftsRaiser() {
        Wall w = new Wall();
        w.b.on(Event.DRAWER_SEARCH_OPENED);
        w.slide();
        assertNull("springs back: no commit", w.settle(HOME, HOME, false));
        assertTrue(w.b.up());
        // The dock's Home button: a jump with no drag.
        assertEquals(PageChange.PLACE, w.settle(HOME, AI, false));
        assertFalse(w.b.up());
        // Raised while a slide that then came back moved: it is the page it came back to's.
        Wall mid = new Wall();
        mid.slide();
        mid.b.on(Event.FIELD_FOCUSED);
        assertNull(mid.b.owner.raisedOn());
        mid.settle(HOME, HOME, false);
        assertEquals(HOME, mid.b.owner.raisedOn());
        assertEquals(PageChange.PLACE, mid.settle(HOME, AI, false));
        assertFalse(mid.b.up());
    }

    @Test public void aRaiserRaisedForTheArrivingPageMidSlideStaysUp() {
        for (Event raise : PAGE_RAISERS) {
            Wall w = new Wall();
            w.slide();
            w.b.on(raise);
            assertEquals(raise.name(), PageChange.ARRIVING, w.settle(HOME, AI, false));
            assertTrue(raise.name(), w.b.up());
            assertEquals(raise.name(), KeyboardOwner.raiserOf(raise), w.b.owner.owner());
        }
    }

    @Test public void aFieldSwappedForTheArrivingPagesFieldMidSlideStaysUp() {
        // The page left's field lets go and the arriving page's takes focus.
        Wall w = new Wall();
        w.b.on(Event.FIELD_FOCUSED);
        w.slide();
        w.b.on(Event.FIELD_LEFT);
        w.b.on(Event.FIELD_FOCUSED);
        assertEquals(PageChange.ARRIVING, w.settle(HOME, AI, false));
        assertTrue(w.b.up());
        // At rest, another field taking focus while it is up is the one it is up for.
        Wall atRest = new Wall();
        atRest.b.on(Event.FIELD_FOCUSED);
        atRest.at = AI;
        assertEquals(Do.NOTHING, atRest.b.on(Event.FIELD_FOCUSED));
        assertEquals(AI, atRest.b.owner.raisedOn());
    }

    @Test public void aSameKindAskMidSlideKeepsThePageLeftsStamp() {
        // Nothing says which end asked while the wall moved: the Home field's keyboard stays Home's.
        Wall w = new Wall();
        w.b.on(Event.FIELD_FOCUSED);
        w.slide();
        assertEquals(Do.NOTHING, w.b.on(Event.FIELD_FOCUSED));
        assertEquals(HOME, w.b.owner.raisedOn());
        assertEquals(PageChange.PLACE, w.settle(HOME, AI, false));
        assertFalse(w.b.up());
        Wall wants = new Wall();
        wants.b.on(Event.ENTRY_OPENED);
        wants.slide();
        wants.b.on(Event.ENTRY_OPENED);
        assertEquals(PageChange.HANDOVER, wants.settle(HOME, AI, true));
        assertEquals(Raiser.USER, wants.b.owner.owner());
    }

    @Test public void aParkedRaiserOfThePageLeftIsForgottenSoTheHardwareKeyboardGoingBringsNothing() {
        for (Event raise : PAGE_RAISERS) {
            Wall w = new Wall();
            w.at = AI;
            w.b.owner.onWallSettled(AI);
            w.b.on(raise);
            w.b.owner.showDone(raise == Event.ENTRY_OPENED ? Raiser.ENTRY : null, false, Outcome.REFUSED_FOR_HARDWARE);
            assertEquals(PageChange.PLACE, w.settle(AI, HOME, false));
            assertEquals(raise.name(), Do.NOTHING, w.b.owner.on(Event.HARDWARE_KEYBOARD_GONE));
        }
    }

    @Test public void aParkedRaiserOfTheArrivingPageStillComesBack() {
        Wall w = new Wall();
        w.slide();
        w.b.owner.showDone(Raiser.FIELD, false, Outcome.REFUSED_FOR_HARDWARE);
        w.settle(HOME, AI, false);
        assertEquals(AI, w.b.owner.raisedOn());
        assertEquals(Do.SHOW, w.b.owner.on(Event.HARDWARE_KEYBOARD_GONE));
    }

    @Test public void aParkedUserKeyboardIsNotForgottenByAPageChange() {
        Wall w = new Wall();
        w.b.owner.showDone(Raiser.USER, false, Outcome.REFUSED_FOR_HARDWARE);
        w.settle(HOME, AI, false);
        assertEquals(Do.SHOW, w.b.owner.on(Event.HARDWARE_KEYBOARD_GONE));
    }

    @Test public void aHardwareParkMadeMidSlideIsStampedByTheSettle() {
        Wall w = new Wall();
        w.slide();
        w.b.owner.showDone(Raiser.FIELD, false, Outcome.REFUSED_FOR_HARDWARE);
        assertNull(w.b.owner.raisedOn());
        w.settle(HOME, HOME, false);
        assertEquals(HOME, w.b.owner.raisedOn());
        // Back when the hardware keyboard goes, at rest: the place in front's.
        w.at = AI;
        assertEquals(Do.SHOW, w.b.owner.on(Event.HARDWARE_KEYBOARD_GONE));
        w.b.owner.showDone(null, false, Outcome.APPLIED);
        assertEquals(AI, w.b.owner.raisedOn());
        assertEquals(Raiser.FIELD, w.b.owner.owner());
    }

    @Test public void aShowStillMovingCountsAsHeldForThePageLeft() {
        // A tap on a field then a swipe: the show the mover took has not landed yet.
        for (Event raise : PAGE_RAISERS) {
            Wall w = new Wall();
            w.b.on(raise, Outcome.DEFERRED);
            assertTrue(raise.name(), w.b.owner.heldByPageRaiser());
            assertEquals(raise.name(), HOME, w.b.owner.raisedOn());
        }
    }

    @Test public void aDestinationThatWantsTheKeyboardKeepsItAsItsOwnWithNoHide() {
        Wall w = new Wall();
        w.b.on(Event.DRAWER_SEARCH_OPENED);
        assertEquals(Memory.DOWN, w.b.owner.memory());
        w.slide();
        assertEquals(PageChange.HANDOVER, w.settle(HOME, AI, true));
        assertTrue(w.b.up());
        assertEquals(Raiser.USER, w.b.owner.owner());
        assertEquals("the hand-over is remembered as yours", Memory.UP, w.b.owner.memory());
        // The search's later end no longer lowers it.
        assertEquals(Do.NOTHING, w.b.on(Event.DRAWER_SEARCH_ENDED));
        assertTrue(w.b.up());
    }

    @Test public void aPageChangeLeavesYoursAndOtherRaisersToThePlace() {
        Board you = raisedByYou();
        assertFalse(you.owner.heldByPageRaiser());
        assertEquals(PageChange.PLACE, you.owner.onPageCommitted(HOME, AI, true));
        assertEquals(Raiser.USER, you.owner.owner());
        Board claimed = new Board();
        claimed.on(Event.DRAWER_SEARCH_OPENED);
        claimed.on(Event.TERMINAL_TAP);
        assertFalse(claimed.owner.heldByPageRaiser());
        assertEquals(PageChange.PLACE, claimed.owner.onPageCommitted(HOME, AI, true));
        for (Event raise : new Event[] {Event.MOUSE_MODE_RAISED, Event.EDITOR_OPENED}) {
            Board b = new Board();
            b.on(raise);
            assertEquals(raise.name(), PageChange.PLACE, b.owner.onPageCommitted(HOME, AI, true));
            assertEquals(raise.name(), KeyboardOwner.raiserOf(raise), b.owner.owner());
        }
        assertEquals("nothing up", PageChange.PLACE, new Board().owner.onPageCommitted(HOME, AI, true));
    }

    @Test public void aRestoredKeyboardIsYoursAndAPageChangeLeavesIt() {
        // A restart restores only yours (the restore settle commits nothing); a later commit finds
        // nothing of a page's raiser to end or hand over.
        for (Memory memory : new Memory[] {Memory.UP, Memory.UP_AWAY_HOME}) {
            Wall w = new Wall();
            w.b.owner.restore(memory);
            assertEquals(memory.name(), PageChange.PLACE, w.b.owner.onPageCommitted(HOME, AI, false));
            assertEquals(memory.name(), Raiser.USER, w.b.owner.owner());
            assertEquals(memory.name(), memory, w.b.owner.memory());
        }
    }

    @Test public void aHomeParkSurvivesAPageChangeWhileDrawerAndHardwareParksOfThePageLeftEnd() {
        Wall drawer = new Wall();
        drawer.b.on(Event.DRAWER_SEARCH_OPENED);
        drawer.b.on(Event.DRAWER_SCROLLED);
        assertFalse(drawer.b.owner.heldByPageRaiser());
        assertEquals(PageChange.PLACE, drawer.settle(HOME, AI, true));
        // Raised for the page left: forgotten with it.
        assertEquals(Away.NONE, drawer.b.owner.away());
        assertNull(drawer.b.owner.owner());
        Wall hw = new Wall();
        hw.b.owner.showDone(Raiser.FIELD, false, Outcome.REFUSED_FOR_HARDWARE);
        assertEquals(HOME, hw.b.owner.raisedOn());
        assertEquals(PageChange.PLACE, hw.settle(HOME, AI, true));
        assertEquals(Away.NONE, hw.b.owner.away());
        assertNull(hw.b.owner.owner());
        Wall home = new Wall();
        home.b.on(Event.FIELD_FOCUSED);
        home.b.on(Event.HOME_ARRIVED);
        assertEquals(PageChange.PLACE, home.settle(HOME, AI, true));
        assertEquals(Away.HOME, home.b.owner.away());
    }

    @Test public void aHideThatDidNotRunLeavesTheRaiserAndTheMemoryAsTheyWere() {
        Wall w = new Wall();
        w.b.on(Event.ENTRY_OPENED);
        Memory before = w.b.owner.memory();
        assertEquals(PageChange.PLACE, w.b.owner.onPageCommitted(HOME, AI, false));
        // The height editor holds it up: the rest's hide is skipped.
        w.b.hide(HideReason.WALL_PAGE, Away.NONE, Outcome.SKIPPED);
        assertTrue(w.b.up());
        assertEquals(Raiser.ENTRY, w.b.owner.owner());
        assertEquals(before, w.b.owner.memory());
        w.b.hide(HideReason.WALL_PAGE, Away.NONE, Outcome.REFUSED);
        assertTrue(w.b.up());
        assertEquals(before, w.b.owner.memory());
    }

    // ---- The property: random events and outcomes, invariants after every step ---------------

    private static final Outcome[] SHOW_OUTCOMES = {Outcome.APPLIED, Outcome.DEFERRED, Outcome.REFUSED,
        Outcome.REFUSED_FOR_HARDWARE};
    private static final Outcome[] HIDE_OUTCOMES = {Outcome.APPLIED, Outcome.DEFERRED, Outcome.SKIPPED};

    @Test public void randomEventsAndOutcomesKeepTheInvariantsAndTheRules() {
        for (int seed = 0; seed < 400; seed++) {
            Random random = new Random(seed);
            KeyboardOwner o = new KeyboardOwner();
            if (random.nextBoolean()) o.restore(Memory.values()[random.nextInt(Memory.values().length)]);
            o.started(false, random.nextInt(4) == 0);
            invariant(o, "start " + seed);
            for (int step = 0; step < 120; step++) {
                String at = "seed " + seed + " step " + step;
                Raiser owner = o.owner();
                Away away = o.away();
                boolean up = o.up();
                boolean lent = o.lent();
                int kind = random.nextInt(10);
                if (kind < 6) {
                    Event event = Event.values()[random.nextInt(Event.values().length)];
                    at += " " + event;
                    Do answer = o.on(event);
                    Outcome outcome = Outcome.APPLIED;
                    if (answer == Do.SHOW) {
                        outcome = SHOW_OUTCOMES[random.nextInt(SHOW_OUTCOMES.length)];
                        o.showDone(KeyboardOwner.raiserOf(event), false, outcome);
                    } else if (answer == Do.HIDE) {
                        outcome = HIDE_OUTCOMES[random.nextInt(HIDE_OUTCOMES.length)];
                        Away park = KeyboardOwner.parksAt(event);
                        HideReason reason = park == Away.NONE ? HideReason.USER_EVENT : HideReason.PARKED;
                        o.hideDone(reason, park, outcome);
                        // A move's landing is the same hide again.
                        if (outcome == Outcome.DEFERRED) o.hideDone(reason, park, Outcome.APPLIED);
                    }
                    at += " " + answer + " " + outcome;
                    invariant(o, at);
                    checkEvent(o, event, answer, outcome, owner, away, up, lent, at);
                } else if (kind < 8) {
                    ShowReason reason = ShowReason.values()[random.nextInt(ShowReason.values().length)];
                    Outcome outcome = SHOW_OUTCOMES[random.nextInt(SHOW_OUTCOMES.length)];
                    at += " show " + reason + " " + outcome;
                    o.showDone(KeyboardOwner.raiserFor(reason), KeyboardOwner.claims(reason), outcome);
                    invariant(o, at);
                    checkShow(o, KeyboardOwner.raiserFor(reason), KeyboardOwner.claims(reason), outcome,
                        owner, away, up, lent, at);
                } else if (kind < 9) {
                    HideReason reason = HideReason.values()[random.nextInt(HideReason.values().length)];
                    Away parkTo = reason == HideReason.HARDWARE_KEYBOARD ? Away.HARDWARE
                        : reason == HideReason.PARKED ? (random.nextBoolean() ? Away.HOME : Away.DRAWER)
                        : Away.NONE;
                    Outcome outcome = HIDE_OUTCOMES[random.nextInt(HIDE_OUTCOMES.length)];
                    at += " hide " + reason + " " + outcome;
                    o.hideDone(reason, parkTo, outcome);
                    if (outcome == Outcome.DEFERRED && up) o.hideDone(reason, parkTo, Outcome.APPLIED);
                    invariant(o, at);
                    checkHide(o, reason, parkTo, outcome, owner, away, up, lent, at);
                } else {
                    // A recreate, a restart, or the setting off and on again.
                    int which = random.nextInt(3);
                    if (which == 0) {
                        KeyboardOwner again = new KeyboardOwner();
                        boolean dies = lent && owner != Raiser.USER;
                        again.restoreState(dies ? Raiser.USER : owner, dies ? Away.HOME : away, lent && !dies);
                        again.started(false, random.nextBoolean());
                        invariant(again, at + " recreate");
                        assertEquals("B: only yours outlives it, " + at, lent || owner == Raiser.USER,
                            again.owner() == Raiser.USER);
                        assertTrue("B: " + at, again.owner() == null || again.owner() == Raiser.USER);
                        o = again;
                    } else if (which == 1) {
                        KeyboardOwner again = new KeyboardOwner();
                        Memory memory = o.memory();
                        again.restore(memory);
                        invariant(again, at + " restart");
                        assertEquals("B: " + at, memory, again.memory());
                        o = again;
                    } else {
                        o.hideDone(HideReason.PREFERENCE_DISABLED, Away.NONE, Outcome.APPLIED);
                        Away parked = o.away();
                        boolean off = random.nextInt(4) == 0;
                        o.enabledAgain(off, random.nextInt(4) == 0);
                        invariant(o, at + " enabled again");
                        if (!off && (parked == Away.HOME || parked == Away.DRAWER))
                            assertEquals("a park stays, " + at, parked, o.away());
                        if (off) assertNull("off is an end, " + at, o.owner());
                    }
                }
            }
        }
    }

    private static void checkEvent(KeyboardOwner o, Event event, Do answer, Outcome outcome, Raiser owner,
                                   Away away, boolean up, boolean lent, String at) {
        if (event == Event.HOME_LEFT && lent) {
            // Yours again before the answer: up stays up, a park of another place stays.
            assertEquals("Home left with a lent keyboard, " + at, Do.NOTHING, answer);
            assertEquals(at, Raiser.USER, o.owner());
            assertEquals(at, up, o.up());
            assertEquals(at, away, o.away());
            assertFalse(at, o.lent());
            return;
        }
        if (answer == Do.SHOW) {
            checkShow(o, KeyboardOwner.raiserOf(event), false, outcome, owner, away, up, lent, at);
            return;
        }
        if (answer == Do.HIDE) {
            assertTrue("a hide answers an up keyboard, " + at, up);
            checkHide(o, HideReason.USER_EVENT, KeyboardOwner.parksAt(event), outcome, owner, away, up, lent, at);
            return;
        }
        assertEquals("nothing to do changes nothing on screen, " + at, up, o.up());
        switch (event) {
            case PUT_AWAY:
                assertNull(at, o.owner());
                assertEquals(at, Away.NONE, o.away());
                return;
            case TERMINAL_TAP:
            case PULL_UP:
                assertEquals("a claim, " + at, Raiser.USER, o.owner());
                assertEquals("still over the Workspace's, " + at, lent, o.lent());
                return;
            case HOME_ARRIVED:
                if (away == Away.HARDWARE) {
                    assertEquals("a hardware park becomes Home's, " + at, lent ? Raiser.USER : owner, o.owner());
                    assertEquals(at, Away.HOME, o.away());
                    return;
                }
                break;
            case FIELD_LEFT:
            case ENTRY_CLOSED:
            case DRAWER_SEARCH_ENDED:
            case MOUSE_MODE_ENDED:
            case EDITOR_CLOSED:
                if (owner != null && owner == raiserEnding(event)) {
                    if (lent) {
                        assertHandedBack(o, at);
                        return;
                    }
                    assertNull("its raiser ended while parked, " + at, o.owner());
                    assertEquals(at, Away.NONE, o.away());
                    return;
                }
                break;
            default:
                break;
        }
        assertEquals("unchanged, " + at, owner, o.owner());
        assertEquals("unchanged, " + at, away, o.away());
    }

    private static Raiser raiserEnding(Event event) {
        switch (event) {
            case FIELD_LEFT: return Raiser.FIELD;
            case ENTRY_CLOSED: return Raiser.ENTRY;
            case MOUSE_MODE_ENDED: return Raiser.MOUSE_MODE;
            case EDITOR_CLOSED: return Raiser.EDITOR;
            default: return Raiser.DRAWER_SEARCH;
        }
    }

    private static void assertHandedBack(KeyboardOwner o, String at) {
        assertEquals("a lent keyboard goes back to you, " + at, Raiser.USER, o.owner());
        assertEquals("away for Home, " + at, Away.HOME, o.away());
        assertFalse(at, o.lent());
    }

    /** Whose a keyboard brought up from down is. */
    private static Raiser fromDown(Raiser raiser, Raiser owner, Away away) {
        boolean awayForHome = owner == Raiser.USER && away == Away.HOME;
        if (owner == Raiser.USER && !(awayForHome && raiser != null)) return Raiser.USER;
        return raiser != null ? raiser : owner != null ? owner : Raiser.USER;
    }

    private static void checkShow(KeyboardOwner o, Raiser raiser, boolean claims, Outcome outcome,
                                  Raiser owner, Away away, boolean up, boolean lent, String at) {
        // The Workspace's, away for Home; its own return names nobody.
        boolean lends = !up && raiser != null && owner == Raiser.USER && away == Away.HOME;
        switch (outcome) {
            case APPLIED:
            case DEFERRED:
                assertTrue(at, o.up());
                assertEquals(at, Away.NONE, o.away());
                Raiser expected = up ? (claims || owner == null ? Raiser.USER : owner)
                    : fromDown(raiser, owner, away);
                assertEquals(at, expected, o.owner());
                assertEquals("lent, " + at, lent || lends, o.lent());
                return;
            case REFUSED_FOR_HARDWARE:
                if (!up) {
                    assertFalse(at, o.up());
                    assertEquals(at, Away.HARDWARE, o.away());
                    assertEquals(at, fromDown(raiser, owner, away), o.owner());
                    assertEquals("lent, " + at, lent || lends, o.lent());
                    return;
                }
                break;
            default:
                break;
        }
        assertEquals("refused: unchanged, " + at, up, o.up());
        assertEquals(at, owner, o.owner());
        assertEquals(at, away, o.away());
    }

    private static void checkHide(KeyboardOwner o, HideReason reason, Away parkTo, Outcome outcome,
                                  Raiser owner, Away away, boolean up, boolean lent, String at) {
        if (outcome == Outcome.SKIPPED) {
            assertEquals("skipped: unchanged, " + at, up, o.up());
            assertEquals(at, owner, o.owner());
            assertEquals(at, away, o.away());
            return;
        }
        assertFalse(at, o.up());
        if (!up) {
            if (KeyboardOwner.isPersons(reason)) {
                assertNull("a person's hide ends a park, " + at, o.owner());
                assertEquals(at, Away.NONE, o.away());
            } else {
                assertEquals("a hide of a keyboard down changes nothing, " + at, owner, o.owner());
                assertEquals(at, away, o.away());
            }
            return;
        }
        boolean handsBack = parkTo == Away.HOME || parkTo == Away.NONE && (reason == HideReason.USER_EVENT
            || reason == HideReason.TOOL || reason == HideReason.FOCUS || reason == HideReason.DRAWER_SEARCH
            || reason == HideReason.WALL_PAGE);
        if (lent && handsBack) {
            assertHandedBack(o, at);
        } else if (parkTo == Away.NONE) {
            assertNull("an end, " + at, o.owner());
            assertEquals(at, Away.NONE, o.away());
        } else {
            assertEquals("a park keeps the owner, " + at, owner, o.owner());
            assertEquals(at, parkTo, o.away());
        }
    }

    // ---- A Home terminal's focus ending (TerminalFocus.Change, cause by cause) ----------------

    /** The focus owner's causes, as the keyboard hears them: one table, no second rule. */
    @Test public void everyFocusReleaseCauseIsOneEventForTheKeyboard() {
        Object[][] table = {
            {Cause.TAPPED_BESIDE, Event.HOME_TERMINAL_PUT_AWAY},
            {Cause.HOME_LEFT, Event.HOME_TERMINAL_PUT_AWAY},
            {Cause.HOME_EDIT, Event.HOME_TERMINAL_PUT_AWAY},
            {Cause.PAGE_TURNED, Event.HOME_TERMINAL_TURNED_AWAY},
            {Cause.LEFT_SLOT, Event.HOME_TERMINAL_PUT_AWAY},
            {Cause.WORKSPACE_RELEASED, Event.HOME_TERMINAL_PUT_AWAY},
            {Cause.WORKSPACE_HANDOVER, Event.FOCUS_MOVED},
            {Cause.CLOSED, Event.WINDOW_CLOSED},
            {Cause.TAP, null},
            {Cause.WORKSPACE, null}, {Cause.HEIR, null},
        };
        assertEquals("every cause is in the table", Cause.values().length, table.length);
        for (Object[] row : table) {
            assertEquals(((Cause) row[0]).name(), row[1], KeyboardOwner.eventFor((Cause) row[0]));
        }
    }

    @Test public void aPersonEndingAHomeTerminalsFocusLowersTheKeyboardWhoeverRaisedIt() {
        Event[] raisers = {Event.TERMINAL_TAP, Event.FIELD_FOCUSED, Event.ENTRY_OPENED};
        for (Event raise : raisers) {
            Board b = new Board();
            assertEquals(raise.name(), Do.SHOW, b.on(raise));
            assertEquals(raise.name(), Do.HIDE, b.on(Event.HOME_TERMINAL_PUT_AWAY));
            assertFalse(raise.name(), b.up());
            assertNull(raise.name(), b.owner.owner());
        }
    }

    @Test public void aTapBesideWithTheKeyboardDownChangesNothingAndLeavesAParkAlone() {
        Board b = new Board();
        assertEquals(Do.NOTHING, b.on(Event.HOME_TERMINAL_PUT_AWAY));
        Board parked = raisedByYou();
        parked.on(Event.HOME_ARRIVED);
        assertEquals(Away.HOME, parked.owner.away());
        assertEquals(Do.NOTHING, parked.on(Event.HOME_TERMINAL_PUT_AWAY));
        assertEquals("the park stays", Away.HOME, parked.owner.away());
        assertEquals(Raiser.USER, parked.owner.owner());
    }

    @Test public void aHardwareKeyboardParkIsNotEndedByAFocusRelease() {
        Board b = new Board();
        b.show(ShowReason.TERMINAL_TAP, Outcome.REFUSED_FOR_HARDWARE);
        assertEquals(Away.HARDWARE, b.owner.away());
        assertEquals(Do.NOTHING, b.on(Event.HOME_TERMINAL_PUT_AWAY));
        assertEquals(Away.HARDWARE, b.owner.away());
    }

    @Test public void aPageTurnAHandoverAndACloseLeaveTheKeyboardWhereItWas() {
        for (Event event : new Event[] {Event.HOME_TERMINAL_TURNED_AWAY, Event.FOCUS_MOVED,
            Event.WINDOW_CLOSED}) {
            Board b = raisedByYou();
            assertEquals(event.name(), Do.NOTHING, b.on(event));
            assertTrue(event.name(), b.up());
            assertEquals(event.name(), Raiser.USER, b.owner.owner());
        }
    }

    /**
     * The bug this effort started from: a tap on a Terminal widget raised the keyboard, and about
     * 850 ms later a render took the widget's focus and the release put the keyboard down. Renders
     * no longer move focus (TilingDesktopTest.aRenderNeverTakesFocusFromATerminalFocusedByATap);
     * here, focus moving to another terminal says nothing to the keyboard, and a hand-over or a
     * close leaves it up.
     */
    @Test public void focusMovingBetweenTerminalsAfterATapLeavesTheKeyboardUp() {
        Board b = new Board();
        assertEquals(Do.SHOW, b.on(Event.TERMINAL_TAP));
        for (Cause taking : new Cause[] {Cause.TAP, Cause.WORKSPACE, Cause.HEIR}) {
            assertNull(taking.name(), KeyboardOwner.eventFor(taking));
        }
        for (Cause passing : new Cause[] {Cause.WORKSPACE_HANDOVER, Cause.CLOSED}) {
            assertEquals(passing.name(), Do.NOTHING, b.on(KeyboardOwner.eventFor(passing)));
            assertTrue(passing.name(), b.up());
            assertEquals(passing.name(), Raiser.USER, b.owner.owner());
        }
    }
}
