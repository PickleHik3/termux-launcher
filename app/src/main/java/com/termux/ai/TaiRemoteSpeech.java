package com.termux.ai;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Dictation through the online model's service: each recorded phrase goes to the service's
 * speech-to-text address under the same key, and comes back as text. Only the services that have
 * such an address can ({@link #modelOf}), and only when the user picked it for Dictation
 * ({@link #picked}): the sound of what is said leaves the phone, so nothing chooses it for them.
 */
public final class TaiRemoteSpeech {
    private TaiRemoteSpeech() {}

    /** The service in use, as a dictation sends to it. */
    public static final class Service {
        /** "Groq", or the host of the user's own address. */
        @NonNull public final String name;
        @NonNull public final String model;
        /** Where a dictation that started with this service sends its phrases, to the last one. */
        @NonNull final String baseUrl;

        Service(@NonNull String name, @NonNull String model, @NonNull String baseUrl) {
            this.name = name;
            this.model = model;
            this.baseUrl = baseUrl;
        }
    }

    /**
     * The speech-to-text model a service is known to have, or empty: Groq, OpenAI, Mistral and
     * OpenRouter take a recording at {@code /audio/transcriptions}; Google's and NVIDIA's addresses
     * here have no such thing, and Anthropic's API takes no sound. An address of the user's own has
     * one when they name it.
     */
    @NonNull
    public static String modelOf(@Nullable TaiRemotePresets.Preset service) {
        if (service == null) return "";
        switch (service.id) {
            case TaiRemotePresets.ID_GROQ: return "whisper-large-v3-turbo";
            case TaiRemotePresets.ID_OPENAI: return "gpt-transcribe";
            case TaiRemotePresets.ID_MISTRAL: return "voxtral-mini-transcribe-3";
            case TaiRemotePresets.ID_OPENROUTER: return "openai/whisper-large-v3";
            default: return "";
        }
    }

    /**
     * Whether {@code model} takes the language as one {@code language} field. OpenAI's
     * {@code gpt-transcribe} does not (it finds the language itself); the Whisper and Voxtral models do.
     */
    static boolean takesLanguage(@NonNull String model) {
        return !model.startsWith("gpt-transcribe");
    }

    /** The service in use when it can turn speech into text now, else {@code null}. */
    @Nullable
    public static Service available(@NonNull Context context) {
        return available(new TaiRemoteSettings(context.getApplicationContext()));
    }

    @Nullable
    static Service available(@NonNull TaiRemoteSettings settings) {
        if (!TaiRemoteClient.checkUrl(settings.baseUrl()).allowed()) return null;
        // Only the Messages format has no speech address; a Responses server has OpenAI's others.
        if (settings.format() == TaiRemoteFormat.MESSAGES) return null;
        String model = settings.speechModel();
        return model.isEmpty() ? null : new Service(settings.serviceName(), model, settings.baseUrl());
    }

    /**
     * {@link #available} when Dictation was set to this very service; {@code null} otherwise. A choice
     * made for one service is not one for the next the user sets up.
     */
    @Nullable
    public static Service picked(@NonNull Context context) {
        Context app = context.getApplicationContext();
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(app, true);
        if (prefs == null || !prefs.isInAppKeyboardVoiceOnline()) return null;
        TaiRemoteSettings settings = new TaiRemoteSettings(app);
        return settings.pickedForSpeech() ? available(settings) : null;
    }

    /** The user's tap on the service's line under Dictation's Runs on. */
    public static void pick(@NonNull Context context) {
        Context app = context.getApplicationContext();
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(app, true);
        if (prefs == null) return;
        new TaiRemoteSettings(app).pickForSpeech();
        prefs.setInAppKeyboardVoiceEngine(
            com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.IN_APP_KEYBOARD_VOICE_ENGINE_ONLINE);
    }

    /**
     * One phrase as text, on the calling thread (the key is read here, so not the main one).
     * {@code {"text": …}} or the client's error shape.
     *
     * @param pcm      16-bit mono samples
     * @param language an ISO 639-1 code to decode in, or {@code null} to let the service hear it
     */
    @NonNull
    public static JSONObject transcribe(@NonNull Context context, @NonNull Service service, @NonNull short[] pcm,
                                        int sampleRate, @Nullable String language, long timeoutMs,
                                        @NonNull TaiRemoteClient.Cancel cancel) throws JSONException {
        TaiRemoteSettings settings = new TaiRemoteSettings(context.getApplicationContext());
        // The service was changed while a phrase waited: what was said for one is not sent to another.
        if (!service.baseUrl.equals(settings.baseUrl())) {
            return TaiRemoteClient.source(409, CHANGED, "The online model changed while you spoke.");
        }
        TaiRemoteClient client = new TaiRemoteClient(context.getApplicationContext(), service.baseUrl,
            settings.apiKey(), TaiRemoteFormat.OPENAI);
        return client.transcribe(wav(pcm, sampleRate), service.model,
            takesLanguage(service.model) ? language : null, timeoutMs, cancel);
    }

    static final String CHANGED = "remote_changed";

    /** {@code pcm} as a WAV file: 16-bit mono, little-endian. */
    @NonNull
    static byte[] wav(@NonNull short[] pcm, int sampleRate) {
        int dataBytes = pcm.length * 2;
        ByteBuffer out = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN);
        out.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + dataBytes)
            .put("WAVE".getBytes(StandardCharsets.US_ASCII))
            .put("fmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16)
            .putShort((short) 1).putShort((short) 1).putInt(sampleRate).putInt(sampleRate * 2)
            .putShort((short) 2).putShort((short) 16)
            .put("data".getBytes(StandardCharsets.US_ASCII)).putInt(dataBytes);
        for (short sample : pcm) out.putShort(sample);
        return out.array();
    }
}
