package com.termux.app.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.os.FileObserver;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * The skill that tells a coding agent in a terminal what this launcher can do (ADR 0089). The launcher writes it, as it
 * does {@code launcherctl}, so that it says what the launcher that is there can do: once a coding agent is installed,
 * and again after each update. One that the user changed or deleted is left so.
 */
public final class LauncherSkill {
    public static final String NAME = "termux-launcher";
    private static final String ASSETS = "agent-skill/" + NAME, STAMP = ".written-by-launcher", DOCS = "docs";
    private static final String PREFS = "launcher_skill";
    /** What was done once. */
    private static final String WRITTEN = "written", LINKED = "linked";
    /** For all that write or look at it: the watch, the Skills page and Put back. */
    private static final Object LOCK = new Object();
    /** The programs of the agents that read it. */
    private static final List<String> AGENTS = Arrays.asList("claude", "codex", "opencode", "pi");
    /** An install writes more than one file, and tlstore puts a skill of its own there. */
    private static final long QUIET_MS = 3_000L;

    /** How it stands with the launcher's one. */
    public enum State {
        /** It is not there and never was, or what is there is tlstore's. */
        NONE,
        KEPT,
        /** The user's, or another's. */
        CHANGED,
        /** The launcher wrote it, and somebody took it away. */
        GONE
    }

    /** The files as the app ships them, by their path in the skill's folder. */
    interface Source {
        @NonNull Map<String, byte[]> files() throws IOException;
    }

    /** What was done once: preferences, as the folder they are about may be gone. */
    interface Done {
        boolean has(@NonNull String what);

        void set(@NonNull String what);
    }

    private static final ScheduledExecutorService WORK = Executors.newSingleThreadScheduledExecutor(run -> {
        Thread thread = new Thread(run, "launcher-skill");
        thread.setDaemon(true);
        return thread;
    });
    @Nullable private static Watch sWatch;

    private final File home, bin, folder, next, old;
    private final String build;
    private final Source source;
    private final Done done;

    @VisibleForTesting
    LauncherSkill(@NonNull File home, @NonNull File bin, @NonNull String build, @NonNull Source source, @NonNull Done done) {
        this.home = home;
        this.bin = bin;
        this.build = build;
        this.source = source;
        this.done = done;
        folder = new File(home, ".agents/skills/" + NAME);
        next = new File(folder.getParentFile(), "." + NAME + ".new");
        old = new File(folder.getParentFile(), "." + NAME + ".old");
    }

    @NonNull
    public static LauncherSkill forApp(@NonNull Context context) {
        Context app = context.getApplicationContext();
        SharedPreferences kept = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return new LauncherSkill(new File(TermuxConstants.TERMUX_HOME_DIR_PATH), new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH),
            AssistantGuideFiles.build(app), () -> {
                Map<String, byte[]> files = new TreeMap<>();
                read(app.getAssets(), ASSETS, "", files);
                if (!files.containsKey("SKILL.md")) throw new IOException("The app has no skill");
                return files;
            }, new Done() {
                @Override public boolean has(@NonNull String what) {
                    return kept.getBoolean(what, false);
                }

                @Override public void set(@NonNull String what) {
                    kept.edit().putBoolean(what, true).apply();
                }
            });
    }

    /** Sees to it now, and when an agent is installed while the launcher runs. */
    public static synchronized void start(@NonNull Context context) {
        Context app = context.getApplicationContext();
        if (sWatch == null) sWatch = new Watch(app);
        WORK.execute(sWatch);
    }

    /** On {@link #WORK} alone. */
    private static final class Watch implements Runnable {
        private final Context app;
        private final List<FileObserver> observers = new ArrayList<>();
        @Nullable private ScheduledFuture<?> due;

        Watch(Context app) {
            this.app = app;
        }

        @Override
        public void run() {
            for (FileObserver each : observers) each.stopWatching();
            observers.clear();
            LauncherSkill skill = forApp(app);
            for (Map.Entry<File, Set<String>> each : appearsIn(skill.awaited()).entrySet()) {
                FileObserver observer = new FileObserver(each.getKey().getPath(), FileObserver.CREATE | FileObserver.MOVED_TO | FileObserver.ATTRIB) {
                    @Override
                    public void onEvent(int event, @Nullable String name) {
                        if (each.getValue().contains(name)) again();
                    }
                };
                observers.add(observer);
                observer.startWatching();
            }
            skill.keep();
            if (skill.leadsToGuide()) AssistantGuideFiles.keep(app);
        }

        private synchronized void again() {
            if (due != null) due.cancel(false);
            due = WORK.schedule(this, QUIET_MS, TimeUnit.MILLISECONDS);
        }
    }

    /** The agents' programs, wherever they may come, and the skill, as tlstore may put its own there. */
    private List<File> awaited() {
        List<File> out = new ArrayList<>();
        for (File each : bins()) for (String name : AGENTS) out.add(new File(each, name));
        out.add(folder);
        return out;
    }

    private File[] bins() {
        return new File[] {new File(home, ".local/bin"), bin};
    }

    /** What to look out for in which folder: the names of {@code files}, or of the folder on the way to one that is not there yet. */
    @VisibleForTesting
    @NonNull
    static Map<File, Set<String>> appearsIn(@NonNull List<File> files) {
        Map<File, Set<String>> out = new TreeMap<>();
        for (File each : files) {
            File file = each, in = file.getParentFile();
            for (; in != null && !in.isDirectory(); in = file.getParentFile()) file = in;
            if (in != null) out.computeIfAbsent(in, folder -> new HashSet<>()).add(file.getName());
        }
        return out;
    }

    private static void read(@NonNull AssetManager assets, @NonNull String at, @NonNull String below, @NonNull Map<String, byte[]> into) throws IOException {
        String[] names = assets.list(at);
        if (names != null && names.length > 0) {
            for (String name : names) read(assets, at + "/" + name, below.isEmpty() ? name : below + "/" + name, into);
            return;
        }
        try (InputStream in = assets.open(at)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16 * 1024];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            into.put(below, out.toByteArray());
        }
    }

    /** Writes it where an agent is there to read it, unless it is the user's. True when the launcher's own lies there then. */
    @WorkerThread
    boolean keep() {
        synchronized (LOCK) {
            if (!agentThere()) return false;
            try {
                State state = state();
                if (state == State.CHANGED || state == State.GONE) return false;
                if (state == State.NONE || !build.equals(stamp(folder)[0])) write();
                else clearOld();
            } catch (IOException | RuntimeException e) {
                Logger.logStackTraceWithMessage("LauncherSkill", "The skill was not written", e);
                return false;
            }
            link(false);
            return true;
        }
    }

    /** The launcher's own in place of whatever lies there, as the user asked for it. */
    @WorkerThread
    public void putBack(@NonNull Context context) throws IOException {
        putBack();
        AssistantGuideFiles.keep(context);
    }

    @VisibleForTesting
    void putBack() throws IOException {
        synchronized (LOCK) {
            write();
            link(true);
        }
    }

    /** Whether what lies there, the user's own too, sends an agent to the guide that the launcher writes. */
    @WorkerThread
    boolean leadsToGuide() {
        Path docs = new File(folder, DOCS).toPath();
        return leadsTo(docs, AssistantGuideFiles.folder(home));
    }

    private static boolean leadsTo(Path link, File there) {
        try {
            return Files.isSymbolicLink(link) && Files.readSymbolicLink(link).equals(there.toPath());
        } catch (IOException e) {
            return false;
        }
    }

    private boolean agentThere() {
        for (File each : bins()) for (String name : AGENTS) if (new File(each, name).canExecute()) return true;
        return false;
    }

    /** What an agent reads first. */
    @NonNull
    public File file() {
        return new File(folder, "SKILL.md");
    }

    @NonNull
    @WorkerThread
    public State state() {
        synchronized (LOCK) {
            return look();
        }
    }

    private State look() {
        Path at = folder.toPath();
        if (!Files.exists(at, LinkOption.NOFOLLOW_LINKS)) {
            // The old one set aside and no new one: the launcher was ended between the two.
            return done.has(WRITTEN) && !Files.exists(old.toPath(), LinkOption.NOFOLLOW_LINKS) ? State.GONE : State.NONE;
        }
        if (Files.isSymbolicLink(at) || !folder.isDirectory()) return State.CHANGED;
        try {
            String[] stamp = stamp(folder);
            if (stamp.length == 2) return digest(folder).equals(stamp[1]) ? State.KEPT : State.CHANGED;
            return isAsPacked() ? State.NONE : State.CHANGED;
        } catch (IOException e) {
            return State.CHANGED;
        }
    }

    /** The build that wrote it, and what it wrote; empty when it was not the launcher. */
    @NonNull
    private static String[] stamp(File in) throws IOException {
        File stamp = new File(in, STAMP);
        return stamp.isFile() ? new String(Files.readAllBytes(stamp.toPath()), StandardCharsets.UTF_8).split("\n") : new String[0];
    }

    /** tlstore's skill has files without a date in it: one with a date was written by somebody since. */
    private boolean isAsPacked() throws IOException {
        List<Path> files = files(folder);
        for (Path each : files) if (Files.getLastModifiedTime(each, LinkOption.NOFOLLOW_LINKS).toMillis() != 0L) return false;
        return !files.isEmpty();
    }

    /** All in the folder but the stamp and the guide, which lies elsewhere. */
    @NonNull
    private static List<Path> files(File in) throws IOException {
        List<Path> out = new ArrayList<>();
        Path top = in.toPath();
        Files.walkFileTree(top, new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                String below = top.relativize(file).toString();
                if (!below.equals(STAMP) && !(below.equals(DOCS) && attributes.isSymbolicLink())) out.add(file);
                return FileVisitResult.CONTINUE;
            }
        });
        java.util.Collections.sort(out);
        return out;
    }

    @NonNull
    private static String digest(File in) throws IOException {
        try {
            MessageDigest all = MessageDigest.getInstance("SHA-256");
            for (Path file : files(in)) {
                all.update((in.toPath().relativize(file) + "\n").getBytes(StandardCharsets.UTF_8));
                all.update(Files.isSymbolicLink(file) ? Files.readSymbolicLink(file).toString().getBytes(StandardCharsets.UTF_8) : Files.readAllBytes(file));
            }
            StringBuilder hex = new StringBuilder();
            for (byte b : all.digest()) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    /** Whole at each moment: the new one is finished beside the old one, which goes when the new one is in its place. */
    /** The one the skill replaced: left there, it would read as a write that was cut short. */
    private void clearOld() {
        try {
            delete(old.toPath());
        } catch (IOException e) {
            Logger.logError("LauncherSkill", "The old skill is still there: " + e);
        }
    }

    private void write() throws IOException {
        Map<String, byte[]> files = source.files();
        delete(next.toPath());
        for (Map.Entry<String, byte[]> each : files.entrySet()) {
            Path file = new File(next, each.getKey()).toPath();
            Files.createDirectories(java.util.Objects.requireNonNull(file.getParent()));
            Files.write(file, each.getValue());
        }
        Files.createSymbolicLink(new File(next, DOCS).toPath(), AssistantGuideFiles.folder(home).toPath());
        Files.write(new File(next, STAMP).toPath(), (build + "\n" + digest(next)).getBytes(StandardCharsets.UTF_8));
        if (Files.exists(folder.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            delete(old.toPath());
            Files.move(folder.toPath(), old.toPath(), StandardCopyOption.ATOMIC_MOVE);
        }
        Files.move(next.toPath(), folder.toPath(), StandardCopyOption.ATOMIC_MOVE);
        done.set(WRITTEN);
        clearOld();
    }

    /**
     * Claude Code looks in a folder of its own. What lies there is left alone, and so is a link the user took away, unless
     * they {@code ask} for the launcher's skill. Without the link the others still have the skill.
     */
    private void link(boolean asked) {
        File claude = new File(home, ".claude"), skills = new File(claude, "skills");
        boolean there = claude.isDirectory();
        for (File each : bins()) there |= new File(each, "claude").canExecute();
        Path link = new File(skills, NAME).toPath();
        if (Files.exists(link, LinkOption.NOFOLLOW_LINKS)) {
            // tlstore's leads to the same place, and is as good.
            if (leadsTo(link, folder)) done.set(LINKED);
            return;
        }
        if (!there || !asked && done.has(LINKED) && skills.isDirectory()) return;
        // It may be a link itself, to where the user keeps their skills; what is no folder is theirs too.
        if (!skills.isDirectory() && Files.exists(skills.toPath(), LinkOption.NOFOLLOW_LINKS)) return;
        try {
            if (!skills.isDirectory() && !skills.mkdirs()) return;
            Files.createSymbolicLink(link, folder.toPath());
            done.set(LINKED);
        } catch (IOException | RuntimeException e) {
            Logger.logStackTraceWithMessage("LauncherSkill", "Claude Code has no link to the skill", e);
        }
    }

    /** Follows no link: the guide stays. */
    private static void delete(@NonNull Path at) throws IOException {
        if (!Files.exists(at, LinkOption.NOFOLLOW_LINKS)) return;
        Files.walkFileTree(at, new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path folder, @Nullable IOException e) throws IOException {
                if (e != null) throw e;
                Files.delete(folder);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
