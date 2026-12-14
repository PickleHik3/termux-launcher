package com.termux.app.fragments.settings.trmx;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Intent;
import android.os.Build;

import androidx.fragment.app.Fragment;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceDataStore;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.launcher.home.HomeGestures;
import com.termux.app.fragments.settings.termux.HomeGesturesRows;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.Arrays;
import java.util.List;

/**
 * Gestures' own page builds v1's Home rows in place: Home's five gestures under Home, the terminal
 * swipe under Workspace, each saved where v1's Home page saves it. Home's lock and quick reply
 * rows stay off the page.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class TrmxGesturesPageTest {

    private static PreferenceScreen gestures() {
        Application app = RuntimeEnvironment.getApplication();
        Intent intent = new Intent(app, SettingsActivity.class).putExtra(
            SettingsActivity.EXTRA_INITIAL_FRAGMENT, TrmxSettingsGroupFragment.Gestures.class.getName());
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class, intent)
            .create().start().resume().get();
        activity.getSupportFragmentManager().executePendingTransactions();
        Fragment page = activity.getSupportFragmentManager().findFragmentById(R.id.settings);
        assertTrue(String.valueOf(page), page instanceof TrmxSettingsGroupFragment.Gestures);
        return ((PreferenceFragmentCompat) page).getPreferenceScreen();
    }

    private static String parentKey(Preference row) {
        assertNotNull(row);
        return row.getParent() == null ? null : row.getParent().getKey();
    }

    @Test
    public void homesGesturesAndTheTerminalSwipeStandOnTheGesturesPage() {
        PreferenceScreen screen = gestures();
        String home = "terl_heading_" + R.string.trmx_settings_heading_gestures_home;
        for (HomeGestures.Gesture gesture : HomeGestures.Gesture.values()) {
            assertEquals(gesture.key, home, parentKey(screen.findPreference(gesture.key)));
        }
        assertEquals("terl_heading_" + R.string.trmx_settings_heading_gestures_workspace,
            parentKey(screen.findPreference("terminal_body_swipe")));
        for (String key : new String[] {"app_launcher_sub_lock", "app_launcher_quick_reply_swipe",
                "home_layout_editor", "app_launcher_widget_pane_enabled"}) {
            assertNull(key + " is not a gesture of this page", screen.findPreference(key));
        }
    }

    @Test
    public void aGestureOffersTheNewActionsAndSavesWhereHomeReadsIt() {
        PreferenceScreen screen = gestures();
        ListPreference doubleTap = screen.findPreference(HomeGestures.Gesture.DOUBLE_TAP.key);
        assertNotNull(doubleTap);
        List<CharSequence> entries = Arrays.asList(doubleTap.getEntries());
        assertTrue(entries.toString(), entries.contains("Go to Workspace"));
        assertTrue(entries.toString(), entries.contains("Open a floating terminal"));
        // Saved through v1's Home store, which hands Home's keys to HomeSettings.
        PreferenceDataStore store = HomeGesturesRows.store(RuntimeEnvironment.getApplication());
        assertSame(store, doubleTap.getPreferenceDataStore());
        doubleTap.setValue(HomeGestures.Action.FLOATING_TERMINAL.value);
        assertEquals(HomeGestures.Action.FLOATING_TERMINAL.value, store.getString(doubleTap.getKey(), null));
    }

    @Test
    public void theTerminalSwipeSavesInTheTerminalStore() {
        SwitchPreferenceCompat swipe = gestures().findPreference("terminal_body_swipe");
        assertNotNull(swipe);
        // Saved through v1's Home store, which hands the terminal swipe to the terminal store.
        PreferenceDataStore store = HomeGesturesRows.store(RuntimeEnvironment.getApplication());
        assertSame(store, swipe.getPreferenceDataStore());
        swipe.setChecked(false);
        assertFalse(store.getBoolean("terminal_body_swipe", true));
        swipe.setChecked(true);
        assertTrue(store.getBoolean("terminal_body_swipe", false));
    }
}
