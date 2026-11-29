package com.termux.ai;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What the Layered photo asks of the AI side about its models: the set this phone needs
 * ({@link TaiLayeredSet}), whether it is on the phone, one download of the whole set with one
 * progress figure, and one deletion of it. The local API and the shell verb {@code tai layered}
 * call this; so will the wallpaper picker. Downloading is {@link TaiLayeredDownload} over the
 * ordinary model downloader; the subject choice is {@link TaiSubjectChoice}. All of it blocks and
 * reads files: never on the main thread.
 */
public final class TaiLayeredPhoto {
    private static final long POLL_MS = 500L;
    private static final Object LOCK = new Object();
    @Nullable private static volatile boolean[] activeCancel;

    private TaiLayeredPhoto() {}

    /** Progress of one download, on the thread that called {@link #download}. */
    public interface Listener {
        /** Once, before anything is fetched: the bytes still to fetch and the size of the whole set. */
        void onStart(long bytesToFetch, long setBytes);

        /** Bytes done over bytes to fetch; only ever grows. */
        void onProgress(long doneBytes, long bytesToFetch);
    }

    /** True for a model only the Layered photo uses (a subject or tap-to-choose model); the depth models are not. */
    public static boolean isLayeredOnlyModel(@Nullable String modelId) {
        return modelId != null && TaiLayeredSet.LAYERED_ONLY_IDS.contains(modelId);
    }

    // ---- the set on this phone ----

    /** The set this phone needs now: its depth model, its subject model by what is remembered, the tap-to-choose pair. */
    @NonNull
    static TaiLayeredSet setFor(@NonNull Context context) {
        Context app = appContext(context);
        return TaiLayeredSet.of(TaiDepth.modelId(app), recall(app));
    }

    /** The model ids on the phone that are downloaded and readable. */
    @NonNull
    static Set<String> installedIds(@NonNull Context context) {
        TaiModelStore store = new TaiModelStore(appContext(context));
        Set<String> ids = new LinkedHashSet<>(store.getInstalledUserModels().keySet());
        ids.addAll(store.getDownloadedReadableModels().keySet());
        return ids;
    }

    /**
     * The set and what is on the phone, as JSON: {@code ok}, {@code ready} (every member is
     * installed), {@code subject} ({@code ormbg}, {@code u2net}, {@code none} or {@code unknown}
     * before the first run), {@code totalBytes} (the set), {@code missingBytes} (what a download
     * would fetch) and {@code models}: {@code id}, {@code role}, {@code sizeBytes}, {@code installed}.
     */
    @NonNull
    public static JSONObject status(@NonNull Context context) {
        Context app = appContext(context);
        TaiSubjectChoice.Outcome outcome = recall(app);
        return statusJson(TaiLayeredSet.of(TaiDepth.modelId(app), outcome), installedIds(app), outcome);
    }

    @NonNull
    static JSONObject statusJson(@NonNull TaiLayeredSet set, @NonNull Collection<String> installed,
                                 @NonNull TaiSubjectChoice.Outcome outcome) {
        JSONObject json = new JSONObject();
        try {
            JSONArray models = new JSONArray();
            for (TaiLayeredSet.Member member : set.members) {
                models.put(new JSONObject().put("id", member.modelId)
                    .put("role", member.role.name().toLowerCase(java.util.Locale.ROOT))
                    .put("sizeBytes", member.sizeBytes).put("installed", installed.contains(member.modelId)));
            }
            long missing = set.missingBytes(installed);
            json.put("ok", true).put("ready", missing == 0L && !set.members.isEmpty())
                .put("subject", outcome == TaiSubjectChoice.Outcome.UNKNOWN ? "unknown" : outcome.stored)
                .put("totalBytes", set.totalBytes).put("missingBytes", missing).put("models", models);
        } catch (JSONException ignored) {
        }
        return json;
    }

    // ---- download ----

    /**
     * Downloads what the set is missing and reports one figure. Returns {@code {ok, cancelled, code,
     * message, modelId, doneBytes, bytesToFetch, setBytes}}; a failure is {@code ok:false} with a
     * plain {@code message} ({@code download_failed}, {@code hash_mismatch}, {@code no_space},
     * {@code download_paused}, {@code download_start_failed}). Interrupted transfers continue where
     * they stopped when it is called again. Mobile data counts only with {@code allowMetered}.
     * One at a time: a second call is refused as {@code download_busy}.
     */
    @NonNull
    public static JSONObject download(@NonNull Context context, boolean allowMetered, @NonNull Listener listener) {
        Context app = appContext(context);
        boolean[] cancel = new boolean[1];
        synchronized (LOCK) {
            if (activeCancel != null) {
                return resultJson(new TaiLayeredDownload.Result(false, false, "download_busy",
                    "The models are already being downloaded.", "", 0L, 0L), 0L);
            }
            activeCancel = cancel;
        }
        try {
            TaiLayeredSet set = setFor(app);
            DownloaderPort port = new DownloaderPort(app, cancel);
            TaiLayeredDownload.Result result = new TaiLayeredDownload(port).run(set, allowMetered,
                new TaiLayeredDownload.Listener() {
                    @Override
                    public void onStart(long bytesToFetch, long setBytes) {
                        listener.onStart(bytesToFetch, setBytes);
                    }

                    @Override
                    public void onProgress(long doneBytes, long bytesToFetch) {
                        listener.onProgress(doneBytes, bytesToFetch);
                    }
                }, () -> cancel[0]);
            return resultJson(result, set.totalBytes);
        } catch (RuntimeException e) {
            return resultJson(new TaiLayeredDownload.Result(false, false, TaiLayeredDownload.CODE_DOWNLOAD_FAILED,
                "The download failed.", "", 0L, 0L), 0L);
        } finally {
            synchronized (LOCK) {
                if (activeCancel == cancel) activeCancel = null;
            }
        }
    }

    @NonNull
    static JSONObject resultJson(@NonNull TaiLayeredDownload.Result result, long setBytes) {
        JSONObject json = new JSONObject();
        try {
            json.put("ok", result.ok).put("cancelled", result.cancelled).put("code", result.code)
                .put("message", result.message).put("modelId", result.modelId)
                .put("doneBytes", result.doneBytes).put("bytesToFetch", result.bytesToFetch)
                .put("setBytes", setBytes);
        } catch (JSONException ignored) {
        }
        return json;
    }

    /** Stops the download in flight; false when none is going. Safe from any thread. */
    public static boolean cancel() {
        boolean[] flag = activeCancel;
        if (flag == null) return false;
        flag[0] = true;
        return true;
    }

    // ---- delete ----

    /**
     * Deletes the Layered photo's own models (ormbg, U-2-Net, both tap-to-choose models) and
     * forgets which subject model the phone runs. Returns {@code {ok, deleted: [ids], failed: [ids]}}.
     */
    @NonNull
    public static JSONObject delete(@NonNull Context context) {
        Context app = appContext(context);
        Set<String> ids = new LinkedHashSet<>();
        // Never the depth model: photo shader wallpapers use it too, and it has its own row.
        ids.addAll(TaiLayeredSet.LAYERED_ONLY_IDS);
        JSONArray deleted = new JSONArray();
        JSONArray failed = new JSONArray();
        boolean ok = true;
        for (String id : deleteOrder(ids, installedIds(app))) {
            if (removeModel(app, id)) deleted.put(id);
            else {
                failed.put(id);
                ok = false;
            }
        }
        if (ok) forget(app);
        JSONObject json = new JSONObject();
        try {
            json.put("ok", ok).put("deleted", deleted).put("failed", failed);
            if (!ok) json.put("message", "Some of the models could not be deleted. Try again.");
        } catch (JSONException ignored) {
        }
        return json;
    }

    /** The ids of {@code wanted} that are installed, in order. */
    @NonNull
    static List<String> deleteOrder(@NonNull Collection<String> wanted, @NonNull Collection<String> installed) {
        List<String> order = new ArrayList<>();
        for (String id : wanted) {
            if (installed.contains(id)) order.add(id);
        }
        return order;
    }

    /** Removes the models the set no longer holds once the subject outcome is known (ormbg after U-2-Net, everything but depth after none). */
    static void reconcile(@NonNull Context context, @NonNull TaiSubjectChoice.Outcome outcome) {
        Context app = appContext(context);
        TaiLayeredSet set = TaiLayeredSet.of(TaiDepth.modelId(app), outcome);
        for (String id : set.staleIds(installedIds(app))) removeModel(app, id);
    }

    private static boolean removeModel(@NonNull Context app, @NonNull String id) {
        try {
            JSONObject result = TaiManager.getInstance(app).modelManagement()
                .deleteModel(new JSONObject().put("modelId", id).put("confirm", true).toString());
            return result.optBoolean("ok", false);
        } catch (JSONException | RuntimeException e) {
            return false;
        }
    }

    // ---- the remembered subject outcome ----

    @NonNull
    static TaiSubjectChoice.Outcome recall(@NonNull Context context) {
        Context app = appContext(context);
        return TaiSubjectChoice.recall(store(app), appVersion(app));
    }

    static void remember(@NonNull Context context, @NonNull TaiSubjectChoice.Outcome outcome) {
        Context app = appContext(context);
        TaiSubjectChoice.remember(store(app), outcome, appVersion(app));
    }

    static void forget(@NonNull Context context) {
        TaiSubjectChoice.forget(store(appContext(context)));
    }

    @NonNull
    private static TaiSubjectChoice.Store store(@NonNull Context app) {
        SharedPreferences prefs = app.getSharedPreferences(TaiSettings.PREFS_NAME, Context.MODE_PRIVATE);
        return TaiSubjectChoice.inPreferences(prefs);
    }

    /** The app's version name and code: the remembered answer is good for one version only. */
    @NonNull
    static String appVersion(@NonNull Context app) {
        try {
            PackageInfo info = app.getPackageManager().getPackageInfo(app.getPackageName(), 0);
            return info.versionName + "+" + info.versionCode;
        } catch (Exception e) {
            return "";
        }
    }

    @NonNull
    private static Context appContext(@NonNull Context context) {
        Context app = context.getApplicationContext();
        return app == null ? context : app;
    }

    // ---- the real downloader ----

    /** {@link TaiLayeredDownload.Port} over the model manager, the download hub and the engine. */
    private static final class DownloaderPort implements TaiLayeredDownload.Port {
        private final Context app;
        private final boolean[] cancel;

        DownloaderPort(@NonNull Context app, @NonNull boolean[] cancel) {
            this.app = app;
            this.cancel = cancel;
        }

        @Override
        public boolean installed(@NonNull String modelId) {
            TaiModelStore store = new TaiModelStore(app);
            return store.getInstalledUserModels().containsKey(modelId)
                || store.getDownloadedReadableModels().containsKey(modelId);
        }

        @Override
        public boolean start(@NonNull String modelId) {
            try {
                return TaiManager.getInstance(app).modelManagement().downloadCatalogModel(modelId)
                    .optBoolean("ok", false);
            } catch (JSONException | RuntimeException e) {
                return false;
            }
        }

        @Override
        @Nullable
        public TaiLayeredDownload.Transfer transfer(@NonNull String modelId) {
            TaiDownloadHub.Snapshot mine = null;
            for (TaiDownloadHub.Snapshot item : TaiDownloadHub.get(app).snapshot()) {
                if (modelId.equals(item.modelId) && (mine == null || item.updatedAtMs >= mine.updatedAtMs)) mine = item;
            }
            return mine == null ? null : transferOf(mine);
        }

        @Override
        public void resume(@NonNull String modelId) {
            try {
                TaiDownloadEngine.getInstance(app).resume(modelId);
            } catch (RuntimeException ignored) {
            }
        }

        @Override
        public void cancel(@NonNull String modelId) {
            try {
                TaiManager.getInstance(app).modelManagement()
                    .cancelDownload(new JSONObject().put("modelId", modelId).toString());
            } catch (JSONException | RuntimeException ignored) {
            }
        }

        @Override
        public void pause() {
            try {
                Thread.sleep(POLL_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                cancel[0] = true;
            }
        }
    }

    /** One hub snapshot as the flow reads it. */
    @NonNull
    static TaiLayeredDownload.Transfer transferOf(@NonNull TaiDownloadHub.Snapshot snapshot) {
        String status = snapshot.status;
        boolean noSpace = snapshot.requiredBytes > 0L && snapshot.freeBytes > 0L
            && snapshot.freeBytes < snapshot.requiredBytes;
        TaiLayeredDownload.State state;
        if (TaiModelStore.STATE_INSTALLED.equals(status) || "complete".equals(status)) {
            state = TaiLayeredDownload.State.INSTALLED;
        } else if (TaiModelStore.STATE_FAILED.equals(status) || TaiModelStore.STATE_CANCELLED.equals(status)
            || TaiModelStore.STATE_UNAVAILABLE.equals(status)) {
            state = TaiLayeredDownload.State.FAILED;
        } else if (snapshot.isPaused()) {
            noSpace = noSpace || TaiModelStore.PAUSED_NO_SPACE.equals(snapshot.pausedReason);
            state = TaiDownloadQueue.autoResumable(snapshot.record == null ? new JSONObject() : snapshot.record)
                ? TaiLayeredDownload.State.PAUSED_AUTO : TaiLayeredDownload.State.PAUSED_WAITING;
        } else if (TaiModelStore.STATE_VERIFYING.equals(status)) {
            state = TaiLayeredDownload.State.VERIFYING;
        } else if (TaiModelStore.STATE_QUEUED.equals(status)) {
            state = TaiLayeredDownload.State.QUEUED;
        } else {
            state = TaiLayeredDownload.State.RUNNING;
        }
        return new TaiLayeredDownload.Transfer(state, snapshot.bytesRead, snapshot.totalBytes, snapshot.error, noSpace);
    }
}
