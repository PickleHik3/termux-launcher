package com.termux.app;

import com.termux.app.chrome.ChromePolicy;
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
import com.termux.app.page.PageKind;
import com.termux.app.terminal.TermuxTerminalSessionActivityClient;
import com.termux.app.terminal.TermuxTerminalViewClient;
import com.termux.app.place.PlaceLayout;
import com.termux.app.place.PlaceLayoutStore;
import com.termux.app.place.PlaceOrientation;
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
        View toolbarPager = mActivity.findViewById(R.id.terminal_toolbar_view_pager);

        assertNotNull(keyboardContainer);
        assertNotNull(suggestionHost);
        assertNotNull(keyboardHost);
        assertNotNull(spacingSlider);
        assertNotNull(radiusSlider);
        assertEquals(View.GONE, keyboardContainer.getVisibility());
        assertEquals(View.GONE, suggestionHost.getVisibility());
        assertEquals(View.GONE, heightAdjustControls.getVisibility());

        // The dock's rows stand in one ordered stack now instead of hanging off each other, so it
        // is the stack that carries the anchor the chain's last link used to. Updated for the
        // slot under the keyboard: the anchor is the keyboard's column, which is the keyboard
        // and whatever bands stand under it, and exactly the keyboard while none do.
        RelativeLayout.LayoutParams rowStackParams = (RelativeLayout.LayoutParams)
            mActivity.findViewById(R.id.accessory_row_stack).getLayoutParams();
        assertEquals(R.id.accessory_keyboard_column,
            rowStackParams.getRules()[RelativeLayout.ABOVE]);
        assertSame(mActivity.findViewById(R.id.accessory_keyboard_column),
            keyboardContainer.getParent());
        assertEquals(0, rowStackParams.getRules()[RelativeLayout.ALIGN_PARENT_BOTTOM]);
        // The keyboard container is GONE whenever the embedded keyboard is hidden, and the
        // floating and split forms take it out of the accessory stack altogether. Without the
        // parent-bottom fallback, RelativeLayout drops the ABOVE anchor entirely and the whole
        // toolbar stack collapses to the top of the dock.
        assertTrue(rowStackParams.alignWithParent);
        // Updated for P8: the hairline over the keys is no longer a view of theirs — the stack
        // draws one in each gap between two of its bands, so it can never sit on the dock's rim.
        assertSame(mActivity.findViewById(R.id.terminal_toolbar_host), toolbarPager.getParent());
        int[] toolbarOnlyLayerIds = {
            R.id.accessory_surface_host,
            R.id.apps_bar_az_fx_underlay,
            R.id.apps_bar_az_fx_overlay
        };
        for (int layerId : toolbarOnlyLayerIds) {
            RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams)
                mActivity.findViewById(layerId).getLayoutParams();
            assertEquals(R.id.accessory_keyboard_column,
                params.getRules()[RelativeLayout.ABOVE]);
            assertTrue(params.alignWithParent);
        }
        RelativeLayout.LayoutParams labelOverlayParams = (RelativeLayout.LayoutParams)
            mActivity.findViewById(R.id.apps_bar_az_label_overlay).getLayoutParams();
        // The labels stand on the front page's rest, written as a bottom margin: the container
        // is laid out once at the union of both sides' rests, so it is no anchor for them.
        assertEquals(0, labelOverlayParams.getRules()[RelativeLayout.ABOVE]);
        assertTrue(labelOverlayParams.getRules()[RelativeLayout.ALIGN_PARENT_BOTTOM] != 0);
    }

    @Test
    public void toolbarKeyboardMatrixAndCombinedHeightPreserveToolbarBaseline() {
        // Updated for P9: a status bar the place stands along the bottom is a band of this stack,
        // so it keeps the stack on screen with every dock row hidden and the keyboard down.
        assertFalse(TermuxActivity.shouldShowAccessoryStack(false, false, false));
        assertTrue(TermuxActivity.shouldShowAccessoryStack(true, false, false));
        assertTrue(TermuxActivity.shouldShowAccessoryStack(false, true, false));
        assertTrue(TermuxActivity.shouldShowAccessoryStack(true, true, false));
        assertTrue(TermuxActivity.shouldShowAccessoryStack(false, false, true));

        assertEquals(147, TermuxActivity.computeAccessoryStackHeight(140, 7, 0));
        assertEquals(420, TermuxActivity.computeAccessoryStackHeight(0, 0, 420));
        assertEquals(560, TermuxActivity.computeAccessoryStackHeight(140, 0, 420));
        assertEquals(0, TermuxActivity.computeAccessoryStackHeight(-1, -2, -3));

        assertTrue(TermuxActivity.shouldRequestTerminalResize(true, false, false, true));
        assertFalse(TermuxActivity.shouldRequestTerminalResize(true, false, false, false));
        assertFalse(TermuxActivity.shouldRequestTerminalResize(false, true, true, true));
        // A floating keyboard changes the stack's height without changing the room left for the
        // content, so it must not reach the panes; the dock rows moving under it still do.
        assertFalse(TermuxActivity.shouldRequestTerminalResize(true, true, false, true, true, false));
        assertTrue(TermuxActivity.shouldRequestTerminalResize(true, true, false, true, true, true));
        assertTrue(TermuxActivity.shouldRequestTerminalResize(true, true, false, true, false, false));
        assertFalse(TermuxActivity.shouldRequestTerminalResize(false, true, true, true, true, true));
    }

    @Test
    public void onHomeTheKeyboardIsNeverOneSurfaceWithTheDock() {
        assertFalse(ChromePolicy.shouldUseUnifiedDefaultKeyboardGlassSurface(
            true, true, false, true, false));
        assertTrue(ChromePolicy.shouldUseUnifiedDefaultKeyboardGlassSurface(
            true, true, false, true, true));
    }

    @Test
    public void unifiedKeyboardGlassIsExclusiveToDefaultDock() {
        assertTrue(ChromePolicy.shouldUseUnifiedDefaultKeyboardGlassSurface(
            true, true, false, true));
        assertFalse(ChromePolicy.shouldUseUnifiedDefaultKeyboardGlassSurface(
            true, true, true, true));
        assertFalse(ChromePolicy.shouldUseUnifiedDefaultKeyboardGlassSurface(
            true, true, false, false));
        assertFalse(ChromePolicy.shouldUseUnifiedDefaultKeyboardGlassSurface(
            false, true, false, true));
        assertFalse(ChromePolicy.shouldUseUnifiedDefaultKeyboardGlassSurface(
            true, false, false, true));
    }

    @Test
    public void theSharedGlassIsLaidOutOverTheKeyboardOnceItReachesTheStacksBottom() {
        // Pong's Terminal at rest: a 1063 px stack, the host 199 px below its top (the lane
        // slack and the top inset), 864 px tall, over a 588 px keyboard. Its height is never the
        // stack's, but it covers the keyboard: the keyboard wears no coat of its own.
        assertTrue(ChromePolicy.unifiedHostLaidOut(1063, 864, 1063, 588));
        // Still laid out for the dock alone: it stops short of the stack's bottom.
        assertFalse(ChromePolicy.unifiedHostLaidOut(450, 251, 1063, 588));
        // No taller than the keyboard: the old dock-only state.
        assertFalse(ChromePolicy.unifiedHostLaidOut(1063, 588, 1063, 588));
        assertFalse(ChromePolicy.unifiedHostLaidOut(1063, 864, 0, 588));
    }

    @Test
    public void unifiedKeyboardGlassWaitsForACropOnlyWhenThereIsOneToWaitFor() {
        // With a frame to blur, both the expanded layout and its crop have to be there before the
        // keyboard-local coat comes off, or the keyboard flashes sharp wallpaper.
        assertTrue(ChromePolicy.unifiedKeyboardSurfaceIsTheMaterial(true, true, true));
        assertFalse(ChromePolicy.unifiedKeyboardSurfaceIsTheMaterial(true, true, false));
        // With no frame — blur at 0, or a live wallpaper Android holds no still for — the tint
        // alone is the whole material, so the layout is the only thing left to wait for. Waiting
        // for a crop that never arrives left the keyboard wearing this glass twice: once from the
        // expanded surface under it, once from its own coat on top.
        assertTrue(ChromePolicy.unifiedKeyboardSurfaceIsTheMaterial(true, false, false));
        // The geometry always has to be there: nothing paints the keyboard's share of the shared
        // surface until that surface has laid out over it.
        assertFalse(ChromePolicy.unifiedKeyboardSurfaceIsTheMaterial(false, false, false));
        assertFalse(ChromePolicy.unifiedKeyboardSurfaceIsTheMaterial(false, true, true));
    }

    @Test
    public void matchAllSurfacesOutranksAnEditedKeyboardBackground() {
        // An edited scheme or an opacity genuinely differing from the shared material owns the
        // keyboard surface on its own...
        assertTrue(ChromePolicy.hasInAppKeyboardBackgroundOverride(false, 0xFF203040, 46, 46));
        assertTrue(ChromePolicy.hasInAppKeyboardBackgroundOverride(false, null, 60, 46));
        // ...a detached row holding the shared material's own number repaints nothing — the
        // unified dock/keyboard/nav sheet must survive it whatever the compile-time default says
        // (comparing against a constant is how flipping the default once severed the sheet at the
        // keyboard's bottom edge on every upgraded install)...
        assertFalse(ChromePolicy.hasInAppKeyboardBackgroundOverride(false, null, 46, 46));
        assertFalse(ChromePolicy.hasInAppKeyboardBackgroundOverride(false, null, 100, 100));
        // ...and not while surfaces are normalized, which is what left the keyboard lighter than
        // every other surface until the keyboard section was reset by hand.
        assertFalse(ChromePolicy.hasInAppKeyboardBackgroundOverride(true, 0xFF203040, 60, 46));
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
        View accessoryContainer = mActivity.findViewById(R.id.accessory_stack_container);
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
        // stack scene's translation (StackScene.keyboardTranslationPx), not GONE.
        assertFalse(mController.isVisible());
        assertEquals(View.VISIBLE, keyboardContainer.getVisibility());
        // This fixture's stack holds the keyboard alone (no dock rows, no status bar). The
        // keyboard is always laid out, so the container stays laid out with it, as tall as the
        // keyboard-up stack, and the scene translates it down; DockRows.stackShown (what the
        // readers ask) still says the stack has nothing to show.
        assertEquals(View.VISIBLE, accessoryContainer.getVisibility());
        assertEquals(shownHeight, accessoryContainer.getLayoutParams().height);

        mController.toggle(TermuxInAppKeyboard.ToggleReason.KEYBOARD_ACTION);
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        assertEquals(View.VISIBLE, keyboardContainer.getVisibility());
        assertEquals(View.VISIBLE, accessoryContainer.getVisibility());
        assertEquals(desiredKeyboardHeightPx(),
            accessoryContainer.getLayoutParams().height);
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
        View accessoryContainer = mActivity.findViewById(R.id.accessory_stack_container);
        View firstAccessoryContent = mActivity.findViewById(R.id.accessory_surface_host);
        View keyboardContainer = mActivity.findViewById(R.id.inapp_keyboard_container);
        int desiredKeyboardHeight = desiredKeyboardHeightPx();

        assertTrue("accessory stack must use its own exact height, not the content-root height",
            accessoryContainer.getHeight() != root.getHeight());
        assertEquals("keyboard layout must converge to the independently measured height",
            desiredKeyboardHeight, keyboardContainer.getHeight());
        assertEquals(View.VISIBLE, firstAccessoryContent.getVisibility());
        int[] accessoryLocation = new int[2];
        int[] contentLocation = new int[2];
        accessoryContainer.getLocationInWindow(accessoryLocation);
        firstAccessoryContent.getLocationInWindow(contentLocation);
        assertEquals("the first dock content must start flush at the accessory stack top",
            accessoryLocation[1], contentLocation[1]);
    }

    @Test
    public void keyboardAndDockCombinedHeightDefinesTerminalBounds() {
        TermuxAppSharedPreferences preferences = prepareActivity(true);
        preferences.setShowTerminalToolbar(true);
        preferences.setAppLauncherExtraKeysRowEnabled(true);
        preferences.setAppLauncherAppsRowEnabled(true);
        preferences.setAppLauncherAzRowEnabled(false);
        TerminalView terminalView = mActivity.findViewById(R.id.terminal_view);
        // The terminal's room is its page's own rest, written into the wall.
        preferences.setAppLauncherWidgetPaneEnabled(true);
        preferences.setLauncherStartIn(com.termux.app.wall.WallRow.START_IN_TERMINAL);
        buildWall().landOnColdStart(preferences.getLauncherStartIn());

        ReflectionHelpers.callInstanceMethod(mActivity, "initializeInAppKeyboard",
            ReflectionHelpers.ClassParameter.from(Bundle.class, null));
        mController = ReflectionHelpers.getField(mActivity, "mInAppKeyboard");
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        layoutActivityRoot();

        View rootRelativeLayout = mActivity.findViewById(R.id.activity_termux_root_relative_layout);
        View accessoryContainer = mActivity.findViewById(R.id.accessory_stack_container);
        View keyboardContainer = mActivity.findViewById(R.id.inapp_keyboard_container);
        View toolbarPager = mActivity.findViewById(R.id.terminal_toolbar_view_pager);
        View appsBar = mActivity.findViewById(R.id.apps_bar_viewpager);
        // Updated with a reason: the apps row's host is its icons and the strip its ticks stand
        // in, with the letters off the dock as much as on it, so the dock counts both.
        View appsTicks = mActivity.findViewById(R.id.apps_bar_indicator_band);
        int dockContentHeight = toolbarPager.getLayoutParams().height
            + appsBar.getLayoutParams().height + appsTicks.getLayoutParams().height;
        int keyboardHeight = desiredKeyboardHeightPx();
        int[] location = new int[2];
        rootRelativeLayout.getLocationInWindow(location);
        int accessoryBottom = location[1] + rootRelativeLayout.getHeight();
        terminalView.getLocationInWindow(location);
        int baseTerminalHeight = accessoryBottom - dockContentHeight - keyboardHeight - location[1];
        int expectedFlushPadding = 0;
        for (int textSize = 12; textSize <= 48 && expectedFlushPadding == 0; textSize++) {
            terminalView.setTextSize(textSize);
            expectedFlushPadding = Math.max(0,
                baseTerminalHeight - terminalView.mRenderer.getFontLineSpacingAndAscent())
                % terminalView.mRenderer.getFontLineSpacing();
        }
        assertTrue("test geometry must require non-zero flush padding", expectedFlushPadding > 0);
        int actualFlushPadding = ReflectionHelpers.callInstanceMethod(mActivity,
            "resolveTerminalFlushDockPaddingPx",
            ReflectionHelpers.ClassParameter.from(int.class, dockContentHeight + keyboardHeight),
            ReflectionHelpers.ClassParameter.from(int.class, 0));

        assertEquals(expectedFlushPadding, actualFlushPadding);
        ReflectionHelpers.callInstanceMethod(mActivity, "setTerminalToolbarHeight",
            ReflectionHelpers.ClassParameter.from(boolean.class, true));
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        layoutActivityRoot();

        // Flush absorption is suspended while the embedded keyboard is shown — its user-scaled
        // surface defines the boundary, so no remainder is folded into the accessory stack.
        int appliedFlushPadding = ReflectionHelpers.getField(
            mActivity, "mAppliedTerminalFlushPaddingPx");
        assertEquals(0, appliedFlushPadding);
        int combinedHeight = TermuxActivity.computeAccessoryStackHeight(
            dockContentHeight, 0, keyboardHeight);
        // The open reveal is gated on the first pre-draw pass. Robolectric never draws, and the
        // blur backdrop cannot become ready headless, so drive the gate until its frame fail-safe
        // reveals the keyboard.
        for (int i = 0; i < 4 && keyboardContainer.getVisibility() != View.VISIBLE; i++) {
            rootRelativeLayout.getViewTreeObserver().dispatchOnPreDraw();
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        }
        assertEquals(View.VISIBLE, keyboardContainer.getVisibility());
        assertEquals(View.VISIBLE, toolbarPager.getVisibility());
        assertEquals(View.VISIBLE, appsBar.getVisibility());
        assertTrue(dockContentHeight > 0);
        assertEquals(combinedHeight, accessoryContainer.getLayoutParams().height);
        // The page's room is the rest's, the stack's height: it ends at the stack's top, and
        // starts where the wall puts its frame.
        assertEquals(accessoryContainer.getTop(),
            terminalTopInRoot(terminalView) + terminalView.getHeight());
        assertEquals(rootRelativeLayout.getHeight() - combinedHeight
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

        View accessoryContainer = mActivity.findViewById(R.id.accessory_stack_container);
        View keyboardColumn = mActivity.findViewById(R.id.accessory_keyboard_column);
        View keyboardContainer = mActivity.findViewById(R.id.inapp_keyboard_container);
        View toolbarPager = mActivity.findViewById(R.id.terminal_toolbar_view_pager);
        // Floating to docked dresses the host in the docked card's gaps and rim; docked to split
        // keeps the dock-side dressing. Either way the pass the switch runs, before any render,
        // has to reserve the keyboard as it is about to lay out.
        for (PlaceLayout.KeyboardForm form : new PlaceLayout.KeyboardForm[] {
            PlaceLayout.KeyboardForm.FLOATING, PlaceLayout.KeyboardForm.DOCKED,
            PlaceLayout.KeyboardForm.SPLIT}) {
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
            int rowsPx = appliedDockContentHeightPx();
            assertEquals(form + ": the stack is the rows plus the keyboard column",
                rowsPx + keyboardColumn.getHeight(), accessoryContainer.getHeight());
            assertEquals(form + ": the extra keys row keeps its height",
                toolbarPager.getLayoutParams().height, toolbarPager.getHeight());
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void aKeyboardLaidOutAtAHeightTheStackDidNotReserveBooksOneCorrection() {
        TermuxAppSharedPreferences preferences = prepareActivity(true);
        preferences.setShowTerminalToolbar(true);
        preferences.setAppLauncherExtraKeysRowEnabled(true);
        preferences.setAppLauncherAppsRowEnabled(true);
        preferences.setAppLauncherAzRowEnabled(false);
        hostKeyboard(null);
        ReflectionHelpers.callInstanceMethod(mActivity, "addAccessoryLayoutChangeListeners");
        settleLayout();
        View accessoryContainer = mActivity.findViewById(R.id.accessory_stack_container);
        View keyboardContainer = mActivity.findViewById(R.id.inapp_keyboard_container);
        int keyboardPx = keyboardContainer.getHeight();
        assertTrue(keyboardPx > 0);

        // A memo measured against an older host: the stack reserves less than the keyboard takes,
        // and the keyboard lays out at the very height it had before.
        KeyboardGeometryChoreographer choreographer = choreographer();
        ReflectionHelpers.setField(choreographer, "mDesiredHeightPx", keyboardPx - 43);
        ReflectionHelpers.setField(choreographer, "mHeightDirty", false);
        ReflectionHelpers.callInstanceMethod(mActivity, "setTerminalToolbarHeight",
            ReflectionHelpers.ClassParameter.from(boolean.class, true));
        assertEquals(keyboardPx - 43, choreographer.reservedHeightPx());
        layoutActivityRoot();
        assertEquals(keyboardPx, keyboardContainer.getHeight());

        settleLayout();
        assertEquals(keyboardPx, choreographer.reservedHeightPx());
        int rowsPx = appliedDockContentHeightPx();
        assertEquals(rowsPx + keyboardPx, accessoryContainer.getHeight());
    }

    /** The dock's rows and the bottom status band, as the last geometry pass's stack holds them. */
    private int appliedDockContentHeightPx() {
        com.termux.app.place.StackLayout.Result stack =
            ReflectionHelpers.getField(mActivity, "mAppliedStack");
        return stack.dockContentHeightPx;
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

    // The wall always carries its Display place, whose surface loads the X server's native
    // library as it inflates; instrumenting that package lets Robolectric stub the load.
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void coldStartOnTheWidgetsPlaceLandsWithTheKeyboardDown() {
        TermuxAppSharedPreferences preferences = prepareActivity(true);
        preferences.setAppLauncherWidgetPaneEnabled(true);
        preferences.setLauncherStartIn(com.termux.app.wall.WallRow.START_IN_HOME);

        PaneWallController wall = buildWall();
        wall.landOnColdStart(preferences.getLauncherStartIn());
        assertEquals(PageKind.HOME, wall.currentPage());

        // The keyboard is built after the wall, remembering itself up (no saved state).
        hostKeyboard(null);
        assertTrue(mController.isEnabled());
        assertFalse(mController.isVisible());

        // And the wall put it down, not the user: the terminal gets it back like it does after
        // any Widgets -> Terminal move.
        wall.goTo(PageKind.TERMINAL, false);
        assertTrue(mController.isVisible());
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
        preferences.setLauncherStartIn(com.termux.app.wall.WallRow.START_IN_HOME);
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

    private void frontCommitted(@androidx.annotation.NonNull com.termux.app.tiling.Place place) {
        ReflectionHelpers.callInstanceMethod(mActivity, "onFrontCommitted",
            ReflectionHelpers.ClassParameter.from(com.termux.app.tiling.Place.class, place));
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
            mActivity.arrangement().layout().keyboardForm);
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

        ReflectionHelpers.callInstanceMethod(mActivity, "onFrontCommitted",
            ReflectionHelpers.ClassParameter.from(com.termux.app.tiling.Place.class,
                com.termux.app.tiling.Place.workspace(1)));
        assertTrue("the Workspace brings it back", mController.isVisible());
        assertEquals(KeyboardOwner.Memory.UP, ownerStore().read());
    }

    /** v1's counterpart: the Terminal page brings it back, and no Home park is left behind. */
    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void v1ColdStartOnHomeLeavesNoHomeParkAndTheTerminalBringsItBack() {
        TermuxAppSharedPreferences preferences = prepareActivity(true);
        preferences.setAppLauncherWidgetPaneEnabled(true);
        preferences.setLauncherStartIn(com.termux.app.wall.WallRow.START_IN_HOME);
        ownerStore().write(KeyboardOwner.Memory.UP);

        PaneWallController wall = buildWall();
        wall.landOnColdStart(preferences.getLauncherStartIn());
        hostKeyboard(null);
        assertFalse(mController.isVisible());
        assertEquals(KeyboardOwner.Away.NONE, mController.owner().away());

        wall.goTo(PageKind.TERMINAL, false);
        assertTrue(mController.isVisible());
        assertEquals(KeyboardOwner.Raiser.USER, mController.owner().owner());
        assertEquals(KeyboardOwner.Memory.UP, ownerStore().read());
    }

    @Config(instrumentedPackages = {"com.termux.x11"})
    @Test
    public void coldStartOnTheTerminalKeepsTheRestoredKeyboardState() {
        TermuxAppSharedPreferences preferences = prepareActivity(true);
        preferences.setAppLauncherWidgetPaneEnabled(true);
        preferences.setLauncherStartIn(com.termux.app.wall.WallRow.START_IN_TERMINAL);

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
        preferences.setAppLauncherWidgetPaneEnabled(true);
        preferences.setLauncherStartIn(com.termux.app.wall.WallRow.START_IN_TERMINAL);
        buildWall().landOnColdStart(preferences.getLauncherStartIn());
        hostKeyboard(null);
        float initialMarginScale = mActivity.getPreferences().getInAppKeyboardKeyMarginScale();
        float initialRadiusDp = mActivity.getPreferences().getInAppKeyboardKeyCornerRadiusDp();
        layoutActivityRoot();
        ViewGroup root = mActivity.findViewById(R.id.activity_termux_root_relative_layout);
        View accessory = mActivity.findViewById(R.id.accessory_stack_container);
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
        View toolbarPager = mActivity.findViewById(R.id.terminal_toolbar_view_pager);
        ReflectionHelpers.setField(mActivity, "mTerminalToolbarDefaultHeight",
            (float) toolbarPager.getLayoutParams().height);

        layoutActivityRoot();
        return preferences;
    }

    /** The keyboard's measurement memo, which phase 4c moved onto the choreographer. */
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
        store.setKeyboardForm(orientation, form);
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
