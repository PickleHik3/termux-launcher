package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.launcher.drawer.AppDrawerTransitionGeometry.Frame;
import com.termux.app.launcher.home.HomeSettings;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;


/**
 * The drawer is the sheet in every view type: the stored type and the search bar's place decide
 * its layout, an open with nothing changed does nothing, and a change in Settings reaches a drawer
 * that is already built.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AppDrawerViewTypeAndSearchPlaceTest {

    private TermuxActivity activity;
    private TermuxAppSharedPreferences preferences;
    private AppDrawerController controller;
    private AppDrawerContentView content;
    private AppDrawerPlaneView plane;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(TermuxActivity.class).get();
        activity.setContentView(R.layout.activity_termux);
        SharedPreferences raw = activity.getSharedPreferences("drawer-types", Context.MODE_PRIVATE);
        raw.edit().clear().commit();
        preferences = new TermuxAppSharedPreferences(activity, raw, null);
        ReflectionHelpers.setField(activity, "mPreferences", preferences);
        controller = activity.getAppDrawerController();
        content = new AppDrawerContentView(activity);
        plane = new AppDrawerPlaneView(activity);
        ReflectionHelpers.setField(controller, "mContent", content);
        ReflectionHelpers.setField(controller, "mOpenRect", new Frame(0f, 0f, 720f, 1280f));
    }

    /** What an open does to the content, in the order {@code prepareOverlay} does it. */
    private void open() {
        ReflectionHelpers.callInstanceMethod(controller, "applyDrawerSettings");
        ReflectionHelpers.callInstanceMethod(controller, "prepareContent",
            ReflectionHelpers.ClassParameter.from(AppDrawerPlaneView.class, plane));
    }

    private void setConfig(String type) {
        preferences.setAppLauncherDrawerViewType(type);
        ReflectionHelpers.setField(controller, "mLayoutConfig",
            AppDrawerLayoutConfig.from(preferences));
    }

    @Test public void eachStoredTypeIsWhatTheDrawerOpensAs() {
        String[] stored = {"default", "vertical", "horizontal", "categories"};
        AppDrawerViewType[] types = {AppDrawerViewType.DEFAULT, AppDrawerViewType.VERTICAL,
            AppDrawerViewType.HORIZONTAL, AppDrawerViewType.CATEGORIES};
        open();
        for (int i = 0; i < stored.length; i++) {
            // The settings-changed path: what the stored type is read through.
            preferences.setAppLauncherDrawerViewType(stored[i]);
            controller.onPreferencesReloaded();
            open();
            assertEquals(stored[i], types[i], content.getViewType());
        }
    }

    @Test public void theSearchBarStandsAtTheBottomUntilTheUserMovesItToTheTop() {
        // Nothing stored: what the sheet showed since 2.0.0-pre.8 stays.
        assertTrue(DrawerSettings.searchBottom(activity));
        open();
        assertTrue(content.isSearchAtBottom());
        assertTrue(content.isSwitchAtBottom());

        HomeSettings.putBoolean(activity, DrawerSettings.KEY_SEARCH_BOTTOM, false);
        assertFalse(DrawerSettings.searchBottom(activity));
        open();
        assertFalse(content.isSearchAtBottom());
        assertFalse("the switch moves with the bar", content.isSwitchAtBottom());

        HomeSettings.putBoolean(activity, DrawerSettings.KEY_SEARCH_BOTTOM, true);
        open();
        assertTrue(content.isSearchAtBottom());
        assertTrue(content.isSwitchAtBottom());
    }

    @Test public void everyTypeFollowsTheSearchPlace() {
        HomeSettings.putBoolean(activity, DrawerSettings.KEY_SEARCH_BOTTOM, false);
        for (String type : new String[]{"default", "vertical", "horizontal", "categories"}) {
            setConfig(type);
            open();
            assertFalse(type, content.isSearchAtBottom());
            assertFalse(type, content.isSwitchAtBottom());
        }
    }

    @Test public void aChangeReachesADrawerThatIsAlreadyBuilt() {
        open();
        assertEquals(AppDrawerViewType.DEFAULT, content.getViewType());
        assertTrue(content.isSearchAtBottom());

        preferences.setAppLauncherDrawerViewType("horizontal");
        controller.onPreferencesReloaded();
        assertEquals(AppDrawerViewType.HORIZONTAL, content.getViewType());
        assertTrue(content.isSearchAtBottom());

        HomeSettings.putBoolean(activity, DrawerSettings.KEY_SEARCH_BOTTOM, false);
        controller.onPreferencesReloaded();
        assertEquals(AppDrawerViewType.HORIZONTAL, content.getViewType());
        assertFalse(content.isSearchAtBottom());
        assertFalse(content.isSwitchAtBottom());
    }

    @Test public void aReloadWithNothingChangedLaysNothingOutAgain() {
        open();
        Object shown = ReflectionHelpers.getField(controller, "mLayoutConfig");
        // A marker the drawer would overwrite if it laid out again.
        content.setSearchAtBottom(false);
        controller.onPreferencesReloaded();
        assertSame(shown, ReflectionHelpers.getField(controller, "mLayoutConfig"));
        assertFalse("untouched: a reload with no change re-applies nothing",
            content.isSearchAtBottom());
    }
}
