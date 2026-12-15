package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Intent;
import android.os.Build;
import android.os.Looper;

import androidx.preference.Preference;
import androidx.preference.PreferenceManager;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.termux.R;
import com.termux.app.launcher.drawer.DrawerSettings;
import com.termux.shared.termux.TermuxConstants;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;

import java.util.List;
import java.util.concurrent.TimeUnit;

/** Drawer › Bottom search bar: on until chosen, and a change reaches a drawer already built. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class DrawerSearchBottomPreferenceTest {

    /** The style store is a process-wide singleton: build it afresh for this application. */
    @Before public void freshStore() {
        ReflectionHelpers.setStaticField(TermuxStylePreferencesDataStore.class, "mInstance", null);
    }

    @Test public void theRowAndTheReaderAgreeThatNothingChosenMeansTheBottom() {
        Application app = RuntimeEnvironment.getApplication();
        PreferenceManager manager = new PreferenceManager(app);
        manager.setPreferenceDataStore(TermuxStylePreferencesDataStore.getInstance(app));
        PreferenceScreen screen = manager.inflateFromResource(app, R.xml.app_drawer_preferences, null);
        Preference row = screen.findPreference(DrawerSettings.KEY_SEARCH_BOTTOM);
        assertTrue(row instanceof SwitchPreferenceCompat);
        assertTrue("the row's default is the reader's",
            DrawerSettings.SEARCH_BOTTOM_DEFAULT);
        assertEquals(Boolean.TRUE, ReflectionHelpers.getField(row, "mDefaultValue"));
        assertTrue(DrawerSettings.searchBottom(app));
    }

    @Test public void aChoiceIsKeptEitherWay() {
        Application app = RuntimeEnvironment.getApplication();
        TermuxStylePreferencesDataStore store = TermuxStylePreferencesDataStore.getInstance(app);
        store.putBoolean(DrawerSettings.KEY_SEARCH_BOTTOM, false);
        assertFalse(DrawerSettings.searchBottom(app));
        store.putBoolean(DrawerSettings.KEY_SEARCH_BOTTOM, true);
        assertTrue(DrawerSettings.searchBottom(app));
    }

    @Test public void theRowSchedulesTheDrawerReloadAsTheViewTypeRowDoes() {
        Application app = RuntimeEnvironment.getApplication();
        TermuxStylePreferencesDataStore store = TermuxStylePreferencesDataStore.getInstance(app);
        int before = Shadows.shadowOf(app).getBroadcastIntents().size();
        store.putBoolean(DrawerSettings.KEY_SEARCH_BOTTOM, false);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(141, TimeUnit.MILLISECONDS);
        List<Intent> broadcasts = Shadows.shadowOf(app).getBroadcastIntents();
        assertTrue(broadcasts.size() > before);
        assertEquals(TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY.ACTION_RELOAD_APP_DRAWER,
            broadcasts.get(broadcasts.size() - 1).getAction());
    }
}
