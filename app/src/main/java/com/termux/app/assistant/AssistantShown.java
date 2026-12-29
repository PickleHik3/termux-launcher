package com.termux.app.assistant;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.tools.BashTool;
import com.termux.app.assistant.agent.tools.PrintedText;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * One program's command and output on their way to the chat's terminal. The program never waits for
 * the screen: what it prints is held here, the newest of it when it prints faster than anyone reads,
 * and a thread of its own carries it over a few times a second.
 */
final class AssistantShown implements BashTool.Shown {

    /** The terminal, as this needs it. Every call may block. */
    interface Paper {
        /** Waits until it can take a command; false when it cannot. */
        boolean open();

        /** The command's own line, in the place of the shell's waiting prompt; false as {@link #print}. */
        boolean begin(@NonNull String command);

        /** False once it is no longer the chat's to print on. */
        boolean print(@NonNull String text);

        /** The program ended with {@code exit}, null when it was cut short: that is said, and the shell's next prompt comes. */
        void close(@Nullable Integer exit, long ms);
    }

    /** What is held of the output; what a screen's history would drop soon anyway. */
    static final int HELD_CHARS = 64 * 1024;
    private static final int TURN_CHARS = 16 * 1024;
    private static final long TURN_MS = 40L;

    private final PrintedText text = PrintedText.forTerminal();
    private final StringBuilder held = new StringBuilder();
    private final CountDownLatch done = new CountDownLatch(1);
    private final Runnable changed;
    private final String command;
    private final long startedMs = now();
    private long tookMs;
    @Nullable private Integer exit;
    private boolean over;
    private volatile boolean begun, refused, dropped;

    /** {@code changed}: {@link #isInTerminal()} is no longer what it was. */
    AssistantShown(@NonNull String command, @NonNull Runnable changed) {
        this.changed = changed;
        // Nothing in it acts on the terminal: a line's end is all that is left of what is no text.
        this.command = PrintedText.forTerminal().take(command.trim());
    }

    /** Whether its terminal shows it; until then, and when it never does, what it prints is seen elsewhere. */
    boolean isInTerminal() {
        return begun && !refused;
    }

    /** Whether its terminal shows it, or may once its shell is ready. */
    boolean isForTerminal() {
        return !refused;
    }

    boolean isDone() {
        return done.getCount() == 0L;
    }

    boolean awaitDone(long ms) throws InterruptedException {
        return done.await(ms, TimeUnit.MILLISECONDS);
    }

    /** The chat is gone. */
    void drop() {
        dropped = true;
        synchronized (this) {
            over = true;
            held.setLength(0);
            notifyAll();
        }
    }

    boolean isDropped() {
        return dropped;
    }

    @Override
    public synchronized void print(@NonNull String piece) {
        if (over || refused) return;
        hold(text.take(piece));
    }

    @Override
    public synchronized void end(@Nullable Integer exit) {
        if (over) return;
        this.exit = exit;
        tookMs = now() - startedMs;
        over = true;
        notifyAll();
    }

    private void hold(String more) {
        held.append(more);
        int past = held.length() - HELD_CHARS;
        if (past > 0) {
            // From a line's start: no colour is cut in two.
            int line = held.indexOf("\n", past);
            held.delete(0, line < 0 ? past : line + 1);
        }
        notifyAll();
    }

    /** Carries it over until the program has ended, once {@code before} is done with the terminal. */
    void carry(@NonNull Paper paper, @Nullable AssistantShown before) {
        try {
            if (before != null) before.done.await();
            if (dropped || !paper.open()) {
                refuse();
                return;
            }
            if (!paper.begin(command)) {
                refuse();
                return;
            }
            begun = true;
            changed.run();
            for (String next; (next = next()) != null; Thread.sleep(TURN_MS)) {
                if (!paper.print(next)) {
                    refuse();
                    return;
                }
            }
            if (!dropped) paper.close(exit, tookMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            // It is remembered for as long as the chat, what it held is not.
            synchronized (this) {
                held.setLength(0);
                held.trimToSize();
            }
            done.countDown();
        }
    }

    private static long now() {
        return System.nanoTime() / 1_000_000L;
    }

    private void refuse() {
        refused = true;
        synchronized (this) {
            held.setLength(0);
        }
        changed.run();
    }

    /** What is held now, or some of it; waits for more, and null once there is none to come. */
    @Nullable
    private synchronized String next() throws InterruptedException {
        while (held.length() == 0 && !over) wait();
        if (held.length() == 0) return null;
        int take = Math.min(TURN_CHARS, held.length());
        // The other half of a character is in the next turn, or on its way.
        if (take > 1 && Character.isHighSurrogate(held.charAt(take - 1))) take--;
        String next = held.substring(0, take);
        held.delete(0, take);
        return next;
    }
}
