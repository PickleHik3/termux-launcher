package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.SwitchPreferenceCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.ai.ModelAvailability;
import com.termux.ai.TaiFeaturePlans;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiRemoteSettings;
import com.termux.app.assistant.AssistantChatStore;
import com.termux.app.assistant.AssistantEngine;
import com.termux.app.fragments.settings.MaterialPreferenceFragment;
import com.termux.app.fragments.settings.RegistryPreferenceDataStore;
import com.termux.app.fragments.settings.SettingsLayoutUtils;
import com.termux.app.fragments.settings.trmx.TrmxSettings;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Settings › AI features › Assistant: everything that is the Assistant's alone. Whether it has a page
 * (the setting Settings › Home also shows), the model it runs on, what it may do, how it answers, and
 * its chats. What it may do and how it answers apply while an online model answers as an agent
 * ({@link AssistantAgentRows}), and show only then.
 */
@Keep
public class AssistantPreferencesFragment extends MaterialPreferenceFragment {

    private static final String KEY_PAGE = "terl_ai_page";
    private static final String KEY_HOME_OFF = "assistant_home_off";
    private static final String KEY_MODEL = "assistant_model";
    private static final String KEY_NOTIFICATIONS = "tai_remote_notifications";
    private static final String KEY_DELETE_CHATS = "tai_delete_all_chats";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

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
        Preference model = findPreference(KEY_MODEL);
        if (model != null) model.setOnPreferenceClickListener(row -> {
            TaiFunctionPickerSheet.show(this, TaiFunction.ASSISTANT, changed -> refresh());
            return true;
        });
        SwitchPreferenceCompat notifications = findPreference(KEY_NOTIFICATIONS);
        if (notifications != null) notifications.setOnPreferenceChangeListener((row, on) -> {
            new TaiRemoteSettings(context).setSendsNotifications(Boolean.TRUE.equals(on));
            return true;
        });
        Preference chats = findPreference(KEY_DELETE_CHATS);
        if (chats != null) chats.setOnPreferenceClickListener(row -> {
            confirmDeleteAllChats();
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
    }

    @Override
    public void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    /** The model row, the chat count and the rows an online model brings, as they stand now. */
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
        Context app = context.getApplicationContext();
        if (worker.isShutdown()) return;
        worker.execute(() -> {
            String runsOn = TaiFunctionRows.summary(TaiFeaturePlans.forContext(app).plan(TaiFunction.ASSISTANT),
                new TaiFunctionLabels(app, ModelAvailability.get(app).models()));
            int chats = AssistantChatStore.getInstance(app).listChats(null).size();
            handler.post(() -> {
                if (!isAdded()) return;
                Preference model = findPreference(KEY_MODEL);
                if (model != null) model.setSummary(runsOn);
                showChatCount(chats);
            });
        });
    }

    private void showChatCount(int count) {
        Preference row = findPreference(KEY_DELETE_CHATS);
        if (!isAdded() || row == null) return;
        row.setEnabled(count > 0);
        row.setSummary(count > 0
            ? getResources().getQuantityString(R.plurals.tai_chats_on_phone, count, count)
            : getString(R.string.tai_chats_none));
    }

    /** Sheet 05.6: confirm, then delete; no snackbar and no undo. */
    private void confirmDeleteAllChats() {
        Context context = getContext();
        if (context == null || worker.isShutdown()) return;
        Context app = context.getApplicationContext();
        worker.execute(() -> {
            int count = AssistantChatStore.getInstance(app).listChats(null).size();
            handler.post(() -> {
                Context now = getContext();
                if (!isAdded() || now == null || count <= 0) return;
                new MaterialAlertDialogBuilder(now)
                    .setTitle(R.string.tai_delete_all_chats_dialog_title)
                    .setMessage(getResources().getQuantityString(
                        R.plurals.tai_delete_all_chats_dialog_message, count, count))
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.tai_delete_all_chats_confirm, (d, w) -> {
                        AssistantEngine.getInstance(app).deleteAllChats();
                        showChatCount(0);
                    })
                    .show();
            });
        });
    }
}
