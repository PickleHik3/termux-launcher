package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import com.termux.app.settings.UseAsAdapter;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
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

/** AI › Assistant: the rows that are the Assistant's alone. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantPreferencesFragmentTest {

    private final Context context = ApplicationProvider.getApplicationContext();

    @Before
    public void setUp() {
        context.getSharedPreferences(TaiSettings.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit();
        context.getSharedPreferences(AgentAnswers.PREFS, Context.MODE_PRIVATE).edit().clear().commit();
        TermuxAppSharedPreferences.build(context).setTrmxAiPageEnabled(false);
    }

    private PreferenceFragmentCompat open() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class,
            SettingsActivity.createFragmentIntent(context, AssistantPreferencesFragment.class, R.string.tai_fn_name_assistant))
            .create().start().resume().get();
        activity.getSupportFragmentManager().executePendingTransactions();
        PreferenceFragmentCompat page =
            (PreferenceFragmentCompat) activity.getSupportFragmentManager().findFragmentById(R.id.settings);
        // What it runs on and the chat count are read off the main thread: let that end before the test
        // does, so the chat store is not opened under an app that is being taken down.
        long deadline = System.currentTimeMillis() + 5_000L;
        androidx.preference.PreferenceGroup runsOn = page.findPreference(TaiRunsOn.KEY_GROUP);
        while (runsOn.getPreferenceCount() == 0 && System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(20L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            ShadowLooper.idleMainLooper();
        }
        return page;
    }

    /** What an online model's answers are made with is offered only while something reads it. */
    @Test
    public void theAssistantsSettingsStandThereWhileAnOnlineModelIsItsAgent() {
        assertFalse(open().findPreference(AssistantAgentRows.CATEGORY).isVisible());
        assertFalse(open().findPreference(AssistantAgentRows.MAY_CATEGORY).isVisible());
        assertFalse(open().findPreference(AssistantAgentRows.USES_CATEGORY).isVisible());
        TaiRemoteSettings settings = new TaiRemoteSettings(context);
        settings.setBaseUrl(TaiRemotePresets.GROQ.baseUrl);
        settings.setModelId("openai/gpt-oss-120b");
        assertTrue(open().findPreference(AssistantAgentRows.CATEGORY).isVisible());
        assertTrue(open().findPreference(AssistantAgentRows.MAY_CATEGORY).isVisible());
        assertTrue(open().findPreference(AssistantAgentRows.USES_CATEGORY).isVisible());
    }

    @Test
    public void theAssistantsSettingsAreKeptAsChosen() {
        SettingsRegistry registry = TrmxSettings.registry(context);
        PreferenceFragmentCompat page = open();
        SliderPreference temperature = page.findPreference("assistant_temperature_row");
        assertEquals("Default", temperature.getReadout());
        temperature.getOnPreferenceChangeListener().onPreferenceChange(temperature, 8);
        assertEquals("0.7", registry.get(SettingDeclarations.ASSISTANT_TEMPERATURE.id));
        ((ListPreference) page.findPreference("assistant_ask_before")).setValue("every_change");
        assertEquals("every_change", registry.get(SettingDeclarations.ASSISTANT_ASK_BEFORE.id));
        ((ListPreference) page.findPreference("assistant_context_window")).setValue("64k");
        ((TwoStatePreference) page.findPreference("assistant_summarise")).setChecked(false);
        assertFalse(page.findPreference("assistant_summarise_at").isEnabled());
        TermuxAppSharedPreferences.build(context).setAssistantInstructions("Answer in rhymes.\nAlways.");
        PreferenceFragmentCompat again = open();
        assertEquals("0.7", ((SliderPreference) again.findPreference("assistant_temperature_row")).getReadout());
        assertEquals("64k", ((ListPreference) again.findPreference("assistant_context_window")).getValue());
        assertEquals("Answer in rhymes. Always.", String.valueOf(again.findPreference("assistant_instructions_row").getSummary()));
    }

    /** The user sees what the switch adds, beside their own words and apart from them. */
    @Test
    public void theInstructionsShowWhatMoodsOnTheFaceAdds() {
        PreferenceFragmentCompat page = open();
        for (boolean on : new boolean[] {true, false}) {
            ((TwoStatePreference) page.findPreference("assistant_moods")).setChecked(on);
            page.findPreference("assistant_instructions_row").performClick();
            ShadowLooper.idleMainLooper();
            android.app.Dialog dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            java.util.ArrayList<android.view.View> found = new java.util.ArrayList<>();
            dialog.getWindow().getDecorView().findViewsWithText(found, "[[mood:", android.view.View.FIND_VIEWS_WITH_TEXT);
            assertEquals(on ? 1 : 0, found.size());
            if (on) assertFalse(found.get(0) instanceof android.widget.EditText);
            dialog.dismiss();
        }
    }

    /** The switch here is the AI page setting itself (home.ai_page), which has no other row. */
    @Test
    public void thePageSwitchIsHomesAiPageSetting() {
        TwoStatePreference page = open().findPreference("terl_ai_page");
        assertFalse(page.isChecked());
        page.setChecked(true);
        assertEquals("true", TrmxSettings.registry(context).get(SettingDeclarations.HOME_AI_PAGE.id));
        assertTrue("where the launcher reads it", TermuxAppSharedPreferences.build(context).isTrmxAiPageEnabled());
        assertTrue(((TwoStatePreference) open().findPreference("terl_ai_page")).isChecked());
    }

    /** Terminal only has no Home for the page: the switch gives way to Home's line, and nothing goes grey. */
    @Test
    public void withHomeOffTheSwitchGivesWayToTheHomeIsOffLine() {
        SettingsRegistry registry = TrmxSettings.registry(context);
        assertFalse(open().findPreference("assistant_home_off").isVisible());
        registry.set(UseAsAdapter.ID, TERMUX_APP.USE_AS_TERMINAL);
        PreferenceFragmentCompat page = open();
        assertFalse(page.findPreference("terl_ai_page").isVisible());
        Preference line = page.findPreference("assistant_home_off");
        assertTrue(line.isVisible());
        line.performClick();
        assertEquals(TERMUX_APP.USE_AS_HOME, registry.get(UseAsAdapter.ID));
        assertTrue(page.findPreference("terl_ai_page").isVisible());
        assertFalse(line.isVisible());
    }

    /** What the Assistant may send is asked for here, and kept with the service it was said of. */
    @Test
    public void notificationSummariesAreSwitchedHere() {
        TaiRemoteSettings settings = new TaiRemoteSettings(context);
        settings.setBaseUrl(TaiRemotePresets.GROQ.baseUrl);
        settings.setModelId("openai/gpt-oss-120b");
        TwoStatePreference row = open().findPreference("tai_remote_notifications");
        assertFalse(row.isChecked());
        row.getOnPreferenceChangeListener().onPreferenceChange(row, true);
        assertEquals(Boolean.TRUE, new TaiRemoteSettings(context).sendsNotifications());
    }
}
