package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.TaiRemoteClient;

import java.util.Locale;

/** One message of a chat, as stored. */
public final class AssistantMessage {
    public static final String ROLE_USER = "user";
    public static final String ROLE_ASSISTANT = "assistant";

    public static final String STATE_COMPLETE = "complete";
    public static final String STATE_STREAMING = "streaming";
    public static final String STATE_STOPPED = "stopped";
    public static final String STATE_ERROR = "error";
    public static final String STATE_WAITING = "waiting";

    /** The runtime process died or could not be reached. */
    public static final String ERROR_RUNTIME_DIED = "runtime_died";
    /** The model is not downloaded or its files are gone. */
    public static final String ERROR_MODEL_NOT_DOWNLOADED = "model_not_downloaded";
    /** The model is downloaded but not loaded, and the runtime does not load it on demand. */
    public static final String ERROR_MODEL_NOT_LOADED = "model_not_loaded";
    /** The phone has too little free memory to load or run the model. */
    public static final String ERROR_NOT_ENOUGH_MEMORY = "not_enough_memory";
    /** The runtime did not answer in time. */
    public static final String ERROR_TIMEOUT = "timeout";
    /** The stream ended without a single character of answer. */
    public static final String ERROR_EMPTY_ANSWER = "empty_answer";
    /** Anything else. */
    public static final String ERROR_OTHER = "error";
    /** On an answer that is complete: the service cut it off at the most its model may write. */
    public static final String NOTE_CUT_OFF = "cut_off";
    /** An online server's queue is full; asking again in a minute usually works. */
    public static final String ERROR_SERVER_BUSY = "server_busy";
    /**
     * A free plan's limit is reached. Written {@code free_limit@<epoch ms>} when the server named
     * when it lifts; {@link #freeLimitLiftsAt} reads that back.
     */
    public static final String ERROR_FREE_LIMIT = "free_limit";
    /** The online server no longer has the model the Assistant asks for. */
    public static final String ERROR_MODEL_GONE = "model_gone";
    /** The online server refused the key. */
    public static final String ERROR_KEY_REFUSED = "key_refused";
    /** Anything else the online server refused, written {@code said@<its own words>}; {@link #serverWords} reads them back. */
    public static final String ERROR_SAID = "said";
    /** The same of a coding agent that works in a chat of its own. */
    public static final String ERROR_AGENT = "agent";
    /** The online server could not be reached. */
    public static final String ERROR_OFFLINE = "offline";

    /**
     * How a message with {@code state} in the store stands: one that is streaming there while nobody writes it ({@code written}
     * false) was cut off, as when the launcher's process went or its end could not be stored.
     */
    @NonNull
    static String standing(@NonNull String state, boolean written) {
        return STATE_STREAMING.equals(state) && !written ? STATE_STOPPED : state;
    }

    public final long id;
    public final long chatId;
    @NonNull public final String role;
    @NonNull public final String text;
    @NonNull public final String state;
    @Nullable public final String errorCode;
    public final long createdMs;
    /** How long the answer took, from the start of the request (model load excluded); null when not measured. */
    @Nullable public final Long durationMs;
    /** Start of the request to the first token, in ms; null when not measured. */
    @Nullable public final Long ttftMs;
    /** Tokens the runtime counted in the answer; null when it sent no count. */
    @Nullable public final Integer outputTokens;

    public AssistantMessage(long id, long chatId, @NonNull String role, @NonNull String text,
                            @NonNull String state, @Nullable String errorCode, long createdMs) {
        this(id, chatId, role, text, state, errorCode, createdMs, null, null, null);
    }

    /** What the model thought before answering; null when it did not think. */
    @Nullable public final String thinking;
    /** How long it thought, in ms; null while it still does or when it did not. */
    @Nullable public final Long thinkingMs;

    public AssistantMessage(long id, long chatId, @NonNull String role, @NonNull String text,
                            @NonNull String state, @Nullable String errorCode, long createdMs,
                            @Nullable Long durationMs, @Nullable Long ttftMs, @Nullable Integer outputTokens) {
        this(id, chatId, role, text, state, errorCode, createdMs, durationMs, ttftMs, outputTokens, null, null);
    }

    public AssistantMessage(long id, long chatId, @NonNull String role, @NonNull String text,
                            @NonNull String state, @Nullable String errorCode, long createdMs,
                            @Nullable Long durationMs, @Nullable Long ttftMs, @Nullable Integer outputTokens,
                            @Nullable String thinking, @Nullable Long thinkingMs) {
        this(id, chatId, role, text, state, errorCode, createdMs, durationMs, ttftMs, outputTokens, thinking,
            thinkingMs, null);
    }

    /** The settings card of this answer as stored JSON ({@link SettingsCard#fromJson}); null for none. */
    @Nullable public final String card;

    public AssistantMessage(long id, long chatId, @NonNull String role, @NonNull String text,
                            @NonNull String state, @Nullable String errorCode, long createdMs,
                            @Nullable Long durationMs, @Nullable Long ttftMs, @Nullable Integer outputTokens,
                            @Nullable String thinking, @Nullable Long thinkingMs, @Nullable String card) {
        this(id, chatId, role, text, state, errorCode, createdMs, durationMs, ttftMs, outputTokens, thinking,
            thinkingMs, card, null);
    }

    /**
     * The guide sections a question was sent with, to an on-device model ({@link AssistantHelpTurn}).
     * No page shows them: they are sent again after the question each time the chat is, so the
     * runtime sees the conversation it holds and does not prefill it all again. Null for none.
     */
    @Nullable public final String guide;
    /** What this answer did in the Assistant's terminal, as stored JSON ({@link AssistantJob#fromJson}); null for nothing. */
    @Nullable public final String job;
    /** A question's pictures as stored JSON ({@code AgentImage}); null for none. */
    @Nullable public final String images;
    @Nullable private AssistantJob jobRead;
    @Nullable private AssistantMissed missedRead;

    public AssistantMessage(long id, long chatId, @NonNull String role, @NonNull String text,
                            @NonNull String state, @Nullable String errorCode, long createdMs,
                            @Nullable Long durationMs, @Nullable Long ttftMs, @Nullable Integer outputTokens,
                            @Nullable String thinking, @Nullable Long thinkingMs, @Nullable String card,
                            @Nullable String guide) {
        this(id, chatId, role, text, state, errorCode, createdMs, durationMs, ttftMs, outputTokens, thinking,
            thinkingMs, card, guide, null);
    }

    public AssistantMessage(long id, long chatId, @NonNull String role, @NonNull String text,
                            @NonNull String state, @Nullable String errorCode, long createdMs,
                            @Nullable Long durationMs, @Nullable Long ttftMs, @Nullable Integer outputTokens,
                            @Nullable String thinking, @Nullable Long thinkingMs, @Nullable String card,
                            @Nullable String guide, @Nullable String job) {
        this(id, chatId, role, text, state, errorCode, createdMs, durationMs, ttftMs, outputTokens, thinking,
            thinkingMs, card, guide, job, null);
    }

    public AssistantMessage(long id, long chatId, @NonNull String role, @NonNull String text,
                            @NonNull String state, @Nullable String errorCode, long createdMs,
                            @Nullable Long durationMs, @Nullable Long ttftMs, @Nullable Integer outputTokens,
                            @Nullable String thinking, @Nullable Long thinkingMs, @Nullable String card,
                            @Nullable String guide, @Nullable String job, @Nullable String images) {
        this.images = images;
        this.job = job;
        this.guide = guide;
        this.card = card;
        this.thinking = thinking;
        this.thinkingMs = thinkingMs;
        this.durationMs = durationMs;
        this.ttftMs = ttftMs;
        this.outputTokens = outputTokens;
        this.id = id;
        this.chatId = chatId;
        this.role = role;
        this.text = text;
        this.state = state;
        this.errorCode = errorCode;
        this.createdMs = createdMs;
    }

    /** {@link #job}, read once. */
    @NonNull
    AssistantJob job() {
        AssistantJob read = jobRead;
        if (read == null) jobRead = read = AssistantJob.fromJson(job);
        return read;
    }

    /** What stands under an answer to "What did I miss?", from {@link #card}, read once; null for any other message. */
    @Nullable
    AssistantMissed missed() {
        if (missedRead == null && card != null) missedRead = AssistantMissed.fromJson(card);
        return missedRead;
    }

    /** This message with {@code guide} as the sections it is sent with. */
    @NonNull
    AssistantMessage withGuide(@Nullable String guide) {
        return new AssistantMessage(id, chatId, role, text, state, errorCode, createdMs, durationMs, ttftMs,
            outputTokens, thinking, thinkingMs, card, guide, job, images);
    }

    public boolean isUser() {
        return ROLE_USER.equals(role);
    }

    /**
     * Maps an online server's error to the code the page words: its code as the client read it,
     * the HTTP status, when a refused 429 lifts (epoch ms, 0 when the server named no wait), and
     * what the server said, kept when no code here words it. Never null.
     */
    @NonNull
    public static String remoteErrorFor(@Nullable String raw, int status, long liftsAtMs, @Nullable String words) {
        String code = raw == null ? "" : raw.toLowerCase(Locale.ROOT);
        // The client's own refusals name no server's state, whatever status they carry.
        if (code.equals("remote_not_configured") || code.equals("remote_url_refused")) return ERROR_OTHER;
        // An account with nothing left, or a model outside its plan, does not come back on its own.
        if (status == 402 || (status == 429 && liftsAtMs <= 0 && TaiRemoteClient.aboutTheAccount(code + " " + words))) {
            return said(words);
        }
        // A 413 rate_limit (one request over the per-minute cap) never lifts by waiting.
        if (status == 429 || (status != 413 && code.contains("rate_limit"))) {
            return liftsAtMs > 0 ? ERROR_FREE_LIMIT + "@" + liftsAtMs : ERROR_FREE_LIMIT;
        }
        if (status == 503 || status == 529 || code.equals("503") || code.equals("529")
            || code.contains("overloaded") || code.equals("service_unavailable")) return ERROR_SERVER_BUSY;
        if (status == 410 || code.equals("model_not_found") || code.equals("model_decommissioned")) {
            return ERROR_MODEL_GONE;
        }
        if (status == 401 || status == 403 || code.equals("invalid_api_key")) return ERROR_KEY_REFUSED;
        if (code.equals("remote_unreachable")) return ERROR_OFFLINE;
        if (code.equals("remote_timeout")) return ERROR_TIMEOUT;
        return said(words);
    }

    /** The server's words as a code; {@link #ERROR_OTHER} when it sent none, or a web page in their place. */
    @NonNull
    static String said(@Nullable String words) {
        String said = words == null ? "" : words.trim();
        return said.isEmpty() || said.startsWith("<") ? ERROR_OTHER : ERROR_SAID + "@" + said;
    }

    /** What the server said, from its code; empty for any other code. */
    @NonNull
    public static String serverWords(@Nullable String code) {
        for (String kind : new String[] {ERROR_SAID + "@", ERROR_AGENT + "@"}) if (code != null && code.startsWith(kind)) return code.substring(kind.length());
        return "";
    }

    /** When a free limit lifts, in epoch ms, from its code; 0 when the code names no time. */
    public static long freeLimitLiftsAt(@Nullable String code) {
        if (code == null || !code.startsWith(ERROR_FREE_LIMIT + "@")) return 0L;
        try {
            return Long.parseLong(code.substring(ERROR_FREE_LIMIT.length() + 1));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    /** Maps a Feature request error code to the code the page words. Never null. */
    @NonNull
    public static String errorFor(@Nullable String raw) {
        String code = raw == null ? "" : raw.toLowerCase(Locale.ROOT);
        switch (code) {
            case "tai_runtime_crashed":
            case "tai_runtime_unavailable":
            case "tai_runtime_send_failed":
            case "tai_runtime_transport_failed":
            case "tai_runtime_stream_failed":
            case "tai_runtime_interrupted":
                return ERROR_RUNTIME_DIED;
            case "tai_runtime_timeout":
                return ERROR_TIMEOUT;
            case "model_not_installed":
            case "model_not_found":
            case "model_file_missing":
                return ERROR_MODEL_NOT_DOWNLOADED;
            case "model_not_loaded":
                return ERROR_MODEL_NOT_LOADED;
            case "insufficient_memory":
            case "low_available_memory":
            case "available_memory_unknown":
            case "out_of_memory":
                return ERROR_NOT_ENOUGH_MEMORY;
            default:
                return code.contains("memory") ? ERROR_NOT_ENOUGH_MEMORY
                    : code.contains("timeout") ? ERROR_TIMEOUT
                    : ERROR_OTHER;
        }
    }
}
