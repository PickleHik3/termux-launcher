package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.os.Bundle;

import androidx.annotation.Keep;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.SwitchPreferenceCompat;

import com.termux.R;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiRemoteSettings;
import com.termux.app.fragments.settings.MaterialPreferenceFragment;
import com.termux.app.fragments.settings.RegistryPreferenceDataStore;
import com.termux.app.fragments.settings.SettingsLayoutUtils;
import com.termux.app.fragments.settings.trmx.TrmxSettings;

/**
 * Settings › AI › Assistant: everything that is the Assistant's alone. Whether it has a page
 * (the AI page switch, which is here only), what it runs on ({@link TaiRunsOn}), what it may do,
 * what it uses, how it answers, and what it keeps. What it may do, what it uses and how it answers apply while an online model answers as an agent
 * ({@link AssistantAgentRows}), and show only then.
 */
@Keep
public class AssistantPreferencesFragment extends MaterialPreferenceFragment {

    private static final String KEY_PAGE = "terl_ai_page";
    private static final String KEY_HOME_OFF = "assistant_home_off";
    private static final String KEY_NOTIFICATIONS = "tai_remote_notifications";

    @Nullable private TaiRunsOn runsOn;

    /** A handful of rows under plain headings: nothing to jump between. */
    @Override
    protected boolean wantsSectionChips() {
        return false;
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        Context context = getContext();
        if (context == null) return;
        RegistryPreferenceDataStore store = RegistryPreferenceDataStore.forDevice(context,
            RegistryPreferenceDataStore.ignoringUnknownKeys());
        getPreferenceManager().setPreferenceDataStore(store);
        setPreferencesFromResource(R.xml.assistant_preferences, rootKey);
        PreferenceCategory first = findPreference("assistant_page_category");
        if (first != null) {
            Preference line = TrmxSettings.homeOffLine(context, KEY_HOME_OFF, this::refresh);
            line.setOrder(-1);
            line.setVisible(false);
            first.addPreference(line);
        }
        SettingsLayoutUtils.applyScreenLayout(this);
        runsOn = new TaiRunsOn(this, TaiFunction.ASSISTANT, this::refresh);
        SwitchPreferenceCompat notifications = findPreference(KEY_NOTIFICATIONS);
        if (notifications != null) notifications.setOnPreferenceChangeListener((row, on) -> {
            new TaiRemoteSettings(context).setSendsNotifications(Boolean.TRUE.equals(on));
            return true;
        });
        AssistantAgentRows.bind(this, store);
        store.bind(getPreferenceScreen());
        AssistantAgentRows.refresh(this);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() != null) getActivity().setTitle(R.string.tai_fn_name_assistant);
        refresh();
        if (runsOn != null) runsOn.refresh();
    }

    /** The rows an online model brings, and what they say, as they stand now. */
    private void refresh() {
        Context context = getContext();
        if (context == null) return;
        AssistantAgentRows.refresh(this);
        // Use as Terminal only has no Home for the page to stand beside: the switch gives way to the
        // line Settings › Home shows, whose Change turns Home on.
        boolean homeOff = TrmxSettings.homeIsOff(context);
        Preference page = findPreference(KEY_PAGE);
        if (page != null) page.setVisible(!homeOff);
        Preference homeOffLine = findPreference(KEY_HOME_OFF);
        if (homeOffLine != null) homeOffLine.setVisible(homeOff);
        TaiRemoteSettings remote = new TaiRemoteSettings(context);
        SwitchPreferenceCompat notifications = findPreference(KEY_NOTIFICATIONS);
        if (notifications != null) {
            notifications.setChecked(Boolean.TRUE.equals(remote.sendsNotifications()));
            notifications.setSummary(getString(R.string.tai_remote_notifications_summary, remote.serviceName()));
        }
    }
}
