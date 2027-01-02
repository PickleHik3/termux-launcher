package com.termux.app.terminal.inappkeyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Activity;
import android.app.Application;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.SparseArray;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

import com.termux.app.place.PlaceLayout;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.view.KeyboardUtils;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collection;
import java.util.Collections;
import androidx.annotation.NonNull;

import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;

import juloo.keyboard2.Keyboard2View;
import juloo.keyboard2.KeyboardData;
import juloo.keyboard2.KeyValue;
import juloo.keyboard2.Theme;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class TermuxInAppKeyboardTest {

    @Rule public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    private Activity mActivity;
    private FakeHost mHost;
    private TermuxAppSharedPreferences mPreferences;
    private TermuxInAppKeyboard mController;
    private File mLayoutFile;

    @Before
    public void setUp() throws Exception {
        mActivity = Robolectric.buildActivity(Activity.class).setup().get();
        mHost = new FakeHost(mActivity);
        SharedPreferences sharedPreferences = mActivity.getSharedPreferences(
            "wp3-controller-" + System.nanoTime(), Context.MODE_PRIVATE);
        mPreferences = new TermuxAppSharedPreferences(mActivity, sharedPreferences, null);
        mController = newController();
    }

    @After
    public void tearDown() {
        if (mController != null)
            mController.onDestroy();
        mActivity.finish();
    }

    @Test
    public void theRowsPasteKeyGoesWhereTheKeyboardsPasteKeyGoes() {
        List<KeyValue> intercepted = new java.util.ArrayList<>();
        mController.setKeyValueInterceptor((value, ctrl, alt, shift) -> {
            intercepted.add(value);
            return true;
        });

        // The keyboard has never been shown, which is the case the extra-keys row exists for:
        // the Display place has still claimed typing, so the paste is the display's.
        assertTrue(mController.pasteThroughKeyboard());
        assertEquals(1, intercepted.size());
        assertEquals(KeyValue.Editing.PASTE, intercepted.get(0).getEditing());
    }

    /** A picture of another place is made while the user types in this one. */
    @Test
    public void itStandsAsideForAPictureAndIsBackWithNobodyTold() {
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        mController.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        assertNull("it is not up", mController.standAside());
        mController.show(TermuxInAppKeyboard.ShowReason.TOOL);
        assertTrue(mController.isVisible());

        com.termux.app.window.AtOnce.run(() -> {
            Runnable back = mController.standAside();
            assertFalse(mController.isVisible());
            mController.show(TermuxInAppKeyboard.ShowReason.FOCUS);
            assertFalse("the place that is pictured does not raise it", mController.isVisible());
            back.run();
            assertTrue(mController.isVisible());
            mController.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
            assertTrue("nor does leaving that put it down", mController.isVisible());
        });
        assertTrue(mController.isVisible());
    }

    /** The app started with a CRT on: the keyboard is made after its colours were told. */
    @Test
    public void aKeyboardMadeUnderACrtHasItsKeys() {
        mController.setScreenColours(ScreenColours.of(com.termux.app.chrome.RetroCase.of(
            com.termux.app.terminal.PaneRetroStyle.CRT, com.termux.app.chrome.RetroCase.Finish.INK, 0), 100), false);
        mController.applyScreenColours();
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);

        assertEquals(juloo.keyboard2.KeyDress.Cut.RULED, ((Keyboard2View) mHost.attachedView).getKeyDress().cut);
    }

    /**
     * Two painted keys, one in a colour of the theme and one in a colour of the user's: under an effect only
     * the second stands out, and both are back when the effect goes.
     */
    @Test
    public void paintedKeysStandAmongAnEffectsKeys() {
        mPreferences.setInAppKeyboardColorScheme("{\"schemaVersion\":" + InAppKeyboardColorScheme.SCHEMA_VERSION
            + ",\"swatches\":[null," + 0xFFFFE08A + "],\"keys\":{\"1:4\":{\"bg\":0},\"1:5\":{\"bg\":1}}}");
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        Keyboard2View keys = (Keyboard2View) mHost.attachedView;
        assertFalse(mController.hasOwnColours());
        assertEquals(Integer.valueOf(0xFFFFE08A), keyOverride(keys, 1, 5).keyBackground);

        mController.setScreenColours(ScreenColours.of(com.termux.app.chrome.RetroCase.of(
            com.termux.app.terminal.PaneRetroStyle.CRT, com.termux.app.chrome.RetroCase.Finish.INK, 0), 100), false);
        mController.applyScreenColours();
        assertNull("in a colour of the theme", keyOverride(keys, 1, 4));
        assertEquals(Integer.valueOf(0xFFFFE08A), keyOverride(keys, 1, 5).keyBackground);

        mController.setScreenColours(null, false);
        mController.applyScreenColours();
        assertNotEquals(null, keyOverride(keys, 1, 4));
    }

    /** A floating card has no room for a rim round the keys' recess; put back along the bottom, they stand in it again. */
    @Test
    public void onlyAKeyboardThatDoesNotFloatHasItsKeysInARecess() {
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        mController.setScreenColours(ScreenColours.of(com.termux.app.chrome.RetroCase.of(
            com.termux.app.terminal.PaneRetroStyle.CRT, com.termux.app.chrome.RetroCase.Finish.STONE, 0), 100), false);
        mController.applyScreenColours();
        Keyboard2View keys = (Keyboard2View) mHost.attachedView;

        assertNotEquals(0, keys.getKeyDress().well);
        mController.onKeyboardFormChanged(com.termux.app.place.PlaceLayout.KeyboardForm.FLOATING);
        assertEquals(0, keys.getKeyDress().well);
        mController.onKeyboardFormChanged(com.termux.app.place.PlaceLayout.KeyboardForm.DOCKED);
        assertNotEquals(0, keys.getKeyDress().well);
    }

    @Test
    public void withNothingClaimingTypingThePasteGoesBackToTheCaller() {
        assertFalse(mController.pasteThroughKeyboard());
    }

    @Test
    public void anOfferedValueIsClaimedByTheInterceptorAndNeverTyped() {
        List<KeyValue> intercepted = new java.util.ArrayList<>();
        mController.setKeyValueInterceptor((value, ctrl, alt, shift) -> {
            intercepted.add(value);
            return true;
        });

        assertTrue(mController.offerToInterceptor(KeyValue.getKeyByName("esc"), false, false, false));
        assertEquals(1, intercepted.size());
        assertEquals(android.view.KeyEvent.KEYCODE_ESCAPE, intercepted.get(0).getKeyevent());
    }

    @Test
    public void anOfferedValueNobodyClaimsIsHandedBack() {
        assertFalse(mController.offerToInterceptor(KeyValue.getKeyByName("esc"), false, false, false));
    }

    @Test
    public void enabledOnCreateDefaultsVisibleAndDisableRestoresLegacyOnce() {
        mPreferences.setInAppKeyboardEnabled(true);
        mActivity.getWindow().setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED);

        mController.onCreate(null);

        assertTrue(mController.isEnabled());
        assertTrue(mController.isVisible());
        assertEquals(TermuxInAppKeyboard.ShowReason.FIRST_ENABLE,
            mController.getLastShowReason());
        assertEquals(View.VISIBLE, mHost.container.getVisibility());
        assertEquals(1, mHost.attachCount);
        assertTrue(KeyboardUtils.areDisableSoftKeyboardFlagsSet(mActivity));
        int suppressedMode = mActivity.getWindow().getAttributes().softInputMode;
        assertEquals(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING,
            suppressedMode & WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST);
        assertEquals(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN,
            suppressedMode & WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE);

        mPreferences.setInAppKeyboardEnabled(false);
        mController.onPreferencesReloaded();
        mController.onPreferencesReloaded();

        assertFalse(mController.isEnabled());
        assertFalse(mController.isVisible());
        assertEquals(View.GONE, mHost.container.getVisibility());
        assertEquals(TermuxInAppKeyboard.HideReason.PREFERENCE_DISABLED,
            mController.getLastHideReason());
        assertEquals(1, mHost.restoreLegacyCount);
        assertFalse(KeyboardUtils.areDisableSoftKeyboardFlagsSet(mActivity));
    }

    @Test
    public void everyVisibilityChangeButAFocusOneIsReported() {
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        List<String> reported = new java.util.ArrayList<>();
        mController.setVisibilityListener(shown -> reported.add(shown ? "shown" : "hidden"));

        // The dock button, the keyboard's own hide key, a tool: whatever the reason, a real
        // change is reported once.
        mController.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        mController.show(TermuxInAppKeyboard.ShowReason.TOOL);
        assertEquals(List.of("hidden", "shown"), reported);

        // A call that changes nothing is not a change.
        mController.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        assertEquals(List.of("hidden", "shown"), reported);

        // The text-focus policy's own doing must never come back to it.
        mController.hide(TermuxInAppKeyboard.HideReason.FOCUS);
        mController.show(TermuxInAppKeyboard.ShowReason.FOCUS);
        assertEquals(List.of("hidden", "shown"), reported);

        // And the wall paging away from the terminal is the user's as far as the policy cares.
        mController.hide(TermuxInAppKeyboard.HideReason.WALL_PAGE);
        assertEquals(List.of("hidden", "shown", "hidden"), reported);
    }

    /** A mover that takes every ask and reports a move running as the test sets it. */
    private static final class FakeMover implements TermuxInAppKeyboard.Mover {
        final List<String> asks = new java.util.ArrayList<>();
        boolean moving;
        boolean opening;
        boolean held;

        @Override public boolean move(boolean show, @NonNull Enum<?> reason) {
            asks.add((show ? "show " : "hide ") + reason.name());
            return true;
        }
        @Override public boolean moving() { return moving; }
        @Override public boolean opening() { return opening; }
        @Override public boolean held() { return held; }
    }

    @Test
    public void everyShowDuringACloseMoveTurnsItRound() {
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        FakeMover mover = new FakeMover();
        mController.setMover(mover);
        // A close is running: the keyboard is still visible until it lands.
        mover.moving = true;
        mover.opening = false;
        assertTrue(mController.isVisible());
        assertFalse(mController.isHeadingUp());

        // A terminal tap, the pill's and the dock's toggle, and Display's text focus coming back.
        mController.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        mController.toggle(TermuxInAppKeyboard.ToggleReason.KEYBOARD_ACTION);
        mController.show(TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION);
        mController.show(TermuxInAppKeyboard.ShowReason.FOCUS);
        assertEquals(List.of("show TERMINAL_TAP", "show KEYBOARD_ACTION", "show KEYBOARD_ACTION",
            "show FOCUS"), mover.asks);
    }

    @Test
    public void aHideDuringAnOpeningMoveTurnsItRound() {
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        mController.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        FakeMover mover = new FakeMover();
        mController.setMover(mover);
        mover.moving = true;
        mover.opening = true;
        assertTrue(mController.isHeadingUp());

        mController.hide(TermuxInAppKeyboard.HideReason.FOCUS);
        mController.toggle(TermuxInAppKeyboard.ToggleReason.KEYBOARD_ACTION);
        assertEquals(List.of("hide FOCUS", "hide KEYBOARD_ACTION"), mover.asks);

        // At rest the keyboard's own state decides, as before.
        mover.moving = false;
        assertFalse(mController.isHeadingUp());
    }

    @Test
    public void onlyAClosingMoveNoHandHoldsIsGoingDown() {
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        FakeMover mover = new FakeMover();
        mController.setMover(mover);
        mover.moving = true;
        mover.opening = false;
        assertTrue("a close running on its own", mController.isGoingDown());

        // A handle drag reads as not opening until it is fully up, whichever way the finger goes.
        mover.held = true;
        assertFalse("a move a hand holds", mController.isGoingDown());

        mover.held = false;
        mover.opening = true;
        assertFalse("an opening move", mController.isGoingDown());

        mover.moving = false;
        assertFalse("at rest", mController.isGoingDown());
    }

    /** An owner store in memory. */
    private static final class MemoryStore implements KeyboardOwner.Store {
        KeyboardOwner.Memory held;
        @Override public KeyboardOwner.Memory read() { return held; }
        @Override public void write(@NonNull KeyboardOwner.Memory memory) { held = memory; }
    }

    private TermuxInAppKeyboard recreated(MemoryStore store, Bundle state) throws Exception {
        mController.onDestroy();
        mController = newController();
        mController.setOwnerStore(store);
        mController.onCreate(state);
        return mController;
    }

    @Test
    public void aRecreateBringsBackOnlyAKeyboardYouRaised() throws Exception {
        mPreferences.setInAppKeyboardEnabled(true);
        MemoryStore store = new MemoryStore();
        mController.setOwnerStore(store);
        mController.onCreate(null);
        mController.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        mController.onOwnerEvent(KeyboardOwner.Event.ENTRY_OPENED,
            TermuxInAppKeyboard.ShowReason.TEXT_ENTRY, TermuxInAppKeyboard.HideReason.FOCUS);
        assertTrue(mController.isVisible());
        Bundle state = new Bundle();
        mController.onSaveInstanceState(state);

        TermuxInAppKeyboard again = recreated(store, state);

        assertFalse("its entry died with the activity", again.isVisible());
        assertNull(again.owner().owner());
        assertEquals("written back", KeyboardOwner.Memory.DOWN, store.held);
    }

    @Test
    public void aRecreateWithTheDrawerHavingScrolledYourKeyboardAwayBringsItBackUp() throws Exception {
        mPreferences.setInAppKeyboardEnabled(true);
        MemoryStore store = new MemoryStore();
        mController.setOwnerStore(store);
        mController.onCreate(null);
        mController.onOwnerEvent(KeyboardOwner.Event.TERMINAL_TAP,
            TermuxInAppKeyboard.ShowReason.TERMINAL_TAP, TermuxInAppKeyboard.HideReason.USER_EVENT);
        mController.onOwnerEvent(KeyboardOwner.Event.DRAWER_SCROLLED,
            TermuxInAppKeyboard.ShowReason.RETURN, TermuxInAppKeyboard.HideReason.USER_EVENT);
        assertFalse(mController.isVisible());
        Bundle state = new Bundle();
        mController.onSaveInstanceState(state);

        TermuxInAppKeyboard again = recreated(store, state);

        assertTrue("the drawer does not outlive the recreate", again.isVisible());
        assertEquals(KeyboardOwner.Raiser.USER, again.owner().owner());
        assertEquals(KeyboardOwner.Away.NONE, again.owner().away());
    }

    @Test
    public void aColdStartBringsBackOnlyAKeyboardYouRaised() throws Exception {
        mPreferences.setInAppKeyboardEnabled(true);
        MemoryStore store = new MemoryStore();
        store.held = KeyboardOwner.Memory.DOWN;
        assertFalse(recreated(store, null).isVisible());
        store.held = KeyboardOwner.Memory.UP;
        assertTrue(recreated(store, null).isVisible());
    }

    private Bundle savedAfter(TermuxInAppKeyboard.ShowReason up) {
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        mController.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        if (up != null) mController.show(up);
        Bundle state = new Bundle();
        mController.onSaveInstanceState(state);
        return state;
    }

    @Test
    public void aRecreateOfAKeyboardYouRaisedIsUpAndOneAwayForHomeIsDownAndAway() throws Exception {
        MemoryStore store = new MemoryStore();
        TermuxInAppKeyboard up = recreated(store, savedAfter(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP));
        assertTrue(up.isVisible());
        assertEquals(KeyboardOwner.Raiser.USER, up.owner().owner());

        mController.onOwnerEvent(KeyboardOwner.Event.HOME_ARRIVED,
            TermuxInAppKeyboard.ShowReason.RETURN, TermuxInAppKeyboard.HideReason.USER_EVENT);
        Bundle home = new Bundle();
        mController.onSaveInstanceState(home);
        TermuxInAppKeyboard away = recreated(store, home);
        assertFalse(away.isVisible());
        assertEquals(KeyboardOwner.Away.HOME, away.owner().away());
        assertEquals(KeyboardOwner.Memory.UP_AWAY_HOME, store.held);
        assertEquals(KeyboardOwner.Do.SHOW, away.onOwnerEvent(KeyboardOwner.Event.HOME_LEFT,
            TermuxInAppKeyboard.ShowReason.RETURN, TermuxInAppKeyboard.HideReason.USER_EVENT));

        // Raised on Home by a tap as the window is rebuilt: still up, and the Workspace's still waits beneath it.
        mController.onOwnerEvent(KeyboardOwner.Event.HOME_ARRIVED,
            TermuxInAppKeyboard.ShowReason.RETURN, TermuxInAppKeyboard.HideReason.USER_EVENT);
        mController.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        Bundle tapped = new Bundle();
        mController.onSaveInstanceState(tapped);
        TermuxInAppKeyboard again = recreated(store, tapped);
        assertTrue(again.isVisible());
        again.hide(TermuxInAppKeyboard.HideReason.WALL_PAGE);
        assertEquals(KeyboardOwner.Do.SHOW, again.onOwnerEvent(KeyboardOwner.Event.HOME_LEFT,
            TermuxInAppKeyboard.ShowReason.RETURN, TermuxInAppKeyboard.HideReason.USER_EVENT));
    }

    @Test
    public void aBundleFromMidHideOrWithUnknownNamesRestoresSafely() throws Exception {
        MemoryStore store = new MemoryStore();
        // Mid-hide: the owner is cleared already; an older bundle's visible flag is not read.
        Bundle mid = savedAfter(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        mid.remove("in_app_keyboard_owner");
        mid.putBoolean("com.termux.app.terminal.inappkeyboard.VISIBLE", true);
        TermuxInAppKeyboard down = recreated(store, mid);
        assertFalse("visible with no owner restores down", down.isVisible());
        assertNull(down.owner().owner());

        Bundle unknown = savedAfter(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        unknown.putString("in_app_keyboard_owner", "SOMEBODY_NEW");
        assertFalse(recreated(store, unknown).isVisible());

        Bundle badAway = savedAfter(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        badAway.putString("in_app_keyboard_away", "NOWHERE");
        TermuxInAppKeyboard yours = recreated(store, badAway);
        assertTrue(yours.isVisible());
        assertEquals(KeyboardOwner.Away.NONE, yours.owner().away());
    }

    @Test
    public void aFieldsKeyboardStaysTheFieldsAcrossAHardwareKeyboardComingAndGoing() {
        mPreferences.setInAppKeyboardEnabled(true);
        mPreferences.setSoftKeyboardEnabledOnlyIfNoHardware(true);
        boolean[] attached = {false};
        mController.setHardwareKeyboardDetector(() -> attached[0]);
        mController.onCreate(null);
        mController.hide(TermuxInAppKeyboard.HideReason.USER_EVENT);
        mController.onOwnerEvent(KeyboardOwner.Event.FIELD_FOCUSED,
            TermuxInAppKeyboard.ShowReason.FOCUS, TermuxInAppKeyboard.HideReason.FOCUS);
        assertEquals(KeyboardOwner.Raiser.FIELD, mController.owner().owner());

        attached[0] = true;
        mController.onConfigurationChanged(new Configuration());
        assertFalse(mController.isVisible());
        assertEquals(KeyboardOwner.Away.HARDWARE, mController.owner().away());

        attached[0] = false;
        mController.onConfigurationChanged(new Configuration());
        assertTrue(mController.isVisible());
        assertEquals(KeyboardOwner.Raiser.FIELD, mController.owner().owner());
        assertEquals(KeyboardOwner.Do.HIDE, mController.onOwnerEvent(KeyboardOwner.Event.FIELD_LEFT,
            TermuxInAppKeyboard.ShowReason.FOCUS, TermuxInAppKeyboard.HideReason.USER_EVENT));
    }

    @Test
    public void aRestartWithAHardwareKeyboardAttachedKeepsYourKeyboardRemembered() throws Exception {
        mPreferences.setInAppKeyboardEnabled(true);
        mPreferences.setSoftKeyboardEnabledOnlyIfNoHardware(true);
        boolean[] attached = {true};
        MemoryStore store = new MemoryStore();
        store.held = KeyboardOwner.Memory.UP;
        mController.onDestroy();
        mController = newController();
        mController.setHardwareKeyboardDetector(() -> attached[0]);
        mController.setOwnerStore(store);
        mController.onCreate(null);
        assertFalse(mController.isVisible());
        assertEquals(KeyboardOwner.Raiser.USER, mController.owner().owner());
        assertEquals(KeyboardOwner.Away.HARDWARE, mController.owner().away());
        assertEquals("never written down for a hardware keyboard", KeyboardOwner.Memory.UP, store.held);

        attached[0] = false;
        mController.onConfigurationChanged(new Configuration());
        assertTrue(mController.isVisible());
        assertEquals(KeyboardOwner.Raiser.USER, mController.owner().owner());
    }

    @Test
    public void whatIsPersistedDuringAMoveIsTheStateItIsHeadingFor() {
        mPreferences.setInAppKeyboardEnabled(true);
        MemoryStore store = new MemoryStore();
        mController.setOwnerStore(store);
        mController.onCreate(null);
        mController.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        FakeMover mover = new FakeMover();
        mController.setMover(mover);

        // The mover takes the raise: mVisible has not changed yet, the heading state is up.
        mover.moving = true;
        mover.opening = true;
        mController.onOwnerEvent(KeyboardOwner.Event.PULL_UP,
            TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION, TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        assertEquals(KeyboardOwner.Memory.UP, store.held);

        // And a put-away the mover takes is down.
        mover.opening = false;
        mController.onOwnerEvent(KeyboardOwner.Event.PUT_AWAY,
            TermuxInAppKeyboard.ShowReason.RETURN, TermuxInAppKeyboard.HideReason.USER_EVENT);
        assertEquals(KeyboardOwner.Memory.DOWN, store.held);
    }

    /** Home arriving takes the keyboard down as the one move, asked once. */
    @Test
    public void homeArrivingIsOneMoveAskedOnce() {
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        FakeMover mover = new FakeMover();
        mController.setMover(mover);
        assertEquals(KeyboardOwner.Do.HIDE, mController.onOwnerEvent(KeyboardOwner.Event.HOME_ARRIVED,
            TermuxInAppKeyboard.ShowReason.RETURN, TermuxInAppKeyboard.HideReason.USER_EVENT));
        assertEquals(List.of("hide PARKED"), mover.asks);
        assertTrue("the move owns the landing", mController.isVisible());
        assertEquals(KeyboardOwner.Away.HOME, mController.owner().away());
    }

    /** The gate refusing the move is the one way Home's arrival snaps the keyboard down. */
    @Test
    public void aRefusedHomeMoveHidesAtOnceAndComesBackWithTheWorkspace() {
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        mController.setMover(new TermuxInAppKeyboard.Mover() {
            @Override public boolean move(boolean show, @NonNull Enum<?> reason) { return false; }
        });
        mController.onOwnerEvent(KeyboardOwner.Event.HOME_ARRIVED,
            TermuxInAppKeyboard.ShowReason.RETURN, TermuxInAppKeyboard.HideReason.USER_EVENT);
        assertFalse(mController.isVisible());
        mController.onOwnerEvent(KeyboardOwner.Event.HOME_LEFT,
            TermuxInAppKeyboard.ShowReason.RETURN, TermuxInAppKeyboard.HideReason.USER_EVENT);
        assertTrue(mController.isVisible());
    }

    /** A mover whose rise, turned round, has no way left to go: it lands inside the ask, as the hide asked for. */
    private final class AtOnceMover implements TermuxInAppKeyboard.Mover {
        private boolean mMoving;
        private boolean mLanding;
        @Override public boolean move(boolean show, @NonNull Enum<?> reason) {
            if (mLanding) return false;
            if (show) {
                mController.showForTravel(TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION);
                mMoving = true;
                return true;
            }
            if (!mMoving) return false;
            mLanding = true;
            mMoving = false;
            mController.hide((TermuxInAppKeyboard.HideReason) reason);
            mLanding = false;
            return true;
        }
        @Override public boolean moving() { return mMoving; }
        @Override public boolean opening() { return mMoving; }
    }

    /** Raised, and Home comes in front while it rises: it is away for Home all the same, and comes back. */
    @Test
    public void aRiseThatHomeTurnsRoundAtOnceIsAwayForHome() {
        createdWithStore();
        mController.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        mController.setMover(new AtOnceMover());
        mController.show(TermuxInAppKeyboard.ShowReason.TOOL);
        mController.onOwnerEvent(KeyboardOwner.Event.HOME_ARRIVED, RETURN, USER_EVENT);
        assertFalse(mController.isVisible());
        assertEquals(KeyboardOwner.Away.HOME, mController.owner().away());
        mController.onOwnerEvent(KeyboardOwner.Event.HOME_LEFT, RETURN, USER_EVENT);
        assertTrue("the Workspace has it again", mController.isHeadingUp());
    }

    /** The palette opened and put down on Home while its keyboard still rises: the Workspace's own stays away for Home. */
    @Test
    public void aLentRisePutDownAtOnceGivesTheKeyboardBackToHomesPark() {
        MemoryStore store = createdWithStore();
        mController.onOwnerEvent(KeyboardOwner.Event.HOME_ARRIVED, RETURN, USER_EVENT);
        assertEquals(KeyboardOwner.Away.HOME, mController.owner().away());
        KeyboardOwner.Memory before = store.held;
        mController.setMover(new AtOnceMover());
        mController.onOwnerEvent(KeyboardOwner.Event.ENTRY_OPENED, TermuxInAppKeyboard.ShowReason.TOOL,
            TermuxInAppKeyboard.HideReason.TOOL);
        assertTrue(mController.isHeadingUp());
        mController.onOwnerEvent(KeyboardOwner.Event.ENTRY_CLOSED, TermuxInAppKeyboard.ShowReason.TOOL,
            TermuxInAppKeyboard.HideReason.TOOL);
        assertFalse(mController.isVisible());
        assertEquals(KeyboardOwner.Away.HOME, mController.owner().away());
        assertEquals(before, store.held);
        mController.onOwnerEvent(KeyboardOwner.Event.HOME_LEFT, RETURN, USER_EVENT);
        assertTrue("the Workspace has it again", mController.isHeadingUp());
    }

    // ---- Round 6: the keyboard confirms what happened, the owner keeps the one record ---------

    private static final TermuxInAppKeyboard.ShowReason RETURN = TermuxInAppKeyboard.ShowReason.RETURN;
    private static final TermuxInAppKeyboard.HideReason USER_EVENT = TermuxInAppKeyboard.HideReason.USER_EVENT;

    private MemoryStore createdWithStore() {
        mPreferences.setInAppKeyboardEnabled(true);
        MemoryStore store = new MemoryStore();
        mController.setOwnerStore(store);
        mController.onCreate(null);
        return store;
    }

    /** Review 5d222a84b #1: a hide of a keyboard already down is not a person's, so the park stays. */
    @Test
    public void aFocusHideOfAKeyboardParkedForHomeKeepsThePark() {
        MemoryStore store = createdWithStore();
        mController.onOwnerEvent(KeyboardOwner.Event.HOME_ARRIVED, RETURN, USER_EVENT);
        assertFalse(mController.isVisible());
        mController.hide(TermuxInAppKeyboard.HideReason.FOCUS);
        mController.hide(TermuxInAppKeyboard.HideReason.WALL_PAGE);
        assertEquals(KeyboardOwner.Away.HOME, mController.owner().away());
        assertEquals(KeyboardOwner.Memory.UP_AWAY_HOME, store.held);
        assertEquals(KeyboardOwner.Do.SHOW,
            mController.onOwnerEvent(KeyboardOwner.Event.HOME_LEFT, RETURN, USER_EVENT));
        assertTrue(mController.isVisible());
    }

    /** Review 5d222a84b #2: the hardware keyboard going brings back only a park that still has a raiser. */
    @Test
    public void aHardwareParkWhoseFieldEndedBringsNothingBackWhenTheKeyboardGoes() {
        mPreferences.setSoftKeyboardEnabledOnlyIfNoHardware(true);
        boolean[] attached = {false};
        mController.setHardwareKeyboardDetector(() -> attached[0]);
        createdWithStore();
        mController.hide(USER_EVENT);
        mController.onOwnerEvent(KeyboardOwner.Event.FIELD_FOCUSED,
            TermuxInAppKeyboard.ShowReason.FOCUS, TermuxInAppKeyboard.HideReason.FOCUS);
        attached[0] = true;
        mController.onConfigurationChanged(new Configuration());
        assertEquals(KeyboardOwner.Away.HARDWARE, mController.owner().away());
        assertEquals(KeyboardOwner.Do.NOTHING, mController.onOwnerEvent(KeyboardOwner.Event.FIELD_LEFT,
            TermuxInAppKeyboard.ShowReason.FOCUS, USER_EVENT));

        attached[0] = false;
        mController.onConfigurationChanged(new Configuration());
        assertFalse("nobody asked for it any more", mController.isVisible());
        assertNull(mController.owner().owner());
    }

    /** Review 5d222a84b #3: a field's show the hardware gate keeps out is parked as the field's. */
    @Test
    public void aFieldKeptOutByAHardwareKeyboardComesBackAsTheFieldsWhenItGoes() {
        mPreferences.setSoftKeyboardEnabledOnlyIfNoHardware(true);
        boolean[] attached = {false};
        mController.setHardwareKeyboardDetector(() -> attached[0]);
        createdWithStore();
        mController.hide(USER_EVENT);
        attached[0] = true;
        assertEquals(KeyboardOwner.Do.SHOW, mController.onOwnerEvent(KeyboardOwner.Event.FIELD_FOCUSED,
            TermuxInAppKeyboard.ShowReason.FOCUS, TermuxInAppKeyboard.HideReason.FOCUS));
        assertFalse(mController.isVisible());
        assertEquals(KeyboardOwner.Raiser.FIELD, mController.owner().owner());
        assertEquals(KeyboardOwner.Away.HARDWARE, mController.owner().away());

        attached[0] = false;
        mController.onConfigurationChanged(new Configuration());
        assertTrue(mController.isVisible());
        assertEquals("the field's, not yours", KeyboardOwner.Raiser.FIELD, mController.owner().owner());
        assertEquals(KeyboardOwner.Do.HIDE, mController.onOwnerEvent(KeyboardOwner.Event.FIELD_LEFT,
            TermuxInAppKeyboard.ShowReason.FOCUS, USER_EVENT));
        assertFalse(mController.isVisible());
    }

    /** Review 5d222a84b #4: a park the height editor skips leaves the owner saying up. */
    @Test
    public void aParkWhileTheHeightEditorHoldsTheKeyboardUpChangesNothing() {
        MemoryStore store = createdWithStore();
        mController.beginHeightAdjustment();
        mController.onOwnerEvent(KeyboardOwner.Event.HOME_ARRIVED, RETURN, USER_EVENT);
        assertTrue(mController.isVisible());
        assertTrue(mController.owner().up());
        assertEquals(KeyboardOwner.Away.NONE, mController.owner().away());
        assertEquals(KeyboardOwner.Memory.UP, store.held);
        mController.cancelHeightAdjustment();
    }

    /** Review 5d222a84b #5: switching the keyboard off is an end, a park included. */
    @Test
    public void switchingTheKeyboardOffEndsAPark() {
        MemoryStore store = createdWithStore();
        mController.onOwnerEvent(KeyboardOwner.Event.HOME_ARRIVED, RETURN, USER_EVENT);
        mController.setTurnedOff(true);
        assertNull(mController.owner().owner());
        assertEquals(KeyboardOwner.Memory.DOWN, store.held);
        assertEquals(KeyboardOwner.Do.NOTHING,
            mController.onOwnerEvent(KeyboardOwner.Event.HOME_LEFT, RETURN, USER_EVENT));
        assertFalse(mController.isVisible());
        mController.setTurnedOff(false);
        assertTrue(mController.isVisible());
        assertEquals(KeyboardOwner.Raiser.USER, mController.owner().owner());
    }

    /** Review 5d222a84b #5: the setting off ends an up keyboard and keeps a park for Home. */
    @Test
    public void theSettingOffEndsAnUpKeyboardAndOnAgainKeepsAParkForHome() {
        MemoryStore store = createdWithStore();
        mController.onOwnerEvent(KeyboardOwner.Event.HOME_ARRIVED, RETURN, USER_EVENT);
        mPreferences.setInAppKeyboardEnabled(false);
        mController.onPreferencesReloaded();
        assertEquals(KeyboardOwner.Away.HOME, mController.owner().away());
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onPreferencesReloaded();
        assertFalse("still away for Home", mController.isVisible());
        assertEquals(KeyboardOwner.Away.HOME, mController.owner().away());
        assertEquals(KeyboardOwner.Do.SHOW,
            mController.onOwnerEvent(KeyboardOwner.Event.HOME_LEFT, RETURN, USER_EVENT));
        assertTrue(mController.isVisible());

        mPreferences.setInAppKeyboardEnabled(false);
        mController.onPreferencesReloaded();
        assertNull("an end", mController.owner().owner());
        assertEquals(KeyboardOwner.Memory.DOWN, store.held);
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onPreferencesReloaded();
        assertTrue("whoever switched it on is about to type", mController.isVisible());
        assertEquals(KeyboardOwner.Raiser.USER, mController.owner().owner());
    }

    /** Review 5d222a84b #6: up or down follows from the owner; no visible flag rides the bundle. */
    @Test
    public void theInstanceStateCarriesOnlyTheOwnerAndWhereItIsAway() {
        Bundle state = savedAfter(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        assertFalse(state.containsKey("com.termux.app.terminal.inappkeyboard.VISIBLE"));
        assertEquals("USER", state.getString("in_app_keyboard_owner"));
        assertEquals("NONE", state.getString("in_app_keyboard_away"));
    }

    /**
     * The activity's mover in miniature: it takes an ask only where {@link KeyboardMoveLanding}
     * lets a move start, and counts the timed moves it starts.
     */
    private static final class LandingMover implements TermuxInAppKeyboard.Mover {
        final KeyboardMoveLanding landing = new KeyboardMoveLanding();
        final List<String> moves = new java.util.ArrayList<>();

        @Override public boolean move(boolean show, @NonNull Enum<?> reason) {
            if (!landing.mayStartMove()) return false;
            moves.add((show ? "show " : "hide ") + reason.name());
            return true;
        }
    }

    /**
     * A wall swipe down off a pane's bottom border, finger-driven to the end, lands as the
     * border swipe's hide (TOOL) with the keyboard still visible: it hides at once, once, and
     * starts no timed move from the keyboard-up end. A later show of its own still moves.
     */
    @Test
    public void aCompletedBorderSwipeHidesOnceAndStartsNoMove() {
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        LandingMover mover = new LandingMover();
        mController.setMover(mover);
        assertTrue(mController.isVisible());
        List<Boolean> heard = new java.util.ArrayList<>();
        mController.setVisibilityListener(heard::add);

        mover.landing.land(false, true, null, new KeyboardMoveLanding.Lands() {
            @Override public void landAs(boolean open, @NonNull Enum<?> reason) {
                throw new AssertionError("a swipe lands as the swipe's hide");
            }
            @Override public void landSwipe(boolean open, boolean fromOpen) {
                // TerminalHost#hideInAppKeyboard(false), the border swipe's hide.
                mController.hide(TermuxInAppKeyboard.HideReason.TOOL);
            }
        });

        assertFalse(mController.isVisible());
        assertEquals(List.of(false), heard);
        assertTrue("no timed move from the far end", mover.moves.isEmpty());
        assertTrue(mover.landing.mayStartMove());

        mController.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        assertEquals(List.of("show TERMINAL_TAP"), mover.moves);
    }

    @Test
    public void toggleShowAndHideKeepTheirReasons() {
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);

        mController.toggle(TermuxInAppKeyboard.ToggleReason.KEYBOARD_ACTION);
        assertFalse(mController.isVisible());
        assertEquals(TermuxInAppKeyboard.ToggleReason.KEYBOARD_ACTION,
            mController.getLastToggleReason());
        assertEquals(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION,
            mController.getLastHideReason());

        mController.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        assertTrue(mController.isVisible());
        assertEquals(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP,
            mController.getLastShowReason());

        mController.hide(TermuxInAppKeyboard.HideReason.USER_EVENT);
        assertFalse(mController.isVisible());
        assertEquals(TermuxInAppKeyboard.HideReason.USER_EVENT,
            mController.getLastHideReason());
    }

    @Test
    public void stopAndStartPreserveVisibility() {
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);

        mController.onStop();
        mController.onStart();
        mController.onResume();

        assertTrue(mController.isVisible());
        assertEquals(View.VISIBLE, mHost.container.getVisibility());

        mController.hide(TermuxInAppKeyboard.HideReason.USER_EVENT);
        mController.onStop();
        mController.onStart();
        mController.onResume();

        assertFalse(mController.isVisible());
        assertEquals(View.GONE, mHost.container.getVisibility());
    }

    /**
     * The keyboard is the observer of the place's keyboard type, not its owner: it hears a change
     * and re-runs the geometry pass. That pass is all it does with it — the floating frame
     * and the split row transform hang off the same callback.
     */
    @Test
    public void aKeyboardTypeChangeRerunsTheGeometryPassOnceEach() {
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        assertEquals(PlaceLayout.KeyboardForm.DOCKED, mController.getForm());
        int geometrySyncs = mHost.geometrySyncCount;

        mController.onKeyboardFormChanged(PlaceLayout.KeyboardForm.FLOATING);

        assertEquals(PlaceLayout.KeyboardForm.FLOATING, mController.getForm());
        assertEquals(geometrySyncs + 1, mHost.geometrySyncCount);

        // The same type again is not a change: every arrangement pass hands the type in, and
        // most of them hand in the one already applied.
        mController.onKeyboardFormChanged(PlaceLayout.KeyboardForm.FLOATING);
        assertEquals(geometrySyncs + 1, mHost.geometrySyncCount);

        mController.onKeyboardFormChanged(PlaceLayout.KeyboardForm.DOCKED);
        assertEquals(PlaceLayout.KeyboardForm.DOCKED, mController.getForm());
        assertEquals(geometrySyncs + 2, mHost.geometrySyncCount);
    }

    /** A type stored while the keyboard is off is remembered, without a pass for nobody. */
    @Test
    public void aKeyboardTypeChangeWithTheKeyboardOffIsRememberedButNotLaidOut() {
        mPreferences.setInAppKeyboardEnabled(false);
        mController.onCreate(null);
        assertFalse(mController.isEnabled());
        int geometrySyncs = mHost.geometrySyncCount;

        mController.onKeyboardFormChanged(PlaceLayout.KeyboardForm.FLOATING);

        assertEquals(PlaceLayout.KeyboardForm.FLOATING, mController.getForm());
        assertEquals(geometrySyncs, mHost.geometrySyncCount);
    }

    /** The drawer's search holds its own reasons, so nothing reads its keyboard as the Display frame's. */
    @Test
    public void theDrawerSearchRaisesAndLowersUnderItsOwnReason() {
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        mController.hide(TermuxInAppKeyboard.HideReason.TOOL);

        mController.show(TermuxInAppKeyboard.ShowReason.DRAWER_SEARCH);
        assertTrue(mController.isVisible());
        assertEquals(TermuxInAppKeyboard.ShowReason.DRAWER_SEARCH, mController.getLastShowReason());

        mController.hide(TermuxInAppKeyboard.HideReason.DRAWER_SEARCH);
        assertFalse(mController.isVisible());
        assertEquals(TermuxInAppKeyboard.HideReason.DRAWER_SEARCH, mController.getLastHideReason());
    }

    @Test
    public void externalTextInputTemporarilyYieldsToSystemImeThenRestoresKeyboard() {
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        int geometrySyncs = mHost.geometrySyncCount;

        mController.beginExternalTextInput();

        assertFalse(mController.isVisible());
        assertFalse(mController.isSystemImeSuppressed());
        assertEquals(View.GONE, mHost.container.getVisibility());
        assertFalse(KeyboardUtils.areDisableSoftKeyboardFlagsSet(mActivity));
        assertTrue(mHost.geometrySyncCount > geometrySyncs);
        assertEquals(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
            mActivity.getWindow().getAttributes().softInputMode
                & WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST);

        mController.endExternalTextInput();

        assertTrue(mController.isVisible());
        assertTrue(mController.isSystemImeSuppressed());
        assertEquals(View.VISIBLE, mHost.container.getVisibility());
        assertTrue(KeyboardUtils.areDisableSoftKeyboardFlagsSet(mActivity));
    }

    @Test
    public void savedHiddenVisibilityIsRestoredAcrossRecreation() throws Exception {
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        mController.hide(TermuxInAppKeyboard.HideReason.USER_EVENT);
        Bundle state = new Bundle();
        mController.onSaveInstanceState(state);
        mController.onDestroy();

        mHost = new FakeHost(mActivity);
        mController = newController();
        mController.onCreate(state);

        assertTrue(mController.isEnabled());
        assertFalse(mController.isVisible());
        assertEquals(View.GONE, mHost.container.getVisibility());
        assertEquals(0, mHost.attachCount);
    }

    @Test
    public void persistedGeometryDrivesRendererMeasurementAndPreferenceReload() {
        mPreferences.setInAppKeyboardEnabled(true);
        mPreferences.setInAppKeyboardHeightScale(1.5f);
        mPreferences.setInAppKeyboardKeyMarginScale(1.5f);
        mPreferences.setInAppKeyboardKeyCornerRadiusDp(8f);
        mController.onCreate(null);

        Keyboard2View view = (Keyboard2View) mHost.attachedView;
        assertEquals(1.5f, view.getHeightScale(), 0.0001f);
        assertEquals(1.5f, view.getKeyMarginScale(), 0.0001f);
        float density = mActivity.getResources().getDisplayMetrics().density;
        assertEquals(8f * density, view.getKeyCornerRadiusOverride(), 0.0001f);
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST));
        juloo.keyboard2.Config config = ReflectionHelpers.getField(view, "_config");
        KeyboardData keyboard = ReflectionHelpers.getField(view, "_keyboard");
        Theme.Computed computed = ReflectionHelpers.getField(view, "_tc");
        assertEquals(config.verticalKeyMarginRatio * 1.5f * computed.row_height,
            computed.vertical_margin, 0.0001f);
        assertEquals(config.horizontalKeyMarginRatio * 1.5f
                * ReflectionHelpers.<Float>getField(view, "_keyWidth"),
            computed.horizontal_margin, 0.0001f);
        assertEquals(8f * density, computed.key.border_radius, 0.0001f);
        int expectedHeight = (int) Math.ceil(
            config.rowHeightPx * 1.5f * keyboard.keysHeight
                + view.getPaddingTop() + config.marginTopPx
                + view.getPaddingBottom() + config.bottomMarginPx);
        assertEquals(expectedHeight, view.getMeasuredHeight());
        float scaledLabelSize = ReflectionHelpers.getField(view, "_mainLabelSize");
        view.setHeightScale(1.0f);
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST));
        assertTrue(scaledLabelSize
            > ReflectionHelpers.<Float>getField(view, "_mainLabelSize"));
        view.setHeightScale(1.5f);
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.AT_MOST));
        // The fraction is a hard ceiling on available height; the height scale sizes rows under it
        // but cannot raise it.
        int fractionCap = (int) Math.ceil(500f * config.maxKeyboardHeightFraction);
        assertTrue(Math.abs(fractionCap - view.getMeasuredHeight()) <= 1);

        int geometrySyncs = mHost.geometrySyncCount;
        mPreferences.setInAppKeyboardHeightScale(0.75f);
        mPreferences.setInAppKeyboardKeyMarginScale(0.25f);
        mPreferences.setInAppKeyboardKeyCornerRadiusDp(12f);
        mController.onPreferencesReloaded();

        assertEquals(0.75f, view.getHeightScale(), 0.0001f);
        assertEquals(0.25f, view.getKeyMarginScale(), 0.0001f);
        assertEquals(12f * density, view.getKeyCornerRadiusOverride(), 0.0001f);
        assertTrue(mHost.geometrySyncCount > geometrySyncs);
    }

    @Test
    public void geometryAdjustmentConfirmPersistsAndCancelRestoresAllPreviews() {
        mPreferences.setInAppKeyboardEnabled(true);
        mPreferences.setInAppKeyboardHeightScale(1.0f);
        mPreferences.setInAppKeyboardKeyMarginScale(0.75f);
        mPreferences.setInAppKeyboardKeyCornerRadiusDp(8f);
        mController.onCreate(null);
        mController.hide(TermuxInAppKeyboard.HideReason.USER_EVENT);

        mController.beginHeightAdjustment();
        assertTrue(mController.isVisible());
        assertTrue(mController.isHeightAdjusting());
        assertTrue(mHost.heightAdjustmentVisible);
        int invalidationsBeforePreviews = mHost.measurementInvalidationCount;

        mController.previewHeightScale(3.0f);
        mController.previewKeyMarginScale(9.0f);
        mController.previewKeyCornerRadiusDp(30f);
        assertEquals(1.6f, mController.getHeightScale(), 0.0001f);
        assertEquals(8f, mController.getKeyMarginScale(), 0.0001f);
        assertEquals(24f, mController.getKeyCornerRadiusDp(), 0.0001f);
        assertEquals(invalidationsBeforePreviews + 3, mHost.measurementInvalidationCount);
        assertEquals(1.0f, mPreferences.getInAppKeyboardHeightScale(), 0.0001f);
        assertEquals(0.75f, mPreferences.getInAppKeyboardKeyMarginScale(), 0.0001f);
        assertEquals(8f, mPreferences.getInAppKeyboardKeyCornerRadiusDp(), 0.0001f);
        mController.confirmHeightAdjustment();
        assertFalse(mController.isHeightAdjusting());
        assertFalse(mHost.heightAdjustmentVisible);
        assertEquals(1.6f, mPreferences.getInAppKeyboardHeightScale(), 0.0001f);
        assertEquals(8f, mPreferences.getInAppKeyboardKeyMarginScale(), 0.0001f);
        assertEquals(24f, mPreferences.getInAppKeyboardKeyCornerRadiusDp(), 0.0001f);

        mController.beginHeightAdjustment();
        mController.previewHeightScale(0.6f);
        mController.previewKeyMarginScale(0.2f);
        mController.previewKeyCornerRadiusDp(2f);
        mController.cancelHeightAdjustment();
        assertFalse(mController.isHeightAdjusting());
        assertEquals(invalidationsBeforePreviews + 9, mHost.measurementInvalidationCount);
        assertEquals(1.6f, mController.getHeightScale(), 0.0001f);
        assertEquals(8f, mController.getKeyMarginScale(), 0.0001f);
        assertEquals(24f, mController.getKeyCornerRadiusDp(), 0.0001f);
        assertEquals(1.6f, mPreferences.getInAppKeyboardHeightScale(), 0.0001f);
        assertEquals(8f, mPreferences.getInAppKeyboardKeyMarginScale(), 0.0001f);
        assertEquals(24f, mPreferences.getInAppKeyboardKeyCornerRadiusDp(), 0.0001f);

        assertEquals(1.6f, TermuxInAppKeyboard.calculateHeightScaleForDrag(
            1.0f, -1000f, 400f), 0.0001f);
        assertEquals(0.5f, TermuxInAppKeyboard.calculateHeightScaleForDrag(
            1.0f, 1000f, 400f), 0.0001f);
    }

    /**
     * The keys wear the look's corners; confirming the height grip without moving the radius leaves
     * them following it and the stored radius of 1.x alone, while a radius moved on the grip is
     * handed to {@link TermuxInAppKeyboard.KeyCorners#keep} as the keys' own.
     */
    @Test
    public void confirmingTheGripKeepsOnlyARadiusMovedOnIt() {
        mPreferences.setInAppKeyboardEnabled(true);
        mPreferences.setInAppKeyboardKeyCornerRadiusDp(8f);
        java.util.List<Float> kept = new java.util.ArrayList<>();
        mController.setKeyCorners(new TermuxInAppKeyboard.KeyCorners() {
            @Override public float radiusDp(float stored) { return 3f; }
            @Override public void keep(float radiusDp) { kept.add(radiusDp); }
        });
        mController.onCreate(null);
        assertEquals("the keys wear the look's radius", 3f, mController.getKeyCornerRadiusDp(), 0.0001f);

        mController.beginHeightAdjustment();
        mController.previewHeightScale(1.2f);
        mController.confirmHeightAdjustment();

        assertEquals(1.2f, mPreferences.getInAppKeyboardHeightScale(), 0.0001f);
        assertTrue("an untouched radius keeps following", kept.isEmpty());
        assertEquals("v1's own radius stays stored", 8f,
            mPreferences.getInAppKeyboardKeyCornerRadiusDp(), 0.0001f);

        mController.beginHeightAdjustment();
        mController.previewKeyCornerRadiusDp(14f);
        mController.confirmHeightAdjustment();

        assertEquals("a radius moved on the grip becomes the keys' own",
            java.util.Collections.singletonList(14f), kept);
        assertEquals(8f, mPreferences.getInAppKeyboardKeyCornerRadiusDp(), 0.0001f);
    }

    @Test
    public void disableDetachesRendererAndReenableCreatesFreshView() {
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        View firstView = mHost.attachedView;

        mPreferences.setInAppKeyboardEnabled(false);
        mController.onPreferencesReloaded();

        assertEquals(1, mHost.detachCount);
        assertEquals(0, mHost.container.getChildCount());

        mPreferences.setInAppKeyboardEnabled(true);
        mController.onPreferencesReloaded();

        assertEquals(2, mHost.attachCount);
        assertNotSame(firstView, mHost.attachedView);
    }

    @Test
    public void selectedLayoutSurvivesConfigurationChangeAndInstanceRecreation() throws Exception {
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        mController.requestNumericLayout();
        assertEquals(TermuxInAppKeyboard.LAYOUT_NUMERIC, mController.getSelectedLayoutId());

        View numericView = mHost.attachedView;
        mController.onConfigurationChanged(new Configuration());
        assertEquals(TermuxInAppKeyboard.LAYOUT_NUMERIC, mController.getSelectedLayoutId());
        assertNotSame(numericView, mHost.attachedView);
        assertEquals(KeyEvent.KEYCODE_ESCAPE,
            centerKey((Keyboard2View) mHost.attachedView, 0, 0).getKeyevent());

        mController.requestGreekMathLayout();
        Bundle state = new Bundle();
        mController.onSaveInstanceState(state);
        mController.onDestroy();

        mHost = new FakeHost(mActivity);
        mController = newController();
        mController.onCreate(state);

        assertEquals(TermuxInAppKeyboard.LAYOUT_GREEK_MATH,
            mController.getSelectedLayoutId());
        assertEquals('θ', centerKey((Keyboard2View) mHost.attachedView, 0, 0).getChar());
        // The pads are reached by their own keys, and left by the text key; cycling walks the
        // user's layout ring, which is a single layout until they add to it in Settings.
        mController.requestTextLayout();
        assertEquals(TermuxInAppKeyboard.LAYOUT_MAIN, mController.getSelectedLayoutId());
        mController.requestForwardLayout();
        assertEquals(TermuxInAppKeyboard.LAYOUT_MAIN, mController.getSelectedLayoutId());
    }

    @Test
    public void cyclingWalksTheConfiguredLayoutRingAndRemembersWhereItStopped() throws Exception {
        mPreferences.setInAppKeyboardEnabled(true);
        mPreferences.setInAppKeyboardLayouts("main,latn_dvorak,latn_colemak");
        mController.onCreate(null);
        assertEquals(TermuxInAppKeyboard.LAYOUT_MAIN, mController.getActiveTextLayoutId());

        assertTrue(mController.cycleTextLayout(1));
        assertEquals("latn_dvorak", mController.getActiveTextLayoutId());
        assertEquals("latn_dvorak", mController.getSelectedLayoutId());
        assertEquals("latn_dvorak", mPreferences.getInAppKeyboardActiveLayout());

        mController.requestBackwardLayout();
        assertEquals(TermuxInAppKeyboard.LAYOUT_MAIN, mController.getActiveTextLayoutId());
        mController.requestBackwardLayout();
        assertEquals("latn_colemak", mController.getActiveTextLayoutId());

        // A pad on top of the ring does not move it, and the text key comes back to it.
        mController.requestNumericLayout();
        assertEquals("latn_colemak", mController.getActiveTextLayoutId());
        mController.requestTextLayout();
        assertEquals("latn_colemak", mController.getSelectedLayoutId());

        // Where the ring stopped survives the process, which is what the preference is for.
        Bundle state = new Bundle();
        mController.onSaveInstanceState(state);
        mController.onDestroy();
        mHost = new FakeHost(mActivity);
        mController = newController();
        mController.onCreate(null);
        assertEquals("latn_colemak", mController.getActiveTextLayoutId());
    }

    @Test
    public void aLayoutRemovedFromTheRingStopsBeingTheOneInUse() {
        mPreferences.setInAppKeyboardEnabled(true);
        mPreferences.setInAppKeyboardLayouts("main,latn_dvorak");
        mController.onCreate(null);
        mController.cycleTextLayout(1);
        assertEquals("latn_dvorak", mController.getActiveTextLayoutId());

        mPreferences.setInAppKeyboardLayouts("main");
        mController.onPreferencesReloaded();
        assertEquals(TermuxInAppKeyboard.LAYOUT_MAIN, mController.getActiveTextLayoutId());
        assertEquals(TermuxInAppKeyboard.LAYOUT_MAIN, mController.getSelectedLayoutId());
        // Nothing to cycle to: the ring says so rather than pretending to move.
        assertFalse(mController.cycleTextLayout(1));
    }

    @Test
    public void selectingByIdAcceptsOnlyCataloguedLayouts() {
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        assertTrue(mController.selectTextLayout("latn_dvorak", false));
        assertEquals("latn_dvorak", mController.getActiveTextLayoutId());
        assertFalse(mController.selectTextLayout("latn_atlantean", false));
        assertEquals("latn_dvorak", mController.getActiveTextLayoutId());
        // The pads are not text layouts, so they are not reachable this way either.
        assertFalse(mController.selectTextLayout(TermuxInAppKeyboard.LAYOUT_NUMERIC, false));
    }

    @Test
    public void asyncCustomLayoutInvalidatesFallbackLayoutMeasurement() throws Exception {
        // Under Trmx a layout file is the keyboard only when Custom is chosen.
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(mActivity, false)
            .getSharedPreferences().edit().putString(TrmxKeyboardLayout.KEY, TrmxKeyboardLayout.CUSTOM).commit();
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        mController.onStart();
        int invalidationsBeforeCustomLayout = mHost.measurementInvalidationCount;
        int geometrySyncsBeforeCustomLayout = mHost.geometrySyncCount;

        String twoRowLayout = "<keyboard bottom_row='false'>"
            + "<row><key c='1'/></row>"
            + "<row><key c='2'/></row>"
            + "</keyboard>";
        Files.write(mLayoutFile.toPath(), twoRowLayout.getBytes(StandardCharsets.UTF_8));
        mController.onStart();

        KeyboardData applied = ReflectionHelpers.getField(
            (Keyboard2View) mHost.attachedView, "_keyboard");
        assertEquals(2f, applied.keysHeight, 0.0001f);
        assertTrue(mHost.measurementInvalidationCount > invalidationsBeforeCustomLayout);
        assertTrue(mHost.geometrySyncCount > geometrySyncsBeforeCustomLayout);
    }

    @Test
    public void refreshMaterialPaletteIsNoOpWhileDisabledHiddenOrDestroyed() {
        mPreferences.setInAppKeyboardEnabled(false);
        mController.onCreate(null);
        applyMaterialRoles(true);

        assertFalse("a disabled keyboard must not resolve or repaint anything",
            mController.refreshMaterialPalette());

        mPreferences.setInAppKeyboardEnabled(true);
        mController.onPreferencesReloaded();
        Keyboard2View view = (Keyboard2View) mHost.attachedView;
        Theme shownTheme = ReflectionHelpers.getField(view, "_theme");

        mController.hide(TermuxInAppKeyboard.HideReason.USER_EVENT);
        applyMaterialRoles(false);
        assertFalse("a hidden keyboard is not repainted in place",
            mController.refreshMaterialPalette());
        assertSame(shownTheme, ReflectionHelpers.<Theme>getField(view, "_theme"));

        // Hiding keeps the renderer alive, so the missed change lands on the way back on screen.
        mController.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        assertNotSame(shownTheme, ReflectionHelpers.<Theme>getField(view, "_theme"));

        mController.onDestroy();
        assertFalse("a destroyed keyboard must not touch its detached host",
            mController.refreshMaterialPalette());
    }

    @Test
    public void refreshMaterialPaletteRebuildsOnlyWhenMaterialRolesMove() {
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        Keyboard2View view = (Keyboard2View) mHost.attachedView;
        Theme first = ReflectionHelpers.getField(view, "_theme");

        assertFalse("unmoved Material roles must not rebuild the palette",
            mController.refreshMaterialPalette());
        assertSame(first, ReflectionHelpers.<Theme>getField(view, "_theme"));

        applyMaterialRoles(true);
        assertTrue(mController.refreshMaterialPalette());
        Theme moved = ReflectionHelpers.getField(view, "_theme");
        assertNotSame(first, moved);
        assertNotEquals(first.colorKey, moved.colorKey);

        assertFalse("a repeat wallpaper event with the same palette is a no-op",
            mController.refreshMaterialPalette());
        assertSame(moved, ReflectionHelpers.<Theme>getField(view, "_theme"));
    }

    @Test
    public void refreshMaterialPaletteMovesDynamicSwatchesAndHoldsPinnedOnes() throws Exception {
        // Slot 5 is pinned; slot 3 stays dynamic. One key paints its background from the pinned
        // slot and its primary label from the dynamic one.
        JSONArray swatches = new JSONArray();
        for (int i = 0; i < 24; i++)
            swatches.put(i == 5 ? (Object) Integer.valueOf(0xFF123456) : JSONObject.NULL);
        mPreferences.setInAppKeyboardColorScheme(
            schemeJson(swatches, false, keyAssignment(5, 3)));
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        Keyboard2View view = (Keyboard2View) mHost.attachedView;

        Keyboard2View.KeyColorOverride before = keyOverride(view, 1, 3);
        assertEquals(Integer.valueOf(0xFF123456), before.keyBackground);

        applyMaterialRoles(true);
        assertTrue(mController.refreshMaterialPalette());

        Keyboard2View.KeyColorOverride after = keyOverride(view, 1, 3);
        assertEquals("a pinned swatch never follows the Material theme",
            Integer.valueOf(0xFF123456), after.keyBackground);
        assertNotEquals("a dynamic swatch re-resolves against the new Material roles",
            before.primaryLabel, after.primaryLabel);
    }

    @Test
    public void refreshMaterialPaletteKeepsAnImportedPaletteExactly() throws Exception {
        JSONArray swatches = new JSONArray();
        for (int i = 0; i < 24; i++)
            swatches.put(i < 16 ? (Object) Integer.valueOf(0xFF101010 + i) : JSONObject.NULL);
        mPreferences.setInAppKeyboardColorScheme(schemeJson(swatches, true, null));
        mPreferences.setInAppKeyboardTheme("custom");
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        Keyboard2View view = (Keyboard2View) mHost.attachedView;

        Theme before = ReflectionHelpers.getField(view, "_theme");
        assertEquals(0x101011, before.colorKey & 0x00FFFFFF);
        assertEquals(0xFF101015, before.labelColor);

        applyMaterialRoles(true);
        assertTrue(mController.refreshMaterialPalette());

        Theme after = ReflectionHelpers.getField(view, "_theme");
        assertNotSame(before, after);
        assertEquals("an imported key color survives a wallpaper change",
            before.colorKey, after.colorKey);
        assertEquals("an imported label color survives a wallpaper change",
            before.labelColor, after.labelColor);
        assertEquals(before.colorKeyActivated, after.colorKeyActivated);
    }

    /** Moves every Material source role the keyboard palette is built from. */
    private void applyMaterialRoles(boolean dark) {
        mActivity.getTheme().applyStyle(dark
            ? com.google.android.material.R.style.ThemeOverlay_Material3_Dark
            : com.google.android.material.R.style.ThemeOverlay_Material3_Light, true);
    }

    private static JSONObject keyAssignment(int backgroundSlot, int primarySlot)
        throws JSONException {
        JSONObject assignment = new JSONObject();
        assignment.put("bg", backgroundSlot);
        assignment.put("primary", primarySlot);
        return assignment;
    }

    private static String schemeJson(JSONArray swatches, boolean imported,
                                     JSONObject keyOneThree) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("schemaVersion", InAppKeyboardColorScheme.SCHEMA_VERSION);
        root.put("base16Palette", imported);
        root.put("importedThemeId", "");
        root.put("swatches", swatches);
        JSONObject keys = new JSONObject();
        if (keyOneThree != null)
            keys.put("1:3", keyOneThree);
        root.put("keys", keys);
        return root.toString();
    }

    private static Keyboard2View.KeyColorOverride keyOverride(Keyboard2View view, int row,
                                                              int column) {
        SparseArray<Keyboard2View.KeyColorOverride> overrides =
            ReflectionHelpers.getField(view, "_keyColorOverrides");
        return overrides.get((row << 16) | column);
    }

    private static KeyValue centerKey(Keyboard2View view, int row, int column) {
        KeyboardData keyboard = ReflectionHelpers.getField(view, "_keyboard");
        return keyboard.rows.get(row).keys.get(column).keys[0];
    }

    @Test
    public void withTheHardwareSettingOnAndAKeyboardAttachedTheKeyboardStartsDown() {
        mPreferences.setInAppKeyboardEnabled(true);
        mPreferences.setSoftKeyboardEnabledOnlyIfNoHardware(true);
        mController.setHardwareKeyboardDetector(() -> true);

        mController.onCreate(null);

        assertTrue(mController.isEnabled());
        assertFalse(mController.isVisible());
        mController.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        assertFalse(mController.isVisible());
        mController.show(TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION);
        assertTrue(mController.isVisible());
    }

    @Test
    public void aFieldOpeningLeavesTheKeyboardDownWhileAHardwareKeyboardTypes() {
        mPreferences.setInAppKeyboardEnabled(true);
        mPreferences.setSoftKeyboardEnabledOnlyIfNoHardware(true);
        mController.setHardwareKeyboardDetector(() -> true);
        mController.onCreate(null);

        // A rename, the find strip or a sheet's field asks for typing, not for this keyboard.
        mController.show(TermuxInAppKeyboard.ShowReason.TEXT_ENTRY);
        assertFalse(mController.isVisible());
        assertTrue(mController.yieldsToHardwareKeyboard());
        // The keyboard key is still a person asking for it.
        mController.show(TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION);
        assertTrue(mController.isVisible());
    }

    @Test
    public void aFieldOpeningRaisesTheKeyboardWithNoHardwareKeyboard() {
        mPreferences.setInAppKeyboardEnabled(true);
        mPreferences.setSoftKeyboardEnabledOnlyIfNoHardware(true);
        mController.setHardwareKeyboardDetector(() -> false);
        mController.onCreate(null);
        mController.hide(TermuxInAppKeyboard.HideReason.USER_EVENT);

        mController.show(TermuxInAppKeyboard.ShowReason.TEXT_ENTRY);
        assertTrue(mController.isVisible());
        assertFalse(mController.yieldsToHardwareKeyboard());
    }

    @Test
    public void aKeyboardAFieldRaisedGoesDownWhenAHardwareKeyboardAttaches() {
        mPreferences.setInAppKeyboardEnabled(true);
        mPreferences.setSoftKeyboardEnabledOnlyIfNoHardware(true);
        boolean[] attached = {false};
        mController.setHardwareKeyboardDetector(() -> attached[0]);
        mController.onCreate(null);
        mController.hide(TermuxInAppKeyboard.HideReason.USER_EVENT);
        mController.show(TermuxInAppKeyboard.ShowReason.TEXT_ENTRY);
        assertTrue(mController.isVisible());

        attached[0] = true;
        mController.onConfigurationChanged(new Configuration());
        assertFalse(mController.isVisible());
        assertEquals(TermuxInAppKeyboard.HideReason.HARDWARE_KEYBOARD,
            mController.getLastHideReason());
    }

    @Test
    public void detachingAndAttachingTheHardwareKeyboardShowsAndHidesTheKeyboard() {
        mPreferences.setInAppKeyboardEnabled(true);
        mPreferences.setSoftKeyboardEnabledOnlyIfNoHardware(true);
        boolean[] attached = {true};
        mController.setHardwareKeyboardDetector(() -> attached[0]);
        mController.onCreate(null);
        assertFalse(mController.isVisible());

        attached[0] = false;
        mController.onConfigurationChanged(new Configuration());
        assertTrue(mController.isVisible());

        attached[0] = true;
        mController.onConfigurationChanged(new Configuration());
        assertFalse(mController.isVisible());
        assertEquals(TermuxInAppKeyboard.HideReason.HARDWARE_KEYBOARD,
            mController.getLastHideReason());
    }

    @Test
    public void withTheHardwareSettingOffAKeyboardAttachedChangesNothing() {
        mPreferences.setInAppKeyboardEnabled(true);
        mController.setHardwareKeyboardDetector(() -> true);

        mController.onCreate(null);
        assertTrue(mController.isVisible());

        mController.onConfigurationChanged(new Configuration());
        assertTrue(mController.isVisible());
        mController.hide(TermuxInAppKeyboard.HideReason.USER_EVENT);
        mController.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        assertTrue(mController.isVisible());
    }

    @Test
    public void theKeysWatchTheClipboardOnlyWhileTheyAreUp() {
        ClipboardManager clipboard =
            (ClipboardManager) mActivity.getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(pictureClip("image/png"));
        mPreferences.setInAppKeyboardEnabled(true);

        mController.onCreate(null);
        Keyboard2View view = (Keyboard2View) mHost.attachedView;
        assertEquals(1, clipListeners(clipboard).size());
        assertTrue("what the clipboard holds on show reaches the view", holdsPicture(view));

        clipboard.setPrimaryClip(ClipData.newPlainText("text", "hello"));
        assertFalse("text on the clipboard puts the paste glyph back", holdsPicture(view));

        mController.hide(TermuxInAppKeyboard.HideReason.USER_EVENT);
        assertTrue("down, the keys stop listening", clipListeners(clipboard).isEmpty());
        clipboard.setPrimaryClip(pictureClip("image/png"));
        assertFalse(holdsPicture(view));

        mController.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        assertEquals(1, clipListeners(clipboard).size());
        assertTrue("a picture copied while down shows on the way up", holdsPicture(view));

        mController.onStop();
        assertTrue("a stopped launcher does not listen", clipListeners(clipboard).isEmpty());
        mController.onStart();
        mController.onResume();
        assertEquals(1, clipListeners(clipboard).size());

        mController.onDestroy();
        assertTrue(clipListeners(clipboard).isEmpty());
        mController = null;
    }

    @Test
    public void aRecreatedKeyboardViewIsToldThePictureIsStillThere() {
        ClipboardManager clipboard =
            (ClipboardManager) mActivity.getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(pictureClip("image/jpeg"));
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);

        mController.onConfigurationChanged(mActivity.getResources().getConfiguration());

        Keyboard2View view = (Keyboard2View) mHost.attachedView;
        assertTrue(holdsPicture(view));
        assertEquals(1, clipListeners(clipboard).size());
    }

    @Test
    public void onlyAConcretePictureTypeCountsAsAPicture() {
        assertTrue(TermuxInAppKeyboard.clipboardHoldsPicture(
            new ClipDescription("p", new String[] {"image/png"})));
        // Paste takes the picture even with a caption riding along, so the glyph does too.
        assertTrue(TermuxInAppKeyboard.clipboardHoldsPicture(
            new ClipDescription("p", new String[] {"image/png", ClipDescription.MIMETYPE_TEXT_PLAIN})));
        assertFalse(TermuxInAppKeyboard.clipboardHoldsPicture(
            new ClipDescription("t", new String[] {ClipDescription.MIMETYPE_TEXT_PLAIN})));
        assertFalse(TermuxInAppKeyboard.clipboardHoldsPicture(
            new ClipDescription("w", new String[] {"image/*"})));
        assertFalse("an unfocused launcher is told nothing",
            TermuxInAppKeyboard.clipboardHoldsPicture(null));
    }

    @Test
    public void aScreenshotTakenAfterTheLastCopyShowsOnPasteAndIsTakenOnce() {
        ClipboardManager clipboard =
            (ClipboardManager) mActivity.getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData copied = ClipData.newPlainText("text", "hello");
        clipboard.setPrimaryClip(copied);
        setAt(copied, System.currentTimeMillis() - 60_000);
        RecentScreenshotTest.FakeMedia media = screenshotTakenSecondsAgo(5, 11);
        mPreferences.setInAppKeyboardEnabled(true);

        mController.onCreate(null);
        shadowOf(Looper.getMainLooper()).idle();
        Keyboard2View view = (Keyboard2View) mHost.attachedView;
        assertEquals(1, media.queries);
        assertEquals(PasteOffer.SCREENSHOT, mController.getPasteOffer());
        assertTrue("the paste key shows the screenshot is waiting", holdsPicture(view));

        RecentScreenshot.Shot shot = mController.takeScreenshotToPaste();
        assertEquals(11, shot.id);
        assertEquals("image/png", shot.mime);
        assertEquals(PasteOffer.CLIPBOARD, mController.getPasteOffer());
        assertFalse("taken, the key is the clipboard's again", holdsPicture(view));
        assertNull("one paste takes it", mController.takeScreenshotToPaste());
    }

    @Test
    public void aCopyMadeJustBeforeThePasteWinsOverTheScreenshot() {
        ClipboardManager clipboard =
            (ClipboardManager) mActivity.getSystemService(Context.CLIPBOARD_SERVICE);
        screenshotTakenSecondsAgo(60, 11);
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(PasteOffer.SCREENSHOT, mController.getPasteOffer());

        // The clipboard panel copies and pastes in one go: the paste comes before the keyboard
        // has heard that the copy is newer than the screenshot.
        ClipData copied = ClipData.newPlainText("text", "hello");
        clipboard.setPrimaryClip(copied);
        setAt(copied, System.currentTimeMillis());
        assertEquals(PasteOffer.SCREENSHOT, mController.getPasteOffer());

        assertNull(mController.takeScreenshotToPaste());
        assertEquals(PasteOffer.CLIPBOARD, mController.getPasteOffer());
    }

    @Test
    public void withTheKeysDownPasteIsTheClipboards() {
        screenshotTakenSecondsAgo(5, 11);
        mPreferences.setInAppKeyboardEnabled(true);
        mController.onCreate(null);
        shadowOf(Looper.getMainLooper()).idle();
        Keyboard2View view = (Keyboard2View) mHost.attachedView;
        assertEquals(PasteOffer.SCREENSHOT, mController.getPasteOffer());

        mController.hide(TermuxInAppKeyboard.HideReason.USER_EVENT);
        assertNull(mController.takeScreenshotToPaste());
        assertEquals(PasteOffer.CLIPBOARD, mController.getPasteOffer());
        assertFalse(holdsPicture(view));

        mController.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("untaken, it is offered again on the way up",
            PasteOffer.SCREENSHOT, mController.getPasteOffer());
    }

    /** A fake media store holding one screenshot, readable by the launcher. */
    private RecentScreenshotTest.FakeMedia screenshotTakenSecondsAgo(long seconds, long id) {
        shadowOf(mActivity.getApplication()).grantPermissions(Manifest.permission.READ_EXTERNAL_STORAGE);
        RecentScreenshotTest.FakeMedia media =
            Robolectric.setupContentProvider(RecentScreenshotTest.FakeMedia.class, MediaStore.AUTHORITY);
        media.row(id, System.currentTimeMillis() / 1000 - seconds, "image/png");
        return media;
    }

    /** Stamps [clip], already on the clipboard, as set at [millis] wall clock, as Android does. */
    private static void setAt(ClipData clip, long millis) {
        ReflectionHelpers.callInstanceMethod(clip.getDescription(), "setTimestamp",
            ReflectionHelpers.ClassParameter.from(long.class, millis));
    }

    private static ClipData pictureClip(String type) {
        return new ClipData(new ClipDescription("picture", new String[] {type}),
            new ClipData.Item(Uri.parse("content://example/picture")));
    }

    private static Collection<?> clipListeners(ClipboardManager clipboard) {
        return ReflectionHelpers.getField(Shadow.extract(clipboard), "listeners");
    }

    private static boolean holdsPicture(Keyboard2View view) {
        return ReflectionHelpers.getField(view, "_pasteShowsPicture");
    }

    // ---- Review 8c37: every show names its real raiser -----------------------------------------

    /**
     * A mover like the activity's: a show it takes pre-rolls the keyboard for travel with the
     * keyboard key's reason (TermuxActivity#preRollTravelKeyboard), then lands as the show it was
     * asked for, later or (with {@link #landInside}) inside the ask.
     */
    private final class PreRollMover implements TermuxInAppKeyboard.Mover {
        boolean landInside;
        boolean moving;
        boolean opening;
        private boolean landing;
        private Enum<?> asked;

        @Override public boolean move(boolean show, @NonNull Enum<?> reason) {
            if (landing) return false;
            asked = reason;
            moving = true;
            opening = show;
            if (show) mController.showForTravel(TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION);
            if (landInside) land();
            return true;
        }
        @Override public boolean moving() { return moving; }
        @Override public boolean opening() { return opening; }

        void land() {
            landing = true;
            moving = false;
            try {
                if (opening) mController.show((TermuxInAppKeyboard.ShowReason) asked);
                else mController.hide((TermuxInAppKeyboard.HideReason) asked);
            } finally {
                landing = false;
            }
        }
    }

    /** Review 8c37 #1: a field's keyboard is the field's from its pre-roll to its later landing. */
    @Test
    public void aMovesPreRollKeepsAFieldsKeyboardTheFieldsThroughItsLanding() {
        preRollKeepsTheFieldsKeyboard(false);
    }

    /** Review 8c37 #1: the same with the move landing inside the ask (a 0 ms move). */
    @Test
    public void aMovesPreRollAndLandingInsideTheAskKeepAFieldsKeyboardTheFields() {
        preRollKeepsTheFieldsKeyboard(true);
    }

    private void preRollKeepsTheFieldsKeyboard(boolean inside) {
        createdWithStore();
        mController.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        PreRollMover mover = new PreRollMover();
        mover.landInside = inside;
        mController.setMover(mover);

        assertEquals(KeyboardOwner.Do.SHOW, mController.onOwnerEvent(KeyboardOwner.Event.FIELD_FOCUSED,
            TermuxInAppKeyboard.ShowReason.FOCUS, TermuxInAppKeyboard.HideReason.FOCUS));
        assertEquals("pre-rolled as the field's", KeyboardOwner.Raiser.FIELD, mController.owner().owner());
        if (!inside) mover.land();
        assertTrue(mController.isVisible());
        assertEquals("landed as the field's", KeyboardOwner.Raiser.FIELD, mController.owner().owner());
        assertEquals(KeyboardOwner.Memory.DOWN, mController.owner().memory());

        mover.landInside = true;
        assertEquals(KeyboardOwner.Do.HIDE, mController.onOwnerEvent(KeyboardOwner.Event.FIELD_LEFT,
            TermuxInAppKeyboard.ShowReason.FOCUS, TermuxInAppKeyboard.HideReason.USER_EVENT));
        assertFalse("the field's end lowers it", mController.isVisible());
        assertNull(mController.owner().owner());
    }

    /** Review 8c37 #1: the palette's keyboard, pre-rolled as the terminal's, is still the palette's. */
    @Test
    public void aMovesPreRollKeepsThePalettesKeyboardThePalettes() {
        createdWithStore();
        mController.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        PreRollMover mover = new PreRollMover();
        mController.setMover(mover);
        mController.onOwnerEvent(KeyboardOwner.Event.ENTRY_OPENED,
            TermuxInAppKeyboard.ShowReason.TEXT_ENTRY, TermuxInAppKeyboard.HideReason.TOOL);
        mover.land();
        assertEquals(KeyboardOwner.Raiser.ENTRY, mController.owner().owner());
        assertEquals(KeyboardOwner.Memory.DOWN, mController.owner().memory());

        // You claiming it meanwhile still makes it yours: a pre-roll does not undo a claim.
        mController.onOwnerEvent(KeyboardOwner.Event.TERMINAL_TAP,
            TermuxInAppKeyboard.ShowReason.TERMINAL_TAP, TermuxInAppKeyboard.HideReason.USER_EVENT);
        assertEquals(KeyboardOwner.Raiser.USER, mController.owner().owner());
        assertEquals(KeyboardOwner.Do.NOTHING, mController.onOwnerEvent(KeyboardOwner.Event.ENTRY_CLOSED,
            TermuxInAppKeyboard.ShowReason.TEXT_ENTRY, TermuxInAppKeyboard.HideReason.TOOL));
        assertTrue(mController.isVisible());
    }

    /** Review 8c37 #1: a hide that turns a pending show round leaves nothing for a later show. */
    @Test
    public void aHideDuringAFieldsMoveForgetsTheFieldsPendingShow() {
        createdWithStore();
        mController.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        PreRollMover mover = new PreRollMover();
        mController.setMover(mover);
        mController.onOwnerEvent(KeyboardOwner.Event.FIELD_FOCUSED,
            TermuxInAppKeyboard.ShowReason.FOCUS, TermuxInAppKeyboard.HideReason.FOCUS);
        mController.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        mover.land();
        assertFalse(mController.isVisible());
        mController.setMover(null);
        mController.show(TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION);
        assertEquals("yours, not the field's left over", KeyboardOwner.Raiser.USER, mController.owner().owner());
    }

    /** Review 8c37 #4: a field kept out by a hardware keyboard that ends brings nothing back. */
    @Test
    public void aFieldParkedForAHardwareKeyboardThatEndsLeavesItDownWhenTheHardwareGoes() {
        mPreferences.setSoftKeyboardEnabledOnlyIfNoHardware(true);
        boolean[] attached = {false};
        mController.setHardwareKeyboardDetector(() -> attached[0]);
        createdWithStore();
        mController.hide(USER_EVENT);
        attached[0] = true;
        mController.onOwnerEvent(KeyboardOwner.Event.FIELD_FOCUSED,
            TermuxInAppKeyboard.ShowReason.FOCUS, TermuxInAppKeyboard.HideReason.FOCUS);
        assertEquals(KeyboardOwner.Away.HARDWARE, mController.owner().away());
        // The field's end, delivered while the keyboard is down (LinuxTextFieldPolicy LOWER).
        assertEquals(KeyboardOwner.Do.NOTHING, mController.onOwnerEvent(KeyboardOwner.Event.FIELD_LEFT,
            TermuxInAppKeyboard.ShowReason.FOCUS, USER_EVENT));
        attached[0] = false;
        mController.onConfigurationChanged(new Configuration());
        assertFalse("no keyboard for a field that is gone", mController.isVisible());
        assertNull(mController.owner().owner());
    }

    /** Review 8c37 #5: turning the keyboard on for a raiser's show makes it that raiser's. */
    @Test
    public void turningTheKeyboardOnForTheDrawersSearchRaisesTheSearchsKeyboard() {
        createdWithStore();
        mController.setTurnedOff(true);
        assertFalse(mController.isVisible());
        mController.turnOnFor(TermuxInAppKeyboard.ShowReason.DRAWER_SEARCH);
        assertTrue(mController.isVisible());
        assertFalse(mController.isTurnedOff());
        assertEquals(KeyboardOwner.Raiser.DRAWER_SEARCH, mController.owner().owner());
        mController.setTurnedOff(true);
        mController.setTurnedOff(false);
        assertEquals("the keyboard key's is yours", KeyboardOwner.Raiser.USER, mController.owner().owner());
    }

    // ---- Round 8: previews and a hand on the handle commit nothing until they land ------------

    /** A mover that takes nothing (every show and hide at once) and reports a hand as the test sets it. */
    private static final class HandMover implements TermuxInAppKeyboard.Mover {
        boolean held;

        @Override public boolean move(boolean show, @NonNull Enum<?> reason) { return false; }
        @Override public boolean moving() { return held; }
        @Override public boolean opening() { return true; }
        @Override public boolean held() { return held; }
    }

    /** Review dbeb8 #2: a pull-up's preview, recreated before the drag lands, starts down. */
    @Test
    public void aPreviewIsNotCommittedToTheBundleOrTheStore() throws Exception {
        MemoryStore store = createdWithStore();
        mController.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        assertEquals(KeyboardOwner.Memory.DOWN, store.held);

        mController.showForTravel(TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION);
        assertTrue("the preview is drawn", mController.isVisible());
        assertTrue(mController.isShownForTravel());
        assertFalse("the owner never heard of it", mController.owner().up());
        assertNull(mController.owner().owner());
        assertEquals(KeyboardOwner.Memory.DOWN, store.held);
        Bundle state = new Bundle();
        mController.onSaveInstanceState(state);

        assertFalse("recreated mid-drag: down", recreated(store, state).isVisible());
        assertFalse("restarted mid-drag: down", recreated(store, null).isVisible());
    }

    /** Review dbeb8 #2: the preview's landing commits it; a preview that came back commits nothing. */
    @Test
    public void aPreviewIsCommittedOnlyByItsLanding() {
        MemoryStore store = createdWithStore();
        mController.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);

        mController.showForTravel(TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION);
        mController.hide(TermuxInAppKeyboard.HideReason.WALL_PAGE);
        assertFalse(mController.isVisible());
        assertNull(mController.owner().owner());
        assertEquals(KeyboardOwner.Memory.DOWN, store.held);

        mController.showForTravel(TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION);
        mController.show(TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION);
        assertFalse(mController.isShownForTravel());
        assertTrue(mController.owner().up());
        assertEquals(KeyboardOwner.Raiser.USER, mController.owner().owner());
        assertEquals(KeyboardOwner.Memory.UP, store.held);
    }

    /** Review dbeb8 #2: a preview over a keyboard away for Home leaves the park as it was. */
    @Test
    public void aPreviewThatCameBackLeavesAParkAsItWas() {
        MemoryStore store = createdWithStore();
        mController.onOwnerEvent(KeyboardOwner.Event.HOME_ARRIVED, RETURN, USER_EVENT);
        mController.showForTravel(TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION);
        mController.hide(TermuxInAppKeyboard.HideReason.WALL_PAGE);
        assertEquals(KeyboardOwner.Away.HOME, mController.owner().away());
        assertEquals(KeyboardOwner.Memory.UP_AWAY_HOME, store.held);
    }

    /** Review dbeb8 #4: under a hand, a field's end is refused, not deferred; the landing decides. */
    @Test
    public void aFieldsEndUnderTheHandIsRefusedAndTheLandingDecides() {
        MemoryStore store = createdWithStore();
        mController.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        HandMover mover = new HandMover();
        mController.setMover(mover);
        mController.onOwnerEvent(KeyboardOwner.Event.FIELD_FOCUSED,
            TermuxInAppKeyboard.ShowReason.FOCUS, TermuxInAppKeyboard.HideReason.FOCUS);
        assertEquals(KeyboardOwner.Raiser.FIELD, mController.owner().owner());

        mover.held = true;
        mController.onOwnerEvent(KeyboardOwner.Event.FIELD_LEFT,
            TermuxInAppKeyboard.ShowReason.FOCUS, USER_EVENT);
        assertTrue("refused: still up", mController.isVisible());
        assertTrue("and the owner says so", mController.owner().up());
        assertEquals(KeyboardOwner.Raiser.FIELD, mController.owner().owner());
        mController.show(TermuxInAppKeyboard.ShowReason.FOCUS);
        mController.hide(TermuxInAppKeyboard.HideReason.HARDWARE_KEYBOARD);
        assertTrue(mController.isVisible());
        assertEquals(KeyboardOwner.Away.NONE, mController.owner().away());

        // Let go back up (TermuxActivity#finishKeyboardMove): you holding it up claims it.
        mover.held = false;
        mController.onOwnerEvent(KeyboardOwner.Event.PULL_UP,
            TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION, TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        assertTrue(mController.isVisible());
        assertEquals(KeyboardOwner.Raiser.USER, mController.owner().owner());
        assertEquals(KeyboardOwner.Memory.UP, store.held);
    }

    /** Review dbeb8 #4: a field focusing under a hand that lets go down leaves it down, nobody's. */
    @Test
    public void aFieldsFocusUnderTheHandIsRefusedAndALandingDownStandsDown() {
        MemoryStore store = createdWithStore();
        mController.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        HandMover mover = new HandMover();
        mController.setMover(mover);
        mover.held = true;
        mController.showForTravel(TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION);
        mController.onOwnerEvent(KeyboardOwner.Event.FIELD_FOCUSED,
            TermuxInAppKeyboard.ShowReason.FOCUS, TermuxInAppKeyboard.HideReason.FOCUS);
        assertNull("refused: nothing recorded", mController.owner().owner());
        assertFalse(mController.owner().up());

        mover.held = false;
        mController.hide(TermuxInAppKeyboard.HideReason.WALL_PAGE);
        assertFalse(mController.isVisible());
        assertNull(mController.owner().owner());
        assertEquals(KeyboardOwner.Memory.DOWN, store.held);
    }

    /** The feature switched off goes through a hand on the handle. */
    @Test
    public void theFeatureSwitchedOffGoesThroughAHand() {
        createdWithStore();
        HandMover mover = new HandMover();
        mController.setMover(mover);
        mover.held = true;
        mController.hide(TermuxInAppKeyboard.HideReason.PREFERENCE_DISABLED);
        assertFalse(mController.isVisible());
    }

    /**
     * The property at the keyboard: random events, previews that land or come back, and hands on
     * the handle that let go either way. Outside a preview the owner says what the screen shows,
     * the store holds what the owner remembers, and the owner's invariants hold; a preview and a
     * hand change neither the owner's up nor the store until they land.
     */
    @Test
    public void randomEventsPreviewsAndHandsKeepOwnerScreenAndStoreAgreeing() {
        MemoryStore store = createdWithStore();
        HandMover mover = new HandMover();
        mController.setMover(mover);
        KeyboardOwner.Event[] events = KeyboardOwner.Event.values();
        java.util.Random random = new java.util.Random(8);
        for (int step = 0; step < 1500; step++) {
            String at = "step " + step;
            int kind = random.nextInt(10);
            if (kind < 6) {
                KeyboardOwner.Event event = events[random.nextInt(events.length)];
                at += " " + event;
                mController.onOwnerEvent(event, showReasonFor(event), hideReasonFor(event));
            } else if (kind < 8) {
                if (mController.isVisible()) continue;
                boolean ownerUp = mController.owner().up();
                KeyboardOwner.Raiser owner = mController.owner().owner();
                KeyboardOwner.Away away = mController.owner().away();
                KeyboardOwner.Memory memory = store.held;
                mController.showForTravel(TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION);
                at += " preview";
                assertEquals("a preview commits nothing, " + at, ownerUp, mController.owner().up());
                assertEquals(at, owner, mController.owner().owner());
                assertEquals(at, away, mController.owner().away());
                assertEquals(at, memory, store.held);
                if (random.nextBoolean()) {
                    at += " landed";
                    mController.show(TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION);
                } else {
                    at += " came back";
                    mController.hide(TermuxInAppKeyboard.HideReason.WALL_PAGE);
                }
            } else {
                // A hand on the handle: events under it are refused; it lets go up or down.
                boolean fromOpen = mController.isVisible();
                if (!fromOpen) mController.showForTravel(TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION);
                boolean visible = mController.isVisible();
                boolean ownerUp = mController.owner().up();
                mover.held = true;
                for (int i = random.nextInt(4); i > 0; i--) {
                    KeyboardOwner.Event event = events[random.nextInt(events.length)];
                    at += " held " + event;
                    mController.onOwnerEvent(event, showReasonFor(event), hideReasonFor(event));
                    assertEquals("a hand keeps the screen, " + at, visible, mController.isVisible());
                    assertEquals("and the owner's up, " + at, ownerUp, mController.owner().up());
                }
                mover.held = false;
                boolean open = random.nextBoolean();
                at += " let go " + (fromOpen ? "from up " : "from down ") + (open ? "up" : "down");
                if (open != fromOpen) {
                    if (open) mController.show(TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION);
                    else mController.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
                } else if (open) {
                    mController.onOwnerEvent(KeyboardOwner.Event.PULL_UP,
                        TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION,
                        TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
                } else {
                    mController.hide(TermuxInAppKeyboard.HideReason.WALL_PAGE);
                }
            }
            assertFalse("landed, " + at, mController.isShownForTravel());
            assertEquals("the owner says what the screen shows, " + at,
                mController.isVisible(), mController.owner().up());
            assertEquals("the store holds what the owner remembers, " + at,
                mController.owner().memory(), store.held);
            KeyboardOwnerTest.invariant(mController.owner(), at);
        }
    }

    private static TermuxInAppKeyboard.ShowReason showReasonFor(KeyboardOwner.Event event) {
        switch (event) {
            case TERMINAL_TAP: return TermuxInAppKeyboard.ShowReason.TERMINAL_TAP;
            case FIELD_FOCUSED: return TermuxInAppKeyboard.ShowReason.FOCUS;
            case ENTRY_OPENED: return TermuxInAppKeyboard.ShowReason.TEXT_ENTRY;
            case DRAWER_SEARCH_OPENED: return TermuxInAppKeyboard.ShowReason.DRAWER_SEARCH;
            case PULL_UP:
            case MOUSE_MODE_RAISED: return TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION;
            case EDITOR_OPENED: return TermuxInAppKeyboard.ShowReason.TOOL;
            default: return RETURN;
        }
    }

    private static TermuxInAppKeyboard.HideReason hideReasonFor(KeyboardOwner.Event event) {
        return event == KeyboardOwner.Event.PUT_AWAY ? TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION
            : event == KeyboardOwner.Event.ENTRY_CLOSED ? TermuxInAppKeyboard.HideReason.TOOL : USER_EVENT;
    }

    private TermuxInAppKeyboard newController() throws Exception {
        mLayoutFile = new File(temporaryFolder.newFolder(), "layout.xml");
        return new TermuxInAppKeyboard(mHost, mPreferences, new DirectExecutorService(),
            mLayoutFile, (diagnostic, userMessage) -> { });
    }

    private static final class DirectExecutorService extends AbstractExecutorService {
        private boolean shutdown;

        @Override public void shutdown() { shutdown = true; }
        @Override public List<Runnable> shutdownNow() {
            shutdown = true;
            return Collections.emptyList();
        }
        @Override public boolean isShutdown() { return shutdown; }
        @Override public boolean isTerminated() { return shutdown; }
        @Override public boolean awaitTermination(long timeout, TimeUnit unit) { return shutdown; }
        @Override public void execute(Runnable command) {
            if (!shutdown)
                command.run();
        }
    }

    private static final class FakeHost implements InAppKeyboardHost {
        final FrameLayout container;
        final TerminalView terminalView;
        int attachCount;
        int detachCount;
        int geometrySyncCount;
        int measurementInvalidationCount;
        int restoreLegacyCount;
        boolean heightAdjustmentVisible;
        View attachedView;

        FakeHost(Activity activity) {
            container = new FrameLayout(activity);
            terminalView = new TerminalView(activity, null);
            container.setVisibility(View.GONE);
        }

        @Override public View getKeyboardContainer() { return container; }
        @Override public void attachKeyboardView(View keyboardView) {
            container.removeAllViews();
            container.addView(keyboardView);
            attachedView = keyboardView;
            attachCount++;
        }
        @Override public void detachKeyboardView() {
            container.removeAllViews();
            attachedView = null;
            detachCount++;
        }
        @Override public void invalidateKeyboardMeasurement() {
            measurementInvalidationCount++;
        }
        @Override public void requestAccessoryGeometrySync() { geometrySyncCount++; }
        @Override public void setKeyboardHeightAdjustmentVisible(boolean visible) {
            heightAdjustmentVisible = visible;
        }
        @Override public TerminalView getTerminalView() { return terminalView; }
        @Override public TerminalSession getCurrentSession() { return null; }
        @Override public void restoreLegacySoftKeyboardState() { restoreLegacyCount++; }
        @Override public void runOnMain(Runnable runnable) { runnable.run(); }
        @Override public void paste() { }
        @Override public void copySelection() { }
        @Override public void requestTextLayout() { }
        @Override public void requestNumericLayout() { }
        @Override public void requestGreekMathLayout() { }
        @Override public void requestForwardLayout() { }
        @Override public void requestBackwardLayout() { }
        @Override public void openLauncherSettings() { }
        @Override public void hideKeyboard() { }
        @Override public void setComposePending(boolean pending) { }
        @Override public void toggleCapsLock() { }
        @Override public void debugLog(String message) { }
    }
}
