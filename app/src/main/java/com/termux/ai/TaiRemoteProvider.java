package com.termux.ai;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;

/**
 * The bring-your-own-key provider as the rest of the app sees it: one server, OpenAI-compatible
 * or of Anthropic's Messages or OpenAI's Responses format ({@link TaiRemoteFormat}), the user configured in TAI settings, addressed by the model name {@code remote/<model id>}.
 * That namespace stays outside {@link TaiModelSpec}/{@link TaiModelStore} on purpose: a remote
 * model has no file, no backend and no catalogue entry.
 *
 * <p>The seam is {@link FeatureRequest}: a request whose model is {@code remote/<id>}
 * ({@link TaiCallerRequests#isRemoteModel}) goes to {@link #chatCompletions}/{@link #stream} here,
 * in the app process, and the {@code :tai_runtime} process is never woken. The feature callers
 * (categories, dictation cleanup) reach it through their function's pick
 * ({@link TaiFunctionModels.Resolution#remoteModel}).
 */
public final class TaiRemoteProvider {
    public static final String MODEL_PREFIX = "remote/";

    private final Context context;
    private final TaiRemoteSettings settings;

    public TaiRemoteProvider(@NonNull Context context) {
        this.context = context.getApplicationContext();
        this.settings = new TaiRemoteSettings(this.context);
    }

    public boolean isConfigured() {
        return settings.isConfigured();
    }

    /** The server's own model id, without the {@code remote/} prefix; empty when unset. */
    @NonNull
    public String modelId() {
        return settings.modelId();
    }

    public boolean understandsImages() {
        return settings.understandsImages();
    }

    public boolean prefersRemote() {
        return settings.prefersRemote();
    }

    public static boolean isRemoteModelName(@Nullable String model) {
        return model != null && model.startsWith(MODEL_PREFIX) && model.length() > MODEL_PREFIX.length();
    }

    /** A client for the saved server and key. Reads the key from the keystore; not for the UI thread. */
    @NonNull
    public TaiRemoteClient client() {
        return new TaiRemoteClient(context, settings.baseUrl(), settings.apiKey(), settings.format());
    }

    /**
     * A client for {@code connection}. The format of an address of the user's own is found first when
     * nobody has told it, and kept while the address stays: this asks the server, so not for the UI thread.
     */
    @NonNull
    public static TaiRemoteClient clientFor(@NonNull Context context, @NonNull TaiRemoteSettings.Connection connection) {
        TaiRemoteSettings settings = new TaiRemoteSettings(context);
        TaiRemoteFormat format = connection.format;
        if (format == null && connection.baseUrl.equals(settings.baseUrl())) format = settings.foundFormat();
        TaiRemotePresets.Preset service = TaiRemotePresets.forBaseUrl(connection.baseUrl);
        if (format == null && service != null && service.isCustom()) {
            format = new TaiRemoteClient(context, connection.baseUrl, connection.apiKey, TaiRemoteFormat.OPENAI).findFormat();
            if (format != null && connection.equals(settings.connection())) settings.setFoundFormat(format);
        }
        return new TaiRemoteClient(context, connection.baseUrl, connection.apiKey,
            format == null ? TaiRemoteFormat.OPENAI : format);
    }

    /** As above, stoppable through {@code cancel} (ADR 0027 section 5). */
    @NonNull
    public JSONObject chatCompletions(@NonNull String body, long timeoutMs, @NonNull TaiRemoteClient.Cancel cancel)
        throws JSONException {
        if (!isConfigured()) return TaiManager.openAiError(notConfigured());
        return client().chatCompletions(withModel(body), timeoutMs, cancel);
    }

    /** As above, stoppable through {@code cancel}. */
    public void stream(@NonNull String body, long timeoutMs, @NonNull TaiManager.OpenAiStreamSink sink,
                       @NonNull TaiRemoteClient.Cancel cancel) throws JSONException, IOException {
        if (!isConfigured()) {
            sink.onEvent(TaiManager.openAiError(notConfigured()));
            sink.onDone();
            return;
        }
        client().chatCompletionsStream(withModel(body), timeoutMs, sink, cancel);
    }

    @NonNull
    private String withModel(@NonNull String body) {
        try {
            JSONObject request = new JSONObject(body);
            String model = request.optString("model", "");
            // A named remote/<id> keeps its id (the client drops the prefix); none gets the saved one.
            if (model.isEmpty() || MODEL_PREFIX.equals(model)) request.put("model", modelId());
            return request.toString();
        } catch (JSONException e) {
            return body; // The client answers a non-JSON body with its own 400.
        }
    }

    @NonNull
    private static JSONObject notConfigured() throws JSONException {
        return TaiRemoteClient.source(503, "remote_not_configured", "No online model is set up.");
    }

    /** Asks {@code connection}'s model whether it understands images, and keeps the answer. Asks the server: not for the UI thread. */
    public static void learnImages(@NonNull Context context, @NonNull TaiRemoteSettings.Connection connection) {
        TaiRemoteClient.ImageVerdict verdict = clientFor(context, connection).probeImages(connection.modelId);
        TaiRemoteSettings now = new TaiRemoteSettings(context);
        // Something else was saved meanwhile: the answer no longer applies.
        if (!connection.equals(now.connection())) return;
        now.setProbedImages(verdict == TaiRemoteClient.ImageVerdict.IMAGES ? Boolean.TRUE
            : verdict == TaiRemoteClient.ImageVerdict.TEXT_ONLY ? Boolean.FALSE : null);
    }
}
