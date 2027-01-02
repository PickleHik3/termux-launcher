package com.termux.app.assistant;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.assistant.link.CodingAgent;
import com.termux.app.assistant.link.SignInScreen;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;

/**
 * Whether the user is signed in with the coding agents, and the way to do it from the Assistant page (ADR 0094). One way for all:
 * the agent's own command runs in a terminal nobody sees, its page opens in the user's browser, and the browser tells the
 * command. A code the page shows instead is handed to the command once. What the agent keeps of it is not read here.
 */
final class AgentAccounts {
    /** A page that is not signed in on by then is not waited for. */
    static final long WAITS_MS = 10 * 60_000L;
    private static final long LOOKS_EVERY_MS = 150L;
    /** An agent that opens the page itself does it by then; else the page it printed is opened. */
    private static final long OPENS_WITHIN_MS = 2_500L;
    private static final int KEPT_CHARS = 64 * 1024;

    /** How far a sign-in is. */
    enum Step { STARTS, IN_BROWSER, FAILED }

    /** The sign-in that runs, or that failed. */
    static final class SignIn {
        @NonNull final CodingAgent agent;
        @NonNull final Step step;
        /** The page may show a code, which the agent takes. */
        final boolean takesCode;
        /** What the agent said last when it failed; "" for nothing. */
        @NonNull final String why;

        SignIn(@NonNull CodingAgent agent, @NonNull Step step, boolean takesCode, @NonNull String why) {
            this.agent = agent;
            this.step = step;
            this.takesCode = takesCode;
            this.why = why;
        }
    }

    /** A program on a terminal of its own. */
    interface Terminal {
        @NonNull InputStream out();

        @NonNull OutputStream in();

        /** Waits for its end, and returns what it ended with. */
        int await() throws InterruptedException;

        /** Ends it, and all it started. */
        void end();
    }

    /** What an agent answered to a question on the command line. */
    static final class Said {
        final int exit;
        @NonNull final String words;

        Said(int exit, @NonNull String words) {
            this.exit = exit;
            this.words = words;
        }
    }

    /** The phone, as far as a sign-in needs it. */
    interface Phone {
        @Nullable File find(@NonNull CodingAgent agent);

        @NonNull @WorkerThread Said ask(@NonNull List<String> argv) throws IOException, InterruptedException;

        /** {@code opened}: where a page the program opens is written, and none is opened. */
        @NonNull @WorkerThread Terminal start(@NonNull List<String> argv, @NonNull File opened) throws IOException;

        /** A new file for {@code opened}. */
        @NonNull @WorkerThread File fresh() throws IOException;

        @MainThread void browse(@NonNull String link);

        /** The user has just signed in with {@code agent}. */
        @WorkerThread void signedIn(@NonNull CodingAgent agent);
    }

    interface Observer {
        void onAccounts();
    }

    @Nullable private static AgentAccounts shared;

    /** The one of the app: a sign-in goes on while the page is away and the browser is in front. Main thread. */
    @NonNull
    static AgentAccounts getInstance(@NonNull android.content.Context context) {
        if (shared == null) shared = new AgentAccounts(new AgentAccountsPhone(context), new android.os.Handler(android.os.Looper.getMainLooper())::post);
        return shared;
    }

    @androidx.annotation.VisibleForTesting
    static void setForTest(@Nullable AgentAccounts accounts) {
        shared = accounts;
    }

    private final Phone phone;
    private final Executor main;
    private final Map<CodingAgent, Boolean> known = new EnumMap<>(CodingAgent.class);
    private final Set<CodingAgent> asking = EnumSet.noneOf(CodingAgent.class);
    @Nullable private Observer observer;
    @Nullable private SignIn now;
    @Nullable private Run run;

    AgentAccounts(@NonNull Phone phone, @NonNull Executor main) {
        this.phone = phone;
        this.main = main;
    }

    void setObserver(@Nullable Observer observer) {
        this.observer = observer;
    }

    /** Whether the user is signed in; null for not known, which it stays with some. */
    @Nullable
    Boolean signedIn(@NonNull CodingAgent agent) {
        return known.get(agent);
    }

    @NonNull
    Set<CodingAgent> signedOut() {
        Set<CodingAgent> out = EnumSet.noneOf(CodingAgent.class);
        for (Map.Entry<CodingAgent, Boolean> each : known.entrySet()) if (!each.getValue()) out.add(each.getKey());
        return out;
    }

    /** The sign-in with {@code agent}; null for none. */
    @Nullable
    SignIn signIn(@Nullable CodingAgent agent) {
        return now != null && now.agent == agent ? now : null;
    }

    /** Has {@code agent} say again whether the user is signed in. */
    void look(@NonNull CodingAgent agent) {
        if (agent.asksSignedIn() == null || run != null && run.agent == agent || !asking.add(agent)) return;
        thread(() -> {
            Boolean says = says(agent);
            main.execute(() -> {
                asking.remove(agent);
                if (says == null || says.equals(known.put(agent, says))) return;
                tell();
            });
        });
    }

    @Nullable
    @WorkerThread
    private Boolean says(@NonNull CodingAgent agent) {
        List<String> words = agent.asksSignedIn();
        File program = phone.find(agent);
        if (words == null || program == null) return null;
        try {
            Said said = phone.ask(at(program, words));
            return agent.signedIn(said.exit, said.words);
        } catch (IOException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    /**
     * Begins a sign-in. One that ran is ended: two would wait for the browser at one address.
     *
     * @param seen whether the user still looks at where it began; its page does not open over anything else, and can be
     *             opened from there ({@link #browseAgain})
     */
    void begin(@NonNull CodingAgent agent, @NonNull java.util.function.BooleanSupplier seen) {
        cancel();
        Run its = new Run(agent, seen);
        run = its;
        now = new SignIn(agent, Step.STARTS, false, "");
        thread(its);
        tell();
    }

    /** Gives the code the page showed to the agent that asked for it. */
    void giveCode(@NonNull String code) {
        Run its = run;
        if (its != null) thread(() -> its.type(code));
    }

    void browseAgain() {
        if (run != null && run.opened != null) phone.browse(run.opened);
    }

    /** Ends the sign-in, or puts away that it failed. */
    void cancel() {
        Run its = run;
        run = null;
        boolean was = now != null;
        now = null;
        if (its != null) its.stop();
        if (was) tell();
    }

    private void tell() {
        if (observer != null) observer.onAccounts();
    }

    private static void thread(@NonNull Runnable work) {
        Thread thread = new Thread(work, "agent-account");
        thread.setDaemon(true);
        thread.start();
    }

    @NonNull
    private static List<String> at(@NonNull File program, @NonNull List<String> words) {
        List<String> argv = new ArrayList<>(words);
        argv.set(0, program.getPath());
        return argv;
    }

    private final class Run implements Runnable {
        final CodingAgent agent;
        /** The page that was opened; main thread. */
        @Nullable String opened;
        private final StringBuilder printed = new StringBuilder();
        @Nullable private Terminal terminal;
        private boolean stopped;

        private final java.util.function.BooleanSupplier seen;

        Run(@NonNull CodingAgent agent, @NonNull java.util.function.BooleanSupplier seen) {
            this.agent = agent;
            this.seen = seen;
        }

        @Override
        public void run() {
            File tells = null;
            try {
                File program = phone.find(agent);
                if (program == null) throw new IOException(agent.title + " is not installed.");
                tells = phone.fresh();
                String version = agent == CodingAgent.OPENCODE ? phone.ask(at(program, java.util.Arrays.asList(agent.program, "--version"))).words : "";
                Terminal its = phone.start(at(program, agent.signIn(version)), tells);
                synchronized (this) {
                    terminal = its;
                    if (stopped) its.end();
                }
                int exit = follow(its, tells);
                Boolean in = exit == 0 ? says(agent) : null;
                boolean done = exit == 0 && !Boolean.FALSE.equals(in);
                // Before it is told: the user may try again at once.
                if (done) phone.signedIn(agent);
                over(done, in, screen().last);
            } catch (IOException e) {
                over(false, null, String.valueOf(e.getMessage()));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                //noinspection ResultOfMethodCallIgnored
                if (tells != null) tells.delete();
            }
        }

        /** Opens its page, sees whether it asks for a code, and returns what it ended with. */
        private int follow(@NonNull Terminal its, @NonNull File tells) throws InterruptedException {
            Thread reads = new Thread(() -> read(its), "agent-account-out");
            reads.setDaemon(true);
            reads.start();
            int[] exit = {-1};
            Thread ends = new Thread(() -> {
                try {
                    exit[0] = its.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }, "agent-account-end");
            ends.setDaemon(true);
            ends.start();
            long began = System.nanoTime(), printedAt = 0L;
            boolean browsed = false, takes = false, late = false;
            while (ends.isAlive()) {
                ends.join(LOOKS_EVERY_MS);
                long nowNs = System.nanoTime();
                if (nowNs - began > WAITS_MS * 1_000_000L) {
                    late = true;
                    its.end();
                }
                SignInScreen screen = screen();
                if (screen.link != null && printedAt == 0L) printedAt = nowNs;
                String page = browsed ? null : openedIn(tells);
                if (!browsed && page == null && printedAt != 0L && nowNs - printedAt > OPENS_WITHIN_MS * 1_000_000L) page = screen.link;
                if (page == null && (!browsed || takes == screen.takesCode)) continue;
                browsed = true;
                takes = screen.takesCode;
                inBrowser(page, takes);
            }
            reads.join(500L);
            // Ended from outside, some say that all went well.
            return late ? -1 : exit[0];
        }

        @Nullable
        private String openedIn(@NonNull File tells) {
            if (tells.length() == 0L) return null;
            try {
                String[] lines = new String(java.nio.file.Files.readAllBytes(tells.toPath()), StandardCharsets.UTF_8).split("\n");
                for (String each : lines) if (SignInScreen.isSignIn(each)) return each.trim();
            } catch (IOException e) {
                // The page it printed is opened.
            }
            return null;
        }

        private void read(@NonNull Terminal its) {
            byte[] some = new byte[4096];
            try {
                InputStream out = its.out();
                for (int n; (n = out.read(some)) >= 0; ) synchronized (printed) {
                    // Every link and question is plain letters: a letter cut in two at the edge spoils none.
                    printed.append(new String(some, 0, n, StandardCharsets.UTF_8));
                    if (printed.length() > KEPT_CHARS) printed.delete(0, printed.length() - KEPT_CHARS);
                }
            } catch (IOException e) {
                // A terminal whose program ended reads as broken.
            }
        }

        @NonNull
        private SignInScreen screen() {
            synchronized (printed) {
                return new SignInScreen(printed.toString());
            }
        }

        private void inBrowser(@Nullable String page, boolean takesCode) {
            main.execute(() -> {
                if (run != this) return;
                now = new SignIn(agent, Step.IN_BROWSER, takesCode, "");
                if (page != null) {
                    opened = page;
                    if (seen.getAsBoolean()) phone.browse(page);
                }
                tell();
            });
        }

        private void over(boolean done, @Nullable Boolean in, @NonNull String why) {
            main.execute(() -> {
                if (run != this) return;
                run = null;
                now = done ? null : new SignIn(agent, Step.FAILED, false, why);
                if (in != null && agent.asksSignedIn() != null) known.put(agent, in);
                tell();
            });
        }

        @WorkerThread
        void type(@NonNull String code) {
            Terminal its;
            synchronized (this) {
                its = terminal;
            }
            if (its == null) return;
            try {
                its.in().write((code + "\r").getBytes(StandardCharsets.UTF_8));
                its.in().flush();
            } catch (IOException e) {
                // It has ended, which is told.
            }
        }

        void stop() {
            Terminal its;
            synchronized (this) {
                stopped = true;
                its = terminal;
            }
            if (its != null) thread(its::end);
        }
    }
}
