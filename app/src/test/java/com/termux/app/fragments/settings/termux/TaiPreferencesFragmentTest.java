package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.test.core.app.ApplicationProvider;

import com.termux.R;
import com.termux.ai.AgentAnswers;
import com.termux.ai.TaiModelSpec;
import com.termux.ai.TaiModelStore;
import com.termux.ai.TaiRemotePresets;
import com.termux.ai.TaiRemoteSettings;
import com.termux.ai.TaiSettings;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.SettingsValuePreference;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/** Settings › AI: what the page says before and after an online model is set up. */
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
        assertFalse("not a row until it is set up: Add a model offers it",
            page.findPreference("tai_remote_provider").isVisible());
        assertFalse(page.findPreference("tai_remote_routing_row").isVisible());
        assertEquals("Android", value(page, "tai_voice_input"));
        assertEquals("Needs a voice", value(page, "tai_read_aloud"));
        assertTrue("what it waits for stands out",
            ((SettingsValuePreference) page.findPreference("tai_read_aloud")).isWaiting());
        assertFalse(((SettingsValuePreference) page.findPreference("tai_voice_input")).isWaiting());
        assertEquals("Needs a model", value(page, "tai_feature_dawn_notes"));
        assertEquals("its page is off", "Off", value(page, "tai_feature_assistant"));
        assertEquals("Add a model", String.valueOf(page.findPreference("tai_model_centre").getTitle()));
        assertEquals("No models yet", String.valueOf(page.findPreference("tai_model_centre").getSummary()));
    }

    /** A model on this phone is a row of its own, named, with its size and what uses it. */
    @Test
    public void aModelOnThisPhoneIsARowOfItsOwn() throws Exception {
        java.io.File file = new java.io.File(context.getFilesDir(), "tai/models/hub-chat/model.litertlm");
        assertTrue(file.getParentFile().isDirectory() || file.getParentFile().mkdirs());
        java.nio.file.Files.write(file.toPath(), new byte[] {1, 2, 3});
        new TaiModelStore(context).upsertUserModel(new TaiModelSpec("hub-chat", "hub-chat", "Hub Chat", "test",
            file.getAbsolutePath(), "test", 3L << 20,
            new java.util.LinkedHashSet<>(java.util.Collections.singleton(TaiModelSpec.CAPABILITY_TEXT_CHAT)),
            false, null, TaiModelSpec.BACKEND_LITERT_LM, TaiModelSpec.FORMAT_LITERTLM, null, null, 4096, 0, null));
        try {
            PreferenceFragmentCompat page = open();
            value(page, "tai_feature_assistant");
            Preference row = page.findPreference("tai_model:hub-chat");
            assertNotNull("the model's row", row);
            assertEquals("Hub Chat", String.valueOf(row.getTitle()));
            assertTrue(String.valueOf(row.getSummary()), String.valueOf(row.getSummary()).startsWith("Local · 3.0 MB"));
            assertNull("nothing left to say on Add a model", page.findPreference("tai_model_centre").getSummary());
            assertNull("five or fewer: no All models row", page.findPreference("tai_all_models"));
        } finally {
            new TaiModelStore(context).deleteUserModel("hub-chat");
        }
    }

    /** Off is the user's choice alone: the Assistant with its page on and no model says what it waits for. */
    @Test
    public void aFeatureThatIsOnWithNoModelSaysWhatItNeeds() throws Exception {
        TermuxAppSharedPreferences.build(context).setTrmxAiPageEnabled(true);
        assertEquals("Needs a model", value(open(), "tai_feature_assistant"));
    }

    @Test
    public void anOnlineModelAnswersTheAssistant() throws Exception {
        TaiRemoteSettings settings = new TaiRemoteSettings(context);
        settings.setBaseUrl(TaiRemotePresets.GROQ.baseUrl);
        settings.setModelId("openai/gpt-oss-120b");
        TermuxAppSharedPreferences.build(context).setTrmxAiPageEnabled(true);
        PreferenceFragmentCompat page = open();
        Preference online = page.findPreference("tai_remote_provider");
        assertTrue(online.isVisible());
        assertEquals("the row is named as the model", "Groq · gpt-oss-120b", String.valueOf(online.getTitle()));
        assertEquals("Online", value(page, "tai_feature_assistant"));
        assertEquals("and says what runs on it: not Tidy dictation, which nobody picked it for",
            "Online · Assistant, App categories", String.valueOf(online.getSummary()));
        assertEquals("Raw text", value(page, "tai_feature_tidy_dictation"));
        assertNull("a model is set up: not \"No models yet\"", page.findPreference("tai_model_centre").getSummary());
        assertFalse("nothing on the phone for Local to mean",
            page.findPreference("tai_remote_routing_row").isVisible());
    }
}
