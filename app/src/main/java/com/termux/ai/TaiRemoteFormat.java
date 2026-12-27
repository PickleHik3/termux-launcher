package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.net.URI;
import java.util.Locale;

/**
 * The request format an online server speaks. Everything above {@link TaiRemoteClient} keeps the
 * OpenAI shape; {@link TaiMessagesFormat} turns it into Anthropic's and back.
 */
public enum TaiRemoteFormat {
    /** {@code POST {base}/chat/completions}, the key as a bearer token. */
    OPENAI("openai"),
    /** Anthropic's {@code POST {base}/v1/messages}, the key in {@code x-api-key}. */
    MESSAGES("messages");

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
     * answer), or {@code null} when that does not tell. One that has both gets OpenAI's. A refused key
     * says nothing by itself: some servers look at the key before they look at the address.
     */
    @Nullable
    static TaiRemoteFormat judge(int chatStatus, int messagesStatus) {
        boolean noChat = missing(chatStatus);
        if (!noChat && !unsure(chatStatus)) return OPENAI;
        if (noChat && !missing(messagesStatus) && !down(messagesStatus)) return MESSAGES;
        if (TaiRemoteClient.refusesKey(chatStatus)) {
            if (missing(messagesStatus)) return OPENAI;
            if (!unsure(messagesStatus)) return MESSAGES;
        }
        return null;
    }

    /** The server has nothing at this address. */
    static boolean missing(int status) {
        return status == 404 || status == 405 || status == 501;
    }

    private static boolean unsure(int status) {
        return down(status) || TaiRemoteClient.refusesKey(status);
    }

    /** No answer, or one from in front of the server. */
    private static boolean down(int status) {
        return status <= 0 || status == 502 || status == 503 || status == 504;
    }
}
