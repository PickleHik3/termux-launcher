package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.view.View;
import android.widget.TextView;

import androidx.fragment.app.Fragment;
import androidx.preference.Preference;

import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.SettingsSearchPreference;
import com.termux.app.x11.LinuxAppCatalog;
import com.termux.app.x11.LinuxAppsForTest;
import com.termux.app.x11.X11AppSettingsStore;
import com.termux.shared.termux.TermuxConstants;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.shadows.ShadowLooper;

import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

/** The Linux apps list: search narrows it by name, and a selection hides or shows apps in the drawer. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class X11AppsPreferencesFragmentTest {
    private Context context;
    private X11AppSettingsStore store;
    private Supplier<List<LinuxAppCatalog.LinuxApp>> realCatalog;
    private org.robolectric.android.controller.ActivityController<SettingsActivity> controller;
    private SettingsActivity activity;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences(TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
            Context.MODE_PRIVATE).edit().clear().commit();
        store = new X11AppSettingsStore(context);
        realCatalog = X11AppsPreferencesFragment.sCatalog;
        X11AppsPreferencesFragment.sCatalog = () -> Arrays.asList(
            LinuxAppsForTest.app("org.gnome.Calculator", "Calculator"),
            LinuxAppsForTest.app("firefox", "Firefox"),
            LinuxAppsForTest.app("libreoffice-calc", "LibreOffice Calc"),
            LinuxAppsForTest.app("libreoffice-writer", "LibreOffice Writer"));
    }

    @After
    public void tearDown() {
        X11AppsPreferencesFragment.sCatalog = realCatalog;
    }

    private X11AppsPreferencesFragment launch() throws InterruptedException {
        Application app = RuntimeEnvironment.getApplication();
        controller = Robolectric.buildActivity(SettingsActivity.class,
            SettingsActivity.createFragmentIntent(app, X11AppsPreferencesFragment.class,
                R.string.settings_x11_apps_title)).create().start().resume();
        return shown();
    }

    /** The page as it stands in the activity, once its list is read. */
    private X11AppsPreferencesFragment shown() throws InterruptedException {
        activity = controller.get();
        activity.getSupportFragmentManager().executePendingTransactions();
        Fragment fragment = activity.getSupportFragmentManager().findFragmentById(R.id.settings);
        assertTrue(fragment instanceof X11AppsPreferencesFragment);
        X11AppsPreferencesFragment page = (X11AppsPreferencesFragment) fragment;
        for (int i = 0; i < 200 && !page.isBound(); i++) {
            Thread.sleep(10);
            ShadowLooper.idleMainLooper();
        }
        assertTrue("the list was read", page.isBound());
        return page;
    }

    private static Preference row(X11AppsPreferencesFragment page, String id) {
        Preference row = page.findPreference(X11AppsPreferencesFragment.KEY_PREFIX + id);
        assertNotNull(id, row);
        return row;
    }

    private static void search(X11AppsPreferencesFragment page, String query) {
        SettingsSearchPreference field = page.findPreference(X11AppsPreferencesFragment.KEY_SEARCH);
        assertNotNull(field);
        field.setQuery(query);
    }

    private View bar(X11AppsPreferencesFragment page) {
        View bar = page.requireView().findViewById(R.id.linux_apps_selection_bar);
        assertNotNull(bar);
        return bar;
    }

    @Test
    public void searchShowsTheAppsWhoseNameHasEveryWord() throws InterruptedException {
        X11AppsPreferencesFragment page = launch();
        Preference noMatch = page.findPreference(X11AppsPreferencesFragment.KEY_NO_MATCH);
        assertNotNull(noMatch);
        assertFalse(noMatch.isVisible());

        search(page, "office CA");
        assertTrue(row(page, "libreoffice-calc").isVisible());
        assertFalse(row(page, "libreoffice-writer").isVisible());
        assertFalse(row(page, "org.gnome.Calculator").isVisible());
        assertFalse(row(page, "firefox").isVisible());
        assertFalse(noMatch.isVisible());

        search(page, "gimp");
        assertFalse(row(page, "libreoffice-calc").isVisible());
        assertTrue(noMatch.isVisible());

        search(page, "");
        for (String id : new String[] {"org.gnome.Calculator", "firefox", "libreoffice-calc", "libreoffice-writer"})
            assertTrue(id, row(page, id).isVisible());
        assertFalse(noMatch.isVisible());
    }

    @Test
    public void aSelectionHidesAppsFromTheDrawerAndShowsThemAgain() throws InterruptedException {
        X11AppsPreferencesFragment page = launch();
        assertEquals(View.GONE, bar(page).getVisibility());

        // A hold starts the selection; a tap then adds an app rather than opening its page.
        page.onAppHeld("firefox");
        assertTrue(page.onPreferenceTreeClick(row(page, "libreoffice-calc")));
        assertSame(page, activity.getSupportFragmentManager().findFragmentById(R.id.settings));
        assertEquals(View.VISIBLE, bar(page).getVisibility());
        assertEquals("2 selected",
            ((TextView) bar(page).findViewById(R.id.linux_apps_selection_count)).getText().toString());
        assertEquals(View.VISIBLE, bar(page).findViewById(R.id.linux_apps_selection_hide).getVisibility());
        assertEquals(View.GONE, bar(page).findViewById(R.id.linux_apps_selection_show).getVisibility());

        bar(page).findViewById(R.id.linux_apps_selection_hide).performClick();
        assertTrue(store.hiddenInDrawer("firefox"));
        assertTrue(store.hiddenInDrawer("libreoffice-calc"));
        assertFalse(store.hiddenInDrawer("libreoffice-writer"));
        assertEquals(View.GONE, bar(page).getVisibility());
        assertEquals(context.getString(R.string.settings_x11_apps_tag_hidden),
            String.valueOf(row(page, "firefox").getSummary()));

        // A mixed selection offers both; Show brings the hidden one back.
        page.onAppHeld("firefox");
        page.onAppHeld("libreoffice-writer");
        assertEquals(View.VISIBLE, bar(page).findViewById(R.id.linux_apps_selection_hide).getVisibility());
        assertEquals(View.VISIBLE, bar(page).findViewById(R.id.linux_apps_selection_show).getVisibility());
        bar(page).findViewById(R.id.linux_apps_selection_show).performClick();
        assertFalse(store.hiddenInDrawer("firefox"));
        assertFalse(store.hiddenInDrawer("libreoffice-writer"));
        assertTrue(store.hiddenInDrawer("libreoffice-calc"));

        // Back ends a selection and stays on the page; the next Back leaves it.
        page.onAppHeld("firefox");
        activity.getOnBackPressedDispatcher().onBackPressed();
        assertEquals(View.GONE, bar(page).getVisibility());
        assertFalse(store.hiddenInDrawer("firefox"));
        assertFalse(activity.isFinishing());
    }

    @Test
    public void turningThePhoneKeepsTheSearchAndTheSelection() throws InterruptedException {
        X11AppsPreferencesFragment page = launch();
        search(page, "office");
        page.onAppHeld("libreoffice-calc");

        controller.recreate();
        page = shown();
        assertTrue(row(page, "libreoffice-writer").isVisible());
        assertFalse(row(page, "firefox").isVisible());
        assertEquals(View.VISIBLE, bar(page).getVisibility());
        ShadowLooper.idleMainLooper();
        com.google.android.material.textfield.TextInputLayout field = (com.google.android.material.textfield.TextInputLayout)
            page.requireView().findViewById(R.id.settings_search_input).getParent().getParent();
        assertTrue("the kept search can be cleared", field.isEndIconVisible());
        bar(page).findViewById(R.id.linux_apps_selection_hide).performClick();
        assertTrue(store.hiddenInDrawer("libreoffice-calc"));
        assertFalse(store.hiddenInDrawer("libreoffice-writer"));
    }
}
