package com.termux.ai;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * The remote provider's settings: base URL, model, image capability, routing and the one-time
 * consent flag in the {@code termux_ai} prefs under {@code tai_remote_*} keys, and the API key in
 * {@link TaiSecretStore}. Owned here rather than in {@link TaiSettings}; which features use the
 * remote model is decided by the per-function picker, not by this class.
 */
public final class TaiRemoteSettings {
    public static final String KEY_BASE_URL = "tai_remote_base_url";
    /** The models used with a server, newest first, a line each after the server's own. */
    private static final String KEY_USED = "tai_remote_used_models";
    private static final int USED_MOST = 4;
    public static final String KEY_MODEL = "tai_remote_model";
    /** The user's own speech-to-text model for the service in use; unset, the service's own ({@link TaiRemoteSpeech}). */
    private static final String KEY_SPEECH_MODEL = "tai_remote_speech_model";
    /** The probe's answer; absent until a probe finished. */
    public static final String KEY_IMAGES_PROBED = "tai_remote_images_probed";
    /** The user's own answer, which wins over the probe while present. */
    public static final String KEY_IMAGES_OVERRIDE = "tai_remote_images_override";
    /** The format the user set for an address of their own; absent while it is found by itself. */
    public static final String KEY_FORMAT = "tai_remote_format";
    /** The format the server at the address was found to speak. */
    public static final String KEY_FORMAT_FOUND = "tai_remote_format_found";
    /** The server the key was saved for ({@link #serverOf}): it is never given to another one. */
    private static final String KEY_KEY_SERVER = "tai_remote_key_server";
    public static final String KEY_ROUTING = "tai_remote_routing";
    public static final String KEY_CONSENT_SHOWN = "tai_remote_consent_shown";
    /** Whether the Assistant may send this service the notifications it is asked to sum up; absent until asked. */
    private static final String KEY_NOTIFICATIONS = "tai_remote_notifications";
    /** The server that answer was given for ({@link #serverOf}): another one is asked about anew. */
    private static final String KEY_NOTIFICATIONS_SERVER = "tai_remote_notifications_server";
    /** The server the user set Dictation to: their voice goes to that one and no other. */
    private static final String KEY_SPEECH_SERVER = "tai_remote_speech_server";
    /** The {@link TaiSecretStore} name of the API key. */
    public static final String SECRET_API_KEY = "remote_api_key";

    /** Ask the remote model first; the phone only when it is unreachable. The default. */
    public static final String ROUTING_PREFER_REMOTE = "prefer_remote";
    /** Use the phone whenever a local model fits; the remote model is the fallback. */
    public static final String ROUTING_LOCAL_FIRST = "local_first";

    private final SharedPreferences prefs;
    private final TaiSecretStore secrets;

    public TaiRemoteSettings(@NonNull Context context) {
        this(context.getApplicationContext().getSharedPreferences(TaiSettings.PREFS_NAME, Context.MODE_PRIVATE),
            new TaiSecretStore(context));
    }

    TaiRemoteSettings(@NonNull SharedPreferences prefs, @NonNull TaiSecretStore secrets) {
        this.prefs = prefs;
        this.secrets = secrets;
    }

    /** A usable server address and a model; the key is optional (local servers need none). */
    public boolean isConfigured() {
        return TaiRemoteClient.checkUrl(baseUrl()).allowed() && !modelId().isEmpty();
    }

    @NonNull
    public String baseUrl() {
        return TaiRemoteClient.normalizeBaseUrl(prefs.getString(KEY_BASE_URL, ""));
    }

    public void setBaseUrl(@Nullable String url) {
        String value = TaiRemoteClient.normalizeBaseUrl(url);
        if (value.equals(baseUrl())) return;
        // Another server may serve another model under the same id; the probe no longer holds.
        prefs.edit().putString(KEY_BASE_URL, value).remove(KEY_IMAGES_PROBED)
            .remove(KEY_FORMAT).remove(KEY_FORMAT_FOUND).remove(KEY_SPEECH_MODEL).apply();
    }

    /**
     * The model that turns speech into text on the service in use: the user's own choice, else the
     * one the service is known to have; empty when it has none (and for an address of the user's own
     * until they name one).
     */
    @NonNull
    public String speechModel() {
        String own = prefs.getString(KEY_SPEECH_MODEL, "");
        if (own != null && !own.trim().isEmpty()) return own.trim();
        return TaiRemoteSpeech.modelOf(preset());
    }

    /**
     * The user set Dictation to the service in use. The choice is of this server: with another one
     * in use it reads as not made, whatever that one can do, and holds again when this one is back.
     */
    public void pickForSpeech() {
        prefs.edit().putString(KEY_SPEECH_SERVER, serverOf(baseUrl())).apply();
    }

    /** Whether the service in use is the one the user set Dictation to. */
    public boolean pickedForSpeech() {
        return !baseUrl().isEmpty() && serverOf(baseUrl()).equals(prefs.getString(KEY_SPEECH_SERVER, null));
    }

    /** {@code null} or empty goes back to the service's own. */
    public void setSpeechModel(@Nullable String model) {
        if (model == null || model.trim().isEmpty()) prefs.edit().remove(KEY_SPEECH_MODEL).apply();
        else prefs.edit().putString(KEY_SPEECH_MODEL, model.trim()).apply();
    }

    /** The format requests go out in: the user's own choice, else the one found, else OpenAI's. */
    @NonNull
    public TaiRemoteFormat format() {
        TaiRemoteFormat format = chosenFormat();
        if (format == null) format = foundFormat();
        return format == null ? TaiRemoteFormat.OPENAI : format;
    }

    /** The user's own choice, or {@code null} while the format is found by itself. */
    @Nullable
    public TaiRemoteFormat chosenFormat() {
        return TaiRemoteFormat.byId(prefs.getString(KEY_FORMAT, null));
    }

    /** {@code null} lets it be found again. */
    public void chooseFormat(@Nullable TaiRemoteFormat format) {
        if (format == null) prefs.edit().remove(KEY_FORMAT).remove(KEY_FORMAT_FOUND).apply();
        else prefs.edit().putString(KEY_FORMAT, format.id).apply();
    }

    /** What the address or its server told, or {@code null} while nothing has. */
    @Nullable
    public TaiRemoteFormat foundFormat() {
        TaiRemoteFormat found = TaiRemoteFormat.byId(prefs.getString(KEY_FORMAT_FOUND, null));
        return found != null ? found : TaiRemoteFormat.named(baseUrl());
    }

    void setFoundFormat(@NonNull TaiRemoteFormat format) {
        prefs.edit().putString(KEY_FORMAT_FOUND, format.id).apply();
    }

    /** The service in use, by its address: Custom for one of the user's own, {@code null} for none. */
    @Nullable
    public TaiRemotePresets.Preset preset() {
        return TaiRemotePresets.forBaseUrl(baseUrl());
    }

    /** The service in use as people call it: its name, or the host of the user's own address; empty for none. */
    @NonNull
    public String serviceName() {
        TaiRemotePresets.Preset service = preset();
        if (service == null) return "";
        if (!service.isCustom()) return service.displayName;
        String host = Uri.parse(baseUrl()).getHost();
        return host != null ? host : baseUrl();
    }

    /**
     * Puts {@code service} in use with the user's {@code key}, on the model it starts with; the
     * service already in use keeps its model. Another service's model and key go first, whatever
     * follows, so a refused new key never leaves the old one beside the new address. False when
     * the key could not be stored.
     */
    public boolean use(@NonNull TaiRemotePresets.Preset service, @NonNull String key) {
        if (service != preset()) {
            forgetModelAndKey();
            setBaseUrl(service.baseUrl);
        }
        if (modelId().isEmpty()) setModelId(service.model);
        return setApiKey(key);
    }

    /**
     * Puts an address typed by hand in use. The model stays when a server of the user's own only
     * moved; coming from or going to a named service it belonged to the old one. A key stays with
     * its server: another path keeps it, another host, port or scheme does not.
     */
    public void useAddress(@NonNull String typed) {
        String value = TaiRemoteClient.normalizeBaseUrl(typed);
        TaiRemotePresets.Preset from = preset();
        TaiRemotePresets.Preset to = TaiRemotePresets.forBaseUrl(value);
        if (from != null && from != to) forgetModelAndKey();
        else if (!serverOf(value).equals(serverOf(baseUrl()))) secrets.clear(SECRET_API_KEY);
        setBaseUrl(value);
        TaiRemoteFormat named = TaiRemoteFormat.named(typed); // The end of a request's address goes, what it told stays.
        // A named service has its own, but for Responses: OpenAI takes it when the user typed that address,
        // and goes back when they type the chat one. Anthropic's is told by its host and has no Format row.
        boolean itsOwn = to != null && !to.isCustom()
            && (named == TaiRemoteFormat.MESSAGES || TaiRemoteFormat.named(to.baseUrl) != null);
        if (named != null && to != null && !itsOwn) setFoundFormat(named);
    }

    /**
     * What {@code service} would take the place of ({@link #serviceName}), or {@code null} when
     * nothing is set up or it is in use already.
     */
    @Nullable
    public String replacedBy(@Nullable TaiRemotePresets.Preset service) {
        TaiRemotePresets.Preset current = preset();
        if (current == null || current == service || (modelId().isEmpty() && !hasApiKey())) return null;
        return serviceName();
    }

    /** As {@link #replacedBy}, and also when a typed address is another server than the one a key is saved for. */
    @Nullable
    public String replacedByAddress(@NonNull String typed) {
        String value = TaiRemoteClient.normalizeBaseUrl(typed);
        String replaced = replacedBy(TaiRemotePresets.forBaseUrl(value));
        if (replaced != null || baseUrl().isEmpty() || !hasApiKey()) return replaced;
        return serverOf(value).equals(serverOf(baseUrl())) ? null : baseUrl(); // The host alone may be the same.
    }

    private void forgetModelAndKey() {
        setModelId("");
        secrets.clear(SECRET_API_KEY);
    }

    /**
     * The address, the key and the model as they stand together now. A request takes them in one
     * go, so it never pairs a new key with an old address, and its answer counts only while they
     * are still the saved ones ({@link Connection#equals}).
     */
    @NonNull
    public Connection connection() {
        return new Connection(baseUrl(), apiKey(), modelId(), chosenFormat());
    }

    /** What one request goes out with. */
    public static final class Connection {
        @NonNull public final String baseUrl;
        @Nullable public final String apiKey;
        @NonNull public final String modelId;
        /** The user's own choice of format; {@code null} while it is found by itself. */
        @Nullable public final TaiRemoteFormat format;

        Connection(@NonNull String baseUrl, @Nullable String apiKey, @NonNull String modelId,
                   @Nullable TaiRemoteFormat format) {
            this.baseUrl = baseUrl;
            this.apiKey = apiKey;
            this.modelId = modelId;
            this.format = format;
        }

        /** {@code service} with a key that is only tried, and not kept. */
        @NonNull
        public static Connection trying(@NonNull TaiRemotePresets.Preset service, @NonNull String key) {
            return new Connection(service.baseUrl, key, service.model, null);
        }

        @Override
        public boolean equals(@Nullable Object other) {
            if (!(other instanceof Connection)) return false;
            Connection that = (Connection) other;
            return baseUrl.equals(that.baseUrl) && Objects.equals(apiKey, that.apiKey) && modelId.equals(that.modelId)
                && format == that.format;
        }

        /** The same server asked in the same way; only the model may be another. */
        public boolean asksSameServer(@NonNull Connection that) {
            return baseUrl.equals(that.baseUrl) && Objects.equals(apiKey, that.apiKey) && format == that.format;
        }

        @Override
        public int hashCode() {
            return Objects.hash(baseUrl, apiKey, modelId, format);
        }
    }

    @NonNull
    public String modelId() {
        String value = prefs.getString(KEY_MODEL, "");
        return value == null ? "" : value.trim();
    }

    /** A new model forgets the probe and the user's image override, which were about the old one. */
    public void setModelId(@Nullable String model) {
        String value = model == null ? "" : model.trim();
        if (value.equals(modelId())) return;
        List<String> used = new ArrayList<>(usedModels());
        for (String each : new String[] {modelId(), value}) {
            used.remove(each);
            if (!each.isEmpty()) used.add(0, each);
        }
        prefs.edit().putString(KEY_MODEL, value).remove(KEY_IMAGES_PROBED).remove(KEY_IMAGES_OVERRIDE)
            .putString(KEY_USED, serverOf(baseUrl()) + "\n" + String.join("\n", used.subList(0, Math.min(USED_MOST, used.size())))).apply();
    }

    /** The models used with the server in use, newest first. */
    @NonNull
    public List<String> usedModels() {
        String[] lines = prefs.getString(KEY_USED, "").split("\n");
        if (lines.length < 2 || !lines[0].equals(serverOf(baseUrl()))) return Collections.emptyList();
        return Arrays.asList(lines).subList(1, lines.length);
    }

    /** The API key for the address in use, or {@code null} when it has none or it could not be decrypted. */
    @Nullable
    public String apiKey() {
        return keyIsForThisServer() ? secrets.get(SECRET_API_KEY) : null;
    }

    /** The saved key, also one that is for another address: what a log or a report must not show. */
    @Nullable
    public String apiKeyToHide() {
        return secrets.get(SECRET_API_KEY);
    }

    public boolean hasApiKey() {
        return keyIsForThisServer() && secrets.has(SECRET_API_KEY);
    }

    /** Stores the key encrypted for the address in use; a blank key clears it. False when the keystore refused. */
    public boolean setApiKey(@Nullable String key) {
        prefs.edit().putString(KEY_KEY_SERVER, serverOf(baseUrl())).apply();
        return secrets.put(SECRET_API_KEY, key);
    }

    /**
     * A restored backup brings another address without touching the key. A key saved before its
     * server was noted belongs to the address it is first read with.
     */
    private boolean keyIsForThisServer() {
        String now = serverOf(baseUrl());
        String server = prefs.getString(KEY_KEY_SERVER, null);
        if (server != null) return server.equals(now);
        if (secrets.has(SECRET_API_KEY)) prefs.edit().putString(KEY_KEY_SERVER, now).apply();
        return true;
    }

    /** "https://host:port": what a key belongs to, whatever the path. */
    @NonNull
    private static String serverOf(@NonNull String baseUrl) {
        Uri uri = Uri.parse(baseUrl.toLowerCase(Locale.ROOT));
        int port = uri.getPort() >= 0 ? uri.getPort() : "https".equals(uri.getScheme()) ? 443 : 80;
        return uri.getScheme() + "://" + uri.getHost() + ":" + port;
    }

    /** The user's override when set, else the probe's answer, else false. */
    public boolean understandsImages() {
        if (prefs.contains(KEY_IMAGES_OVERRIDE)) return prefs.getBoolean(KEY_IMAGES_OVERRIDE, false);
        return prefs.getBoolean(KEY_IMAGES_PROBED, false);
    }

    /** The probe's answer, or {@code null} before a probe finished. */
    @Nullable
    public Boolean probedImages() {
        return prefs.contains(KEY_IMAGES_PROBED) ? prefs.getBoolean(KEY_IMAGES_PROBED, false) : null;
    }

    public void setProbedImages(@Nullable Boolean understands) {
        if (understands == null) prefs.edit().remove(KEY_IMAGES_PROBED).apply();
        else prefs.edit().putBoolean(KEY_IMAGES_PROBED, understands).apply();
    }

    /** {@code null} clears the override, so the probe decides again. */
    public void setImagesOverride(@Nullable Boolean understands) {
        if (understands == null) prefs.edit().remove(KEY_IMAGES_OVERRIDE).apply();
        else prefs.edit().putBoolean(KEY_IMAGES_OVERRIDE, understands).apply();
    }

    @NonNull
    public String routing() {
        return normalizeRouting(prefs.getString(KEY_ROUTING, ROUTING_PREFER_REMOTE));
    }

    public void setRouting(@Nullable String routing) {
        prefs.edit().putString(KEY_ROUTING, normalizeRouting(routing)).apply();
    }

    public boolean prefersRemote() {
        return ROUTING_PREFER_REMOTE.equals(routing());
    }

    @NonNull
    static String normalizeRouting(@Nullable String routing) {
        return ROUTING_LOCAL_FIRST.equals(routing) ? ROUTING_LOCAL_FIRST : ROUTING_PREFER_REMOTE;
    }

    /** Whether the one-time "your photo is sent to …" dialog was shown. */
    public boolean consentShown() {
        return prefs.getBoolean(KEY_CONSENT_SHOWN, false);
    }

    public void setConsentShown(boolean shown) {
        prefs.edit().putBoolean(KEY_CONSENT_SHOWN, shown).apply();
    }

    /** Whether the Assistant may send this service notifications; {@code null} while the user was not asked. */
    @Nullable
    public Boolean sendsNotifications() {
        // A restored backup brings another address without touching the answer.
        return serverOf(baseUrl()).equals(prefs.getString(KEY_NOTIFICATIONS_SERVER, null))
            ? prefs.getBoolean(KEY_NOTIFICATIONS, false) : null;
    }

    public void setSendsNotifications(boolean sends) {
        prefs.edit().putBoolean(KEY_NOTIFICATIONS, sends).putString(KEY_NOTIFICATIONS_SERVER, serverOf(baseUrl())).apply();
    }

    /** Settings → Remove: the key and every remote setting go. */
    public void clearAll() {
        secrets.clear(SECRET_API_KEY);
        prefs.edit()
            .remove(KEY_BASE_URL)
            .remove(KEY_KEY_SERVER)
            .remove(KEY_MODEL)
            .remove(KEY_SPEECH_MODEL)
            .remove(KEY_USED)
            .remove(KEY_IMAGES_PROBED)
            .remove(KEY_IMAGES_OVERRIDE)
            .remove(KEY_FORMAT)
            .remove(KEY_FORMAT_FOUND)
            .remove(KEY_ROUTING)
            .remove(KEY_CONSENT_SHOWN)
            .remove(KEY_NOTIFICATIONS)
            .remove(KEY_NOTIFICATIONS_SERVER)
            .remove(KEY_SPEECH_SERVER)
            .apply();
    }
}
