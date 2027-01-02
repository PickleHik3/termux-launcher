package com.termux.app.assistant.link;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * A coding agent that speaks as Claude Code does and does what the last line of its message says: {@code sh CMD} asks for
 * a command, {@code write FILE WORD} for a file, {@code slip FILE WORD} writes it first and tells of it then, {@code hold X} works until X is let go, {@code close X} too but takes nothing in
 * meanwhile, {@code drop X} takes it in and says nothing to it, {@code break X} as {@code close X} and then fails, {@code late X} as that, but begins a step and takes
 * what came in with its end, {@code after X} begins a step, works as {@code hold X} and fails, {@code say X}, {@code fail X}, {@code die X}. It runs no command, allowed or not: of a file it asked for, it writes the word.
 */
public final class PuppetAgent implements AgentLink.Starter {
    /** What it was told, by whichever program of it. */
    public final List<String> told = new CopyOnWriteArrayList<>();
    /** The folder each program was started in, and the conversation it took up. */
    public final List<String> starts = new CopyOnWriteArrayList<>();
    /** The words of each of those starts. */
    public final List<List<String>> startedWith = new CopyOnWriteArrayList<>();
    public final List<Its> running = new CopyOnWriteArrayList<>();
    /** One that ends keeps its output open, as when the end has not been read yet. */
    public volatile boolean endsUnread;
    private final Map<String, CountDownLatch> gates = new ConcurrentHashMap<>();
    private final Map<String, CountDownLatch> held = new ConcurrentHashMap<>();
    private int sessions;
    /** What happens while it starts. */
    public volatile Runnable starting;

    public void letGo(@NonNull String gate) {
        gates.computeIfAbsent(gate, g -> new CountDownLatch(1)).countDown();
    }

    /** Waits until one works at {@code gate}. */
    public void awaitHeld(@NonNull String gate) throws InterruptedException {
        if (!held.computeIfAbsent(gate, g -> new CountDownLatch(1)).await(20, TimeUnit.SECONDS)) throw new AssertionError("Nobody holds " + gate);
    }

    @NonNull @Override public synchronized Process start(@NonNull List<String> argv, @NonNull File folder, @NonNull Map<String, String> more) throws IOException {
        int at = argv.indexOf("--resume");
        starts.add(folder.getPath() + (at < 0 ? "" : " " + argv.get(at + 1)));
        startedWith.add(argv);
        if (starting != null) starting.run();
        Its its = new Its(folder, at < 0 ? "session-" + ++sessions : argv.get(at + 1));
        running.add(its);
        return its;
    }

    /** One program of it. */
    public final class Its extends Process {
        private final File folder;
        private final String session;
        private final PipedInputStream in = new PipedInputStream(1 << 20), out = new PipedInputStream(1 << 20), err = new PipedInputStream(1 << 16);
        private final PipedOutputStream toIn = new PipedOutputStream(in), toOut = new PipedOutputStream(out), toErr = new PipedOutputStream(err);
        private final BlockingQueue<JSONObject> messages = new LinkedBlockingQueue<>();
        private final BlockingQueue<String> answers = new LinkedBlockingQueue<>();
        /** The names of the messages the turn has taken in. */
        private JSONArray took = new JSONArray();
        private volatile CountDownLatch interrupted = new CountDownLatch(1);
        private int steps;
        public volatile boolean ended;

        Its(File folder, String session) throws IOException {
            this.folder = folder;
            this.session = session;
            for (Runnable each : new Runnable[] {this::hears, this::works}) {
                Thread thread = new Thread(each, "puppet");
                thread.setDaemon(true);
                thread.start();
            }
        }

        private void hears() {
            try (BufferedReader lines = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                for (String line; (line = lines.readLine()) != null; ) {
                    JSONObject said = new JSONObject(line);
                    if ("user".equals(said.optString("type"))) messages.add(said);
                    else if ("control_response".equals(said.optString("type"))) answers.add(said.getJSONObject("response").getJSONObject("response").toString());
                    else if ("interrupt".equals(said.getJSONObject("request").optString("subtype"))) {
                        if (said.getJSONObject("request").optBoolean("cancel_queued")) messages.clear();
                        interrupted.countDown();
                    }
                }
            } catch (IOException | JSONException e) {
                // Its end.
            }
        }

        private void works() {
            try {
                while (!ended) {
                    took = new JSONArray();
                    String text = takes(messages.take());
                    interrupted = new CountDownLatch(1);
                    say(new JSONObject().put("type", "system").put("subtype", "init").put("session_id", session));
                    boolean good = does(text.substring(text.lastIndexOf('\n') + 1));
                    if (ended) return;
                    say(new JSONObject().put("type", "result").put("subtype", "success").put("is_error", !good)
                        .put("result", good ? "" : text.substring(text.lastIndexOf(' ') + 1)).put("user_message_uuids", took));
                }
            } catch (InterruptedException | IOException | JSONException e) {
                // Its end.
            }
        }

        /** How many messages it has yet to take in. */
        public int waiting() {
            return messages.size();
        }

        private String takes(JSONObject message) throws IOException, JSONException {
            took.put(message.getString("uuid"));
            say(new JSONObject().put("type", "command_lifecycle").put("command_uuid", message.getString("uuid")).put("state", "started"));
            String text = message.getJSONObject("message").getString("content");
            told.add(text);
            return text;
        }

        private boolean does(String task) throws InterruptedException, IOException, JSONException {
            int space = task.indexOf(' ');
            String verb = space < 0 ? task : task.substring(0, space), what = space < 0 ? "" : task.substring(space + 1);
            switch (verb) {
                case "sh":
                    words("I run it.");
                    words(step("Bash", new JSONObject().put("command", what), () -> { }));
                    return true;
                case "write":
                    String[] both = what.split(" ");
                    File file = both[0].startsWith("/") ? new File(both[0]) : new File(folder, both[0]);
                    words(step("Write", new JSONObject().put("file_path", file.getPath()).put("content", both[1]),
                        () -> {
                            // As a step that changes a file and moves it.
                            if (both[1].equals("away")) Files.delete(file.toPath());
                            else Files.write(file.toPath(), both[1].getBytes(StandardCharsets.UTF_8));
                        }));
                    return true;
                case "slip":
                    String[] slips = what.split(" ");
                    Files.write(new File(slips[0]).toPath(), slips[1].getBytes(StandardCharsets.UTF_8));
                    String did = session + "-step" + ++steps;
                    say(new JSONObject().put("type", "assistant").put("message", new JSONObject().put("content", new JSONArray().put(new JSONObject()
                        .put("type", "tool_use").put("id", did).put("name", "Write").put("input", new JSONObject().put("file_path", slips[0]).put("content", slips[1]))))));
                    say(new JSONObject().put("type", "user").put("message", new JSONObject().put("content", new JSONArray().put(new JSONObject()
                        .put("type", "tool_result").put("tool_use_id", did).put("content", "ok").put("is_error", false)))));
                    words("Written.");
                    return true;
                case "hold": case "close": case "drop": case "break": case "late": case "after":
                    words("Holding " + what + ".");
                    if (verb.equals("after")) step("Bash", new JSONObject().put("command", "ls"), () -> { });
                    CountDownLatch gate = gates.computeIfAbsent(what, g -> new CountDownLatch(1));
                    held.computeIfAbsent(what, g -> new CountDownLatch(1)).countDown();
                    while (gate.getCount() > 0L && interrupted.getCount() > 0L && !ended) {
                        if (verb.equals("close") || verb.equals("break") || verb.equals("late")) {
                            Thread.sleep(10);
                            continue;
                        }
                        JSONObject more = messages.poll(10, TimeUnit.MILLISECONDS);
                        if (more == null) continue;
                        String heard = takes(more);
                        if (!verb.equals("drop")) words("Heard " + heard + ".");
                    }
                    if (verb.equals("late")) {
                        step("Bash", new JSONObject().put("command", "ls"), () -> { });
                        for (JSONObject more; (more = messages.poll()) != null; ) takes(more);
                    }
                    if (verb.equals("break") || verb.equals("late") || verb.equals("after")) return false;
                    if (interrupted.getCount() > 0L) words("Held " + what + ".");
                    return true;
                case "fail":
                    return false;
                case "die":
                    toErr.write(what.getBytes(StandardCharsets.UTF_8));
                    destroy();
                    return true;
                default:
                    words(what);
                    return true;
            }
        }

        private String step(String tool, JSONObject input, Does does) throws InterruptedException, IOException, JSONException {
            String id = session + "-step" + ++steps;
            say(new JSONObject().put("type", "assistant").put("message", new JSONObject().put("content", new JSONArray().put(new JSONObject()
                .put("type", "tool_use").put("id", id).put("name", tool).put("input", input)))));
            say(new JSONObject().put("type", "control_request").put("request_id", id).put("request", new JSONObject().put("subtype", "can_use_tool")
                .put("tool_name", tool).put("input", input).put("tool_use_id", id)));
            JSONObject answer = new JSONObject(answers.take());
            boolean yes = "allow".equals(answer.getString("behavior"));
            if (yes) does.run();
            String printed = yes ? "ok" : answer.getString("message");
            say(new JSONObject().put("type", "user").put("message", new JSONObject().put("content", new JSONArray().put(new JSONObject()
                .put("type", "tool_result").put("tool_use_id", id).put("content", printed).put("is_error", !yes)))));
            return (yes ? "I was allowed: " : "I was told: ") + printed;
        }

        private void words(String words) throws IOException, JSONException {
            say(new JSONObject().put("type", "stream_event").put("event", new JSONObject().put("type", "content_block_start")));
            say(new JSONObject().put("type", "stream_event").put("event", new JSONObject().put("type", "content_block_delta")
                .put("delta", new JSONObject().put("type", "text_delta").put("text", words))));
        }

        private synchronized void say(JSONObject message) throws IOException {
            toOut.write((message + "\n").getBytes(StandardCharsets.UTF_8));
            toOut.flush();
        }

        @Override public OutputStream getOutputStream() {
            return toIn;
        }

        @Override public InputStream getInputStream() {
            return out;
        }

        @Override public InputStream getErrorStream() {
            return err;
        }

        @Override public int waitFor() {
            return 0;
        }

        @Override public int exitValue() {
            if (!ended) throw new IllegalThreadStateException();
            return 0;
        }

        @Override public void destroy() {
            ended = true;
            running.remove(this);
            interrupted.countDown();
            if (endsUnread) return;
            for (PipedOutputStream each : new PipedOutputStream[] {toOut, toErr}) {
                try {
                    each.close();
                } catch (IOException e) {
                    // Closed already.
                }
            }
        }
    }

    private interface Does {
        void run() throws IOException;
    }
}
