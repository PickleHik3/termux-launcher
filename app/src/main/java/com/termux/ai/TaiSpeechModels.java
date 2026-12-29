package com.termux.ai;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The speech-to-text models the phone has, which one voice input uses, and what a finished
 * download does to that choice. Everything here goes by the {@code speech_to_text} capability,
 * never by a model's name: a future engine's model (a Parakeet entry, say) is just another
 * catalog entry with that capability and its own runtime, and this class lists it the same way.
 *
 * <p>Two choices are kept in {@link TaiSettings}: the model in use ({@code tai_stt_model_id}) and,
 * while a download is running, the {@link PendingDownload} that will become the model in use
 * once — and only once — it succeeds. An explicit pick from the settings screen forgets a pending
 * fresh download, so a model that finishes downloading later never overrides what the user chose
 * in the meantime. A window switch is a re-download of the same model id under a different file
 * name: the old graph is deleted only after the new one is installed, and kept when it is not.
 */
public final class TaiSpeechModels {
    private static final Object LOCK = new Object();
    /** {@code …_5s_… / …_10s_…} in a Whisper ACFT file name. */
    private static final Pattern WINDOW_IN_FILE_NAME = Pattern.compile("(?:^|_)(\\d+)s_");

    private TaiSpeechModels() {}

    public static boolean isSpeechModel(@NonNull TaiModelSpec spec) {
        return spec.capabilities.contains(TaiModelSpec.CAPABILITY_SPEECH_TO_TEXT);
    }

    /** Every readable speech model, in the same downloads-then-registry order the chat list uses
     *  (the registry wins on a shared id, so a model mid re-download keeps its installed path). */
    @NonNull
    public static List<TaiModelSpec> installed(@NonNull TaiModelStore store) {
        Map<String, TaiModelSpec> models = ModelAvailability.get(store.context()).models();
        List<TaiModelSpec> speech = new ArrayList<>();
        for (TaiModelSpec spec : models.values()) {
            if (isSpeechModel(spec)) speech.add(spec);
        }
        return speech;
    }

    /**
     * The model voice input uses, given the stored choice and what is installed: the stored id
     * when it names an installed model, otherwise the first installed one, otherwise null. A
     * stored id whose files are gone is treated as unset rather than failing, and the fallback is
     * not written back — a model that is briefly unreadable (mid re-download) keeps the choice.
     */
    @Nullable
    public static TaiModelSpec chooseActive(@Nullable String storedId, @NonNull Collection<TaiModelSpec> installed) {
        if (storedId != null && !storedId.trim().isEmpty()) {
            String wanted = storedId.trim();
            for (TaiModelSpec spec : installed) {
                if (wanted.equals(spec.id)) return spec;
            }
        }
        for (TaiModelSpec spec : installed) return spec;
        return null;
    }

    @Nullable
    public static TaiModelSpec resolveActive(@NonNull TaiSettings settings, @NonNull TaiModelStore store) {
        return chooseActive(settings.getSttModelId(), installed(store));
    }

    /**
     * The model voice input uses: voice typing's {@link TaiFeaturePlan} (its model resolved by {@link
     * TaiFunctionModels}: the pick, else the tier's Automatic, else its chain), and when none of those is installed the
     * first installed speech model, as {@link #chooseActive} has always done.
     *
     * <p>The voice key asks twice per tap, on the main thread, and an answer from scratch parses
     * the download and model records, stats every model and validates MNN packages. So the last
     * answer is kept with a {@link ResolveStamp} of everything it was derived from and reused
     * while that stamp still matches.
     */
    @Nullable
    public static TaiModelSpec resolveActive(@NonNull Context context) {
        Context app = context.getApplicationContext();
        Resolved last = sResolved;
        // Taken before resolving, so a change made meanwhile shows as a mismatch next time.
        ResolveStamp stamp = ResolveStamp.of(app);
        if (last != null && last.stamp.equals(stamp) && last.models.equals(ModelFiles.of(last.installed)))
            return last.spec;
        TaiModelStore store = new TaiModelStore(app);
        List<TaiModelSpec> installed = installed(store);
        TaiModelSpec spec = resolveActive(app, installed);
        sResolved = new Resolved(stamp, installed, ModelFiles.of(installed), spec);
        return spec;
    }

    @Nullable
    private static TaiModelSpec resolveActive(@NonNull Context app, @NonNull List<TaiModelSpec> installed) {
        // Voice typing's plan: its model.
        String resolved = TaiFeaturePlans.forContext(app).plan(TaiFunction.VOICE_TYPING).modelId;
        if (resolved != null) {
            for (TaiModelSpec spec : installed) {
                if (resolved.equals(spec.id)) return spec;
            }
        }
        return chooseActive(new TaiSettings(app).getSttModelId(), installed);
    }

    /**
     * Whether the online model's service takes dictation now: the user picked it, and the service in
     * use can turn speech into text. A pick whose service cannot any more reads as never made.
     */
    public static boolean onlineDictates(@NonNull Context app) {
        return TaiRemoteSpeech.picked(app) != null;
    }

    /**
     * Whether Android's own speech service takes dictation now: it was chosen, or no speech model is
     * here. The last holds whatever was chosen before: with the last speech model deleted, Android's
     * service is what there is (the voice key offers a download beside it).
     */
    public static boolean androidDictates(@NonNull Context app) {
        if (onlineDictates(app)) return false;
        if (resolveActive(app) == null) return true;
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(app, true);
        return prefs != null && prefs.isInAppKeyboardVoiceSystemPicked();
    }

    /** Whether a speech model on this phone takes dictation now: what its processor and unload rows are for. */
    public static boolean dictatesHere(@NonNull Context app) {
        return !androidDictates(app) && !onlineDictates(app);
    }

    /** {@link #resolveActive(Context)}'s last answer and what it was derived from. */
    @Nullable private static volatile Resolved sResolved;

    private static final class Resolved {
        final ResolveStamp stamp;
        final List<TaiModelSpec> installed;
        final ModelFiles models;
        @Nullable final TaiModelSpec spec;

        Resolved(ResolveStamp stamp, List<TaiModelSpec> installed, ModelFiles models, @Nullable TaiModelSpec spec) {
            this.stamp = stamp;
            this.installed = installed;
            this.models = models;
            this.spec = spec;
        }
    }

    /**
     * Everything the voice-typing answer depends on besides the model files themselves: both AI
     * preference stores in full (the pick, the stored model, the tier override, the download and
     * model records, capability overrides), the phone's language (it picks the English-only
     * Whisper) and the models directory with each model folder in it. The preference snapshots
     * are shallow copies whose unchanged values are the very same objects, so comparing them is
     * a pass of identity checks; they are read from memory, so a write is seen the moment it is
     * made, on any thread.
     */
    static final class ResolveStamp {
        private final Map<String, ?> settings;
        private final Map<String, ?> store;
        private final String language;
        private final Map<String, Long> modelDirectories;

        ResolveStamp(Map<String, ?> settings, Map<String, ?> store, String language,
                     Map<String, Long> modelDirectories) {
            this.settings = settings;
            this.store = store;
            this.language = language;
            this.modelDirectories = modelDirectories;
        }

        static ResolveStamp of(@NonNull Context app) {
            return new ResolveStamp(
                app.getSharedPreferences(TaiSettings.PREFS_NAME, Context.MODE_PRIVATE).getAll(),
                app.getSharedPreferences(TaiModelStore.PREFS_NAME, Context.MODE_PRIVATE).getAll(),
                Locale.getDefault().getLanguage(),
                directoryStamps(new File(app.getFilesDir(), "tai/models")));
        }

        /** The directory's own time and each child's, so a model folder gaining or losing a file shows. */
        static Map<String, Long> directoryStamps(@NonNull File directory) {
            LinkedHashMap<String, Long> stamps = new LinkedHashMap<>();
            stamps.put("", directory.lastModified());
            File[] children = directory.listFiles();
            if (children != null) {
                for (File child : children) stamps.put(child.getName(), child.lastModified());
            }
            return stamps;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof ResolveStamp)) return false;
            ResolveStamp that = (ResolveStamp) other;
            return language.equals(that.language) && modelDirectories.equals(that.modelDirectories)
                && settings.equals(that.settings) && store.equals(that.store);
        }

        @Override
        public int hashCode() {
            return language.hashCode() * 31 + modelDirectories.hashCode();
        }
    }

    /**
     * Each installed speech model's file and the folder it sits in, for models that live outside
     * the models directory (imports) as well as inside it. A model whose file is deleted or
     * replaced, or whose sidecars change, no longer matches.
     */
    static final class ModelFiles {
        private final List<Long> stamps;

        private ModelFiles(List<Long> stamps) {
            this.stamps = stamps;
        }

        static ModelFiles of(@NonNull Collection<TaiModelSpec> installed) {
            List<Long> stamps = new ArrayList<>();
            for (TaiModelSpec spec : installed) {
                File file = spec.localPath == null ? null : new File(spec.localPath);
                if (file == null) {
                    stamps.add(-1L);
                    continue;
                }
                stamps.add(file.exists() ? file.lastModified() : -1L);
                stamps.add(file.length());
                File parent = file.getParentFile();
                stamps.add(parent == null ? -1L : parent.lastModified());
            }
            return new ModelFiles(Collections.unmodifiableList(stamps));
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof ModelFiles && stamps.equals(((ModelFiles) other).stamps);
        }

        @Override
        public int hashCode() {
            return stamps.hashCode();
        }
    }

    /** {@link #resolveActive(Context)}'s id, or empty when no speech model is installed. */
    @NonNull
    public static String activeModelId(@NonNull Context context) {
        TaiModelSpec active = resolveActive(context);
        return active == null ? "" : active.id;
    }

    /** {@link #resolveActive}'s id, or empty when no speech model is installed. */
    @NonNull
    public static String activeModelId(@NonNull TaiSettings settings, @NonNull TaiModelStore store) {
        TaiModelSpec active = resolveActive(settings, store);
        return active == null ? "" : active.id;
    }

    /**
     * The user's explicit pick. A fresh download that was going to become the model in use is
     * forgotten (it still installs; it just will not override this choice). A pending window
     * switch is kept: it replaces a model's graph, not the choice, and its old file must still be
     * cleaned up when it lands.
     */
    public static void activate(@NonNull TaiSettings settings, @NonNull String modelId) {
        synchronized (LOCK) {
            settings.setSttModelId(modelId);
            PendingDownload pending = PendingDownload.fromJson(settings.getSttPendingDownloadJson());
            if (pending != null && pending.previousPath == null) settings.setSttPendingDownloadJson("");
        }
    }

    // ---- naming ----

    /** Whether the catalog says this model needs the GPU at full float precision (and never the CPU on its own). */
    public static boolean needsGpuFp32(@Nullable String modelId) {
        TaiModelCatalog.CatalogEntry entry = TaiModelCatalog.get(modelId);
        return entry != null && entry.gpuPrecisionFp32;
    }

    @NonNull
    public static String engineLabel(@NonNull String modelId, @Nullable String path) {
        return isParakeet(modelId, path) ? "Parakeet" : "Whisper";
    }

    /** Parakeet by id or file name; the router decides by the catalog architecture, which the id carries too. */
    public static boolean isParakeet(@NonNull String modelId, @Nullable String path) {
        if (modelId.toLowerCase(Locale.ROOT).startsWith("parakeet")) return true;
        return path != null && new File(path).getName().toLowerCase(Locale.ROOT).contains("parakeet");
    }

    /** "Base · Many languages", "Small · English", "Parakeet · Many languages": the size word from
     *  the id when it is one of Whisper's, "Parakeet" for that engine, otherwise the catalog name,
     *  followed by the language kind. */
    @NonNull
    public static String plainName(@NonNull TaiModelSpec spec) {
        return plainName(spec.id, spec.displayName, spec.localPath);
    }

    @NonNull
    public static String plainName(@NonNull String modelId, @Nullable String displayName, @Nullable String path) {
        String size = needsGpuFp32(modelId) ? "Base GPU" : sizeWord(modelId);
        String head = size != null ? size : (displayName == null || displayName.trim().isEmpty() ? modelId : displayName.trim());
        return head + " · " + (isEnglishOnly(modelId, path) ? "English" : "Many languages");
    }

    @Nullable
    private static String sizeWord(@NonNull String modelId) {
        String id = modelId.toLowerCase(Locale.ROOT);
        if (id.startsWith("parakeet")) return "Parakeet";
        if (!id.startsWith("whisper")) return null;
        for (String word : new String[] {"tiny", "base", "small", "medium", "large"}) {
            if (id.contains("-" + word)) return Character.toUpperCase(word.charAt(0)) + word.substring(1);
        }
        return null;
    }

    public static boolean isEnglishOnly(@NonNull TaiModelSpec spec) {
        return isEnglishOnly(spec.id, spec.localPath);
    }

    /** Whisper's English-only graphs carry {@code -en} in the id and {@code .en_} in the file. */
    public static boolean isEnglishOnly(@NonNull String modelId, @Nullable String path) {
        if (modelId.toLowerCase(Locale.ROOT).endsWith("-en")) return true;
        return path != null && new File(path).getName().toLowerCase(Locale.ROOT).contains(".en_");
    }

    /** The window the installed graph was exported with, read off its file name
     *  ({@code …_5s_… / …_10s_…} for Whisper ACFT, {@code …_v3_5s_…} for Parakeet); 0 when the
     *  name does not say (a model without windows). */
    public static int windowSeconds(@NonNull TaiModelSpec spec) {
        return windowSeconds(spec.localPath);
    }

    public static int windowSeconds(@Nullable String path) {
        if (path == null) return 0;
        Matcher matcher = WINDOW_IN_FILE_NAME.matcher(new File(path).getName().toLowerCase(Locale.ROOT));
        if (!matcher.find()) return 0;
        try {
            return Integer.parseInt(matcher.group(1));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // ---- downloads ----

    /** A download that has not ended yet. A paused one counts: it keeps its partial file and will
     *  continue, so the pending choice it carries must not settle as a failure meanwhile. */
    public static boolean isDownloadActive(@Nullable String status) {
        return TaiModelStore.isLiveDownloadState(status) || TaiModelStore.STATE_PAUSED.equals(status);
    }

    /** The newest download record for {@code modelId}, or null. */
    @Nullable
    public static JSONObject findDownload(@NonNull TaiModelStore store, @NonNull String modelId) {
        JSONArray downloads = store.getDownloads();
        for (int i = downloads.length() - 1; i >= 0; i--) {
            JSONObject item = downloads.optJSONObject(i);
            if (item != null && modelId.equals(item.optString("modelId", ""))) return item;
        }
        return null;
    }

    /**
     * Starts a fresh download. The model becomes the one in use when the download succeeds — not
     * before, so a failed download never leaves voice input pointing at files that do not exist.
     */
    @NonNull
    public static JSONObject startDownload(@NonNull Context context, @NonNull String modelId, int windowSeconds)
            throws JSONException {
        JSONObject result = TaiManager.getInstance(context).modelManagement().downloadSpeechModel(modelId, windowSeconds);
        if (result.optBoolean("ok", false)) {
            synchronized (LOCK) {
                new TaiSettings(context).setSttPendingDownloadJson(
                    new PendingDownload(modelId, windowSeconds, null).toJson().toString());
            }
        }
        return result;
    }

    /**
     * Downloads the other window's graph for an installed model. The installed file stays until
     * the new one is verified and registered; {@link #settlePending} deletes it then, or keeps it
     * when the download fails or is cancelled.
     */
    @NonNull
    public static JSONObject startWindowSwitch(@NonNull Context context, @NonNull TaiModelSpec installed, int windowSeconds)
            throws JSONException {
        JSONObject result = TaiManager.getInstance(context).modelManagement().downloadSpeechModel(installed.id, windowSeconds);
        if (result.optBoolean("ok", false)) {
            synchronized (LOCK) {
                new TaiSettings(context).setSttPendingDownloadJson(
                    new PendingDownload(installed.id, windowSeconds, installed.localPath).toJson().toString());
            }
        }
        return result;
    }

    @NonNull
    public static Settlement settlePending(@NonNull Context context) {
        return settlePending(new TaiSettings(context), new TaiModelStore(context));
    }

    /**
     * Applies the pending download's outcome, if it has one yet. Called from the download service
     * when a speech download ends and from the settings screen's refresh, so the choice settles
     * whether or not the screen is open; idempotent, and a no-op while the download runs.
     */
    @NonNull
    public static Settlement settlePending(@NonNull TaiSettings settings, @NonNull TaiModelStore store) {
        synchronized (LOCK) {
            PendingDownload pending = PendingDownload.fromJson(settings.getSttPendingDownloadJson());
            if (pending == null) return new Settlement(Outcome.NONE, null, "");
            JSONObject download = findDownload(store, pending.modelId);
            if (download == null) {
                // The record is gone: the model was deleted under the download. Nothing to apply.
                settings.setSttPendingDownloadJson("");
                return new Settlement(Outcome.NONE, pending, "");
            }
            String status = download.optString("status", "");
            if (isDownloadActive(status)) return new Settlement(Outcome.IN_PROGRESS, pending, "");

            boolean installedNow = TaiModelStore.STATE_INSTALLED.equals(status) || "complete".equals(status);
            TaiModelSpec spec = installedNow ? chooseActive(pending.modelId, installed(store)) : null;
            if (spec != null && pending.modelId.equals(spec.id)) {
                settings.setSttPendingDownloadJson("");
                settings.setSttWindowSeconds(pending.windowSeconds);
                if (pending.previousPath == null) {
                    settings.setSttModelId(pending.modelId);
                    return new Settlement(Outcome.ACTIVATED, pending, "");
                }
                if (!pending.previousPath.equals(spec.localPath)) deleteGraphFiles(pending.previousPath);
                return new Settlement(Outcome.WINDOW_CHANGED, pending, "");
            }

            settings.setSttPendingDownloadJson("");
            String error = download.optString("error", "");
            if (installedNow) error = "Downloaded files are not readable.";
            if (pending.previousPath != null) {
                // The old graph is still registered and readable; drop the failed record and the
                // partial so the model reads as plainly installed again.
                store.removeDownload(pending.modelId);
                String newPath = download.optString("path", "");
                if (!newPath.isEmpty() && !newPath.equals(pending.previousPath)) deleteGraphFiles(newPath);
                return new Settlement(Outcome.WINDOW_KEPT, pending, error);
            }
            return new Settlement(Outcome.FAILED, pending, error);
        }
    }

    /** One graph file and the downloader's partial/resume marker for it; never the shared sidecars. */
    private static void deleteGraphFiles(@NonNull String path) {
        new File(path).delete();
        new File(path + ".part").delete();
        new File(path + ".part.source").delete();
    }

    public enum Outcome {
        /** Nothing was pending (or its download record is gone). */
        NONE,
        /** The download is still running. */
        IN_PROGRESS,
        /** A fresh download succeeded and is now the model in use. */
        ACTIVATED,
        /** A window switch succeeded; the old graph was deleted. */
        WINDOW_CHANGED,
        /** A fresh download failed or was cancelled; the model in use did not change. */
        FAILED,
        /** A window switch failed or was cancelled; the old graph stays in use. */
        WINDOW_KEPT
    }

    public static final class Settlement {
        @NonNull public final Outcome outcome;
        @Nullable public final PendingDownload pending;
        @NonNull public final String error;

        Settlement(@NonNull Outcome outcome, @Nullable PendingDownload pending, @NonNull String error) {
            this.outcome = outcome;
            this.pending = pending;
            this.error = error;
        }
    }

    /** A download that will become (or re-file) the model in use when it succeeds. */
    public static final class PendingDownload {
        @NonNull public final String modelId;
        public final int windowSeconds;
        /** The installed graph a window switch replaces; null for a fresh download. */
        @Nullable public final String previousPath;

        public PendingDownload(@NonNull String modelId, int windowSeconds, @Nullable String previousPath) {
            this.modelId = modelId;
            this.windowSeconds = windowSeconds;
            this.previousPath = previousPath == null || previousPath.trim().isEmpty() ? null : previousPath;
        }

        public boolean isWindowSwitch() {
            return previousPath != null;
        }

        @NonNull
        public JSONObject toJson() throws JSONException {
            JSONObject json = new JSONObject();
            json.put("modelId", modelId);
            json.put("windowSeconds", windowSeconds);
            if (previousPath != null) json.put("previousPath", previousPath);
            return json;
        }

        @Nullable
        public static PendingDownload fromJson(@Nullable String raw) {
            if (raw == null || raw.trim().isEmpty()) return null;
            try {
                JSONObject json = new JSONObject(raw);
                String modelId = json.optString("modelId", "").trim();
                if (modelId.isEmpty()) return null;
                return new PendingDownload(modelId, json.optInt("windowSeconds", 0),
                    json.optString("previousPath", null));
            } catch (JSONException e) {
                return null;
            }
        }
    }
}
