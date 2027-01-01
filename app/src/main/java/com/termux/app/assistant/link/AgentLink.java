package com.termux.app.assistant.link;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * One coding agent at work: a program with no window, which is asked for one turn after another. A turn blocks its thread
 * until the agent has ended it; {@link #interrupt} and {@link #close} come from any.
 */
public final class AgentLink {
    /** Starts a program that is to run on its own, in a group of its own. */
    public interface Starter {
        @NonNull Process start(@NonNull List<String> argv, @NonNull File folder, @NonNull Map<String, String> more) throws IOException;

        /** The home folder of what it starts, with the settings the user gave it; null where nobody can say. */
        @Nullable default File home() {
            return null;
        }
    }

    /** What an agent that was asked to stop gets to do so. */
    private static final long STOPS_MS = 5_000L;
    private static final long LOOKS_MS = 500L;
    private static final long VERSION_MS = 15_000L;
    /** A line longer than this is no message the launcher needs. */
    private static final int LINE_MOST = 8 * 1024 * 1024;
    private static final int LINES_MOST = 256, WHY_MOST = 600;
    /** The program has ended, or closed its output. */
    private static final String OVER = "";

    private final AgentWire wire;
    private final Process process;
    private final Consumer<Process> kill;
    private final BlockingQueue<String> lines = new LinkedBlockingQueue<>(LINES_MOST);
    private final StringBuilder complaints = new StringBuilder();
    private volatile Thread complains;
    private volatile boolean closed;
    private volatile long interruptedMs;

    /** What it was told of where it answers; null for nothing. */
    @Nullable
    public String told() {
        return wire.start.told;
    }

    /** Whether it answers with {@code model}, thinking as hard as {@code effort} says. */
    public boolean answersWith(@Nullable String model, @Nullable String effort) {
        return java.util.Objects.equals(wire.start.model, model) && java.util.Objects.equals(wire.start.effort, effort);
    }

    private AgentLink(AgentWire wire, Process process, Consumer<Process> kill) {
        this.wire = wire;
        this.process = process;
        this.kill = kill;
    }

    /**
     * Starts {@code agent}, {@code program}, in {@code folder}. {@code model}: the user's own name for one, null for the
     * agent's choice, as is {@code effort}. {@code session}: the conversation to go on with, null for a new one. {@code own}: a folder of the
     * launcher's. {@code told}: what it is to know of where it answers, null for nothing. {@code kill} ends the program and
     * all it started.
     */
    @NonNull
    public static AgentLink start(@NonNull CodingAgent agent, @NonNull File program, @NonNull File folder, @Nullable String model,
                                  @Nullable String effort, @Nullable String session, @NonNull File own, @Nullable String told, @NonNull Starter starter,
                                  @NonNull Consumer<Process> kill) throws IOException {
        int version = agent == CodingAgent.OPENCODE ? OpenCodeWire.known(version(program, folder, starter, kill)) : 0;
        AgentWire.Start start = new AgentWire.Start(folder, model, effort, session, version, told);
        for (java.util.Map.Entry<String, String> each : agent.given(start).entrySet()) {
            if (!own.isDirectory() && !own.mkdirs()) throw new IOException("Cannot make " + own);
            File file = new File(own, each.getKey());
            byte[] text = each.getValue().getBytes(StandardCharsets.UTF_8);
            // Another one may be reading it.
            if (!file.isFile() || !java.util.Arrays.equals(text, Files.readAllBytes(file.toPath()))) Files.write(file.toPath(), text);
        }
        AgentWire wire = agent.wire(start, own, starter.home());
        List<String> argv = new ArrayList<>();
        argv.add(program.getPath());
        argv.addAll(wire.words());
        AgentLink link = new AgentLink(wire, starter.start(argv, folder, wire.environment()), kill);
        wire.out = link::send;
        link.reads("agent-out", link::out);
        link.complains = link.reads("agent-err", link::err);
        try {
            wire.open();
        } catch (IOException e) {
            // It ended at once: the turn tells why.
        }
        return link;
    }

    /** What {@code program} answers to {@code --version}. */
    private static String version(File program, File folder, Starter starter, Consumer<Process> kill) throws IOException {
        Process process = starter.start(java.util.Arrays.asList(program.getPath(), "--version"), folder, Collections.emptyMap());
        process.getOutputStream().close();
        try {
            return ProgramAnswer.of(process, Collections.emptyList(), line -> true, VERSION_MS, kill).get(0);
        } catch (IOException | IndexOutOfBoundsException e) {
            // It does not say.
            return "";
        }
    }

    private Thread reads(String name, Runnable run) {
        Thread thread = new Thread(run, name);
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    private void out() {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder line = new StringBuilder();
            for (int c; (c = in.read()) >= 0; ) {
                if (c != '\n') {
                    if (line.length() <= LINE_MOST) line.append((char) c);
                    continue;
                }
                if (line.length() > 0 && line.length() <= LINE_MOST) lines.put(line.toString());
                line.setLength(0);
                // A long one keeps its room only while it is read.
                if (line.capacity() > 1 << 20) line.trimToSize();
            }
        } catch (IOException e) {
            // Its end, as any other.
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        closed = true;
        while (!lines.offer(OVER)) lines.poll();
    }

    private void err() {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8))) {
            char[] some = new char[4096];
            for (int n; (n = in.read(some)) >= 0; ) {
                synchronized (complaints) {
                    complaints.append(some, 0, n);
                    if (complaints.length() > 4 * WHY_MOST) complaints.delete(0, complaints.length() - 2 * WHY_MOST);
                }
            }
        } catch (IOException e) {
            // Nothing more to tell.
        }
    }

    private void send(@NonNull JSONObject message) throws IOException {
        byte[] line = (message + "\n").getBytes(StandardCharsets.UTF_8);
        OutputStream in = process.getOutputStream();
        synchronized (in) {
            in.write(line);
            in.flush();
        }
    }

    /**
     * Whether the program still runs. The process is asked: its output's end is read a moment after it, or never while
     * something it started holds the output open. What an ended one left running ends here, whichever was seen first.
     */
    public boolean alive() {
        if (!closed && process.isAlive()) return true;
        close();
        return false;
    }

    /** Asks {@code text} and tells {@code host} what the agent makes of it, until it is done. Interrupted before, it asks nothing. */
    @NonNull
    public AgentEnd turn(@NonNull String text, @NonNull AgentHost host) {
        try {
            AgentEnd end = interruptedMs > 0L ? AgentEnd.STOPPED : asked(text, host);
            // Any other message would wait in vain: the next one starts a new program.
            if (wire.unopened != null) close();
            return end;
        } finally {
            interruptedMs = 0L;
        }
    }

    private AgentEnd asked(String text, AgentHost host) {
        List<String> later = new ArrayList<>();
        try {
            // What it said while nobody listened is no part of this turn, and what it asked then has a no. Its conversation's
            // name can come before the first turn.
            Nobody nobody = new Nobody();
            for (String line; (line = lines.poll()) != null; ) {
                if (line.equals(OVER)) return over();
                read(line, nobody);
            }
            if (wire.unopened != null) return wire.unopened;
            if (nobody.session != null) host.session(nobody.session);
            wire.turnBegins();
            wire.ask(text);
            long spokeMs = now();
            while (true) {
                String line = lines.poll(LOOKS_MS, TimeUnit.MILLISECONDS);
                if (OVER.equals(line)) return over();
                AgentEnd end = line == null ? wire.silent(now() - spokeMs) : read(line, host);
                if (line != null) spokeMs = now();
                if (end == null && interruptedMs > 0L && now() - interruptedMs > STOPS_MS) {
                    close();
                    return AgentEnd.STOPPED;
                }
                if (interruptedMs == 0L) for (String each : host.heard()) {
                    if (end != null || !wire.steer(each)) later.add(each);
                    else host.given(Collections.singletonList(each));
                }
                if (end == null) continue;
                List<String> returned = wire.returned();
                host.returned(returned);
                later.addAll(returned);
                if (end.how != AgentEnd.How.DONE || later.isEmpty() || interruptedMs > 0L) return end;
                wire.ask(String.join("\n\n", later));
                host.given(new ArrayList<>(later));
                for (String each : later) host.taken(each);
                later.clear();
            }
        } catch (IOException e) {
            return over();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            close();
            return AgentEnd.STOPPED;
        }
    }

    @Nullable
    private AgentEnd read(String line, AgentHost host) throws IOException {
        // Anything else on its output is a program's chatter.
        if (!line.startsWith("{")) return null;
        try {
            return wire.read(new JSONObject(line), host);
        } catch (JSONException e) {
            return null;
        }
    }

    /** The program is gone: why, as far as it said. */
    private AgentEnd over() {
        try {
            // Its last words may still be on their way, and closing it cuts them off.
            if (interruptedMs == 0L) complains.join(1_000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        close();
        if (interruptedMs > 0L) return AgentEnd.STOPPED;
        String said;
        synchronized (complaints) {
            said = complaints.toString().replaceAll("\u001b\\[[0-9;?]*[a-zA-Z]", "").trim();
        }
        return AgentEnd.failed(said.length() > WHY_MOST ? "…" + said.substring(said.length() - WHY_MOST) : said);
    }

    /** Asks the agent to stop its turn, the one that comes next if it is at none. One that does not is ended. */
    public void interrupt() {
        if (interruptedMs > 0L) return;
        interruptedMs = Math.max(1L, now());
        try {
            wire.interrupt();
        } catch (IOException e) {
            // It is over already.
        }
    }

    /** Ends the program. Its conversation stays, to be gone on with. */
    public void close() {
        closed = true;
        try {
            process.getOutputStream().close();
        } catch (IOException e) {
            // Closed by its end.
        }
        kill.accept(process);
    }

    private static long now() {
        return System.nanoTime() / 1_000_000L;
    }

    /** Hears nothing but its conversation's name, and allows nothing. */
    private static final class Nobody implements AgentHost {
        @Nullable String session;

        @Override public void session(@NonNull String id) {
            session = id;
        }

        @Override public void says(@NonNull String words) {
        }

        @Override public void thinks(@NonNull String words) {
        }

        @Override public void begins(@NonNull String id, @NonNull AgentCall call) {
        }

        @NonNull @Override public String refuses(@NonNull String id, @NonNull AgentCall call) {
            return "Nobody was there to allow it. Ask again if it is still needed.";
        }

        @Override public void ends(@NonNull String id, @NonNull String printed, @Nullable Integer exit, boolean failed) {
        }

        @NonNull @Override public List<String> heard() {
            return Collections.emptyList();
        }
    }
}
