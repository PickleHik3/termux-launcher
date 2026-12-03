package com.termux.app;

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
        View toolbarPager = mActivity.findViewById(R.id.terminal_toolbar_view_pager);
        ReflectionHelpers.setField(mActivity, "mTerminalToolbarDefaultHeight",
            (float) toolbarPager.getLayoutParams().height);
        ViewGroup root = mActivity.findViewById(R.id.activity_termux_root_view);
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1080, 1920);

        ReflectionHelpers.callInstanceMethod(mActivity, "initializeInAppKeyboard",
            ReflectionHelpers.ClassParameter.from(Bundle.class, null));
        mKeyboard = ReflectionHelpers.getField(mActivity, "mInAppKeyboard");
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
        mPages.fieldFocusChanged(null, focused);
        shadowOf(Looper.getMainLooper()).idle();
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

    /** Focus moving straight from one page field to another is no end: the keyboard stays. */
    @Test
    public void focusMovingBetweenPageFieldsKeepsTheFieldsKeyboard() {
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        composerFocus(true);
        mPages.fieldFocusChanged(null, false);
        mPages.fieldFocusChanged(null, true);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(mKeyboard.isVisible());
        assertEquals(KeyboardOwner.Raiser.FIELD, mKeyboard.owner().owner());
    }
}
