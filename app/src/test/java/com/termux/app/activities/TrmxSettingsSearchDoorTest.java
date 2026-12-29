package com.termux.app.activities;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Looper;
import android.view.ContextThemeWrapper;

import androidx.fragment.app.Fragment;

import com.termux.R;
import com.termux.app.fragments.settings.trmx.PaletteSettings;
import com.termux.app.fragments.settings.trmx.TrmxSettingsGroupFragment;
import com.termux.app.fragments.settings.trmx.TrmxSettingsSearchFragment;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/**
 * The Assistant's "No matching setting" door ({@link SettingsActivity#openSearch(Context, String)})
 * opens the search of the Settings on show: Trmx's, with the words typed in, while the Trmx
 * desktop switch is on; v1's while it is off.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class TrmxSettingsSearchDoorTest {

    private final Context context = RuntimeEnvironment.getApplication();

    private void trmx(boolean on) {
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(context, false);
        assertNotNull(preferences);
        assertTrue(preferences.getSharedPreferences().edit()
            .putBoolean(TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_DESKTOP, on).commit());
    }

    @After
    public void switchOff() {
        trmx(false);
    }

    private Fragment openedBy(Intent door) {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class, door)
            .create().start().resume().visible().get();
        activity.getSupportFragmentManager().executePendingTransactions();
        shadowOf(Looper.getMainLooper()).idle();
        return activity.getSupportFragmentManager().findFragmentById(R.id.settings);
    }

    @Test
    public void withTheSwitchOnItOpensTerlsSearchWithTheWords() {
        trmx(true);
        Intent door = SettingsActivity.searchIntent(context, "scrollback");
        assertEquals(TrmxSettingsSearchFragment.class.getName(),
            door.getStringExtra(SettingsActivity.EXTRA_INITIAL_FRAGMENT));
        Fragment shown = openedBy(door);
        assertTrue(String.valueOf(shown), shown instanceof TrmxSettingsSearchFragment);
        assertEquals("scrollback", shown.getArguments().getString(TrmxSettingsSearchFragment.ARG_QUERY));
    }

    /** A page the palette lists keeps the words of the row that opens it (Settings › AI's "Read aloud"). */
    @Test
    public void aPaletteSettingThatIsAPageIsFoundByItsRowsWords() {
        PaletteSettings.Setting readAloud = null;
        for (PaletteSettings.Setting setting : PaletteSettings.load(
                new ContextThemeWrapper(context, R.style.Theme_TermuxApp_DayNight_NoActionBar)))
            if (setting.title.equals(context.getString(R.string.read_aloud_title))) readAloud = setting;
        assertNotNull(readAloud);
        assertTrue(readAloud.summary, readAloud.summary.contains("out loud"));
    }

    @Test
    public void aPaletteSettingOpensThePageThatHoldsIt() {
        PaletteSettings.Setting scrollback = null;
        for (PaletteSettings.Setting setting : PaletteSettings.load(
                new ContextThemeWrapper(context, R.style.Theme_TermuxApp_DayNight_NoActionBar)))
            if (setting.identity.equals(SettingDeclarations.TERMINAL_SCROLLBACK.id))
                scrollback = setting;
        assertNotNull(scrollback);
        Fragment shown = openedBy(PaletteSettings.intent(context, scrollback.target));
        assertTrue(String.valueOf(shown),
            shown instanceof TrmxSettingsGroupFragment.Workspace);
        assertEquals(SettingDeclarations.TERMINAL_SCROLLBACK.id,
            shown.getArguments().getString(SettingsActivity.EXTRA_SCROLL_TO_KEY));
    }
}
