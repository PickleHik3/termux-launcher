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
import java.util.HashMap;
import java.util.Map;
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
    }

    private final Programs programs;
    /** A folder of the launcher's own, for what an agent is given of it. */
    private final File own;
    private final ScheduledExecutorService clock;
    private final Map<Long, AgentLink> links = new HashMap<>();
    private final Map<Long, ScheduledFuture<?>> ends = new HashMap<>();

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
        synchronized (this) {
            ScheduledFuture<?> end = ends.remove(agent.chatId);
            if (end != null) end.cancel(false);
            link = links.get(agent.chatId);
        }
        if (link == null || !link.alive()) {
            File program = programs.find(agent.kind);
            if (program == null) throw new IOException(agent.kind.title + " is not installed.");
            link = AgentLink.start(agent.kind, program, folder, agent.model, agent.session, own, programs.starter(agent.chatId), programs::end);
            synchronized (this) {
                links.put(agent.chatId, link);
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
            synchronized (this) {
                if (links.get(agent.chatId) == its) ends.put(agent.chatId, clock.schedule(() -> close(agent.chatId, its), IDLE_MS, TimeUnit.MILLISECONDS));
            }
        }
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
