package com.termux.app;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.Intent;
import android.os.Build;

import com.termux.app.fonts.FontCatalog;
import com.termux.app.fonts.FontInstallCoordinator;
import com.termux.app.fonts.FontInstaller;
import com.termux.app.fonts.FontSettings;
import com.termux.app.setup.FirstFont;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY;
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
 * A font picked in Termux:Styling is written to font.ttf, which the font the app manages outranks,
 * and a new install starts on a managed one: the pick takes over, or it shows nowhere.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class StylingFontPickTest {

    private TermuxActivity mActivity;

    @Before
    public void aNewInstallsFont() {
        // It keeps the application it was first asked by, which is another test's.
        ReflectionHelpers.setStaticField(FontInstallCoordinator.class, "instance", null);
        mActivity = Robolectric.buildActivity(TermuxActivity.class).get();
        FontCatalog.Family maple = FontCatalog.load(mActivity).family("maple-mono");
        new FontSettings(mActivity).setActive(maple, FontInstaller.Options.recommendedFor(maple));
    }

    @Test
    public void aFontPickedInTheStylingAppTakesOverFromTheManagedOne() {
        reload("font");
        assertEquals("", new FontSettings(mActivity).getActiveFamilyId());
    }

    @Test
    public void anyOtherReloadKeepsTheManagedFont() {
        reload(null);
        reload("colors");
        assertEquals("maple-mono", new FontSettings(mActivity).getActiveFamilyId());
    }

    /** The first launch's font gave way to a pick, so Home must not say that it failed to arrive. */
    @Test
    public void thePickSettlesTheFirstLaunchsFont() {
        TermuxAppSharedPreferences.build(mActivity).getSharedPreferences().edit()
            .putString("first_run_font_asked", "maple-mono").putString("first_run_font_before", "").commit();
        reload("font");
        assertEquals(FirstFont.State.NONE, FirstFont.state(mActivity));
    }

    /** The add-on's own broadcast, as the activity's receiver hears it. */
    private void reload(String what) {
        Intent intent = new Intent(TERMUX_ACTIVITY.ACTION_RELOAD_STYLE);
        if (what != null) intent.putExtra(TERMUX_ACTIVITY.EXTRA_RELOAD_STYLE, what);
        mActivity.new TermuxActivityBroadcastReceiver().onReceive(mActivity, intent);
    }
}
