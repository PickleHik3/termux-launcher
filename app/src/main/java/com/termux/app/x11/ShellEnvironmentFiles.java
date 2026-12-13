package com.termux.app.x11;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Writes {@link ShellEnvironment}'s files: the reader and the two hooks once per process, before
 * the first shell opens ({@link #ensurePrefix}), and the variables file whenever what shells
 * should get changes ({@link #update}). A file whose text is unchanged is not rewritten, and one
 * that is not the launcher's is left alone ({@link DistroDisplayProfile#write}). The runtime
 * folder's own files from before ({@code termux-launcher-runtime.sh} and {@code .fish}) are
 * removed: {@code XDG_RUNTIME_DIR} is one of the variables now.
 */
public final class ShellEnvironmentFiles {

    private static final String LOG_TAG = "ShellEnvironmentFiles";
    /** The runtime folder's files before the variables had one file (ADR 0036). */
    private static final String[] OLD_FILES = {
        "etc/profile.d/termux-launcher-runtime.sh", "etc/fish/conf.d/termux-launcher-runtime.fish"};

    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "shell-environment");
        thread.setDaemon(true);
        return thread;
    });

    /** The prefix's reader and hooks were written or found current in this process. */
    private static volatile boolean sPrefixDone;
    /** The variables switched off, as last read or written; null until then. */
    @Nullable private static volatile List<String> sOff;
    /** What a new terminal gets now, as {@link #update} last heard it. */
    @NonNull private static volatile Map<String, String> sSession = Collections.emptyMap();

    private ShellEnvironmentFiles() {}

    /**
     * The reader, the hooks and the variables file, written or refreshed, once per process. Does
     * nothing until the prefix has its {@code etc} (no bootstrap yet), so it is asked again as
     * each session is about to open. Never throws.
     */
    public static void ensurePrefix(@NonNull Context context) {
        if (sPrefixDone) return;
        if (sOff == null) sOff = switchedOff();
        String asset = readAsset(context);
        if (asset == null) return;
        ensurePrefix(TermuxConstants.TERMUX_PREFIX_DIR, asset);
    }

    @VisibleForTesting
    static void ensurePrefix(@NonNull File prefix, @NonNull String asset) {
        if (sPrefixDone) return;
        try {
            if (!new File(prefix, "etc").isDirectory()) return;
            String path = prefix.getAbsolutePath();
            DistroDisplayProfile.write(prefix, ShellEnvironment.READER_PATH, ShellEnvironment.readerText(asset, path));
            DistroDisplayProfile.write(prefix, ShellEnvironment.SH_HOOK_PATH, ShellEnvironment.shHook(path));
            DistroDisplayProfile.write(prefix, ShellEnvironment.FISH_HOOK_PATH, ShellEnvironment.fishHook(path));
            writeVariables(prefix, sSession);
            for (String old : OLD_FILES) removeIfOurs(new File(prefix, old));
            sPrefixDone = true;
        } catch (IOException | RuntimeException e) {
            Logger.logWarn(LOG_TAG, "No shell environment files: " + e.getMessage());
        }
    }

    /**
     * What a new terminal gets now ({@code LinuxWindowsEnv#forSession}); the variables file
     * follows it off the caller's thread, once the prefix's files are in place.
     */
    public static void update(@NonNull Map<String, String> session) {
        Map<String, String> copy = Collections.unmodifiableMap(new java.util.LinkedHashMap<>(session));
        sSession = copy;
        if (!sPrefixDone) return;
        WRITER.execute(() -> {
            if (sSession != copy) return; // a newer one is queued
            try {
                writeVariables(TermuxConstants.TERMUX_PREFIX_DIR, copy);
            } catch (IOException | RuntimeException e) {
                Logger.logWarn(LOG_TAG, "No shell environment file: " + e.getMessage());
            }
        });
    }

    private static void writeVariables(@NonNull File prefix, @NonNull Map<String, String> session)
            throws IOException {
        String tmp = new File(prefix, "tmp").getAbsolutePath();
        DistroDisplayProfile.write(prefix, ShellEnvironment.FILE_PATH, ShellEnvironment.fileText(tmp, session));
    }

    /**
     * {@code env} less the variables switched off, for what the launcher hands every process it
     * starts (a command run for an app, a boot script), which reads no profile. Never throws.
     */
    @NonNull
    public static Map<String, String> withoutSwitchedOff(@NonNull Map<String, String> env) {
        List<String> off = sOff;
        if (off == null) sOff = off = switchedOff();
        if (off.isEmpty()) return env;
        Map<String, String> out = new java.util.LinkedHashMap<>(env);
        for (String name : off) out.remove(name);
        return out;
    }

    /** The variables the Environment page's switches turn off now. Never throws. */
    @NonNull
    public static List<String> switchedOff() {
        return ShellEnvironment.switchedOff(read(switchesFile(TermuxConstants.TERMUX_HOME_DIR)));
    }

    /**
     * Turns {@code name} on or off for new shells, through the launcher's file in the user's
     * {@code environment.d}. False when that file is not the launcher's or cannot be written.
     */
    public static boolean setSwitchedOff(@NonNull String name, boolean off) {
        boolean saved = setSwitchedOff(TermuxConstants.TERMUX_HOME_DIR, name, off);
        sOff = switchedOff();
        // Processes the launcher starts from now on follow it too.
        X11DisplayServerState.environmentSwitched();
        return saved;
    }

    @VisibleForTesting
    static boolean setSwitchedOff(@NonNull File home, @NonNull String name, boolean off) {
        File file = switchesFile(home);
        List<String> now = new ArrayList<>(ShellEnvironment.switchedOff(read(file)));
        if (off && !now.contains(name)) now.add(name);
        if (!off) now.remove(name);
        String text = ShellEnvironment.switchesText(now);
        try {
            if (text == null) return removeIfOurs(file);
            return DistroDisplayProfile.write(home, ShellEnvironment.SWITCHES_FILE, text)
                != DistroDisplayProfile.Result.FOREIGN;
        } catch (IOException | RuntimeException e) {
            Logger.logWarn(LOG_TAG, "Environment switch not saved: " + e.getMessage());
            return false;
        }
    }

    @NonNull
    private static File switchesFile(@NonNull File home) {
        return new File(home, ShellEnvironment.SWITCHES_FILE);
    }

    /** Deletes {@code file} when it is the launcher's; true when it is gone. */
    private static boolean removeIfOurs(@NonNull File file) {
        if (!file.exists()) return true;
        String text = read(file);
        if (text == null || !text.contains(ShellEnvironment.MARKER)) return false;
        return file.delete();
    }

    @Nullable
    private static String read(@NonNull File file) {
        try {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    @Nullable
    private static String readAsset(@NonNull Context context) {
        try (InputStream in = context.getAssets().open(ShellEnvironment.READER_ASSET)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            return out.toString("UTF-8");
        } catch (IOException | RuntimeException e) {
            Logger.logWarn(LOG_TAG, "No environment reader asset: " + e.getMessage());
            return null;
        }
    }

    /** A new process, as far as this class knows. */
    @VisibleForTesting
    static void resetForTest() {
        sPrefixDone = false;
        sOff = null;
        sSession = Collections.emptyMap();
    }
}
