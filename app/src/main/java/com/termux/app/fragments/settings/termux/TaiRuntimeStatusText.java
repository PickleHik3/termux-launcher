package com.termux.app.fragments.settings.termux;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.ai.TaiDeviceCapabilities;
import com.termux.ai.TaiSettings;
import com.termux.launcherctl.LauncherCtlApiServer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

/**
 * What the settings pages say about the runtime, read from {@code TaiManager.runtimeStatus()}: the
 * Local model page's {@link #card}, and the {@link #full} report above Advanced's runtime logs.
 * Everything but {@link #full} is pure over the JSON.
 */
final class TaiRuntimeStatusText {

    private TaiRuntimeStatusText() {}

    @Nullable
    private static JSONObject runtime(@Nullable JSONObject status) {
        return status == null ? null : status.optJSONObject("runtime");
    }

    /**
     * The loaded model's card: "Model loaded · GPU · Unloads in 9m 40s", and Stop or Unload. Null when no
     * model is in memory. {@code modelId} names one that is still loading.
     */
    @Nullable
    static TaiLoadedModel.Card card(@NonNull Context context, @Nullable JSONObject status, @NonNull String modelId) {
        JSONObject runtime = runtime(status);
        if (runtime == null) return null;
        String state = runtime.optString("state", "unloaded");
        boolean stopping = "stopping".equals(state);
        int doing;
        if ("loading".equals(state)) doing = R.string.termux_ai_status_loading;
        else if (runtime.optBoolean("activeGeneration", false)) doing = R.string.termux_ai_status_generating;
        else if (stopping) doing = R.string.termux_ai_status_stopping;
        else if (runtime.optBoolean("loaded", false)) doing = R.string.termux_ai_status_loaded;
        else return null;
        String id = nullable(runtime, "loadedModelId", modelId);
        StringBuilder line = new StringBuilder(context.getString(doing));
        String accelerator = residentAccelerator(status, id);
        if (!accelerator.isEmpty()) line.append(" · ").append(accelerator.toUpperCase(Locale.ROOT));
        long keepWarmRemaining = runtime.optLong("keepWarmRemainingMs", 0L);
        long idleRemaining = runtime.optLong("idleUnloadRemainingMs", 0L);
        if (keepWarmRemaining > 0L) {
            line.append(" · ").append(context.getString(R.string.termux_ai_status_kept_warm, formatDuration(keepWarmRemaining)));
        } else if (idleRemaining > 0L) {
            line.append(" · ").append(context.getString(R.string.termux_ai_status_unloads_in, formatDuration(idleRemaining)));
        }
        return new TaiLoadedModel.Card(id, line.toString(), stopEnabled(status) || stopping, !stopping);
    }

    /**
     * The processor the loaded chat model runs on, from the resident table ({@code residents[]} with
     * {@code kind}, {@code id}, {@code accelerator}); the runtime object itself does not carry it.
     */
    @NonNull
    static String residentAccelerator(@NonNull JSONObject status, @NonNull String modelId) {
        JSONArray residents = status.optJSONArray("residents");
        if (residents == null || modelId.isEmpty()) return "";
        for (int i = 0; i < residents.length(); i++) {
            JSONObject resident = residents.optJSONObject(i);
            if (resident == null) continue;
            if ("chat".equals(resident.optString("kind", "")) && modelId.equals(resident.optString("id", ""))) {
                return resident.optString("accelerator", "");
            }
        }
        return "";
    }

    /** Polling continues while something will change on its own: a reply, a loaded model, a countdown. */
    static boolean keepPolling(@Nullable JSONObject status) {
        JSONObject runtime = runtime(status);
        if (runtime == null) return false;
        String state = runtime.optString("state", "unloaded");
        return runtime.optBoolean("activeGeneration", false)
            || runtime.optBoolean("loaded", false)
            || "loading".equals(state) || "stopping".equals(state)
            || runtime.optLong("keepWarmRemainingMs", 0L) > 0L
            || runtime.optLong("idleUnloadRemainingMs", 0L) > 0L;
    }

    /** A reply being written, or a load in progress, can be stopped. */
    static boolean stopEnabled(@Nullable JSONObject status) {
        JSONObject runtime = runtime(status);
        if (runtime == null) return false;
        return runtime.optBoolean("activeGeneration", false) || "loading".equals(runtime.optString("state", ""));
    }

    /**
     * The Runtime page's full card body: device, engines, model, backend, timers, warnings, the
     * last crash and the local endpoint. Empty when the status carries no runtime object.
     */
    @NonNull
    static String full(@NonNull Context context, @Nullable JSONObject status) {
        JSONObject runtime = runtime(status);
        if (runtime == null) return "";
        StringBuilder body = new StringBuilder();
        JSONObject device = status.optJSONObject("device");
        if (device != null) {
            StringBuilder deviceLine = new StringBuilder(device.optString("model", "unknown"));
            if (!device.isNull("memoryGiB")) {
                deviceLine.append(" · ").append(String.format(Locale.US, "%.1f GiB", device.optDouble("memoryGiB")));
            }
            appendKv(body, "device", deviceLine.toString());
            appendKv(body, "accel", join(device.optJSONArray("phase1Accelerators")));
        }
        TaiDeviceCapabilities caps = TaiDeviceCapabilities.detect(context);
        boolean liteRtOk = caps.liteRtLmAbiSupported && caps.liteRtLmNativeLibrariesAvailable;
        StringBuilder engine = new StringBuilder("litert-lm ")
            .append(liteRtOk ? "ok" : "unavailable")
            .append(" · mnn-llm ")
            .append(caps.mnnSupported ? "ok" : "unavailable");
        if (!caps.mnnSupported && caps.mnnUnsupportedReason != null) {
            engine.append(" (").append(caps.mnnUnsupportedReason).append(')');
        }
        appendKv(body, "engine", engine.toString());
        appendKv(body, "model", nullable(runtime, "loadedModelId", "none"));
        appendKv(body, "backend", runtime.optString("backend", "none"));
        String fallback = nullable(runtime, "backendFallbackReason", "");
        if (!fallback.isEmpty()) appendKv(body, "fallback", fallback);
        if (runtime.optBoolean("activeGeneration", false)) appendKv(body, "generate", "active");
        String runtimeProcess = status.optString("runtimeProcess", "");
        if (!runtimeProcess.isEmpty()) appendKv(body, "process", runtimeProcess);
        long keepWarmRemaining = runtime.optLong("keepWarmRemainingMs", 0L);
        if (keepWarmRemaining > 0L) appendKv(body, "warm", formatDuration(keepWarmRemaining));
        long idleRemaining = runtime.optLong("idleUnloadRemainingMs", 0L);
        if (idleRemaining > 0L) appendKv(body, "idle", formatDuration(idleRemaining));
        String statusMessage = runtime.optString("status", "");
        if (!statusMessage.isEmpty()) appendKv(body, "status", statusMessage);
        JSONObject profile = status.optJSONObject("modelProfile");
        if (profile != null) {
            StringBuilder compat = new StringBuilder(join(profile.optJSONArray("compatibleAccelerators")));
            if (!profile.isNull("minDeviceMemoryInGb")) {
                compat.append(" · min ").append(profile.optInt("minDeviceMemoryInGb")).append(" GiB");
            }
            appendKv(body, "compat", compat.toString());
        }
        JSONArray warnings = status.optJSONArray("compatibilityWarnings");
        if (warnings != null) {
            for (int i = 0; i < warnings.length(); i++) {
                String warning = warnings.optString(i, "");
                if (!warning.isEmpty()) appendKv(body, "warning", warning);
            }
        }
        JSONObject crash = status.optJSONObject("lastRuntimeCrash");
        if (crash != null) {
            appendKv(body, "last", crashLine(crash));
            appendKv(body, "fallback", crash.optString("suggestedFallback", "Try CPU or a smaller model."));
        }
        try {
            JSONObject endpoint = LauncherCtlApiServer.getInstance().endpointSettings(context);
            String baseUrl = endpoint.optString("openAiBaseUrl", "");
            String token = endpoint.optString("token", "");
            if (!baseUrl.isEmpty()) appendKv(body, "endpoint", baseUrl);
            if (!token.isEmpty()) appendKv(body, "token", TaiSettings.redactToken(token));
        } catch (JSONException ignored) {
        }
        return body.toString().trim();
    }

    @NonNull
    private static String crashLine(@NonNull JSONObject crash) {
        String model = crash.optString("modelId", "");
        String accelerator = crash.optString("accelerator", "");
        boolean lowMemory = "low_memory".equals(crash.optString("exitReason", ""));
        return (lowMemory ? "AI runtime was closed by Android to free memory while loading "
            : "AI runtime crashed while loading ") + (model.isEmpty() ? "a model" : model)
            + (accelerator.isEmpty() ? "" : " on " + accelerator);
    }

    static void appendKv(@NonNull StringBuilder builder, @NonNull String key, @NonNull String value) {
        builder.append(String.format(Locale.US, "%-9s", key)).append(value).append('\n');
    }

    @NonNull
    static String join(@Nullable JSONArray values) {
        if (values == null || values.length() == 0) return "none";
        StringBuilder joined = new StringBuilder();
        for (int i = 0; i < values.length(); i++) {
            if (i > 0) joined.append(", ");
            joined.append(values.optString(i, ""));
        }
        return joined.toString();
    }

    @NonNull
    static String formatDuration(long millis) {
        long seconds = Math.max(0L, millis / 1000L);
        long minutes = seconds / 60L;
        long remainingSeconds = seconds % 60L;
        if (minutes > 0L) return minutes + "m " + remainingSeconds + "s";
        return remainingSeconds + "s";
    }

    @NonNull
    static String nullable(@Nullable JSONObject object, @NonNull String key, @NonNull String fallback) {
        if (object == null || !object.has(key) || object.isNull(key)) return fallback;
        return object.optString(key, fallback);
    }
}
