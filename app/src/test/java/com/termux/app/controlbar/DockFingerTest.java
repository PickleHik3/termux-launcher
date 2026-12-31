package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.DockFinger.Claim;
import com.termux.app.controlbar.DockFinger.On;
import com.termux.app.controlbar.DockFinger.Owner;
import com.termux.app.controlbar.DockFinger.Swipe;

import org.junit.Test;

/** One finger on a Dock that is only these numbers: who has it as it moves. The slop is 8 px, the density 1. */
public class DockFingerTest {

    private static final class Dock implements DockFinger.Dock {
        boolean moves = true, scrolls, below, marksDown, numbers, rises, dot, waits;
        int deck, run, asked;

        @Override public boolean swipeMoves() { return moves; }
        @Override public boolean scrolls() { return scrolls; }
        @Override public boolean moreBelow() { return below; }
        @Override public boolean marksGoDown() { return marksDown; }
        @Override public boolean numbersScroll() { return numbers; }
        @Override public int deckPages() { return deck; }
        @Override public int runPages() { return run; }
        @Override public boolean raiseLetters(float rawX) { return rises; }
        @Override public boolean dotted(String app) { return dot; }

        @Override public boolean replyWaits(String app) {
            asked++;
            return waits;
        }
    }

    private final Dock dock = new Dock();

    private static DockFinger on(On on) {
        DockFinger finger = new DockFinger(100f, 100f, 100f, 900f, 0L, 8f);
        finger.land(on, 0);
        return finger;
    }

    private Swipe swipe(DockFinger finger, float dx, float dy) {
        return finger.swipe(100f + dx, 100f + dy, dock);
    }

    private Claim claim(DockFinger finger, float dx, float dy) {
        return finger.claim(100f + dx, 100f + dy, 1f, dock);
    }

    /** What {@code finger} comes to with a swipe on the Dock that does not move. */
    private Claim still(DockFinger finger, float dx, float dy) {
        dock.moves = false;
        assertEquals(Swipe.NONE, swipe(finger, dx, dy));
        return claim(finger, dx, dy);
    }

    @Test
    public void anItemKeepsAFingerThatHoldsStill() {
        for (On on : On.values()) {
            DockFinger finger = on(on);
            assertEquals(Swipe.NONE, swipe(finger, 5f, -5f));
            assertEquals(Claim.NONE, claim(finger, 5f, -5f));
            assertTrue(on + " still has it", finger.has(on) && finger.live());
        }
    }

    @Test
    public void aSwipeMovesTheScreenFromAnythingWithNoSwipeOfItsOwnThatWay() {
        for (On on : On.values()) {
            boolean keeps = on == On.NOTHING || on == On.NAVIGATION || on == On.MARK_ROW;
            assertEquals(on.toString(), keeps ? Swipe.ITS_OWN : Swipe.MOVES, swipe(on(on), 0f, -30f));
            assertEquals(on.toString(), keeps || on == On.MARKS ? Swipe.ITS_OWN : Swipe.MOVES, swipe(on(on), 30f, 0f));
        }
    }

    @Test
    public void whatTheSwipeIsIsSettledOnce() {
        DockFinger finger = on(On.MARKS);
        assertEquals(Swipe.ITS_OWN, swipe(finger, 30f, 0f));
        assertEquals("up from there is still the marks'", Swipe.NONE, swipe(finger, 0f, -60f));
    }

    @Test
    public void aFingerNearlyDiagonalWaitsAndIsNoTap() {
        DockFinger finger = on(On.TOOL);
        assertEquals(Swipe.WAITS, swipe(finger, 9f, -9f));
        assertTrue(finger.strayed());
        assertEquals(Swipe.MOVES, swipe(finger, 9f, -40f));
        assertFalse("its way is clear", finger.strayed());
    }

    @Test
    public void aFingerWhoseHoldRanSwipesNothing() {
        DockFinger finger = on(On.BAR);
        finger.held = true;
        assertEquals(Swipe.NONE, swipe(finger, 60f, 0f));
    }

    @Test
    public void aButtonsSecondActionKeepsUpOnly() {
        for (boolean second : new boolean[] {true, false}) {
            DockFinger up = on(On.BUTTONS), across = on(On.BUTTONS);
            up.onButton(second);
            across.onButton(second);
            assertEquals(second ? Swipe.ITS_OWN : Swipe.MOVES, swipe(up, 0f, -30f));
            assertEquals(Swipe.MOVES, swipe(across, 30f, 0f));
        }
    }

    @Test
    public void whatHasPagesKeepsSideways() {
        DockFinger row = on(On.BUTTONS), deck = on(On.BAR), lone = on(On.BAR);
        row.onTurningRow = true;
        deck.onDeck = lone.onDeck = true;
        assertEquals(Swipe.ITS_OWN, swipe(row, 30f, 0f));
        dock.deck = 2;
        assertEquals(Swipe.ITS_OWN, swipe(deck, 30f, 0f));
        assertEquals("and turns them", Claim.PAGES, claim(deck, 30f, 0f));
        assertEquals(Owner.PAGES, deck.owner());
        dock.deck = 1;
        assertEquals("one page has nothing to turn", Swipe.MOVES, swipe(lone, 30f, 0f));
    }

    @Test
    public void aMostlyDownwardMoveOnTheDeckTurnsNoPage() {
        dock.moves = false;
        dock.deck = 2;
        DockFinger finger = on(On.BAR);
        finger.onDeck = true;
        assertEquals(Claim.LEAVES, claim(finger, 5f, 30f));
        assertEquals(Owner.NOBODY, finger.owner());
    }

    @Test
    public void aRunOfAppsWithMorePagesTurnsOneUntilItIsLetGo() {
        dock.run = 2;
        DockFinger finger = on(On.PINNED);
        assertEquals(Swipe.TURNS_RUN, swipe(finger, 10f, 0f));
        finger.takeRun();
        assertEquals("whatever way it goes on", Swipe.TURNS_RUN, swipe(finger, 0f, 30f));
        assertEquals("off the apps the screen moves", Swipe.MOVES, swipe(on(On.TOOL), 30f, 0f));
        assertEquals("and up", Swipe.MOVES, swipe(on(On.PINNED), 0f, -30f));
    }

    @Test
    public void aDockThatScrollsTakesUpAndDownFromEverythingButItsPageNumbers() {
        dock.scrolls = dock.below = true;
        DockFinger key = on(On.BUTTONS);
        key.onButton(true);
        assertEquals("over a second action while more is below", Swipe.SCROLLS, swipe(key, 0f, -30f));
        dock.below = false;
        assertEquals(Swipe.ITS_OWN, swipe(key, 0f, -30f));
        assertTrue(on(On.NAVIGATION).scrolls(JoystickSteps.Dir.DOWN, dock));
        dock.numbers = true;
        assertEquals(Swipe.ITS_OWN, swipe(on(On.MARKS), 0f, 30f));
        dock.moves = false;
        assertEquals("with the setting off too", Swipe.SCROLLS, swipe(on(On.TOOL), 0f, 30f));
        assertEquals(Swipe.ITS_OWN, swipe(on(On.TOOL), 30f, 0f));
    }

    @Test
    public void upFromSearchRaisesTheLettersOrNothing() {
        dock.rises = true;
        DockFinger finger = on(On.SEARCH);
        finger.lettersCanRise();
        assertEquals(Swipe.ITS_OWN, swipe(finger, 0f, -30f));
        assertEquals(Claim.LETTERS, claim(finger, 0f, -30f));
        assertEquals(Owner.LETTERS, finger.owner());
        assertEquals("once", Claim.NONE, claim(finger, 0f, -40f));
        dock.rises = false;
        assertEquals("they cannot rise", Claim.LEAVES, still(on(On.SEARCH), 0f, -30f));
        dock.rises = true;
        assertEquals(Claim.LEAVES, still(on(On.SEARCH), 30f, 0f));
        assertEquals("only Search", Claim.LEAVES, still(on(On.TOOL), 0f, -30f));
    }

    @Test
    public void upFromAnAppWithAMessageOpensItsQuickReply() {
        dock.dot = dock.waits = true;
        DockFinger finger = on(On.PINNED);
        finger.dottedApp = "chat";
        assertEquals(Swipe.ITS_OWN, swipe(finger, 0f, -12f));
        assertEquals(Claim.REPLY, claim(finger, 0f, -12f));
        assertEquals(Owner.REPLY, finger.owner());
        assertEquals(Claim.REPLY_OPENS, claim(finger, 0f, -QuickReplyGesture.OPEN_DP));
        assertEquals("and is done", Claim.NONE, claim(finger, 0f, -60f));
        assertEquals("asked once a finger", 1, dock.asked);
        assertEquals("sideways it has none", Claim.LEAVES, still(dotted(), 30f, 0f));
        dock.waits = false;
        assertEquals(Claim.LEAVES, still(dotted(), 0f, -30f));
        dock.waits = true;
        dock.dot = false;
        assertEquals("its dot went", Claim.LEAVES, still(dotted(), 0f, -30f));
        assertEquals("no dot when it went down", Claim.LEAVES, still(on(On.PINNED), 0f, -30f));
    }

    private static DockFinger dotted() {
        DockFinger finger = on(On.PINNED);
        finger.dottedApp = "chat";
        return finger;
    }

    @Test
    public void besideTheMarksASwipeAlongThemStepsOnce() {
        DockFinger finger = on(On.MARK_ROW);
        assertEquals(Claim.STEPS_ON, still(finger, 30f, 0f));
        assertEquals("once", Claim.NONE, claim(finger, 60f, 0f));
        assertEquals(Claim.STEPS_BACK, still(on(On.MARK_ROW), -30f, 0f));
        assertEquals("not across them", Claim.LEAVES, still(on(On.MARK_ROW), 0f, 30f));
        assertEquals(Claim.LEAVES, still(on(On.MARK_ROW), 0f, -30f));
        dock.marksDown = true;
        assertEquals("down a side Dock", Claim.STEPS_ON, still(on(On.MARK_ROW), 0f, 30f));
        assertEquals(Claim.STEPS_BACK, still(on(On.MARK_ROW), 0f, -30f));
    }

    @Test
    public void theMarksKeepAFingerThatSlidesAlongThem() {
        DockFinger finger = on(On.MARKS);
        assertEquals(Claim.NONE, still(finger, 80f, 0f));
        assertTrue(finger.has(On.MARKS));
    }

    @Test
    public void theFirstWayPastTheSlopHoldsForTheRest() {
        dock.rises = true;
        DockFinger finger = on(On.SEARCH);
        assertEquals(Claim.LEAVES, still(finger, 10f, 0f));
        assertEquals("a turn upward raises nothing", Claim.NONE, claim(finger, 10f, -80f));
    }

    @Test
    public void aSpentFingerIsNobodysToItsLift() {
        DockFinger finger = on(On.TOOL);
        finger.spend();
        finger.letGo();
        assertTrue(finger.spent());
        assertFalse(finger.live() || finger.has(On.TOOL));
        assertTrue("where it landed is still known", finger.on(On.TOOL));
    }
}
