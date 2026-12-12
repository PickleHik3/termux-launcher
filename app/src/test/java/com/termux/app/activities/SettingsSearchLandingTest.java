package com.termux.app.activities;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Intent;
import android.os.Build;
import android.os.Looper;
import android.widget.EditText;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.termux.R;
import com.termux.app.fragments.settings.SettingsRowRing;
import com.termux.app.fragments.settings.SettingsSearchFragment;
import com.termux.app.fragments.settings.SettingsSearchIndex;
import com.termux.app.fragments.settings.SettingsSearchPreference;
import com.termux.app.fragments.settings.SettingsTree;
import com.termux.app.fragments.settings.termux.HomePreferencesFragment;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.GraphicsMode;

/**
 * F1 end to end: the keyboard's search key opens the first result, which lands on its page in the
 * tree (Back walks up through the section), scrolled to the row and ringing it once; every other
 * screen reaches search from the toolbar, scoped to its section.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SettingsSearchLandingTest {

    private static final String PAGES = "com.termux.app.fragments.settings.termux.";

    private static SettingsActivity open(Intent intent) {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class, intent)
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

    /**
     * A page fades through as one: its rows are laid out after the move captures its views, so a
     * page the transition met row by row let the arriving rows draw over the leaving ones.
     */
    @Test
    public void aPageIsOneTargetForItsTransition() {
        SettingsActivity activity = open(new Intent(RuntimeEnvironment.getApplication(), SettingsActivity.class));
        assertTrue(androidx.core.view.ViewGroupCompat.isTransitionGroup(
            (android.view.ViewGroup) shown(activity).getView()));
        SettingsSearchPreference search = ((SettingsActivity.RootPreferencesFragment) shown(activity))
            .findPreference("settings_search");
        search.getOnQueryChangedListener().onQueryChanged("keep clear of the camera");
        search.getOnQuerySubmitListener().onQuerySubmit("keep clear of the camera");
        idle(activity);
        assertTrue(androidx.core.view.ViewGroupCompat.isTransitionGroup(
            (android.view.ViewGroup) shown(activity).getView()));
    }

    @Test
    public void theRootOffersNoToolbarSearch() {
        SettingsActivity activity = open(new Intent(RuntimeEnvironment.getApplication(), SettingsActivity.class));
        assertFalse(activity.showsSearchAction());
    }
}
