package com.termux.app.assistant.link;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** What a program says that is started to be asked one thing. */
public final class ProgramAnswer {
    private static final int MOST_CHARS = 16 * 1024 * 1024;
    /** How often it is looked at while it says nothing, and how long the last words of an ended one may take. */
    private static final long LOOK_MS = 50L, LAST_WORDS_MS = 500L;

    private ProgramAnswer() {
    }

    /**
     * The lines {@code process} says to {@code asks}: up to the first that is {@code last}, or all of them where it ends by
     * itself. None, an exception, where it fails or takes longer than {@code withinMs}. {@code kill} ends the program and all it
     * started, which is done in every case: what an ended one left running may hold its output open for as long as it likes, so
     * that end is not waited for.
     */
    @NonNull
    @WorkerThread
    public static List<String> of(@NonNull Process process, @NonNull List<String> asks, @NonNull Predicate<String> last, long withinMs,
                                  @NonNull Consumer<Process> kill) throws IOException {
        long until = System.nanoTime() + withinMs * 1_000_000L;
        // Empty: its output's end.
        BlockingQueue<Optional<String>> lines = new LinkedBlockingQueue<>();
        AtomicBoolean heard = new AtomicBoolean();
        thread("program-out", () -> read(process.getInputStream(), lines, heard));
        thread("program-err", () -> drain(process.getErrorStream()));
        // It stays open until the answer is there: some end with it at once.
        try (OutputStream in = process.getOutputStream()) {
            for (String line : asks) in.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            in.flush();
            List<String> said = new ArrayList<>();
            long ended = 0L;
            for (int chars = 0; ; ) {
                long now = System.nanoTime();
                if (now > until || chars > MOST_CHARS) throw new IOException("It did not say all of them");
                if (ended == 0L && !process.isAlive()) ended = now;
                // From then on what is said comes from what it left running.
                boolean over = ended != 0L && now - ended > LAST_WORDS_MS * 1_000_000L;
                Optional<String> line = lines.poll(over ? 0L : LOOK_MS, TimeUnit.MILLISECONDS);
                if (line == null) {
                    if (over) break;
                    continue;
                }
                if (!line.isPresent()) break;
                chars += line.get().length();
                said.add(line.get());
                if (last.test(line.get())) return said;
            }
            // All it said is the answer, where it came to its end.
            if (!process.waitFor(until - System.nanoTime(), TimeUnit.NANOSECONDS) || process.exitValue() != 0) throw new IOException("It failed");
            return said;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        } finally {
            heard.set(true);
            // Not before: it closes the output, with what was not read yet.
            kill.accept(process);
        }
    }

    /** What comes once the answer was {@code heard} is read all the same, and left: what writes it would wait else. */
    private static void read(@NonNull InputStream from, @NonNull BlockingQueue<Optional<String>> lines, @NonNull AtomicBoolean heard) {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(from, StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) if (!heard.get()) lines.add(Optional.of(line));
        } catch (IOException e) {
            // Its end, as any other.
        }
        lines.add(Optional.empty());
    }

    private static void drain(@NonNull InputStream from) {
        byte[] some = new byte[4096];
        try (InputStream in = from) {
            //noinspection StatementWithEmptyBody
            while (in.read(some) >= 0) { }
        } catch (IOException e) {
            // Its end.
        }
    }

    private static void thread(@NonNull String name, @NonNull Runnable run) {
        Thread thread = new Thread(run, name);
        thread.setDaemon(true);
        thread.start();
    }
}
