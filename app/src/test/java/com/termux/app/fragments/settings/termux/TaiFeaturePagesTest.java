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
import androidx.preference.PreferenceGroup;
import androidx.preference.SwitchPreferenceCompat;
import androidx.test.core.app.ApplicationProvider;

import com.termux.R;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiFunctionModels;
import com.termux.ai.TaiSettings;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.SegmentedPillPreference;
import com.termux.app.fragments.settings.SettingsPickPreference;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

/**
 * The feature pages under Settings › AI on a phone with no model: each has the one "Runs on" list,
 * with one tick, and what a tap on a line stores.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class TaiFeaturePagesTest {
    private static final String AUTOMATIC = "tai_runs_on_line:PICK:";
    private static final String WITHOUT = "tai_runs_on_line:PICK:off";
    private static final String ANDROID = "tai_runs_on_line:ANDROID:";
    private static final String ONLINE_SPEECH = "tai_runs_on_line:ONLINE_SPEECH:";
    private static final String ADD = "tai_runs_on_add";

    private final Context context = ApplicationProvider.getApplicationContext();

    @Before
    public void setUp() {
        context.getSharedPreferences(TaiSettings.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit();
        TermuxAppSharedPreferences.build(context).setInAppKeyboardVoicePolishEnabled(false);
    }

    private PreferenceFragmentCompat open(Class<? extends PreferenceFragmentCompat> page, int title) {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class,
            SettingsActivity.createFragmentIntent(context, page, title)).create().start().resume().get();
        activity.getSupportFragmentManager().executePendingTransactions();
        PreferenceFragmentCompat fragment =
            (PreferenceFragmentCompat) activity.getSupportFragmentManager().findFragmentById(R.id.settings);
        assertEquals(page, fragment.getClass());
        PreferenceGroup list = fragment.findPreference(TaiRunsOn.KEY_GROUP);
        assertNotNull("every feature page has the list", list);
        await(() -> list.getPreferenceCount() > 0);
        return fragment;
    }

    /** The list is read and written off the main thread. */
    private static void await(Callable<Boolean> done) {
        long deadline = System.currentTimeMillis() + 5_000L;
        try {
            while (!done.call()) {
                assertTrue("timed out", System.currentTimeMillis() < deadline);
                Thread.sleep(20L);
                ShadowLooper.idleMainLooper();
            }
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private static List<String> keys(PreferenceFragmentCompat page) {
        PreferenceGroup list = page.findPreference(TaiRunsOn.KEY_GROUP);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < list.getPreferenceCount(); i++) out.add(list.getPreference(i).getKey());
        return out;
    }

    private static List<String> ticked(PreferenceFragmentCompat page) {
        PreferenceGroup list = page.findPreference(TaiRunsOn.KEY_GROUP);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < list.getPreferenceCount(); i++) {
            Preference row = list.getPreference(i);
            if (row instanceof SettingsPickPreference && ((SettingsPickPreference) row).isPicked()) out.add(row.getKey());
        }
        return out;
    }

    private static List<String> list(String... keys) {
        return java.util.Arrays.asList(keys);
    }

    /** Off, Tidy dictation's page is its switch; on, it lists what can run it, and a tap on a line is the choice. */
    @Test
    public void tidyDictationIsASwitchThenAListThatStoresATap() {
        PreferenceFragmentCompat page = open(TidyDictationPreferencesFragment.class, R.string.tai_fn_name_tidy_dictation);
        SwitchPreferenceCompat on = page.findPreference(TidyDictationPreferencesFragment.KEY_SWITCH);
        assertFalse(on.isChecked());
        assertFalse(page.findPreference(TaiRunsOn.KEY_GROUP).isVisible());
        assertFalse(page.findPreference("tidy_settings_category").isVisible());
        assertFalse(page.findPreference(TaiRunsOn.KEY_ADVANCED).isVisible());

        assertTrue(on.callChangeListener(true));
        assertTrue(TermuxAppSharedPreferences.build(context).isInAppKeyboardVoicePolishEnabled());
        assertTrue(page.findPreference(TaiRunsOn.KEY_GROUP).isVisible());
        assertTrue(page.findPreference("tidy_settings_category").isVisible());
        // Nothing was chosen for the user: Automatic stands, and with no model that is their own words.
        assertEquals(list(AUTOMATIC, WITHOUT, ADD), keys(page));
        assertEquals(list(AUTOMATIC), ticked(page));

        page.findPreference(WITHOUT).performClick();
        await(() -> ticked(page).equals(list(WITHOUT)));
        assertEquals(TaiFunctionModels.VALUE_OFF, TaiFunctionModels.forContext(context).pick(TaiFunction.TIDY_DICTATION));
        page.findPreference(AUTOMATIC).performClick();
        await(() -> ticked(page).equals(list(AUTOMATIC)));
        assertEquals("", TaiFunctionModels.forContext(context).pick(TaiFunction.TIDY_DICTATION));

        SegmentedPillPreference level = page.findPreference(TidyDictationPreferencesFragment.KEY_LEVEL);
        assertTrue(level.callChangeListener("light"));
        assertEquals("light", TermuxAppSharedPreferences.build(context).getInAppKeyboardVoicePolishLevel());
    }

    /**
     * The Processor row offers CPU and GPU, not the two segments a pill is made with, and a tap is the
     * feature's choice. The Assistant's page starts, like the others, with what the feature is.
     */
    @Test
    public void theProcessorRowOffersCpuAndGpuAndStoresATap() {
        PreferenceFragmentCompat page = open(AssistantPreferencesFragment.class, R.string.tai_fn_name_assistant);
        assertNotNull(page.findPreference("tai_feature_lede"));
        SegmentedPillPreference processor = page.findPreference(TaiRunsOn.KEY_PROCESSOR);
        assertFalse("not a question with no model picked", processor.isVisible());
        assertFalse("nor is a heading over nothing", page.findPreference(TaiRunsOn.KEY_ADVANCED).isVisible());
        assertEquals(2, processor.segmentCount());
        processor.showValue("gpu");
        assertEquals("gpu", processor.getValue());
        processor.showValue("cpu");
        assertEquals("cpu", processor.getValue());
        assertTrue(processor.callChangeListener("gpu"));
        await(() -> "gpu".equals(TaiFunctionModels.forContext(context).acceleratorPick(TaiFunction.ASSISTANT)));
    }

    /** With no speech model, Dictation is Android's, and the rows about a model of the phone's are not there. */
    @Test
    public void dictationWithNoSpeechModelRunsOnAndroid() {
        PreferenceFragmentCompat page = open(KeyboardVoicePreferencesFragment.class, R.string.settings_keyboard_sub_voice_title);
        assertEquals(list(ANDROID, ADD), keys(page));
        assertEquals(list(ANDROID), ticked(page));
        assertFalse(page.findPreference(VoiceSpeechModelRows.KEY_ACCELERATOR).isVisible());
        assertFalse(page.findPreference(VoiceSpeechModelRows.KEY_IDLE_UNLOAD).isVisible());
        assertNull("a model's window is set on the model's page", page.findPreference("speech_model_window"));
        assertFalse("a heading over nothing is not shown", page.findPreference(TaiRunsOn.KEY_ADVANCED).isVisible());
        assertNotNull(page.findPreference("keyboard_voice_tidy"));
        assertNull("the Speech engine row became the list", page.findPreference("keyboard_voice_engine"));
    }

    /** With the last speech model deleted, Android's service is what there is, though a model was chosen before. */
    @Test
    public void dictationIsAndroidsOnceNoSpeechModelIsLeft() {
        TermuxAppSharedPreferences.build(context).setInAppKeyboardVoiceEngine("on_device");
        PreferenceFragmentCompat page = open(KeyboardVoicePreferencesFragment.class, R.string.settings_keyboard_sub_voice_title);
        assertEquals(list(ANDROID, ADD), keys(page));
        assertEquals("one line is the one in use", list(ANDROID), ticked(page));
    }

    /**
     * With a service that takes speech set up, Dictation lists it and leaves the choice where it was;
     * a tap sends what is said there, and removing the online model ends that.
     */
    @Test
    public void dictationCanBeSetToTheOnlineService() {
        com.termux.ai.TaiRemoteSettings online = new com.termux.ai.TaiRemoteSettings(context);
        online.setBaseUrl(com.termux.ai.TaiRemotePresets.GROQ.baseUrl);
        online.setModelId("openai/gpt-oss-120b");
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        PreferenceFragmentCompat page = open(KeyboardVoicePreferencesFragment.class, R.string.settings_keyboard_sub_voice_title);
        assertEquals(list(ONLINE_SPEECH, ANDROID, ADD), keys(page));
        assertEquals("setting a service up chooses nothing", list(ANDROID), ticked(page));
        assertEquals("Groq · whisper-large-v3-turbo", String.valueOf(page.findPreference(ONLINE_SPEECH).getTitle()));
        assertFalse(com.termux.ai.TaiSpeechModels.onlineDictates(context));

        page.findPreference(ONLINE_SPEECH).performClick();
        await(() -> ticked(page).equals(list(ONLINE_SPEECH)));
        assertTrue(prefs.isInAppKeyboardVoiceOnline());
        assertTrue(com.termux.ai.TaiSpeechModels.onlineDictates(context));
        assertFalse(com.termux.ai.TaiSpeechModels.androidDictates(context));
        assertFalse(com.termux.ai.TaiSpeechModels.dictatesHere(context));

        // The choice is of Groq. With another service it reads as never made, also one that takes speech:
        // setting OpenAI up for chat must not send it the user's voice.
        online.setBaseUrl(com.termux.ai.TaiRemotePresets.ANTHROPIC.baseUrl);
        assertFalse(com.termux.ai.TaiSpeechModels.onlineDictates(context));
        assertTrue(com.termux.ai.TaiSpeechModels.androidDictates(context));
        online.setBaseUrl(com.termux.ai.TaiRemotePresets.OPENAI.baseUrl);
        assertFalse(com.termux.ai.TaiSpeechModels.onlineDictates(context));
        online.setBaseUrl(com.termux.ai.TaiRemotePresets.GROQ.baseUrl);
        assertTrue("back on the service that was picked", com.termux.ai.TaiSpeechModels.onlineDictates(context));

        page.findPreference(ANDROID).performClick();
        await(() -> ticked(page).equals(list(ANDROID)));
        assertTrue(prefs.isInAppKeyboardVoiceSystemPicked());

        page.findPreference(ONLINE_SPEECH).performClick();
        await(() -> ticked(page).equals(list(ONLINE_SPEECH)));
        online.clearAll();
        TaiFunctionModels.onlineModelRemoved(context);
        assertFalse("a service set up later is not picked for the user", prefs.isInAppKeyboardVoiceEngineChosen());
        online.setBaseUrl(com.termux.ai.TaiRemotePresets.GROQ.baseUrl);
        assertFalse(com.termux.ai.TaiSpeechModels.onlineDictates(context));
    }

    /** App categories can be switched off in its list; Search by meaning and Read aloud have Automatic alone. */
    @Test
    public void theOtherFeaturePagesListWhatTheyHave() {
        PreferenceFragmentCompat categories = open(AppCategoriesAiPreferencesFragment.class, R.string.tai_fn_name_app_categories);
        assertEquals(list(AUTOMATIC, WITHOUT, ADD), keys(categories));
        assertEquals(1, ticked(categories).size());
        assertEquals(list(AUTOMATIC, ADD),
            keys(open(SearchByMeaningPreferencesFragment.class, R.string.tai_fn_name_embeddings)));
        PreferenceFragmentCompat readAloud = open(ReadAloudPreferencesFragment.class, R.string.read_aloud_title);
        assertEquals(list(AUTOMATIC, ADD), keys(readAloud));
        assertEquals(list(AUTOMATIC), ticked(readAloud));
        assertEquals(list(AUTOMATIC, ADD), keys(open(AssistantPreferencesFragment.class, R.string.tai_fn_name_assistant)));
    }
}
