package com.termux.app.assistant.extensions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.tools.BashTool;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The extension host in Node: one JSON object a line each way, over the process's first output and input
 * (the host is started so that nothing an extension prints gets there). A request that was given up and is
 * not let go of by its extension ends the whole process, so Stop reaches everything.
 */
final class NodeExtensionHost implements ExtensionHost {
    static final int PROTOCOL = 1;
    private static final long LOOK_MS = 50;
    private static final int QUEUE = 256;
    /** A line stands in memory several times over while it is read, in the home screen's process. */
    private static final int LINE_MOST = 8 * 1024 * 1024;
    /** A line this long leaves its buffer behind. */
    private static final int LINE_KEPT = 64 * 1024;
    /** How many messages of one request may wait to be taken. */
    private static final int WAITING_MOST = 64;

    private final BashTool.Starter starter;
    private final Process process;
    private final Listener listener;
    private final long graceMs;
    private final AtomicInteger ids = new AtomicInteger();
    private final Map<Integer, BlockingQueue<JSONObject>> pending = new ConcurrentHashMap<>();
    /** Requests given up that the host has not answered yet. */
    private final Set<Integer> abandoned = ConcurrentHashMap.newKeySet();
    private final LinkedBlockingDeque<String> out = new LinkedBlockingDeque<>(QUEUE);
    private final AtomicBoolean closed = new AtomicBoolean();
    private final LinkedBlockingQueue<JSONObject> ready = new LinkedBlockingQueue<>();
    @Nullable private volatile String why;

    /**
     * Starts {@code command} in {@code directory} and waits for its first line.
     *
     * @param cancelled ends the wait, as Stop does
     */
    NodeExtensionHost(@NonNull BashTool.Starter starter, @NonNull String command, @NonNull File directory, @NonNull Listener listener,
                      long readyMs, long graceMs, @NonNull java.util.function.BooleanSupplier cancelled) throws IOException {
        this.starter = starter;
        this.listener = listener;
        this.graceMs = graceMs;
        process = starter.start(command, directory);
        thread("assistant-extensions-read", () -> read(process.getInputStream()));
        thread("assistant-extensions-write", () -> write(process.getOutputStream()));
        long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(readyMs);
        JSONObject first = null;
        try {
            while (first == null && !cancelled.getAsBoolean() && !closed.get() && System.nanoTime() < end) {
                first = ready.poll(LOOK_MS, TimeUnit.MILLISECONDS);
            }
            if (first == null) first = ready.poll();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (first == null || first.optInt("protocol") != PROTOCOL || first.has("error")) {
            String said = first == null ? "The extension host did not start." : first.optString("error",
                "The extension host speaks another protocol.");
            kill(said);
            throw new IOException(said);
        }
    }

    private static void thread(String name, Runnable run) {
        Thread thread = new Thread(run, name);
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * Lines are split on LF alone: the JSON may hold any other sign a reader would split on. Whatever goes
     * wrong here, running out of memory or stack too, ends the host and nothing else.
     */
    private void read(InputStream in) {
        try {
            lines(in);
        } catch (Throwable e) {
            // Ended below.
        }
        kill("The extension host stopped.");
    }

    private void lines(InputStream in) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        byte[] buffer = new byte[16 * 1024];
        for (int n; (n = in.read(buffer)) > 0; ) {
            int from = 0;
            for (int i = 0; i < n; i++) {
                if (buffer[i] != '\n') continue;
                line.write(buffer, from, i - from);
                from = i + 1;
                if (line.size() > 0) receive(new String(line.toByteArray(), StandardCharsets.UTF_8));
                if (line.size() > LINE_KEPT) line = new ByteArrayOutputStream();
                else line.reset();
            }
            line.write(buffer, from, n - from);
            if (line.size() > LINE_MOST) throw new IOException("A line of the extension host was too long.");
        }
    }

    private void receive(String line) throws IOException {
        if (JsonDepth.tooDeep(line)) throw new IOException("A line of the extension host was nested too deeply.");
        JSONObject message;
        try {
            message = new JSONObject(line);
        } catch (JSONException e) {
            return;
        }
        String type = message.optString("type");
        if (type.equals("ready")) {
            if (ready.isEmpty()) ready.add(message);
            return;
        }
        if (type.equals("response") || type.equals("update") || type.equals("call")) {
            int id = message.optInt(type.equals("call") ? "parent" : "id");
            BlockingQueue<JSONObject> waiting = pending.get(id);
            if (waiting != null) {
                // An update replaces what was said before: while the user is asked, only the newest waits.
                if (type.equals("update")) waiting.removeIf(each -> "update".equals(each.optString("type")));
                if (type.equals("call") && waiting.size() >= WAITING_MOST) reply(message, null, "Too many calls wait.");
                else waiting.add(message);
                return;
            }
            if (type.equals("response")) {
                answeredLate(id, message);
            } else if (type.equals("call")) {
                reply(message, null, "The request has ended.");
            }
            return;
        }
        listener.onMessage(message);
    }

    private void write(OutputStream stream) {
        try {
            while (!closed.get()) {
                String line = out.poll(LOOK_MS, TimeUnit.MILLISECONDS);
                if (line == null) continue;
                stream.write(line.getBytes(StandardCharsets.UTF_8));
                stream.write('\n');
                if (out.isEmpty()) stream.flush();
            }
        } catch (IOException | RuntimeException e) {
            kill("The extension host stopped.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void kill(String reason) {
        if (!closed.compareAndSet(false, true)) return;
        why = reason;
        starter.end(process);
        for (BlockingQueue<JSONObject> waiting : pending.values()) waiting.add(new JSONObject());
        listener.onClosed(reason);
    }

    /**
     * A request given up has to be answered within the grace time, or the process ends. Watched on a thread
     * of its own: the one that writes may itself be stuck, behind a host that reads no more.
     */
    private void abandon(int id) {
        abandoned.add(id);
        thread("assistant-extensions-abandoned", () -> {
            try {
                Thread.sleep(graceMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (abandoned.contains(id)) kill("An extension hung; the extension host was restarted.");
        });
    }

    private static JSONObject line(Object... pairs) {
        JSONObject out = new JSONObject();
        try {
            for (int i = 0; i < pairs.length; i += 2) out.put((String) pairs[i], pairs[i + 1]);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return out;
    }

    private void reply(JSONObject asked, @Nullable JSONObject result, @Nullable String error) {
        send(line("type", "reply", "call", asked.optInt("call"), "result", result, "error", error));
    }

    @NonNull
    @Override
    public JSONObject request(@NonNull String method, @NonNull JSONObject params, @NonNull Waiting waiting) throws IOException {
        if (closed.get()) throw new IOException(why);
        if (waiting.cancelled.getAsBoolean()) throw new IOException("Cancelled.");
        int id = ids.incrementAndGet();
        BlockingQueue<JSONObject> inbox = new LinkedBlockingQueue<>();
        pending.put(id, inbox);
        try {
            String request = line("type", "request", "id", id, "method", method, "params", params).toString();
            long left = TimeUnit.MILLISECONDS.toNanos(waiting.timeoutMs);
            long last = System.nanoTime();
            while (!out.offer(request, LOOK_MS, TimeUnit.MILLISECONDS)) {
                if (closed.get()) throw new IOException(why);
                if (waiting.cancelled.getAsBoolean()) throw new IOException("Cancelled.");
                long now = System.nanoTime();
                if (!waiting.paused.getAsBoolean()) left -= now - last;
                last = now;
                if (waiting.timeoutMs > 0 && left <= 0) {
                    kill("The extension host takes nothing more; it was restarted.");
                    throw new IOException(tooLong(waiting));
                }
            }
            last = System.nanoTime();
            while (true) {
                JSONObject message = inbox.poll(LOOK_MS, TimeUnit.MILLISECONDS);
                long now = System.nanoTime();
                if (!waiting.paused.getAsBoolean()) left -= now - last;
                last = now;
                if (message != null) {
                    switch (message.optString("type")) {
                        case "update":
                            waiting.update.accept(message);
                            break;
                        case "call":
                            try {
                                reply(message, waiting.call.apply(message), null);
                            } catch (RuntimeException e) {
                                reply(message, null, String.valueOf(e.getMessage()));
                            }
                            // What the app took to answer is not the extension's time.
                            last = System.nanoTime();
                            break;
                        case "response":
                            if (message.has("error")) throw new IOException(message.optString("error"));
                            JSONObject result = message.optJSONObject("result");
                            return result != null ? result : new JSONObject();
                        default:
                            throw new IOException(why);
                    }
                    continue;
                }
                if (closed.get()) throw new IOException(why);
                boolean cancelled = waiting.cancelled.getAsBoolean();
                if (cancelled || waiting.timeoutMs > 0 && left <= 0) {
                    abandon(id);
                    send(line("type", "cancel", "id", id));
                    throw new IOException(cancelled ? "Cancelled." : tooLong(waiting));
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            send(line("type", "cancel", "id", id));
            throw new IOException("Cancelled.");
        } finally {
            pending.remove(id);
            // Answered in the moment it was given up: nothing is waited for any more.
            for (JSONObject late; (late = inbox.poll()) != null; ) {
                if ("response".equals(late.optString("type"))) answeredLate(id, late);
            }
        }
    }

    private static String tooLong(Waiting waiting) {
        return "The extension took longer than " + waiting.timeoutMs / 1000 + " s.";
    }

    private void answeredLate(int id, JSONObject response) {
        abandoned.remove(id);
        // Its extension did not let go: only the process's end stops it.
        if (response.optBoolean("stillRunning")) kill("An extension did not stop; the extension host was restarted.");
    }

    @Override
    public void note(@NonNull String method, @NonNull JSONObject params) {
        if (out.size() < QUEUE / 2) out.offer(line("type", "request", "method", method, "params", params).toString());
    }

    @Override
    public void send(@NonNull JSONObject message) {
        // An answer or a cancel is never left out, and its thread never stuck behind a host that reads no more.
        if (!out.offer(message.toString()) && !closed.get()) kill("The extension host takes nothing more; it was restarted.");
    }

    /** The process is asked: its output's end is read a moment after it, or never while something it started holds the output open. */
    @Override
    public boolean alive() {
        if (!closed.get() && !process.isAlive()) kill("The extension host stopped.");
        return !closed.get();
    }

    @Override
    public void close() {
        if (closed.get()) return;
        // Something is already stuck in there: it would not read a goodbye.
        if (!abandoned.isEmpty()) {
            kill("The extension host was closed.");
            return;
        }
        send(line("type", "shutdown"));
        thread("assistant-extensions-close", () -> {
            try {
                process.waitFor(graceMs, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            kill("The extension host was closed.");
        });
    }
}
