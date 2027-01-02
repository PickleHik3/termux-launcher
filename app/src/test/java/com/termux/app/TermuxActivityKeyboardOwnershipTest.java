package com.termux.app;

import androidx.annotation.NonNull;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.termux.R;
import com.termux.app.page.PageHost;
import com.termux.app.terminal.TermuxTerminalSessionActivityClient;
import com.termux.app.terminal.TermuxTerminalViewClient;
import com.termux.app.terminal.inappkeyboard.KeyboardOwner;
import com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard;
import com.termux.app.tiling.PaneKind;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties;
import com.termux.view.TerminalView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

/**
 * The activity's page fields under the keyboard model (whoever raised the keyboard lowers it):
 * a page field (the Assistant's composer) losing focus is its end.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class TermuxActivityKeyboardOwnershipTest {

    private TermuxActivity mActivity;
    private TermuxInAppKeyboard mKeyboard;
    /** The activity's own mover, taken off in setUp; a test that drives a hand on the handle puts it back. */
    private TermuxInAppKeyboard.Mover mActivityMover;
    private PageHost mPages;

    @Before
    public void setUp() {
        mActivity = Robolectric.buildActivity(TermuxActivity.class).get();
        mActivity.setContentView(R.layout.activity_termux);
        SharedPreferences store = mActivity.getSharedPreferences(
            "keyboard-ownership-" + System.nanoTime(), Context.MODE_PRIVATE);
        TermuxAppSharedPreferences preferences = new TermuxAppSharedPreferences(mActivity, store, null);
        preferences.setInAppKeyboardEnabled(true);
        preferences.setShowTerminalToolbar(false);
        preferences.setAppLauncherAppsRowEnabled(false);
        preferences.setAppLauncherAzRowEnabled(false);
        preferences.setAppLauncherExtraKeysRowEnabled(false);

        FrameLayout paneHost = mActivity.findViewById(R.id.terminal_pane_host);
        View pane = mActivity.getLayoutInflater().inflate(R.layout.view_terminal_pane, paneHost, false);
        paneHost.addView(pane);
        TerminalView terminalView = pane.findViewById(R.id.terminal_view);
        TermuxTerminalSessionActivityClient sessionClient = mActivity.createTermuxTerminalSessionClient();
        TermuxTerminalViewClient viewClient = mActivity.createTermuxTerminalViewClient(sessionClient);
        terminalView.setTerminalViewClient(viewClient);
        TermuxAppSharedProperties properties = TermuxAppSharedProperties.init(mActivity);
        properties.loadTermuxPropertiesFromDisk();
        ReflectionHelpers.setField(mActivity, "mPreferences", preferences);
        ReflectionHelpers.setField(mActivity, "mProperties", properties);
        ReflectionHelpers.setField(mActivity, "mTerminalView", terminalView);
        ReflectionHelpers.setField(mActivity, "mTermuxTerminalSessionActivityClient", sessionClient);
        ReflectionHelpers.setField(mActivity, "mTermuxTerminalViewClient", viewClient);
        ReflectionHelpers.setField(mActivity, "mKeyboardHostReady", true);
        ViewGroup root = mActivity.findViewById(R.id.activity_termux_root_view);
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1080, 1920);

        ReflectionHelpers.callInstanceMethod(mActivity, "initializeInAppKeyboard",
            ReflectionHelpers.ClassParameter.from(Bundle.class, null));
        mKeyboard = ReflectionHelpers.getField(mActivity, "mInAppKeyboard");
        mActivityMover = ReflectionHelpers.getField(mKeyboard, "mMover");
        // Shows and hides at once: the move's travel needs the whole window.
        mKeyboard.setMover(null);
        mPages = ReflectionHelpers.getField(mActivity, "mPageHost");
    }

    @After
    public void tearDown() {
        if (mKeyboard != null) mKeyboard.onDestroy();
        if (mActivity != null) mActivity.finish();
    }

    private void composerFocus(boolean focused) {
        mPages.fieldFocusChanged(focused);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void feedHomeTerminalKeyboard(@NonNull KeyboardOwner.Event event) {
        ReflectionHelpers.callInstanceMethod(mActivity, "feedHomeTerminalKeyboard",
            ReflectionHelpers.ClassParameter.from(KeyboardOwner.Event.class, event));
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** A Home terminal's focus put away lowers a keyboard that shows, whoever raised it. */
    @Test
    public void aHomeTerminalPutAwayLowersAShownKeyboard() {
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        mKeyboard.show(TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION);
        assertTrue(mKeyboard.isVisible());

        feedHomeTerminalKeyboard(KeyboardOwner.Event.HOME_TERMINAL_PUT_AWAY);

        assertFalse(mKeyboard.isVisible());
    }

    /** A slide's preview keyboard is lowered by a Home terminal's put-away, as the direct hide did. */
    @Test
    public void aHomeTerminalPutAwayLowersASlidesPreviewKeyboard() {
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        mKeyboard.showForTravel(TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION);
        assertTrue(mKeyboard.isShownForTravel());

        feedHomeTerminalKeyboard(KeyboardOwner.Event.HOME_TERMINAL_PUT_AWAY);

        assertFalse(mKeyboard.isVisible());
    }

    /** Only a put-away lowers a slide's preview: a focus moving or a window closing leaves it. */
    @Test
    public void aFocusMoveOrWindowCloseLeavesASlidesPreviewKeyboard() {
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        mKeyboard.showForTravel(TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION);

        feedHomeTerminalKeyboard(KeyboardOwner.Event.FOCUS_MOVED);
        assertTrue(mKeyboard.isShownForTravel());
        feedHomeTerminalKeyboard(KeyboardOwner.Event.WINDOW_CLOSED);
        assertTrue(mKeyboard.isShownForTravel());
    }

    /**
     * A keyboard a field's system keyboard stands in for is not lowered by a Home terminal's focus
     * put away: it comes back when the field ends, as before the rule moved to the owner.
     */
    @Test
    public void aHomeTerminalPutAwayLeavesAKeyboardBehindAFieldsSystemKeyboard() {
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        mKeyboard.show(TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION);
        mKeyboard.beginExternalTextInput();
        assertFalse(mKeyboard.isVisible());

        feedHomeTerminalKeyboard(KeyboardOwner.Event.HOME_TERMINAL_PUT_AWAY);
        mKeyboard.endExternalTextInput();
        shadowOf(Looper.getMainLooper()).idle();

        assertTrue("the field ended: the in-app keyboard is back", mKeyboard.isVisible());
    }

    /** Review 8c37 #3: the composer's blur lowers the keyboard it raised. */
    @Test
    public void theComposersBlurLowersTheKeyboardItRaised() {
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        composerFocus(true);
        assertTrue(mKeyboard.isVisible());
        assertEquals(KeyboardOwner.Raiser.FIELD, mKeyboard.owner().owner());

        composerFocus(false);
        assertFalse(mKeyboard.isVisible());
        assertNull(mKeyboard.owner().owner());
    }

    /** Review 8c37 #3: a keyboard you raised before the composer took focus stays up. */
    @Test
    public void theComposersBlurKeepsAKeyboardYouRaised() {
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        mKeyboard.show(TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION);
        composerFocus(true);
        composerFocus(false);
        assertTrue(mKeyboard.isVisible());
        assertEquals(KeyboardOwner.Raiser.USER, mKeyboard.owner().owner());
    }

    /** Review 8c37 #3: one the composer raised that you claimed (a pull-up) stays up too. */
    @Test
    public void theComposersBlurKeepsAKeyboardYouClaimed() {
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        composerFocus(true);
        mKeyboard.onOwnerEvent(KeyboardOwner.Event.PULL_UP, TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION,
            TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        composerFocus(false);
        assertTrue(mKeyboard.isVisible());
        assertEquals(KeyboardOwner.Raiser.USER, mKeyboard.owner().owner());
    }

    // ---- Round 8 (review dbeb8) ------------------------------------------------------------

    private Object quickReply() throws Exception {
        return ReflectionHelpers.callConstructor(Class.forName("com.termux.app.TermuxActivity$QuickReplyHost"),
            ReflectionHelpers.ClassParameter.from(TermuxActivity.class, mActivity));
    }

    private void quickReplyOpens(Object reply) {
        ReflectionHelpers.callInstanceMethod(reply, "claimKeys",
            ReflectionHelpers.ClassParameter.from(android.widget.EditText.class, new android.widget.EditText(mActivity)),
            ReflectionHelpers.ClassParameter.from(Runnable.class, (Runnable) () -> { }));
    }

    private void quickReplyCloses(Object reply) {
        ReflectionHelpers.callInstanceMethod(reply, "releaseKeys");
    }

    private boolean[] hardwareKeyboard() {
        TermuxAppSharedPreferences preferences = ReflectionHelpers.getField(mActivity, "mPreferences");
        preferences.setSoftKeyboardEnabledOnlyIfNoHardware(true);
        boolean[] attached = {false};
        ReflectionHelpers.setField(mKeyboard, "mHardwareKeyboardConnected",
            (java.util.function.BooleanSupplier) () -> attached[0]);
        return attached;
    }

    private KeyboardOwner.Memory stored() {
        return new com.termux.app.terminal.inappkeyboard.KeyboardOwnerPrefs(mActivity).read();
    }

    /** #3: the quick reply raises as an entry; a keyboard you claimed meanwhile outlives it. */
    @Test
    public void quickReplysCloseKeepsAKeyboardYouClaimed() throws Exception {
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        Object reply = quickReply();
        quickReplyOpens(reply);
        assertTrue(mKeyboard.isVisible());
        assertEquals(KeyboardOwner.Raiser.ENTRY, mKeyboard.owner().owner());
        mKeyboard.onOwnerEvent(KeyboardOwner.Event.PULL_UP, TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION,
            TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);

        quickReplyCloses(reply);
        assertTrue("yours now: the reply's close leaves it", mKeyboard.isVisible());
        assertEquals(KeyboardOwner.Raiser.USER, mKeyboard.owner().owner());
    }

    /** #3: the quick reply's close lowers what it raised. */
    @Test
    public void quickReplysCloseLowersTheKeyboardItRaised() throws Exception {
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        Object reply = quickReply();
        quickReplyOpens(reply);
        quickReplyCloses(reply);
        assertFalse(mKeyboard.isVisible());
        assertNull(mKeyboard.owner().owner());
    }

    /** #3: a reply a hardware keyboard kept the keyboard down for leaves no park behind. */
    @Test
    public void quickReplysCloseClearsTheHardwareParkItLeft() throws Exception {
        boolean[] attached = hardwareKeyboard();
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        attached[0] = true;
        Object reply = quickReply();
        quickReplyOpens(reply);
        assertFalse(mKeyboard.isVisible());
        assertEquals(KeyboardOwner.Away.HARDWARE, mKeyboard.owner().away());

        quickReplyCloses(reply);
        assertNull(mKeyboard.owner().owner());
        attached[0] = false;
        ReflectionHelpers.callInstanceMethod(mKeyboard, "restoreAfterHardwareKeyboardIfNeeded");
        assertFalse("nothing comes up for a closed reply", mKeyboard.isVisible());
    }

    /** #4: a field's blur under the handle's drag that lets go up: up, yours, remembered up. */
    @Test
    public void aFieldBlurDuringADragThatSettlesOpenAgreesOnUp() {
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        composerFocus(true);
        assertEquals(KeyboardOwner.Raiser.FIELD, mKeyboard.owner().owner());

        // The handle's drag from up, as beginKeyboardHandleDrag leaves it.
        mKeyboard.setMover(mActivityMover);
        ReflectionHelpers.setField(mActivity, "mKeyboardMoving", true);
        ReflectionHelpers.setField(mActivity, "mKeyboardMoveDragging", true);
        ReflectionHelpers.setField(mActivity, "mKeyboardMoveByHand", true);
        ReflectionHelpers.setField(mActivity, "mKeyboardSwipeFromOpen", true);
        composerFocus(false);
        assertTrue("refused under the hand", mKeyboard.isVisible());
        assertTrue(mKeyboard.owner().up());

        // Let go back up: settleKeyboardMove clears the drag, the move lands open.
        ReflectionHelpers.setField(mActivity, "mKeyboardMoveDragging", false);
        ReflectionHelpers.callInstanceMethod(mActivity, "finishKeyboardMove",
            ReflectionHelpers.ClassParameter.from(boolean.class, true));
        assertTrue(mKeyboard.isVisible());
        assertTrue(mKeyboard.owner().up());
        assertEquals("held up by you: yours", KeyboardOwner.Raiser.USER, mKeyboard.owner().owner());
        assertEquals(KeyboardOwner.Memory.UP, stored());
    }

    /** The terminal used last stays known on every place; what is typed or pasted goes to it only where it is in front. */
    @Test
    public void aTerminalUsedLastIsNotTypedIntoWhereNoneIsInFront() {
        com.termux.terminal.TerminalSession usedLast = new com.termux.terminal.TerminalSession(
            "/bin/sh", "/", new String[0], new String[0], null, null);
        ReflectionHelpers.setField(mActivity.getTerminalView(), "mTermSession", usedLast);

        assertSame(usedLast, mActivity.terminalHost().currentSession());
        assertNull("the actions' and the keys'", mActivity.terminalHost().typingShell());
        assertNull("their view", mActivity.terminalHost().typingView());
        com.termux.app.terminal.inappkeyboard.InAppKeyboardHost keys = ReflectionHelpers.getField(mKeyboard, "mHost");
        assertNull("the launcher keyboard's", keys.getCurrentSession());
        assertFalse("no menu with Reset and Kill for it", mActivity.showTerminalActionSheet());
        assertFalse("nor a name for it", mActivity.beginTerminalRename(
            com.termux.app.terminal.rename.TerminalRenameTarget.PANE));
        assertFalse("nor a search in it", mActivity.beginScrollbackFind());
    }

    /** #5: Workspace, hardware park, Home, unplug: down until the Workspace returns. */
    @Test
    public void aHardwareParkBecomesAwayForHomeAndUnpluggingOnHomeKeepsItDown() {
        boolean[] attached = hardwareKeyboard();
        frontCommitted(com.termux.app.tiling.Place.workspace(1), true);
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        mKeyboard.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        attached[0] = true;
        ReflectionHelpers.callInstanceMethod(mKeyboard, "hideForHardwareKeyboardIfNeeded");
        assertFalse(mKeyboard.isVisible());
        assertEquals(KeyboardOwner.Away.HARDWARE, mKeyboard.owner().away());

        frontCommitted(com.termux.app.tiling.Place.home(0), false);
        assertEquals(KeyboardOwner.Away.HOME, mKeyboard.owner().away());
        attached[0] = false;
        ReflectionHelpers.callInstanceMethod(mKeyboard, "restoreAfterHardwareKeyboardIfNeeded");
        assertFalse("unplugged on Home: stays down", mKeyboard.isVisible());

        frontCommitted(com.termux.app.tiling.Place.workspace(1), true);
        assertTrue("the Workspace's return brings it back", mKeyboard.isVisible());
        assertEquals(KeyboardOwner.Raiser.USER, mKeyboard.owner().owner());
    }

    private void frontCommitted(com.termux.app.tiling.Place place, boolean fromHome) {
        ReflectionHelpers.callInstanceMethod(mActivity, "onFrontCommitted",
            ReflectionHelpers.ClassParameter.from(com.termux.app.tiling.Place.class, place),
            ReflectionHelpers.ClassParameter.from(boolean.class, fromHome));
    }

    // ---- A move turned round on its way --------------------------------------------------------

    /** The keyboard rising for the person, {@code reveal} of the way up, as beginKeyboardMove leaves it. */
    private void rising(float reveal) {
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        mKeyboard.setMover(mActivityMover);
        ReflectionHelpers.setField(mActivity, "mKeyboardMoving", true);
        ReflectionHelpers.setField(mActivity, "mKeyboardSwipeTravel", true);
        ReflectionHelpers.setField(mActivity, "mKeyboardSwipeFromOpen", false);
        com.termux.app.controlbar.KeyboardMove.Run run = ReflectionHelpers.getField(mActivity, "mKeyboardMove");
        run.set(0f);
        run.start(true, false);
        boolean inside = landing().enter();
        ReflectionHelpers.callInstanceMethod(mActivity, "preRollTravelKeyboard",
            ReflectionHelpers.ClassParameter.from(com.termux.app.page.PageKind.class, com.termux.app.page.PageKind.TERMINAL));
        landing().exit(inside);
        mKeyboard.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        assertTrue("on its way up", mKeyboard.isHeadingUp());
        long at = 0L;
        while (run.revealAt(at) < reveal) at++;
    }

    private com.termux.app.terminal.inappkeyboard.KeyboardMoveLanding landing() {
        return ReflectionHelpers.getField(mActivity, "mKeyboardLanding");
    }

    private float drawn() {
        return ReflectionHelpers.<Float>getField(mActivity, "mKeyboardSwipeShown");
    }

    /** Turned round half way it slides down from there, where it used to be gone in one frame. */
    @Test
    public void aRiseTurnedRoundSlidesBackFromWhereItIs() {
        rising(0.6f);
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        assertTrue("still on its way down", mKeyboard.isVisible());
        assertFalse(mKeyboard.isHeadingUp());
        // Its first frame is a step on from there already.
        assertEquals("from where it was drawn", 0.5f, drawn(), 0.12f);
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));
        assertFalse(mKeyboard.isVisible());
        assertNull(mKeyboard.owner().owner());
    }

    /** Back during the rise went past the keyboard to the page under it, and the keyboard came up all the same. */
    @Test
    public void backDuringARiseTurnsItRound() {
        rising(0.6f);
        assertTrue("the press is the keyboard's", ReflectionHelpers.<Boolean>callInstanceMethod(mActivity, "closeKeyboardForBack"));
        assertTrue("still on its way down", mKeyboard.isVisible());
        assertFalse(mKeyboard.isHeadingUp());
        assertFalse("one press, one thing: the next is not the keyboard's",
            ReflectionHelpers.<Boolean>callInstanceMethod(mActivity, "closeKeyboardForBack"));
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));
        assertFalse(mKeyboard.isVisible());
        assertNull(mKeyboard.owner().owner());
    }

    /** A finger that pulls the keyboard up keeps it: Back is not spent on a hide the finger refuses. */
    @Test
    public void backLeavesAKeyboardUnderTheFinger() {
        rising(0.6f);
        ReflectionHelpers.setField(mActivity, "mKeyboardMoveByHand", true);
        ReflectionHelpers.setField(mActivity, "mKeyboardMoveDragging", true);
        assertFalse(ReflectionHelpers.<Boolean>callInstanceMethod(mActivity, "closeKeyboardForBack"));
        assertTrue(mKeyboard.isHeadingUp());
    }

    /** Let go part way it rises on by itself: Back turns it round as it does any other rise. */
    @Test
    public void backTurnsRoundAKeyboardTheFingerLetGoOf() {
        rising(0.6f);
        ReflectionHelpers.setField(mActivity, "mKeyboardMoveByHand", true);
        assertTrue(ReflectionHelpers.<Boolean>callInstanceMethod(mActivity, "closeKeyboardForBack"));
        assertFalse(mKeyboard.isHeadingUp());
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));
        assertFalse(mKeyboard.isVisible());
        assertNull(mKeyboard.owner().owner());
    }

    /** Home comes in front of a rise half way: it slides down, is away for Home, and the Workspace has it again. */
    @Test
    public void aRiseTurnedRoundByHomeIsAwayForHomeOnceItIsDown() {
        frontCommitted(com.termux.app.tiling.Place.workspace(1), true);
        rising(0.6f);
        frontCommitted(com.termux.app.tiling.Place.home(0), false);
        assertTrue("still on its way down", mKeyboard.isVisible());
        // The desktop gives the terminal's focus up in the same step.
        ReflectionHelpers.callInstanceMethod(mActivity, "feedHomeTerminalKeyboard",
            ReflectionHelpers.ClassParameter.from(KeyboardOwner.Event.class, KeyboardOwner.Event.HOME_TERMINAL_PUT_AWAY));
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));
        assertFalse(mKeyboard.isVisible());
        assertEquals(KeyboardOwner.Away.HOME, mKeyboard.owner().away());
        assertEquals(KeyboardOwner.Raiser.USER, mKeyboard.owner().owner());
        frontCommitted(com.termux.app.tiling.Place.workspace(1), true);
        assertTrue("the Workspace has it again", mKeyboard.isHeadingUp());
    }

    /** A field takes the phone's keyboard during the fall: when it closes, the launcher's stays down. */
    @Test
    public void aFieldDuringATurnedRoundFallDoesNotBringTheKeyboardBack() {
        rising(0.6f);
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        mKeyboard.beginExternalTextInput();
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));
        mKeyboard.endExternalTextInput();
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(mKeyboard.isVisible());
    }

    /** Home in front during the rise, a field of Home's during the fall, then a tap beside the Floats: the park stays. */
    @Test
    public void aFieldAndATapDuringHomesFallKeepThePark() {
        rising(0.6f);
        frontCommitted(com.termux.app.tiling.Place.home(0), false);
        mKeyboard.beginExternalTextInput();
        ReflectionHelpers.callInstanceMethod(mActivity, "feedHomeTerminalKeyboard",
            ReflectionHelpers.ClassParameter.from(KeyboardOwner.Event.class, KeyboardOwner.Event.HOME_TERMINAL_PUT_AWAY));
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));
        mKeyboard.endExternalTextInput();
        assertFalse(mKeyboard.isVisible());
        assertEquals(KeyboardOwner.Away.HOME, mKeyboard.owner().away());
    }

    /** A Float opened while the keyboard goes down is there to type into: it comes back up. */
    @Test
    public void aFloatOpenedDuringTheFallBringsTheKeyboardBack() {
        rising(0.6f);
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        ReflectionHelpers.callInstanceMethod(mActivity, "raiseKeyboardForNewFloat");
        assertTrue(mKeyboard.isHeadingUp());
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));
        assertEquals("yours, as a tap on it raises it", KeyboardOwner.Raiser.USER, mKeyboard.owner().owner());
    }

    /** With a hardware keyboard attached a Float is opened to type into with that one. */
    @Test
    public void aFloatOpenedWithAHardwareKeyboardLeavesThisOneDown() {
        boolean[] attached = hardwareKeyboard();
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        attached[0] = true;
        ReflectionHelpers.callInstanceMethod(mActivity, "raiseKeyboardForNewFloat");
        assertFalse(mKeyboard.isVisible());
    }

    /** The Keyboard button of a Linux window or the Display, pressed again while the keyboard goes down. */
    @Test
    public void aToggleDuringTheFallTurnsItRound() {
        rising(0.6f);
        ReflectionHelpers.callInstanceMethod(mActivity, "toggleLauncherKeyboard");
        assertFalse("down", mKeyboard.isHeadingUp());
        ReflectionHelpers.callInstanceMethod(mActivity, "toggleLauncherKeyboard");
        assertTrue("and up again", mKeyboard.isHeadingUp());
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));
        assertTrue(mKeyboard.isVisible());
        assertEquals(KeyboardOwner.Raiser.USER, mKeyboard.owner().owner());
    }

    // ---- The page behind a Workspace ---------------------------------------------------------

    /**
     * Home from a Workspace that was reached from the Assistant's page: the wall turns from that page to Home behind
     * the Workspace first. The keyboard up then is the Workspace's: it stays, and the Assistant's page was not left with it.
     */
    @Test
    public void aWallThatTurnsBehindAWorkspaceLeavesItsKeyboardAlone() {
        turnsFromTheAssistantToHome(true);
        assertTrue("the Workspace's keyboard stays", mKeyboard.isVisible());
        assertFalse("and is not remembered as the Assistant's", assistantKeyboardRemembered());
    }

    /** The same turn with no Workspace over it: the Assistant's page was left with its keyboard up. */
    @Test
    public void aWallThatTurnsInFrontRemembersThePagesKeyboard() {
        turnsFromTheAssistantToHome(false);
        assertFalse("Home has none", mKeyboard.isVisible());
        assertTrue(assistantKeyboardRemembered());
    }

    /** From Home to the Assistant: the keyboard stays as it stands, whatever the page had the last time. */
    @Test
    public void theAssistantComesWithTheKeyboardAsItStands() {
        for (boolean up : new boolean[]{true, false}) {
            com.termux.app.place.PlaceLayoutStore store = ReflectionHelpers.callInstanceMethod(mActivity, "placeLayoutStore");
            store.setKeyboardOpen(com.termux.app.page.PageKind.ASSISTANT, !up);
            turns(com.termux.app.page.PageKind.HOME, com.termux.app.page.PageKind.ASSISTANT, up, false);
            assertEquals(up, mKeyboard.isVisible());
            assertEquals(up, assistantKeyboardRemembered());
        }
    }

    /** The Assistant beside Workspace 1, with a real desktop behind it; {@code row[0]} is the page of Home's row in front. */
    private void besideWorkspaceOne(com.termux.app.page.PageKind[] row) {
        com.termux.app.tiling.desktop.TilingDesktop desktop = new com.termux.app.tiling.desktop.TilingDesktop(mActivity,
            new com.termux.app.tiling.desktop.TilingDesktop.Host() {
                @Override public com.termux.app.terminal.TerminalPaneController panes() { return null; }
                @Override public boolean shellsReady() { return false; }
                @Override public com.termux.terminal.TerminalSession liveShell(String handle) { return null; }
                @Override public com.termux.terminal.TerminalSession createShell(String cwd, boolean welcome) { return null; }
                @Override public void killShell(com.termux.terminal.TerminalSession shell) { }
                @Override public void confirmClose(com.termux.terminal.TerminalSession shell, android.graphics.Rect over, Runnable close) { }
                @Override public boolean reducedMotion() { return true; }
                @Override public com.termux.app.tiling.desktop.TilingPaneContent content(PaneKind kind) { return null; }
            }, new com.termux.app.tiling.TilingDesktopStore(new java.io.File(mActivity.getCacheDir(), "tiling-" + System.nanoTime() + ".json")),
            true, com.termux.app.tiling.HomePlacePolicy.StartIn.HOME);
        desktop.restoreAssistantBy(1);
        assertEquals(1, desktop.assistantStandsBy());
        ReflectionHelpers.setField(mActivity, "mTilingDesktop", desktop);
        ReflectionHelpers.setField(mActivity, "mInFront", new com.termux.app.page.InFront(() -> row[0], () -> false));
        ReflectionHelpers.<com.termux.app.page.RestingPage>getField(mActivity, "mResting")
            .rest(row[0], com.termux.app.page.RestingPage.NO_HOME_PAGE);
    }

    /** Workspace up, Assistant up, Home down, Workspace up again; also of one a hardware keyboard put down meanwhile. */
    @Test
    public void homeAfterTheAssistantBesideAWorkspaceOnlyPutsItsKeyboardAway() {
        for (boolean hardware : new boolean[]{false, true}) {
            com.termux.app.page.PageKind[] row = {com.termux.app.page.PageKind.ASSISTANT};
            besideWorkspaceOne(row);
            boolean[] attached = hardwareKeyboard();
            mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
            mKeyboard.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
            if (hardware) {
                attached[0] = true;
                mKeyboard.hide(TermuxInAppKeyboard.HideReason.HARDWARE_KEYBOARD);
                assertEquals(KeyboardOwner.Away.HARDWARE, mKeyboard.owner().away());
            }
            row[0] = com.termux.app.page.PageKind.HOME;
            ReflectionHelpers.callInstanceMethod(mActivity, "settlePlaceChrome",
                ReflectionHelpers.ClassParameter.from(com.termux.app.page.PageKind.class, com.termux.app.page.PageKind.HOME));
            assertFalse(mKeyboard.isVisible());
            assertEquals("hardware keyboard " + hardware, KeyboardOwner.Away.HOME, mKeyboard.owner().away());
            attached[0] = false;
            ReflectionHelpers.callInstanceMethod(mKeyboard, "restoreAfterHardwareKeyboardIfNeeded");
            assertFalse("nothing comes up over Home", mKeyboard.isVisible());
            ReflectionHelpers.callInstanceMethod(mActivity, "onFrontCommitted",
                ReflectionHelpers.ClassParameter.from(com.termux.app.tiling.Place.class, com.termux.app.tiling.Place.workspace(1)),
                ReflectionHelpers.ClassParameter.from(boolean.class, true));
            assertTrue("back with the Workspace", mKeyboard.isVisible());
        }
    }

    /** The Assistant beside a Workspace puts the keyboard down (Send, Back, its chats), also one its field took since: it comes back with the Workspace. */
    @Test
    public void aWorkspaceKeepsAKeyboardTheAssistantBesideItPutsDown() {
        com.termux.app.page.PageHost page = ReflectionHelpers.getField(mActivity, "mPageHost");
        ReflectionHelpers.setField(mActivity, "mAiPagePlace", new com.termux.app.wall.AiPagePlace(new com.termux.app.wall.AiPagePlace.Host() {
            @Override public boolean settingOn() { return true; }
            @Override public void turnSettingOn() { }
            @Override public boolean laidOut() { return true; }
            @Override public boolean inFront() { return true; }
            @Override public boolean behind() { return true; }
            @Override public boolean besideWorkspace() { return true; }
            @Override public boolean goToPage(boolean animate) { return true; }
            @Override public void offerToTurnOn(Runnable turnOn) { }
        }));
        java.util.function.BooleanSupplier[] ways = {page::lowerKeyboard,
            () -> ReflectionHelpers.<Boolean>callInstanceMethod(mActivity, "closeKeyboardForBack")};
        for (java.util.function.BooleanSupplier putDown : ways) for (boolean field : new boolean[]{false, true}) {
            mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
            mKeyboard.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
            frontCommitted(com.termux.app.tiling.Place.home(0), false);
            assertTrue("it comes along", mKeyboard.isVisible());
            assertTrue(putDown.getAsBoolean());
            assertFalse(mKeyboard.isVisible());
            if (field) {
                mKeyboard.show(TermuxInAppKeyboard.ShowReason.FOCUS);
                assertTrue(putDown.getAsBoolean());
                assertFalse(mKeyboard.isVisible());
            }
            frontCommitted(com.termux.app.tiling.Place.workspace(1), true);
            assertTrue("back with the Workspace, field " + field, mKeyboard.isVisible());
        }
        // The keyboard key there puts it away for good.
        frontCommitted(com.termux.app.tiling.Place.home(0), false);
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        frontCommitted(com.termux.app.tiling.Place.workspace(1), true);
        assertFalse(mKeyboard.isVisible());
    }

    /** A terminal on Home gives its focus up as its page leaves; by then the keyboard is the Assistant's. */
    @Test
    public void aHomeTerminalLeftForTheAssistantTakesNoKeyboardWithIt() throws Exception {
        com.termux.app.page.PageKind[] row = {com.termux.app.page.PageKind.ASSISTANT};
        besideWorkspaceOne(row);
        com.termux.app.terminal.TerminalPaneController.Host panes = (com.termux.app.terminal.TerminalPaneController.Host)
            ReflectionHelpers.callConstructor(Class.forName("com.termux.app.TermuxActivity$PaneHost"),
                ReflectionHelpers.ClassParameter.from(TermuxActivity.class, mActivity));
        com.termux.app.terminal.TerminalFocus.Change left = ReflectionHelpers.callConstructor(
            com.termux.app.terminal.TerminalFocus.Change.class,
            ReflectionHelpers.ClassParameter.from(com.termux.app.terminal.TerminalFocus.Target.class, null),
            ReflectionHelpers.ClassParameter.from(com.termux.app.terminal.TerminalFocus.Target.class, null),
            ReflectionHelpers.ClassParameter.from(com.termux.app.terminal.TerminalFocus.Cause.class,
                com.termux.app.terminal.TerminalFocus.Cause.HOME_LEFT));
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        mKeyboard.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        panes.onTerminalFocusGivenUp(left);
        assertTrue(mKeyboard.isVisible());

        row[0] = com.termux.app.page.PageKind.HOME;
        panes.onTerminalFocusGivenUp(left);
        assertFalse("a press on Home, though, puts it down", mKeyboard.isVisible());
    }

    /** From a Workspace straight to Home's other page: Home's pages turn behind it, and its keyboard stays. */
    @Test
    public void homesPagesThatTurnBehindAWorkspaceLeaveItsKeyboardAlone() {
        ReflectionHelpers.setField(mActivity, "mInFront", new com.termux.app.page.InFront(
            () -> com.termux.app.page.PageKind.HOME, () -> true));
        // Home turned from page 7 to page 8.
        ReflectionHelpers.<com.termux.app.page.RestingPage>getField(mActivity, "mResting")
            .rest(com.termux.app.page.PageKind.HOME, 7);
        ReflectionHelpers.setField(mActivity, "mHomeSeam", new com.termux.app.launcher.home.HomeWallSeam(
            () -> null, () -> com.termux.app.wall.WallPagesStore.open(mActivity).current(), () -> java.util.Collections.singletonList(8)));
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        mKeyboard.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        ReflectionHelpers.callInstanceMethod(mActivity, "onHomePageAtRest");
        assertTrue("the Workspace's keyboard stays", mKeyboard.isVisible());
    }

    /** Home's row turns to page {@code to}, with no Workspace over it and the keyboard as it stands. */
    private void homesRowTurnsTo(com.termux.app.page.PageKind to) {
        ReflectionHelpers.setField(mActivity, "mInFront", new com.termux.app.page.InFront(() -> to, () -> false));
        ReflectionHelpers.callInstanceMethod(mActivity, "syncWallKeyboard",
            ReflectionHelpers.ClassParameter.from(com.termux.app.page.PageKind.class, to),
            ReflectionHelpers.ClassParameter.from(boolean.class, mKeyboard.isVisible()),
            ReflectionHelpers.ClassParameter.from(boolean.class, true));
    }

    /**
     * A Workspace with its keyboard up, Home, a tap on Home's terminal, the Assistant and back: Home has it down again,
     * and the Workspace still has its own up. One that had it down finds it down.
     */
    @Test
    public void aWorkspaceKeepsItsKeyboardThroughATapOnHomeAndTheAssistant() {
        for (boolean up : new boolean[]{true, false}) {
            ReflectionHelpers.<com.termux.app.page.RestingPage>getField(mActivity, "mResting")
                .rest(com.termux.app.page.PageKind.HOME, com.termux.app.page.RestingPage.NO_HOME_PAGE);
            frontCommitted(com.termux.app.tiling.Place.workspace(2), true);
            mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
            if (up) mKeyboard.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
            frontCommitted(com.termux.app.tiling.Place.home(0), false);
            assertFalse("Home arrives without it", mKeyboard.isVisible());
            mKeyboard.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
            homesRowTurnsTo(com.termux.app.page.PageKind.ASSISTANT);
            assertTrue("the Assistant comes with it", mKeyboard.isVisible());
            homesRowTurnsTo(com.termux.app.page.PageKind.HOME);
            assertFalse("Home comes back without it", mKeyboard.isVisible());
            frontCommitted(com.termux.app.tiling.Place.workspace(2), true);
            assertEquals("the Workspace as it was left", up, mKeyboard.isVisible());
        }
    }

    /** Home was turned from page 7 to page 8 behind a Workspace, with no slide: it comes in front with page 8's keyboard. */
    @Test
    public void homeInFrontAgainHasTheKeyboardOfThePageItShows() {
        com.termux.app.page.RestingPage resting = ReflectionHelpers.getField(mActivity, "mResting");
        resting.rest(com.termux.app.page.PageKind.HOME, 7);
        ReflectionHelpers.setField(mActivity, "mHomeSeam", new com.termux.app.launcher.home.HomeWallSeam(
            () -> null, () -> com.termux.app.wall.WallPagesStore.open(mActivity).current(), () -> java.util.Collections.singletonList(8)));
        frontCommitted(com.termux.app.tiling.Place.home(0), false);
        assertEquals(8, resting.homePage());
    }

    private void turnsFromTheAssistantToHome(boolean behindAWorkspace) {
        turns(com.termux.app.page.PageKind.ASSISTANT, com.termux.app.page.PageKind.HOME, true, behindAWorkspace);
    }

    private void turns(com.termux.app.page.PageKind from, com.termux.app.page.PageKind to, boolean keyboardUp, boolean behindAWorkspace) {
        ReflectionHelpers.setField(mActivity, "mInFront", new com.termux.app.page.InFront(() -> to, () -> behindAWorkspace));
        ReflectionHelpers.<com.termux.app.page.RestingPage>getField(mActivity, "mResting")
            .rest(from, com.termux.app.page.RestingPage.NO_HOME_PAGE);
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        if (keyboardUp) mKeyboard.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        assertEquals(keyboardUp, mKeyboard.isVisible());
        ReflectionHelpers.callInstanceMethod(mActivity, "syncWallKeyboard",
            ReflectionHelpers.ClassParameter.from(com.termux.app.page.PageKind.class, to),
            ReflectionHelpers.ClassParameter.from(boolean.class, keyboardUp),
            ReflectionHelpers.ClassParameter.from(boolean.class, true));
    }

    private boolean assistantKeyboardRemembered() {
        com.termux.app.place.PlaceLayoutStore store = ReflectionHelpers.callInstanceMethod(mActivity, "placeLayoutStore");
        return store.wasKeyboardOpen(com.termux.app.page.PageKind.ASSISTANT);
    }

    // ---- Round 9 (Codex review 0e3be) -------------------------------------------------------

    /** #2: switching off under the handle's drag goes through; a drag that settles up lands on nothing. */
    @Test
    public void switchingOffDuringAnOpenHandleDragLeavesKeyboardDown() {
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        mKeyboard.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        mKeyboard.setMover(mActivityMover);
        ReflectionHelpers.setField(mActivity, "mKeyboardMoving", true);
        ReflectionHelpers.setField(mActivity, "mKeyboardMoveDragging", true);
        ReflectionHelpers.setField(mActivity, "mKeyboardMoveByHand", true);
        ReflectionHelpers.setField(mActivity, "mKeyboardSwipeFromOpen", true);
        mKeyboard.setTurnedOff(true);
        assertFalse("off goes through the hand", mKeyboard.isVisible());

        // Let go back up.
        ReflectionHelpers.setField(mActivity, "mKeyboardMoveDragging", false);
        ReflectionHelpers.callInstanceMethod(mActivity, "finishKeyboardMove",
            ReflectionHelpers.ClassParameter.from(boolean.class, true));
        assertFalse(mKeyboard.isVisible());
        assertFalse(mKeyboard.owner().up());
        assertNull(mKeyboard.owner().owner());
        assertEquals(KeyboardOwner.Memory.DOWN, stored());
    }

    private com.termux.app.editmode.EditModeController.Host editModeHost() throws Exception {
        return (com.termux.app.editmode.EditModeController.Host) ReflectionHelpers.callConstructor(
            Class.forName("com.termux.app.TermuxActivity$EditModeHost"),
            ReflectionHelpers.ClassParameter.from(TermuxActivity.class, mActivity));
    }

    /** #3: the Keyboard card's keyboard is its own: down after a restart. */
    @Test
    public void editModesKeyboardDoesNotSurviveRestart() throws Exception {
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        assertTrue(editModeHost().showKeyboard());
        assertTrue(mKeyboard.isVisible());
        assertEquals(KeyboardOwner.Raiser.EDITOR, mKeyboard.owner().owner());
        assertEquals("not remembered up", KeyboardOwner.Memory.DOWN, stored());
        assertFalse("a restart starts down", new KeyboardOwner().restore(stored()));
        assertFalse("a recreate starts down",
            new KeyboardOwner().restoreState(mKeyboard.owner().owner(), mKeyboard.owner().away(), false));
    }

    /** #3: the card's end lowers what it raised, and keeps a keyboard you claimed meanwhile. */
    @Test
    public void editModesCloseKeepsAKeyboardYouClaimed() throws Exception {
        com.termux.app.editmode.EditModeController.Host host = editModeHost();
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        host.showKeyboard();
        host.hideKeyboard();
        assertFalse("its own goes with it", mKeyboard.isVisible());
        assertNull(mKeyboard.owner().owner());

        host.showKeyboard();
        mKeyboard.onOwnerEvent(KeyboardOwner.Event.PULL_UP, TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION,
            TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        host.hideKeyboard();
        assertTrue("yours: the card's end leaves it", mKeyboard.isVisible());
        assertEquals(KeyboardOwner.Raiser.USER, mKeyboard.owner().owner());
    }

    /** #4: Home parks it, disabled, back on the Workspace, enabled: up again. */
    @Test
    public void workspaceReturnWhileDisabledDoesNotLeaveAHomePark() {
        TermuxAppSharedPreferences preferences = ReflectionHelpers.getField(mActivity, "mPreferences");
        frontCommitted(com.termux.app.tiling.Place.workspace(1), true);
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        mKeyboard.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        frontCommitted(com.termux.app.tiling.Place.home(0), false);
        assertEquals(KeyboardOwner.Away.HOME, mKeyboard.owner().away());

        preferences.setInAppKeyboardEnabled(false);
        mKeyboard.onPreferencesReloaded();
        frontCommitted(com.termux.app.tiling.Place.workspace(1), true);
        assertEquals("no park for a Home not in front", KeyboardOwner.Away.NONE, mKeyboard.owner().away());

        preferences.setInAppKeyboardEnabled(true);
        mKeyboard.onPreferencesReloaded();
        assertTrue("switched on again on the Workspace: up", mKeyboard.isVisible());
    }

    /** Focus moving straight from one page field to another is no end: the keyboard stays. */
    @Test
    public void focusMovingBetweenPageFieldsKeepsTheFieldsKeyboard() {
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        composerFocus(true);
        mPages.fieldFocusChanged(false);
        mPages.fieldFocusChanged(true);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(mKeyboard.isVisible());
        assertEquals(KeyboardOwner.Raiser.FIELD, mKeyboard.owner().owner());
    }
}
