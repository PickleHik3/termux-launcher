package com.termux.app.assistant.extensions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Collections;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** One chat's runner in the host, as the app knows it. */
final class ExtensionSession {
    final long chatId;
    /** The host it was opened in, and the code it was opened with; null until it is open. */
    @Nullable ExtensionHost host;
    @NonNull String code = "";
    @NonNull volatile JSONArray tools = new JSONArray();
    @NonNull volatile JSONArray commands = new JSONArray();
    @NonNull volatile Set<String> events = Collections.emptySet();
    /** What {@code setActiveTools} chose; null while nobody did. */
    @Nullable volatile Set<String> chosen;
    /** Messages to go before the next request of the answer being made. */
    final Queue<JSONObject> injected = new ConcurrentLinkedQueue<>();
    // Written by the host's reading thread, which may never wait for the session's own lock: it is
    // held while a request waits for that thread.
    /** What to ask once the answer at hand has ended. */
    final Queue<String> followUps = new ConcurrentLinkedQueue<>();
    /** What an extension sent as a question, so its {@code input} says where it came from. */
    final Set<String> sent = ConcurrentHashMap.newKeySet();
    /** Questions the extensions asked on their own since the user last asked one. */
    final AtomicInteger ownTurns = new AtomicInteger();
    final AtomicBoolean compact = new AtomicBoolean();
    /** The question being shown to {@code input}, not part of the session yet; 0 for none. */
    volatile long before;
    /** The answer being made; 0 for none. */
    volatile long answerId;
    @Nullable String model;

    ExtensionSession(long chatId) {
        this.chatId = chatId;
    }

    boolean listens(@NonNull String event) {
        return events.contains(event);
    }
}
