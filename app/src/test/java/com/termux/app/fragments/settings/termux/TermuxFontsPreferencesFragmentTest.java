package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Intent;
import android.os.Build;

import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** The text size on the Terminal fonts page. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
public class TermuxFontsPreferencesFragmentTest {

    private static TerminalSizePreference openPage() {
        Intent intent = new Intent(RuntimeEnvironment.getApplication(), SettingsActivity.class)
            .putExtra(SettingsActivity.EXTRA_INITIAL_FRAGMENT, TermuxFontsPreferencesFragment.class.getName());
        SettingsActivity activity =
            Robolectric.buildActivity(SettingsActivity.class, intent).create().start().resume().get();
        activity.getSupportFragmentManager().executePendingTransactions();
        TermuxFontsPreferencesFragment page = (TermuxFontsPreferencesFragment)
            activity.getSupportFragmentManager().findFragmentById(R.id.settings);
        return page.findPreference(TermuxFontsPreferencesFragment.KEY_SIZE);
    }

    @Test
    public void aSizeSetHereIsTheTerminalsAndIsThereOnTheNextVisit() {
        TermuxAppSharedPreferences app = TermuxAppSharedPreferences.build(RuntimeEnvironment.getApplication());
        TerminalSizePreference size = openPage();
        assertTrue(size.callChangeListener(20));

        assertEquals(60, app.getFontSize());
        assertEquals(20, openPage().getValue());
    }
}
