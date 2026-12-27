package com.termux.app.assistant;

import androidx.annotation.NonNull;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * The user's word before a command runs. The answer's thread waits here while the page asks. "Allow
 * for this chat" lasts until the launcher's process ends, and never reaches another chat.
 */
public final class AssistantApprovals {

    public enum Answer { RUN, ALLOW_CHAT, REFUSE }

    /** How often a waiting command looks whether its answer was stopped. */
    private static final long LOOK_MS = 200L;

    private static final AssistantApprovals SHARED = new AssistantApprovals();

    private final Set<Long> allowedChats = new HashSet<>();
    /** The answers waiting for a word, by message; null until it comes. */
    private final Map<Long, Answer> asked = new HashMap<>();

    @NonNull
    public static AssistantApprovals shared() {
        return SHARED;
    }

    synchronized boolean isAllowed(long chatId) {
        return allowedChats.contains(chatId);
    }

    /** A command of message {@code messageId} is about to be asked about: its word may come from now on. */
    synchronized void open(long messageId) {
        asked.put(messageId, null);
    }

    /** Waits for the word on message {@code messageId}, opened before; false for no, or when cancelled. */
    synchronized boolean await(long chatId, long messageId, @NonNull BooleanSupplier cancelled) {
        try {
            while (asked.get(messageId) == null) {
                if (cancelled.getAsBoolean()) return false;
                wait(LOOK_MS);
            }
            Answer answer = asked.get(messageId);
            if (answer == Answer.ALLOW_CHAT) allowedChats.add(chatId);
            return answer != Answer.REFUSE;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } finally {
            asked.remove(messageId);
        }
    }

    /** The user's word; false when nothing waits for it (a second tap, an answer that was stopped). */
    public synchronized boolean answer(long messageId, @NonNull Answer answer) {
        if (!asked.containsKey(messageId) || asked.get(messageId) != null) return false;
        asked.put(messageId, answer);
        notifyAll();
        return true;
    }

    /** A deleted chat's permission goes with it. */
    synchronized void forgetChat(long chatId) {
        allowedChats.remove(chatId);
    }
}
