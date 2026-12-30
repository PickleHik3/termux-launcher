package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SwitchPreferenceCompat;
import androidx.test.core.app.ApplicationProvider;

import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.assistant.phone.PhoneSettings;
import com.termux.app.fragments.settings.SettingsValuePreference;
import com.termux.privileged.PrivilegedPolicyStore;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSettings;

import java.util.Collections;

/** AI › Experimental. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantExperimentalPageTest {
    private final Context context = ApplicationProvider.getApplicationContext();

    private PreferenceFragmentCompat open() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class,
            SettingsActivity.createFragmentIntent(context, AssistantExperimentalFragment.class, R.string.assistant_experimental_title)).create().start().resume().get();
        activity.getSupportFragmentManager().executePendingTransactions();
        return (PreferenceFragmentCompat) activity.getSupportFragmentManager().findFragmentById(R.id.settings);
    }

    private static boolean shown(PreferenceFragmentCompat page, String key) {
        androidx.preference.Preference row = page.findPreference(key);
        return row != null && row.isVisible();
    }

    @Test
    public void phoneControlStartsOffAndSaysWhatItNeedsOnceItIsOn() {
        ShadowSettings.setCanDrawOverlays(false);
        PreferenceFragmentCompat page = open();
        SwitchPreferenceCompat phone = java.util.Objects.requireNonNull(page.findPreference("assistant_phone_control"));
        assertFalse(phone.isChecked());
        for (String key : new String[] {"assistant_phone_lane", "assistant_phone_overlay", "assistant_phone_closed"}) assertFalse(key, shown(page, key));

        assertTrue(phone.callChangeListener(true));
        assertTrue(new PhoneSettings(context).isOn());
        for (String key : new String[] {"assistant_phone_lane", "assistant_phone_overlay", "assistant_phone_closed"}) assertTrue(key, shown(page, key));

        assertTrue(phone.callChangeListener(false));
        assertFalse(new PhoneSettings(context).isOn());
        assertFalse(shown(page, "assistant_phone_closed"));
    }

    @Test
    public void whatIsThereIsNotAskedForAndTheUsersAppsAreCounted() {
        ShadowSettings.setCanDrawOverlays(true);
        new PhoneSettings(context).setOn(true);
        new PhoneSettings(context).setClosed(Collections.singleton("org.mine"));
        PreferenceFragmentCompat page = open();
        assertFalse(shown(page, "assistant_phone_overlay"));
        SettingsValuePreference closed = java.util.Objects.requireNonNull(page.findPreference("assistant_phone_closed"));
        assertEquals("1", String.valueOf(closed.getValue()));
    }

    @Test
    public void theSandboxStartsOffAndIsOfferedOnceItIsOn() {
        SwitchPreferenceCompat sandbox = java.util.Objects.requireNonNull(open().findPreference("assistant_sandbox"));
        assertFalse(sandbox.isChecked());
        assertTrue(sandbox.callChangeListener(true));
        assertTrue(new com.termux.app.assistant.AssistantSandbox(context).isOn());
        assertTrue(open().<SwitchPreferenceCompat>findPreference("assistant_sandbox").isChecked());
    }

    @Test
    public void otherAgentsStartOffAndSayWhichThereAre() {
        PreferenceFragmentCompat page = open();
        SwitchPreferenceCompat agents = java.util.Objects.requireNonNull(page.findPreference("assistant_agents"));
        assertFalse(agents.isChecked());
        assertFalse(shown(page, "assistant_agents_installed"));
        assertTrue(agents.callChangeListener(true));
        assertTrue(new com.termux.app.assistant.OtherAgentSettings(context).isOn());
        page = open();
        assertTrue(page.<SwitchPreferenceCompat>findPreference("assistant_agents").isChecked());
        assertTrue(shown(page, "assistant_agents_installed"));
        androidx.preference.Preference there = java.util.Objects.requireNonNull(page.findPreference("assistant_agents_installed"));
        assertEquals("None", String.valueOf(there.getSummary()));
    }

    /** Here there is no store that has it, as in the editions it is not built for. */
    @Test
    public void theBrowserStartsOffAndIsNotOfferedWhereItCannotBeHad() {
        PreferenceFragmentCompat page = open();
        assertFalse(shown(page, "assistant_web_category"));
        SwitchPreferenceCompat web = java.util.Objects.requireNonNull(page.findPreference("assistant_web"));
        assertFalse(web.isChecked());
        assertEquals("the size of the download is said before it is wanted", "The Assistant can open and use web pages. Needs a 194 MB download.", String.valueOf(web.getSummary()));
        assertFalse(shown(page, "assistant_web_install"));
        assertTrue(web.callChangeListener(true));
        assertTrue(new com.termux.app.assistant.web.WebSettings(context).isOn());
        assertTrue(shown(page, "assistant_web_install"));
        assertTrue(open().<SwitchPreferenceCompat>findPreference("assistant_web").isChecked());
    }

    /** Someone who switched the tools of that process off gets it for this, and not those tools back. */
    @Test
    public void theHelpersOwnSwitchStaysAsItWas() {
        PrivilegedPolicyStore.setLaneEnabled(context, false);
        assertFalse(PrivilegedPolicyStore.isLaneWanted(context));
        new PhoneSettings(context).setOn(true);
        assertEquals(PrivilegedPolicyStore.isMasterEnabled(context), PrivilegedPolicyStore.isLaneWanted(context));
        assertFalse(PrivilegedPolicyStore.isLaneEnabled(context));
    }
}
