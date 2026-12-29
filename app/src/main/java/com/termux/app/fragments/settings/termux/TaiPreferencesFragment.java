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
import com.termux.ai.TaiDownloadHub;
import com.termux.ai.TaiFeaturePlans;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiFunctionModels;
import com.termux.ai.TaiModelSpec;
import com.termux.ai.TaiModelStore;
import com.termux.ai.TaiRemoteSettings;
import com.termux.ai.TaiSpeechModels;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.MaterialPreferenceFragment;
import com.termux.app.fragments.settings.SegmentedPillPreference;
import com.termux.app.fragments.settings.SettingsLayoutUtils;
import com.termux.app.fragments.settings.SettingsRowRing;
import com.termux.app.fragments.settings.SettingsValuePreference;
import com.termux.app.fragments.settings.trmx.TrmxSettings;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Settings › AI features, the hub: what it can do (one row per feature, saying what you get and where
 * it runs now), the models it runs on (the online one and those on this phone, by name, and which
 * goes first), and Advanced. A feature's own settings are on its page. Nothing secret is shown here;
 * the pages that show a key or the endpoint keep themselves out of screenshots.
 */
@Keep
public class TaiPreferencesFragment extends MaterialPreferenceFragment implements TaiDownloadHub.Listener {

    private static final String KEY_ONLINE = "tai_remote_provider";
    private static final String KEY_LOCAL = "tai_model_centre";
    private static final String KEY_USE_FIRST = "tai_remote_routing_row";

    /** The page is short, and its lists are read together. */
    @Override
    protected boolean wantsSectionChips() {
        return false;
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    /**
     * Whether Use first had something to decide when the models were last read
     * ({@link TaiFunctionRows#bothCanAnswer}); kept across visits so the row is there as the page opens.
     */
    private static volatile boolean sBothCanAnswer;
    /** Models on this phone for the Local model row; re-read only when a download changes status. */
    private int installedCount = -1;
    @NonNull private List<String> installedNames = new ArrayList<>();
    @NonNull private String downloadStatuses = "";
    @NonNull private TaiModelCentreRows.Summary downloads = TaiModelCentreRows.summarize(new ArrayList<>());
    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        Context context = getContext();
        if (context == null)
            return;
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

        openOnClick("tai_feature_assistant", AssistantPreferencesFragment.class, R.string.tai_fn_name_assistant, null);
        openOnClick("tai_voice_input", KeyboardVoicePreferencesFragment.class,
            R.string.settings_keyboard_sub_voice_title, null);
        openOnClick("tai_feature_tidy_dictation", KeyboardVoicePreferencesFragment.class,
            R.string.settings_keyboard_sub_voice_title, "keyboard_voice_polish");
        openOnClick("tai_read_aloud", ReadAloudPreferencesFragment.class, R.string.read_aloud_title, null);
        pickOnClick("tai_feature_app_categories", TaiFunction.APP_CATEGORIES);
        pickOnClick("tai_feature_dawn_notes", TaiFunction.EMBEDDINGS);

        openOnClick("tai_advanced", TaiAdvancedPreferencesFragment.class, R.string.termux_ai_zone_advanced_title, null);
        // Before the page's view is made: a search hit on Use first must find it hidden while it is, so
        // that the ring waits for the read that shows it.
        refreshOnline(context);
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
        // A model imported from a file leaves no download behind: read what is installed again.
        installedCount = -1;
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
    }

    @Override
    public void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private void runInBackground(@NonNull Runnable task) {
        if (!worker.isShutdown()) worker.execute(task);
    }

    // ---------------------------------------------------------------- models

    /** "Groq · gpt-oss-120b" once an online model is set up; {@link #refreshFeatures} shows Use first. */
    private void refreshOnline(@NonNull Context context) {
        String online = TaiRemotePreferencesFragment.rowSummary(context);
        Preference row = findPreference(KEY_ONLINE);
        if (row != null) row.setSummary(online != null ? online : getString(R.string.tai_remote_row_summary_off));
        SegmentedPillPreference useFirst = findPreference(KEY_USE_FIRST);
        if (useFirst == null) return;
        // Until the models are read again, as they last stood: the row does not come and go on each visit.
        useFirst.setVisible(online != null && sBothCanAnswer);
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
            Map<String, TaiModelSpec> installed = new TaiModelStore(context).getInstalledUserModels();
            TaiFunctionLabels labels = new TaiFunctionLabels(context, installed);
            List<String> names = new ArrayList<>(installed.size());
            for (String id : installed.keySet()) names.add(labels.modelName(id));
            installedNames = names;
            installedCount = installed.size();
            downloadStatuses = statuses.toString();
            if (!first) refreshFeatures(context);
        }
        showLocal();
    }

    /**
     * The models on this phone by name, "Gemma 4 E2B, Whisper Base · 1 downloading"; with more than a
     * line holds, the first of them and how many there are ({@link TaiFunctionRows#namesOnRow}).
     */
    private void showLocal() {
        TaiModelCentreRowPreference row = findPreference(KEY_LOCAL);
        if (row == null || installedCount < 0) return;
        List<String> parts = new ArrayList<>();
        List<String> names = TaiFunctionRows.namesOnRow(installedNames);
        boolean busy = downloads.downloading > 0 || downloads.paused > 0;
        // The first model on its way says so alone: "1 downloading", not "No models yet" beside it.
        if (installedCount == 0 && !busy) parts.add(getString(R.string.tai_local_none));
        else if (installedCount > 0) parts.add(TextUtils.join(", ", names));
        if (names.size() < installedNames.size()) {
            parts.add(getResources().getQuantityString(R.plurals.tai_local_count, installedCount, installedCount));
        }
        if (downloads.downloading > 0) parts.add(getString(R.string.tai_local_downloading, downloads.downloading));
        else if (downloads.paused > 0) parts.add(getString(R.string.tai_local_paused, downloads.paused));
        String text = TextUtils.join(" · ", parts);
        if (!TextUtils.equals(text, row.getSummary())) row.setSummary(text);
        row.setProgress(downloads.downloading > 0, downloads.progress);
    }

    // ---------------------------------------------------------------- features

    /** Each feature's row says where it runs now; read off the main thread, from the plan a load would use. */
    private void refreshFeatures(@NonNull Context context) {
        Context app = context.getApplicationContext();
        boolean homeOff = TrmxSettings.homeIsOff(context);
        runInBackground(() -> {
            TaiFunctionModels models = TaiFunctionModels.forContext(app);
            TaiFeaturePlans plans = TaiFeaturePlans.forContext(app, models);
            TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(app, true);
            // Android's own speech engine: no model of the launcher's.
            boolean android = prefs != null && !prefs.isInAppKeyboardVoiceOnDevice()
                && (prefs.isInAppKeyboardVoiceEngineChosen() || TaiSpeechModels.resolveActive(app) == null);
            // The two features with a switch of their own: the Assistant's page, which needs Home, and tidying.
            EnumSet<TaiFunction> off = EnumSet.noneOf(TaiFunction.class);
            if (homeOff || (prefs != null && !prefs.isTrmxAiPageEnabled())) off.add(TaiFunction.ASSISTANT);
            if (prefs != null && !prefs.isInAppKeyboardVoicePolishEnabled()) off.add(TaiFunction.TIDY_DICTATION);
            Map<TaiFunction, TaiFunctionRows.State> values = new EnumMap<>(TaiFunction.class);
            for (TaiFunction feature : TaiFunctionRows.ROW_FUNCTIONS) {
                values.put(feature, TaiFunctionRows.state(models, plans.plan(feature),
                    off.contains(feature), feature == TaiFunction.VOICE_TYPING && android));
            }
            // Which goes first is a question only while both can answer something.
            boolean both = TaiFunctionRows.bothCanAnswer(models);
            handler.post(() -> {
                if (!isAdded()) return;
                showValue("tai_feature_assistant", values.get(TaiFunction.ASSISTANT));
                showValue("tai_voice_input", values.get(TaiFunction.VOICE_TYPING));
                showValue("tai_feature_tidy_dictation", values.get(TaiFunction.TIDY_DICTATION));
                showValue("tai_read_aloud", values.get(TaiFunction.READ_ALOUD));
                showValue("tai_feature_app_categories", values.get(TaiFunction.APP_CATEGORIES));
                showValue("tai_feature_dawn_notes", values.get(TaiFunction.EMBEDDINGS));
                sBothCanAnswer = both;
                Preference useFirst = findPreference(KEY_USE_FIRST);
                if (useFirst != null && useFirst.isVisible() != both) {
                    useFirst.setVisible(both);
                    // A search hit on the row landed before it was there to point at.
                    if (both) SettingsRowRing.ringIfAsked(this);
                }
            });
        });
    }

    /** The row's word; what it waits for stands out from where the others run. */
    private void showValue(@NonNull String key, @Nullable TaiFunctionRows.State state) {
        SettingsValuePreference row = findPreference(key);
        if (row == null || state == null) return;
        row.setValue(getString(word(state)),
            state == TaiFunctionRows.State.NEEDS_MODEL || state == TaiFunctionRows.State.NEEDS_VOICE);
    }

    @StringRes
    private static int word(@NonNull TaiFunctionRows.State state) {
        switch (state) {
            case LOCAL: return R.string.tai_answer_local;
            case ONLINE: return R.string.tai_answer_online;
            case ANDROID: return R.string.tai_answer_android;
            case RULES: return R.string.tai_fn_rules_only;
            case OFF: return R.string.tai_fn_off;
            case NEEDS_VOICE: return R.string.tai_answer_needs_voice;
            default: return R.string.tai_answer_needs_model;
        }
    }
}
