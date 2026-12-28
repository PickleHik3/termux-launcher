package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.fragment.app.Fragment;
import androidx.preference.Preference;

import com.termux.R;
import com.termux.ai.ModelAvailability;
import com.termux.ai.TaiDownloadHub;
import com.termux.ai.TaiFeaturePlan;
import com.termux.ai.TaiFeaturePlans;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiFunctionModels;
import com.termux.ai.TaiManager;
import com.termux.ai.TaiModelStore;
import com.termux.ai.TaiRemoteSettings;
import com.termux.ai.TaiSettings;
import com.termux.ai.TaiSpeechModels;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.MaterialPreferenceFragment;
import com.termux.app.fragments.settings.RegistryPreferenceDataStore;
import com.termux.app.fragments.settings.SegmentedPillPreference;
import com.termux.app.fragments.settings.SettingsLayoutUtils;
import com.termux.app.fragments.settings.SettingsValuePreference;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Settings › AI features, two questions on one page: where answers come from (the online model, the
 * models on this phone, which goes first) and what uses them (one row per feature, saying where it
 * runs now). The rest is under More. Nothing secret is shown here; the pages that show a key or
 * the endpoint keep themselves out of screenshots.
 */
@Keep
public class TaiPreferencesFragment extends MaterialPreferenceFragment implements TaiDownloadHub.Listener {

    private static final String KEY_ONLINE = "tai_remote_provider";
    private static final String KEY_LOCAL = "tai_model_centre";
    private static final String KEY_USE_FIRST = "tai_remote_routing_row";

    /** The page is short, and its two questions are read together. */
    @Override
    protected boolean wantsSectionChips() {
        return false;
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    /** Models on this phone for the Local model row; re-read only when a download changes status. */
    private int installedCount = -1;
    @NonNull private String downloadStatuses = "";
    @NonNull private TaiModelCentreRows.Summary downloads = TaiModelCentreRows.summarize(new ArrayList<>());
    /** The model on this phone the Assistant uses, for the Local model row. */
    @Nullable private String localModel;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        Context context = getContext();
        if (context == null)
            return;
        // The Assistant's rows are the only ones that save themselves.
        RegistryPreferenceDataStore store = RegistryPreferenceDataStore.forDevice(context,
            RegistryPreferenceDataStore.ignoringUnknownKeys());
        getPreferenceManager().setPreferenceDataStore(store);
        setPreferencesFromResource(R.xml.termux_ai_preferences, rootKey);
        SettingsLayoutUtils.applyScreenLayout(this);
        openOnClick(KEY_ONLINE, TaiRemotePreferencesFragment.class, R.string.tai_remote_screen_title, null);
        onClick(KEY_LOCAL, () -> TaiModelCentreFragment.open(getActivity(),
            installedCount == 0 ? TaiModelCentreFragment.SEGMENT_GET : TaiModelCentreFragment.SEGMENT_INSTALLED));
        SegmentedPillPreference useFirst = findPreference(KEY_USE_FIRST);
        if (useFirst != null) useFirst.setOnPreferenceChangeListener((preference, value) -> {
            new TaiRemoteSettings(context).setRouting(String.valueOf(value));
            // The change is stored; what runs where follows it.
            handler.post(() -> refreshFeatures(context));
            return true;
        });

        pickOnClick("tai_feature_assistant", TaiFunction.ASSISTANT);
        openOnClick("tai_voice_input", KeyboardVoicePreferencesFragment.class,
            R.string.settings_keyboard_sub_voice_title, null);
        openOnClick("tai_feature_tidy_dictation", KeyboardVoicePreferencesFragment.class,
            R.string.settings_keyboard_sub_voice_title, "keyboard_voice_polish");
        openOnClick("tai_read_aloud", ReadAloudPreferencesFragment.class, R.string.read_aloud_title, null);
        pickOnClick("tai_feature_app_categories", TaiFunction.APP_CATEGORIES);
        pickOnClick("tai_feature_dawn_notes", TaiFunction.EMBEDDINGS);

        configureBenchmarkRow();
        openOnClick("tai_local_api", TaiApiPreferencesFragment.class, R.string.termux_ai_local_api_title, null);
        openOnClick("tai_advanced", TaiAdvancedPreferencesFragment.class, R.string.termux_ai_zone_advanced_title, null);
        onClick("tai_delete_all_chats", this::confirmDeleteAllChats);
        AssistantAgentRows.bind(this, store);
        store.bind(getPreferenceScreen());
        AssistantAgentRows.refresh(this);
    }

    private void onClick(@NonNull String key, @NonNull Runnable action) {
        Preference row = findPreference(key);
        if (row == null) return;
        row.setOnPreferenceClickListener(preference -> {
            action.run();
            return true;
        });
    }

    /** Opens {@code page}, brought to {@code scrollToKey}'s row when there is one. */
    private void openOnClick(@NonNull String key, @NonNull Class<? extends Fragment> page, @StringRes int titleRes,
                             @Nullable String scrollToKey) {
        onClick(key, () -> {
            if (!(getActivity() instanceof SettingsActivity)) return;
            Bundle args = null;
            if (scrollToKey != null) {
                args = new Bundle();
                args.putString(SettingsActivity.EXTRA_SCROLL_TO_KEY, scrollToKey);
            }
            ((SettingsActivity) getActivity()).openScreen(page, titleRes, args);
        });
    }

    private void pickOnClick(@NonNull String key, @NonNull TaiFunction feature) {
        onClick(key, () -> TaiFunctionPickerSheet.show(this, feature, changed -> {
            Context context = getContext();
            if (context != null) refreshFeatures(context);
        }));
    }

    @Override
    public void onStart() {
        super.onStart();
        Context context = getContext();
        // The Local model row's summary and progress line follow the hub's pushes; no polling.
        if (context != null) TaiDownloadHub.get(context).addListener(this);
    }

    @Override
    public void onStop() {
        Context context = getContext();
        if (context != null) TaiDownloadHub.get(context).removeListener(this);
        super.onStop();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() != null) getActivity().setTitle(R.string.trmx_settings_group_ai);
        Context context = getContext();
        if (context == null) return;
        refreshOnline(context);
        refreshFeatures(context);
        refreshBenchmarkRow(context);
        refreshChatsRow(context);
        AssistantAgentRows.refresh(this);
    }

    @Override
    public void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private void runInBackground(@NonNull Runnable task) {
        if (!worker.isShutdown()) worker.execute(task);
    }

    // ---------------------------------------------------------------- where answers come from

    /** "Groq · gpt-oss-120b" once an online model is set up, and only then a choice of which goes first. */
    private void refreshOnline(@NonNull Context context) {
        String online = TaiRemotePreferencesFragment.rowSummary(context);
        Preference row = findPreference(KEY_ONLINE);
        if (row != null) row.setSummary(online != null ? online : getString(R.string.tai_remote_row_summary_off));
        SegmentedPillPreference useFirst = findPreference(KEY_USE_FIRST);
        if (useFirst == null) return;
        useFirst.setVisible(online != null);
        useFirst.showValue(new TaiRemoteSettings(context).routing());
    }

    /** Keeps the Local model row's downloads and progress line current. */
    @Override
    public void onDownloadsChanged(@NonNull List<TaiDownloadHub.Snapshot> now) {
        Context context = getContext();
        if (context == null) return;
        StringBuilder statuses = new StringBuilder();
        List<TaiModelCentreRows.Input> inputs = new ArrayList<>(now.size());
        for (TaiDownloadHub.Snapshot item : now) {
            inputs.add(TaiModelCentreRows.Input.of(item));
            statuses.append(item.id).append('=').append(item.status).append(';');
        }
        downloads = TaiModelCentreRows.summarize(inputs);
        // A finished download changes what is installed and may change what a feature runs on; a
        // progress tick does not, so the store is read only when some status moved.
        if (installedCount < 0 || !statuses.toString().equals(downloadStatuses)) {
            boolean first = installedCount < 0;
            installedCount = new TaiModelStore(context).getInstalledUserModels().size();
            downloadStatuses = statuses.toString();
            if (!first) refreshFeatures(context);
        }
        showLocal();
    }

    /** "Gemma 4 E2B · 2 models · 1 downloading". */
    private void showLocal() {
        TaiModelCentreRowPreference row = findPreference(KEY_LOCAL);
        if (row == null || installedCount < 0) return;
        List<String> parts = new ArrayList<>();
        if (localModel != null) parts.add(localModel);
        parts.add(installedCount == 0 ? getString(R.string.tai_local_none)
            : getResources().getQuantityString(R.plurals.tai_local_count, installedCount, installedCount));
        if (downloads.downloading > 0) parts.add(getString(R.string.tai_local_downloading, downloads.downloading));
        else if (downloads.paused > 0) parts.add(getString(R.string.tai_local_paused, downloads.paused));
        String text = TextUtils.join(" · ", parts);
        if (!TextUtils.equals(text, row.getSummary())) row.setSummary(text);
        row.setProgress(downloads.downloading > 0, downloads.progress);
    }

    // ---------------------------------------------------------------- what uses it

    /** Each feature's row says where it runs now; read off the main thread, from the plan a load would use. */
    private void refreshFeatures(@NonNull Context context) {
        Context app = context.getApplicationContext();
        runInBackground(() -> {
            TaiFunctionModels models = TaiFunctionModels.forContext(app);
            TaiFeaturePlans plans = TaiFeaturePlans.forContext(app, models);
            Map<TaiFunction, String> values = new EnumMap<>(TaiFunction.class);
            for (TaiFunction feature : TaiFunctionRows.ROW_FUNCTIONS) {
                values.put(feature, app.getString(answer(TaiFunctionRows.runsOn(plans.plan(feature)))));
            }
            TermuxAppSharedPreferences keyboard = TermuxAppSharedPreferences.build(app, true);
            if (keyboard != null && !keyboard.isInAppKeyboardVoiceOnDevice()
                && (keyboard.isInAppKeyboardVoiceEngineChosen() || TaiSpeechModels.resolveActive(app) == null)) {
                // Android's own speech engine: no model of the launcher's.
                values.put(TaiFunction.VOICE_TYPING, app.getString(R.string.tai_answer_android));
            }
            if (keyboard != null && !keyboard.isInAppKeyboardVoicePolishEnabled()) {
                values.put(TaiFunction.TIDY_DICTATION, app.getString(R.string.tai_fn_off));
            }
            TaiFeaturePlan assistant = plans.plan(TaiFunction.ASSISTANT);
            String local = TaiFunctionRows.runsOn(assistant) != TaiFunctionRows.RunsOn.LOCAL ? null
                : new TaiFunctionLabels(app, ModelAvailability.get(app).models()).modelName(assistant.requestModel());
            handler.post(() -> {
                if (!isAdded()) return;
                showValue("tai_feature_assistant", values.get(TaiFunction.ASSISTANT));
                showValue("tai_voice_input", values.get(TaiFunction.VOICE_TYPING));
                showValue("tai_feature_tidy_dictation", values.get(TaiFunction.TIDY_DICTATION));
                showValue("tai_read_aloud", values.get(TaiFunction.READ_ALOUD));
                showValue("tai_feature_app_categories", values.get(TaiFunction.APP_CATEGORIES));
                showValue("tai_feature_dawn_notes", values.get(TaiFunction.EMBEDDINGS));
                localModel = local;
                showLocal();
            });
        });
    }

    private void showValue(@NonNull String key, @Nullable String value) {
        SettingsValuePreference row = findPreference(key);
        if (row != null) row.setValue(value);
    }

    @StringRes
    private static int answer(@NonNull TaiFunctionRows.RunsOn runsOn) {
        switch (runsOn) {
            case LOCAL: return R.string.tai_answer_local;
            case ONLINE: return R.string.tai_answer_online;
            case RULES: return R.string.tai_fn_rules_only;
            case OFF: return R.string.tai_fn_off;
            default: return R.string.tai_answer_not_set;
        }
    }

    // ---------------------------------------------------------------- more

    private void configureBenchmarkRow() {
        Preference row = findPreference("tai_benchmark");
        if (row == null) return;
        row.setOnPreferenceClickListener(preference -> {
            TaiBenchHomeFragment.open(getActivity(), null);
            return true;
        });
    }

    /**
     * Reads the last run and the fastest ranked speed off the main thread and, when there is a
     * result to show, appends it to the Benchmark row's summary. Cheap enough for {@link #onResume};
     * left at the plain summary otherwise.
     */
    private void refreshBenchmarkRow(@NonNull Context context) {
        Preference row = findPreference("tai_benchmark");
        if (row == null) return;
        Context appContext = context.getApplicationContext();
        runInBackground(() -> {
            JSONObject benchmarks;
            try {
                benchmarks = TaiManager.getInstance(appContext).benchHost().benchmarks();
            } catch (JSONException | RuntimeException e) {
                benchmarks = null;
            }
            TaiBenchLeaderboard.Board board = TaiBenchLeaderboard.read(benchmarks, TaiBenchHomeFragment.versions());
            double bestTps = board.bestTps();
            long lastRunMs = board.lastRunMs;
            handler.post(() -> {
                if (!isAdded()) return;
                Preference current = findPreference("tai_benchmark");
                if (current == null) return;
                if (bestTps > 0.0 && lastRunMs > 0L) {
                    current.setSummary(getString(R.string.tai_bench_pref_summary_run,
                        TaiBenchLeaderboard.formatTpsValue(bestTps), TaiBenchViews.ago(lastRunMs)));
                } else {
                    current.setSummary(R.string.tai_bench_pref_summary);
                }
            });
        });
    }

    /** Reads the chat count off the main thread and writes it to the Delete all chats row. */
    private void refreshChatsRow(@NonNull Context context) {
        final Context app = context.getApplicationContext();
        new Thread(() -> {
            int count = com.termux.app.assistant.AssistantChatStore.getInstance(app)
                .listChats(null).size();
            handler.post(() -> showChatCount(count));
        }, "ChatCount").start();
    }

    private void showChatCount(int count) {
        Preference row = findPreference("tai_delete_all_chats");
        if (!isAdded() || row == null) return;
        row.setEnabled(count > 0);
        row.setSummary(count > 0
            ? getResources().getQuantityString(R.plurals.tai_chats_on_phone, count, count)
            : getString(R.string.tai_chats_none));
    }

    /** Sheet 05.6: confirm, then delete; no snackbar and no undo. */
    private void confirmDeleteAllChats() {
        Context context = getContext();
        if (context == null) return;
        final Context app = context.getApplicationContext();
        new Thread(() -> {
            int count = com.termux.app.assistant.AssistantChatStore.getInstance(app)
                .listChats(null).size();
            handler.post(() -> {
                Context now = getContext();
                if (!isAdded() || now == null || count <= 0) return;
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(now)
                    .setTitle(R.string.tai_delete_all_chats_dialog_title)
                    .setMessage(getResources().getQuantityString(
                        R.plurals.tai_delete_all_chats_dialog_message, count, count))
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.tai_delete_all_chats_confirm, (d, w) -> {
                        com.termux.app.assistant.AssistantEngine.getInstance(app).deleteAllChats();
                        showChatCount(0);
                    })
                    .show();
            });
        }, "ChatCount").start();
    }
}
