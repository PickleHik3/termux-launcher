package com.termux.app;

import com.termux.app.chrome.ChromeRenderer;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;

import com.termux.R;
import com.termux.app.launcher.AppShelf;
import com.termux.app.page.PageKind;
import com.termux.app.page.PaneKind;
import com.termux.app.page.StartInPolicy;
import com.termux.app.terminal.TermuxTerminalSessionActivityClient;
import com.termux.app.terminal.TermuxTerminalViewClient;
import com.termux.app.place.PlaceLayout;
import com.termux.app.place.PlaceLayoutStore;
import com.termux.app.place.PlaceOrientation;
import com.termux.app.place.layout.IconSize;
import com.termux.app.place.layout.LayoutStore;
import com.termux.app.terminal.inappkeyboard.FloatingKeyboardController;
import com.termux.app.terminal.inappkeyboard.KeyboardGeometryChoreographer;
import com.termux.app.terminal.inappkeyboard.KeyboardOwner;
import com.termux.app.terminal.inappkeyboard.KeyboardOwnerPrefs;
import com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard;
import com.termux.app.wall.PaneWallController;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants;
import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties;
import com.termux.view.TerminalView;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;

import juloo.keyboard2.Keyboard2View;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class TermuxActivityInAppKeyboardGeometryTest {

    private TermuxActivity mActivity;
    private TermuxInAppKeyboard mController;

    @After
    public void tearDown() {
        if (mController != null)
            mController.onDestroy();
        if (mActivity != null)
            mActivity.finish();
        // The list is one for the whole process: a shell left in it keeps a later test's service running.
        com.termux.shared.termux.shell.TermuxShellManager shells =
            com.termux.shared.termux.shell.TermuxShellManager.getShellManager();
        if (shells != null) shells.mTermuxSessions.clear();
    }

    @Test
    public void layoutContainsHiddenKeyboardHostsAndToolbarChain() {
        mActivity = Robolectric.buildActivity(TermuxActivity.class).get();
        mActivity.setContentView(R.layout.activity_termux);

        View keyboardContainer = mActivity.findViewById(R.id.inapp_keyboard_container);
        View suggestionHost = mActivity.findViewById(R.id.inapp_keyboard_suggestion_host);
        View heightAdjustControls = mActivity.findViewById(
            R.id.inapp_keyboard_height_adjust_controls);
        View spacingSlider = mActivity.findViewById(
            R.id.inapp_keyboard_key_spacing_slider);
        View radiusSlider = mActivity.findViewById(
            R.id.inapp_keyboard_key_corner_radius_slider);
        FrameLayout keyboardHost = mActivity.findViewById(R.id.inapp_keyboard_view_host);

        assertNotNull(keyboardContainer);
        assertNotNull(suggestionHost);
        assertNotNull(keyboardHost);
        assertNotNull(spacingSlider);
        assertNotNull(radiusSlider);
        assertEquals(View.GONE, keyboardContainer.getVisibility());
        assertEquals(View.GONE, suggestionHost.getVisibility());
        assertEquals(View.GONE, heightAdjustControls.getVisibility());

        assertSame(mActivity.findViewById(R.id.docked_keyboard_host), keyboardContainer.getParent());
        assertEquals(RelativeLayout.TRUE, ((RelativeLayout.LayoutParams)
            keyboardContainer.getLayoutParams()).getRules()[RelativeLayout.ALIGN_PARENT_BOTTOM]);
    }

    @Test
    public void controllerIsCreatedLazilyWhenPreferenceBecomesEnabled() {
        TermuxAppSharedPreferences preferences = prepareActivity(false);

        ReflectionHelpers.callInstanceMethod(mActivity, "initializeInAppKeyboard",
            ReflectionHelpers.ClassParameter.from(Bundle.class, null));
        assertNull(ReflectionHelpers.getField(mActivity, "mInAppKeyboard"));

        preferences.setInAppKeyboardEnabled(true);
        ReflectionHelpers.callInstanceMethod(mActivity, "initializeInAppKeyboard",
            ReflectionHelpers.ClassParameter.from(Bundle.class, null));

        mController = ReflectionHelpers.getField(mActivity, "mInAppKeyboard");
        assertNotNull(mController);
        assertTrue(mController.isEnabled());
    }

    @Test
    public void adjustIntentEnablesKeyboardShowsOverlayAndIsConsumed() {
        TermuxAppSharedPreferences preferences = prepareActivity(false);
        Intent intent = new Intent(mActivity, TermuxActivity.class)
            .putExtra(TermuxActivity.EXTRA_IN_APP_KEYBOARD_HEIGHT_ADJUST, true);

        ReflectionHelpers.callInstanceMethod(mActivity,
            "handleInAppKeyboardHeightAdjustIntent",
            ReflectionHelpers.ClassParameter.from(Intent.class, intent));

        mController = ReflectionHelpers.getField(mActivity, "mInAppKeyboard");
        assertNotNull(mController);
        assertTrue(preferences.isInAppKeyboardEnabled());
        assertTrue(mController.isVisible());
        assertTrue(mController.isHeightAdjusting());
        assertEquals(View.VISIBLE, mActivity.findViewById(
            R.id.inapp_keyboard_height_adjust_controls).getVisibility());
        com.google.android.material.slider.Slider spacingSlider = mActivity.findViewById(
            R.id.inapp_keyboard_key_spacing_slider);
        com.google.android.material.slider.Slider radiusSlider = mActivity.findViewById(
            R.id.inapp_keyboard_key_corner_radius_slider);
        assertEquals(View.VISIBLE, spacingSlider.getVisibility());
        assertEquals(View.VISIBLE, radiusSlider.getVisibility());
        assertEquals(Math.round(preferences.getInAppKeyboardKeyMarginScale() * 100f),
            Math.round(spacingSlider.getValue()));
        assertEquals(Math.round(preferences.getInAppKeyboardKeyCornerRadiusDp() * 10f),
            Math.round(radiusSlider.getValue()));
        assertFalse(intent.hasExtra(TermuxActivity.EXTRA_IN_APP_KEYBOARD_HEIGHT_ADJUST));

        mController.cancelHeightAdjustment();
        assertEquals(View.GONE, mActivity.findViewById(
            R.id.inapp_keyboard_height_adjust_controls).getVisibility());
    }

    @Test
    public void controllerToggleChangesContainerAndAccessoryGeometry() {
        createActivityHostedController(null);

        View keyboardContainer = mActivity.findViewById(R.id.inapp_keyboard_container);
        View accessoryContainer = mActivity.findViewById(R.id.docked_keyboard_host);
        assertEquals(View.VISIBLE, keyboardContainer.getVisibility());
        assertEquals(View.VISIBLE, accessoryContainer.getVisibility());
        int shownHeight = accessoryContainer.getLayoutParams().height;
        int desiredKeyboardHeight = desiredKeyboardHeightPx();
        assertTrue("four-plus-row keyboard must not reuse the old ~110px stack height",
            desiredKeyboardHeight > 110);
        assertEquals(desiredKeyboardHeight, shownHeight);

        mController.toggle(TermuxInAppKeyboard.ToggleReason.KEYBOARD_ACTION);
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        // A docked in-app keyboard that is on stays laid out while it is down; down is the
        // a translation (KeyboardScene.keyboardTranslationPx), not GONE.
        assertFalse(mController.isVisible());
        assertEquals(View.VISIBLE, keyboardContainer.getVisibility());
        // The container stays laid out with it, as tall as with the keyboard up.
        assertEquals(View.VISIBLE, accessoryContainer.getVisibility());
        assertEquals(shownHeight, accessoryContainer.getLayoutParams().height);

        mController.toggle(TermuxInAppKeyboard.ToggleReason.KEYBOARD_ACTION);
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        assertEquals(View.VISIBLE, keyboardContainer.getVisibility());
        assertEquals(View.VISIBLE, accessoryContainer.getVisibility());
        assertEquals(desiredKeyboardHeightPx(),
            accessoryContainer.getLayoutParams().height);
    }

    /**
     * A cold start with the keyboard down stands its container before the keys exist: they are
     * built at the first idle moment. The first swipe up has to find them laid out.
     */
    @Test
    public void keysBuiltWhileTheKeyboardIsDownAreLaidOutAtTheirHeight() {
        createActivityHostedController(null);
        mController.hide(TermuxInAppKeyboard.HideReason.USER_EVENT);
        Bundle down = new Bundle();
        mController.onSaveInstanceState(down);
        mController.onDestroy();
        ReflectionHelpers.setField(mActivity, "mInAppKeyboard", null);
        hostKeyboard(down);
        settleLayout();
        assertFalse(mController.isVisible());

        mController.prewarm();
        // The frame's geometry step, which no attached window is here to run.
        ReflectionHelpers.callInstanceMethod(
            ReflectionHelpers.<Object>getField(mActivity, "mGeometryHost"), "runBookedFrame");
        settleLayout();

        View keys = ((ViewGroup) mActivity.findViewById(R.id.inapp_keyboard_view_host)).getChildAt(0);
        assertNotNull(keys);
        int height = keys.getHeight();
        assertTrue("the keys stand at their height: " + height, height > 110);

        mController.toggle(TermuxInAppKeyboard.ToggleReason.KEYBOARD_ACTION);
        settleLayout();
        assertTrue(mController.isVisible());
        assertEquals("coming up lays out nothing anew", height, keys.getHeight());
    }

    @Test
    public void rootCappedKeyboardStaysExactInsideShorterAccessoryStackWithoutTopGap() {
        TermuxAppSharedPreferences preferences = prepareActivity(true);
        preferences.setShowTerminalToolbar(true);
        preferences.setAppLauncherExtraKeysRowEnabled(true);
        preferences.setAppLauncherAppsRowEnabled(true);
        preferences.setAppLauncherAzRowEnabled(false);

        ReflectionHelpers.callInstanceMethod(mActivity, "initializeInAppKeyboard",
            ReflectionHelpers.ClassParameter.from(Bundle.class, null));
        mController = ReflectionHelpers.getField(mActivity, "mInAppKeyboard");
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        layoutActivityRoot();
        mActivity.getChromeRenderer().requestSync(ChromeRenderer.SCOPE_APPLY_THIS_FRAME);
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        layoutActivityRoot();

        View root = mActivity.findViewById(R.id.activity_termux_root_relative_layout);
        View accessoryContainer = mActivity.findViewById(R.id.docked_keyboard_host);
        View keyboardContainer = mActivity.findViewById(R.id.inapp_keyboard_container);
        int desiredKeyboardHeight = desiredKeyboardHeightPx();

        assertTrue("accessory stack must use its own exact height, not the content-root height",
            accessoryContainer.getHeight() != root.getHeight());
        assertEquals("keyboard layout must converge to the independently measured height",
            desiredKeyboardHeight, keyboardContainer.getHeight());
        int[] accessoryLocation = new int[2];
        int[] contentLocation = new int[2];
        accessoryContainer.getLocationInWindow(accessoryLocation);
        keyboardContainer.getLocationInWindow(contentLocation);
        assertEquals("the keyboard must start flush at the accessory stack top",
            accessoryLocation[1], contentLocation[1]);
    }

    @Test
    public void theKeyboardsHeightDefinesTerminalBounds() {
        TermuxAppSharedPreferences preferences = prepareActivity(true);
        preferences.setShowTerminalToolbar(true);
        preferences.setAppLauncherExtraKeysRowEnabled(true);
        preferences.setAppLauncherAppsRowEnabled(true);
        preferences.setAppLauncherAzRowEnabled(false);
        TerminalView terminalView = mActivity.findViewById(R.id.terminal_view);
        // Terminal only: the terminal's room is its page's own rest, written into the wall.
        preferences.setUseAs(com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants
            .TERMUX_APP.USE_AS_TERMINAL);
        buildWall().landOnColdStart(preferences.getLauncherStartIn());

        ReflectionHelpers.callInstanceMethod(mActivity, "initializeInAppKeyboard",
            ReflectionHelpers.ClassParameter.from(Bundle.class, null));
        mController = ReflectionHelpers.getField(mActivity, "mInAppKeyboard");
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        layoutActivityRoot();

        View rootRelativeLayout = mActivity.findViewById(R.id.activity_termux_root_relative_layout);
        View accessoryContainer = mActivity.findViewById(R.id.docked_keyboard_host);
        View keyboardContainer = mActivity.findViewById(R.id.inapp_keyboard_container);
        int keyboardHeight = desiredKeyboardHeightPx();
        ReflectionHelpers.callInstanceMethod(mActivity, "applyKeyboardGeometry",
            ReflectionHelpers.ClassParameter.from(boolean.class, true));
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        layoutActivityRoot();

        // The open reveal is gated on the first pre-draw pass. Robolectric never draws, and the
        // blur backdrop cannot become ready headless, so drive the gate until its frame fail-safe
        // reveals the keyboard.
        for (int i = 0; i < 4 && keyboardContainer.getVisibility() != View.VISIBLE; i++) {
            rootRelativeLayout.getViewTreeObserver().dispatchOnPreDraw();
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        }
        assertEquals(View.VISIBLE, keyboardContainer.getVisibility());
        assertEquals(keyboardHeight, accessoryContainer.getLayoutParams().height);
        // The page's room is the rest's: it ends at the keyboard's top, and starts where the wall
        // puts its frame.
        assertEquals(accessoryContainer.getTop(),
            terminalTopInRoot(terminalView) + terminalView.getHeight());
        assertEquals(rootRelativeLayout.getHeight() - keyboardHeight
            - terminalTopInRoot(terminalView), terminalView.getHeight());
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void switchingTheKeyboardFormWithTheKeyboardUpReservesTheKeyboardAsItIsDressed() {
        TermuxAppSharedPreferences preferences = prepareActivity(true);
        preferences.setLayoutStyle(TermuxAppSharedPreferences.LayoutStyle.FLOATING);
        preferences.setShowTerminalToolbar(true);
        preferences.setAppLauncherExtraKeysRowEnabled(true);
        preferences.setAppLauncherAppsRowEnabled(true);
        preferences.setAppLauncherAzRowEnabled(false);
        hostKeyboard(null);
        ReflectionHelpers.callInstanceMethod(mActivity, "addAccessoryLayoutChangeListeners");
        settleLayout();

        View accessoryContainer = mActivity.findViewById(R.id.docked_keyboard_host);
        View keyboardContainer = mActivity.findViewById(R.id.inapp_keyboard_container);
        // Floating to docked dresses the host in the docked card's gaps and rim. The pass the switch
        // runs, before any render, has to reserve the keyboard as it is about to lay out.
        for (PlaceLayout.KeyboardForm form : new PlaceLayout.KeyboardForm[] {
            PlaceLayout.KeyboardForm.FLOATING, PlaceLayout.KeyboardForm.DOCKED}) {
            switchKeyboardForm(form);
            if (form == PlaceLayout.KeyboardForm.FLOATING) {
                settleLayout();
                continue;
            }
            layoutActivityRoot();
            assertTrue(form + ": the keyboard is up", keyboardContainer.getHeight() > 0);
            assertEquals(form + ": the switch's own pass reserves the dressed keyboard",
                keyboardContainer.getHeight(), choreographer().reservedHeightPx());

            settleLayout();
            assertEquals(form + ": the container is as tall as the keyboard in it",
                keyboardContainer.getHeight(), accessoryContainer.getHeight());
        }
    }

    @Test
    public void savedHiddenStateRestoresThroughActivityHost() {
        createActivityHostedController(null);
        mController.hide(TermuxInAppKeyboard.HideReason.USER_EVENT);

        Bundle state = new Bundle();
        mController.onSaveInstanceState(state);
        mController.onDestroy();
        mActivity.finish();
        mController = null;
        mActivity = null;

        createActivityHostedController(state);

        assertTrue(mController.isEnabled());
        assertFalse(mController.isVisible());
        // Hidden, the docked keyboard is still laid out (down is a translation).
        assertEquals(View.VISIBLE,
            mActivity.findViewById(R.id.inapp_keyboard_container).getVisibility());
    }

    /** Home's grid draws its first page while it is still being built, the wall already there. */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void homesGridIsBuiltOverAWallAlreadyThere() {
        prepareActivity(true);
        ReflectionHelpers.setField(mActivity, "mWidgetHostController",
            new com.termux.app.launcher.widget.LauncherWidgetHostController(mActivity));
        buildWall();
        ReflectionHelpers.callInstanceMethod(mActivity, "createWidgetPaneController");
        assertNotNull(ReflectionHelpers.getField(mActivity, "mWidgetPaneController"));
    }

    /** A size written by launcherctl or the Assistant while the launcher is in front. */
    @Test
    public void anIconSizeWrittenFromOutsideIsDrawnAtOnce() {
        prepareActivity(false);
        AppShelf shelf = new AppShelf(mActivity.findViewById(android.R.id.content));
        ReflectionHelpers.setField(mActivity, "mAppShelf", shelf);
        chromePass();
        LayoutStore.shared(mActivity).updateSizes(IconSize.S::into);
        ReflectionHelpers.<Runnable>getField(mActivity, "mLayoutsRelayout").run();
        chromePass();

        assertEquals(Math.round(IconSize.S.dp * mActivity.getResources().getDisplayMetrics().density),
            (int) ReflectionHelpers.<Integer>getField(shelf, "iconSizePx"));
    }

    /** The frame's chrome step, which no attached window is here to run. */
    private void chromePass() {
        ReflectionHelpers.callInstanceMethod(ReflectionHelpers.<Object>getField(mActivity, "mFrames"),
            "flush", ReflectionHelpers.ClassParameter.from(String.class, "test"));
    }

    /** A selection's handles are windows over the app: left on, they stood over Home. */
    @Test
    public void aSelectionEndsWithItsPaneOutOfTheFront() {
        trmxColdStartOnHome(KeyboardOwner.Memory.DOWN);
        TerminalView pane = ReflectionHelpers.getField(mActivity, "mTerminalView");
        pane.mTermSession = new com.termux.terminal.TerminalSession("sh", "/", new String[0],
            new String[0], 100, null);
        Object cursors = ReflectionHelpers.callInstanceMethod(pane, "getTextSelectionCursorController");
        ReflectionHelpers.setField(cursors, "mIsSelectingText", true);
        ReflectionHelpers.setField(cursors, "mShowStartTime", 0L);
        assertTrue(pane.isSelectingText());

        ReflectionHelpers.callInstanceMethod(mActivity, "endTextSelectionsOutOfSight");

        assertFalse(pane.isSelectingText());
    }

    /** A program's clipboard question and its notifications go by the shell the user looks at. */
    @Test
    public void theShellInFrontIsTheFocusedPaneOfTheWorkspaceInFront() {
        com.termux.app.tiling.desktop.TilingDesktop desktop =
            trmxColdStartOnHome(KeyboardOwner.Memory.DOWN);
        ReflectionHelpers.setField(mActivity, "mIsVisible", true);
        com.termux.app.terminal.TerminalHost host =
            ReflectionHelpers.callInstanceMethod(mActivity, "terminalHost");
        assertNull("Home, with nothing focused", host.shellInFront());

        com.termux.terminal.TerminalSession shell = runningShell();
        assertTrue(desktop.adoptShell(shell, true));

        assertSame(shell, host.shellInFront());
        ReflectionHelpers.setField(mActivity, "mIsVisible", false);
        assertNull("the launcher is behind another app", host.shellInFront());
    }

    /** The wall says Home under every Workspace, so dictation goes by the pane in front, not by it. */
    @Test
    public void dictatedTextIsTypedIntoTheTerminalInFrontOfAWorkspace() {
        com.termux.app.tiling.desktop.TilingDesktop desktop = trmxColdStartOnHome(KeyboardOwner.Memory.DOWN);
        assertFalse("Home has no terminal to type into", typeDictated("ls"));

        assertTrue(desktop.adoptShell(runningShell(), true));

        assertEquals(PageKind.HOME, ReflectionHelpers.callInstanceMethod(mActivity, "currentWallPage"));
        assertTrue(typeDictated("ls"));
    }

    /**
     * A Float on Home keeps the desktop's focus while the AI page is in front, and after a Home
     * press took the keys from it: dictated text goes to it only while it has them.
     */
    @Test
    public void dictatedTextGoesToAHomeFloatOnlyWhileItHasTheKeys() {
        com.termux.app.tiling.desktop.TilingDesktop desktop = trmxColdStartOnHome(KeyboardOwner.Memory.DOWN);
        com.termux.terminal.TerminalSession shell = runningShell();
        com.termux.app.terminal.TerminalPaneController panes = new com.termux.app.terminal.TerminalPaneController(
            ReflectionHelpers.createNullProxy(com.termux.app.terminal.TerminalPaneController.Host.class),
            mActivity.findViewById(R.id.terminal_pane_host), mActivity.getLayoutInflater());
        ReflectionHelpers.setField(mActivity, "mPaneController", panes);
        com.termux.app.tiling.TilingStack stack = ReflectionHelpers.getField(desktop, "mStack");
        long id = stack.openIn(com.termux.app.tiling.Place.home(0),
            com.termux.app.tiling.PaneSpec.shell(null), true);
        java.util.Map<Long, String> shells = ReflectionHelpers.getField(desktop, "mShells");
        shells.put(id, shell.mHandle);
        commitPage(PageKind.HOME);
        assertSame("the desktop names the Float", shell, desktop.frontShell());
        assertFalse("without the keys", typeDictated("ls"));

        com.termux.app.terminal.HostedOwner owner = com.termux.app.terminal.HostedOwner.workspacePane(id);
        panes.openHostedFloat(shell, owner);
        // focusHomeFloat() itself wants the Float laid out on screen.
        com.termux.app.terminal.TerminalFocus focus = ReflectionHelpers.getField(panes, "mFocus");
        focus.focus(com.termux.app.terminal.TerminalFocus.Target.hosted(owner),
            com.termux.app.terminal.TerminalFocus.Cause.TAP);
        assertTrue("with them", typeDictated("ls"));

        commitPage(PageKind.ASSISTANT);
        assertFalse("the AI page is in front of it", typeDictated("ls"));
    }

    private boolean typeDictated(String text) {
        return ReflectionHelpers.callInstanceMethod(mActivity, "typeVoiceText",
            ReflectionHelpers.ClassParameter.from(String.class, text));
    }

    private void commitPage(PageKind kind) {
        com.termux.app.page.Pages pages = ReflectionHelpers.getField(mActivity, "mPages");
        pages.recordCommit(1, kind);
    }

    /** Mouse mode's touchpad, Back to the app and the display's return after a stop all ask this. */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void theDisplayIsInFrontWhileItsWindowIs() {
        com.termux.app.tiling.desktop.TilingDesktop desktop = trmxColdStartOnHome(KeyboardOwner.Memory.DOWN);
        assertFalse(displayInFront());
        desktop.openDisplay();
        assertTrue(displayInFront());
        assertTrue(desktop.adoptShell(runningShell(), true));
        assertFalse("a terminal beside it has the keys", displayInFront());
    }

    /** Back over the display with Mouse mode on: the touchpad is no keyboard to put away. */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void backIsNotSpentOnTheTouchpadOverTheDisplay() {
        trmxColdStartOnHome(KeyboardOwner.Memory.DOWN).openDisplay();
        runningDisplay();
        mActivity.setMouseMode(true);
        com.termux.app.x11.DisplayFrameContentPolicy frame =
            ReflectionHelpers.getField(mActivity, "mFrameContent");
        assertEquals(com.termux.app.x11.DisplayFrameContentPolicy.Content.PAD, frame.content());
        assertTrue("the pad stands in the keyboard", mController.isVisible());
        assertFalse(backClosesKeyboard());

        ReflectionHelpers.callInstanceMethod(ReflectionHelpers.getField(mActivity, "mTouchpad"),
            "applyDisplayFrameKeyboard", ReflectionHelpers.ClassParameter.from(boolean.class, true));
        assertTrue("keys in front of it go first", backClosesKeyboard());
        assertEquals(com.termux.app.x11.DisplayFrameContentPolicy.Content.PAD, frame.content());
    }

    /** The Trackpad action: nothing on Home, the Workspace's pointer, and over a running display its touchpad. */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void theTrackpadActionIsThePointerAndOverARunningDisplayTheTouchpad() {
        com.termux.app.tiling.desktop.TilingDesktop desktop = trmxColdStartOnHome(KeyboardOwner.Memory.DOWN);
        assertNull("Home", mActivity.toggleMouseMode());

        desktop.openDisplay();
        assertEquals(Boolean.TRUE, mActivity.toggleMouseMode());
        assertTrue("no display runs, so it is the pointer", desktop.isTrackpadOn());
        assertFalse(mActivity.isMouseMode());

        runningDisplay();
        assertEquals("the pointer is on, so it is what goes", Boolean.FALSE, mActivity.toggleMouseMode());
        assertFalse(desktop.isTrackpadOn());
        assertFalse(mActivity.isMouseMode());

        assertEquals(Boolean.TRUE, mActivity.toggleMouseMode());
        assertTrue("the touchpad", mActivity.isMouseMode());
        assertFalse(desktop.isTrackpadOn());
        assertEquals(Boolean.FALSE, mActivity.toggleMouseMode());
        assertFalse(mActivity.isMouseMode());
    }

    /** Emulator 12-26: turning the phone rebuilds the keyboard, and the touchpad in its frame did not come back. */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void theTouchpadIsThereAfterTheKeyboardIsRebuiltForATurn() {
        trmxColdStartOnHome(KeyboardOwner.Memory.DOWN).openDisplay();
        runningDisplay();
        mActivity.toggleMouseMode();
        com.termux.app.x11.DisplayTouchpadSeat seat = ReflectionHelpers.getField(mActivity, "mTouchpadSeat");
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertNotNull(seat.touchpad());

        // It goes back on a post, and a view outside a window runs none.
        Robolectric.buildActivity(android.app.Activity.class).setup().get().getWindowManager().addView(
            mActivity.getWindow().getDecorView(), new android.view.WindowManager.LayoutParams());
        mController.onConfigurationChanged(mActivity.getResources().getConfiguration());
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertNotNull(seat.touchpad());
    }

    /** Emulator 12-26: pulled down by its handle, the touchpad was still on, so the next press only turned it off. */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void theActionBringsBackATouchpadPulledDown() {
        trmxColdStartOnHome(KeyboardOwner.Memory.DOWN).openDisplay();
        runningDisplay();
        mActivity.toggleMouseMode();
        assertTrue("the pad stands in the keyboard", mController.isVisible());
        mController.onOwnerEvent(KeyboardOwner.Event.PUT_AWAY,
            TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION, TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        assertFalse(mController.isVisible());

        assertEquals(Boolean.TRUE, mActivity.toggleMouseMode());
        assertTrue(mController.isVisible());
        assertEquals("the next press turns it off", Boolean.FALSE, mActivity.toggleMouseMode());
    }

    /** The handle over the touchpad puts it away, whether the pad or the keys stand in it. */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void theHandlePutsTheTouchpadAway() {
        trmxColdStartOnHome(KeyboardOwner.Memory.DOWN).openDisplay();
        runningDisplay();
        mActivity.toggleMouseMode();
        assertTrue("the pad stands in the keyboard", mController.isVisible());
        com.termux.app.controlbar.KeyboardHandle.Listener handle =
            ReflectionHelpers.callInstanceMethod(mActivity, "keyboardHandleListener");
        handle.onSwiped(com.termux.app.controlbar.KeyboardHandle.Swipe.DOWN);
        assertFalse(mController.isVisible());

        assertEquals(Boolean.TRUE, mActivity.toggleMouseMode());
        assertTrue("the keyboard key", mActivity.toggleDisplayFrameKeyboard());
        assertTrue("the keys stand in front of the pad", mController.isVisible());
        handle.onSwiped(com.termux.app.controlbar.KeyboardHandle.Swipe.DOWN);
        assertFalse(mController.isVisible());
    }

    /** A long swipe down over the keys in front of the touchpad brings the pad back, as Back does. */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void aSwipeOverTheKeysGivesTheTouchpadItsPlaceBack() {
        trmxColdStartOnHome(KeyboardOwner.Memory.DOWN).openDisplay();
        runningDisplay();
        mActivity.toggleMouseMode();
        assertTrue("the keyboard key", mActivity.toggleDisplayFrameKeyboard());
        com.termux.app.controlbar.KeyboardHandle.Listener handle =
            ReflectionHelpers.callInstanceMethod(mActivity, "keyboardHandleListener");
        handle.onSwipedOverKeys();
        assertTrue(mController.isVisible());
        com.termux.app.x11.DisplayFrameContentPolicy frame = ReflectionHelpers.getField(mActivity, "mFrameContent");
        assertEquals(com.termux.app.x11.DisplayFrameContentPolicy.Content.PAD, frame.content());
    }

    /** The keys were in front of the touchpad when the keyboard was put away: the touchpad comes, not the keys. */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void theActionBringsTheTouchpadWhereTheKeysWerePutAway() {
        trmxColdStartOnHome(KeyboardOwner.Memory.DOWN).openDisplay();
        runningDisplay();
        mActivity.toggleMouseMode();
        assertTrue("the keyboard key", mActivity.toggleDisplayFrameKeyboard());
        mController.onOwnerEvent(KeyboardOwner.Event.PUT_AWAY,
            TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION, TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);

        assertEquals(Boolean.TRUE, mActivity.toggleMouseMode());
        assertTrue(mController.isVisible());
        com.termux.app.x11.DisplayFrameContentPolicy frame = ReflectionHelpers.getField(mActivity, "mFrameContent");
        assertEquals(com.termux.app.x11.DisplayFrameContentPolicy.Content.PAD, frame.content());
    }

    /** The palette, a sheet or a rename borrows a put away touchpad's frame for its keys, and leaves it put away. */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void aLayerTypedIntoLeavesAPulledDownTouchpadDown() {
        trmxColdStartOnHome(KeyboardOwner.Memory.DOWN).openDisplay();
        runningDisplay();
        mActivity.toggleMouseMode();
        mController.onOwnerEvent(KeyboardOwner.Event.PUT_AWAY,
            TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION, TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        com.termux.app.x11.DisplayTouchpad touchpad = ReflectionHelpers.getField(mActivity, "mTouchpad");
        assertTrue(touchpad.showKeysForTyping());
        assertTrue("its keys", mController.isVisible());

        touchpad.typingEnded();
        assertFalse(mController.isVisible());
        assertEquals("so Trackpad, picked there, brings it back", Boolean.TRUE, mActivity.toggleMouseMode());
        assertTrue(mController.isVisible());
    }

    /** Emulator 12-26: run from the palette with no keyboard up, the touchpad lost its frame to the palette's keyboard sliding away. */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void theTouchpadTurnsAKeyboardOnItsWayDownRound() {
        trmxColdStartOnHome(KeyboardOwner.Memory.DOWN).openDisplay();
        runningDisplay();
        mController.onOwnerEvent(KeyboardOwner.Event.ENTRY_OPENED,
            TermuxInAppKeyboard.ShowReason.TEXT_ENTRY, TermuxInAppKeyboard.HideReason.TOOL);
        assertTrue(mController.isVisible());
        boolean[] move = new boolean[2]; // moving, opening
        mController.setMover(new TermuxInAppKeyboard.Mover() {
            @Override public boolean move(boolean show, @androidx.annotation.NonNull Enum<?> reason) {
                move[0] = true;
                move[1] = show;
                return true;
            }
            @Override public boolean moving() { return move[0]; }
            @Override public boolean opening() { return move[1]; }
        });
        mController.onOwnerEvent(KeyboardOwner.Event.ENTRY_CLOSED,
            TermuxInAppKeyboard.ShowReason.TEXT_ENTRY, TermuxInAppKeyboard.HideReason.TOOL);
        assertTrue("the palette's keyboard is sliding away", mController.isGoingDown());

        mActivity.toggleMouseMode();
        assertFalse(mController.isGoingDown());
        mController.setMover(null);
    }

    /** A keyboard or touchpad coming up over the display leaves a hardware key and Back with it. */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void theDisplayKeepsTheKeysWhenTheKeyboardComesUp() {
        trmxColdStartOnHome(KeyboardOwner.Memory.DOWN).openDisplay();
        runningDisplay();
        com.termux.app.x11.DisplayKeys keys = ReflectionHelpers.getField(mActivity, "mDisplayKeys");
        com.termux.x11.LorieView display = keys.displayView();
        display.setVisibility(View.VISIBLE);
        com.termux.app.x11.DisplayViewFocus.admit(display);
        assertTrue(display.requestFocus());

        mActivity.setMouseMode(true);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertTrue("the touchpad is up", mController.isVisible());
        assertFalse("the terminal behind it takes none", mActivity.getTerminalView().isFocused());
        assertTrue(display.isFocused());
    }

    /** Something of the launcher's typed into over the display has the keys, and the pad after it. */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void theTouchpadMakesWayForTheKeysWhileTheLauncherIsTypedInto() {
        trmxColdStartOnHome(KeyboardOwner.Memory.DOWN).openDisplay();
        runningDisplay();
        mActivity.setMouseMode(true);
        com.termux.app.x11.DisplayTouchpadSeat seat = ReflectionHelpers.getField(mActivity, "mTouchpadSeat");
        assertNotNull(seat.touchpad());

        ReflectionHelpers.callInstanceMethod(mActivity, "ensureInAppTypingKeyboard");
        assertNull("the keys can be touched", seat.touchpad());
        ReflectionHelpers.callInstanceMethod(mActivity, "restoreInAppKeyboardTypingClaim");
        assertNotNull("the pad is back once nothing else types", seat.touchpad());

        com.termux.app.terminal.CommandPaletteTrmxHost search = searchHost();
        assertTrue("search has keys of its own to type on", search.raiseKeyboard());
        assertNull(seat.touchpad());
        search.lowerKeyboard();
        assertNotNull("the pad is back with search closed", seat.touchpad());
    }

    /** A field of the display's that takes the focus under an open search keeps the keys after it. */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void theTouchpadStaysAwayFromADisplayFieldFocusedUnderAnOpenSearch() {
        trmxColdStartOnHome(KeyboardOwner.Memory.DOWN).openDisplay();
        runningDisplay();
        mActivity.setMouseMode(true);
        com.termux.app.x11.DisplayTouchpadSeat seat = ReflectionHelpers.getField(mActivity, "mTouchpadSeat");
        com.termux.app.x11.DisplayTouchpad touchpad = ReflectionHelpers.getField(mActivity, "mTouchpad");
        com.termux.app.terminal.CommandPaletteTrmxHost search = searchHost();
        assertTrue(search.raiseKeyboard());

        touchpad.applyDisplayFrameTextFocus(false);
        assertNull("search is still typed into", seat.touchpad());
        touchpad.applyDisplayFrameTextFocus(true);
        search.lowerKeyboard();
        assertNull("the field has the keys", seat.touchpad());
    }

    /** With the phone's keyboard chosen for the display, Back still puts the launcher's keys down. */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void backPutsTheLaunchersKeysDownOverADisplayTypedIntoWithThePhonesKeyboard() {
        trmxColdStartOnHome(KeyboardOwner.Memory.DOWN).openDisplay();
        runningDisplay();
        ReflectionHelpers.<com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences>getField(
            mActivity, "mPreferences").setX11AndroidKeyboardEnabled(true);
        com.termux.app.x11.DisplayKeys keys = ReflectionHelpers.getField(mActivity, "mDisplayKeys");
        assertTrue(keys.displayTakesSystemKeyboard());

        ReflectionHelpers.callInstanceMethod(mActivity, "ensureInAppTypingKeyboard");
        assertTrue("a sheet is typed into with the launcher's keys", mController.isHeadingUp());
        assertTrue(backClosesKeyboard());
        assertFalse(mController.isHeadingUp());

        mActivity.setMouseMode(true);
        com.termux.app.x11.DisplayTouchpadSeat seat = ReflectionHelpers.getField(mActivity, "mTouchpadSeat");
        assertNotNull(seat.touchpad());
        ReflectionHelpers.callInstanceMethod(mActivity, "ensureInAppTypingKeyboard");
        assertNull(seat.touchpad());
        assertTrue(backClosesKeyboard());
        assertNotNull("the pad is back in their place", seat.touchpad());
        assertFalse("the next Back is the sheet's", backClosesKeyboard());
    }

    /** A display that stops while search is typed into over the touchpad leaves search its keys. */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void searchKeepsItsKeysWhenTheDisplayUnderItStops() {
        trmxColdStartOnHome(KeyboardOwner.Memory.DOWN).openDisplay();
        com.termux.app.x11.X11DisplayHostController running = runningDisplay();
        mActivity.setMouseMode(true);
        assertTrue(searchHost().raiseKeyboard());
        ReflectionHelpers.setField(running, "running", false);
        ReflectionHelpers.callInstanceMethod(mActivity, "tearDownEmbeddedDisplayWindow");
        assertTrue(mController.isHeadingUp());
    }

    private com.termux.app.terminal.CommandPaletteTrmxHost searchHost() {
        return ReflectionHelpers.callConstructor(paletteHostClass(),
            ReflectionHelpers.ClassParameter.from(TermuxActivity.class, mActivity));
    }

    @SuppressWarnings("unchecked")
    private static Class<com.termux.app.terminal.CommandPaletteTrmxHost> paletteHostClass() {
        for (Class<?> inner : TermuxActivity.class.getDeclaredClasses()) {
            if (com.termux.app.terminal.CommandPaletteTrmxHost.class.isAssignableFrom(inner))
                return (Class<com.termux.app.terminal.CommandPaletteTrmxHost>) inner;
        }
        throw new AssertionError("no host for the search over the Dock");
    }

    /** A display stopped in Mouse mode takes the touchpad along, and the keyboard raised for it. */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void theTouchpadGoesWithTheDisplayThatStopped() {
        trmxColdStartOnHome(KeyboardOwner.Memory.DOWN).openDisplay();
        com.termux.app.x11.X11DisplayHostController running = runningDisplay();
        mActivity.setMouseMode(true);
        com.termux.app.x11.DisplayTouchpadSeat seat = ReflectionHelpers.getField(mActivity, "mTouchpadSeat");
        assertNotNull(seat.touchpad());
        ReflectionHelpers.setField(running, "running", false);
        ReflectionHelpers.callInstanceMethod(mActivity, "tearDownEmbeddedDisplayWindow");
        assertNull(seat.touchpad());
        assertFalse("the keyboard is on its way down", mController.isHeadingUp());
    }

    /** Back over a full-screen display gives the window its room back before the app hears it. */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void backOverAFullScreenDisplayLeavesFullScreen() {
        com.termux.app.tiling.desktop.TilingDesktop desktop = trmxColdStartOnHome(KeyboardOwner.Memory.DOWN);
        desktop.openDisplay();
        runningDisplay();
        com.termux.app.controlbar.ControlBar bar = ReflectionHelpers.getField(mActivity, "mControlBar");
        assertTrue(desktop.setFrontFullScreen(true));
        assertTrue(bar.isFullScreen());
        for (int action : new int[] {android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP}) {
            boolean taken = ReflectionHelpers.callInstanceMethod(mActivity, "consumeDisplayWindowKey",
                ReflectionHelpers.ClassParameter.from(android.view.KeyEvent.class,
                    new android.view.KeyEvent(action, android.view.KeyEvent.KEYCODE_BACK)));
            assertTrue(taken);
        }
        assertFalse(bar.isFullScreen());
    }

    private boolean backClosesKeyboard() {
        return ReflectionHelpers.callInstanceMethod(mActivity, "closeKeyboardForBack");
    }

    @androidx.annotation.Nullable private com.termux.app.x11.X11DisplayHostController mFakeDisplay;

    @org.junit.After
    public void letTheFakeDisplayGo() {
        if (mFakeDisplay != null) mFakeDisplay.destroy();
    }

    /** A display server up, as far as the launcher can tell. */
    private com.termux.app.x11.X11DisplayHostController runningDisplay() {
        com.termux.app.x11.X11DisplayHostController controller =
            new com.termux.app.x11.X11DisplayHostController(mActivity, new com.termux.x11.LorieHost.Callbacks() { });
        ReflectionHelpers.setField(controller, "running", true);
        com.termux.app.x11.DisplayServer server = ReflectionHelpers.getField(mActivity, "mDisplayServer");
        server.setController(controller);
        assertTrue(server.isRunning());
        mFakeDisplay = controller;
        return controller;
    }

    private boolean displayInFront() {
        return ReflectionHelpers.callInstanceMethod(mActivity, "isDisplayWindowInFront");
    }

    /** A shell the service holds, with no process: a JVM test has no code for one. */
    private com.termux.terminal.TerminalSession runningShell() {
        com.termux.terminal.TerminalSession shell = new com.termux.terminal.TerminalSession("sh", "/",
            new String[0], new String[0], 100, null);
        shell.setSizeUpdateObserverForTests((columns, rows, cellWidth, cellHeight) -> true);
        com.termux.shared.termux.shell.TermuxShellManager shells =
            com.termux.shared.termux.shell.TermuxShellManager.init(
                org.robolectric.RuntimeEnvironment.getApplication());
        TermuxService service = Robolectric.buildService(TermuxService.class).create().get();
        shells.mTermuxSessions.add(ReflectionHelpers.callConstructor(
            com.termux.shared.termux.shell.command.runner.terminal.TermuxSession.class,
            ReflectionHelpers.ClassParameter.from(com.termux.terminal.TerminalSession.class, shell),
            ReflectionHelpers.ClassParameter.from(com.termux.shared.shell.command.ExecutionCommand.class,
                new com.termux.shared.shell.command.ExecutionCommand(1)),
            ReflectionHelpers.ClassParameter.from(
                com.termux.shared.termux.shell.command.runner.terminal.TermuxSession.TermuxSessionClient.class, null),
            ReflectionHelpers.ClassParameter.from(boolean.class, false)));
        ReflectionHelpers.setField(mActivity, "mTermuxService", service);
        return shell;
    }

    /**
     * Terminal only with every terminal closed: there is no Home to stand on, so the first
     * terminal starts by itself. With Home shown an empty Workspace stays empty.
     */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void terminalOnlyAlwaysHasATerminalToComeTo() {
        com.termux.app.tiling.desktop.TilingDesktop desktop = trmxColdStartOnHome(KeyboardOwner.Memory.DOWN);
        ReflectionHelpers.setField(mActivity, "mPaneController",
            new com.termux.app.terminal.TerminalPaneController(
                ReflectionHelpers.createNullProxy(com.termux.app.terminal.TerminalPaneController.Host.class),
                mActivity.findViewById(R.id.terminal_pane_host), mActivity.getLayoutInflater()));
        int[] started = {0};
        ReflectionHelpers.setField(mActivity, "mTermuxTerminalSessionActivityClient",
            new TermuxTerminalSessionActivityClient(mActivity, mActivity.terminalHost()) {
                @Override public void addNewSession(boolean isFailSafe, String sessionName) {
                    started[0]++;
                }
            });
        TermuxAppSharedPreferences preferences = mActivity.getPreferences();
        assertTrue(desktop.hasTerminal());
        preferences.setUseAs(TermuxPreferenceConstants.TERMUX_APP.USE_AS_TERMINAL);
        ReflectionHelpers.callInstanceMethod(mActivity, "applyUseAs");
        assertEquals("one is open", 0, started[0]);

        preferences.setUseAs(TermuxPreferenceConstants.TERMUX_APP.USE_AS_TERMINAL_HOME);
        com.termux.app.tiling.TilingStack stack = ReflectionHelpers.getField(desktop, "mStack");
        while (desktop.hasTerminal())
            desktop.closeShellPaneNow(stack.firstOfKind(PaneKind.SHELL).id());
        ReflectionHelpers.callInstanceMethod(mActivity, "applyUseAs");
        assertEquals("Home is there to come to", 0, started[0]);

        preferences.setUseAs(TermuxPreferenceConstants.TERMUX_APP.USE_AS_TERMINAL);
        ReflectionHelpers.callInstanceMethod(mActivity, "applyUseAs");
        assertEquals(1, started[0]);
    }

    /** What the keyboard remembers across a restart, as the activity's store holds it. */
    private KeyboardOwnerPrefs ownerStore() {
        return new KeyboardOwnerPrefs(mActivity);
    }

    /**
     * A cold start under Trmx, built the way onCreate builds it: the wall landed on Home, the
     * tiling desktop over it with Home in front, then the keyboard remembering {@code memory}.
     */
    private com.termux.app.tiling.desktop.TilingDesktop trmxColdStartOnHome(
            @androidx.annotation.NonNull KeyboardOwner.Memory memory) {
        TermuxAppSharedPreferences preferences = prepareActivity(true);
        preferences.setAppLauncherWidgetPaneEnabled(true);
        preferences.setLauncherStartIn(StartInPolicy.START_IN_HOME);
        SharedPreferences raw = ReflectionHelpers.getField(preferences, "mSharedPreferences");
        raw.edit().putBoolean(TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_DESKTOP, true).commit();
        ownerStore().write(memory);

        PaneWallController wall = buildWall();
        wall.landOnColdStart(preferences.getLauncherStartIn());
        assertEquals(PageKind.HOME, wall.currentPage());
        ReflectionHelpers.callInstanceMethod(mActivity, "installTilingDesktop");
        com.termux.app.tiling.desktop.TilingDesktop desktop =
            ReflectionHelpers.getField(mActivity, "mTilingDesktop");
        assertNotNull(desktop);
        assertTrue(desktop.front().isHome());
        hostKeyboard(null);
        return desktop;
    }

    // ---- What the Dock's ink is chosen on ------------------------------------------------------

    /** Every time the Dock chooses its ink it tells the letters: here that says how the ground stood just then. */
    private java.util.List<Float> stackWhereTheDockChoseItsInk() {
        java.util.List<Float> stood = new java.util.ArrayList<>();
        Object ground = ReflectionHelpers.getField(mActivity, "mGround");
        ReflectionHelpers.<com.termux.app.controlbar.ControlBar>getField(mActivity, "mControlBar").setAzInkListener(
            () -> stood.add(ReflectionHelpers.<Float>getField(ground, "mStackPosition")));
        return stood;
    }

    /** A slide between Home and the Assistant brings the arriving page's ink along: a picture that rests meanwhile changes none. */
    @Test
    public void aPictureThatRestsDuringASlideLeavesTheDocksInk() {
        trmxColdStartOnHome(KeyboardOwner.Memory.DOWN);
        java.util.List<Float> chosen = stackWhereTheDockChoseItsInk();
        com.termux.app.chrome.WallpaperPan.Host picture = ReflectionHelpers.getField(
            ReflectionHelpers.getField(mActivity, "mWallpaperPan"), "mHost");
        com.termux.app.place.PageSlide slide = ReflectionHelpers.getField(mActivity, "mPageSlide");
        slide.begin(end(PageKind.HOME), end(PageKind.ASSISTANT), 0);
        picture.restsAt(40f, 0f);
        assertEquals(0, chosen.size());
        slide.land(0);
        picture.restsAt(80f, 0f);
        assertTrue("at rest it is chosen on the part that shows", chosen.size() > 0);
    }

    private com.termux.app.place.PageSlide.End end(PageKind page) {
        return new com.termux.app.place.PageSlide.End(
            ReflectionHelpers.callInstanceMethod(mActivity, "endpointPageOf",
                ReflectionHelpers.ClassParameter.from(PageKind.class, page)),
            ReflectionHelpers.callInstanceMethod(mActivity, "pageLayoutOf",
                ReflectionHelpers.ClassParameter.from(PageKind.class, page)));
    }

    /** A jump to a Workspace: the picture rests in the same step, and the ink is chosen on the Workspace's tint. */
    @Test
    public void aJumpTellsTheGroundBeforeThePicture() {
        com.termux.app.tiling.desktop.TilingDesktop desktop = trmxColdStartOnHome(KeyboardOwner.Memory.DOWN);
        com.termux.app.chrome.ChromeRenderer chrome = ReflectionHelpers.getField(mActivity, "mChrome");
        chrome.ink().standOn(999, 999);
        java.util.List<Float> chosen = stackWhereTheDockChoseItsInk();
        com.termux.app.tiling.desktop.TilingDesktop.StackWatcher watcher =
            ReflectionHelpers.getField(desktop, "mStackWatcher");
        watcher.moveStack(1f, ReflectionHelpers.getField(desktop, "mStackStep"), 0, 1);
        assertEquals(java.util.Collections.singletonList(1f), chosen);
    }

    /** The other kind of place was in front before. */
    private void frontCommitted(@androidx.annotation.NonNull com.termux.app.tiling.Place place) {
        ReflectionHelpers.callInstanceMethod(mActivity, "onFrontCommitted",
            ReflectionHelpers.ClassParameter.from(com.termux.app.tiling.Place.class, place),
            ReflectionHelpers.ClassParameter.from(boolean.class, !place.isHome()));
    }

    private boolean keyboardFloating() {
        return ReflectionHelpers.callInstanceMethod(mActivity, "isKeyboardFloating");
    }

    /**
     * Trmx, a Workspace in front (the wall stays on Home under it), the keyboard made Floating
     * through the surface popup's segment: the handle's Docked pill docks it again (emulator
     * check of 0ff89a9b1: the pill wrote the Terminal's layout while the keyboard wore Home's).
     */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void trmxDockedPillDocksAKeyboardTheSurfacePopupFloated() {
        trmxColdStartOnHome(KeyboardOwner.Memory.DOWN);
        frontCommitted(com.termux.app.tiling.Place.workspace(1));
        assertFalse(keyboardFloating());

        Object surfaceLongPress = ReflectionHelpers.getField(mActivity, "mSurfaceLongPress");
        ReflectionHelpers.callInstanceMethod(surfaceLongPress, "setKeyboardForm",
            ReflectionHelpers.ClassParameter.from(PlaceLayout.KeyboardForm.class,
                PlaceLayout.KeyboardForm.FLOATING));
        assertTrue("the segment floats it", keyboardFloating());

        Object menu = ReflectionHelpers.callInstanceMethod(mActivity, "keyboardHandleMenu");
        com.termux.app.controlbar.KeyboardHandleMenu.Host menuHost =
            ReflectionHelpers.getField(menu, "mHost");
        assertTrue("the pill offers Docked to a floating keyboard", menuHost.floating());
        menuHost.onAction(com.termux.app.controlbar.KeyboardHandle.Action.DOCKED);

        assertFalse("the Docked pill docks it", keyboardFloating());
        assertEquals(PlaceLayout.KeyboardForm.DOCKED,
            mActivity.pageLayout().keyboardForm);
        assertFalse(menuHost.floating());
    }

    /**
     * Trmx, a keyboard you raised, a restart onto Home: it is down on Home but still yours,
     * remembered up, and the Workspace coming in front brings it back (the keyboard model).
     */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void trmxColdStartOnHomeParksTheRestoredKeyboardForHome() {
        trmxColdStartOnHome(KeyboardOwner.Memory.UP);
        assertFalse("down on Home", mController.isVisible());
        assertEquals(KeyboardOwner.Raiser.USER, mController.owner().owner());
        assertEquals(KeyboardOwner.Away.HOME, mController.owner().away());
        assertEquals("remembered up, away for Home", KeyboardOwner.Memory.UP_AWAY_HOME,
            ownerStore().read());

        frontCommitted(com.termux.app.tiling.Place.workspace(1));
        assertTrue("the Workspace brings it back", mController.isVisible());
        assertEquals(KeyboardOwner.Memory.UP, ownerStore().read());
    }

    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void aColdStartInTerminalOnlyKeepsTheRestoredKeyboardState() {
        TermuxAppSharedPreferences preferences = prepareActivity(true);
        preferences.setUseAs(com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants
            .TERMUX_APP.USE_AS_TERMINAL);

        PaneWallController wall = buildWall();
        wall.landOnColdStart(preferences.getLauncherStartIn());
        assertEquals(PageKind.TERMINAL, wall.currentPage());

        hostKeyboard(null);
        assertTrue(mController.isVisible());

        // A recreation on the terminal still comes back the way it was left, up or down.
        mController.hide(TermuxInAppKeyboard.HideReason.USER_EVENT);
        Bundle state = new Bundle();
        mController.onSaveInstanceState(state);
        mController.onDestroy();
        ReflectionHelpers.setField(mActivity, "mInAppKeyboard", null);
        hostKeyboard(state);
        assertFalse(mController.isVisible());
    }

    @Test
    public void liveHeightPreviewInvalidatesCachedKeyboardAndTerminalGeometry() {
        TermuxAppSharedPreferences preferences = prepareActivity(true);
        preferences.setUseAs(com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants
            .TERMUX_APP.USE_AS_TERMINAL);
        buildWall().landOnColdStart(preferences.getLauncherStartIn());
        hostKeyboard(null);
        float initialMarginScale = mActivity.getPreferences().getInAppKeyboardKeyMarginScale();
        float initialRadiusDp = mActivity.getPreferences().getInAppKeyboardKeyCornerRadiusDp();
        layoutActivityRoot();
        ViewGroup root = mActivity.findViewById(R.id.activity_termux_root_relative_layout);
        View accessory = mActivity.findViewById(R.id.docked_keyboard_host);
        View keyboard = mActivity.findViewById(R.id.inapp_keyboard_container);
        TerminalView terminal = mActivity.findViewById(R.id.terminal_view);
        int initialHeight = desiredKeyboardHeightPx();

        mController.beginHeightAdjustment();
        mController.previewHeightScale(1.4f);
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        layoutActivityRoot();

        int previewHeight = desiredKeyboardHeightPx();
        assertTrue(previewHeight > initialHeight);
        assertEquals(previewHeight, accessory.getLayoutParams().height);
        assertEquals(previewHeight, keyboard.getHeight());
        assertEquals(accessory.getTop(), terminalTopInRoot(terminal) + terminal.getHeight());
        assertEquals(root.getHeight() - previewHeight - terminalTopInRoot(terminal),
            terminal.getHeight());
        assertFalse(keyboardHeightDirty());

        Keyboard2View keyboardView = (Keyboard2View) ReflectionHelpers.getField(
            mActivity, "mAttachedInAppKeyboardView");
        mController.previewKeyMarginScale(0f);
        mController.previewKeyCornerRadiusDp(12f);
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        layoutActivityRoot();

        assertEquals(0f, keyboardView.getKeyMarginScale(), 0.0001f);
        assertEquals(12f * mActivity.getResources().getDisplayMetrics().density,
            keyboardView.getKeyCornerRadiusOverride(), 0.0001f);
        assertEquals("spacing-only remeasure must preserve deterministic desired height",
            previewHeight, desiredKeyboardHeightPx());
        assertFalse(keyboardHeightDirty());

        mController.cancelHeightAdjustment();
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        layoutActivityRoot();

        assertEquals(initialHeight, desiredKeyboardHeightPx());
        assertEquals(initialHeight, accessory.getLayoutParams().height);
        assertEquals(initialHeight, keyboard.getHeight());
        assertEquals(accessory.getTop(), terminalTopInRoot(terminal) + terminal.getHeight());
        assertEquals(initialMarginScale, keyboardView.getKeyMarginScale(), 0.0001f);
        assertEquals(initialRadiusDp * mActivity.getResources().getDisplayMetrics().density,
            keyboardView.getKeyCornerRadiusOverride(), 0.0001f);
    }

    @Test
    public void confirmingReducedHeightPersistsBeforeFullActivityReload() {
        createActivityHostedController(null);
        layoutActivityRoot();

        mController.beginHeightAdjustment();
        mController.previewHeightScale(0.6f);
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        layoutActivityRoot();
        mActivity.findViewById(R.id.inapp_keyboard_height_adjust_confirm).performClick();

        TermuxAppSharedPreferences preferences = ReflectionHelpers.getField(
            mActivity, "mPreferences");
        assertFalse(mController.isHeightAdjusting());
        assertEquals(0.6f, preferences.getInAppKeyboardHeightScale(), 0.0001f);
    }

    @Test
    public void backWhileTheHeightIsAdjustedPutsTheOldHeightBackAndKeepsTheKeyboard() {
        createActivityHostedController(null);
        float before = mController.getHeightScale();
        mController.beginHeightAdjustment();
        mController.previewHeightScale(1.4f);

        assertTrue(backClosesKeyboard());

        assertFalse(mController.isHeightAdjusting());
        assertEquals(before, mController.getHeightScale(), 0.0001f);
        assertTrue(mController.isVisible());
    }

    private void createActivityHostedController(Bundle state) {
        prepareActivity(true);
        hostKeyboard(state);
    }

    private void hostKeyboard(Bundle state) {
        ReflectionHelpers.callInstanceMethod(mActivity, "initializeInAppKeyboard",
            ReflectionHelpers.ClassParameter.from(Bundle.class, state));
        mController = ReflectionHelpers.getField(mActivity, "mInAppKeyboard");
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
    }

    /** The wall, built the way onCreate builds it: before the keyboard exists. */
    private PaneWallController buildWall() {
        FrameLayout paneHost = mActivity.findViewById(R.id.terminal_pane_host);
        ReflectionHelpers.callInstanceMethod(mActivity, "createPaneWallController",
            ReflectionHelpers.ClassParameter.from(View.class, paneHost));
        return ReflectionHelpers.getField(mActivity, "mPaneWallController");
    }

    /**
     * A light/dark switch builds the window again with the keyboard up, and the keyboard's top was read
     * before the first layout, at the screen's top: every pane opened from then on was lifted clear of
     * it, over the pane above.
     */
    @Test
    public void theKeyboardsTopIsReadOnceTheWindowIsLaidOut() {
        com.termux.app.terminal.TerminalPaneController panes = homeInAWindowJustBuilt(View.VISIBLE);
        ReflectionHelpers.setField(mActivity, "mHomeFloatKeyboardShown", true);

        ReflectionHelpers.callInstanceMethod(mActivity, "syncHomeFloatObstructions");
        assertEquals("nothing to read yet", -1, keyboardTopOf(panes));

        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        int[] stack = new int[2];
        mActivity.findViewById(R.id.docked_keyboard_host).getLocationOnScreen(stack);
        assertTrue("read off the stack where it stands: " + keyboardTopOf(panes) + " from " + stack[1],
            keyboardTopOf(panes) >= stack[1] && stack[1] > 0);
    }

    /** With the launcher keyboard off its stack is hidden and never laid out; the phone's keyboard still covers Home. */
    @Test
    public void thePhonesKeyboardIsReadWithTheLaunchersSwitchedOff() {
        com.termux.app.terminal.TerminalPaneController panes = homeInAWindowJustBuilt(View.GONE);
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        ReflectionHelpers.setField(mActivity, "mHomeFloatImePushPx", 200);

        ReflectionHelpers.callInstanceMethod(mActivity, "syncHomeFloatObstructions");
        assertTrue("its top is known: " + keyboardTopOf(panes), keyboardTopOf(panes) > 0);
    }

    /** Home in front, in a window on a screen whose Dock and keyboard stack is new in it: no place yet. */
    private com.termux.app.terminal.TerminalPaneController homeInAWindowJustBuilt(int stackVisibility) {
        prepareActivity(true);
        ReflectionHelpers.setField(mActivity, "mTermuxActivityRootView",
            mActivity.findViewById(R.id.activity_termux_root_view));
        com.termux.app.terminal.TerminalPaneController panes = new com.termux.app.terminal.TerminalPaneController(
            ReflectionHelpers.createNullProxy(com.termux.app.terminal.TerminalPaneController.Host.class),
            mActivity.findViewById(R.id.terminal_pane_host), mActivity.getLayoutInflater());
        panes.setHomeFloatLayer(new com.termux.app.terminal.HomeFloatLayer(mActivity));
        ReflectionHelpers.setField(mActivity, "mPaneController", panes);
        ReflectionHelpers.<com.termux.app.page.RestingPage>getField(mActivity, "mResting")
            .rest(com.termux.app.page.PageKind.HOME, com.termux.app.page.RestingPage.NO_HOME_PAGE);
        View built = mActivity.findViewById(R.id.docked_keyboard_host);
        ViewGroup window = (ViewGroup) built.getParent();
        int at = window.indexOfChild(built);
        window.removeView(built);
        View fresh = mActivity.getLayoutInflater().inflate(R.layout.activity_termux, null)
            .findViewById(R.id.docked_keyboard_host);
        ((ViewGroup) fresh.getParent()).removeView(fresh);
        fresh.setVisibility(stackVisibility);
        window.addView(fresh, at, built.getLayoutParams());
        Robolectric.buildActivity(android.app.Activity.class).setup().get()
            .setContentView(mActivity.getWindow().getDecorView());
        return panes;
    }

    private static int keyboardTopOf(com.termux.app.terminal.TerminalPaneController panes) {
        return ReflectionHelpers.getField(panes, "mHomeKeyboardTopOnScreenPx");
    }

    private TermuxAppSharedPreferences prepareActivity(boolean keyboardEnabled) {
        mActivity = Robolectric.buildActivity(TermuxActivity.class).get();
        mActivity.setContentView(R.layout.activity_termux);

        SharedPreferences sharedPreferences = mActivity.getSharedPreferences(
            "wp4-geometry-" + System.nanoTime(), Context.MODE_PRIVATE);
        TermuxAppSharedPreferences preferences = new TermuxAppSharedPreferences(
            mActivity, sharedPreferences, null);
        preferences.setInAppKeyboardEnabled(keyboardEnabled);
        preferences.setShowTerminalToolbar(false);
        preferences.setAppLauncherAppsRowEnabled(false);
        preferences.setAppLauncherAzRowEnabled(false);
        preferences.setAppLauncherExtraKeysRowEnabled(false);

        // Production creates this dynamically through TerminalPaneController during onCreate.
        FrameLayout paneHost = mActivity.findViewById(R.id.terminal_pane_host);
        View pane = mActivity.getLayoutInflater().inflate(R.layout.view_terminal_pane, paneHost, false);
        paneHost.addView(pane);
        TerminalView terminalView = pane.findViewById(R.id.terminal_view);
        TermuxTerminalSessionActivityClient sessionClient =
            mActivity.createTermuxTerminalSessionClient();
        TermuxTerminalViewClient viewClient =
            mActivity.createTermuxTerminalViewClient(sessionClient);
        terminalView.setTerminalViewClient(viewClient);
        TermuxAppSharedProperties properties = TermuxAppSharedProperties.init(mActivity);
        properties.loadTermuxPropertiesFromDisk();

        ReflectionHelpers.setField(mActivity, "mPreferences", preferences);
        ReflectionHelpers.setField(mActivity, "mProperties", properties);
        ReflectionHelpers.setField(mActivity, "mTerminalView", terminalView);
        ReflectionHelpers.setField(mActivity, "mTermuxTerminalSessionActivityClient", sessionClient);
        ReflectionHelpers.setField(mActivity, "mTermuxTerminalViewClient", viewClient);
        ReflectionHelpers.setField(mActivity, "mKeyboardHostReady", true);

        layoutActivityRoot();
        return preferences;
    }

    /** The keyboard's measurement memo, on the choreographer. */
    private int desiredKeyboardHeightPx() {
        return choreographer().desiredHeightPx();
    }

    private boolean keyboardHeightDirty() {
        return ReflectionHelpers.getField(choreographer(), "mHeightDirty");
    }

    private KeyboardGeometryChoreographer choreographer() {
        return ReflectionHelpers.getField(mActivity, "mKeyboardGeometry");
    }

    /**
     * The keyboard's share of the arrangement pass (doSyncPlaceLayout): the store takes the form,
     * the floating frame hosts or releases the keyboard, and the keyboard hears its new form, which
     * runs the geometry pass synchronously.
     */
    private void switchKeyboardForm(PlaceLayout.KeyboardForm form) {
        PlaceLayoutStore store = ReflectionHelpers.callInstanceMethod(mActivity, "placeLayoutStore");
        PlaceOrientation orientation = ReflectionHelpers.callInstanceMethod(mActivity,
            "currentPlaceOrientation");
        store.setPlaceKeyboardForm(orientation, form);
        FloatingKeyboardController floating = ReflectionHelpers.getField(mActivity,
            "mFloatingKeyboard");
        floating.onKeyboardFormResolved(form);
        mController.onKeyboardFormChanged(form);
    }

    /** Runs what the last change booked, laying out after each round, until nothing is left. */
    private void settleLayout() {
        for (int i = 0; i < 3; i++) {
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
            layoutActivityRoot();
        }
    }

    /** Where the terminal view's top stands below the root relative layout's, from the layout. */
    private int terminalTopInRoot(View terminal) {
        View root = mActivity.findViewById(R.id.activity_termux_root_relative_layout);
        int top = 0;
        for (View v = terminal; v != null && v != root; v = v.getParent() instanceof View
            ? (View) v.getParent() : null) {
            top += v.getTop();
        }
        return top;
    }

    private void layoutActivityRoot() {
        int widthSpec = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY);
        int heightSpec = View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY);
        ViewGroup root = mActivity.findViewById(R.id.activity_termux_root_view);
        root.measure(widthSpec, heightSpec);
        root.layout(0, 0, 1080, 1920);
    }
}
