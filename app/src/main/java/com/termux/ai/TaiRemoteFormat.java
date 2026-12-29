package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.net.URI;
import java.util.Locale;

/**
 * The request format an online server speaks. Everything above {@link TaiRemoteClient} keeps the
 * OpenAI shape; {@link TaiMessagesFormat} turns it into Anthropic's and back, {@link TaiResponsesFormat}
 * into OpenAI's Responses and back.
 */
public enum TaiRemoteFormat {
    /** {@code POST {base}/chat/completions}, the key as a bearer token. */
    OPENAI("openai"),
    /** Anthropic's {@code POST {base}/v1/messages}, the key in {@code x-api-key}. */
    MESSAGES("messages"),
    /** OpenAI's {@code POST {base}/responses}, the key as a bearer token. Never found by asking a server. */
    RESPONSES("responses");

    /** What the settings store. */
    @NonNull public final String id;

    TaiRemoteFormat(@NonNull String id) {
        this.id = id;
    }

    @Nullable
    static TaiRemoteFormat byId(@Nullable String id) {
        for (TaiRemoteFormat format : values()) if (format.id.equals(id)) return format;
        return null;
    }

    /**
     * The format an address names by itself, or {@code null}: the whole address of a request, a path
     * that ends in {@code /anthropic} as the services that offer both formats have it, or Anthropic's
     * own host.
     */
    @Nullable
    static TaiRemoteFormat named(@Nullable String typed) {
        String value = TaiRemoteClient.trimSlashes(typed).toLowerCase(Locale.ROOT);
        if (value.endsWith(TaiRemoteClient.PATH_MESSAGES)) return MESSAGES;
        if (value.endsWith(TaiRemoteClient.PATH_CHAT)) return OPENAI;
        if (value.endsWith(TaiRemoteClient.PATH_RESPONSES)) return RESPONSES;
        if (value.endsWith("/v1")) value = value.substring(0, value.length() - 3);
        if (value.endsWith("/anthropic")) return MESSAGES;
        try {
            return "api.anthropic.com".equals(new URI(value).getHost()) ? MESSAGES : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * The format of a server from what it answered an empty request at each format's address (0 for no
     * answer), or {@code null} when that does not tell. One that has both gets OpenAI's. Told by the
     * address that is there when the other is not, or by the one that read the request (400, 422): a
     * limit, an outage or a login page answers for every address alike, and some servers look at the
     * key first.
     */
    @Nullable
    static TaiRemoteFormat judge(int chatStatus, int messagesStatus) {
        if (read(chatStatus)) return OPENAI;
        if (missing(messagesStatus) && chatStatus > 0 && !missing(chatStatus)) return OPENAI;
        if (missing(chatStatus) && messagesStatus > 0 && !missing(messagesStatus)) return MESSAGES;
        return read(messagesStatus) && TaiRemoteClient.refusesKey(chatStatus) ? MESSAGES : null;
    }

    /** The server looked at the request and found it empty. */
    private static boolean read(int status) {
        return status == 400 || status == 422;
    }

    /** The server has nothing at this address. */
    private static boolean missing(int status) {
        return status == 404 || status == 405 || status == 501;
    }
}
