package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.TwoStatePreference;
import androidx.test.core.app.ApplicationProvider;

import com.termux.R;
import com.termux.ai.AgentAnswers;
import com.termux.ai.TaiRemotePresets;
import com.termux.ai.TaiRemoteSettings;
import com.termux.ai.TaiSettings;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.SettingsValuePreference;
import com.termux.app.fragments.settings.SliderPreference;
import com.termux.app.fragments.settings.trmx.TrmxSettings;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.registry.SettingDeclarations;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/** AI features: what the page says before and after an online model is set up. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class TaiPreferencesFragmentTest {

    private final Context context = ApplicationProvider.getApplicationContext();

    @Before
    public void setUp() {
        context.getSharedPreferences(TaiSettings.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit();
        context.getSharedPreferences(AgentAnswers.PREFS, Context.MODE_PRIVATE).edit().clear().commit();
        TermuxAppSharedPreferences.build(context).setTrmxAiPageEnabled(false);
    }

    private PreferenceFragmentCompat open() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class,
            SettingsActivity.createFragmentIntent(context, TaiPreferencesFragment.class, R.string.trmx_settings_group_ai))
            .create().start().resume().get();
        activity.getSupportFragmentManager().executePendingTransactions();
        return (PreferenceFragmentCompat) activity.getSupportFragmentManager().findFragmentById(R.id.settings);
    }

    /** The rows' values are read off the main thread. */
    private static String value(PreferenceFragmentCompat page, String key) throws InterruptedException {
        SettingsValuePreference row = page.findPreference(key);
        long deadline = System.currentTimeMillis() + 5_000L;
        while (row.getValue() == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(20L);
            ShadowLooper.idleMainLooper();
        }
        return String.valueOf(row.getValue());
    }

    @Test
    public void withNothingSetUpThereIsNothingToChooseBetween() throws Exception {
        PreferenceFragmentCompat page = open();
        Preference online = page.findPreference("tai_remote_provider");
        assertEquals("Not set up", String.valueOf(online.getSummary()));
        assertFalse(page.findPreference("tai_remote_routing_row").isVisible());
        assertEquals("Android", value(page, "tai_voice_input"));
        assertEquals("Needs a voice", value(page, "tai_read_aloud"));
        assertTrue("what it waits for stands out",
            ((SettingsValuePreference) page.findPreference("tai_read_aloud")).isWaiting());
        assertFalse(((SettingsValuePreference) page.findPreference("tai_voice_input")).isWaiting());
        assertEquals("Needs a model", value(page, "tai_feature_dawn_notes"));
        assertEquals("its page is off", "Off", value(page, "tai_feature_assistant"));
        assertEquals("No models yet", String.valueOf(page.findPreference("tai_model_centre").getSummary()));
    }

    /** Off is the user's choice alone: the Assistant with its page on and no model says what it waits for. */
    @Test
    public void aFeatureThatIsOnWithNoModelSaysWhatItNeeds() throws Exception {
        TermuxAppSharedPreferences.build(context).setTrmxAiPageEnabled(true);
        assertEquals("Needs a model", value(open(), "tai_feature_assistant"));
    }

    @Test
    public void anOnlineModelAnswersTheAssistantAndOffersWhichGoesFirst() throws Exception {
        TaiRemoteSettings settings = new TaiRemoteSettings(context);
        settings.setBaseUrl(TaiRemotePresets.GROQ.baseUrl);
        settings.setModelId("openai/gpt-oss-120b");
        TermuxAppSharedPreferences.build(context).setTrmxAiPageEnabled(true);
        PreferenceFragmentCompat page = open();
        Preference online = page.findPreference("tai_remote_provider");
        assertEquals("Groq · gpt-oss-120b", String.valueOf(online.getSummary()));
        assertTrue(page.findPreference("tai_remote_routing_row").isVisible());
        assertEquals("Online", value(page, "tai_feature_assistant"));
    }
}
