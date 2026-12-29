package com.termux.app.fragments.settings.termux;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import androidx.appcompat.widget.PopupMenu;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.ai.TaiDeviceCapabilities;
import com.termux.ai.TaiDownloadEngine;
import com.termux.ai.ModelAvailability;
import com.termux.ai.TaiDownloadHub;
import com.termux.ai.TaiRuntimePresence;
import com.termux.ai.TaiDownloadQueue;
import com.termux.ai.TaiFeatureCheckRunner;
import com.termux.ai.TaiFeaturePlans;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiFunctionModels;
import com.termux.ai.TaiLayeredPhoto;
import com.termux.ai.TaiManager;
import com.termux.ai.TaiPlatformCaps;
import com.termux.ai.TaiFailureText;
import com.termux.ai.TaiModelCatalog;
import com.termux.ai.TaiModelSpec;
import com.termux.ai.TaiModelStore;
import com.termux.ai.TaiRemoteSettings;
import com.termux.ai.TaiSettings;
import com.termux.ai.TaiSpeechGpuAdvice;
import com.termux.ai.TaiSpeechModels;
import com.termux.ai.TaiTierPolicy;
import com.termux.ai.TaiReadAloud;
import com.termux.ai.TaiTtsModels;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.SettingsGroupDecoration;
import com.termux.app.fragments.settings.SettingsPageTitle;
import com.termux.app.notice.AppNotice;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * AI › Models: gets, downloads and manages every model on this phone (tai-device-tiers
 * spec §4), as one of three pages. <b>Add a model</b>: the device line, the live Downloads with pause,
 * resume, "start now", retry and cancel, the online model while none is set up, what the catalogue
 * offers, and the link bar for any other model. <b>One model's page</b>, opened from its row on
 * Settings › AI: the model with the functions that use it and its controls, and Stop or Unload while it
 * is in memory. <b>All models</b>: every installed one with the downloads and the model in memory, for
 * a phone with more than the hub lists, and where a download's notification lands.
 * Which function uses what is chosen on Settings › AI.
 *
 * <p>A plain {@link Fragment} over a RecyclerView rather than a preference screen: the rows are
 * nested cards with several live controls each (a bar, two round buttons, a pill), the top has a
 * text field, and the list re-renders at the hub's 5 Hz. Preferences would need a custom subclass
 * per row and still rebuild through {@code notifyChanged()}, while one adapter with DiffUtil
 * rebinds exactly the row that moved. SettingsActivity hosts any Fragment from this package (the
 * keyboard colour editor is one), and {@link SettingsActivity#openScreen} pushes it like any
 * other page.
 *
 * <p>Everything live comes from {@link TaiDownloadHub}: the fragment subscribes in onStart and
 * unsubscribes in onStop, and never polls. Store reads (the installed models) happen only when a
 * download changes status, not on every progress tick.
 */
@Keep
public class TaiModelCentreFragment extends Fragment
    implements TaiDownloadHub.Listener, TaiImportFlow.Host, TaiModelCentreAdapter.Callbacks, SettingsPageTitle {

    /**
     * Which of the three pages this is, passed as {@link SettingsActivity#EXTRA_INITIAL_PLACE}. The names
     * are the ones the old Installed and Get models segments had, so a link saved then still opens.
     */
    public static final String SEGMENT_INSTALLED = "installed";
    public static final String SEGMENT_GET = "get";
    /** The old Chat and Speech segments are Add a model now; the names still open it. */
    public static final String SEGMENT_CHAT = SEGMENT_GET;
    public static final String SEGMENT_SPEECH = SEGMENT_GET;
    /** One model's page; {@link SettingsActivity#EXTRA_SCROLL_TO_KEY} names the model. */
    static final String PLACE_MODEL = "model";
    static final int MODE_ALL = 0;
    static final int MODE_ADD = 1;
    static final int MODE_MODEL = 2;
    /** The card that opens the Online model page. */
    private static final String ACTION_ONLINE = "online-model";
    /** The cards that open something. */
    private static final String ACTION_GPU_CHECK = "gpu-check";
    private static final String ACTION_TOKEN = "huggingface-token";
    // The rows of a model's own page.
    private static final String ACTION_USE = "model-use:";
    private static final String ACTION_WINDOW = "model-window";
    private static final String ACTION_VOICE = "model-voice";
    private static final String ACTION_LOAD = "model-load";
    private static final String ACTION_PARAMETERS = "model-parameters";
    private static final String ACTION_BENCHMARK = "model-benchmark";
    private static final String ACTION_DELETE = "model-delete";
    private static final String GROUP_USED_FOR = "used-for";
    private static final String GROUP_SETTINGS = "model-settings";
    private static final String GROUP_DELETE = "model-delete";
    private static final String GROUP_SUGGESTED = "get-suggested";
    private static final String GROUP_ALSO = "get-also";
    /** How long a row brought into view by a deep link keeps its ring. */
    private static final long HIGHLIGHT_MS = 2400L;
    private static final String STATE_LINK = "tai_centre_link";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "tai-model-centre");
        thread.setDaemon(true);
        return thread;
    });
    private final TaiImportFlow importFlow = new TaiImportFlow(this);
    private final ActivityResultLauncher<String[]> modelPicker = registerForActivityResult(
        new ActivityResultContracts.OpenDocument(), importFlow::onFileSelected);
    private final ActivityResultLauncher<Uri> folderPicker = registerForActivityResult(
        new ActivityResultContracts.OpenDocumentTree(), importFlow::onFolderSelected);
    private final TaiModelCentreAdapter adapter = new TaiModelCentreAdapter(this);

    private int mode = MODE_ALL;
    /** The model a {@link #MODE_MODEL} page is about. */
    @Nullable private String modelKey;
    /** That page has shown its model: once the model is gone (deleted here), the page closes. */
    private boolean modelShown;
    /** The Back that closes it is on its way. */
    private boolean closing;
    @NonNull private String linkText = "";
    @NonNull private String linkError = "";

    @NonNull private List<TaiDownloadHub.Snapshot> downloads = Collections.emptyList();
    /** Status per transfer id as of the last push, to see what just changed. */
    @NonNull private Map<String, String> statuses = new HashMap<>();
    /** Transfer ids that were already there when the screen opened: they do not "arrive". */
    private final Set<String> knownTransfers = new HashSet<>();
    private final Set<String> shownTransfers = new HashSet<>();
    private boolean firstPush = true;

    /** Catalogue ids whose Install request is on its way (the pill shows a ring). */
    private final Set<String> installing = new HashSet<>();
    /** A line under a catalogue row: the space refusal, or why the request failed. */
    private final Map<String, String> errors = new HashMap<>();
    /** Downloads that finished while the screen was open, by model id, with whether each is speech. */
    private final LinkedHashMap<String, Boolean> banners = new LinkedHashMap<>();

    @NonNull private Map<String, TaiModelSpec> installedAll = Collections.emptyMap();
    @NonNull private List<TaiModelSpec> installedChat = Collections.emptyList();
    @NonNull private List<TaiModelSpec> installedSpeech = Collections.emptyList();
    /** Installed text-to-image models; their own "Image generation" group under Installed, never in a chat list. */
    @NonNull private List<TaiModelSpec> installedImage = Collections.emptyList();
    @NonNull private List<TaiModelSpec> installedDepth = Collections.emptyList();
    /** One of the Layered photo's installed models, if any: stands for the whole set in its one row. */
    @Nullable private TaiModelSpec installedLayered;
    /** Installed speech-output (voice) models; shown under Installed and never as chat or speech-to-text. */
    @NonNull private List<TaiModelSpec> installedVoice = Collections.emptyList();
    /** The resolver for this phone's picks, rebuilt with the installed models. */
    @Nullable private TaiFunctionModels functionModels;
    @NonNull private String deviceLine = "";
    /** The feature the "Check the GPU" row opens the check for; null hides the row (the GPU is confirmed or not offered). */
    @Nullable private TaiFunction gpuCheckFeature;
    /** "Used by: ..." per installed model id, empty text for a model no function uses. */
    @NonNull private Map<String, String> usedBy = Collections.emptyMap();
    /** Android's speech service takes dictation, whichever speech models are here. */
    private boolean aServiceDictates;
    /** The model whose page this is, as its rows were last made. */
    @Nullable private TaiModelCentreAdapter.ModelRow modelRow;
    /** What deleting each installed model would leave each function on; see {@link TaiFunctionRows#deleteWarning}. */
    @NonNull private Map<String, String> deleteWarnings = Collections.emptyMap();
    /** Bumped per {@link #loadFunctions}, so only the newest read is applied. */
    private int functionsGeneration;
    /** A model row a deep link asked for: scrolled to and ringed on the next {@link #rebuild}, then cleared. */
    @Nullable private String pendingScrollKey;
    /** The row ringed right now, until {@link #HIGHLIGHT_MS} passes. */
    @Nullable private String highlightKey;
    @Nullable private RecyclerView listView;
    /** The model the Assistant answers with now; an online one matches no model here. */
    @Nullable private String assistantId;
    @Nullable private String voiceId;
    @Nullable private String loadedId;
    private final TaiLoadedModel loadedModel = new TaiLoadedModel(this::isAdded, this::rebuild);
    /** Model availability tells us the runtime loaded or unloaded something: the "In use" pill follows. */
    private final ModelAvailability.Listener loadedListener = () -> {
        Context current = getContext();
        if (current != null) fetchLoadedModel(current, true);
    };
    /** Best ranked writing speed per model id, for the quiet speed pill; refreshed on {@link #onStart}. */
    @NonNull private Map<String, Double> benchmarkSpeeds = Collections.emptyMap();
    private int parallel = TaiDownloadQueue.DEFAULT_PARALLEL;
    /** A Hugging Face token is saved. */
    private boolean tokenSet;
    private long deviceMemoryBytes = -1L;

    /** Arguments that open one of the pages. */
    @NonNull
    public static Bundle arguments(@NonNull String place) {
        Bundle arguments = new Bundle();
        arguments.putString(SettingsActivity.EXTRA_INITIAL_PLACE, place);
        return arguments;
    }

    /**
     * Opens Add a model ({@link #SEGMENT_GET}) or All models ({@link #SEGMENT_INSTALLED}): pushed in
     * place inside Settings (so Back returns to the screen that asked), or launched into Settings
     * from anywhere else.
     */
    public static void open(@Nullable Activity activity, @NonNull String place) {
        if (activity == null) return;
        int title = modeOf(place) == MODE_ALL ? R.string.tai_all_models_title : R.string.tai_add_model_title;
        if (activity instanceof SettingsActivity) {
            ((SettingsActivity) activity).openScreen(TaiModelCentreFragment.class, title, arguments(place));
        } else {
            activity.startActivity(SettingsActivity.createFragmentIntent(activity, TaiModelCentreFragment.class,
                title, place, null));
        }
    }

    /** Opens one installed model's page from Settings › AI; the page names itself after the model. */
    static void openModel(@Nullable Activity activity, @NonNull String modelId) {
        if (!(activity instanceof SettingsActivity)) return;
        Bundle arguments = arguments(PLACE_MODEL);
        arguments.putString(SettingsActivity.EXTRA_SCROLL_TO_KEY, modelId);
        ((SettingsActivity) activity).openScreen(TaiModelCentreFragment.class, R.string.tai_all_models_title, arguments);
    }

    /**
     * The page a link names: "get", and the old "chat" and "speech", are Add a model, and "model" is one
     * model's page. Anything else, no name at all among them, is All models: what a download's
     * notification and an old link to the runtime's Stop and Unload open.
     */
    static int modeOf(@Nullable String place) {
        if (SEGMENT_GET.equals(place) || "chat".equals(place) || "speech".equals(place)) return MODE_ADD;
        return PLACE_MODEL.equals(place) ? MODE_MODEL : MODE_ALL;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Bundle arguments = getArguments();
        mode = modeOf(arguments == null ? null : arguments.getString(SettingsActivity.EXTRA_INITIAL_PLACE));
        String key = arguments == null ? null : arguments.getString(SettingsActivity.EXTRA_SCROLL_TO_KEY);
        if (mode == MODE_MODEL) {
            // Its one row needs no ring. A link that names no model has no page of its own to show.
            if (key == null || key.isEmpty()) mode = MODE_ALL;
            else modelKey = key;
        } else if (savedInstanceState == null && key != null && !key.isEmpty()) {
            // Only a fresh open scrolls: a rotation or a return from the back stack keeps where the list was.
            pendingScrollKey = key;
        }
        if (savedInstanceState != null) linkText = savedInstanceState.getString(STATE_LINK, "");
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        Context context = requireContext();
        RecyclerView list = new RecyclerView(context);
        list.setId(R.id.tai_centre_list);
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, Math.round(32 * getResources().getDisplayMetrics().density));
        if (TaiMotion.reduced(context)) {
            list.setItemAnimator(null);
        } else {
            // Rows moving between sections slide and fade (transforms and opacity only); a row
            // whose content changed is rebound in place, never cross-faded, so a progress tick
            // cannot flicker.
            DefaultItemAnimator animator = new DefaultItemAnimator();
            animator.setSupportsChangeAnimations(false);
            animator.setMoveDuration(TaiMotion.ARRIVE_MS);
            animator.setAddDuration(220L);
            animator.setRemoveDuration(180L);
            list.setItemAnimator(animator);
        }
        list.setAdapter(adapter);
        // A model's own page is rows of the settings pages' kind: they get those pages' group cards.
        SettingsGroupDecoration.attach(list, adapter);
        listView = list;
        return list;
    }

    @Override
    public void onDestroyView() {
        listView = null;
        super.onDestroyView();
    }

    @Override
    public void onStart() {
        super.onStart();
        Context context = getContext();
        if (context == null) return;
        loadInstalled(context);
        rebuild();
        TaiDownloadHub.get(context).addListener(this);
        ModelAvailability.get(context).addListener(loadedListener);
        fetchLoadedModel(context);
        fetchBenchmarkSpeeds(context);
        requestGpuProbe(context);
    }

    /**
     * The GPU probe runs in {@code :tai_runtime} as it starts; while this phone has none on file, the
     * page starts the runtime for it, on a thread of its own (the wait can be seconds), and reloads
     * what each model is used for when the facts land. Nothing happens once the facts are known.
     */
    private void requestGpuProbe(@NonNull Context context) {
        Context app = context.getApplicationContext();
        TaiPlatformCaps caps = TaiPlatformCaps.cached(app);
        if (caps.probed || !caps.anyLocalBackend()) return;
        Thread thread = new Thread(() -> {
            boolean probed;
            try {
                probed = TaiPlatformCaps.probeInRuntime(app).probed;
            } catch (RuntimeException e) {
                probed = false;
            }
            if (!probed) return;
            handler.post(() -> {
                Context now = getContext();
                if (isAdded() && now != null) loadFunctions(now);
            });
        }, "tai-centre-gpu-probe");
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * Whether "Check the GPU" is offered: only once the probe has run (an unprobed phone reads
     * {@code UNKNOWN} too, and that is not a GPU waiting for a check), the GPU path is still
     * {@code UNKNOWN} after any verdict, and the GPU is offered at all.
     */
    static boolean offersGpuCheck(boolean probed, @NonNull TaiTierPolicy.Env env) {
        return probed && env.gpuPath == TaiPlatformCaps.GpuPath.UNKNOWN && TaiTierPolicy.gpuOffered(env);
    }

    @Override
    public void onResume() {
        super.onResume();
        showTitle();
        // A model deleted while another page was on top: this one closes now that it is in front.
        if (mode == MODE_MODEL && modelShown) rebuild();
    }

    private void showTitle() {
        // Only the page in front names the screen: a read that ends under another page leaves its title.
        if (!isResumed()) return;
        CharSequence title = settingsPageTitle();
        if (getActivity() != null && title != null) getActivity().setTitle(title);
    }

    /** The page is named after the row that opened it: Add a model, All models, or the model. */
    @Nullable
    @Override
    public CharSequence settingsPageTitle() {
        Context context = getContext();
        if (context == null) return null;
        if (mode == MODE_MODEL && modelKey != null) {
            return TaiModelCentreRows.LAYERED_ROW_ID.equals(modelKey)
                ? getString(R.string.tai_centre_layered_title)
                : new TaiFunctionLabels(context, installedAll).modelName(modelKey);
        }
        return getString(mode == MODE_ALL ? R.string.tai_all_models_title : R.string.tai_add_model_title);
    }

    @Override
    public void onStop() {
        Context context = getContext();
        if (context != null) TaiDownloadHub.get(context).removeListener(this);
        if (context != null) ModelAvailability.get(context).removeListener(loadedListener);
        loadedModel.stop();
        super.onStop();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_LINK, linkText);
    }

    @Override
    public void onDestroy() {
        executor.shutdownNow();
        loadedModel.shutdown();
        super.onDestroy();
    }

    // ---- the hub ----

    @Override
    public void onDownloadsChanged(@NonNull List<TaiDownloadHub.Snapshot> next) {
        Context context = getContext();
        if (context == null || !isAdded()) return;
        boolean statusChanged = next.size() != statuses.size();
        Map<String, String> now = new HashMap<>();
        for (TaiDownloadHub.Snapshot item : next) {
            now.put(item.id, item.status);
            String before = statuses.get(item.id);
            if (!item.status.equals(before)) statusChanged = true;
            // A record that was on its way and is now installed leaves a follow-up banner; one
            // that was already installed when the screen opened does not.
            if (!firstPush && before != null && !TaiModelStore.STATE_INSTALLED.equals(before)
                && TaiModelStore.STATE_INSTALLED.equals(item.status)) {
                banners.remove(item.modelId);
                banners.put(item.modelId, item.isSpeech());
            }
        }
        if (firstPush) knownTransfers.addAll(now.keySet());
        firstPush = false;
        statuses = now;
        downloads = next;
        if (statusChanged) loadInstalled(context);
        rebuild();
    }

    private void loadInstalled(@NonNull Context context) {
        TaiModelStore store = new TaiModelStore(context);
        store.pruneMissingUserModels();
        installedAll = store.getInstalledUserModels();
        List<TaiModelSpec> chat = new ArrayList<>();
        for (TaiModelSpec spec : installedAll.values()) {
            if (!TaiSpeechModels.isSpeechModel(spec) && !TaiTtsModels.isTtsModel(spec) && !spec.isImageGeneration()
                && !spec.isVisionTool()) chat.add(spec);
        }
        installedChat = chat;
        installedImage = TaiModelCentreRows.imageModels(installedAll.values());
        installedDepth = TaiModelCentreRows.depthModels(installedAll.values());
        installedLayered = TaiModelCentreRows.layeredPhotoModel(installedAll.values());
        installedSpeech = TaiSpeechModels.installed(store);
        installedVoice = TaiTtsModels.installed(store);
        // Read aloud is offered only with a voice installed; an install or delete here changes that.
        TaiReadAloud.invalidateAvailability();
        TaiSettings settings = new TaiSettings(context);
        assistantId = TaiFunctionModels.forContext(context).resolve(TaiFunction.ASSISTANT).modelId;
        // The model a dictation loads, as the voice key and the Dictation page resolve it.
        String active = TaiSpeechModels.activeModelId(context);
        voiceId = active.isEmpty() ? null : active;
        // Android's service or the online model's: either way no speech model here is the one in use.
        aServiceDictates = !TaiSpeechModels.dictatesHere(context.getApplicationContext());
        parallel = settings.getDownloadParallel();
        tokenSet = !settings.getHuggingFaceToken().trim().isEmpty();
        loadFunctions(context);
    }

    /**
     * The device line, the "Used by" lines and the delete warnings: resolved once
     * per change of what is installed, never on a progress tick. Each warning is the function's
     * feature load plan, so the page says what a load does; the plans read the model store, the
     * settings and the evidence files, so this runs off the main thread and the newest read wins.
     */
    private void loadFunctions(@NonNull Context context) {
        if (executor.isShutdown()) return;
        Context app = context.getApplicationContext();
        Map<String, TaiModelSpec> installed = installedAll;
        int generation = ++functionsGeneration;
        executor.execute(() -> {
            // Read before the models' env: probed facts, once read, stay for the process, so an env
            // read after a "probed" answer never carries the unprobed UNKNOWN.
            boolean gpuProbed = TaiPlatformCaps.cached(app).probed;
            TaiFunctionModels models = TaiFunctionModels.forContext(app);
            TaiFeaturePlans plans = TaiFeaturePlans.forContext(app, models);
            TaiFunctionRows.Planner planner = plans::plan;
            TaiFunctionLabels labels = new TaiFunctionLabels(app, installed);
            TaiFunction gpuCheck = null;
            if (offersGpuCheck(gpuProbed, models.env())) {
                try {
                    for (TaiFunction feature : TaiFeatureCheckRunner.featuresInUse(plans)) {
                        if (feature.usesChatModel()) {
                            gpuCheck = feature;
                            break;
                        }
                    }
                } catch (RuntimeException ignored) {
                    // no row: the check cannot be started from here
                }
            }
            final TaiFunction gpuCheckFor = gpuCheck;
            TaiDeviceCapabilities capabilities = TaiDeviceCapabilities.detect(app);
            String soc = capabilities.socModel == null || capabilities.socModel.trim().isEmpty() ? capabilities.model : capabilities.socModel;
            String device = TaiFunctionRows.deviceLine(
                app.getString(R.string.tai_fn_device_tier, models.env().tier.number()),
                models.env(), soc, Build.VERSION.RELEASE);
            Map<String, String> used = new HashMap<>();
            Map<String, String> warnings = new HashMap<>();
            for (String id : installed.keySet()) {
                used.put(id, TaiFunctionRows.usedByLine(models.usedBy(id), labels));
                String warning = TaiFunctionRows.deleteWarning(models, planner, id, labels);
                if (!warning.isEmpty()) warnings.put(id, warning);
            }
            handler.post(() -> {
                if (!isAdded() || generation != functionsGeneration) return;
                functionModels = models;
                gpuCheckFeature = gpuCheckFor;
                deviceLine = device;
                usedBy = used;
                deleteWarnings = warnings;
                rebuild();
            });
        });
    }

    /**
     * The model the runtime holds for the "In use" pill, from Model availability's presence read (the
     * runtime publishes it; no IPC wakes the runtime). Read off the main thread, like the file it is.
     */
    private void fetchLoadedModel(@NonNull Context context) {
        fetchLoadedModel(context, false);
    }

    private void fetchLoadedModel(@NonNull Context context, boolean onlyIfChanged) {
        if (executor.isShutdown()) return;
        Context app = context.getApplicationContext();
        executor.execute(() -> {
            TaiRuntimePresence.Snapshot presence = ModelAvailability.get(app).presence();
            String id = (presence.loaded || presence.loading) && presence.modelId != null
                && !presence.modelId.isEmpty() ? presence.modelId : null;
            String finalId = id;
            handler.post(() -> {
                if (!isAdded()) return;
                boolean changed = !java.util.Objects.equals(loadedId, finalId);
                loadedId = finalId;
                loadedModel.follow(app, finalId);
                if (changed || !onlyIfChanged) rebuild();
            });
        });
    }

    /** The benchmark leaderboard is a blocking read; fetch each chat row's speed pill off the main thread. */
    private void fetchBenchmarkSpeeds(@NonNull Context context) {
        if (executor.isShutdown()) return;
        Context app = context.getApplicationContext();
        executor.execute(() -> {
            JSONObject benchmarks;
            try {
                benchmarks = TaiManager.getInstance(app).benchHost().benchmarks();
            } catch (JSONException | RuntimeException e) {
                benchmarks = null;
            }
            Map<String, Double> speeds = TaiBenchLeaderboard.bestSpeedByModel(benchmarks);
            handler.post(() -> {
                if (!isAdded()) return;
                benchmarkSpeeds = speeds;
                rebuild();
            });
        });
    }

    // ---- the list ----

    private void rebuild() {
        Context context = getContext();
        if (context == null) return;
        // A deep link's row is ringed from the rebuild that shows it; the ring clears itself after a moment.
        String scrollTarget = null;
        if (pendingScrollKey != null) {
            scrollTarget = pendingScrollKey;
            highlightKey = pendingScrollKey;
            pendingScrollKey = null;
            handler.postDelayed(() -> {
                highlightKey = null;
                if (isAdded()) rebuild();
            }, HIGHLIGHT_MS);
        }
        List<TaiModelCentreAdapter.Item> items = new ArrayList<>();
        TaiLoadedModel.Card loaded = loadedModel.card();
        if (mode == MODE_MODEL && addModelPage(context, items, loaded)) {
            adapter.submit(items);
            return;
        }
        items.add(new TaiModelCentreAdapter.Item(TaiModelCentreAdapter.TYPE_HEADER, "header", "header|" + deviceLine,
            new TaiModelCentreAdapter.Header(deviceLine), false));
        if (mode == MODE_ALL) {
            addLoaded(context, items, loaded);
            addDownloads(context, items, null);
            addBanners(context, items);
            if (gpuCheckFeature != null) {
                addAction(items, ACTION_GPU_CHECK, R.string.tai_fn_gpu_check, R.string.tai_fn_gpu_check_summary);
            }
            addInstalled(context, items);
        } else {
            Set<String> busy = addDownloads(context, items, null);
            addBanners(context, items);
            addGetModels(context, items, busy);
            // A link or a file is how any model outside the catalogue arrives.
            String own = getString(R.string.tai_add_own_header);
            items.add(new TaiModelCentreAdapter.Item(TaiModelCentreAdapter.TYPE_SECTION, "own", "own|" + own,
                new TaiModelCentreAdapter.Section(own, "", ""), false));
            items.add(new TaiModelCentreAdapter.Item(TaiModelCentreAdapter.TYPE_LINK, "link",
                "link|" + linkText + "|" + linkError, new TaiModelCentreAdapter.LinkBar(linkText, linkError), false));
            items.add(new TaiModelCentreAdapter.Item(TaiModelCentreAdapter.TYPE_SETTING, "parallel", "parallel|" + parallel,
                parallel, false));
            addAction(items, ACTION_TOKEN, R.string.termux_ai_huggingface_token_title,
                tokenSet ? R.string.tai_token_saved_summary : R.string.tai_token_summary);
        }
        adapter.submit(items);
        if (scrollTarget != null) scrollToModel(scrollTarget);
    }

    private void addLoaded(@NonNull Context context, @NonNull List<TaiModelCentreAdapter.Item> items,
                           @Nullable TaiLoadedModel.Card loaded) {
        if (loaded == null) return;
        String name = new TaiFunctionLabels(context, installedAll).modelName(loaded.modelId);
        items.add(new TaiModelCentreAdapter.Item(TaiModelCentreAdapter.TYPE_LOADED, "loaded",
            name + "|" + loaded.signature(), new TaiModelCentreAdapter.Loaded(name, loaded), false));
    }

    /**
     * One model's page: the model as All models lists it, with Stop or Unload above it while it is the one
     * in memory, its own download while one runs (a changed window), and the GPU check where it is a
     * chat model's to run. Once the model is gone (deleted here) the page has nothing to say and closes,
     * when it is the page in front. A page opened on a model that is not there is All models, and this
     * returns false.
     */
    private boolean addModelPage(@NonNull Context context, @NonNull List<TaiModelCentreAdapter.Item> items,
                                 @Nullable TaiLoadedModel.Card loaded) {
        List<TaiModelCentreAdapter.Item> installed = new ArrayList<>();
        addInstalled(context, installed);
        TaiModelCentreAdapter.Item own = null;
        for (TaiModelCentreAdapter.Item item : installed) {
            if (item.type == TaiModelCentreAdapter.TYPE_MODEL && item.key.equals(modelKey)) own = item;
        }
        if (own == null) {
            if (!modelShown) {
                mode = MODE_ALL;
                modelKey = null;
                showTitle();
                return false;
            }
            if (isResumed() && !closing) {
                closing = true;
                handler.post(() -> {
                    closing = false;
                    if (isResumed()) requireActivity().getOnBackPressedDispatcher().onBackPressed();
                });
            }
            return true;
        }
        modelShown = true;
        showTitle();
        TaiModelCentreAdapter.ModelRow row = (TaiModelCentreAdapter.ModelRow) own.data;
        modelRow = row;
        TaiModelSpec spec = row == null ? null : row.installed;
        if (row == null || spec == null) {
            items.add(own);
            return true;
        }
        String lede = modelLede(context, row, spec);
        items.add(new TaiModelCentreAdapter.Item(TaiModelCentreAdapter.TYPE_PAGE_LINE, "lede", "lede|" + lede, lede, false));
        if (loaded != null && TaiFunctionRows.stripVision(loaded.modelId).equals(modelKey)) addLoaded(context, items, loaded);
        addDownloads(context, items, modelKey);
        // The rows come together, once what the model can run has been read: none of them moves down
        // for "Used for" a moment later.
        if (functionModels == null) return true;
        addUsedFor(context, items, spec);
        addModelSettings(context, items, row, spec);
        return true;
    }

    /** A model that is loaded to chat with: not speech, a voice, pictures or an embedder. */
    private boolean isChatModel(@NonNull TaiModelCentreAdapter.ModelRow row, @NonNull TaiModelSpec spec) {
        return !row.speech && !row.voiceOutput && !row.image && !isEmbedder(spec);
    }

    /** "Local · 98.6 MB · Fits this phone": where it is, its size, a chat model's runtime, and how it fits. */
    @NonNull
    private String modelLede(@NonNull Context context, @NonNull TaiModelCentreAdapter.ModelRow row, @NonNull TaiModelSpec spec) {
        List<String> parts = new ArrayList<>();
        parts.add(getString(R.string.tai_answer_local));
        TaiFunctionModels models = functionModels;
        if (TaiModelCentreRows.LAYERED_ROW_ID.equals(row.modelId) || (models != null && servedFunctions(spec).isEmpty())) {
            // No feature to switch says what it is (a picture model, the Layered photo's set, whose size
            // is not one file's): its line is the one its card has in All models.
            if (!row.subtitle.isEmpty()) parts.add(row.subtitle);
            return TextUtils.join(" · ", parts);
        }
        if (spec.sizeBytes > 0L) parts.add(TaiModelCentreRows.formatBytes(spec.sizeBytes));
        if (isChatModel(row, spec) && !row.pillBackend.isEmpty()) parts.add(row.pillBackend);
        if (models != null) {
            String fit = TaiFunctionRows.fitLine(TaiFunctionRows.fit(models.env(), spec.id, spec.sizeBytes),
                new TaiFunctionLabels(context, installedAll));
            if (!fit.isEmpty()) parts.add(fit);
        }
        return TextUtils.join(" · ", parts);
    }

    /** "Used for": a switch per feature the model can serve ({@link TaiModelUses}). */
    private void addUsedFor(@NonNull Context context, @NonNull List<TaiModelCentreAdapter.Item> items,
                            @NonNull TaiModelSpec spec) {
        TaiFunctionModels models = functionModels;
        if (models == null) return;
        List<TaiModelUses.Use> uses = TaiModelUses.of(models, modelInfo(spec), aServiceDictates ? null : voiceId);
        if (uses.isEmpty()) return;
        addHeading(items, GROUP_USED_FOR, R.string.tai_model_used_for);
        TaiFunctionLabels labels = new TaiFunctionLabels(context, installedAll);
        for (TaiModelUses.Use use : uses) {
            String summary = use.automatic ? getString(R.string.tai_centre_pill_in_use) + " · "
                + labels.text(TaiFunctionRows.Msg.AUTOMATIC_BARE) : "";
            addPageRow(items, new TaiModelCentreAdapter.PageRow(ACTION_USE + use.function.name(),
                labels.functionName(use.function), summary, use.on, false, GROUP_USED_FOR));
        }
    }

    /**
     * "Settings": what the model's kind has to set or open, which its menu holds in All models, and
     * Delete in a card of its own at the end.
     */
    private void addModelSettings(@NonNull Context context, @NonNull List<TaiModelCentreAdapter.Item> items,
                                  @NonNull TaiModelCentreAdapter.ModelRow row, @NonNull TaiModelSpec spec) {
        boolean inMemory = isChatModel(row, spec) && isLoaded(spec);
        int before = items.size();
        if (row.voiceOutput) {
            addPageRow(items, opens(ACTION_VOICE, R.string.tai_centre_voice_settings, ""));
        } else if (row.speech) {
            int window = TaiSpeechModels.windowSeconds(spec);
            if (TaiSpeechActions.otherWindow(spec) > 0 && window > 0) {
                addPageRow(items, opens(ACTION_WINDOW, R.string.speech_model_window_label,
                    getString(R.string.tai_fn_window_value, window)));
            }
        } else if (isChatModel(row, spec)) {
            if (!inMemory) addPageRow(items, opens(ACTION_LOAD, R.string.termux_ai_model_load_action, ""));
            addPageRow(items, opens(ACTION_PARAMETERS, R.string.termux_ai_model_tune_action, ""));
            addPageRow(items, opens(ACTION_BENCHMARK, R.string.tai_bench_title, row.pillSpeed));
            if (gpuCheckFeature != null) {
                addPageRow(items, opens(ACTION_GPU_CHECK, R.string.tai_fn_gpu_check, getString(R.string.tai_fn_gpu_check_summary)));
            }
        }
        // A heading only over rows: a model with nothing to set has Delete alone.
        if (items.size() > before) {
            String heading = getString(R.string.tai_fn_section_extras);
            items.add(before, new TaiModelCentreAdapter.Item(TaiModelCentreAdapter.TYPE_PAGE_HEADING, GROUP_SETTINGS,
                GROUP_SETTINGS + "|" + heading, heading, false));
        }
        // Delete is a card of its own, apart from what only opens something.
        addPageRow(items, new TaiModelCentreAdapter.PageRow(ACTION_DELETE, getString(inMemory
            ? R.string.termux_ai_model_delete_action_loaded : R.string.termux_ai_model_delete_action), "", null, true,
            GROUP_DELETE));
    }

    @NonNull
    private TaiModelCentreAdapter.PageRow opens(@NonNull String id, @StringRes int title, @NonNull String summary) {
        return new TaiModelCentreAdapter.PageRow(id, getString(title), summary, null, false, GROUP_SETTINGS);
    }

    private static void addPageRow(@NonNull List<TaiModelCentreAdapter.Item> items, @NonNull TaiModelCentreAdapter.PageRow row) {
        items.add(new TaiModelCentreAdapter.Item(TaiModelCentreAdapter.TYPE_PAGE_ROW, row.id, row.id + '|' + row.signature(),
            row, false));
    }

    private void addHeading(@NonNull List<TaiModelCentreAdapter.Item> items, @NonNull String key, @StringRes int title) {
        String text = getString(title);
        items.add(new TaiModelCentreAdapter.Item(TaiModelCentreAdapter.TYPE_PAGE_HEADING, key, key + "|" + text, text, false));
    }

    /** A tap on a row of a model's own page. */
    private boolean onModelPageAction(@NonNull Context context, @NonNull String id) {
        TaiModelCentreAdapter.ModelRow row = modelRow;
        TaiModelSpec spec = row == null ? null : row.installed;
        if (mode != MODE_MODEL || row == null || spec == null) return false;
        if (id.startsWith(ACTION_USE)) {
            toggleUse(context, spec, id.substring(ACTION_USE.length()));
        } else if (ACTION_WINDOW.equals(id)) {
            TaiSpeechActions.showWindowDialog(context, spec, TaiSpeechActions.otherWindow(spec), this::rebuild);
        } else if (ACTION_VOICE.equals(id)) {
            openVoiceSettings();
        } else if (ACTION_LOAD.equals(id)) {
            loadModel(context, spec.id);
        } else if (ACTION_PARAMETERS.equals(id)) {
            openParameters(spec);
        } else if (ACTION_BENCHMARK.equals(id)) {
            TaiBenchHomeFragment.open(getActivity(), spec.id);
        } else if (ACTION_DELETE.equals(id)) {
            confirmDelete(context, row, spec);
        } else {
            return false;
        }
        return true;
    }

    /** A "Used for" switch: on makes this model the feature's choice, off gives the choice back. */
    private void toggleUse(@NonNull Context context, @NonNull TaiModelSpec spec, @NonNull String functionName) {
        TaiFunctionModels models = functionModels;
        if (models == null) return;
        for (TaiModelUses.Use use : TaiModelUses.of(models, modelInfo(spec), aServiceDictates ? null : voiceId)) {
            if (!use.function.name().equals(functionName)) continue;
            Context app = context.getApplicationContext();
            if (use.function == TaiFunction.VOICE_TYPING) {
                // Dictation has no Automatic to go back to: without this model it is Android's.
                if (use.on) TaiRunsOn.dictateWithAndroid(app);
                else TaiRunsOn.dictateWith(app, spec.id);
            } else {
                models.set(use.function, TaiModelUses.pickAfterTap(use, spec.id));
            }
            loadInstalled(context);
            rebuild();
            return;
        }
    }

    @NonNull
    private static TaiFunctionModels.ModelInfo modelInfo(@NonNull TaiModelSpec spec) {
        Set<String> capabilities = new LinkedHashSet<>(spec.capabilities);
        capabilities.addAll(spec.sourceCapabilities);
        return new TaiFunctionModels.ModelInfo(spec.id, spec.sizeBytes, capabilities, spec.backend);
    }

    private void addAction(@NonNull List<TaiModelCentreAdapter.Item> items, @NonNull String id, @StringRes int title,
                           @StringRes int summary) {
        TaiModelCentreAdapter.Action action = new TaiModelCentreAdapter.Action(id, getString(title), getString(summary));
        items.add(new TaiModelCentreAdapter.Item(TaiModelCentreAdapter.TYPE_ACTION, id,
            id + "|" + action.summary, action, false));
    }

    @Override
    public void onAction(@NonNull String id) {
        Context context = getContext();
        if (context == null) return;
        if (onModelPageAction(context, id)) return;
        if (ACTION_GPU_CHECK.equals(id)) {
            // The feature check's result settles the GPU verdict.
            if (gpuCheckFeature != null) TaiBenchHomeFragment.openFeatureCheck(getActivity(), gpuCheckFeature);
        } else if (ACTION_ONLINE.equals(id)) {
            if (getActivity() instanceof SettingsActivity) {
                ((SettingsActivity) getActivity()).openScreen(TaiRemotePreferencesFragment.class,
                    R.string.tai_remote_screen_title, null);
            }
        } else {
            TaiHuggingFaceTokenDialog.show(context, () -> {
                if (!isAdded()) return;
                loadInstalled(context);
                rebuild();
            });
        }
    }

    @Override
    public void onLoadedAction() {
        Context context = getContext();
        if (context != null) loadedModel.act(context);
    }

    /** The catalogue as the Get models grouping reads it (what each entry is, by capability). */
    @NonNull
    private static List<TaiFunctionRows.CatalogItem> catalogueItems() {
        List<TaiFunctionRows.CatalogItem> out = new ArrayList<>();
        for (TaiModelCatalog.CatalogEntry entry : TaiModelCatalog.entries().values()) {
            Set<String> capabilities = new LinkedHashSet<>(entry.capabilities);
            capabilities.addAll(entry.sourceCapabilities);
            capabilities.addAll(entry.endpointCapabilities);
            out.add(new TaiFunctionRows.CatalogItem(new TaiFunctionModels.ModelInfo(entry.modelId, entry.sizeBytes,
                capabilities, entry.backend)));
        }
        return out;
    }

    /**
     * Add a model's list: the catalogue as "Suggested for this phone" and "Also available", minus what
     * is installed or downloading. Image generation has no group (spec §3.6). Each entry says its size, how it fits this phone and what
     * it can serve.
     */
    private void addGetModels(@NonNull Context context, @NonNull List<TaiModelCentreAdapter.Item> items,
                              @NonNull Set<String> busy) {
        TaiFunctionModels models = functionModels;
        if (models == null) return;
        TaiTierPolicy.Env env = models.env();
        Set<String> skip = new HashSet<>(installedAll.keySet());
        skip.addAll(busy);
        Map<TaiFunctionRows.Shelf, List<TaiFunctionRows.GetEntry>> shelves =
            TaiFunctionRows.shelves(TaiFunctionRows.getModels(env, catalogueItems(), skip));
        List<TaiFunctionRows.GetEntry> suggested = shelves.get(TaiFunctionRows.Shelf.SUGGESTED);
        List<TaiFunctionRows.GetEntry> also = shelves.get(TaiFunctionRows.Shelf.ALSO);
        // Nothing to download, so it leads what is suggested; once set up it is a row on Settings › AI.
        boolean online = !new TaiRemoteSettings(context).isConfigured();
        TaiFunctionLabels labels = new TaiFunctionLabels(context, installedAll);
        if (online || !suggested.isEmpty()) {
            addShelf(items, GROUP_SUGGESTED, R.string.tai_add_suggested_header);
            if (online) {
                TaiModelCentreAdapter.Action action = new TaiModelCentreAdapter.Action(ACTION_ONLINE,
                    getString(R.string.tai_remote_screen_title), getString(R.string.tai_add_online_summary), GROUP_SUGGESTED);
                items.add(new TaiModelCentreAdapter.Item(TaiModelCentreAdapter.TYPE_ACTION, action.id,
                    action.id + "|" + action.summary, action, false));
            }
            addShelfRows(context, items, labels, env, suggested, GROUP_SUGGESTED);
        }
        if (!also.isEmpty()) {
            addShelf(items, GROUP_ALSO, R.string.tai_add_also_header);
            addShelfRows(context, items, labels, env, also, GROUP_ALSO);
        }
        if (suggested.isEmpty() && also.isEmpty()) {
            items.add(new TaiModelCentreAdapter.Item(TaiModelCentreAdapter.TYPE_EMPTY, "empty-get", "empty-get",
                new TaiModelCentreAdapter.Empty("", getString(R.string.tai_fn_get_empty)), false));
        }
    }

    private void addShelf(@NonNull List<TaiModelCentreAdapter.Item> items, @NonNull String key, @StringRes int title) {
        String header = getString(title);
        items.add(new TaiModelCentreAdapter.Item(TaiModelCentreAdapter.TYPE_SECTION, key, key + "|" + header,
            new TaiModelCentreAdapter.Section(header, "", ""), false));
    }

    private void addShelfRows(@NonNull Context context, @NonNull List<TaiModelCentreAdapter.Item> items,
                              @NonNull TaiFunctionLabels labels, @NonNull TaiTierPolicy.Env env,
                              @NonNull List<TaiFunctionRows.GetEntry> entries, @NonNull String shelf) {
        // The rows of a shelf share one card, as the rows of a settings page's section do.
        for (TaiFunctionRows.GetEntry get : entries) {
            TaiModelCatalog.CatalogEntry entry = TaiModelCatalog.get(get.item.info.id);
            if (entry == null) continue;
            TaiModelCentreAdapter.ModelRow row = getRow(context, labels, env, get, entry);
            row.group = shelf;
            addModelRow(items, row);
        }
    }

    /**
     * One catalogue row: what the model turns on, then its size and, for one this phone was not
     * suggested, how it fits; the notes the old catalogue rows carried.
     */
    @NonNull
    private TaiModelCentreAdapter.ModelRow getRow(@NonNull Context context, @NonNull TaiFunctionLabels labels,
                                                  @NonNull TaiTierPolicy.Env env, @NonNull TaiFunctionRows.GetEntry get,
                                                  @NonNull TaiModelCatalog.CatalogEntry entry) {
        TaiFunctionRows.Group group = get.group;
        boolean speech = group == TaiFunctionRows.Group.SPEECH || group == TaiFunctionRows.Group.VOICE_OUTPUT;
        TaiModelCentreAdapter.ModelRow row = new TaiModelCentreAdapter.ModelRow(entry.modelId, speech, null, entry);
        row.voiceOutput = group == TaiFunctionRows.Group.VOICE_OUTPUT;
        row.highlighted = entry.modelId.equals(highlightKey);
        row.title = group == TaiFunctionRows.Group.SPEECH ? centreName(entry.modelId, entry.displayName, null, true) : entry.displayName;
        String size = entry.sizeEstimate == null || entry.sizeEstimate.isEmpty()
            ? TaiModelCentreRows.formatBytes(entry.sizeBytes) : entry.sizeEstimate;
        // What it turns on says what kind it is; a model no feature here uses still says its kind.
        String turnsOn = TaiFunctionRows.forLine(env, get.item.info, labels);
        row.subtitle = !turnsOn.isEmpty() ? turnsOn : getString(group == TaiFunctionRows.Group.SPEECH
            ? R.string.tai_centre_kind_speech : group == TaiFunctionRows.Group.VOICE_OUTPUT ? R.string.tai_centre_kind_voice
            : group == TaiFunctionRows.Group.SEARCH ? R.string.tai_centre_kind_embeddings : R.string.tai_centre_kind_chat);
        if (group == TaiFunctionRows.Group.ASSISTANTS || group == TaiFunctionRows.Group.SEARCH) {
            row.pillBackend = backendPill(entry.backend);
        }
        List<String> facts = new ArrayList<>();
        facts.add(size);
        if (group == TaiFunctionRows.Group.VOICE_OUTPUT) facts.add(getString(R.string.tai_centre_voice_names));
        boolean gpuModel = group == TaiFunctionRows.Group.SPEECH && TaiSpeechActions.isGpuModel(entry.modelId);
        TaiSpeechGpuAdvice.Advice gpuAdvice = gpuModel ? TaiSpeechGpuAdvice.forContext(context, entry.modelId) : null;
        // The heading says a suggested one fits, so only a caution is said there ("When the phone has
        // room"); the GPU model's line is its own advice, not the tier's.
        String fit = gpuModel || (get.suggested && get.fit == TaiFunctionRows.Fit.FITS) ? ""
            : TaiFunctionRows.fitLine(get.fit, labels);
        if (!fit.isEmpty()) facts.add(fit);
        row.extra = TaiFunctionRows.join(facts, " · ");
        row.installable = entry.downloadAvailable;
        row.installing = installing.contains(entry.modelId);

        String error = errors.get(entry.modelId);
        boolean gatedNote = false;
        if (error != null) {
            row.note = error;
            row.noteIsError = true;
            // The failed download said it in the app's language, which needsToken cannot read.
            gatedNote = error.equals(getString(R.string.tai_centre_gated_note));
        } else if (gpuAdvice != null) {
            row.note = TaiSpeechActions.gpuAdviceLine(context, gpuAdvice, false);
            row.dimmed = gpuAdvice == TaiSpeechGpuAdvice.Advice.NO_GPU;
            if (gpuAdvice == TaiSpeechGpuAdvice.Advice.RECOMMENDED) row.pillPrimary = getString(R.string.speech_gpu_advice_recommended);
        } else if (TaiModelCatalog.PARAKEET_TDT_V3_ID.equals(entry.modelId)) {
            String warning = TaiSpeechActions.parakeetRamWarning(context, deviceMemory(context));
            row.note = warning == null ? "" : warning;
        } else if (group == TaiFunctionRows.Group.SPEECH && TaiSpeechActions.isSmall(entry.modelId) && deviceMemory(context) > 0L
            && deviceMemory(context) < TaiSpeechActions.SMALL_MIN_MEMORY_BYTES) {
            row.note = getString(R.string.tai_centre_small_ram_note);
        } else if (!entry.downloadAvailable) {
            row.note = entry.unavailableReason == null ? "" : entry.unavailableReason;
        } else if (entry.gated && new TaiSettings(context).getHuggingFaceToken().trim().isEmpty()) {
            row.note = getString(R.string.tai_centre_gated_note);
            gatedNote = true;
        }
        row.tokenAction = TaiModelCentreRows.showsTokenAction(gatedNote, error);
        return row;
    }

    /** One row per function the platform allows; a tap opens that function's picker sheet. */
    /** Brings a deep-linked model row to the top of the list once it is there. */
    private void scrollToModel(@NonNull String modelId) {
        RecyclerView list = listView;
        int position = adapter.positionOfModel(modelId);
        if (list == null || position < 0) return;
        float density = getResources().getDisplayMetrics().density;
        list.post(() -> {
            RecyclerView.LayoutManager manager = list.getLayoutManager();
            if (manager instanceof LinearLayoutManager) {
                ((LinearLayoutManager) manager).scrollToPositionWithOffset(position, Math.round(16 * density));
            } else {
                list.scrollToPosition(position);
            }
        });
    }

    /** The Downloads section, while anything is on its way, paused or failed. Returns the model
     *  ids it lists, which the catalogue segments leave out. */
    @NonNull
    private Set<String> addDownloads(@NonNull Context context, @NonNull List<TaiModelCentreAdapter.Item> items,
                                     @Nullable String onlyModel) {
        List<TaiDownloadHub.Snapshot> shown = new ArrayList<>();
        for (TaiDownloadHub.Snapshot item : downloads) {
            // A model's page shows that model's download alone.
            if (onlyModel != null && !onlyModel.equals(item.modelId)) continue;
            if (TaiModelCentreRows.isShown(TaiModelCentreRows.Input.of(item))) shown.add(item);
        }
        // Running first, then the line in order, then what waits for the person.
        Collections.sort(shown, (a, b) -> {
            int rank = Integer.compare(rank(a), rank(b));
            if (rank != 0) return rank;
            return Integer.compare(a.queuePosition, b.queuePosition);
        });
        Set<String> ids = new HashSet<>();
        Set<String> busy = new HashSet<>();
        if (!shown.isEmpty()) {
            int running = 0;
            int waiting = 0;
            for (TaiDownloadHub.Snapshot item : shown) {
                TaiModelCentreRows.Phase phase = TaiModelCentreRows.phaseOf(TaiModelCentreRows.Input.of(item));
                if (phase == TaiModelCentreRows.Phase.DOWNLOADING || phase == TaiModelCentreRows.Phase.CHECKING) running++;
                else if (phase == TaiModelCentreRows.Phase.WAITING) waiting++;
            }
            String slots = running == 0 && waiting == 0 ? ""
                : waiting > 0 ? getString(R.string.tai_centre_slots_waiting, running, parallel, waiting)
                : getString(R.string.tai_centre_slots, running, parallel);
            String free = getString(R.string.tai_centre_free_space, TaiModelCentreRows.formatBytes(freeBytes(context)));
            items.add(new TaiModelCentreAdapter.Item(TaiModelCentreAdapter.TYPE_SECTION, "downloads",
                "downloads|" + free + "|" + slots,
                new TaiModelCentreAdapter.Section(getString(R.string.tai_centre_downloads_header), free, slots), false));
            for (TaiDownloadHub.Snapshot item : shown) {
                ids.add(item.id);
                busy.add(item.modelId);
                TaiModelCentreRows.State state = TaiModelCentreRows.stateFor(context, item);
                boolean voice = TaiModelCatalog.ttsEntries().containsKey(item.modelId);
                boolean speech = voice || item.isSpeech() || TaiModelCatalog.speechEntries().containsKey(item.modelId);
                String title = voice ? item.displayName
                    : centreName(item.modelId, item.displayName, item.record.optString("path", ""), speech);
                long size = item.totalBytes > 0L ? item.totalBytes : catalogueSize(item.modelId);
                String subtitle = voice ? voiceKindLine(context, size)
                    : TaiModelCatalog.embeddingEntries().containsKey(item.modelId) ? embeddingKindLine(context, size)
                    : kindLine(context, speech, size, !TaiModelCatalog.entries().containsKey(item.modelId));
                String signature = title + '|' + subtitle + '|' + state.phase + '|' + state.pill + '|' + state.metaStart
                    + '|' + state.metaEnd + '|' + state.bar + '|' + state.progress + '|' + state.actions;
                items.add(new TaiModelCentreAdapter.Item(TaiModelCentreAdapter.TYPE_DOWNLOAD, item.id, signature,
                    new TaiModelCentreAdapter.DownloadRow(item, state, title, subtitle, speech),
                    !knownTransfers.contains(item.id)));
            }
        }
        // A row that left (cancelled, installed) may come back later; let it arrive again then.
        for (String id : shownTransfers) {
            if (!ids.contains(id)) {
                adapter.forgetArrival(TaiModelCentreAdapter.TYPE_DOWNLOAD, id);
                knownTransfers.remove(id);
            }
        }
        shownTransfers.clear();
        shownTransfers.addAll(ids);
        return busy;
    }

    private static int rank(@NonNull TaiDownloadHub.Snapshot item) {
        switch (TaiModelCentreRows.phaseOf(TaiModelCentreRows.Input.of(item))) {
            case DOWNLOADING: return 0;
            case CHECKING: return 0;
            case WAITING: return 1;
            case PAUSED: return 2;
            default: return 3;
        }
    }

    private void addBanners(@NonNull Context context, @NonNull List<TaiModelCentreAdapter.Item> items) {
        for (Map.Entry<String, Boolean> entry : banners.entrySet()) {
            String modelId = entry.getKey();
            // A voice model needs no "use as" choice: it simply speaks once installed.
            if (TaiModelCatalog.ttsEntries().containsKey(modelId)) continue;
            boolean speech = entry.getValue();
            TaiModelSpec spec = installedAll.get(modelId);
            String name = spec == null ? modelId : centreName(modelId, spec.displayName, spec.localPath, speech);
            String action;
            if (speech) action = modelId.equals(voiceId) ? "" : getString(R.string.tai_centre_use_voice);
            else if (spec != null && isEmbedder(spec)) action = ""; // served on demand, never a chat default
            else action = modelId.equals(assistantId) ? "" : getString(R.string.tai_centre_use_default);
            String text = getString(R.string.tai_centre_installed_banner, name);
            items.add(new TaiModelCentreAdapter.Item(TaiModelCentreAdapter.TYPE_BANNER, modelId, text + '|' + action,
                new TaiModelCentreAdapter.Banner(modelId, speech, text, action), true));
        }
    }

    private void addInstalled(@NonNull Context context, @NonNull List<TaiModelCentreAdapter.Item> items) {
        List<TaiModelSpec> chat = new ArrayList<>(installedChat);
        // The Assistant's first, then by name: the model a person uses most sits on top.
        Collections.sort(chat, (a, b) -> {
            boolean aa = a.id.equals(assistantId);
            boolean ba = b.id.equals(assistantId);
            if (aa != ba) return aa ? -1 : 1;
            return a.displayName.compareToIgnoreCase(b.displayName);
        });
        for (TaiModelSpec spec : chat) {
            TaiModelCentreAdapter.ModelRow row = new TaiModelCentreAdapter.ModelRow(spec.id, false, spec, TaiModelCatalog.get(spec.id));
            row.title = readableName(spec.id, spec.displayName);
            boolean embedder = isEmbedder(spec);
            row.subtitle = embedder ? embeddingKindLine(context, spec.sizeBytes)
                : kindLine(context, false, spec.sizeBytes, !TaiModelCatalog.entries().containsKey(spec.id));
            row.pillPrimary = embedder ? "" : isLoaded(spec) ? getString(R.string.tai_centre_pill_in_use) : "";
            row.pillBackend = backendPill(spec.backend);
            Double speed = benchmarkSpeeds.get(spec.id);
            row.pillSpeed = speed == null ? "" : getString(R.string.tai_bench_tps, TaiBenchLeaderboard.formatTpsValue(speed));
            row.extra = usedBy.getOrDefault(spec.id, "");
            addModelRow(items, row);
        }
        List<TaiModelSpec> speech = new ArrayList<>(installedSpeech);
        Collections.sort(speech, (a, b) -> {
            boolean av = a.id.equals(voiceId);
            boolean bv = b.id.equals(voiceId);
            return av == bv ? 0 : av ? -1 : 1;
        });
        for (TaiModelSpec spec : speech) {
            TaiModelCentreAdapter.ModelRow row = new TaiModelCentreAdapter.ModelRow(spec.id, true, spec, TaiModelCatalog.get(spec.id));
            row.title = centreName(spec.id, spec.displayName, spec.localPath, true);
            int window = TaiSpeechModels.windowSeconds(spec);
            StringBuilder subtitle = new StringBuilder(kindLine(context, true, spec.sizeBytes, false));
            if (window > 0) subtitle.append(" · ").append(getString(R.string.speech_model_window_summary, window));
            if (spec.id.equals(voiceId)) subtitle.append(" · ").append(getString(R.string.tai_centre_meta_voice_input));
            row.subtitle = subtitle.toString();
            row.pillPrimary = spec.id.equals(voiceId) ? getString(R.string.tai_centre_pill_in_use) : "";
            row.extra = usedBy.getOrDefault(spec.id, "");
            addModelRow(items, row);
        }
        for (TaiModelSpec spec : installedVoice) {
            TaiModelCentreAdapter.ModelRow row = new TaiModelCentreAdapter.ModelRow(spec.id, true, spec, TaiModelCatalog.get(spec.id));
            row.voiceOutput = true;
            row.title = spec.displayName;
            row.subtitle = voiceKindLine(context, spec.sizeBytes) + " · " + new TaiSettings(context).getTtsVoice();
            row.extra = usedBy.getOrDefault(spec.id, "");
            addModelRow(items, row);
        }
        if (!installedImage.isEmpty()) {
            String header = getString(R.string.tai_centre_image_header);
            items.add(new TaiModelCentreAdapter.Item(TaiModelCentreAdapter.TYPE_SECTION, "image-models", "image-models|" + header,
                new TaiModelCentreAdapter.Section(header, "", getString(R.string.tai_centre_image_sub)), false));
            for (TaiModelSpec spec : installedImage) {
                TaiModelCentreAdapter.ModelRow row = new TaiModelCentreAdapter.ModelRow(spec.id, false, spec, null);
                row.image = true;
                row.title = spec.displayName;
                StringBuilder subtitle = new StringBuilder(getString(R.string.tai_centre_kind_image))
                    .append(" · ").append(TaiModelCentreRows.imageFamily(spec.architecture));
                if (spec.sizeBytes > 0L) subtitle.append(" · ").append(TaiModelCentreRows.formatBytes(spec.sizeBytes));
                row.subtitle = subtitle.toString();
                addModelRow(items, row);
            }
        }
        if (!installedDepth.isEmpty() || installedLayered != null) {
            String header = getString(R.string.tai_centre_depth_header);
            items.add(new TaiModelCentreAdapter.Item(TaiModelCentreAdapter.TYPE_SECTION, "depth-models", "depth-models|" + header,
                new TaiModelCentreAdapter.Section(header, "", getString(R.string.tai_centre_depth_sub)), false));
            for (TaiModelSpec spec : installedDepth) {
                // Nothing to load, make default or tune: only Delete, like an image model.
                TaiModelCentreAdapter.ModelRow row = new TaiModelCentreAdapter.ModelRow(spec.id, false, spec, null);
                row.image = true;
                row.title = spec.displayName;
                StringBuilder subtitle = new StringBuilder(getString(R.string.tai_centre_kind_depth));
                if (spec.sizeBytes > 0L) subtitle.append(" · ").append(TaiModelCentreRows.formatBytes(spec.sizeBytes));
                row.subtitle = subtitle.toString();
                addModelRow(items, row);
            }
            if (installedLayered != null) {
                // One row for the whole set; Delete removes all of it.
                TaiModelCentreAdapter.ModelRow row = new TaiModelCentreAdapter.ModelRow(
                    TaiModelCentreRows.LAYERED_ROW_ID, false, installedLayered, null);
                row.image = true;
                row.title = getString(R.string.tai_centre_layered_title);
                row.subtitle = getString(R.string.tai_centre_layered_sub);
                addModelRow(items, row);
            }
        }
        if (chat.isEmpty() && speech.isEmpty() && installedVoice.isEmpty() && installedImage.isEmpty()
                && installedDepth.isEmpty() && installedLayered == null) {
            items.add(new TaiModelCentreAdapter.Item(TaiModelCentreAdapter.TYPE_EMPTY, "empty-installed", "empty-installed",
                new TaiModelCentreAdapter.Empty(getString(R.string.tai_centre_empty_installed_title),
                    getString(R.string.tai_fn_empty_installed_summary)), false));
        }
    }

    /** Whether this is the model in memory, which the runtime may name with a scope ("-vision"). */
    private boolean isLoaded(@NonNull TaiModelSpec spec) {
        return loadedId != null && ModelAvailability.sameModel(spec.id, loadedId);
    }

    private void addModelRow(@NonNull List<TaiModelCentreAdapter.Item> items, @NonNull TaiModelCentreAdapter.ModelRow row) {
        if (row.modelId.equals(highlightKey)) row.highlighted = true;
        items.add(new TaiModelCentreAdapter.Item(TaiModelCentreAdapter.TYPE_MODEL, row.modelId, row.signature(), row, false));
    }

    /** An installed embedding-only model: served on demand, so no load, default or tuning. */
    private static boolean isEmbedder(@NonNull TaiModelSpec spec) {
        return spec.capabilities.contains(TaiModelSpec.CAPABILITY_TEXT_EMBEDDINGS)
            && !spec.capabilities.contains(TaiModelSpec.CAPABILITY_TEXT_CHAT);
    }

    /** "embeddings · 175 MB". */
    @NonNull
    private static String embeddingKindLine(@NonNull Context context, long sizeBytes) {
        StringBuilder line = new StringBuilder(context.getString(R.string.tai_centre_kind_embeddings));
        if (sizeBytes > 0L) line.append(" · ").append(TaiModelCentreRows.formatBytes(sizeBytes));
        return line.toString();
    }

    /** "voice · 90 MB". */
    @NonNull
    private static String voiceKindLine(@NonNull Context context, long sizeBytes) {
        StringBuilder line = new StringBuilder(context.getString(R.string.tai_centre_kind_voice));
        if (sizeBytes > 0L) line.append(" · ").append(TaiModelCentreRows.formatBytes(sizeBytes));
        return line.toString();
    }

    /** "chat · 2.4 GB", "speech · 97 MB", "chat · 2.1 GB · from link". */
    @NonNull
    private String kindLine(@NonNull Context context, boolean speech, long sizeBytes, boolean fromLink) {
        StringBuilder line = new StringBuilder(context.getString(speech ? R.string.tai_centre_kind_speech : R.string.tai_centre_kind_chat));
        if (sizeBytes > 0L) line.append(" · ").append(TaiModelCentreRows.formatBytes(sizeBytes));
        if (fromLink) line.append(" · ").append(context.getString(R.string.tai_centre_kind_from_link));
        return line.toString();
    }

    /**
     * A speech model's name as the centre shows it: the engine, then the plain size and language
     * ("Whisper Base · English", "Parakeet · Many languages"), so the rows read alike whatever
     * the catalogue calls them. Chat models keep their own name.
     */
    @NonNull
    static String centreName(@NonNull String modelId, @Nullable String displayName, @Nullable String path, boolean speech) {
        if (!speech) return readableName(modelId, displayName);
        String plain = TaiSpeechModels.plainName(modelId, displayName, path);
        return TaiSpeechActions.isWhisper(modelId) ? "Whisper " + plain : plain;
    }

    /**
     * A chat model's name: its display name, or, when that is empty or just the id (an imported
     * model is named after its id), the id read as words: split on - and _, known acronyms
     * restored, a trailing backend word in brackets ("mobilemoe-s-sft-mnn" is "MobileMoE S SFT (MNN)").
     * Other words are title-cased; nothing is hidden or merged.
     */
    @NonNull
    static String readableName(@NonNull String modelId, @Nullable String displayName) {
        String name = displayName == null ? "" : displayName.trim();
        if (!name.isEmpty() && !name.equalsIgnoreCase(modelId)) return name;
        String[] words = modelId.trim().split("[-_\\s]+");
        StringBuilder out = new StringBuilder();
        String backend = null;
        for (int i = 0; i < words.length; i++) {
            String word = words[i];
            if (word.isEmpty()) continue;
            String lower = word.toLowerCase(java.util.Locale.ROOT);
            if (i == words.length - 1 && i > 0 && (lower.equals("mnn") || lower.equals("gguf") || lower.equals("litert"))) {
                backend = lower.equals("litert") ? "LiteRT" : lower.toUpperCase(java.util.Locale.ROOT);
                continue;
            }
            if (out.length() > 0) out.append(' ');
            switch (lower) {
                case "mobilemoe": out.append("MobileMoE"); break;
                case "sft": case "llm": case "moe": case "it": case "lm": out.append(lower.toUpperCase(java.util.Locale.ROOT)); break;
                default:
                    out.append(word.length() == 1 ? word.toUpperCase(java.util.Locale.ROOT)
                        : Character.toUpperCase(word.charAt(0)) + word.substring(1));
            }
        }
        if (backend != null) out.append(out.length() > 0 ? " (" + backend + ")" : backend);
        return out.length() == 0 ? modelId : out.toString();
    }

    /** The row's backend pill text ("LiteRT", "MNN"), or "" for a backend this build does not name. */
    @NonNull
    private String backendPill(@Nullable String backend) {
        if (TaiModelSpec.BACKEND_LITERT_LM.equals(backend)) return getString(R.string.tai_centre_pill_backend_litert);
        if (TaiModelSpec.BACKEND_MNN_LLM.equals(backend)) return getString(R.string.tai_centre_pill_backend_mnn);
        return "";
    }

    private static long catalogueSize(@NonNull String modelId) {
        TaiModelCatalog.CatalogEntry entry = TaiModelCatalog.get(modelId);
        return entry == null ? 0L : entry.sizeBytes;
    }

    private long deviceMemory(@NonNull Context context) {
        if (deviceMemoryBytes < 0L) deviceMemoryBytes = TaiDeviceCapabilities.detect(context).memoryBytes;
        return deviceMemoryBytes;
    }

    /** The volume the models directory lives on (the nearest existing parent, for a fresh install). */
    @NonNull
    private static File modelsVolume(@NonNull Context context) {
        File probe = new TaiModelStore(context).getModelsDirectory();
        while (probe != null && !probe.exists()) probe = probe.getParentFile();
        return probe == null ? context.getFilesDir() : probe;
    }

    private static long freeBytes(@NonNull Context context) {
        return modelsVolume(context).getUsableSpace();
    }

    /**
     * The pre-check Install runs before it asks for anything: the same rule the engine applies
     * when a download starts (the file plus a reserve, so the phone is never filled to the last
     * byte). Returns the refusal line, or null when it fits.
     */
    @Nullable
    @VisibleForTesting
    static String spaceRefusal(@NonNull Context context, long usableBytes, long totalBytes, long neededBytes) {
        TaiDownloadQueue.SpaceCheck space = TaiDownloadQueue.checkSpace(usableBytes, totalBytes, neededBytes, 0L);
        if (space.fits) return null;
        return context.getString(R.string.tai_centre_needs_space,
            TaiModelCentreRows.formatBytes(space.requiredBytes), TaiModelCentreRows.formatBytes(space.freeBytes));
    }

    // ---- link bar ----

    @Override
    public void onLinkAdd(@NonNull String text, @NonNull View source) {
        Context context = getContext();
        if (context == null) return;
        if (text.trim().isEmpty()) {
            linkError = getString(R.string.tai_centre_link_empty);
            TaiMotion.shake(source);
            rebuild();
            return;
        }
        String error = importFlow.submitLink(text);
        if (error != null) {
            linkError = error;
            TaiMotion.shake(source);
        } else {
            linkError = "";
            linkText = "";
            hideKeyboard(source);
        }
        rebuild();
    }

    @Override
    public void onLinkFile() {
        importFlow.startFile();
    }

    @Override
    public void onLinkMore(@NonNull View anchor) {
        PopupMenu menu = new PopupMenu(anchor.getContext(), anchor, Gravity.END);
        menu.getMenu().add(Menu.NONE, 1, Menu.NONE, R.string.tai_centre_link_folder);
        menu.setOnMenuItemClickListener(item -> {
            importFlow.startFolder();
            return true;
        });
        menu.show();
    }

    @Override
    public void onLinkTextChanged(@NonNull String text) {
        linkText = text;
        // The refusal was about the old text; it goes as soon as the text changes. The list is
        // rebuilt only when there was one to clear, so typing never rebinds the field.
        if (!linkError.isEmpty()) {
            linkError = "";
            handler.post(this::rebuild);
        }
    }

    private void hideKeyboard(@NonNull View view) {
        InputMethodManager imm = (InputMethodManager) view.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
    }

    // ---- settings ----

    @Override
    public void onParallelSelected(int value) {
        Context context = getContext();
        if (context == null) return;
        new TaiSettings(context).setDownloadParallel(value);
        parallel = new TaiSettings(context).getDownloadParallel();
        // A raised limit starts the next in line now, not at the next status change.
        TaiDownloadEngine.getInstance(context).pump();
        rebuild();
    }

    // ---- downloads ----

    @Override
    public void onDownloadAction(@NonNull TaiDownloadHub.Snapshot snapshot, @NonNull TaiModelCentreRows.Action action,
                                 @NonNull View source) {
        Context context = getContext();
        if (context == null) return;
        if (action == TaiModelCentreRows.Action.PAUSE) TaiMotion.tick(source);
        if (action == TaiModelCentreRows.Action.CANCEL && snapshot.bytesRead > 0L
            && !TaiModelStore.STATE_FAILED.equals(snapshot.status)) {
            // Cancel deletes what has arrived; a mis-tap on a 3 GB download deserves a question.
            new MaterialAlertDialogBuilder(context)
                .setTitle(getString(R.string.tai_centre_cancel_title, snapshot.displayName))
                .setMessage(getString(R.string.tai_centre_cancel_message, TaiModelCentreRows.formatBytes(snapshot.bytesRead)))
                .setPositiveButton(R.string.tai_centre_cancel_confirm, (dialog, which) -> runDownloadAction(context, snapshot, action))
                .setNegativeButton(R.string.tai_centre_cancel_keep, null)
                .show();
            return;
        }
        runDownloadAction(context, snapshot, action);
    }

    private void runDownloadAction(@NonNull Context context, @NonNull TaiDownloadHub.Snapshot snapshot,
                                   @NonNull TaiModelCentreRows.Action action) {
        if (executor.isShutdown()) return;
        Context app = context.getApplicationContext();
        String modelId = snapshot.modelId;
        executor.execute(() -> {
            JSONObject result = null;
            try {
                String body = new JSONObject().put("modelId", modelId).toString();
                TaiManager manager = TaiManager.getInstance(app);
                switch (action) {
                    case PAUSE: result = manager.modelManagement().pauseDownload(body); break;
                    case RESUME:
                    case RETRY: result = manager.modelManagement().resumeDownload(body); break;
                    case START_NOW: result = manager.modelManagement().prioritizeDownload(body); break;
                    default: result = manager.modelManagement().cancelDownload(body); break;
                }
            } catch (JSONException | RuntimeException ignored) {
            }
            JSONObject finalResult = result;
            handler.post(() -> {
                Context current = getContext();
                if (current == null) return;
                // Success needs no word: the hub pushes the new state to the row at once.
                if (finalResult == null || !finalResult.optBoolean("ok", false)) {
                    AppNotice.show(current, TaiFailureText.of(current, finalResult, R.string.termux_ai_model_action_failed), true);
                }
            });
        });
    }

    // ---- install ----

    /** Where an install request stands; always delivered on the main thread. */
    interface InstallListener {
        /** {@code installing}: the request is on its way. Else done, with {@code error} null on success. */
        void onInstallState(@NonNull String modelId, boolean installing, @Nullable String error);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService INSTALLER = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "tai-model-install");
        thread.setDaemon(true);
        return thread;
    });

    @Override
    public void onInstall(@NonNull TaiModelCentreAdapter.ModelRow row, @NonNull View source) {
        Context context = getContext();
        TaiModelCatalog.CatalogEntry entry = row.entry;
        if (context == null || entry == null || row.installing) return;
        TaiMotion.tick(source);
        installEntry(context, entry, (modelId, working, error) -> {
            if (!isAdded()) return;
            if (working) {
                // Said on the row itself, before anything starts; the pill shakes where it was tapped.
                errors.remove(modelId);
                installing.add(modelId);
            } else {
                installing.remove(modelId);
                if (error != null) {
                    errors.put(modelId, error);
                    if (source.isAttachedToWindow()) TaiMotion.shake(source);
                } else {
                    loadInstalled(requireContext());
                }
            }
            rebuild();
        });
    }

    /**
     * Starts the download of a catalogue entry, the way the Centre's Install button and the function
     * picker sheet both do: a voice model is a plain download, a Whisper model first asks size,
     * language and window, anything else just starts. {@code context} must be an activity (the Whisper
     * sheet is a dialog).
     */
    static void installEntry(@NonNull Context context, @NonNull TaiModelCatalog.CatalogEntry entry,
                             @NonNull InstallListener listener) {
        String modelId = entry.modelId;
        if (TaiModelCatalog.ttsEntries().containsKey(modelId)) {
            // A voice model needs no window and no "use for" choice.
            requestInstall(context, modelId, false, 0, listener);
            return;
        }
        boolean speech = entry.endpointCapabilities.contains(TaiModelSpec.CAPABILITY_SPEECH_TO_TEXT)
            || TaiModelCatalog.speechEntries().containsKey(modelId);
        if (speech && TaiSpeechActions.isWhisper(modelId)) {
            TaiSpeechInstallSheet.show(context, modelId, new TaiSettings(context).getSttWindowSeconds(),
                TaiDeviceCapabilities.detect(context).memoryBytes,
                new TaiModelStore(context.getApplicationContext()).getInstalledUserModels().keySet(),
                TaiSpeechModels.activeModelId(context),
                (chosen, window) -> requestInstall(context, chosen, true, window, listener));
            return;
        }
        requestInstall(context, modelId, speech, speech ? TaiSpeechActions.PARAKEET_WINDOW_SECONDS : 0, listener);
    }

    /**
     * The request itself: the space pre-check the engine would apply anyway (so a refusal is said
     * before anything starts), then the download call off the main thread. A speech model that is
     * already here (the Whisper sheet can land on one) is a choice of voice model, not a download.
     */
    static void requestInstall(@NonNull Context context, @NonNull String modelId, boolean speech, int windowSeconds,
                               @NonNull InstallListener listener) {
        Context app = context.getApplicationContext();
        TaiModelCatalog.CatalogEntry entry = TaiModelCatalog.get(modelId);
        if (entry == null) return;
        TaiModelSpec already = new TaiModelStore(app).getInstalledUserModels().get(modelId);
        if (already != null) {
            if (speech) {
                TaiSpeechModels.activate(new TaiSettings(app), already.id);
                AppNotice.show(app, app.getString(R.string.tai_centre_now_voice,
                    centreName(already.id, already.displayName, already.localPath, true)), false);
            }
            listener.onInstallState(modelId, false, null);
            return;
        }
        long needed = windowSeconds > 0 ? entry.withWindow(windowSeconds).sizeBytes : entry.sizeBytes;
        File volume = modelsVolume(app);
        String refusal = spaceRefusal(app, volume.getUsableSpace(), volume.getTotalSpace(), needed);
        if (refusal != null) {
            listener.onInstallState(modelId, false, refusal);
            return;
        }
        listener.onInstallState(modelId, true, null);
        boolean firstVoiceModel = speech && TaiSpeechModels.installed(new TaiModelStore(app)).isEmpty();
        INSTALLER.execute(() -> {
            JSONObject result = null;
            try {
                if (!speech) {
                    result = TaiManager.getInstance(app).modelManagement().downloadCatalogModel(modelId);
                } else if (firstVoiceModel && noPendingVoiceChoice(app)) {
                    // The first speech model on the phone becomes the one voice input uses as
                    // soon as it lands; later ones wait for "Use for...".
                    result = TaiSpeechModels.startDownload(app, modelId, windowSeconds);
                } else {
                    result = TaiManager.getInstance(app).modelManagement().downloadSpeechModel(modelId, windowSeconds);
                }
            } catch (JSONException | RuntimeException ignored) {
            }
            JSONObject finalResult = result;
            MAIN.post(() -> {
                String failure = null;
                if (finalResult == null || !finalResult.optBoolean("ok", false)) {
                    failure = TaiFailureText.of(app, finalResult, R.string.termux_ai_model_action_failed);
                }
                listener.onInstallState(modelId, false, failure);
            });
        });
    }

    /** A window switch or an earlier first download already holds the one pending voice choice. */
    private static boolean noPendingVoiceChoice(@NonNull Context context) {
        String pending = new TaiSettings(context).getSttPendingDownloadJson();
        return pending == null || pending.isEmpty();
    }

    // ---- installed models ----

    /** The row's Delete button: the confirmation the row's kind needs, as its menu's Delete opens. */
    @Override
    public void onModelDelete(@NonNull TaiModelCentreAdapter.ModelRow row) {
        Context context = getContext();
        TaiModelSpec spec = row.installed;
        if (context == null || spec == null) return;
        confirmDelete(context, row, spec);
    }

    private void confirmDelete(@NonNull Context context, @NonNull TaiModelCentreAdapter.ModelRow row,
                               @NonNull TaiModelSpec spec) {
        if (row.voiceOutput) {
            confirmDeleteVoice(context, spec);
        } else if (row.speech) {
            confirmDeleteSpeech(context, spec);
        } else if (TaiModelCentreRows.LAYERED_ROW_ID.equals(row.modelId)) {
            confirmDeleteLayered(context);
        } else if (!row.image && !isEmbedder(spec) && isLoaded(spec)) {
            AppNotice.show(context, R.string.termux_ai_model_delete_loaded_warning, true);
        } else {
            confirmDeleteChat(context, spec);
        }
    }

    @Override
    public void onModelMenu(@NonNull TaiModelCentreAdapter.ModelRow row, @NonNull View anchor) {
        Context context = getContext();
        TaiModelSpec spec = row.installed;
        if (context == null || spec == null) return;
        PopupMenu menu = new PopupMenu(context, anchor, Gravity.END);
        Menu items = menu.getMenu();
        if (row.image) {
            // Served on demand by the image routes: nothing to load, make default, tune or bench.
            items.add(Menu.NONE, 4, Menu.NONE, R.string.termux_ai_model_delete_action);
            menu.setOnMenuItemClickListener(item -> {
                if (TaiModelCentreRows.LAYERED_ROW_ID.equals(row.modelId)) confirmDeleteLayered(context);
                else confirmDeleteChat(context, spec);
                return true;
            });
        } else if (row.voiceOutput) {
            items.add(Menu.NONE, 1, Menu.NONE, R.string.tai_centre_voice_settings);
            items.add(Menu.NONE, 2, Menu.NONE, R.string.speech_model_action_delete);
            menu.setOnMenuItemClickListener(item -> {
                if (item.getItemId() == 1) openVoiceSettings();
                else confirmDeleteVoice(context, spec);
                return true;
            });
        } else if (row.speech) {
            if (!servedFunctions(spec).isEmpty()) items.add(Menu.NONE, 1, Menu.NONE, R.string.tai_fn_use_for);
            int other = TaiSpeechActions.otherWindow(spec);
            if (other > 0) items.add(Menu.NONE, 2, Menu.NONE, R.string.speech_model_action_window);
            items.add(Menu.NONE, 3, Menu.NONE, R.string.speech_model_action_delete);
            menu.setOnMenuItemClickListener(item -> {
                switch (item.getItemId()) {
                    case 1: showUseFor(context, spec); break;
                    case 2: TaiSpeechActions.showWindowDialog(context, spec, other, this::rebuild); break;
                    default: confirmDeleteSpeech(context, spec); break;
                }
                return true;
            });
        } else if (isEmbedder(spec)) {
            // Served on demand by /v1/embeddings: nothing to load, make default, tune or bench.
            if (!servedFunctions(spec).isEmpty()) items.add(Menu.NONE, 1, Menu.NONE, R.string.tai_fn_use_for);
            items.add(Menu.NONE, 4, Menu.NONE, R.string.termux_ai_model_delete_action);
            menu.setOnMenuItemClickListener(item -> {
                if (item.getItemId() == 1) showUseFor(context, spec);
                else confirmDeleteChat(context, spec);
                return true;
            });
        } else {
            boolean loaded = isLoaded(spec);
            if (!loaded) items.add(Menu.NONE, 1, Menu.NONE, R.string.termux_ai_model_load_action);
            if (!servedFunctions(spec).isEmpty()) items.add(Menu.NONE, 2, Menu.NONE, R.string.tai_fn_use_for);
            items.add(Menu.NONE, 3, Menu.NONE, R.string.termux_ai_model_tune_action);
            items.add(Menu.NONE, 5, Menu.NONE, R.string.tai_bench_title);
            items.add(Menu.NONE, 4, Menu.NONE, loaded ? R.string.termux_ai_model_delete_action_loaded
                : R.string.termux_ai_model_delete_action);
            menu.setOnMenuItemClickListener(item -> {
                switch (item.getItemId()) {
                    case 1: loadModel(context, spec.id); break;
                    case 2: showUseFor(context, spec); break;
                    case 3: openParameters(spec); break;
                    case 5: TaiBenchHomeFragment.open(getActivity(), spec.id); break;
                    default:
                        if (loaded) AppNotice.show(context, R.string.termux_ai_model_delete_loaded_warning, true);
                        else confirmDeleteChat(context, spec);
                        break;
                }
                return true;
            });
        }
        menu.show();
    }

    /** The functions an installed model can serve on this phone (none for a cut-out or scene model). */
    @NonNull
    private List<TaiFunction> servedFunctions(@NonNull TaiModelSpec spec) {
        TaiFunctionModels models = functionModels;
        if (models == null) return Collections.emptyList();
        return TaiFunctionRows.servedBy(models.env(), modelInfo(spec));
    }

    /**
     * The one "Use for..." item: a small chooser of the functions the model can serve. The choice is
     * written at once, and the model's "Used by" line follows; the feature's page under Settings › AI is
     * where it is changed back.
     */
    private void showUseFor(@NonNull Context context, @NonNull TaiModelSpec spec) {
        TaiFunctionModels models = functionModels;
        List<TaiFunction> functions = servedFunctions(spec);
        if (models == null || functions.isEmpty()) {
            AppNotice.show(context, R.string.tai_fn_use_for_none, true);
            return;
        }
        TaiFunctionLabels labels = new TaiFunctionLabels(context, installedAll);
        String[] names = new String[functions.size()];
        for (int i = 0; i < names.length; i++) names[i] = labels.functionName(functions.get(i));
        new MaterialAlertDialogBuilder(context)
            .setTitle(getString(R.string.tai_fn_use_for_title, labels.modelName(spec.id)))
            .setItems(names, (dialog, which) -> {
                TaiFunction function = functions.get(which);
                if (function == TaiFunction.VOICE_TYPING) TaiRunsOn.dictateWith(context.getApplicationContext(), spec.id);
                else models.set(function, spec.id);
                loadInstalled(context);
                rebuild();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    @Override
    public void onModelBenchmark(@NonNull TaiModelCentreAdapter.ModelRow row) {
        TaiBenchHomeFragment.open(getActivity(), row.modelId);
    }

    /** Saving a token clears the row's refusal; the person taps Install again, nothing starts on its own. */
    @Override
    public void onAddToken(@NonNull TaiModelCentreAdapter.ModelRow row) {
        Context context = getContext();
        if (context == null) return;
        TaiHuggingFaceTokenDialog.show(context, () -> {
            errors.remove(row.modelId);
            rebuild();
        });
    }

    /** Saving a token starts the refused download again, as Retry would. */
    @Override
    public void onAddToken(@NonNull TaiDownloadHub.Snapshot snapshot) {
        Context context = getContext();
        if (context == null) return;
        TaiHuggingFaceTokenDialog.show(context, () -> {
            Context current = getContext();
            if (current != null && isAdded()) runDownloadAction(current, snapshot, TaiModelCentreRows.Action.RETRY);
        });
    }

    @Override
    public void onBannerAction(@NonNull TaiModelCentreAdapter.Banner banner) {
        Context context = getContext();
        if (context == null) return;
        banners.remove(banner.modelId);
        TaiModelSpec spec = installedAll.get(banner.modelId);
        if (banner.speech && spec != null) useForVoice(context, spec);
        else if (!banner.speech) setDefault(context, banner.modelId);
        rebuild();
    }

    @Override
    public void onBannerDismiss(@NonNull TaiModelCentreAdapter.Banner banner) {
        banners.remove(banner.modelId);
        rebuild();
    }

    private void useForVoice(@NonNull Context context, @NonNull TaiModelSpec spec) {
        TaiSpeechModels.activate(new TaiSettings(context), spec.id);
        AppNotice.show(context, getString(R.string.tai_centre_now_voice, centreName(spec.id, spec.displayName, spec.localPath, true)), false);
        loadInstalled(context);
        rebuild();
    }

    private void setDefault(@NonNull Context context, @NonNull String modelId) {
        if (!saveDefaultAssistant(context, modelId)) return;
        loadInstalled(context);
        rebuild();
    }

    /**
     * Makes the Assistant answer with {@code modelId} and says so, unless it is an MNN model this phone
     * cannot run, which it says instead. Shared with the other screens that host the import flow.
     */
    static boolean saveDefaultAssistant(@NonNull Context context, @NonNull String modelId) {
        TaiModelSpec model = new TaiModelStore(context).getInstalledUserModels().get(modelId);
        TaiDeviceCapabilities capabilities = TaiDeviceCapabilities.detect(context);
        if (model != null && TaiModelSpec.BACKEND_MNN_LLM.equals(model.backend) && !capabilities.mnnSupported) {
            String reason = capabilities.mnnUnsupportedReason;
            AppNotice.show(context, reason == null ? context.getString(R.string.termux_ai_mnn_runtime_pending) : reason, true);
            return false;
        }
        SharedPreferences preferences = context.getSharedPreferences(TaiSettings.PREFS_NAME, Context.MODE_PRIVATE);
        preferences.edit().putString(TaiSettings.KEY_ROLE_DEFAULT_ASSISTANT, modelId).apply();
        AppNotice.show(context, R.string.termux_ai_model_active_saved, false);
        return true;
    }

    private void loadModel(@NonNull Context context, @NonNull String modelId) {
        if (executor.isShutdown()) return;
        Context app = context.getApplicationContext();
        executor.execute(() -> {
            JSONObject result = null;
            try {
                result = TaiManager.getInstance(app).loadModel(new JSONObject().put("model", modelId).toString());
            } catch (JSONException | RuntimeException ignored) {
            }
            JSONObject finalResult = result;
            handler.post(() -> {
                Context current = getContext();
                if (current == null) return;
                if (finalResult != null && finalResult.optBoolean("ok", false)) {
                    AppNotice.show(current, R.string.termux_ai_model_loaded, false);
                } else {
                    AppNotice.show(current, TaiFailureText.of(current, finalResult, R.string.termux_ai_runtime_action_failed), true);
                }
                fetchLoadedModel(current);
            });
        });
    }

    private void openParameters(@NonNull TaiModelSpec spec) {
        if (getActivity() instanceof SettingsActivity) {
            ((SettingsActivity) getActivity()).openScreen(TaiParameterPreferencesFragment.class,
                R.string.termux_ai_parameters_defaults_title, TaiParameterPreferencesFragment.argumentsForModel(spec));
        }
    }

    private void confirmDeleteChat(@NonNull Context context, @NonNull TaiModelSpec spec) {
        new MaterialAlertDialogBuilder(context)
            .setTitle(getString(R.string.tai_centre_delete_chat_title, readableName(spec.id, spec.displayName)))
            .setMessage(deleteMessage(context, getString(R.string.termux_ai_model_delete_message), spec.id))
            .setPositiveButton(R.string.termux_ai_model_delete_action, (dialog, which) -> deleteModel(context, spec.id, null))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void confirmDeleteLayered(@NonNull Context context) {
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.tai_centre_delete_layered_title)
            .setMessage(R.string.tai_centre_delete_layered_message)
            .setPositiveButton(R.string.termux_ai_model_delete_action, (dialog, which) -> deleteLayered(context))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /** Deletes the Layered photo's models off the main thread, as {@link #deleteModel} does one model. */
    private void deleteLayered(@NonNull Context context) {
        if (executor.isShutdown()) return;
        Context app = context.getApplicationContext();
        executor.execute(() -> {
            JSONObject result = null;
            try {
                result = TaiLayeredPhoto.delete(app);
            } catch (RuntimeException ignored) {
            }
            JSONObject finalResult = result;
            handler.post(() -> {
                Context current = getContext();
                if (current == null) return;
                if (finalResult != null && finalResult.optBoolean("ok", false)) {
                    AppNotice.show(current, R.string.termux_ai_model_deleted, false);
                } else {
                    AppNotice.show(current, R.string.termux_ai_model_action_failed, true);
                }
                loadInstalled(current);
                rebuild();
                TaiDownloadHub.get(current).refresh();
            });
        });
    }

    /**
     * The confirmation text, with the functions that use the model and what each falls back to
     * appended when the model is in use (spec §4.2).
     */
    @NonNull
    private String deleteMessage(@NonNull Context context, @NonNull String plain, @NonNull String modelId) {
        // Worked out with the rows, off the main thread: see loadFunctions.
        String warning = deleteWarnings.get(modelId);
        return warning == null || warning.isEmpty() ? plain : plain + "\n\n" + warning;
    }

    /** A voice's settings (which voice, speed) live on the Read aloud page. */
    private void openVoiceSettings() {
        if (getActivity() instanceof SettingsActivity) {
            ((SettingsActivity) getActivity()).openScreen(ReadAloudPreferencesFragment.class,
                R.string.read_aloud_title, null);
        }
    }

    private void confirmDeleteVoice(@NonNull Context context, @NonNull TaiModelSpec spec) {
        new MaterialAlertDialogBuilder(context)
            .setTitle(getString(R.string.tai_centre_delete_voice_title, spec.displayName))
            .setMessage(deleteMessage(context, getString(R.string.tai_centre_delete_voice_message), spec.id))
            .setPositiveButton(R.string.speech_model_action_delete, (dialog, which) -> {
                TaiReadAloud.stop(context);
                deleteModel(context, spec.id, null);
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void confirmDeleteSpeech(@NonNull Context context, @NonNull TaiModelSpec spec) {
        boolean active = spec.id.equals(voiceId);
        TaiModelSpec next = TaiSpeechActions.nextAfter(spec, installedSpeech);
        String message;
        if (!active) message = getString(R.string.speech_model_delete_message_plain);
        else if (next != null) message = getString(R.string.speech_model_delete_message_other, TaiSpeechModels.plainName(next));
        else message = getString(R.string.speech_model_delete_message_none);
        String nextId = active ? (next == null ? "" : next.id) : null;
        new MaterialAlertDialogBuilder(context)
            .setTitle(getString(R.string.speech_model_delete_title, centreName(spec.id, spec.displayName, spec.localPath, true)))
            .setMessage(deleteMessage(context, message, spec.id))
            .setPositiveButton(R.string.speech_model_action_delete, (dialog, which) -> deleteModel(context, spec.id, nextId))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /**
     * Deletes a model's files and records off the main thread (the manager checks the runtime's
     * state first, which can wait on the runtime process). {@code nextVoiceId} is the speech model
     * that takes over voice input (empty for none), or null when voice input is not affected.
     */
    private void deleteModel(@NonNull Context context, @NonNull String modelId, @Nullable String nextVoiceId) {
        if (executor.isShutdown()) return;
        Context app = context.getApplicationContext();
        executor.execute(() -> {
            JSONObject result = null;
            try {
                TaiManager manager = TaiManager.getInstance(app);
                JSONObject download = new TaiModelStore(app).findDownloadForModel(modelId);
                if (download != null && TaiSpeechModels.isDownloadActive(download.optString("status", ""))) {
                    manager.modelManagement().cancelDownload(new JSONObject().put("modelId", modelId).toString());
                }
                result = manager.modelManagement().deleteModel(new JSONObject().put("modelId", modelId).put("confirm", true).toString());
            } catch (JSONException | RuntimeException ignored) {
            }
            JSONObject finalResult = result;
            handler.post(() -> {
                Context current = getContext();
                if (current == null) return;
                if (finalResult != null && finalResult.optBoolean("ok", false)) {
                    if (nextVoiceId != null) new TaiSettings(current).setSttModelId(nextVoiceId);
                    AppNotice.show(current, finalResult.optBoolean("deleted", false)
                        ? R.string.termux_ai_model_deleted : R.string.termux_ai_model_delete_missing, false);
                } else {
                    AppNotice.show(current, TaiFailureText.of(current, finalResult, R.string.termux_ai_model_action_failed), true);
                }
                banners.remove(modelId);
                loadInstalled(current);
                rebuild();
                // Deleting drops the download record behind the hub's back; tell it.
                TaiDownloadHub.get(current).refresh();
            });
        });
    }

    // ---- TaiImportFlow.Host ----

    @Override
    @Nullable
    public Context context() {
        return isAdded() ? getContext() : null;
    }

    @Override
    @NonNull
    public ExecutorService executor() {
        return executor;
    }

    @Override
    @NonNull
    public Handler handler() {
        return handler;
    }

    @Override
    public void pickFile() {
        modelPicker.launch(TaiImportFlow.pickerMimeTypes());
    }

    @Override
    public void pickFolder() {
        folderPicker.launch(null);
    }

    @Override
    public void openUrl(@NonNull String url) {
        Context context = getContext();
        if (context == null) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            AppNotice.show(context, url, true);
        }
    }

    @Override
    public void setDefaultModel(@NonNull String modelId) {
        Context context = getContext();
        if (context != null) setDefault(context, modelId);
    }

    @Override
    public void modelsChanged() {
        Context context = getContext();
        if (context == null) return;
        loadInstalled(context);
        rebuild();
    }

    /** Which page this is, for tests. */
    @VisibleForTesting
    int mode() {
        return mode;
    }
}
