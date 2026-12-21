package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;

import androidx.fragment.app.Fragment;
import androidx.preference.ListPreference;

import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.x11.X11AppSettingsStore;
import com.termux.shared.termux.TermuxConstants;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.shadows.ShadowLooper;

/**
 * One app's page: each row writes the per-app store and Follow display setting clears it; opened
 * without an app it shows nothing and leaves.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class X11AppPreferencesFragmentTest {
    private static final String ID = "firefox";

    private Context context;
    private X11AppSettingsStore store;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences(TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE).edit().clear().commit();
        store = new X11AppSettingsStore(context);
    }

    private X11AppPreferencesFragment launch(Bundle args) {
        Application app = RuntimeEnvironment.getApplication();
        ActivityController<SettingsActivity> controller = Robolectric.buildActivity(SettingsActivity.class,
            SettingsActivity.createFragmentIntent(app, X11AppsPreferencesFragment.class,
                R.string.settings_x11_apps_title)).create().start().resume();
        SettingsActivity activity = controller.get();
        activity.getSupportFragmentManager().executePendingTransactions();
        activity.openScreen(X11AppPreferencesFragment.class, R.string.settings_x11_apps_title, args);
        activity.getSupportFragmentManager().executePendingTransactions();
        ShadowLooper.idleMainLooper();
        Fragment fragment = activity.getSupportFragmentManager().findFragmentById(R.id.settings);
        assertNotNull(fragment);
        return fragment instanceof X11AppPreferencesFragment ? (X11AppPreferencesFragment) fragment : null;
    }

    private static Bundle forApp() {
        Bundle args = new Bundle();
        args.putString(X11AppPreferencesFragment.ARG_ID, ID);
        args.putString(X11AppPreferencesFragment.ARG_NAME, "Firefox");
        return args;
    }

    private static void pick(X11AppPreferencesFragment page, String key, String value) {
        ListPreference row = page.findPreference(key);
        assertNotNull(key, row);
        assertTrue(row.getOnPreferenceChangeListener().onPreferenceChange(row, value));
    }

    @Test
    public void everyRowStartsOnFollow() {
        X11AppPreferencesFragment page = launch(forApp());
        assertNotNull(page);
        for (String key : new String[] {X11AppPreferencesFragment.KEY_GRAPHICS,
            X11AppPreferencesFragment.KEY_TOUCH, X11AppPreferencesFragment.KEY_SCALE,
            X11AppPreferencesFragment.KEY_DRAWER}) {
            ListPreference row = page.findPreference(key);
            assertEquals(key, X11AppPreferencesFragment.FOLLOW, row.getValue());
            assertFalse(row.isPersistent());
        }
    }

    @Test
    public void graphicsWritesTheSoftwareSwitch() {
        X11AppPreferencesFragment page = launch(forApp());
        pick(page, X11AppPreferencesFragment.KEY_GRAPHICS, X11AppPreferencesFragment.SOFTWARE);
        assertTrue(store.drawsInSoftware(ID));
        pick(page, X11AppPreferencesFragment.KEY_GRAPHICS, X11AppPreferencesFragment.FOLLOW);
        assertFalse(store.drawsInSoftware(ID));
    }

    @Test
    public void graphicsOffersProfilesAndTheyReplaceSoftware() {
        X11AppPreferencesFragment page = launch(forApp());
        ListPreference row = page.findPreference(X11AppPreferencesFragment.KEY_GRAPHICS);
        assertTrue(java.util.Arrays.asList(row.getEntryValues()).contains("virgl"));
        pick(page, X11AppPreferencesFragment.KEY_GRAPHICS, X11AppPreferencesFragment.SOFTWARE);
        pick(page, X11AppPreferencesFragment.KEY_GRAPHICS, "virgl");
        assertEquals("virgl", store.gpuProfile(ID));
        assertFalse(store.drawsInSoftware(ID));
        assertEquals("virgl", row.getValue());
        pick(page, X11AppPreferencesFragment.KEY_GRAPHICS, X11AppPreferencesFragment.FOLLOW);
        assertNull(store.gpuProfile(ID));
    }

    @Test
    public void theOpacityRowSetsAndClearsTheAppsOpacity() {
        X11AppPreferencesFragment on = launch(forApp());
        assertNotNull(on.findPreference(X11AppPreferencesFragment.KEY_SCALE));
        pick(on, X11AppPreferencesFragment.KEY_OPACITY, "60");
        assertEquals(Integer.valueOf(60), store.opacity(ID));
        pick(on, X11AppPreferencesFragment.KEY_OPACITY, X11AppPreferencesFragment.FOLLOW);
        assertNull(store.opacity(ID));
    }

    @Test
    public void aPrefixDesktopPageHasGraphicsButNoScale() {
        Bundle args = forApp();
        args.putBoolean(X11AppPreferencesFragment.ARG_DESKTOP, true);
        X11AppPreferencesFragment page = launch(args);
        ListPreference row = page.findPreference(X11AppPreferencesFragment.KEY_GRAPHICS);
        assertNotNull(row);
        assertEquals(X11AppPreferencesFragment.FOLLOW, row.getValue());
        assertNull(page.findPreference(X11AppPreferencesFragment.KEY_SCALE));
        assertNotNull(page.findPreference(X11AppPreferencesFragment.KEY_TOUCH));
        assertNotNull(page.findPreference(X11AppPreferencesFragment.KEY_DRAWER));
    }

    @Test
    public void runThroughX11SitsUnderOpensIn() {
        store.setDisplay(ID, com.termux.app.wayland.LinuxDisplayBackend.Choice.WAYLAND);
        X11AppPreferencesFragment page = launch(forApp());
        ListPreference row = page.findPreference(X11AppPreferencesFragment.KEY_VIA_X11);
        assertNotNull(row);
        assertTrue(row.isVisible());
        assertEquals(X11AppPreferencesFragment.VIA_AUTOMATIC, row.getValue());
        assertEquals(page.getPreferenceScreen().findPreference(X11AppPreferencesFragment.KEY_DISPLAY).getOrder() + 1,
            row.getOrder());
        pick(page, X11AppPreferencesFragment.KEY_VIA_X11, "on");
        assertEquals(com.termux.app.wayland.LinuxAppX11Route.Stored.ON, store.viaX11(ID));
        pick(page, X11AppPreferencesFragment.KEY_VIA_X11, "off");
        assertEquals(com.termux.app.wayland.LinuxAppX11Route.Stored.OFF, store.viaX11(ID));
        pick(page, X11AppPreferencesFragment.KEY_VIA_X11, X11AppPreferencesFragment.VIA_AUTOMATIC);
        assertEquals(com.termux.app.wayland.LinuxAppX11Route.Stored.AUTOMATIC, store.viaX11(ID));
    }

    /**
     * Opens in Single screen: Run through X11 has no effect there, but the row stays, names its
     * value and when it applies, and can still be set back.
     */
    @Test
    public void runThroughX11StaysWhileTheAppOpensOnTheSingleScreen() {
        store.setDisplay(ID, com.termux.app.wayland.LinuxDisplayBackend.Choice.WAYLAND);
        X11AppPreferencesFragment page = launch(forApp());
        ListPreference row = page.findPreference(X11AppPreferencesFragment.KEY_VIA_X11);
        pick(page, X11AppPreferencesFragment.KEY_VIA_X11, "on");
        pick(page, X11AppPreferencesFragment.KEY_DISPLAY, com.termux.app.x11.LinuxAppDisplayRow.VALUE_X11);
        ShadowLooper.idleMainLooper();
        assertTrue(row.isVisible());
        assertEquals("on", row.getValue());
        assertEquals(context.getString(R.string.settings_x11_app_via_x11_summary_single_screen,
            context.getString(R.string.settings_x11_app_via_x11_on)), String.valueOf(row.getSummary()));
        pick(page, X11AppPreferencesFragment.KEY_VIA_X11, X11AppPreferencesFragment.VIA_AUTOMATIC);
        ShadowLooper.idleMainLooper();
        assertEquals(com.termux.app.wayland.LinuxAppX11Route.Stored.AUTOMATIC, store.viaX11(ID));
        assertEquals(X11AppPreferencesFragment.VIA_AUTOMATIC, row.getValue());
    }

    @Test
    public void aDesktopPageHasNoRunThroughX11() {
        Bundle args = forApp();
        args.putBoolean(X11AppPreferencesFragment.ARG_DESKTOP, true);
        assertNull(launch(args).findPreference(X11AppPreferencesFragment.KEY_VIA_X11));
    }

    @Test
    public void aContainerDesktopPageHasNoGraphics() {
        Bundle args = new Bundle();
        args.putString(X11AppPreferencesFragment.ARG_ID,
            com.termux.app.x11.X11Apps.qualifySession("debian", "xfce.desktop"));
        args.putBoolean(X11AppPreferencesFragment.ARG_DESKTOP, true);
        X11AppPreferencesFragment page = launch(args);
        assertNull(page.findPreference(X11AppPreferencesFragment.KEY_GRAPHICS));
        assertNotNull(page.findPreference(X11AppPreferencesFragment.KEY_TOUCH));
    }

    /** #409: a Wayland desktop's page has neither Graphics nor Scale; Touch mode stays. */
    @Test
    public void aWaylandDesktopPageHasNoGraphicsAndNoScale() {
        Bundle args = new Bundle();
        args.putString(X11AppPreferencesFragment.ARG_ID,
            com.termux.app.x11.X11Apps.qualifySession("", "sway"));
        args.putBoolean(X11AppPreferencesFragment.ARG_DESKTOP, true);
        args.putBoolean(X11AppPreferencesFragment.ARG_WAYLAND_DESKTOP, true);
        X11AppPreferencesFragment page = launch(args);
        assertNull(page.findPreference(X11AppPreferencesFragment.KEY_GRAPHICS));
        assertNull(page.findPreference(X11AppPreferencesFragment.KEY_SCALE));
        assertNotNull(page.findPreference(X11AppPreferencesFragment.KEY_TOUCH));
        assertFalse(X11AppPreferencesFragment.showsGraphicsRow(true, true, ""));
        assertTrue(X11AppPreferencesFragment.showsGraphicsRow(true, false, ""));
        assertFalse(X11AppPreferencesFragment.showsGraphicsRow(true, false, "debian"));
        assertTrue(X11AppPreferencesFragment.showsGraphicsRow(false, false, "debian"));
    }

    @Test
    public void touchModeWritesAndFollowClears() {
        X11AppPreferencesFragment page = launch(forApp());
        pick(page, X11AppPreferencesFragment.KEY_TOUCH, "3");
        assertEquals("3", store.touchMode(ID));
        pick(page, X11AppPreferencesFragment.KEY_TOUCH, X11AppPreferencesFragment.FOLLOW);
        assertNull(store.touchMode(ID));
    }

    /** The Scale row offers the scale rail's stops, so the row and the rail always agree. */
    @Test
    public void theScaleRowOffersTheRailsStops() {
        java.util.List<String> values = new java.util.ArrayList<>(java.util.Arrays.asList(
            context.getResources().getStringArray(R.array.settings_x11_app_scale_values)));
        assertEquals(X11AppPreferencesFragment.FOLLOW, values.remove(0));
        assertEquals(com.termux.app.x11.X11AppSettings.SCALES, values);
        assertEquals(values.size() + 1,
            context.getResources().getStringArray(R.array.settings_x11_app_scale_entries).length);
    }

    @Test
    public void scaleWritesAndFollowClears() {
        X11AppPreferencesFragment page = launch(forApp());
        pick(page, X11AppPreferencesFragment.KEY_SCALE, "1.5");
        assertEquals("1.5", store.scale(ID));
        ListPreference row = page.findPreference(X11AppPreferencesFragment.KEY_SCALE);
        assertEquals("1.5", row.getValue());
        assertTrue(row.getSummary().toString().contains("Takes effect when the app next opens, or under Wayland Display when you return to its window."));
        pick(page, X11AppPreferencesFragment.KEY_SCALE, X11AppPreferencesFragment.FOLLOW);
        assertNull(store.scale(ID));
    }

    @Test
    public void drawerHidesAndFollowShows() {
        X11AppPreferencesFragment page = launch(forApp());
        pick(page, X11AppPreferencesFragment.KEY_DRAWER, X11AppPreferencesFragment.HIDE);
        assertTrue(store.hiddenInDrawer(ID));
        pick(page, X11AppPreferencesFragment.KEY_DRAWER, X11AppPreferencesFragment.FOLLOW);
        assertFalse(store.hiddenInDrawer(ID));
    }

    @Test
    public void withoutAnIdThePageShowsNothing() {
        X11AppPreferencesFragment page = launch(null);
        // The page leaves on its own; whichever fragment is on show, nothing was built or written.
        if (page != null) assertEquals(0, page.getPreferenceScreen().getPreferenceCount());
        assertTrue(store.appsWithOverrides().isEmpty());
    }

    @Test
    public void theListNamesWhatDiffersForAnApp() {
        assertNull(X11AppsPreferencesFragment.tag(context, store, ID));
        // An app sent to Single screen and nothing else said nothing on the list: its row read
        // like an untouched one, so a stray pick stayed hidden.
        store.setDisplay(ID, com.termux.app.wayland.LinuxDisplayBackend.Choice.X11);
        assertEquals("Opens in Single screen", tag());
        store.setScale(ID, "2");
        store.setTouchMode(ID, "2");
        assertEquals("in the page's order", "Opens in Single screen · Touch mode · Scale", tag());
        // Run through X11 is kept but hidden on the page while the app opens in Single screen.
        store.setViaX11(ID, com.termux.app.wayland.LinuxAppX11Route.Stored.ON);
        assertEquals("Opens in Single screen · Touch mode · Scale", tag());
    }

    @Test
    public void theListNamesEverySettingThePageHas() {
        store.setDisplay(ID, com.termux.app.wayland.LinuxDisplayBackend.Choice.WAYLAND);
        store.setViaX11(ID, com.termux.app.wayland.LinuxAppX11Route.Stored.ON);
        store.setDrawsInSoftware(ID, true);
        store.setTouchMode(ID, "2");
        store.setScale(ID, "2");
        store.setOpacity(ID, 60);
        store.setPasteShortcut(ID, com.termux.app.x11.X11AppSettings.PASTE_CTRL_SHIFT_V);
        store.setHiddenInDrawer(ID, true);
        try {
            assertEquals("Opens in Windows · Run through X11 · Graphics · Touch mode · Scale · "
                + "Opacity · Paste shortcut · Hidden from app drawer", tag());
        } finally {
            store.setHiddenInDrawer(ID, false);
            store.setDrawsInSoftware(ID, false);
        }
    }

    private String tag() {
        CharSequence tag = X11AppsPreferencesFragment.tag(context, store, ID);
        return tag == null ? null : tag.toString();
    }
}
