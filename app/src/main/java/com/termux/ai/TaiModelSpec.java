package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.ai.edge.litertlm.LlmCapability;
import com.google.ai.edge.litertlm.ModelInfo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class TaiModelSpec {
    public static final String BACKEND_LITERT_LM = "litert-lm";
    public static final String BACKEND_MNN_LLM = "mnn-llm";
    // MNN Diffusion engine packages (Stable Diffusion 1.5, Taiyi, Sana): a directory of .mnn graphs,
    // never a chat model. Served on demand by MnnDiffusionRuntime behind /v1/ai/images/generations.
    public static final String BACKEND_MNN_DIFFUSION = "mnn-diffusion";
    public static final String FORMAT_LITERTLM = "litertlm";
    public static final String FORMAT_MNN = "mnn";
    public static final String FORMAT_GGUF = "gguf";
    public static final String CAPABILITY_TEXT_CHAT = "text_chat";
    public static final String CAPABILITY_TEXT_EMBEDDINGS = "text_embeddings";
    // Whisper ACFT .tflite graphs (speech-to-text, phase 1: catalog + downloader only, no runtime
    // routing yet). Kept out of chat catalogs, installed-model lists and /v1/models chat listings.
    public static final String CAPABILITY_SPEECH_TO_TEXT = "speech_to_text";
    // KittenTTS .tflite graphs (speech output, KittenTtsRuntime). Speech-only like speech_to_text:
    // kept out of chat catalogues, the installed chat list, the STT picker and /v1/models.
    public static final String CAPABILITY_TEXT_TO_SPEECH = "text_to_speech";
    // Text-to-image generation (mnn-diffusion packages). Image-only like speech_to_text: kept out of
    // chat catalogues, the installed chat list, /v1/models and `tai load`.
    public static final String CAPABILITY_IMAGE_GENERATION = "image_generation";
    // Retired vision graphs (depth, scene and subject segmentation); kept as a filter. Tool
    // models like speech: never loaded, never chat or /v1/models.
    public static final String CAPABILITY_DEPTH_ESTIMATION = "depth_estimation";
    public static final String CAPABILITY_SCENE_SEGMENTATION = "scene_segmentation";
    public static final String CAPABILITY_SUBJECT_SEGMENTATION = "subject_segmentation";
    // SAM 2.1 graphs: segment what a point or box names. Download-only for now, no run path.
    public static final String CAPABILITY_PROMPTED_SEGMENTATION = "prompted_segmentation";
    public static final String CAPABILITY_IMAGE_INPUT = "image_input";
    public static final String CAPABILITY_AUDIO_INPUT = "audio_input";
    // Declared-only intent: no runtime processes video yet, so this rides on sourceCapabilities
    // (informational) and is deliberately kept out of endpointCapabilitiesFor.
    public static final String CAPABILITY_VIDEO_INPUT = "video_input";
    public static final String CAPABILITY_TOOL_USE = "tool_use";
    public static final String CAPABILITY_MOBILE_ACTIONS = "mobile_actions";
    public static final String CAPABILITY_CODE = "code";
    public static final String CAPABILITY_SPECULATIVE_DECODING = "speculative_decoding";
    public static final String CAPABILITY_LLM_THINKING = "llm_thinking";
    public static final String TOOL_MODE_NATIVE = "native";
    public static final String TOOL_MODE_PROMPT_FALLBACK = "prompt_fallback";

    public final String id;
    public final String displayName;
    public final String roleHint;
    public final String source;
    @Nullable public final String localPath;
    public final String license;
    public final long sizeBytes;
    public final Set<String> capabilities;
    public final Set<String> endpointCapabilities;
    public final Set<String> sourceCapabilities;
    public final boolean builtInCatalogEntry;
    @Nullable public final TaiModelProfile runtimeProfile;
    @NonNull public final String backend;
    @NonNull public final String format;
    @Nullable public final String architecture;
    @Nullable public final String quantization;
    public final int contextWindow;
    public final int endpointContextWindow;
    public final int sourceContextWindow;
    public final int defaultMaxOutputTokens;
    public final int recommendedRamGb;
    @Nullable public final String sha256;
    @Nullable public final String toolMode;

    public TaiModelSpec(
        @NonNull String id,
        @NonNull String displayName,
        @NonNull String roleHint,
        @NonNull String source,
        @Nullable String localPath,
        @NonNull String license,
        long sizeBytes,
        @NonNull Set<String> capabilities
    ) {
        this(id, displayName, roleHint, source, localPath, license, sizeBytes, capabilities, true);
    }

    public TaiModelSpec(
        @NonNull String id,
        @NonNull String displayName,
        @NonNull String roleHint,
        @NonNull String source,
        @Nullable String localPath,
        @NonNull String license,
        long sizeBytes,
        @NonNull Set<String> capabilities,
        boolean builtInCatalogEntry
    ) {
        this(id, displayName, roleHint, source, localPath, license, sizeBytes, capabilities,
            builtInCatalogEntry, null);
    }

    public TaiModelSpec(
        @NonNull String id,
        @NonNull String displayName,
        @NonNull String roleHint,
        @NonNull String source,
        @Nullable String localPath,
        @NonNull String license,
        long sizeBytes,
        @NonNull Set<String> capabilities,
        boolean builtInCatalogEntry,
        @Nullable TaiModelProfile runtimeProfile
    ) {
        this(id, displayName, roleHint, source, localPath, license, sizeBytes, capabilities,
            builtInCatalogEntry, runtimeProfile, inferBackend(localPath), inferFormat(localPath),
            null, null, 4096, 0, null);
    }

    public TaiModelSpec(
        @NonNull String id,
        @NonNull String displayName,
        @NonNull String roleHint,
        @NonNull String source,
        @Nullable String localPath,
        @NonNull String license,
        long sizeBytes,
        @NonNull Set<String> capabilities,
        boolean builtInCatalogEntry,
        @Nullable TaiModelProfile runtimeProfile,
        @NonNull String backend,
        @NonNull String format,
        @Nullable String architecture,
        @Nullable String quantization,
        int contextWindow,
        int recommendedRamGb,
        @Nullable String sha256
    ) {
        this(id, displayName, roleHint, source, localPath, license, sizeBytes, capabilities,
            builtInCatalogEntry, runtimeProfile, backend, format, architecture, quantization,
            contextWindow, contextWindow, defaultMaxOutputTokensFor(id, backend),
            recommendedRamGb, sha256, null, null);
    }

    public TaiModelSpec(
        @NonNull String id,
        @NonNull String displayName,
        @NonNull String roleHint,
        @NonNull String source,
        @Nullable String localPath,
        @NonNull String license,
        long sizeBytes,
        @NonNull Set<String> sourceCapabilities,
        boolean builtInCatalogEntry,
        @Nullable TaiModelProfile runtimeProfile,
        @NonNull String backend,
        @NonNull String format,
        @Nullable String architecture,
        @Nullable String quantization,
        int endpointContextWindow,
        int sourceContextWindow,
        int defaultMaxOutputTokens,
        int recommendedRamGb,
        @Nullable String sha256,
        @Nullable Set<String> endpointCapabilities,
        @Nullable String toolMode
    ) {
        this.id = id;
        this.displayName = displayName;
        this.roleHint = roleHint;
        this.source = source;
        this.localPath = localPath;
        this.license = license;
        this.sizeBytes = sizeBytes;
        this.builtInCatalogEntry = builtInCatalogEntry;
        this.runtimeProfile = runtimeProfile;
        this.backend = requireSupportedBackend(backend);
        this.format = requireSupportedFormat(format);
        if (!isSupportedBackendFormat(this.backend, this.format)) {
            throw new IllegalArgumentException("unsupported_backend_format");
        }
        this.architecture = architecture;
        this.quantization = quantization;
        LinkedHashSet<String> sourceCaps = normalizedCapabilities(sourceCapabilities);
        if (sourceCaps.isEmpty()) {
            sourceCaps.add(BACKEND_MNN_DIFFUSION.equals(this.backend) ? CAPABILITY_IMAGE_GENERATION : CAPABILITY_TEXT_CHAT);
        }
        LinkedHashSet<String> supportedEndpointCaps = endpointCapabilitiesFor(
            id, this.backend, this.format, sourceCaps, localPath);
        LinkedHashSet<String> endpointCaps = endpointCapabilities == null
            ? supportedEndpointCaps
            : normalizedCapabilities(endpointCapabilities);
        // Explicit endpoint metadata may narrow a model (for example a -vision variant), but it
        // may never widen what this backend and package shape can actually execute.
        endpointCaps.retainAll(supportedEndpointCaps);
        this.sourceCapabilities = Collections.unmodifiableSet(sourceCaps);
        this.endpointCapabilities = Collections.unmodifiableSet(endpointCaps);
        this.capabilities = this.endpointCapabilities;
        int requestedContext = endpointContextWindow > 0 ? endpointContextWindow : defaultEndpointContextWindowFor(id, this.backend);
        int artifactLimit = BACKEND_LITERT_LM.equals(this.backend) ? TaiContextWindowPolicy.artifactContextLimit(localPath) : 0;
        if (runtimeProfile != null && runtimeProfile.maxContextTokens > 0)
            artifactLimit = artifactLimit > 0 ? Math.min(artifactLimit, runtimeProfile.maxContextTokens) : runtimeProfile.maxContextTokens;
        this.endpointContextWindow = artifactLimit > 0 ? Math.min(requestedContext, artifactLimit) : requestedContext;
        this.sourceContextWindow = sourceContextWindow > 0 ? sourceContextWindow : this.endpointContextWindow;
        this.contextWindow = this.endpointContextWindow;
        this.defaultMaxOutputTokens = defaultMaxOutputTokens > 0 ? defaultMaxOutputTokens : defaultMaxOutputTokensFor(id, this.backend);
        this.recommendedRamGb = Math.max(0, recommendedRamGb);
        this.sha256 = sha256;
        this.toolMode = normalizedToolMode(toolMode, this.backend, endpointCaps);
    }

    /**
     * The same model with a different endpoint context window. Used by
     * {@link TaiContextWindowPolicy} to size the runtime and the advertised window per device
     * without touching the stored catalog or registry entry.
     */
    @NonNull
    public TaiModelSpec withEndpointContextWindow(int newEndpointContextWindow) {
        if (newEndpointContextWindow <= 0 || newEndpointContextWindow == endpointContextWindow) return this;
        return new TaiModelSpec(id, displayName, roleHint, source, localPath, license, sizeBytes,
            sourceCapabilities, builtInCatalogEntry, runtimeProfile, backend, format, architecture,
            quantization, newEndpointContextWindow, sourceContextWindow, defaultMaxOutputTokens,
            recommendedRamGb, sha256, endpointCapabilities, toolMode);
    }

    @NonNull
    public JSONObject toJson() throws JSONException {
        JSONObject json = new JSONObject();
        json.put("id", id);
        json.put("displayName", displayName);
        json.put("roleHint", roleHint);
        json.put("source", source);
        json.put("localPath", localPath == null ? JSONObject.NULL : localPath);
        json.put("license", license);
        json.put("sizeBytes", sizeBytes);
        json.put("builtInCatalogEntry", builtInCatalogEntry);
        json.put("runtimeProfile", TaiModelProfile.forModel(this).toJson());
        json.put("backend", backend);
        json.put("format", format);
        json.put("architecture", architecture == null ? JSONObject.NULL : architecture);
        json.put("quantization", quantization == null ? JSONObject.NULL : quantization);
        json.put("contextWindow", contextWindow);
        json.put("endpointContextWindow", endpointContextWindow);
        json.put("sourceContextWindow", sourceContextWindow);
        json.put("defaultMaxOutputTokens", defaultMaxOutputTokens);
        json.put("recommendedRamGb", recommendedRamGb);
        json.put("sha256", sha256 == null ? JSONObject.NULL : sha256);
        json.put("capabilities", capabilityArray(endpointCapabilities));
        json.put("endpointCapabilities", capabilityArray(endpointCapabilities));
        json.put("sourceCapabilities", capabilityArray(sourceCapabilities));
        json.put("toolMode", toolMode == null ? JSONObject.NULL : toolMode);
        json.put("capabilitiesVerified", false);
        json.put("capabilityVerification", "declared");
        json.put("capabilitySource", builtInCatalogEntry ? "catalog" : "import_or_user_metadata");
        return json;
    }

    @NonNull
    public static TaiModelSpec fromJson(@NonNull JSONObject json) {
        String localPath = json.isNull("localPath") ? null : json.optString("localPath", null);
        String backend = json.optString("backend", inferBackend(localPath));
        String format = json.optString("format", inferFormat(localPath));
        LinkedHashSet<String> legacyCapabilities = capabilitiesFromJson(json.optJSONArray("capabilities"));
        LinkedHashSet<String> sourceCapabilities = capabilitiesFromJson(json.optJSONArray("sourceCapabilities"));
        LinkedHashSet<String> endpointCapabilities = capabilitiesFromJson(json.optJSONArray("endpointCapabilities"));
        if (sourceCapabilities.isEmpty()) sourceCapabilities.addAll(legacyCapabilities);
        if (sourceCapabilities.isEmpty()) sourceCapabilities.addAll(endpointCapabilities);
        Set<String> endpointOverride = endpointCapabilities.isEmpty() ? null : endpointCapabilities;
        return new TaiModelSpec(
            json.optString("id", ""),
            json.optString("displayName", json.optString("id", "")),
            json.optString("roleHint", "Imported model"),
            json.optString("source", "imported"),
            localPath,
            json.optString("license", "User-provided model; license accepted externally"),
            json.optLong("sizeBytes", 0L),
            sourceCapabilities,
            json.optBoolean("builtInCatalogEntry", false),
            json.optJSONObject("runtimeProfile") == null ? null : TaiModelProfile.fromJson(json.optJSONObject("runtimeProfile")),
            backend,
            format,
            json.isNull("architecture") ? null : json.optString("architecture", null),
            json.isNull("quantization") ? null : json.optString("quantization", null),
            json.optInt("endpointContextWindow", json.optInt("contextWindow", defaultEndpointContextWindowFor(json.optString("id", ""), backend))),
            json.optInt("sourceContextWindow", json.optInt("contextWindow", defaultEndpointContextWindowFor(json.optString("id", ""), backend))),
            json.optInt("defaultMaxOutputTokens", defaultMaxOutputTokensFor(json.optString("id", ""), backend)),
            json.optInt("recommendedRamGb", 0),
            json.isNull("sha256") ? null : json.optString("sha256", null),
            endpointOverride,
            json.isNull("toolMode") ? null : json.optString("toolMode", null)
        );
    }

    @NonNull
    public static String inferBackend(@Nullable String path) {
        if (hasMnnHint(path)) return BACKEND_MNN_LLM;
        return BACKEND_LITERT_LM;
    }

    @NonNull
    public static String inferFormat(@Nullable String path) {
        if (hasKnownUnsupportedWeightHint(path)) return FORMAT_GGUF;
        if (hasMnnHint(path)) return FORMAT_MNN;
        return FORMAT_LITERTLM;
    }

    public static boolean isSupportedBackendFormat(@Nullable String backend, @Nullable String format) {
        return (BACKEND_LITERT_LM.equals(backend) && FORMAT_LITERTLM.equals(format))
            || (BACKEND_MNN_LLM.equals(backend) && FORMAT_MNN.equals(format))
            || (BACKEND_MNN_DIFFUSION.equals(backend) && FORMAT_MNN.equals(format));
    }

    /** True for a text-to-image model: it never loads into the chat runtime or shows in chat lists. */
    public boolean isImageGeneration() {
        return BACKEND_MNN_DIFFUSION.equals(backend)
            || endpointCapabilities.contains(CAPABILITY_IMAGE_GENERATION);
    }

    /** True for a retired vision tool graph (depth, scene or subject), left over on some phones:
     *  never loaded into the chat runtime or listed in chat lists, pickers and /v1/models. */
    public boolean isVisionTool() {
        return isVisionTool(capabilities) || isVisionTool(endpointCapabilities);
    }

    public static boolean isVisionTool(@NonNull Set<String> capabilities) {
        return capabilities.contains(CAPABILITY_DEPTH_ESTIMATION)
            || capabilities.contains(CAPABILITY_SCENE_SEGMENTATION)
            || capabilities.contains(CAPABILITY_SUBJECT_SEGMENTATION)
            || capabilities.contains(CAPABILITY_PROMPTED_SEGMENTATION);
    }

    @NonNull
    private static String requireSupportedBackend(@Nullable String backend) {
        if (BACKEND_LITERT_LM.equals(backend) || BACKEND_MNN_LLM.equals(backend)
            || BACKEND_MNN_DIFFUSION.equals(backend)) return backend;
        throw new IllegalArgumentException("unsupported_backend");
    }

    @NonNull
    private static String requireSupportedFormat(@Nullable String format) {
        if (FORMAT_LITERTLM.equals(format) || FORMAT_MNN.equals(format)) return format;
        throw new IllegalArgumentException("unsupported_format");
    }

    @NonNull
    public static LinkedHashSet<String> endpointCapabilitiesFor(
        @NonNull String id,
        @NonNull String backend,
        @NonNull String format,
        @NonNull Set<String> sourceCapabilities,
        @Nullable String localPath
    ) {
        LinkedHashSet<String> source = normalizedCapabilities(sourceCapabilities);
        LinkedHashSet<String> endpoint = new LinkedHashSet<>();
        if (!isSupportedBackendFormat(backend, format)) return endpoint;
        String normalizedId = normalizedIdentity(id);

        if (BACKEND_MNN_DIFFUSION.equals(backend)) {
            // A diffusion package does one thing; whatever else the source metadata claims is dropped.
            endpoint.add(CAPABILITY_IMAGE_GENERATION);
            return endpoint;
        }

        if (BACKEND_MNN_LLM.equals(backend)) {
            // MNN embedding packages (config.json declaring text_embeddings) route to MnnEmbeddingRuntime,
            // not the chat engine, so they expose embeddings exclusively.
            if (source.contains(CAPABILITY_TEXT_EMBEDDINGS)) {
                endpoint.add(CAPABILITY_TEXT_EMBEDDINGS);
                return endpoint;
            }
            addIfPresent(endpoint, source, CAPABILITY_TEXT_CHAT, source.isEmpty());
            // MNN multimodal models take image/audio paths injected as inline <img>/<audio> markup.
            // Video has no MNN runtime path, so it stays source-only.
            addIfPresent(endpoint, source, CAPABILITY_IMAGE_INPUT, false);
            addIfPresent(endpoint, source, CAPABILITY_AUDIO_INPUT, false);
            addIfPresent(endpoint, source, CAPABILITY_CODE, false);
            addIfPresent(endpoint, source, "multilingual", false);
            addIfPresent(endpoint, source, "reasoning", false);
            addIfPresent(endpoint, source, CAPABILITY_TOOL_USE, false);
            addIfPresent(endpoint, source, CAPABILITY_SPECULATIVE_DECODING, false);
            return endpoint;
        }

        // A raw .tflite path in this app is either the LiteRT embedding runtime or a Whisper ACFT
        // speech-to-text graph — branch on declared capability, not the extension, so a Whisper
        // package never falls into the embedding/sentencepiece path. Chat packages must be
        // .litertlm/.task containers even if user metadata incorrectly declares chat.
        // A speech model is speech-only wherever it lives: catalog entries have no local path yet.
        if (source.contains(CAPABILITY_SPEECH_TO_TEXT)) {
            endpoint.add(CAPABILITY_SPEECH_TO_TEXT);
            return endpoint;
        }
        if (source.contains(CAPABILITY_TEXT_TO_SPEECH)) {
            endpoint.add(CAPABILITY_TEXT_TO_SPEECH);
            return endpoint;
        }
        // A vision graph is tool-only too: its one capability, nothing chat-like.
        if (isVisionTool(source)) {
            addIfPresent(endpoint, source, CAPABILITY_DEPTH_ESTIMATION, false);
            addIfPresent(endpoint, source, CAPABILITY_SCENE_SEGMENTATION, false);
            addIfPresent(endpoint, source, CAPABILITY_SUBJECT_SEGMENTATION, false);
            addIfPresent(endpoint, source, CAPABILITY_PROMPTED_SEGMENTATION, false);
            return endpoint;
        }
        if (localPath != null && localPath.toLowerCase(Locale.ROOT).endsWith(".tflite")) {
            addIfPresent(endpoint, source, CAPABILITY_TEXT_EMBEDDINGS, false);
            return endpoint;
        }

        if (normalizedIdentity(TaiModelRegistry.MODEL_MOBILE_ACTIONS_270M).equals(normalizedId)) {
            endpoint.add(CAPABILITY_TEXT_CHAT);
            endpoint.add(CAPABILITY_TOOL_USE);
            endpoint.add(CAPABILITY_MOBILE_ACTIONS);
            return endpoint;
        }

        addIfPresent(endpoint, source, CAPABILITY_TEXT_CHAT, source.isEmpty());
        addIfPresent(endpoint, source, CAPABILITY_TEXT_EMBEDDINGS, false);
        addIfPresent(endpoint, source, CAPABILITY_IMAGE_INPUT, false);
        addIfPresent(endpoint, source, CAPABILITY_AUDIO_INPUT, false);
        addIfPresent(endpoint, source, CAPABILITY_TOOL_USE, false);
        addIfPresent(endpoint, source, CAPABILITY_CODE, false);
        addIfPresent(endpoint, source, "multilingual", false);
        addIfPresent(endpoint, source, "reasoning", false);
        addIfPresent(endpoint, source, CAPABILITY_LLM_THINKING, false);
        if (source.contains(CAPABILITY_SPECULATIVE_DECODING) && liteRtPackageHasSpeculativeDecoding(localPath)) {
            endpoint.add(CAPABILITY_SPECULATIVE_DECODING);
        }
        return endpoint;
    }

    @Nullable
    public static String toolModeFor(@NonNull String backend, @NonNull Set<String> endpointCapabilities) {
        if (!endpointCapabilities.contains(CAPABILITY_TOOL_USE)) return null;
        return BACKEND_MNN_LLM.equals(backend) ? TOOL_MODE_PROMPT_FALLBACK : TOOL_MODE_NATIVE;
    }

    @NonNull
    public static String redactToken(@Nullable String token) {
        if (token == null) return "";
        String value = token.trim();
        if (value.isEmpty()) return "";
        if (value.length() <= 12) return "..." + value.substring(Math.max(0, value.length() - 4));
        return value.substring(0, 6) + "..." + value.substring(value.length() - 4);
    }

    public static int defaultEndpointContextWindowFor(@Nullable String id, @Nullable String backend) {
        if (normalizedIdentity(TaiModelRegistry.MODEL_MOBILE_ACTIONS_270M).equals(normalizedIdentity(id))) return 1024;
        if (BACKEND_MNN_LLM.equals(backend)) return 8192;
        return 4096;
    }

    public static int defaultMaxOutputTokensFor(@Nullable String id, @Nullable String backend) {
        String normalizedId = normalizedIdentity(id);
        if (normalizedIdentity(TaiModelRegistry.MODEL_MOBILE_ACTIONS_270M).equals(normalizedId)) return 1024;
        if (normalizedIdentity(TaiModelRegistry.MODEL_GEMMA_4_E2B_IT).equals(normalizedId)
            || normalizedIdentity(TaiModelRegistry.MODEL_GEMMA_4_E4B_IT).equals(normalizedId)) {
            return 4000;
        }
        if (BACKEND_MNN_LLM.equals(backend)) return 1024;
        if (normalizedId.contains("qwen34bthinking2507")) return 2048;
        if (normalizedId.contains("qwen") || normalizedId.contains("deepseek")) return 4096;
        return 1024;
    }

    @NonNull
    private static JSONArray capabilityArray(@NonNull Set<String> values) {
        JSONArray capabilityArray = new JSONArray();
        for (String capability : values) capabilityArray.put(capability);
        return capabilityArray;
    }

    @NonNull
    private static LinkedHashSet<String> capabilitiesFromJson(@Nullable JSONArray capabilityArray) {
        LinkedHashSet<String> capabilities = new LinkedHashSet<>();
        if (capabilityArray != null) {
            for (int i = 0; i < capabilityArray.length(); i++) {
                String capability = capabilityArray.optString(i, "");
                if (!capability.isEmpty()) capabilities.add(capability);
            }
        }
        return capabilities;
    }

    @NonNull
    private static LinkedHashSet<String> normalizedCapabilities(@NonNull Set<String> capabilities) {
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        for (String capability : capabilities) {
            if (capability == null) continue;
            String value = capability.trim();
            if (!value.isEmpty()) normalized.add(value);
        }
        return normalized;
    }

    private static void addIfPresent(
        @NonNull LinkedHashSet<String> output,
        @NonNull Set<String> source,
        @NonNull String capability,
        boolean whenSourceEmpty
    ) {
        if (source.contains(capability) || whenSourceEmpty) output.add(capability);
    }

    @Nullable
    private static String normalizedToolMode(@Nullable String toolMode, @NonNull String backend, @NonNull Set<String> endpointCapabilities) {
        if (!endpointCapabilities.contains(CAPABILITY_TOOL_USE)) return null;
        if (TOOL_MODE_NATIVE.equals(toolMode) || TOOL_MODE_PROMPT_FALLBACK.equals(toolMode)) return toolMode;
        return toolModeFor(backend, endpointCapabilities);
    }

    /**
     * The probe's answer per model file, keyed by path, length and modification time. Opening a
     * multi-GB bundle natively takes seconds, and one /v1/models request reaches this 6-10 times
     * per speculative-decoding model (spec copies, context-window policy, variants), so uncached
     * the listing took 12-16 s on a phone. A replaced or re-downloaded file gets a new key.
     */
    private static final Map<String, Boolean> SPECULATIVE_PROBES = new ConcurrentHashMap<>();

    private static boolean liteRtPackageHasSpeculativeDecoding(@Nullable String localPath) {
        if (localPath == null || localPath.trim().isEmpty()) return false;
        File file = new File(localPath);
        if (!file.isFile() || !file.canRead()) return false;
        String key = file.getAbsolutePath() + '|' + file.length() + '|' + file.lastModified();
        Boolean known = SPECULATIVE_PROBES.get(key);
        if (known != null) return known;
        boolean has;
        // LiteRT-LM 0.18.0: ModelInfo.from() replaced Capabilities; only an LLM bundle answers.
        try (ModelInfo info = ModelInfo.from(file.getAbsolutePath())) {
            has = info instanceof LlmCapability && ((LlmCapability) info).hasSpeculativeDecodingSupport();
        } catch (Throwable ignored) {
            has = false;
        }
        SPECULATIVE_PROBES.put(key, has);
        return has;
    }

    private static boolean hasMnnHint(@Nullable String path) {
        String value = path == null ? "" : path.toLowerCase(Locale.ROOT);
        // A LiteRT file is LiteRT wherever it lives, and only the last segment names the package:
        // a ".../qwen-mnn-test/model.litertlm" path is not an MNN package.
        if (value.endsWith(".litertlm") || value.endsWith(".task") || value.endsWith(".tflite")) return false;
        String name = value.substring(value.lastIndexOf('/') + 1);
        return name.contains("mnn") || name.equals("config.json");
    }

    /**
     * Whether a file named so holds a model an engine of the {@link #BACKEND_LITERT_LM} family reads. GGUF
     * is Phonon's alone, by the architecture the catalogue gives it: no other GGUF runs here.
     */
    static boolean isModelFile(@NonNull String fileName, @Nullable String architecture) {
        String name = fileName.toLowerCase(Locale.ROOT);
        if (PhononTtsRuntime.ARCHITECTURE.equalsIgnoreCase(architecture)) return name.endsWith(".gguf");
        return name.endsWith(".litertlm") || name.endsWith(".task") || name.endsWith(".tflite");
    }

    private static boolean hasKnownUnsupportedWeightHint(@Nullable String path) {
        String value = path == null ? "" : path.toLowerCase(Locale.ROOT);
        return value.endsWith(".gguf")
            || value.endsWith(".safetensors")
            || value.endsWith(".bin")
            || value.endsWith(".pt")
            || value.endsWith(".onnx");
    }

    @NonNull
    private static String normalizedIdentity(@Nullable String value) {
        return value == null ? "" : value.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
    }

    /** EmbeddingGemma's native output width and its Matryoshka truncation points (768/512/256/128). */
    private static final int EMBEDDINGGEMMA_DIMENSIONS = 768;
    private static final int[] EMBEDDINGGEMMA_MATRYOSHKA_DIMS = {768, 512, 256, 128};

    private static boolean isEmbeddingGemma(@NonNull String id, @Nullable String localPath) {
        String probe = (id + " " + (localPath == null ? "" : localPath)).toLowerCase(Locale.ROOT);
        return probe.contains("embeddinggemma");
    }

    /**
     * The model's native embedding output width for {@code /v1/models}, or 0 when this family is
     * not recognised (an MNN embedding package reports its own dimensions only once loaded).
     */
    public static int embeddingDimensionsFor(@NonNull String id, @Nullable String localPath) {
        return isEmbeddingGemma(id, localPath) ? EMBEDDINGGEMMA_DIMENSIONS : 0;
    }

    /** The Matryoshka truncation sizes this embedding model supports via {@code dimensions}, largest first. */
    @NonNull
    public static int[] embeddingMatryoshkaDimsFor(@NonNull String id, @Nullable String localPath) {
        return isEmbeddingGemma(id, localPath) ? EMBEDDINGGEMMA_MATRYOSHKA_DIMS.clone() : new int[0];
    }

    /**
     * The installed window graphs beside {@code localPath}, sorted ascending, for a LiteRT
     * EmbeddingGemma-style install ({@code ..._seqNNNN_...}): {@code [256, 512, 1024]} once the
     * downloader has fetched the smaller siblings next to a seq1024 primary. Empty when the file
     * is missing, unreadable, or its name carries no window at all (a non-EmbeddingGemma embedder,
     * or one imported under a renamed file). Not cached like {@link #revisionFor}: it is a single
     * directory listing, and the directory changing (a sibling finishing a background download) is
     * exactly the case {@code /v1/models} needs to see on its very next call.
     */
    @NonNull
    public static int[] windowsFor(@Nullable String localPath) {
        if (localPath == null || localPath.trim().isEmpty()) return new int[0];
        java.util.Map<Integer, File> siblings = TaiImportProfiles.siblingWindowGraphs(new File(localPath));
        int[] windows = new int[siblings.size()];
        int i = 0;
        for (Integer window : siblings.keySet()) windows[i++] = window; // TreeMap: already ascending
        return windows;
    }

    /**
     * A stable, cheap revision for {@code /v1/models}: a hash of the model file's name, size and
     * mtime, never its bytes, so a 300 MB file is never re-read. Cached per (path, size, mtime)
     * triple so repeat {@code /v1/models} calls for the same unchanged file skip the digest too.
     * {@code null} when the file cannot be stat'd.
     */
    @Nullable
    public static String revisionFor(@Nullable String localPath) {
        if (localPath == null || localPath.trim().isEmpty()) return null;
        File file = new File(localPath);
        if (!file.exists()) return null;
        long size = file.isDirectory() ? 0L : file.length();
        long mtime = file.lastModified();
        String cacheKey = localPath + '|' + size + '|' + mtime;
        String cached = revisionCache.get(cacheKey);
        if (cached != null) return cached;
        String revision = hashRevision(file.getName(), size, mtime);
        revisionCache.put(cacheKey, revision);
        return revision;
    }

    private static final java.util.concurrent.ConcurrentHashMap<String, String> revisionCache =
        new java.util.concurrent.ConcurrentHashMap<>();

    @NonNull
    private static String hashRevision(@NonNull String name, long size, long mtime) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            digest.update((name + '|' + size + '|' + mtime).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            byte[] hash = digest.digest();
            StringBuilder hex = new StringBuilder(16);
            for (int i = 0; i < 8; i++) hex.append(String.format(Locale.ROOT, "%02x", hash[i]));
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return Integer.toHexString((name + size + mtime).hashCode());
        }
    }
}
