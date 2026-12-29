package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The services an online model can come from, the one list every page reads: pick one, paste a key,
 * and the address and a starting model come from here. Custom is an address of the user's own.
 * Never holds a key. Pure: no Android, no I/O.
 */
public final class TaiRemotePresets {
    public static final String ID_GOOGLE = "google";
    public static final String ID_OPENROUTER = "openrouter";
    public static final String ID_GROQ = "groq";
    public static final String ID_MISTRAL = "mistral";
    public static final String ID_NVIDIA = "nvidia";
    public static final String ID_OPENAI = "openai";
    public static final String ID_ANTHROPIC = "anthropic";
    public static final String ID_CUSTOM = "custom";

    /** Gemini's model list names each model {@code models/<id>}; its chat endpoint takes the bare id. */
    static final String GEMINI_LIST_PREFIX = "models/";

    /** One provider. Custom has no address, model or key page of its own. */
    public static final class Preset {
        @NonNull public final String id;
        /** The service's own name; not translated. Empty for Custom, whose label is a resource. */
        @NonNull public final String displayName;
        /** The OpenAI-compatible base, without a trailing slash; empty for Custom. */
        @NonNull public final String baseUrl;
        /** The model it starts with; empty where the user picks one (OpenAI, Custom). */
        @NonNull public final String model;
        /** Where the user creates a key; empty for Custom. */
        @NonNull public final String keyPageUrl;
        /** Its key costs nothing to get and to start with. */
        public final boolean freeKey;

        Preset(@NonNull String id, @NonNull String displayName, @NonNull String baseUrl, @NonNull String model,
               @NonNull String keyPageUrl, boolean freeKey) {
            this.id = id;
            this.displayName = displayName;
            this.baseUrl = baseUrl;
            this.model = model;
            this.keyPageUrl = keyPageUrl;
            this.freeKey = freeKey;
        }

        public boolean isCustom() {
            return ID_CUSTOM.equals(id);
        }
    }

    public static final Preset GROQ = new Preset(ID_GROQ, "Groq",
        "https://api.groq.com/openai/v1", "openai/gpt-oss-120b", "https://console.groq.com/keys", true);
    public static final Preset GOOGLE = new Preset(ID_GOOGLE, "Google",
        "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-flash-lite-latest",
        "https://aistudio.google.com/apikey", true);
    /** Started on its free router, which bills nothing. */
    public static final Preset OPENROUTER = new Preset(ID_OPENROUTER, "OpenRouter",
        "https://openrouter.ai/api/v1", "openrouter/free", "https://openrouter.ai/keys", true);
    public static final Preset MISTRAL = new Preset(ID_MISTRAL, "Mistral",
        "https://api.mistral.ai/v1", "mistral-small-latest", "https://console.mistral.ai/api-keys", true);
    public static final Preset NVIDIA = new Preset(ID_NVIDIA, "NVIDIA",
        "https://integrate.api.nvidia.com/v1", "nvidia/nemotron-3.5-super-vl-120b-a12b",
        "https://build.nvidia.com/settings/api-keys", true);
    public static final Preset OPENAI = new Preset(ID_OPENAI, "OpenAI",
        "https://api.openai.com/v1", "", "https://platform.openai.com/api-keys", false);
    /** Speaks its own Messages format, which the address tells ({@link TaiRemoteFormat#named}). */
    public static final Preset ANTHROPIC = new Preset(ID_ANTHROPIC, "Anthropic",
        "https://api.anthropic.com/v1", "", "https://platform.claude.com/keys/api-keys", false);
    public static final Preset CUSTOM = new Preset(ID_CUSTOM, "", "", "", "", false);

    /** In the order the Online model page shows them, Custom last. */
    public static final List<Preset> ALL = Collections.unmodifiableList(
        Arrays.asList(GROQ, GOOGLE, OPENROUTER, MISTRAL, NVIDIA, OPENAI, ANTHROPIC, CUSTOM));

    /** The ones the first launch offers; Google last, which not every country may use for free. */
    public static final List<Preset> FIRST_LAUNCH =
        Collections.unmodifiableList(Arrays.asList(GROQ, OPENROUTER, NVIDIA, GOOGLE));

    private TaiRemotePresets() {}

    /**
     * A model name as {@code service} writes them, to show where one is typed: the model it starts
     * with, or one of Anthropic's; empty for a service that has neither.
     */
    @NonNull
    public static String exampleModel(@Nullable Preset service) {
        if (service == null) return "";
        return service == ANTHROPIC ? "claude-opus-5-6" : service.model;
    }

    /** The preset with this id, or {@code null} for an unknown or empty one. */
    @Nullable
    public static Preset byId(@Nullable String id) {
        if (id == null) return null;
        for (Preset preset : ALL) if (preset.id.equals(id)) return preset;
        return null;
    }

    /**
     * The service an address belongs to, ignoring a trailing slash and case; Custom for any other
     * address; {@code null} when there is no address at all.
     */
    @Nullable
    public static Preset forBaseUrl(@Nullable String url) {
        String value = TaiRemoteClient.normalizeBaseUrl(url);
        if (value.isEmpty()) return null;
        for (Preset preset : ALL) {
            if (!preset.isCustom() && preset.baseUrl.equalsIgnoreCase(value)) return preset;
        }
        // Typed by hand before it was on the list, where its address works with and without the /v1.
        if ((value + "/v1").equalsIgnoreCase(ANTHROPIC.baseUrl)) return ANTHROPIC;
        return CUSTOM;
    }

    /**
     * The id to store for {@code model} when the provider's model list carries it, else
     * {@code null}. Gemini lists {@code models/<id>}; either spelling counts, and the bare id is
     * what is stored because the chat endpoint takes it.
     */
    @Nullable
    public static String listedModel(@NonNull List<String> listedIds, @NonNull String model) {
        if (model.isEmpty()) return null;
        for (String id : listedIds) {
            if (id.equals(model) || id.equals(GEMINI_LIST_PREFIX + model)) return model;
        }
        return null;
    }
}
