package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceGroup;

import com.termux.R;
import com.termux.ai.ModelAvailability;
import com.termux.ai.TaiFeatureCheckRunner;
import com.termux.ai.TaiFeaturePlan;
import com.termux.ai.TaiFeaturePlans;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiFunctionModels;
import com.termux.ai.TaiGpuVerdict;
import com.termux.ai.TaiModelSpec;
import com.termux.ai.TaiPlatformCaps;
import com.termux.ai.TaiRemoteProvider;
import com.termux.ai.TaiSettings;
import com.termux.ai.TaiSpeechModels;
import com.termux.ai.TaiTierPolicy;
import com.termux.app.fragments.settings.SegmentedPillPreference;
import com.termux.app.fragments.settings.SettingsFootnotePreference;
import com.termux.app.fragments.settings.SettingsPickPreference;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The "Runs on" list of a feature's page, and the rows that follow from it: every feature's page
 * shows what the feature runs on the same way, by making one of these for its {@link TaiFunction}.
 *
 * <p>The page's XML holds a category keyed {@link #KEY_GROUP}; this fills it with one
 * {@link SettingsPickPreference} per line of {@link TaiRunsOnLines}, "Add a model", and the line
 * about what happens when the model cannot load. Where the page also has the rows keyed
 * {@link #KEY_PROCESSOR}, {@link #KEY_GPU_VERDICT} and {@link #KEY_CHECK} (in a category keyed
 * {@link #KEY_ADVANCED}), it shows each while it applies. Reads and writes go off the main thread, so a redraw lands a moment after
 * {@link #refresh}.
 */
final class TaiRunsOn {
    static final String KEY_GROUP = "tai_runs_on";
    /** CPU or GPU, for a feature a chat model of this phone's runs. */
    static final String KEY_PROCESSOR = "tai_runs_on_processor";
    /** "Answers look wrong? Use the CPU", and once the GPU failed, "Try the GPU again". */
    static final String KEY_GPU_VERDICT = "tai_runs_on_gpu_verdict";
    /** Opens the check of how the feature runs on this phone. */
    static final String KEY_CHECK = "tai_runs_on_check";
    /** The category of the three rows above: shown while one of them is, and the list is. */
    static final String KEY_ADVANCED = "tai_runs_on_advanced";
    private static final String KEY_LINE = "tai_runs_on_line:";
    private static final String KEY_ADD = "tai_runs_on_add";
    private static final String KEY_CHAIN = "tai_runs_on_chain";

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "tai-runs-on");
        thread.setDaemon(true);
        return thread;
    });

    /** Everything the rows show, read in one go. */
    static final class State {
        List<TaiRunsOnLines.Line> lines = Collections.emptyList();
        /** "If it can't load: Gemma 4 E2B → rules only", or empty. */
        String chain = "";
        /** Whether CPU or GPU is a question here: a chat model the user picked, on a phone with a GPU path. */
        boolean processorOffered;
        String processor = TaiTierPolicy.ACCEL_CPU;
        /** Under the processor: the GPU note, else the offer of a setup measured faster; may be null. */
        @Nullable String processorNote;
        boolean gpuFailed;
        boolean checkable;
        /** How the feature runs now and why: "Gemma 4 E2B · GPU · 1.6× faster · Measured on this phone". */
        String plan = "";
    }

    private final PreferenceFragmentCompat fragment;
    private final TaiFunction function;
    @Nullable private final Runnable changed;
    /** What the list last drew, so that a refresh that changes nothing redraws nothing. */
    @Nullable private String drawn;
    @Nullable private State shown;

    /** @param changed told on the main thread after each change a tap here made */
    TaiRunsOn(@NonNull PreferenceFragmentCompat fragment, @NonNull TaiFunction function, @Nullable Runnable changed) {
        this.fragment = fragment;
        this.function = function;
        this.changed = changed;
        SegmentedPillPreference processor = fragment.findPreference(KEY_PROCESSOR);
        if (processor != null) {
            processor.setPersistent(false);
            processor.setVisible(false);
            // A pill is made with the Dock's two segments until it is given its own.
            processor.setSegments(new String[] {TaiTierPolicy.ACCEL_CPU, TaiTierPolicy.ACCEL_GPU},
                new int[] {R.string.tai_fn_cpu, R.string.tai_fn_gpu});
            processor.setOnPreferenceChangeListener((row, value) -> {
                setProcessor(String.valueOf(value));
                return true;
            });
        }
        Preference verdict = fragment.findPreference(KEY_GPU_VERDICT);
        if (verdict != null) {
            verdict.setVisible(false);
            verdict.setOnPreferenceClickListener(row -> {
                toggleGpuVerdict();
                return true;
            });
        }
        Preference check = fragment.findPreference(KEY_CHECK);
        if (check != null) {
            check.setVisible(false);
            check.setOnPreferenceClickListener(row -> {
                TaiBenchHomeFragment.openFeatureCheck(fragment.getActivity(), function);
                return true;
            });
        }
    }

    /** Reads the state off the main thread and redraws. The page calls it on every resume. */
    void refresh() {
        Context context = fragment.getContext();
        if (context == null) return;
        final Context app = context.getApplicationContext();
        WORKER.execute(() -> {
            State state = read(app, function);
            MAIN.post(() -> {
                if (fragment.isAdded()) apply(state);
            });
        });
    }

    @NonNull
    @VisibleForTesting
    static State read(@NonNull Context app, @NonNull TaiFunction function) {
        TaiFunctionModels models = TaiFunctionModels.forContext(app);
        Map<String, TaiModelSpec> installed = ModelAvailability.get(app).models();
        TaiFunctionLabels labels = new TaiFunctionLabels(app, installed);
        // The plan as a load has it: the picks, the Parameters values, and this phone's measurements.
        TaiFeaturePlans plans = TaiFeaturePlans.forContext(app, models);
        TaiFeaturePlan plan = plans.plan(function);
        TaiFunctionPickerModel.Model model = TaiFunctionPickerModel.build(function, models, remoteOf(app), labels, plan);
        TaiRunsOnLines.Android android = null;
        TaiRunsOnLines.Android onlineSpeech = null;
        String inUse = null;
        if (function == TaiFunction.VOICE_TYPING) {
            android = new TaiRunsOnLines.Android(app.getString(R.string.tai_answer_android),
                app.getString(R.string.tai_runs_on_android_summary), TaiSpeechModels.androidDictates(app));
            com.termux.ai.TaiRemoteSpeech.Service service = com.termux.ai.TaiRemoteSpeech.available(app);
            if (service != null) {
                onlineSpeech = new TaiRunsOnLines.Android(service.name + " · " + shortName(service.model),
                    app.getString(R.string.tai_runs_on_online_speech_summary),
                    TaiSpeechModels.onlineDictates(app));
            }
            TaiModelSpec active = TaiSpeechModels.resolveActive(app);
            if (active != null) inUse = active.id;
        }
        State state = new State();
        state.lines = TaiRunsOnLines.of(model, labels, TaiRemotePreferencesFragment.rowSummary(app), android,
            onlineSpeech, inUse);
        // A service loads no model here, so there is nothing that could fail to load.
        boolean elsewhere = (android != null && android.inUse) || (onlineSpeech != null && onlineSpeech.inUse);
        state.chain = elsewhere ? "" : model.chainLine;
        // The processor is a question for a chat model the user picked, on a phone with a GPU path;
        // on Automatic the plan decides it.
        TaiFunctionPickerModel.Accelerator accelerator = model.accelerator;
        if (accelerator != null && accelerator.gpuOffered) {
            state.processorOffered = true;
            state.processor = accelerator.gpuSelected ? TaiTierPolicy.ACCEL_GPU : TaiTierPolicy.ACCEL_CPU;
            state.processorNote = accelerator.note != null ? accelerator.note : model.plan.offer;
        }
        state.gpuFailed = TaiGpuVerdict.current(app, TaiPlatformCaps.cached(app)) == TaiGpuVerdict.State.FAILED;
        state.checkable = TaiFeatureCheckRunner.featuresInUse(plans).contains(function);
        state.plan = model.plan.reason.isEmpty() ? model.plan.line : model.plan.line + " · " + model.plan.reason;
        return state;
    }

    /** A service's ids lead with their maker ("openai/whisper-large-v3"), which a line has no room for. */
    @NonNull
    private static String shortName(@NonNull String model) {
        return model.substring(model.lastIndexOf('/') + 1);
    }

    @NonNull
    private static TaiFunctionModels.Remote remoteOf(@NonNull Context app) {
        final TaiRemoteProvider provider = new TaiRemoteProvider(app);
        return new TaiFunctionModels.Remote() {
            @Override public boolean configured() { return provider.isConfigured(); }
            @NonNull @Override public String modelId() { return provider.modelId(); }
            @Override public boolean understandsImages() { return provider.understandsImages(); }
            @Override public boolean prefersRemote() { return provider.prefersRemote(); }
        };
    }

    // ------------------------------------------------------------------------------- draw

    private void apply(@NonNull State state) {
        shown = state;
        drawLines(state);
        SegmentedPillPreference processor = fragment.findPreference(KEY_PROCESSOR);
        boolean offered = state.processorOffered;
        if (processor != null) {
            if (processor.isVisible() != offered) processor.setVisible(offered);
            if (offered) {
                if (!state.processor.equals(processor.getValue())) processor.showValue(state.processor);
                if (!java.util.Objects.equals(state.processorNote, processor.getSummary())) processor.setSummary(state.processorNote);
            }
        }
        Preference verdict = fragment.findPreference(KEY_GPU_VERDICT);
        if (verdict != null) {
            boolean gpu = TaiTierPolicy.ACCEL_GPU.equals(state.processor);
            boolean wanted = offered && (state.gpuFailed || gpu);
            if (verdict.isVisible() != wanted) verdict.setVisible(wanted);
            if (wanted) verdict.setTitle(state.gpuFailed ? R.string.tai_fn_gpu_retry : R.string.tai_fn_gpu_wrong);
        }
        Preference check = fragment.findPreference(KEY_CHECK);
        if (check != null) {
            if (check.isVisible() != state.checkable) check.setVisible(state.checkable);
            // Under the offer to check it: how it runs now, and why.
            if (!state.plan.contentEquals(String.valueOf(check.getSummary()))) check.setSummary(state.plan);
        }
        // A heading over nothing is not shown; nor is any of this while the page hides the list.
        Preference group = fragment.findPreference(KEY_GROUP);
        PreferenceGroup advanced = fragment.findPreference(KEY_ADVANCED);
        if (advanced != null) {
            boolean any = false;
            for (int i = 0; i < advanced.getPreferenceCount(); i++) any |= advanced.getPreference(i).isVisible();
            boolean wanted = any && (group == null || group.isVisible());
            if (advanced.isVisible() != wanted) advanced.setVisible(wanted);
        }
    }

    /** The list is made again only when what it says changed; a tick that moved is moved in place. */
    private void drawLines(@NonNull State state) {
        PreferenceGroup group = fragment.findPreference(KEY_GROUP);
        Context context = fragment.getContext();
        if (group == null || context == null) return;
        StringBuilder signature = new StringBuilder(state.chain);
        for (TaiRunsOnLines.Line line : state.lines) {
            signature.append('\n').append(line.kind).append('|').append(line.value).append('|').append(line.title)
                .append('|').append(line.summary);
        }
        if (!signature.toString().equals(drawn)) {
            drawn = signature.toString();
            group.removeAll();
            int order = 0;
            for (TaiRunsOnLines.Line line : state.lines) {
                SettingsPickPreference row = new SettingsPickPreference(context);
                row.setKey(KEY_LINE + line.kind + ":" + line.value);
                row.setTitle(line.title);
                row.setSummary(line.summary.isEmpty() ? null : line.summary);
                row.setOrder(order++);
                row.setOnPreferenceClickListener(tapped -> {
                    pick(line);
                    return true;
                });
                group.addPreference(row);
            }
            SettingsPickPreference add = new SettingsPickPreference(context).asLink();
            add.setKey(KEY_ADD);
            add.setTitle(R.string.tai_add_model_title);
            add.setOrder(order++);
            add.setOnPreferenceClickListener(tapped -> {
                TaiModelCentreFragment.open(fragment.getActivity(), TaiModelCentreFragment.SEGMENT_GET);
                return true;
            });
            group.addPreference(add);
            if (!state.chain.isEmpty()) {
                SettingsFootnotePreference chain = new SettingsFootnotePreference(context, null);
                chain.setKey(KEY_CHAIN);
                chain.setSummary(state.chain);
                chain.setOrder(order);
                group.addPreference(chain);
            }
        }
        for (TaiRunsOnLines.Line line : state.lines) {
            SettingsPickPreference row = group.findPreference(KEY_LINE + line.kind + ":" + line.value);
            if (row != null) row.setPicked(line.picked);
        }
    }

    // ------------------------------------------------------------------------------- writes

    private void pick(@NonNull TaiRunsOnLines.Line line) {
        // The one in use: a tap on it changes nothing.
        if (line.picked && shown != null && shown.lines.contains(line)) return;
        Context context = fragment.getContext();
        if (context == null) return;
        final Context app = context.getApplicationContext();
        WORKER.execute(() -> {
            if (function == TaiFunction.VOICE_TYPING) {
                if (line.kind == TaiRunsOnLines.Kind.ANDROID) dictateWithAndroid(app);
                else if (line.kind == TaiRunsOnLines.Kind.ONLINE_SPEECH) dictateOnline(app);
                else dictateWith(app, line.value);
            } else {
                TaiFunctionModels.forContext(app).set(function, line.value);
            }
            written();
        });
    }

    /**
     * A speech model chosen for Dictation, here or by "Use for" in the models list: that is the choice
     * of dictating on this phone, and of that model.
     */
    static void dictateWith(@NonNull Context app, @NonNull String modelId) {
        TaiFunctionModels.forContext(app).set(TaiFunction.VOICE_TYPING, modelId);
        TaiSpeechModels.activate(new TaiSettings(app), modelId);
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(app, true);
        if (prefs != null) prefs.setInAppKeyboardVoiceEngine(TERMUX_APP.IN_APP_KEYBOARD_VOICE_ENGINE_ON_DEVICE);
    }

    /** Android's own speech service chosen for Dictation, here or by a model's "Used for" switch turned off. */
    static void dictateWithAndroid(@NonNull Context app) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(app, true);
        if (prefs != null) prefs.setInAppKeyboardVoiceEngine(TERMUX_APP.IN_APP_KEYBOARD_VOICE_ENGINE_SYSTEM);
    }

    /** The online model's service chosen for Dictation: from now on what is said is sent to it. */
    static void dictateOnline(@NonNull Context app) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(app, true);
        if (prefs != null) prefs.setInAppKeyboardVoiceEngine(TERMUX_APP.IN_APP_KEYBOARD_VOICE_ENGINE_ONLINE);
    }

    /** Stored as the feature's own pick, which a load reads for a model the user picked. */
    private void setProcessor(@NonNull String processor) {
        Context context = fragment.getContext();
        if (context == null) return;
        final Context app = context.getApplicationContext();
        WORKER.execute(() -> {
            // The row is there for a model the user picked, and the plan reads the feature's pick for one.
            TaiFunctionModels.forContext(app).setAcceleratorPick(function, processor);
            written();
        });
    }

    /**
     * The user's half of the GPU check (tiers spec §2.3): "Answers look wrong?" records a failed GPU
     * verdict and moves this feature to the CPU; once failed, "Try the GPU again" clears the verdict.
     */
    private void toggleGpuVerdict() {
        Context context = fragment.getContext();
        State state = shown;
        if (context == null || state == null) return;
        final Context app = context.getApplicationContext();
        final boolean failed = state.gpuFailed;
        WORKER.execute(() -> {
            if (failed) {
                TaiGpuVerdict.clear(app);
            } else {
                TaiGpuVerdict.markFailed(app);
                TaiFunctionModels.forContext(app).setAcceleratorPick(function, TaiTierPolicy.ACCEL_CPU);
            }
            written();
        });
    }

    /** After a write, on the worker: redraw from fresh reads, and tell the page. */
    private void written() {
        MAIN.post(() -> {
            if (!fragment.isAdded()) return;
            if (changed != null) changed.run();
            refresh();
        });
    }
}
