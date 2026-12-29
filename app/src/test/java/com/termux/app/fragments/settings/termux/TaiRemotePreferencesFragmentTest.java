package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.test.core.app.ApplicationProvider;

import com.termux.R;
import com.termux.ai.TaiRemotePresets;
import com.termux.ai.TaiRemoteSettings;
import com.termux.ai.TaiSettings;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.SettingsPickPreference;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/** Settings › AI › Online model: the list of services, and one service's rows. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class TaiRemotePreferencesFragmentTest {
    private final Context context = ApplicationProvider.getApplicationContext();
    private ActivityController<SettingsActivity> controller;

    @Before
    public void setUp() {
        context.getSharedPreferences(TaiSettings.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit();
    }

    private PreferenceFragmentCompat open() {
        controller = Robolectric.buildActivity(SettingsActivity.class,
            SettingsActivity.createFragmentIntent(context, TaiRemotePreferencesFragment.class,
                R.string.tai_remote_screen_title)).create().start().resume();
        controller.get().getSupportFragmentManager().executePendingTransactions();
        return (PreferenceFragmentCompat) controller.get().getSupportFragmentManager().findFragmentById(R.id.settings);
    }

    private static boolean shown(PreferenceFragmentCompat page, String key) {
        Preference row = page.findPreference(key);
        return row != null && row.isShown();
    }

    private static void tap(PreferenceFragmentCompat page, String key) {
        page.findPreference(key).performClick();
        ShadowLooper.idleMainLooper();
    }

    private void back() {
        controller.get().getOnBackPressedDispatcher().onBackPressed();
        ShadowLooper.idleMainLooper();
    }

    @Test
    public void withNothingSetUpThePageIsTheListOfServices() {
        PreferenceFragmentCompat page = open();
        assertTrue(shown(page, "tai_remote_services_lede"));
        for (TaiRemotePresets.Preset service : TaiRemotePresets.ALL) {
            SettingsPickPreference row = page.findPreference("tai_remote_service_line:" + service.id);
            assertTrue(service.id + " is a line of the list", row != null && row.isShown());
            assertFalse("nothing is in use yet", row.isPicked());
            assertFalse("and each says what its key costs", String.valueOf(row.getSummary()).isEmpty());
        }
        assertEquals("Paid key", String.valueOf(page.findPreference("tai_remote_service_line:anthropic").getSummary()));
        assertFalse("no service's rows yet", shown(page, "tai_remote_service"));
        assertFalse(shown(page, "tai_remote_api_key"));
        assertFalse(shown(page, "tai_remote_footnote"));
    }

    @Test
    public void aTapInTheListShowsThatServiceAndBackIsTheListAgain() {
        PreferenceFragmentCompat page = open();
        tap(page, "tai_remote_service_line:anthropic");
        assertFalse(shown(page, "tai_remote_service_line:groq"));
        assertEquals("Anthropic", String.valueOf(page.findPreference("tai_remote_service").getTitle()));
        assertEquals("not in use: nothing was saved for it", "Paid key",
            String.valueOf(page.findPreference("tai_remote_service").getSummary()));
        assertTrue(shown(page, "tai_remote_get_key"));
        assertTrue(shown(page, "tai_remote_api_key"));
        assertFalse("an address is Custom's", shown(page, "tai_remote_base_url"));
        assertEquals("looking saves nothing", "", new TaiRemoteSettings(context).baseUrl());
        back();
        assertTrue("Back from a service is the list", shown(page, "tai_remote_service_line:groq"));
        assertFalse(shown(page, "tai_remote_service"));
    }

    @Test
    public void aServiceInUseIsWhatThePageOpensOnAndItsRowOpensTheList() {
        TaiRemoteSettings settings = new TaiRemoteSettings(context);
        settings.setBaseUrl(TaiRemotePresets.GROQ.baseUrl);
        settings.setModelId("openai/gpt-oss-120b");
        PreferenceFragmentCompat page = open();
        Preference service = page.findPreference("tai_remote_service");
        assertTrue(service.isShown());
        assertEquals("Groq", String.valueOf(service.getTitle()));
        assertTrue("it says it is the one in use", String.valueOf(service.getSummary()).endsWith("· in use"));
        assertFalse(shown(page, "tai_remote_service_line:groq"));
        assertTrue(shown(page, "tai_remote_test"));

        tap(page, "tai_remote_service");
        SettingsPickPreference groq = page.findPreference("tai_remote_service_line:groq");
        assertTrue(groq.isShown());
        assertTrue("the tick is on the one in use", groq.isPicked());
        assertFalse(((SettingsPickPreference) page.findPreference("tai_remote_service_line:anthropic")).isPicked());
        assertFalse(shown(page, "tai_remote_test"));

        tap(page, "tai_remote_service_line:anthropic");
        assertEquals("Anthropic", String.valueOf(service.getTitle()));
        assertFalse("Test and Remove belong to the one in use", shown(page, "tai_remote_test"));
        back();
        assertTrue("Back: the list", groq.isShown());
        back();
        assertEquals("Back again: the service in use", "Groq", String.valueOf(service.getTitle()));
        assertTrue(shown(page, "tai_remote_test"));
    }

    @Test
    public void removePutsTidyDictationBackOnAutomatic() {
        TaiRemoteSettings settings = new TaiRemoteSettings(context);
        settings.setBaseUrl(TaiRemotePresets.GROQ.baseUrl);
        settings.setModelId("openai/gpt-oss-120b");
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences prefs =
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(context);
        prefs.setInAppKeyboardVoicePolishModelId("remote/openai/gpt-oss-120b");
        PreferenceFragmentCompat page = open();
        tap(page, "tai_remote_remove");
        androidx.appcompat.app.AlertDialog asked =
            (androidx.appcompat.app.AlertDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog();
        asked.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertEquals("", new TaiRemoteSettings(context).baseUrl());
        assertEquals("a service set up later is not picked for the user", "", prefs.getInAppKeyboardVoicePolishModelId());
    }

    @Test
    public void backFromTheListOpenedOnAnotherServiceIsTheServiceInUse() {
        TaiRemoteSettings settings = new TaiRemoteSettings(context);
        settings.setBaseUrl(TaiRemotePresets.GROQ.baseUrl);
        settings.setModelId("openai/gpt-oss-120b");
        PreferenceFragmentCompat page = open();
        tap(page, "tai_remote_service");
        tap(page, "tai_remote_service_line:anthropic");
        tap(page, "tai_remote_service");
        back();
        assertEquals("not Anthropic's rows, and not the list a second time", "Groq",
            String.valueOf(page.findPreference("tai_remote_service").getTitle()));
        assertTrue(shown(page, "tai_remote_test"));
    }
}
