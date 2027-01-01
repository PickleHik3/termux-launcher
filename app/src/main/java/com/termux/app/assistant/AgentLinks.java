package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.assistant.link.AgentEnd;
import com.termux.app.assistant.link.AgentHost;
import com.termux.app.assistant.link.AgentLink;
import com.termux.app.assistant.link.CodingAgent;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * The programs of the agents that work in chats of their own, one for each chat at most. One that has answered stays for
 * {@link #IDLE_MS}, as a next message comes to it at once then; after that the next message starts it again, and it goes
 * on with its conversation.
 */
final class AgentLinks {
    static final long IDLE_MS = 2 * 60_000L;

    /** What finds and starts programs on the phone. */
    interface Programs {
        /** Where {@code agent} is installed; null for nowhere. */
        @Nullable File find(@NonNull CodingAgent agent);

        /** Starts what belongs to chat {@code chatId}. */
        @NonNull AgentLink.Starter starter(long chatId);

        void end(@NonNull Process process);

        /** What an agent is to know of where it answers, besides its own instructions; null for nothing. */
        @Nullable
        default String tells() {
            return null;
        }
    }

    private final Programs programs;
    /** A folder of the launcher's own, for what an agent is given of it. */
    private final File own;
    private final ScheduledExecutorService clock;
    private final Map<Long, AgentLink> links = new HashMap<>();
    private final Map<Long, ScheduledFuture<?>> ends = new HashMap<>();
    /** Whose program each chat has. */
    private final Map<Long, CodingAgent> kinds = new HashMap<>();
    /** Those that end with the turn they are in. */
    private final Set<AgentLink> outdated = new HashSet<>();

    AgentLinks(@NonNull Programs programs, @NonNull File own, @NonNull ScheduledExecutorService clock) {
        this.programs = programs;
        this.own = own;
        this.clock = clock;
    }

    /** Where {@code agent} is installed; null for nowhere. */
    @Nullable
    File installed(@NonNull CodingAgent agent) {
        return programs.find(agent);
    }

    /**
     * Has {@code agent} answer {@code text} in {@code folder}, and tells {@code host} of it. {@code stops} is given what
     * stops it, before it is asked. One turn of a chat at a time.
     */
    @NonNull
    @WorkerThread
    AgentEnd turn(@NonNull StartedAgent agent, @NonNull File folder, @NonNull String text, @NonNull AgentHost host,
                  @NonNull Consumer<Runnable> stops) throws IOException {
        AgentLink link;
        String tells = programs.tells();
        synchronized (this) {
            ScheduledFuture<?> end = ends.remove(agent.chatId);
            if (end != null) end.cancel(false);
            link = links.get(agent.chatId);
        }
        // It learns that when it starts, and what it answers with.
        boolean knows = link != null && java.util.Objects.equals(link.told(), tells) && link.answersWith(agent.model, agent.effort);
        if (link != null && !knows) link.close();
        if (link == null || !knows || !link.alive()) {
            File program = programs.find(agent.kind);
            if (program == null) throw new IOException(agent.kind.title + " is not installed.");
            link = AgentLink.start(agent.kind, program, folder, agent.model, agent.effort, agent.session, own, tells, programs.starter(agent.chatId), programs::end);
            synchronized (this) {
                links.put(agent.chatId, link);
                kinds.put(agent.chatId, agent.kind);
            }
        }
        AgentLink its = link;
        AtomicBoolean over = new AtomicBoolean();
        stops.accept(() -> {
            if (!over.get()) its.interrupt();
        });
        try {
            return its.turn(text, host);
        } finally {
            over.set(true);
            boolean old;
            synchronized (this) {
                old = outdated.remove(its);
                if (links.get(agent.chatId) == its) {
                    if (old) links.remove(agent.chatId);
                    else ends.put(agent.chatId, clock.schedule(() -> close(agent.chatId, its), IDLE_MS, TimeUnit.MILLISECONDS));
                }
            }
            if (old) its.close();
        }
    }

    /**
     * The user signed in with {@code agent}: a program of it that runs may know only that they were not (Codex reads the
     * account when it starts). The next message starts a new one. One that is at work does that first.
     */
    @WorkerThread
    void renew(@NonNull CodingAgent agent) {
        List<AgentLink> idle = new ArrayList<>();
        synchronized (this) {
            for (Map.Entry<Long, AgentLink> each : new ArrayList<>(links.entrySet())) {
                if (kinds.get(each.getKey()) != agent) continue;
                ScheduledFuture<?> end = ends.remove(each.getKey());
                if (end == null) {
                    outdated.add(each.getValue());
                    continue;
                }
                end.cancel(false);
                links.remove(each.getKey());
                idle.add(each.getValue());
            }
        }
        for (AgentLink each : idle) each.close();
    }

    private void close(long chatId, @NonNull AgentLink link) {
        synchronized (this) {
            if (links.get(chatId) != link || !ends.containsKey(chatId)) return;
            links.remove(chatId);
            ends.remove(chatId);
        }
        link.close();
    }

    /** Ends the chat's program, if there is one. It may take two seconds. */
    @WorkerThread
    void close(long chatId) {
        AgentLink link;
        synchronized (this) {
            link = links.remove(chatId);
            ScheduledFuture<?> end = ends.remove(chatId);
            if (end != null) end.cancel(false);
        }
        if (link != null) link.close();
    }
}
