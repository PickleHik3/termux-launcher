package com.termux.app.assistant;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.link.CodingAgent;
import com.termux.shared.termux.TermuxConstants;
import com.termux.terminal.TerminalPty;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** {@link AgentAccounts} on this phone: programs run as the Assistant's do, and a page opens in the user's browser. */
final class AgentAccountsPhone implements AgentAccounts.Phone {
    private static final String LOG_TAG = "AgentAccounts";
    /** What programs open a page with. Ours stand before those on the PATH, and only write the page down. */
    private static final String[] OPENERS = {"xdg-open", "termux-open-url", "termux-open"};
    private static final String OPENED = "TL_OPENED";
    private static final int ANSWERS_WITHIN_S = 30, SAID_BYTES = 16 * 1024;
    /** So wide that no link is broken over two lines. */
    private static final int ROWS = 40, COLUMNS = 4000;

    private final Context app;
    private final AssistantBash bash;
    private final File home = new File(TermuxConstants.TERMUX_HOME_DIR_PATH), own;

    AgentAccountsPhone(@NonNull Context context) {
        app = context.getApplicationContext();
        bash = new AssistantBash(app);
        own = new File(app.getFilesDir(), "assistant/agents/sign-in");
    }

    @Nullable
    @Override
    public File find(@NonNull CodingAgent agent) {
        return AssistantBash.program(agent.program);
    }

    @NonNull
    @Override
    public AgentAccounts.Said ask(@NonNull List<String> argv) throws IOException, InterruptedException {
        Process process = bash.converse(argv, home, java.util.Collections.emptyMap(), 0L);
        try {
            process.getOutputStream().close();
            // It says a line or two, which fit in the pipe.
            if (!process.waitFor(ANSWERS_WITHIN_S, TimeUnit.SECONDS)) throw new IOException("no answer");
            return new AgentAccounts.Said(process.exitValue(), said(process.getInputStream()) + said(process.getErrorStream()));
        } finally {
            if (process.isAlive()) bash.end(process);
        }
    }

    @NonNull
    private static String said(@NonNull InputStream from) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] some = new byte[4096];
        try (InputStream in = from) {
            for (int n; out.size() < SAID_BYTES && in.available() > 0 && (n = in.read(some)) >= 0; ) out.write(some, 0, n);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    @NonNull
    @Override
    public File fresh() throws IOException {
        if (!own.isDirectory() && !own.mkdirs()) throw new IOException("Cannot make " + own);
        return File.createTempFile("opened", null, own);
    }

    @NonNull
    @Override
    public AgentAccounts.Terminal start(@NonNull List<String> argv, @NonNull File opened) throws IOException {
        Map<String, String> environment = bash.environment(home);
        environment.put("TERM", "xterm-256color");
        environment.put("PATH", openers().getPath() + ":" + environment.get("PATH"));
        environment.put("BROWSER", new File(openers(), OPENERS[0]).getPath());
        environment.put(OPENED, opened.getPath());
        List<String> variables = new ArrayList<>();
        for (Map.Entry<String, String> each : environment.entrySet()) variables.add(each.getKey() + "=" + each.getValue());
        List<String> words = AssistantBash.loaded(argv);
        int[] pid = new int[1];
        int master;
        try {
            master = TerminalPty.createSubprocess(words.get(0), home.getPath(), words.toArray(new String[0]), variables.toArray(new String[0]), pid, ROWS, COLUMNS);
        } catch (RuntimeException e) {
            throw new IOException(e.getMessage(), e);
        }
        return new Terminal(ParcelFileDescriptor.adoptFd(master), pid[0]);
    }

    /** The folder of {@link #OPENERS}. */
    @NonNull
    private File openers() throws IOException {
        File bin = new File(own, "bin");
        if (!bin.isDirectory() && !bin.mkdirs()) throw new IOException("Cannot make " + bin);
        byte[] script = ("#!" + TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/sh\nprintf '%s\\n' \"$1\" >> \"$" + OPENED + "\"\n").getBytes(StandardCharsets.UTF_8);
        for (String name : OPENERS) {
            File file = new File(bin, name);
            if (file.canExecute() && file.length() == script.length) continue;
            Files.write(file.toPath(), script);
            if (!file.setExecutable(true, true)) throw new IOException("Cannot make " + file);
        }
        return bin;
    }

    @Override
    public void browse(@NonNull String link) {
        try {
            app.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            // Without the link: it belongs to the sign-in.
            Log.w(LOG_TAG, "No page opened: " + e.getClass().getSimpleName());
        }
    }

    @Override
    public void signedIn(@NonNull CodingAgent agent) {
        AssistantEngine.getInstance(app).signedIn(agent);
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            AgentModelLists models = AgentModelLists.getInstance(app);
            models.forget(agent);
            models.look(agent);
        });
    }

    private static final class Terminal implements AgentAccounts.Terminal {
        private final ParcelFileDescriptor.AutoCloseInputStream out;
        private final OutputStream in;
        private final int pid;
        private boolean ended;

        Terminal(@NonNull ParcelFileDescriptor master, int pid) {
            this.pid = pid;
            in = new java.io.FileOutputStream(master.getFileDescriptor());
            out = new ParcelFileDescriptor.AutoCloseInputStream(master);
        }

        @NonNull @Override public InputStream out() { return out; }

        @NonNull @Override public OutputStream in() { return in; }

        @Override
        public int await() {
            int exit = TerminalPty.waitFor(pid);
            synchronized (this) {
                // The number may be another program's from here on.
                ended = true;
            }
            return exit;
        }

        @Override
        public void end() {
            kill(OsConstants.SIGTERM);
            try {
                Thread.sleep(1_000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            kill(OsConstants.SIGKILL);
        }

        private synchronized void kill(int signal) {
            if (ended) return;
            try {
                // It leads a session of its own: with it go the programs it started.
                Os.kill(-pid, signal);
            } catch (ErrnoException e) {
                // Gone already.
            }
        }
    }
}
