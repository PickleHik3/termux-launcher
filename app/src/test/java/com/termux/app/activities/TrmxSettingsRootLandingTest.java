package com.termux.app.activities;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Looper;
import android.view.inputmethod.InputMethodManager;
import android.view.View;
import android.widget.EditText;

import androidx.fragment.app.Fragment;

import com.termux.R;
import com.termux.app.fragments.settings.SettingsSearchPreference;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.GraphicsMode;

/**
 * Round 5: Trmx's Settings opens on its search field with the keyboard down until the field is
 * tapped, and Appearance is its first row (#507).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TrmxSettingsRootLandingTest {

    private void trmx(boolean on) {
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(
            RuntimeEnvironment.getApplication(), false);
        assertNotNull(preferences);
        preferences.getSharedPreferences().edit()
            .putBoolean(TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_DESKTOP, on).commit();
    }

    @Before
    public void setUp() {
        trmx(true);
    }

    @After
    public void tearDown() {
        com.termux.app.install.InstallRun.forgetForTest();
        trmx(false);
    }

    private static SettingsActivity open() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class,
            new Intent(RuntimeEnvironment.getApplication(), SettingsActivity.class))
            .create().start().resume().visible().get();
        idle(activity);
        return activity;
    }

    private static void idle(SettingsActivity activity) {
        activity.getSupportFragmentManager().executePendingTransactions();
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static Fragment shown(SettingsActivity activity) {
        return activity.getSupportFragmentManager().findFragmentById(R.id.settings);
    }

    @Test
    public void settingsOpensWithTheKeyboardDownUntilTheFieldIsTapped() {
        SettingsActivity activity = open();
        Fragment root = shown(activity);
        EditText field = root.getView().findViewById(R.id.settings_search_input);
        assertNotNull("the search field is on the root", field);
        assertFalse("the field waits for a tap", field.hasFocus());
        InputMethodManager ime = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        assertFalse("no keyboard on opening", shadowOf(ime).isSoftInputVisible());
    }

    /** From its first layout on: what comes after may be late, and a hint under the icon is how it then looks. */
    @Test
    public void theSearchHintStartsPastTheIconAtOnce() {
        SettingsActivity activity = open();
        View row = activity.getLayoutInflater().inflate(R.layout.preference_settings_search, null);
        // Stands for the window: without a direction Android leaves the icon out of the padding.
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
        row.layout(0, 0, row.getMeasuredWidth(), row.getMeasuredHeight());
        EditText field = row.findViewById(R.id.settings_search_input);
        float density = activity.getResources().getDisplayMetrics().density;
        assertTrue("the text starts at " + field.getCompoundPaddingStart() / density + "dp",
            field.getCompoundPaddingStart() >= 48 * density);
    }

    @Test
    public void theSearchFieldTakesTheFullWidth() {
        SettingsActivity activity = open();
        Fragment root = shown(activity);
        androidx.preference.PreferenceFragmentCompat page = (androidx.preference.PreferenceFragmentCompat) root;
        assertEquals(null, page.findPreference("terl_changed"));
        assertEquals(null, page.findPreference("terl_filters"));
    }

    @Test
    public void appearanceIsTheFirstRowAndOpensEditMode() {
        SettingsActivity activity = open();
        androidx.preference.PreferenceFragmentCompat page = (androidx.preference.PreferenceFragmentCompat) shown(activity);
        androidx.preference.PreferenceGroup groups = (androidx.preference.PreferenceGroup) page.findPreference("terl_groups");
        androidx.preference.Preference first = groups.getPreference(0);
        assertEquals("terl_edit_home", first.getKey());
        assertEquals(activity.getString(R.string.home_hold_menu_edit), first.getTitle().toString());
        assertTrue(first.getSummary().length() > 0);
        first.getOnPreferenceClickListener().onPreferenceClick(first);
        Intent started = shadowOf(activity).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(com.termux.app.editmode.EditModeDoor.AT_REST,
            started.getStringExtra(com.termux.app.editmode.EditModeDoor.EXTRA_CARD));
    }

    /** An install the launcher's end cut off is the user's to go on with; a search holds the row back. */
    @Test
    public void anUnfinishedInstallStandsAboveTheGroupsAndOutOfASearchsWay() {
        TermuxAppSharedPreferences.build(RuntimeEnvironment.getApplication(), false).getSharedPreferences().edit()
            .putString("launcher_install_running_kind", "MISSING").commit();
        com.termux.app.install.InstallRun.forgetForTest();
        SettingsActivity activity = open();
        androidx.preference.PreferenceFragmentCompat page = (androidx.preference.PreferenceFragmentCompat) shown(activity);
        androidx.preference.Preference row = page.findPreference("terl_finish_setting_up");
        assertTrue(row.isVisible());
        assertTrue(row.getOrder() < page.findPreference("terl_groups").getOrder());
        assertEquals(activity.getString(R.string.setup_progress_failed,
            activity.getString(R.string.install_title_missing)), row.getSummary().toString());

        EditText field = page.getView().findViewById(R.id.settings_search_input);
        field.setText("dock");
        idle(activity);
        assertFalse(row.isVisible());
        SettingsSearchPreference search = page.findPreference("settings_search");
        search.clearQuery();
        assertTrue(row.isVisible());

        // Sent away during a search: it does not come back with the page's own rows.
        search.setQuery("dock");
        com.termux.app.setup.progress.SetupProgress progress =
            com.termux.app.setup.progress.SetupProgress.get(activity);
        progress.dismiss(progress.needsUser());
        search.clearQuery();
        assertFalse(row.isVisible());
    }

    @Test
    public void withNothingLeftToDoTheRowIsNotThere() {
        androidx.preference.PreferenceFragmentCompat page =
            (androidx.preference.PreferenceFragmentCompat) shown(open());
        assertFalse(page.findPreference("terl_finish_setting_up").isVisible());
    }

}
