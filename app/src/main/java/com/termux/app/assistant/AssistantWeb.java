package com.termux.app.assistant;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import com.termux.R;
import com.termux.app.assistant.act.Acts;
import com.termux.app.assistant.act.Effect;
import com.termux.app.assistant.web.WebBrowser;
import com.termux.app.assistant.web.WebSettings;
import com.termux.app.assistant.web.WebTool;
import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;
import com.termux.app.terminal.WorkspaceRestore;
import com.termux.launcherctl.TerminalsByName;
import com.termux.shared.termux.TermuxConstants;

import org.json.JSONException;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.LongPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The installed terminal-browser, as the Assistant uses it (ADR 0093): run as its other commands are, with a profile of the Assistant's own. */
public final class AssistantWeb implements WebBrowser.Program {
    static final String PROGRAM = "terminal-browser";
    /** The first that has pages without a window. */
    private static final int[] SINCE = {0, 19, 0};
    private static final Pattern VERSION = Pattern.compile("(\\d+)\\.(\\d+)(?:\\.(\\d+))?");
    /** One command with a page that loads in it; the page's own steps have shorter times. */
    private static final long MOST_MS = 60_000L;
    /**
     * Stands before the program: the browser gives most of its own threads a higher priority than it was started with,
     * which Android lets any program do, and would then run beside what the user does.
     */
    private static final List<String> STAYS_LOW = java.util.Arrays.asList(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/bash", "-c", "ulimit -e 0; exec \"$@\"", "web");
    /** What it closes a page after by itself, should the launcher be gone by then. */
    private static final String IDLE_MS = "600000";
    private static final int OUT_MOST = 4_000_000;
    /** An older one that is there is brought up to date. */
    private static final String INSTALL = "tlstore install " + PROGRAM + " && tlstore upgrade " + PROGRAM;

    @Nullable private static AssistantWeb sInstance;

    private final Context app;
    private final File home;
    private final WebSettings settings;
    private final WebBrowser browser = new WebBrowser(this);
    @NonNull private volatile LongPredicate atWork = chatId -> false;

    private AssistantWeb(@NonNull Context app) {
        this.app = app;
        home = new File(TermuxConstants.TERMUX_HOME_DIR_PATH);
        settings = new WebSettings(app);
    }

    @NonNull
    public static synchronized AssistantWeb getInstance(@NonNull Context context) {
        if (sInstance == null) sInstance = new AssistantWeb(context.getApplicationContext());
        return sInstance;
    }

    /** The tool, with all rules in it. {@code sees}: whether the model takes images. */
    @NonNull
    WebTool tool(@NonNull BooleanSupplier sees) {
        return new WebTool(browser, Acts.of(app), new Said(app), settings::isOn, sees);
    }

    /** Tells which chats still write their answer: their pages stay open. */
    void setAtWork(@NonNull LongPredicate atWork) {
        this.atWork = atWork;
    }

    @Override
    public boolean isAtWork(long chatId) {
        return atWork.test(chatId);
    }

    /** The Assistant's own profile: its sign-ins, and what pages keep. */
    @NonNull
    static File folder(@NonNull File home) {
        return new File(home, ".assistant/web");
    }

    /** Whether it is there and new enough. */
    public static boolean isReady() {
        return AssistantBash.program(PROGRAM) != null && isNew(version(new File(TermuxConstants.TERMUX_HOME_DIR_PATH)));
    }

    /** Whether it is there at all, if too old. */
    public static boolean isInstalled() {
        return AssistantBash.program(PROGRAM) != null;
    }

    /** Whether the store that has it is there; it has it built for this edition only. */
    public static boolean canInstall(@NonNull Context context) {
        return "com.termux".equals(context.getPackageName()) && AssistantBash.program("tlstore") != null;
    }

    @NonNull
    public static InstallJob install() {
        return InstallJob.of(InstallJob.Kind.BROWSER, INSTALL).checkedBy(AssistantWeb::isReady);
    }

    @NonNull
    private static String version(File home) {
        try {
            return new String(Files.readAllBytes(new File(home, ".local/lib/" + PROGRAM + "/VERSION").toPath()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            // One the user built or put elsewhere is theirs to keep new.
            return "";
        }
    }

    @VisibleForTesting
    static boolean isNew(@NonNull String version) {
        Matcher its = VERSION.matcher(version);
        if (!its.find()) return version.trim().isEmpty();
        for (int i = 0; i < SINCE.length; i++) {
            int part = its.group(i + 1) == null ? 0 : Integer.parseInt(its.group(i + 1));
            if (part != SINCE[i]) return part > SINCE[i];
        }
        return true;
    }

    @Nullable
    @Override
    public String missing() {
        if (isReady()) return null;
        if (InstallRun.get(app).holdsKind(InstallJob.Kind.BROWSER)) return "The browser is still being installed. Tell the user to ask again once it is.";
        return "The browser " + (isInstalled() ? "installed here is too old" : "is not installed") + ". The user can " + (isInstalled() ? "update" : "install")
            + " it in Settings, AI, Experimental, Web browser.";
    }

    /** What {@code mine} leaves as the user has it: their own profile. */
    @VisibleForTesting
    @NonNull
    static Map<String, String> environment(@NonNull File home, boolean mine) {
        Map<String, String> out = new LinkedHashMap<>();
        // By this it shows pages as a phone has them.
        out.put("TERM_PROGRAM", "termux-launcher");
        out.put("TERMINAL_BROWSER_HEADLESS_IDLE_MS", IDLE_MS);
        if (mine) return out;
        String own = folder(home).getPath();
        out.put("TERMINAL_BROWSER_APPDATA", own);
        for (String each : new String[] {"DATA", "STATE", "CACHE", "CONFIG"}) out.put("XDG_" + each + "_HOME", own + "/" + each.toLowerCase(java.util.Locale.ROOT));
        return out;
    }

    @NonNull
    @Override
    public WebBrowser.Ran run(boolean mine, @NonNull List<String> words, @Nullable String in, @NonNull BooleanSupplier cancelled) throws IOException {
        File program = AssistantBash.program(PROGRAM);
        if (program == null) throw new IOException(missing());
        File own = folder(home);
        if (!mine) prepare(own);
        List<String> argv = new ArrayList<>();
        // A page in the user's profile may be one they look at: that browser goes as fast as it likes.
        if (!mine) argv.addAll(STAYS_LOW);
        argv.add(program.getPath());
        argv.addAll(words);
        AssistantBash bash = new AssistantBash(app);
        Process process = bash.converse(argv, home, environment(home, mine), 0L);
        ByteArrayOutputStream out = new ByteArrayOutputStream(), err = new ByteArrayOutputStream();
        Thread reads = reads(process.getInputStream(), out), listens = reads(process.getErrorStream(), err);
        try {
            try (OutputStream to = process.getOutputStream()) {
                if (in != null) to.write(in.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                // It ended before it read all; what it says tells why.
            }
            long until = System.nanoTime() + MOST_MS * 1_000_000L;
            while (!process.waitFor(50, TimeUnit.MILLISECONDS)) {
                boolean late = System.nanoTime() > until;
                if (!late && !cancelled.getAsBoolean()) continue;
                bash.end(process);
                return late ? new WebBrowser.Ran(WebBrowser.Ran.LATE, "", "it took longer than a minute") : new WebBrowser.Ran(-1, "", "stopped");
            }
            // A browser it started may hold on to these.
            reads.join(1000L);
            listens.join(200L);
        } catch (InterruptedException e) {
            bash.end(process);
            Thread.currentThread().interrupt();
            return new WebBrowser.Ran(-1, "", "stopped");
        }
        return new WebBrowser.Ran(process.exitValue(), text(out), text(err));
    }

    /** Makes its folder, and in it the one for downloads: they would fall into the user's home else. */
    @VisibleForTesting
    static void prepare(@NonNull File own) throws IOException {
        File names = new File(own, "config/user-dirs.dirs");
        if (names.isFile()) return;
        Files.createDirectories(names.getParentFile().toPath());
        Files.createDirectories(new File(own, WebTool.DOWNLOADS).toPath());
        // As Linux names such folders to programs.
        Files.write(names.toPath(), ("XDG_DOWNLOAD_DIR=\"" + new File(own, WebTool.DOWNLOADS).getPath() + "\"\n").getBytes(StandardCharsets.UTF_8));
    }

    private static String text(ByteArrayOutputStream from) {
        synchronized (from) {
            return new String(from.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static Thread reads(InputStream from, ByteArrayOutputStream into) {
        Thread thread = new Thread(() -> {
            try (InputStream in = from) {
                byte[] some = new byte[8192];
                for (int n; (n = in.read(some)) >= 0; ) synchronized (into) {
                    if (into.size() < OUT_MOST) into.write(some, 0, n);
                }
            } catch (IOException e) {
                // Its end.
            }
        }, "web-out");
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    @Override
    public boolean show(long chatId, boolean mine, @NonNull String id) {
        File program = AssistantBash.program(PROGRAM);
        if (program == null) return false;
        StringBuilder line = new StringBuilder("env");
        for (Map.Entry<String, String> each : environment(home, mine).entrySet()) line.append(' ').append(each.getKey()).append('=').append(WorkspaceRestore.quoted(each.getValue()));
        line.append(' ').append(WorkspaceRestore.quoted(program.getPath())).append(" attach ").append(WorkspaceRestore.quoted(id));
        NamedTerminals terminals = NamedTerminals.shared();
        String caller = AssistantBash.caller(chatId);
        try {
            terminals.run(caller, "browser", line.toString(), home.getPath(), 0L, true, () -> false);
            TerminalsByName.Answer shown = terminals.show(caller, "browser");
            return shown != null && shown.exit == 0;
        } catch (JSONException e) {
            return false;
        }
    }

    /** The chat is gone, and its page with it. */
    @WorkerThread
    static void chatDeleted(long chatId) {
        AssistantWeb web;
        synchronized (AssistantWeb.class) {
            web = sInstance;
        }
        if (web != null) web.browser.forget(chatId);
    }

    /** Deletes the Assistant's own profile: signed out everywhere, and nothing kept. */
    @WorkerThread
    void delete() {
        browser.closeAll();
        try {
            if (isInstalled()) run(false, Collections.singletonList("shutdown"), null, () -> false);
        } catch (IOException e) {
            // Then none ran.
        }
        AssistantSandbox.delete(folder(home));
    }

    /** {@link WebTool.Words} in the user's language. */
    private static final class Said implements WebTool.Words {
        private final Context app;

        Said(@NonNull Context app) {
            this.app = app;
        }

        @NonNull @Override public String open(@NonNull String site) {
            return app.getString(R.string.assistant_phone_open, site);
        }

        @NonNull @Override public String opened(@NonNull String site) {
            return app.getString(R.string.assistant_web_opened, site);
        }

        @NonNull @Override public String look() {
            return app.getString(R.string.assistant_web_look);
        }

        @NonNull @Override public String click(@NonNull String what) {
            return app.getString(R.string.assistant_phone_tap, what);
        }

        @NonNull @Override public String type(@NonNull String text) {
            return app.getString(R.string.assistant_phone_type, Acts.inOneLine(text));
        }

        @NonNull @Override public String choose(@NonNull String option) {
            return app.getString(R.string.assistant_web_choose, option);
        }

        @NonNull @Override public String enter() {
            return app.getString(R.string.assistant_phone_enter);
        }

        @NonNull @Override public String scroll() {
            return app.getString(R.string.assistant_phone_scroll);
        }

        @NonNull @Override public String back() {
            return app.getString(R.string.assistant_phone_back);
        }

        @NonNull @Override public String waits() {
            return app.getString(R.string.assistant_phone_wait);
        }

        @NonNull @Override public String picture(@NonNull String site) {
            return app.getString(R.string.assistant_phone_picture, site);
        }

        @NonNull @Override public String answer(@NonNull String question, boolean yes) {
            return app.getString(R.string.assistant_web_answer, question, app.getString(yes ? android.R.string.ok : android.R.string.cancel));
        }

        @NonNull @Override public String use(@NonNull String name) {
            return app.getString(R.string.assistant_web_use, name);
        }

        @NonNull @Override public String show(@NonNull String site) {
            return app.getString(R.string.assistant_web_show, site);
        }

        @NonNull @Override public String close() {
            return app.getString(R.string.assistant_web_close);
        }

        @NonNull @Override public String does(@NonNull Effect effect, @NonNull String site) {
            switch (effect) {
                case SENDS: return app.getString(R.string.assistant_web_sends, site);
                case CALLS: return app.getString(R.string.assistant_phone_calls, site);
                case BUYS: return app.getString(R.string.assistant_web_buys, site);
                case DELETES: return app.getString(R.string.assistant_web_deletes, site);
                case SETS: return app.getString(R.string.assistant_web_sets, site);
                default: return "";
            }
        }
    }
}
