package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * The user's word before a command runs. The answer's thread waits here while the page asks. "Always
 * allow" lasts until the launcher's process ends, and never reaches another chat, nor a terminal
 * of the user's: one they share is allowed by itself.
 */
public final class AssistantApprovals {

    public enum Answer { RUN, ALLOW_CHAT, REFUSE }

    /** How often a waiting command looks whether its answer was stopped. */
    private static final long LOOK_MS = 200L;

    private static final AssistantApprovals SHARED = new AssistantApprovals();

    /** Where a chat may run commands unasked: 0 for the terminals it opened, else the pane the user shares. */
    private final Map<Long, Set<Integer>> allowed = new HashMap<>();
    /** The commands waiting for a word, by message. */
    private final Map<Long, Asked> asked = new HashMap<>();

    private static final class Asked {
        final int step;
        @Nullable Answer answer;
        /** What they chose, where it is a choice that is asked. */
        @Nullable String choice;

        Asked(int step) {
            this.step = step;
        }
    }

    @NonNull
    public static AssistantApprovals shared() {
        return SHARED;
    }

    synchronized boolean isAllowed(long chatId, int sharedPane) {
        Set<Integer> panes = allowed.get(chatId);
        return panes != null && panes.contains(sharedPane);
    }

    /** What is asked about at {@code sharedPane} is allowed for the whole chat from now on. */
    synchronized void allow(long chatId, int sharedPane) {
        allowed.computeIfAbsent(chatId, id -> new HashSet<>()).add(sharedPane);
    }

    /** Step {@code step} of message {@code messageId} is about to be asked about: its word may come from now on. */
    synchronized void open(long messageId, int step) {
        asked.put(messageId, new Asked(step));
    }

    /** Waits for the word on message {@code messageId}, opened before; false for no, or when cancelled. */
    synchronized boolean await(long chatId, int sharedPane, long messageId, @NonNull BooleanSupplier cancelled) {
        Asked mine = asked.get(messageId);
        if (mine == null) return false;
        try {
            while (mine.answer == null) {
                if (cancelled.getAsBoolean()) return false;
                wait(LOOK_MS);
            }
            Answer answer = mine.answer;
            if (answer == Answer.ALLOW_CHAT) allow(chatId, sharedPane);
            return answer != Answer.REFUSE;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } finally {
            // A command of the same answer may have opened its own question since.
            asked.remove(messageId, mine);
        }
    }

    /**
     * Waits for what the user chooses for message {@code messageId}, opened before: "" once they {@code said} something in
     * a message of their own, null when cancelled.
     */
    @Nullable
    synchronized String awaitChoice(long messageId, @NonNull BooleanSupplier cancelled, @NonNull BooleanSupplier said) {
        Asked mine = asked.get(messageId);
        if (mine == null) return null;
        try {
            while (mine.choice == null) {
                if (cancelled.getAsBoolean()) return null;
                if (said.getAsBoolean()) return "";
                wait(LOOK_MS);
            }
            return mine.choice;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            asked.remove(messageId, mine);
        }
    }

    /** What the user chose for step {@code step}; false when that one does not wait for it, as in {@link #answer}. */
    synchronized boolean choose(long messageId, int step, @NonNull String choice) {
        Asked waits = asked.get(messageId);
        if (waits == null || waits.step != step || waits.choice != null) return false;
        waits.choice = choice;
        notifyAll();
        return true;
    }

    /**
     * The user's word on step {@code step}, the one they read; false when that one does not wait for it
     * (a second tap, an answer that was stopped, a command that came after it).
     */
    public synchronized boolean answer(long messageId, int step, @NonNull Answer answer) {
        Asked waits = asked.get(messageId);
        if (waits == null || waits.step != step || waits.answer != null) return false;
        waits.answer = answer;
        notifyAll();
        return true;
    }

    /** Whether step {@code step} of message {@code messageId} waits for the user's word, and they have not said it yet. */
    synchronized boolean isOpen(long messageId, int step) {
        Asked waits = asked.get(messageId);
        return waits != null && waits.step == step && waits.answer == null && waits.choice == null;
    }

    /** The user took a terminal of theirs back: shared again, it is asked about again. */
    synchronized void forget(long chatId, int sharedPane) {
        Set<Integer> panes = allowed.get(chatId);
        if (panes != null) panes.remove(sharedPane);
    }

    /** A deleted chat's permission goes with it. */
    synchronized void forgetChat(long chatId) {
        allowed.remove(chatId);
    }
}
