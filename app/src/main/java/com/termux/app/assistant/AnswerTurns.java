package com.termux.app.assistant;

import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.TaiCallerRequests;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Whose turn it is to be answered. A chat has one answer at a time; chats are answered side by side, as many as there are
 * places for who makes the answer. An answer runs on a thread of its chat's, after the one before it there has ended. One
 * that finds no place waits in the store, and begins in its turn ({@link #next}).
 *
 * <p>Any thread may call, and none waits but in {@link #awaitStopped}.
 */
final class AnswerTurns {
    private final Object lock = new Object();
    private final Executor threads;
    /** Makes an answer from beginning to end. */
    private final Consumer<Generation> make;
    /** How many answers an online model makes at once. */
    private final int mostOnline;

    /** All below is guarded by {@link #lock}. The answer each chat has now, the one that began first first. */
    private final Map<Long, Generation> running = new LinkedHashMap<>();
    /** The ended answers whose end is not told yet, by chat. */
    private final Map<Long, Generation> ending = new HashMap<>();
    /** The chats that have a thread, with the answers that are to run there after the one at hand. */
    private final Map<Long, ArrayDeque<Generation>> lines = new HashMap<>();
    /** The waiting answers that found no place, by message, and where they looked for one. */
    private Map<Long, Generation.Room> placeless = Collections.emptyMap();
    /** The chats whose waiting questions take no turn. */
    private final Set<Long> aside = new HashSet<>();
    /** The chats whose waiting answers are being stopped: none of them begins now. */
    private final Set<Long> halted = new HashSet<>();
    private int mostAgents = 2;
    private volatile boolean modelReady = true;

    AnswerTurns(@NonNull Executor threads, int mostOnline, @NonNull Consumer<Generation> make) {
        this.threads = threads;
        this.mostOnline = mostOnline;
        this.make = make;
    }

    /** How many coding agents work at once. */
    void setMostAgents(int most) {
        synchronized (lock) {
            mostAgents = most;
        }
    }

    /** Whether the Assistant's model can answer now. A coding agent brings its own. */
    void setModelReady(boolean ready) {
        modelReady = ready;
    }

    boolean modelReady() {
        return modelReady;
    }

    // ------------------------------------------------------------------------ who is answered

    /** The chat's answer that is being made and was not stopped; null for none. */
    @Nullable
    Generation in(long chatId) {
        synchronized (lock) {
            return at(chatId);
        }
    }

    @Nullable
    private Generation at(long chatId) {
        Generation g = running.get(chatId);
        return g == null || g.live.stopped() ? null : g;
    }

    /** The chats whose answer is being made and was not stopped, the one that began first first. */
    @NonNull
    List<Long> chats() {
        List<Long> chats = new ArrayList<>();
        synchronized (lock) {
            for (Generation g : running.values()) if (!g.live.stopped()) chats.add(g.chatId);
        }
        return chats;
    }

    /** It has ended, and the listeners are about to hear how ({@link #told}): who reads in between does not take it for gone. */
    void ending(@NonNull Generation g) {
        synchronized (lock) {
            ending.put(g.chatId, g);
        }
    }

    void told(@NonNull Generation g) {
        synchronized (lock) {
            ending.remove(g.chatId, g);
        }
    }

    boolean isEnding(long chatId) {
        synchronized (lock) {
            return ending.containsKey(chatId);
        }
    }

    /** Whether the chat has an answer, one that was stopped and has not ended yet too. */
    boolean works(long chatId) {
        synchronized (lock) {
            return running.containsKey(chatId);
        }
    }

    /** The chats {@link #works} is true of. */
    @NonNull
    Set<Long> working() {
        synchronized (lock) {
            return new HashSet<>(running.keySet());
        }
    }

    // ------------------------------------------------------------------------ beginning and ending

    /** Makes it the chat's answer, on its thread. False when the chat has one. Its place is found there ({@link #place}). */
    boolean begin(@NonNull Generation g) {
        synchronized (lock) {
            if (at(g.chatId) != null) return false;
            put(g);
        }
        run(g);
        return true;
    }

    private void put(Generation g) {
        // One that was stopped gives way at once, and the new one stands last.
        running.remove(g.chatId);
        running.put(g.chatId, g);
    }

    /** It has ended, or never began: its place is free, and its chat too. */
    void end(@NonNull Generation g) {
        synchronized (lock) {
            running.remove(g.chatId, g);
        }
    }

    /** Runs it on its chat's thread, after the one before it there has ended: a stopped one ends before the next begins. */
    private void run(Generation g) {
        synchronized (lock) {
            ArrayDeque<Generation> line = lines.get(g.chatId);
            if (line != null) {
                line.add(g);
                return;
            }
            lines.put(g.chatId, new ArrayDeque<>());
        }
        threads.execute(() -> {
            for (Generation next = g; next != null; ) {
                make.accept(next);
                synchronized (lock) {
                    next = lines.get(g.chatId).poll();
                    if (next == null) {
                        lines.remove(g.chatId);
                        lock.notifyAll();
                    }
                }
            }
        });
    }

    /** Until no stopped answer's thread is left, {@code mostMs} at most: it goes on until its command is dead. */
    void awaitStopped(long mostMs) {
        long until = SystemClock.uptimeMillis() + mostMs;
        synchronized (lock) {
            while (!running.keySet().containsAll(lines.keySet())) {
                long left = until - SystemClock.uptimeMillis();
                if (left <= 0L) return;
                try {
                    lock.wait(left);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    // ------------------------------------------------------------------------ places

    /** Gives it a place with {@code modelId}, unless it has one. False when all are taken; one that was stopped needs none. */
    boolean place(@NonNull Generation g, @Nullable String modelId) {
        synchronized (lock) {
            return g.placed || g.live.stopped() || give(g, modelId);
        }
    }

    @androidx.annotation.VisibleForTesting
    boolean isPlaced(@NonNull Generation g) {
        synchronized (lock) {
            return g.placed;
        }
    }

    private boolean give(Generation g, @Nullable String modelId) {
        boolean other = g.other != null;
        g.modelId = other ? null : modelId;
        g.onPhone = !other && !TaiCallerRequests.isRemoteModel(modelId);
        int taken = 0;
        for (Generation each : running.values()) {
            if (each != g && each.placed && !each.live.stopped() && each.room() == g.room()) taken++;
        }
        // The phone's memory holds one model at work.
        g.placed = taken < (other ? mostAgents : g.onPhone ? 1 : mostOnline);
        return g.placed;
    }

    /**
     * It found no place and waits in the store, its chat without an answer meanwhile. False when it was stopped by then: a
     * Stop that came before it was stored found nothing to end yet, and until it is ended no other answer begins it again.
     */
    boolean putOff(@NonNull Generation g) {
        synchronized (lock) {
            placeless = new HashMap<>(placeless);
            placeless.put(g.live.messageId(), g.room());
            if (g.live.stopped()) return false;
            running.remove(g.chatId, g);
            return true;
        }
    }

    /**
     * Has those of {@code waiting}, oldest first, that find a place begin, one of each chat. Returns the ones that found
     * out now that there is none for them.
     */
    @NonNull
    List<AssistantMessage> next(@NonNull List<AssistantMessage> waiting, @Nullable String modelId,
                                @NonNull Function<AssistantMessage, Generation> answer) {
        Set<Long> chats = new HashSet<>();
        Map<Long, Generation.Room> left = new HashMap<>();
        List<Generation> begun = new ArrayList<>();
        List<AssistantMessage> told = new ArrayList<>();
        synchronized (lock) {
            for (AssistantMessage each : waiting) {
                if (aside.contains(each.chatId) || halted.contains(each.chatId)) continue;
                // One that was stopped before it ran still ends this very question.
                if (!chats.add(each.chatId) || running.containsKey(each.chatId)) continue;
                Generation g = answer.apply(each);
                if (give(g, modelId)) {
                    put(g);
                    begun.add(g);
                } else {
                    left.put(each.id, g.room());
                    if (!placeless.containsKey(each.id)) told.add(each);
                }
            }
            placeless = left;
        }
        for (Generation g : begun) run(g);
        return told;
    }

    /** What the waiting answer {@code messageId} waits for, as things stand now. */
    @NonNull
    Conversation.Waits waits(long messageId) {
        synchronized (lock) {
            Generation.Room room = placeless.get(messageId);
            if (room == null || !modelReady && room != Generation.Room.AGENT) return Conversation.Waits.FOR_MODEL;
            boolean onPhone = room == Generation.Room.PHONE;
            long asking = -1L;
            for (Generation g : running.values()) {
                if (g.live.stopped() || !g.placed || g.room() != room) continue;
                if (onPhone) return new Conversation.Waits(Conversation.Waits.What.ANSWER, g.chatId);
                AssistantJob job = g.live.job();
                if (asking < 0L && job != null && job.asks()) asking = g.chatId;
            }
            return onPhone ? Conversation.Waits.FOR_MODEL : asking > 0L
                ? new Conversation.Waits(Conversation.Waits.What.USER, asking) : new Conversation.Waits(Conversation.Waits.What.PLACE, -1L);
        }
    }

    // ------------------------------------------------------------------------ out of turn

    /** While chats are set aside, their waiting questions take no turn. */
    void setAside(@NonNull Collection<Long> chats, boolean aside) {
        synchronized (lock) {
            if (aside) this.aside.addAll(chats);
            else this.aside.removeAll(chats);
        }
    }

    /**
     * Stops the chat's answer, which has yet to be ended, and returns it. Without one there, null: with {@code halts} nothing
     * that waits in the chat begins then until {@link #resume}.
     */
    @Nullable
    Generation stop(long chatId, boolean halts) {
        synchronized (lock) {
            Generation g = at(chatId);
            if (g != null) g.live.stop();
            else if (halts) halted.add(chatId);
            return g;
        }
    }

    /**
     * Before the agent of {@code chatId} is stopped by who started it. True when it is at no work: nothing that waits there
     * begins then until {@link #resume}. One at work ends without telling who started it.
     */
    boolean halt(long chatId) {
        synchronized (lock) {
            Generation g = at(chatId);
            if (g != null) g.quiet = true;
            else halted.add(chatId);
            return g == null;
        }
    }

    void resume(long chatId) {
        synchronized (lock) {
            halted.remove(chatId);
        }
    }
}
