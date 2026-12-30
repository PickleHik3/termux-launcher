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
import androidx.preference.PreferenceCategory;

import com.termux.R;
import com.termux.ai.TaiDownloadHub;
import com.termux.ai.TaiFeaturePlans;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiFunctionModels;
import com.termux.ai.TaiModelSpec;
import com.termux.ai.TaiModelStore;
import com.termux.ai.TaiRemoteSettings;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.MaterialPreferenceFragment;
import com.termux.app.fragments.settings.SegmentedPillPreference;
import com.termux.app.fragments.settings.SettingsLayoutUtils;
import com.termux.app.fragments.settings.SettingsRowRing;
import com.termux.app.fragments.settings.SettingsValuePreference;
import com.termux.app.fragments.settings.trmx.TrmxSettings;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Settings › AI, the hub: what it can do (one row per feature, saying what you get and where
 * it runs now), the models it runs on (the online one and those on this phone, by name, and which
 * goes first), and Advanced. A feature's own settings are on its page. Nothing secret is shown here;
 * the pages that show a key or the endpoint keep themselves out of screenshots.
 */
@Keep
public class TaiPreferencesFragment extends MaterialPreferenceFragment implements TaiDownloadHub.Listener {

    private static final String KEY_ONLINE = "tai_remote_provider";
    private static final String KEY_LOCAL = "tai_model_centre";
    private static final String KEY_USE_FIRST = "tai_remote_routing_row";
    private static final String KEY_MODELS = "tai_sources_category";
    private static final String KEY_ALL = "tai_all_models";
    /** A model's row, made in code: the prefix and the model's id. */
    private static final String MODEL_PREFIX = "tai_model:";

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
    /**
     * The models as they were last read, kept across visits like {@link #sBothCanAnswer}: the list is
     * there as the page opens and changes only when a model came or went.
     */
    @Nullable private static volatile Models sModels;
    /** What the Models list shows now, to leave it alone when a read finds the same. */
    @NonNull private String modelsShown = "";
    /** Null until the first push of a visit, which is where the downloads stand, not a change. */
    @Nullable private String downloadStatuses;
    @NonNull private TaiModelCentreRows.Summary downloads = TaiModelCentreRows.summarize(new ArrayList<>());

    /** One read of the models for the list: the rows, how many there are, and what the online one runs. */
    private static final class Models {
        @NonNull final List<TaiFunctionRows.ModelLine> lines;
        final int total;
        @NonNull final String onlineSummary;

        Models(@NonNull List<TaiFunctionRows.ModelLine> lines, int total, @NonNull String onlineSummary) {
            this.lines = lines;
            this.total = total;
            this.onlineSummary = onlineSummary;
        }
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        Context context = getContext();
        if (context == null)
            return;
        setPreferencesFromResource(R.xml.termux_ai_preferences, rootKey);
        SettingsLayoutUtils.applyScreenLayout(this);
        openOnClick(KEY_ONLINE, TaiRemotePreferencesFragment.class, R.string.tai_remote_screen_title, null);
        onClick(KEY_LOCAL, () -> TaiModelCentreFragment.open(getActivity(), TaiModelCentreFragment.SEGMENT_GET));
        // The models come between the online one and Add a model, in code: the rows are given their places.
        place(KEY_ONLINE, 0);
        place(KEY_LOCAL, ORDER_ADD);
        place(KEY_USE_FIRST, ORDER_ADD + 1);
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
        openOnClick("tai_feature_tidy_dictation", TidyDictationPreferencesFragment.class,
            R.string.tai_fn_name_tidy_dictation, null);
        openOnClick("tai_read_aloud", ReadAloudPreferencesFragment.class, R.string.read_aloud_title, null);
        openOnClick("tai_feature_app_categories", AppCategoriesAiPreferencesFragment.class,
            R.string.tai_fn_name_app_categories, null);
        openOnClick("tai_feature_dawn_notes", SearchByMeaningPreferencesFragment.class,
            R.string.tai_fn_name_embeddings, null);

        openOnClick("tai_advanced", TaiAdvancedPreferencesFragment.class, R.string.termux_ai_zone_advanced_title, null);
        openOnClick("assistant_experimental", AssistantExperimentalFragment.class, R.string.assistant_experimental_title, null);
        // Before the page's view is made: a search hit on Use first must find it hidden while it is, so
        // that the ring waits for the read that shows it.
        refreshOnline(context);
        Models last = sModels;
        if (last != null) showModels(last);
    }

    private static final int ORDER_ALL = 90;
    private static final int ORDER_ADD = 100;

    private void place(@NonNull String key, int order) {
        Preference row = findPreference(key);
        if (row != null) row.setOrder(order);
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

    @Override
    public void onStart() {
        super.onStart();
        Context context = getContext();
        downloadStatuses = null;
        // Add a model's summary and progress line follow the hub's pushes; no polling.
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

    /**
     * The online model is a row once it is set up, named as its page names it ("Groq · gpt-oss-120b");
     * until then it is the first offer on Add a model. {@link #refreshFeatures} shows Use first.
     */
    private void refreshOnline(@NonNull Context context) {
        String online = TaiRemotePreferencesFragment.rowSummary(context);
        Preference row = findPreference(KEY_ONLINE);
        if (row != null) {
            row.setVisible(online != null);
            if (online != null) row.setTitle(online);
            if (row.getSummary() == null) row.setSummary(R.string.tai_answer_online);
        }
        SegmentedPillPreference useFirst = findPreference(KEY_USE_FIRST);
        if (useFirst == null) return;
        // Until the models are read again, as they last stood: the row does not come and go on each visit.
        useFirst.setVisible(online != null && sBothCanAnswer);
        useFirst.showValue(new TaiRemoteSettings(context).routing());
    }

    /** Keeps Add a model's downloads and progress line current. */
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
        // progress tick does not, so the models are read only when some status moved.
        boolean moved = downloadStatuses != null && !statuses.toString().equals(downloadStatuses);
        downloadStatuses = statuses.toString();
        if (moved) refreshFeatures(context);
        showAdd();
    }

    /** Add a model says what is on its way, "1 downloading", and "No models yet" while there is none at all. */
    private void showAdd() {
        TaiModelCentreRowPreference row = findPreference(KEY_LOCAL);
        if (row == null) return;
        Models models = sModels;
        Preference online = findPreference(KEY_ONLINE);
        String text = null;
        if (downloads.downloading > 0) text = getString(R.string.tai_local_downloading, downloads.downloading);
        else if (downloads.paused > 0) text = getString(R.string.tai_local_paused, downloads.paused);
        else if (models != null && models.total == 0 && (online == null || !online.isVisible())) {
            text = getString(R.string.tai_local_none);
        }
        if (!TextUtils.equals(text, row.getSummary())) row.setSummary(text);
        row.setProgress(downloads.downloading > 0, downloads.progress);
    }

    /**
     * The models on this phone, a row each: all of them up to {@link TaiFunctionRows#HUB_MODELS}, then the
     * ones in use and "All models". A row opens that model's page.
     */
    private void showModels(@NonNull Models models) {
        sModels = models;
        Preference online = findPreference(KEY_ONLINE);
        if (online != null) online.setSummary(models.onlineSummary);
        showAdd();
        PreferenceCategory group = findPreference(KEY_MODELS);
        if (group == null) return;
        List<TaiFunctionRows.ModelLine> lines = TaiFunctionRows.hubModels(models.lines);
        StringBuilder signature = new StringBuilder().append(models.total);
        for (TaiFunctionRows.ModelLine line : lines) {
            signature.append('|').append(line.key).append('|').append(line.title).append('|').append(line.summary);
        }
        if (signature.toString().equals(modelsShown)) return;
        modelsShown = signature.toString();
        for (int i = group.getPreferenceCount() - 1; i >= 0; i--) {
            Preference row = group.getPreference(i);
            String key = row.getKey();
            if (key != null && (key.startsWith(MODEL_PREFIX) || key.equals(KEY_ALL))) group.removePreference(row);
        }
        Context context = getPreferenceManager().getContext();
        int order = 1;
        for (TaiFunctionRows.ModelLine line : lines) {
            Preference row = modelRow(context, MODEL_PREFIX + line.key, line.title, line.summary, order++);
            row.setOnPreferenceClickListener(tapped -> {
                TaiModelCentreFragment.openModel(getActivity(), line.key);
                return true;
            });
            group.addPreference(row);
        }
        if (models.total > lines.size()) {
            Preference all = modelRow(context, KEY_ALL, getString(R.string.tai_all_models_title),
                getResources().getQuantityString(R.plurals.tai_local_count, models.total, models.total), ORDER_ALL);
            all.setOnPreferenceClickListener(tapped -> {
                TaiModelCentreFragment.open(getActivity(), TaiModelCentreFragment.SEGMENT_INSTALLED);
                return true;
            });
            group.addPreference(all);
        }
    }

    @NonNull
    private static Preference modelRow(@NonNull Context context, @NonNull String key, @NonNull String title,
                                       @NonNull String summary, int order) {
        Preference row = new Preference(context);
        row.setKey(key);
        row.setPersistent(false);
        row.setTitle(title);
        row.setSummary(summary);
        row.setOrder(order);
        SettingsLayoutUtils.applyRowLayout(row);
        return row;
    }

    /** The models for the list, as All models lists them; read off the main thread. */
    @NonNull
    private static Models readModels(@NonNull Context app, @NonNull TaiFunctionModels models,
                                     @NonNull Map<TaiFunction, TaiFunctionRows.State> values) {
        Map<String, TaiModelSpec> installed = new TaiModelStore(app).getInstalledUserModels();
        TaiFunctionLabels labels = new TaiFunctionLabels(app, installed);
        String local = app.getString(R.string.tai_answer_local);
        List<TaiFunctionRows.ModelLine> lines = new ArrayList<>();
        for (TaiModelSpec spec : installed.values()) {
            // The Layered photo's models are one row, below.
            if (spec.isVisionTool()) continue;
            Set<String> used = TaiFunctionRows.functionNames(models.usedBy(spec.id), labels);
            lines.add(new TaiFunctionRows.ModelLine(spec.id, labels.modelName(spec.id),
                TaiFunctionRows.modelSummary(local, size(spec), used), !used.isEmpty()));
        }
        for (TaiModelSpec spec : TaiModelCentreRows.depthModels(installed.values())) {
            lines.add(new TaiFunctionRows.ModelLine(spec.id, spec.displayName,
                TaiFunctionRows.modelSummary(local, size(spec), Collections.emptyList()), false));
        }
        if (TaiModelCentreRows.layeredPhotoModel(installed.values()) != null) {
            lines.add(new TaiFunctionRows.ModelLine(TaiModelCentreRows.LAYERED_ROW_ID,
                app.getString(R.string.tai_centre_layered_title), local, false));
        }
        List<String> online = new ArrayList<>();
        for (TaiFunction feature : TaiFunctionRows.ROW_FUNCTIONS) {
            if (values.get(feature) == TaiFunctionRows.State.ONLINE) online.add(labels.functionName(feature));
        }
        return new Models(lines, lines.size(),
            TaiFunctionRows.modelSummary(app.getString(R.string.tai_answer_online), "", online));
    }

    @NonNull
    private static String size(@NonNull TaiModelSpec spec) {
        return spec.sizeBytes > 0L ? TaiModelCentreRows.formatBytes(spec.sizeBytes) : "";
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
            boolean android = com.termux.ai.TaiSpeechModels.androidDictates(app);
            // The online model's service, where the user set Dictation to it.
            boolean onlineSpeech = com.termux.ai.TaiSpeechModels.onlineDictates(app);
            // The two features with a switch of their own: the Assistant's page, which needs Home, and tidying.
            EnumSet<TaiFunction> off = EnumSet.noneOf(TaiFunction.class);
            if (homeOff || (prefs != null && !prefs.isTrmxAiPageEnabled())) off.add(TaiFunction.ASSISTANT);
            if (prefs != null && !prefs.isInAppKeyboardVoicePolishEnabled()) off.add(TaiFunction.TIDY_DICTATION);
            Map<TaiFunction, TaiFunctionRows.State> values = new EnumMap<>(TaiFunction.class);
            for (TaiFunction feature : TaiFunctionRows.ROW_FUNCTIONS) {
                values.put(feature, TaiFunctionRows.state(models, plans.plan(feature),
                    off.contains(feature), feature == TaiFunction.VOICE_TYPING && android));
            }
            if (onlineSpeech) values.put(TaiFunction.VOICE_TYPING, TaiFunctionRows.State.ONLINE);
            // Which goes first is a question only while both can answer something.
            boolean both = TaiFunctionRows.bothCanAnswer(models);
            Models list = readModels(app, models, values);
            handler.post(() -> {
                if (!isAdded()) return;
                showValue("tai_feature_assistant", values.get(TaiFunction.ASSISTANT));
                showValue("tai_voice_input", values.get(TaiFunction.VOICE_TYPING));
                showValue("tai_feature_tidy_dictation", values.get(TaiFunction.TIDY_DICTATION));
                showValue("tai_read_aloud", values.get(TaiFunction.READ_ALOUD));
                showValue("tai_feature_app_categories", values.get(TaiFunction.APP_CATEGORIES));
                showValue("tai_feature_dawn_notes", values.get(TaiFunction.EMBEDDINGS));
                showModels(list);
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
            case RAW_TEXT: return R.string.tai_fn_raw_text;
            case OFF: return R.string.tai_fn_off;
            case NEEDS_VOICE: return R.string.tai_answer_needs_voice;
            default: return R.string.tai_answer_needs_model;
        }
    }
}
