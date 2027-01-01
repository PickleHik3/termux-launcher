package com.termux.app.assistant.link;

import androidx.annotation.NonNull;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

/**
 * An agent's program played from a tape of {@code scripts/agent-links/record.py}: it says what the real one said, each time it
 * has been told as much as that one had. Lines of a tape: {@code >} told, {@code <} said.
 */
public final class TapedAgent extends Process implements AgentLink.Starter {
    /** What the launcher told it, a line each. */
    public final List<String> told = new CopyOnWriteArrayList<>();
    /** How it was started. */
    public volatile List<String> argv = new ArrayList<>();
    public volatile Map<String, String> more;
    private final List<String> tape = new ArrayList<>();
    private final PipedInputStream says = new PipedInputStream(1 << 20);
    private final PipedOutputStream says0;
    private final OutputStream hears;
    private volatile boolean ended;

    /** The version of OpenCode's on tape. */
    public String version = "opencode v2.7.0";

    public TapedAgent(@NonNull String name) throws IOException {
        try (InputStream in = TapedAgent.class.getResourceAsStream("/agent-links/" + name + ".txt")) {
            if (in == null) throw new IOException("No tape " + name);
            BufferedReader lines = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line; (line = lines.readLine()) != null; ) tape.add(line);
        }
        says0 = new PipedOutputStream(says);
        hears = new OutputStream() {
            private final java.io.ByteArrayOutputStream line = new java.io.ByteArrayOutputStream();

            @Override public synchronized void write(int b) throws IOException {
                if (ended) throw new IOException("Broken pipe");
                if (b != '\n') {
                    line.write(b);
                    return;
                }
                told.add(new String(line.toByteArray(), StandardCharsets.UTF_8));
                line.reset();
                play();
            }
        };
    }

    /** The tape as it was made, while nothing of it was said. */
    @NonNull
    List<String> lines() {
        return new ArrayList<>(tape);
    }

    /** What the launcher told the real one, in order. */
    @NonNull
    public List<String> shouldBeTold() {
        List<String> out = new ArrayList<>();
        for (String line : tape) if (line.startsWith("> ")) out.add(line.substring(2));
        return out;
    }

    /** Says all that comes before the next thing it has yet to be told. */
    private synchronized void play() throws IOException {
        int heard = 0;
        for (int i = 0; i < tape.size(); i++) {
            String line = tape.get(i);
            if (line.startsWith("> ") && ++heard > told.size()) return;
            if (!line.startsWith("< ")) continue;
            tape.set(i, "= " + line.substring(2));
            says0.write((line.substring(2) + "\n").getBytes(StandardCharsets.UTF_8));
            says0.flush();
        }
    }

    /** Has the real one say {@code other} for {@code words}. */
    @NonNull
    TapedAgent with(@NonNull String words, @NonNull String other) {
        tape.replaceAll(line -> line.replace(words, other));
        return this;
    }

    /** Leaves out what the real one said, and was told, with {@code words} in it. */
    @NonNull
    TapedAgent without(@NonNull String... words) {
        tape.removeIf(line -> java.util.Arrays.stream(words).anyMatch(line::contains));
        return this;
    }

    @NonNull @Override public Process start(@NonNull List<String> argv, @NonNull File folder, @NonNull Map<String, String> more) throws IOException {
        if (argv.get(argv.size() - 1).equals("--version")) return new ProcessBuilder("echo", version).start();
        this.argv = argv;
        this.more = more;
        return this;
    }

    @Override public OutputStream getOutputStream() {
        return hears;
    }

    @Override public InputStream getInputStream() {
        return says;
    }

    @Override public InputStream getErrorStream() {
        return new ByteArrayInputStream(new byte[0]);
    }

    @Override public int waitFor() {
        return 0;
    }

    @Override public boolean waitFor(long timeout, TimeUnit unit) {
        return true;
    }

    @Override public int exitValue() {
        if (!ended) throw new IllegalThreadStateException();
        return 0;
    }

    @Override public void destroy() {
        ended = true;
        try {
            says0.close();
        } catch (IOException e) {
            // Closed already.
        }
    }

    public boolean ended() {
        return ended;
    }
}
