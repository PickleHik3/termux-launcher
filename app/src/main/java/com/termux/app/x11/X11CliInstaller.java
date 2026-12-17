package com.termux.app.x11;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.install.PrefixPackageManager;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Puts {@code termux-x11} and {@code termux-x11-preference} in the prefix, the way the launcher
 * already puts {@code launcherctl} there.
 *
 * <p>The apt package cannot do this job for us: {@code termux-x11-nightly} bakes
 * {@code com.termux.x11} into both the script and the loader's signature check, so it can only
 * ever talk to the separate Termux:X11 app. These are the same scripts with this edition's ids.
 *
 * <p>It refuses to overwrite a {@code termux-x11} it did not write. Someone who has installed the
 * apt package has made a choice, and a home screen must not quietly take a command out from under
 * a package manager. Every file is written beside its destination and moved into place, so a
 * reader never sees a half-written command, and a destination that is a symlink is never followed.
 *
 * <p>All of it is disk I/O; {@link #installAsync} keeps it off the main thread.
 */
public final class X11CliInstaller {

    private static final String LOG_TAG = "X11CliInstaller";

    /** Bumped whenever the written files change, so an upgrade rewrites them once. */
    @VisibleForTesting static final int VERSION = 33;

    private static final String PREFIX = TermuxConstants.TERMUX_PREFIX_DIR_PATH;
    private static final String BIN_DIR = TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH;
    private static final String LIBEXEC_DIR = PREFIX + "/libexec/termux-launcher/x11";
    private static final String LOADER_ASSET = "x11/loader.apk";
    private static final String GPU_SETUP_ASSET = "x11/x11-gpu-setup.sh";

    static final String SERVER_SCRIPT_PATH = BIN_DIR + "/termux-x11";
    static final String PREFERENCE_SCRIPT_PATH = BIN_DIR + "/termux-x11-preference";
    /** The script that tries every GPU profile on this phone and keeps the best. */
    public static final String GPU_SETUP_SCRIPT_PATH = BIN_DIR + "/termux-x11-gpu-setup";
    /**
     * The nix edition's window-manager wrapper: the whole {@code login} line baked into a file so
     * the server is handed one short path. Written only on nix — see {@link X11WindowManager}.
     */
    public static final String WM_SCRIPT_PATH = BIN_DIR + "/termux-x11-wm";
    /**
     * The helper that passes fcitx5's own text-field focus on to the launcher (#129): it owns
     * fcitx5's virtual-keyboard name on a session bus of the display's, and answers fcitx5's
     * show and hide with {@code launcherctl keyboard show|hide --source focus}. The server script
     * starts it beside every display, and only when {@link #FCITX5_PATH} is installed.
     */
    static final String IM_FOCUS_SCRIPT_PATH = BIN_DIR + "/termux-x11-im";
    /** fcitx5 itself, from Termux's x11 repository. Its presence is the whole opt-in. */
    static final String FCITX5_PATH = BIN_DIR + "/fcitx5";
    /**
     * Where the helper puts the display's session bus, before the display's number is added: see
     * {@link #imBusPath}. In the prefix's temporary directory, beside the X sockets themselves.
     */
    static final String IM_BUS_PATH_PREFIX =
        TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH + "/termux-x11-im-bus";
    private static final String IM_FOCUS_ASSET = "x11/x11-im-focus.sh";
    static final String LOADER_PATH = LIBEXEC_DIR + "/loader.apk";
    /** openbox's configuration for the display: every window maximised, none decorated. */
    public static final String OPENBOX_RC_PATH = LIBEXEC_DIR + "/openbox-rc.xml";

    /** Every marker this launcher has ever written, so "is this ours?" survives an upgrade. */
    @VisibleForTesting static final String MARKER_PREAMBLE = "# written by termux-launcher";

    /** One thread for the prefix writes: they are rare and must never overlap. */
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "x11-cli-installer");
        thread.setDaemon(true);
        return thread;
    });

    /** What the install attempt found. */
    public enum Result {
        /** The scripts are in place and ours. */
        INSTALLED,
        /** Nothing to do: the same version is already written. */
        UP_TO_DATE,
        /** Another {@code termux-x11} is installed; left alone. */
        FOREIGN_COMMAND,
        /** The prefix is not there yet — the bootstrap has not run. */
        NO_PREFIX,
        FAILED
    }

    /** Where the shipped files' bytes come from: the app's assets, or a fixture. */
    interface AssetSource {
        @NonNull InputStream open(@NonNull String name) throws IOException;
    }

    @NonNull private final File binDir;
    @NonNull private final File libexecDir;
    @NonNull private final String applicationId;
    @NonNull private final AssetSource assets;
    /** The window manager the user has configured, as the wrapper has to run it; may be empty. */
    @NonNull private final String windowManager;

    @VisibleForTesting
    X11CliInstaller(@NonNull File binDir, @NonNull File libexecDir, @NonNull String applicationId,
                    @NonNull AssetSource assets) {
        this(binDir, libexecDir, applicationId, assets, "");
    }

    @VisibleForTesting
    X11CliInstaller(@NonNull File binDir, @NonNull File libexecDir, @NonNull String applicationId,
                    @NonNull AssetSource assets, @NonNull String windowManager) {
        this.binDir = binDir;
        this.libexecDir = libexecDir;
        this.applicationId = applicationId;
        this.assets = assets;
        this.windowManager = windowManager;
    }

    /** The installer for this launcher's own prefix. */
    @NonNull
    static X11CliInstaller forPrefix(@NonNull Context context) {
        Context app = context.getApplicationContext();
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(app);
        return new X11CliInstaller(new File(BIN_DIR), new File(LIBEXEC_DIR), app.getPackageName(),
            name -> app.getAssets().open(name),
            preferences == null ? "" : preferences.getX11WindowManager());
    }

    // ---- The static face the launcher uses -------------------------------------------------

    /**
     * Write the scripts and the loader if they are missing or out of date, off the main thread,
     * and report on it. Safe to call on every app start: an up-to-date install is one file read.
     */
    public static void installAsync(@NonNull Context context, @NonNull Consumer<Result> onResult) {
        X11CliInstaller installer = forPrefix(context);
        Handler main = new Handler(Looper.getMainLooper());
        EXECUTOR.execute(() -> {
            Result result = installer.install();
            main.post(() -> onResult.accept(result));
        });
    }

    /** Take the commands back out, for a user who switches the display off. */
    public static void uninstallAsync(@NonNull Context context) {
        X11CliInstaller installer = forPrefix(context);
        EXECUTOR.execute(installer::uninstall);
    }

    /**
     * Whether the XKB keyboard data the server needs is in the prefix. It comes from the
     * {@code xkeyboard-config} package; without it the server exits before it opens a port.
     *
     * <p>A filesystem probe: cheap, but never call it from a hot path — the display window re-runs
     * it only on arrival and on a running-state change, never on every frame.
     */
    public static boolean hasKeyboardData() {
        return hasKeyboardData(new File(PREFIX));
    }

    /**
     * The same check against an injected prefix root, so a test can fake "installed" or "missing"
     * without the real prefix. {@link #hasKeyboardData()} is the only caller that reaches for the
     * static {@link #PREFIX} directly.
     */
    @VisibleForTesting
    static boolean hasKeyboardData(@NonNull File prefixDir) {
        return new File(prefixDir, "share/X11/xkb").isDirectory()
            || new File(prefixDir, "share/xkeyboard-config-2").isDirectory();
    }

    /** The link {@link #linkKeyboardData} keeps, and the server script's first search path. */
    @NonNull
    private static File keyboardDataLink(@NonNull File prefixDir) {
        return new File(prefixDir, "share/X11/xkb");
    }

    /**
     * Whether what sits at {@link #keyboardDataLink} is the link this class made: a symlink whose
     * own target — as written, not as resolved, since resolving a link somebody else made is
     * exactly what must not decide this — is inside the nix store. A real directory there, and a
     * symlink pointing anywhere else, are both somebody's own arrangement.
     */
    private static boolean isOurKeyboardDataLink(@NonNull File prefixDir) {
        File link = keyboardDataLink(prefixDir);
        if (!Files.isSymbolicLink(link.toPath())) return false;
        try {
            String target = Files.readSymbolicLink(link.toPath()).toString();
            String store = new File(prefixDir, "nix/store").getPath();
            return target.startsWith(store + "/");
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /**
     * On nix, point {@code $PREFIX/share/X11/xkb} at whichever store path holds this phone's
     * {@code xkeyboard-config} right now, so the probe above and the server script's own search
     * both find it where they already look.
     *
     * <p>Run on every install pass rather than once behind the version marker: a
     * {@code nix-on-droid switch} rebuilds the package into a store path of a different name, and
     * a link left pointing at the old one is a display that stops starting for no visible reason.
     * A {@code share/X11/xkb} that is not a link of ours is somebody's own arrangement and is
     * left exactly as it is.
     *
     * @return whether the link now points at the data
     */
    @VisibleForTesting
    boolean linkKeyboardData() {
        File prefixDir = binDir.getParentFile();
        if (prefixDir == null || !NixProfile.isNix(prefixDir)) return false;
        File data = NixProfile.keyboardData(prefixDir);
        if (data == null) return false;
        File link = keyboardDataLink(prefixDir);
        try {
            boolean isLink = Files.isSymbolicLink(link.toPath());
            if (isLink && data.toPath().equals(Files.readSymbolicLink(link.toPath()))) return true;
            // Anything there that is not this class's own link — a real directory, or a link
            // somebody pointed somewhere of their own — stays exactly as they left it; only a
            // link of ours is re-pointed, which is what a switch needs.
            if (isLink && !isOurKeyboardDataLink(prefixDir)) return false;
            if (!isLink && link.exists()) return link.isDirectory();
            File parent = link.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                throw new IOException("Failed to create " + parent);
            }
            if (isLink) Files.delete(link.toPath());
            Files.createSymbolicLink(link.toPath(), data.toPath());
            return true;
        } catch (IOException | RuntimeException e) {
            Logger.logErrorExtended(LOG_TAG, "Failed to link the keyboard data: " + e.getMessage());
            return false;
        }
    }

    /**
     * Write {@code $PREFIX/bin/termux-x11-wm}: the wrapper the server is handed as its
     * {@code -xstartup}, on every edition.
     *
     * <p>It exists for two unrelated reasons, and both want the same file. The first is nix's: the
     * server execs {@code -xstartup} from Android's side, where a nix binary and the profile's
     * {@code PATH} do not exist, so it has to go through {@code login}; and the server refuses any
     * single argument past about 128 characters, which that login line — with a configuration file
     * path in it — is well beyond.
     *
     * <p>The second is every edition's, and it is the reason this is no longer written only on
     * nix: the server waits on its {@code -xstartup} child and shuts the display down as soon as
     * that child exits <em>or is signalled</em>. A desktop session has to be able to stop the
     * window manager (D1), so the manager must not be that child. The wrapper starts it beside
     * itself and then stays asleep for as long as the display lives, so stopping the manager
     * leaves the server's child untouched.
     *
     * <p>Rewritten on every pass rather than once behind the version marker, because the window
     * manager is a setting: the file has to say what the user last chose. When nothing is
     * configured, or its binary is not installed, any wrapper left from before is taken out, so
     * {@link X11WindowManager#xstartup} finds nothing and the display starts without one.
     *
     * @return whether a wrapper is now in place
     */
    @VisibleForTesting
    boolean writeWindowManagerScript() {
        File prefixDir = binDir.getParentFile();
        if (prefixDir == null) return false;
        String command = X11WindowManager.startCommand(windowManager, prefixDir);
        File script = wmScript();
        if (command == null) {
            if (script.exists()) {
                script.setWritable(true, true);
                //noinspection ResultOfMethodCallIgnored
                script.delete();
            }
            return false;
        }
        try {
            writeAtomically(script, bytes(windowManagerScript(prefixDir, command)), true, true);
            return true;
        } catch (IOException e) {
            Logger.logErrorExtended(LOG_TAG, "Failed to write the window-manager wrapper: "
                + e.getMessage());
            return false;
        }
    }

    /**
     * How long the wrapper sleeps between one look at the server and the next.
     *
     * <p>This costs nothing in the ordinary life of a display, because the loop it paces is not
     * reached then: {@code wait} blocks for as long as the window manager runs, with no timer at
     * all. The loop only runs once the manager has gone — which today means only after a desktop
     * session stopped it (D1) — so the interval is really "how long a wrapper may outlive the
     * display that was stopped while a desktop had the manager down". An hour was measured doing
     * exactly that on Waydroid (2026-09-22) and left the wrapper sitting there long after the
     * display was gone; a minute bounds it to something nobody will see, and one wakeup a minute
     * for the rest of a display's life is still nothing beside an X server.
     */
    private static final String IDLE_SECONDS = "60";

    /**
     * The wrapper's text: start the window manager beside this shell, write down its pid so the
     * launcher can stop that one process and no other, wait for it, and then stay asleep for as
     * long as the display lives.
     *
     * <p>Staying is the whole point. This shell is the server's {@code -xstartup} child and the
     * server ends the display the moment that child exits or is signalled, so it has to outlive
     * the manager it started — otherwise stopping the manager for a desktop (D1) would stop the
     * display with it.
     *
     * <p>It leaves when the server does. The server never kills this child — it is normally the
     * other way round — so a wrapper that only slept would be left behind, once per display, for
     * the rest of the boot. Instead it looks at its own parent, which <em>is</em> the server
     * ({@code fork} in upstream's {@code ddxReadyThread}, with no {@code setsid} between), once an
     * hour: no busy-wait, and nothing left sleeping after the display is gone.
     *
     * <p>The look is the loop's own condition and there is no other branch, which is what makes
     * the ordinary case right. Turning the display off kills the server first; the manager then
     * loses its X connection and exits, {@code wait} returns, and the parent is already gone —
     * {@code $PPID} is fixed at this shell's startup and is not rewritten by reparenting, so it
     * still names the server, {@code kill -0} fails, the loop body never runs and the wrapper
     * leaves at once. An earlier version treated an unseeable parent as a reason to sleep forever
     * instead, which leaked exactly one sleeper per display stop — the commonest path of all. The
     * fear behind it was real but misplaced: the server and the launcher are the same uid, so a
     * {@code kill -0} that fails means a process that is gone, not one we may not signal.
     *
     * <p>The pid file is taken away again the moment the manager it names is gone, so a stop never
     * has a dead pid to aim at.
     */
    @NonNull
    static String windowManagerScript(@NonNull File prefixDir, @NonNull String command) {
        String pidFile = ProotDistro.singleQuote(X11WindowManager.WM_PID_PATH);
        String sleep = sleepCommand(prefixDir);
        return "#!" + NixProfile.hostShell(prefixDir).getPath() + "\n"
            + MARKER_PREAMBLE + " — do not edit; the launcher rewrites it\n"
            + command + " &\n"
            + "echo $! > " + pidFile + "\n"
            + "wait\n"
            + "rm -f " + pidFile + "\n"
            + "server=$PPID\n"
            + "while kill -0 \"$server\" 2>/dev/null; do\n"
            + sleep + " " + IDLE_SECONDS + "\n"
            + "done\n";
    }

    /**
     * Something that blocks forever and costs nothing: the prefix's own {@code sleep} when it is
     * there, and Android's otherwise — which is the nix edition's case, since its prefix holds no
     * such program and its {@code PATH} would not find one. Resolved to a path here, while the
     * file is being written, rather than left to a {@code PATH} the server's child does not have.
     */
    @NonNull
    private static String sleepCommand(@NonNull File prefixDir) {
        File sleep = new File(prefixDir, "bin/sleep");
        return sleep.canExecute() ? sleep.getPath() : "/system/bin/sleep";
    }

    /**
     * The socket of the session bus the helper runs for {@code display} ({@code :1} and the like).
     * One per display, because a second display — the GPU setup's test display above all — runs
     * through the same server script, and two helpers sharing one socket would take each other's
     * bus away. The helper is handed the display by the server script ({@link #IM_DISPLAY_PICK})
     * and works the same name out of it; an app's script is handed it by
     * {@link X11LinuxAppRunner}, so the two meet on one bus.
     */
    @NonNull
    static String imBusPath(@NonNull String display) {
        String number = display.startsWith(":") ? display.substring(1) : display;
        int screen = number.indexOf('.');
        if (screen >= 0) number = number.substring(0, screen);
        return IM_BUS_PATH_PREFIX + "-" + (number.isEmpty() ? "0" : number);
    }

    /**
     * Where the helper for {@code display} keeps its pid while it runs: beside its bus, removed
     * with it. A helper killed outright leaves its socket behind, so the socket alone does not
     * say anybody answers on it; a live pid here does.
     */
    @NonNull
    static String imHelperPidPath(@NonNull String display) {
        return imBusPath(display) + ".pid";
    }

    /** True once this launcher's own commands are in place. */
    public static boolean isInstalled(@NonNull Context context) {
        X11CliInstaller installer = forPrefix(context);
        return installer.serverScript().exists() && !installer.isForeignCommand();
    }

    // ---- The work ---------------------------------------------------------------------------

    @NonNull File serverScript() { return new File(binDir, "termux-x11"); }
    @NonNull File preferenceScript() { return new File(binDir, "termux-x11-preference"); }
    @NonNull File gpuSetupScript() { return new File(binDir, "termux-x11-gpu-setup"); }
    @NonNull File wmScript() { return new File(binDir, "termux-x11-wm"); }
    @NonNull File imFocusScript() { return new File(binDir, "termux-x11-im"); }
    @NonNull File loaderFile() { return new File(libexecDir, "loader.apk"); }
    @NonNull File markerFile() { return new File(libexecDir, ".installed"); }
    @NonNull File openboxRc() { return new File(libexecDir, "openbox-rc.xml"); }

    @NonNull
    Result install() {
        if (!binDir.isDirectory()) return Result.NO_PREFIX;
        linkKeyboardData();
        writeWindowManagerScript();
        ensureDiversions();
        String marker = MARKER_PREAMBLE + " v" + VERSION + " " + applicationId + "\n";
        if (marker.equals(read(markerFile()))) {
            // The marker only says what we once wrote; a package that overwrote the script
            // after that must not go unnoticed.
            if (isForeignCommand()) {
                Logger.logInfo(LOG_TAG, "The termux-x11 we wrote has been replaced");
                return Result.FOREIGN_COMMAND;
            }
            return Result.UP_TO_DATE;
        }
        if (isForeignCommand()) {
            Logger.logInfo(LOG_TAG, "Leaving a termux-x11 we did not write alone");
            return Result.FOREIGN_COMMAND;
        }
        try {
            if (!libexecDir.isDirectory() && !libexecDir.mkdirs()) {
                throw new IOException("Failed to create " + libexecDir);
            }
            // The loader must end up read-only: ART refuses a writable dex on CLASSPATH
            // ("Writable dex file ... is not allowed") and aborts app_process before main.
            try (InputStream in = assets.open(LOADER_ASSET)) {
                writeAtomically(loaderFile(), in, false, false);
            }
            // The server is exec'd by the launcher, from Android's side; the other two are run
            // by the user from inside the environment. On nix those are two different shells.
            File prefixDir = binDir.getParentFile();
            boolean nix = prefixDir != null && NixProfile.isNix(prefixDir);
            String appProcess = appProcessPath(android.os.Process.is64Bit(),
                path -> new File(path).exists());
            writeAtomically(serverScript(),
                bytes(serverScript(applicationId, hostShellPath(), nix, appProcess)), true, true);
            writeAtomically(preferenceScript(),
                bytes(preferenceScript(applicationId, prefixShellPath(), appProcess)), true, true);
            writeAtomically(gpuSetupScript(), bytes(withPrefixShebang(readText(GPU_SETUP_ASSET))), true, true);
            writeAtomically(imFocusScript(), bytes(withPrefixShebang(readText(IM_FOCUS_ASSET))), true, true);
            writeAtomically(openboxRc(), bytes(openboxRcContent()), true, false);
            writeAtomically(markerFile(), bytes(marker), true, false);
            return Result.INSTALLED;
        } catch (Exception e) {
            Logger.logErrorExtended(LOG_TAG, "Failed to install the X11 commands: " + e.getMessage());
            return Result.FAILED;
        }
    }

    void uninstall() {
        removeDiversions();
        if (isForeignCommand()) return;
        File prefixDir = binDir.getParentFile();
        if (prefixDir != null && isOurKeyboardDataLink(prefixDir)) {
            File link = keyboardDataLink(prefixDir);
            try {
                Files.delete(link.toPath());
            } catch (IOException e) {
                Logger.logWarn(LOG_TAG, "Failed to remove " + link);
            }
        }
        for (File file : new File[]{serverScript(), preferenceScript(), gpuSetupScript(),
                imFocusScript(), wmScript(), loaderFile(), openboxRc(), markerFile()}) {
            if (!file.exists() && !Files.isSymbolicLink(file.toPath())) continue;
            file.setWritable(true, true);
            if (!file.delete()) {
                Logger.logWarn(LOG_TAG, "Failed to remove " + file);
            }
        }
    }

    /** The package name our dpkg diversions are filed under. */
    static final String DIVERSION_PACKAGE = "termux-launcher";

    /** dpkg's diversion list: three lines per entry, path, diverted path, package. */
    @NonNull
    private File diversionsFile() {
        File prefixDir = binDir.getParentFile();
        return new File(prefixDir, "var/lib/dpkg/diversions");
    }

    /** The two commands the upstream {@code termux-x11-nightly} package also ships. */
    @NonNull
    private File[] divertedCommands() {
        return new File[]{serverScript(), preferenceScript()};
    }

    /** Whether this prefix installs with apt ({@link PrefixPackageManager}) and has a dpkg database. */
    private boolean isAptPrefix() {
        File prefixDir = binDir.getParentFile();
        if (prefixDir == null || NixProfile.isNix(prefixDir)) return false;
        return new File(prefixDir, "var/lib/dpkg/status").isFile()
            && PrefixPackageManager.of(prefixDir) == PrefixPackageManager.Kind.APT;
    }

    /**
     * On the apt edition, tell dpkg to set the upstream package's copy of our two commands aside
     * as {@code <command>.upstream}, so installing {@code termux-x11-nightly} cannot overwrite
     * them. Only missing entries are added; an entry another package holds is left alone.
     */
    @VisibleForTesting
    void ensureDiversions() {
        if (!isAptPrefix()) return;
        File file = diversionsFile();
        try {
            List<String> lines = readDiversionLines(file);
            boolean changed = false;
            for (File command : divertedCommands()) {
                String path = command.getAbsolutePath();
                int at = diversionIndex(lines, path);
                if (at < 0) {
                    lines.add(path);
                    lines.add(path + ".upstream");
                    lines.add(DIVERSION_PACKAGE);
                    changed = true;
                } else if (!DIVERSION_PACKAGE.equals(lines.get(at + 2))) {
                    Logger.logInfo(LOG_TAG, path + " is already diverted by " + lines.get(at + 2));
                }
            }
            if (changed) writeDiversions(file, lines);
        } catch (IOException e) {
            Logger.logWarn(LOG_TAG, "Failed to divert the upstream termux-x11: " + e.getMessage());
        }
    }

    /** Remove exactly our two diversion entries; every other entry stays. */
    private void removeDiversions() {
        if (!isAptPrefix()) return;
        File file = diversionsFile();
        try {
            List<String> lines = readDiversionLines(file);
            boolean changed = false;
            for (File command : divertedCommands()) {
                String path = command.getAbsolutePath();
                int at = diversionIndex(lines, path);
                if (at >= 0 && DIVERSION_PACKAGE.equals(lines.get(at + 2))) {
                    for (int i = 0; i < 3; i++) lines.remove(at);
                    changed = true;
                }
            }
            if (changed) writeDiversions(file, lines);
        } catch (IOException e) {
            Logger.logWarn(LOG_TAG, "Failed to remove our diversions: " + e.getMessage());
        }
    }

    /** The index of the entry that diverts {@code path}, or -1. Entries come in threes. */
    private static int diversionIndex(@NonNull List<String> lines, @NonNull String path) {
        for (int i = 0; i + 2 < lines.size(); i += 3) {
            if (lines.get(i).equals(path)) return i;
        }
        return -1;
    }

    @NonNull
    private static List<String> readDiversionLines(@NonNull File file) throws IOException {
        List<String> lines = new ArrayList<>();
        if (!file.exists()) return lines;
        lines.addAll(Files.readAllLines(file.toPath(), StandardCharsets.UTF_8));
        // A trailing partial entry is not ours to rewrite; keep dpkg's own file as it is.
        if (lines.size() % 3 != 0) throw new IOException(file + " is not in threes");
        return lines;
    }

    private static void writeDiversions(@NonNull File file, @NonNull List<String> lines)
            throws IOException {
        File dir = file.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("Failed to create " + dir);
        }
        StringBuilder text = new StringBuilder();
        for (String line : lines) text.append(line).append('\n');
        writeAtomically(file, bytes(text.toString()), true, false);
    }

    /**
     * True while a {@code termux-x11} that is not ours sits in the prefix. Ours is a plain file
     * carrying the marker comment in its first lines; the apt package's does not, and a symlink
     * is somebody's arrangement whatever it points at.
     */
    boolean isForeignCommand() {
        File script = serverScript();
        if (Files.isSymbolicLink(script.toPath())) return true;
        if (!script.exists()) return false;
        String content = read(script);
        return content == null || !content.contains(MARKER_PREAMBLE);
    }

    /**
     * Upstream's {@code termux-x11.in} with our ids. The environment dance is upstream's and
     * matters: the X server must not inherit the shell's linker environment, and an xstartup
     * command has to be able to get it back.
     */
    @NonNull
    static String serverScript(@NonNull String applicationId) {
        return serverScript(applicationId, BIN_DIR + "/bash");
    }

    /**
     * {@link #serverScript(String)} with the shell spelled out. The nix edition's prefix has no
     * {@code bash} — it has the bootstrap's {@code sh} and nothing else — and a script whose
     * shebang names a file that is not there does not run at all, which is a display that never
     * starts. See {@link NixProfile#hostShell}.
     */
    @NonNull
    static String serverScript(@NonNull String applicationId, @NonNull String shell) {
        return serverScript(applicationId, shell, false);
    }

    /**
     * Where a font package puts its directories inside its store entry. Current nixpkgs
     * ({@code font-misc-misc}) uses {@code share/fonts/X11}; the older {@code xorg.*} packages
     * used {@code lib/X11/fonts}, and a store can hold both at once.
     */
    private static final String[] NIX_FONT_ROOTS = {"share/fonts/X11", "lib/X11/fonts"};

    /**
     * The font directories a nix store can hold, under each of {@link #NIX_FONT_ROOTS}. The X
     * server ships only its own built-in {@code fixed} and {@code cursor}, and an old core-font
     * client — xterm above all — asks for a real one by name and quits when the server has no
     * font path to look it up in. Termux's prefix keeps its fonts where the server already looks;
     * nixpkgs puts each font package in its own store entry, so the path has to be gathered when
     * the server starts, after whichever switch put them there.
     */
    private static final String[] NIX_FONT_DIRS =
        {"misc", "75dpi", "100dpi", "TTF", "Type1", "cyrillic"};

    /**
     * {@link #serverScript(String)} with the shell spelled out, and — for nix — a font path
     * gathered out of the store. See {@link NixProfile#hostShell} for the shell: the nix
     * edition's prefix has no {@code bash}, and its own {@code sh} is a store link an
     * {@code execve} from Android cannot follow, so a script whose shebang names either does not
     * run at all, which is a display that never starts.
     */
    @NonNull
    static String serverScript(@NonNull String applicationId, @NonNull String shell,
                               boolean nixFontPath) {
        return serverScript(applicationId, shell, nixFontPath, APP_PROCESS);
    }

    static final String APP_PROCESS = "/system/bin/app_process";
    static final String APP_PROCESS_32 = "/system/bin/app_process32";

    /**
     * The zygote binary the loader runs under. It must be the launcher's own bitness: a 32-bit
     * install on a 64-bit phone only carries 32-bit libraries, and {@code app_process} there is
     * the 64-bit binary, which cannot load them.
     */
    @NonNull
    static String appProcessPath(boolean launcherIs64Bit,
                                 @NonNull java.util.function.Predicate<String> exists) {
        return !launcherIs64Bit && exists.test(APP_PROCESS_32) ? APP_PROCESS_32 : APP_PROCESS;
    }

    @NonNull
    static String serverScript(@NonNull String applicationId, @NonNull String shell,
                               boolean nixFontPath, @NonNull String appProcess) {
        return "#!" + shell + "\n"
            + MARKER_PREAMBLE + " — do not edit; the launcher rewrites it\n"
            + "if [ ! -e /system/bin/getprop ] || [ ! -e /system/bin/app_process ]; then\n"
            + "  echo \"This needs a standard Android system: the display server runs as an app process.\"\n"
            + "  exit 1\n"
            + "fi\n"
            // The server refuses to start without the XKB data and only knows how to find it in
            // com.termux's own prefix, so point it at this edition's. It is the xkeyboard-config
            // package's; the display window says so when it is missing.
            + "if [ -z \"${XKB_CONFIG_ROOT+x}\" ]; then\n"
            + "  for dir in " + PREFIX + "/share/X11/xkb "
            + PREFIX + "/share/xkeyboard-config-2; do\n"
            + "    if [ -d \"$dir\" ]; then export XKB_CONFIG_ROOT=\"$dir\"; break; fi\n"
            + "  done\n"
            + "fi\n"
            + (nixFontPath ? "" : imFocusStartBlock())
            + "[ -z \"${LD_LIBRARY_PATH+x}\" ] || export XSTARTUP_LD_LIBRARY_PATH=\"$LD_LIBRARY_PATH\"\n"
            + "[ -z \"${LD_PRELOAD+x}\" ] || export XSTARTUP_LD_PRELOAD=\"$LD_PRELOAD\"\n"
            + "[ -z \"${CLASSPATH+x}\" ] || export XSTARTUP_CLASSPATH=\"$CLASSPATH\"\n"
            + "export CLASSPATH=" + LOADER_PATH + "\n"
            + "unset LD_LIBRARY_PATH LD_PRELOAD\n"
            // Android's mksh has no `trap -p` and says so on stderr; the answer is the same
            // either way (no handler, no notification), so only the complaint is silenced.
            + "[ -n \"$(trap -p USR1 2>/dev/null)\" ] && export TERMUX_X11_NOTIFY_PARENT=1\n"
            + (nixFontPath ? nixFontPathBlock(applicationId) : "")
            + "exec " + appProcess + " -Xnoimage-dex2oat / "
            + "--nice-name=\"" + (nixFontPath ? "$TERMUX_X11_NICE_NAME"
                : "termux-x11 " + applicationId + " $*")
            + "\" com.termux.x11.Loader \"$@\"\n";
    }

    /**
     * The lines that start the focus helper ({@link #IM_FOCUS_SCRIPT_PATH}) beside the server.
     * The server script is the one door every display goes through — the page's button, the
     * start-up opt-in, a {@code termux-x11 :1} typed by hand — so the helper starts here, and only
     * when fcitx5 is installed: without it there is nothing to start and nothing changes.
     *
     * <ul>
     *   <li>It is handed {@code $$}, which a subshell still expands to this shell's pid: the pid
     *       the server is about to {@code exec} into, so the helper can leave when the display
     *       does.</li>
     *   <li>It runs in a subshell of its own, so it is nobody's child once that subshell has
     *       gone — not the server's, which would never reap it.</li>
     *   <li>It starts before the linker environment is taken off for the server: it is a prefix
     *       shell script, and runs the prefix's own programs.</li>
     *   <li>{@code TERMUX_X11_IM=0} leaves it out, for a display that only exists to be measured
     *       (the GPU setup's).</li>
     * </ul>
     * Termux only: the nix edition gets fcitx5 as docs, not as a helper.
     */
    @NonNull
    private static String imFocusStartBlock() {
        String helper = ProotDistro.singleQuote(IM_FOCUS_SCRIPT_PATH);
        return "if [ \"${TERMUX_X11_IM:-1}\" != 0 ] && [ -x " + ProotDistro.singleQuote(FCITX5_PATH)
            + " ] && [ -x " + helper + " ]; then\n"
            + IM_DISPLAY_PICK
            + "  (" + helper + " \"$$\" " + ProotDistro.singleQuote(IM_BUS_PATH_PREFIX)
            + " \"$termux_x11_im_display\" < /dev/null > /dev/null 2>&1 &)\n"
            + "fi\n";
    }

    /**
     * The display the server is handed, for the helper: the first argument that is a bare
     * {@code :N} or {@code :N.S}, the way a display is written first on every command line the
     * launcher makes and the docs show; {@code :0}, the server's own default, when there is none.
     * The server script hands the helper this one name rather than its whole argument list, so
     * an option's value that happens to look like a display is never taken for it. The bus it
     * leads to is {@link #imBusPath} of the same name.
     */
    @VisibleForTesting
    static final String IM_DISPLAY_PICK = "  termux_x11_im_display=:0\n"
        + "  for termux_x11_im_arg in \"$@\"; do\n"
        + "    case \"$termux_x11_im_arg\" in\n"
        + "      :[0-9]*)\n"
        + "        termux_x11_im_number=${termux_x11_im_arg#:}\n"
        + "        case \"${termux_x11_im_number%%.*}\" in\n"
        + "          *[!0-9]*) ;;\n"
        + "          *) termux_x11_im_display=$termux_x11_im_arg; break ;;\n"
        + "        esac\n"
        + "        ;;\n"
        + "    esac\n"
        + "  done\n";

    /**
     * The lines that build {@code -fp} out of whatever font packages this phone's nix store has,
     * at the moment the server starts — a switch adds and removes them, and each lands in a store
     * entry of its own name, so there is nothing to write down once.
     *
     * <p>An unmatched glob stays literal in a POSIX shell, so a store with no font package at all
     * simply tests a handful of paths that hold no {@code fonts.dir} and ends with an empty list,
     * and the server is started exactly as it was before. A directory is only worth naming when
     * it has that index in it: the server reads the index, not the files. The name the process
     * shows is taken before the flag is prepended, so it stays the arguments the user asked for.
     */
    @NonNull
    private static String nixFontPathBlock(@NonNull String applicationId) {
        StringBuilder globs = new StringBuilder();
        for (String root : NIX_FONT_ROOTS) {
            for (String dir : NIX_FONT_DIRS) {
                globs.append(' ').append(PREFIX).append("/nix/store/*/").append(root).append('/')
                    .append(dir);
            }
        }
        return "TERMUX_X11_FONT_PATH=\"\"\n"
            + "for dir in" + globs + "; do\n"
            + "  case \"$dir\" in *.drv/*) continue ;; esac\n"
            + "  [ -f \"$dir/fonts.dir\" ] || continue\n"
            + "  TERMUX_X11_FONT_PATH=\"${TERMUX_X11_FONT_PATH:+$TERMUX_X11_FONT_PATH,}$dir\"\n"
            + "done\n"
            + "TERMUX_X11_NICE_NAME=\"termux-x11 " + applicationId + " $*\"\n"
            + "[ -z \"$TERMUX_X11_FONT_PATH\" ] || set -- -fp \"$TERMUX_X11_FONT_PATH\" \"$@\"\n";
    }

    /**
     * Upstream's {@code termux-x11-preference.in}, kept to its {@code app_process} path only. The
     * {@code am broadcast} fallback it uses below sdk 34 cannot reach a receiver that is not
     * exported, and the launcher's is not.
     */
    @NonNull
    static String preferenceScript(@NonNull String applicationId) {
        return preferenceScript(applicationId, BIN_DIR + "/bash");
    }

    /** {@link #preferenceScript(String)} with the shell spelled out; see the server script's. */
    @NonNull
    static String preferenceScript(@NonNull String applicationId, @NonNull String shell) {
        return preferenceScript(applicationId, shell, APP_PROCESS);
    }

    @NonNull
    static String preferenceScript(@NonNull String applicationId, @NonNull String shell,
                                   @NonNull String appProcess) {
        return "#!" + shell + "\n"
            + MARKER_PREAMBLE + " — do not edit; the launcher rewrites it\n"
            + "if [ ! -e /system/bin/app_process ]; then\n"
            + "  echo \"This needs a standard Android system: the display server runs as an app process.\"\n"
            + "  exit 1\n"
            + "fi\n"
            + "if [ $# -eq 0 ]; then\n"
            + "  echo \"$0 [list] {key:value} [{key2:value2}]...\"\n"
            + "  exit 1\n"
            + "fi\n"
            + "unset LD_LIBRARY_PATH LD_PRELOAD\n"
            + "export CLASSPATH=" + LOADER_PATH + "\n"
            + "export TERMUX_X11_LOADER_OVERRIDE_CMDENTRYPOINT_CLASS="
            + "com.termux.x11.LoriePreferences\\$Receiver\n"
            + "exec " + appProcess + " -Xnoimage-dex2oat / com.termux.x11.Loader \"$@\"\n";
    }

    /**
     * The window-manager rule behind "one app at a time, full size": every window maximised and
     * undecorated, focus following the newest. openbox fills every other setting from its own
     * defaults, so this is the whole file.
     */
    @NonNull
    static String openboxRcContent() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<!-- " + MARKER_PREAMBLE + " for the Linux display; do not edit -->\n"
            + "<openbox_config xmlns=\"http://openbox.org/3.4/rc\">\n"
            + "  <focus><focusNew>yes</focusNew></focus>\n"
            // The window-switching chords the touchpad's three-finger swipe sends, and a hardware
            // keyboard's Alt+Tab; a rc.xml without a keyboard section has no bindings at all.
            + "  <keyboard>\n"
            + "    <keybind key=\"A-Tab\"><action name=\"NextWindow\">"
            + "<finalactions><action name=\"Focus\"/><action name=\"Raise\"/>"
            + "<action name=\"Unshade\"/></finalactions></action></keybind>\n"
            + "    <keybind key=\"A-S-Tab\"><action name=\"PreviousWindow\">"
            + "<finalactions><action name=\"Focus\"/><action name=\"Raise\"/>"
            + "<action name=\"Unshade\"/></finalactions></action></keybind>\n"
            + "  </keyboard>\n"
            + "  <applications>\n"
            + "    <application class=\"*\">\n"
            + "      <decor>no</decor>\n"
            + "      <maximized>yes</maximized>\n"
            + "      <focus>yes</focus>\n"
            + "    </application>\n"
            + "  </applications>\n"
            + "</openbox_config>\n";
    }

    // ---- Files ------------------------------------------------------------------------------

    /**
     * Write {@code content} to a temporary file beside {@code destination}, give it its final
     * mode, and move it into place in one step. A destination that is a symlink is refused rather
     * than followed: the launcher writes its own files, never through someone else's link.
     *
     * @param ownerWritable whether the owner keeps write access (the loader must not: ART
     *                      refuses a writable dex on {@code CLASSPATH})
     * @param executable    whether everyone may execute it (the two commands)
     */
    private static void writeAtomically(@NonNull File destination, @NonNull InputStream content,
                                        boolean ownerWritable, boolean executable)
            throws IOException {
        if (Files.isSymbolicLink(destination.toPath())) {
            throw new IOException(destination + " is a symlink; refusing to write through it");
        }
        File dir = destination.getParentFile();
        if (dir == null) throw new IOException(destination + " has no directory");
        File temp = File.createTempFile(".termux-x11-", ".tmp", dir);
        try {
            try (OutputStream out = new FileOutputStream(temp, false)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = content.read(buffer)) > 0) out.write(buffer, 0, read);
            }
            // Mode first, then move, so the file is never observable half-permissioned.
            temp.setReadable(false, false);
            temp.setWritable(false, false);
            temp.setExecutable(false, false);
            temp.setReadable(true, false);
            if (ownerWritable) temp.setWritable(true, true);
            if (executable) temp.setExecutable(true, false);
            // A read-only destination cannot be truncated, but the directory entry can be
            // replaced: rename is what makes the upgrade of the read-only loader work at all.
            Files.move(temp.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
        }
    }

    /** The shipped script's text, as written in the tree. */
    @NonNull
    private String readText(@NonNull String asset) throws IOException {
        try (InputStream in = assets.open(asset)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    /**
     * Point a script's {@code #!} line at this prefix's bash. The tree keeps
     * {@code #!/usr/bin/env bash} so the file runs on a PC too; on the phone the kernel needs
     * the real path, and it differs per edition.
     */
    @NonNull
    String withPrefixShebang(@NonNull String script) {
        if (!script.startsWith("#!")) return script;
        int newline = script.indexOf('\n');
        if (newline < 0) return script;
        return "#!" + prefixShellPath() + script.substring(newline);
    }

    /** What the launcher execs itself: {@code bash} everywhere but nix, Android's shell there. */
    @NonNull
    private String hostShellPath() {
        File prefixDir = binDir.getParentFile();
        return prefixDir == null ? new File(binDir, "bash").getPath()
            : NixProfile.hostShell(prefixDir).getPath();
    }

    /** What the user runs from inside: {@code bash} everywhere but nix, the prefix's sh there. */
    @NonNull
    private String prefixShellPath() {
        File prefixDir = binDir.getParentFile();
        return prefixDir == null ? new File(binDir, "bash").getPath()
            : NixProfile.prefixShell(prefixDir).getPath();
    }

    @NonNull
    private static InputStream bytes(@NonNull String content) {
        return new java.io.ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
    }

    @Nullable
    private static String read(@NonNull File file) {
        if (!file.isFile() || file.length() > 64 * 1024) return null;
        try {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }
}
