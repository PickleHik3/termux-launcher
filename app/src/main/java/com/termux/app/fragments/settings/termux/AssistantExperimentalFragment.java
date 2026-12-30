package com.termux.app.fragments.settings.termux;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.fragment.app.Fragment;
import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.assistant.AssistantSandbox;
import com.termux.app.assistant.AssistantWeb;
import com.termux.app.assistant.OtherAgentSettings;
import com.termux.app.assistant.phone.PhoneSettings;
import com.termux.app.assistant.web.WebSettings;
import com.termux.app.fragments.settings.MaterialPreferenceFragment;
import com.termux.app.fragments.settings.RegistryPreferenceDataStore;
import com.termux.app.fragments.settings.SettingsLayoutUtils;
import com.termux.app.fragments.settings.SettingsValuePreference;
import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;
import com.termux.privileged.PrivilegedPolicyStore;
import com.termux.privileged.lane.PrivilegedLaneBinding;

import java.util.List;

/**
 * Settings › AI › Experimental. The one place its switches are changed: none is a launcher setting, which commands and
 * the Assistant could change.
 */
@Keep
public class AssistantExperimentalFragment extends MaterialPreferenceFragment {
    private static final String KEY_PHONE = "assistant_phone_control", KEY_LANE = "assistant_phone_lane",
        KEY_OVERLAY = "assistant_phone_overlay", KEY_CLOSED = "assistant_phone_closed", KEY_SANDBOX = "assistant_sandbox",
        KEY_AGENTS = "assistant_agents", KEY_INSTALLED = "assistant_agents_installed", KEY_WEB = "assistant_web", KEY_WEB_CATEGORY = "assistant_web_category", KEY_WEB_INSTALL = "assistant_web_install";

    private boolean shownInstalling;
    /** An install that began or ended shows at once; not every line it writes. */
    private final InstallRun.Listener installs = () -> {
        Context context = getContext();
        if (context != null && installing(context) != shownInstalling) showWeb(new WebSettings(context).isOn());
    };

    @Override
    protected boolean wantsSectionChips() {
        return false;
    }

    @Override
    public void onCreatePreferences(@Nullable Bundle savedInstanceState, @Nullable String rootKey) {
        Context context = getContext();
        if (context == null) return;
        RegistryPreferenceDataStore store = RegistryPreferenceDataStore.forDevice(context, RegistryPreferenceDataStore.ignoringUnknownKeys());
        getPreferenceManager().setPreferenceDataStore(store);
        setPreferencesFromResource(R.xml.assistant_experimental_preferences, rootKey);
        SwitchPreferenceCompat phone = findPreference(KEY_PHONE);
        if (phone != null) phone.setOnPreferenceChangeListener((row, on) -> {
            boolean runs = PrivilegedPolicyStore.isLaneWanted(row.getContext());
            new PhoneSettings(row.getContext()).setOn(Boolean.TRUE.equals(on));
            // Its process runs for this too, or no longer. One that stays is left alone: programs may run in it.
            if (runs != PrivilegedPolicyStore.isLaneWanted(row.getContext())) PrivilegedLaneBinding.getInstance().applyPolicy();
            showPhone(Boolean.TRUE.equals(on));
            return true;
        });
        SwitchPreferenceCompat agents = findPreference(KEY_AGENTS);
        if (agents != null) agents.setOnPreferenceChangeListener((row, on) -> {
            new OtherAgentSettings(row.getContext()).setOn(Boolean.TRUE.equals(on));
            showAgents(Boolean.TRUE.equals(on));
            return true;
        });
        SwitchPreferenceCompat sandbox = findPreference(KEY_SANDBOX);
        if (sandbox != null) sandbox.setOnPreferenceChangeListener((row, on) -> {
            new AssistantSandbox(row.getContext()).setOn(Boolean.TRUE.equals(on));
            return true;
        });
        SwitchPreferenceCompat web = findPreference(KEY_WEB);
        if (web != null) web.setOnPreferenceChangeListener((row, on) -> {
            new WebSettings(row.getContext()).setOn(Boolean.TRUE.equals(on));
            showWeb(Boolean.TRUE.equals(on));
            return true;
        });
        Preference install = findPreference(KEY_WEB_INSTALL);
        if (install != null) install.setOnPreferenceClickListener(row -> {
            if (installing(row.getContext())) InstallRunFragment.open(requireActivity());
            else InstallRunFragment.run(requireActivity(), AssistantWeb.install());
            return true;
        });
        opens(KEY_LANE, PrivilegedAccessPreferencesFragment.class, R.string.termux_privileged_access_preferences_title);
        opens(KEY_CLOSED, AssistantPhoneAppsFragment.class, R.string.assistant_phone_closed);
        Preference overlay = findPreference(KEY_OVERLAY);
        if (overlay != null) overlay.setOnPreferenceClickListener(row -> {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + row.getContext().getPackageName())));
            } catch (ActivityNotFoundException e) {
                // A phone without that page has no such right to give.
            }
            return true;
        });
        SettingsLayoutUtils.applyScreenLayout(this);
        store.bind(getPreferenceScreen());
    }

    private void opens(@NonNull String key, @NonNull Class<? extends Fragment> page, @StringRes int title) {
        Preference row = findPreference(key);
        if (row != null) row.setOnPreferenceClickListener(tapped -> {
            if (getActivity() instanceof SettingsActivity) ((SettingsActivity) getActivity()).openScreen(page, title, null);
            return true;
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        Activity activity = getActivity();
        if (activity == null) return;
        activity.setTitle(R.string.assistant_experimental_title);
        boolean on = new PhoneSettings(activity).isOn();
        SwitchPreferenceCompat phone = findPreference(KEY_PHONE);
        if (phone != null) phone.setChecked(on);
        SwitchPreferenceCompat sandbox = findPreference(KEY_SANDBOX);
        if (sandbox != null) sandbox.setChecked(new AssistantSandbox(activity).isOn());
        showPhone(on);
        boolean gives = new OtherAgentSettings(activity).isOn();
        SwitchPreferenceCompat agents = findPreference(KEY_AGENTS);
        if (agents != null) agents.setChecked(gives);
        showAgents(gives);
        boolean browses = new WebSettings(activity).isOn();
        SwitchPreferenceCompat web = findPreference(KEY_WEB);
        if (web != null) web.setChecked(browses);
        showWeb(browses);
        InstallRun.get(activity).addListener(installs);
    }

    @Override
    public void onPause() {
        Context context = getContext();
        if (context != null) InstallRun.get(context).removeListener(installs);
        super.onPause();
    }

    private static boolean installing(@NonNull Context context) {
        return InstallRun.get(context).holdsKind(InstallJob.Kind.BROWSER);
    }

    /** Where it can be had at all; and its download, once it is on and needs one. */
    private void showWeb(boolean on) {
        Context context = getContext();
        if (context == null) return;
        shownInstalling = installing(context);
        boolean there = AssistantWeb.isInstalled(), ready = AssistantWeb.isReady() && !shownInstalling;
        visible(KEY_WEB_CATEGORY, there || AssistantWeb.canInstall(context));
        Preference web = findPreference(KEY_WEB), install = findPreference(KEY_WEB_INSTALL);
        if (web != null) web.setSummary(there ? R.string.assistant_web_line_there : R.string.assistant_web_line);
        visible(KEY_WEB_INSTALL, on && !ready);
        if (install == null) return;
        install.setTitle(shownInstalling ? R.string.settings_x11_desktop_installing : there ? R.string.assistant_web_update : R.string.assistant_web_install);
        install.setSummary(shownInstalling || there ? null : getString(R.string.assistant_web_install_line));
    }

    /** Which of them there are to give work to, once it is on. */
    private void showAgents(boolean on) {
        visible(KEY_INSTALLED, on);
        Preference row = findPreference(KEY_INSTALLED);
        if (row == null || !on) return;
        List<String> there = OtherAgentSettings.installed();
        row.setSummary(there.isEmpty() ? getString(R.string.assistant_agents_none) : String.join(", ", there));
    }

    /** What it still needs, and what it may not use, once it is on. */
    private void showPhone(boolean on) {
        Context context = getContext();
        if (context == null) return;
        visible(KEY_LANE, on && !PrivilegedLaneBinding.getInstance().isReachable());
        visible(KEY_OVERLAY, on && !Settings.canDrawOverlays(context));
        visible(KEY_CLOSED, on);
        SettingsValuePreference closed = findPreference(KEY_CLOSED);
        int count = new PhoneSettings(context).closed().size();
        if (closed != null) closed.setValue(count == 0 ? getString(R.string.assistant_phone_closed_none) : String.valueOf(count), false);
    }

    private void visible(@NonNull String key, boolean visible) {
        Preference row = findPreference(key);
        if (row != null) row.setVisible(visible);
    }
}
