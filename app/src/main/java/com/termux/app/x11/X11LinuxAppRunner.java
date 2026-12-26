package com.termux.app.x11;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.wayland.LinuxDisplayBackend;
import com.termux.app.wayland.LinuxWindowsEnv;
import com.termux.app.wayland.WaylandAppRunner;
import com.termux.app.wayland.WaylandDesktopServer;
import com.termux.app.wayland.WaylandSupport;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Runs a Linux app from the app drawer on the display, starting the display first when none is
 * up. This is the on-demand model: nothing runs until an app is asked for, and the app is run
 * with the GPU environment the probe recommends for what is actually installed.
 *
 * <p>A whole desktop ({@link LinuxAppCatalog.LinuxApp#session}) is run the same way and differs in
 * four places, all of them because it takes the display rather than opening a window on it: it is
 * given the environment a session expects and, for the desktops known to start none, a session bus
 * (D6); the launcher's own window manager stands down for it and comes back when it ends (D1);
 * only one runs at a time, and a second asks first (D2); and it is never retried with
 * {@code --no-sandbox}, a flag no desktop has heard of.
 */
public final class X11LinuxAppRunner {

    /**
     * What a toolkit needs before a finger on the display reaches it as a touch rather than as a
     * mouse. Firefox reads its X11 input through XInput2 only when asked to, and without that a
     * page cannot be scrolled or pinched with a finger at all.
     */
    static final List<String> TOUCH_ENV = java.util.Collections.singletonList("MOZ_USE_XINPUT2=1");

    /**
     * What tells GTK, Qt and the XIM clients to use fcitx5, for {@link #inputMethodBlock}. The
     * names are fcitx5's own; Termux packages the GTK modules and the Qt 6 one.
     */
    static final List<String> INPUT_METHOD_ENV = java.util.Collections.unmodifiableList(
        Arrays.asList("GTK_IM_MODULE=fcitx", "QT_IM_MODULE=fcitx", "XMODIFIERS=@im=fcitx"));

    /** How long a display gets to come up before the tap is given up on. */
    private static final long START_TIMEOUT_MS = 15_000L;
    /**
     * How long a plainly-started container app gets before an exit with no window is read as the
     * Electron sandbox crash (D7) rather than a slow start. Reproduced on a phone, the crash is
     * immediate — a fork failing inside the sandbox setup, not a toolkit taking its time — so this
     * only needs headroom for {@code proot-distro login} and a shell to fork the app at all, not
     * for the app itself to finish starting. A false "quick failure" here just costs one needless
     * retry with a flag the app did not need; a threshold too short would instead call a slow but
     * healthy start a crash.
     */
    @VisibleForTesting static final long QUICK_FAIL_MS = 3_000L;
    /**
     * How long a desktop is given to bring a window manager of its own before the launcher offers
     * its own back. See {@link #windowManagerSafetyNet}. XFCE's xfwm4 takes the screen in the first
     * moments of its session; ten seconds is well past that and still short enough that an
     * unmanaged display is not left that way.
     */
    @VisibleForTesting static final long WM_SAFETY_NET_MS = 10_000L;
    private static final String LOG_TAG = "X11LinuxAppRunner";

    /**
     * Where a running desktop leaves its process id, so a later script — the only lever the host
     * gives us over something already running — can find it. In the prefix's temporary directory,
     * which the system empties at boot, because a pid outlives nothing else.
     */
    @VisibleForTesting
    static final String SESSION_PID_PATH =
        TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH + "/termux-x11-session.pid";

    /**
     * Where a desktop's output goes, truncated at every start. A file rather than the launcher's
     * pipes: a daemon the desktop leaves behind inherits it, and a pipe held that way would keep
     * the host from ever reporting that the desktop ended. Also the log to read when one misbehaves.
     */
    @VisibleForTesting
    static final String SESSION_LOG_PATH =
        TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH + "/termux-x11-session.log";

    /**
     * Exported by the session's shell as its own pid, and so found in {@code /proc/<pid>/environ}
     * of the desktop it becomes: what tells our session from a stranger that reused the pid.
     */
    @VisibleForTesting
    static final String SESSION_MARKER_VAR = "TERMUX_X11_SESSION_PID";

    /**
     * Exported by the session's shell beside {@link #SESSION_MARKER_VAR}: the catalogue id of the
     * desktop it becomes ({@link DesktopCatalogue.Desktop#id}), when it is one. Remove reads it to
     * stop the running desktop only when that desktop is the one going.
     */
    @VisibleForTesting
    static final String SESSION_DESKTOP_VAR = "TERMUX_X11_SESSION_DESKTOP";

    /**
     * Starts a session bus for the desktop, without {@code --exit-with-session}: nobody owned that
     * one, and the services it activated outlived the desktop (#391). It is started after
     * {@link #SESSION_END_BLOCK} exported the session's marker, so the bus carries it, and so does
     * every service it activates (dbus-daemon hands its own environment on), including xfconfd,
     * which daemonises to init: the sweep ends them all with the session.
     */
    @VisibleForTesting
    static final String OWN_BUS_BLOCK =
        "eval \"$(dbus-launch --sh-syntax)\"\n"
        + "export DBUS_SESSION_BUS_ADDRESS\n";

    /**
     * Hands the session's display variables to the bus the desktop uses, whichever it is: a bus
     * hands its own environment to the services it activates, not the script's, so the display's
     * fcitx5 bus (started before the pin, and used when the desktop starts none) activated
     * xfce4-notifyd with no DISPLAY, and libwayland fell back to the host's {@code wayland-0}.
     * Only a session body (X11 desktops, pinned to X11) writes it; Wayland apps on the shared
     * apps bus never see it.
     */
    @VisibleForTesting
    static final String ACTIVATION_ENV_BLOCK =
        "if [ -n \"$DBUS_SESSION_BUS_ADDRESS\" ] && command -v dbus-update-activation-environment"
        + " > /dev/null 2>&1; then\n"
        + "dbus-update-activation-environment DISPLAY WAYLAND_DISPLAY GDK_BACKEND QT_QPA_PLATFORM"
        + " SDL_VIDEODRIVER MOZ_ENABLE_WAYLAND XDG_RUNTIME_DIR 2> /dev/null\n"
        + "fi\n";

    /**
     * The watcher's wait for the desktop's shell to end, inside {@link #SESSION_END_BLOCK} and
     * {@code WaylandDesktopServer.startBlock}.
     */
    public static final String SESSION_END_WAIT =
        "tail --pid=$$ -f /dev/null 2>/dev/null\n"
        + "while kill -0 $$ 2>/dev/null; do sleep 1; done\n";

    /**
     * Ends everything a desktop leaves behind once the desktop itself is gone, in the desktop's own
     * world (the prefix, or inside a container's login, where {@code $$} is the shell the desktop
     * replaces). It exports the session's marker as that shell's pid, so every process of the
     * session carries it (on the prefix path it is already that value); a watcher waits for the
     * desktop to go and then ends every process whose environment holds the marker, wherever it
     * was reparented: the panel, xfconfd, the session's bus. Asked first, killed two seconds later.
     * The watcher skips itself by its own pid ({@code $PPID} of a shell it execs). {@code 2>/dev/null}
     * comes before the {@code environ} redirection, so another user's unreadable entry does not
     * write a line to the session log. Shell, {@code tr} and {@code grep} only, so it runs the same
     * in a container. The wait is one {@code tail --pid} where tail has it (GNU's: the prefix and
     * most containers), which costs nothing while the desktop runs; a tail without it (busybox)
     * fails at once and the loop behind it waits instead, starting a {@code sleep} every second,
     * which was the busiest process of an idle desktop on pong (about 20 ms of CPU a second).
     */
    @VisibleForTesting
    static final String SESSION_END_BLOCK =
        "export " + SESSION_MARKER_VAR + "=$$\n"
        + "(tl_me=$(exec sh -c 'echo \"$PPID\"')\n"
        + SESSION_END_WAIT
        + "for tl_sig in TERM KILL; do\n"
        + "for d in /proc/[0-9]*; do\n"
        + "[ \"${d#/proc/}\" = \"$tl_me\" ] && continue\n"
        + "tr '\\0' '\\n' 2>/dev/null < \"$d/environ\" | grep -qx \"" + SESSION_MARKER_VAR
        + "=$$\" && kill -\"$tl_sig\" \"${d#/proc/}\" 2>/dev/null\n"
        + "done\n"
        + "[ \"$tl_sig\" = KILL ] || sleep 2\n"
        + "done) &\n";

    /**
     * The inherited session bus a desktop drops first (#391): the launcher's own, handed to every
     * shell and app for media controls, which a desktop must not activate its services on, and
     * the variable that hands it to a container's login. The display's fcitx5 bus may still be
     * given afterwards ({@link #inputMethodBlock}); otherwise the desktop starts its own.
     */
    @VisibleForTesting
    static final String DROP_INHERITED_BUS = "unset DBUS_SESSION_BUS_ADDRESS DBUS_SESSION_BUS_PID"
        + " DBUS_SESSION_BUS_WINDOWID " + com.termux.app.sound.LauncherSound.DISTRO_BUS_VARIABLE + "\n";

    /**
     * The desktops known to start no session bus of their own, by the program their {@code Exec}
     * names. XFCE's start script adds one only on its Wayland path, so on X11 it comes up without
     * a bus and does not come up at all — which is why termux-x11's own README spells the wrapper
     * out by hand. This is an allowlist and never a blanket: {@code startlxqt} and
     * {@code mate-session} both launch a bus themselves when there is none, and a second one
     * handed to them is a second bus, not a spare.
     */
    private static final List<String> NO_BUS_OF_THEIR_OWN =
        java.util.Collections.unmodifiableList(Arrays.asList("startxfce4", "xfce4-session"));

    /** What the runner needs from the activity. */
    public interface Host {
        boolean isDisplayRunning();
        void startDisplay();
        /**
         * Run a shell script as a background task in the prefix. Returns whether the task actually
         * started; when it did, {@code onExit} is called exactly once, later, on the main thread,
         * with the process's exit code — pushed across from wherever the host already learns it
         * with a genuine happens-before edge over the thread that set it, never left to be polled
         * from a bare field afterwards.
         */
        boolean runScript(@NonNull String script, @NonNull ScriptExitListener onExit);
        /**
         * {@link #runScript(String, ScriptExitListener)}, also telling {@code onPid} the started
         * process's pid when it is known (main thread, before this returns).
         */
        default boolean runScript(@NonNull String script, @NonNull ScriptExitListener onExit,
                                  @Nullable java.util.function.IntConsumer onPid) {
            return runScript(script, onExit);
        }
        /**
         * Open the display window, or bring it up if it is open: on the row, and the wall on it.
         * The display may not be running yet; {@link #startDisplay} starts it.
         */
        void showDisplayWindow();
        /**
         * Bring the display window of {@code app} to the front if it has one open. Answers whether
         * there was one; the tap then needs nothing started.
         */
        boolean raiseWindowFor(@NonNull LinuxAppCatalog.LinuxApp app);
        void showNotice(@NonNull String message);
        /**
         * Ask the user {@code message} — one plain sentence, already built — before a second
         * desktop takes the display from the one running. {@code onYes} runs on the main thread,
         * and only if they say yes; saying no is simply the end of it.
         */
        void askBeforeReplacingSession(@NonNull String message, @NonNull Runnable onYes);    }

    /** Told a background script task's exit code, on the main thread, once it has one. */
    public interface ScriptExitListener {
        void onExit(int exitCode);
    }

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "x11-linux-app");
        thread.setDaemon(true);
        return thread;
    });

    /**
     * The one runner of this process, shared by every activity instance in turn. What it keeps —
     * the desktop on the display, the watches on launches still settling, the window manager it
     * owes the display when a desktop ends — is about processes {@code TermuxService} runs, which
     * outlive any activity. An activity relaunched for a configuration change (a new wallpaper's
     * Material You colours) only lends it a new {@link Host}; nothing it started is stopped,
     * restarted or forgotten on the way.
     */
    @Nullable private static X11LinuxAppRunner sShared;

    /** The process's runner, built the first time it is asked for. Main thread only. */
    @NonNull
    public static X11LinuxAppRunner shared(@NonNull Context context) {
        if (sShared == null) {
            sShared = new X11LinuxAppRunner(context, null, false);
            // Apps the Linux windows host runs for an earlier launcher process (a desktop above all).
            WaylandAppRunner.shared(context).setSurvivorListener(sShared.survivorListener);
            WaylandAppRunner.shared(context).setDesktopWindowListener(
                sShared::waylandDesktopWindowClosed);
        }
        return sShared;
    }

    @VisibleForTesting
    static void resetSharedForTest() {
        sShared = null;
    }

    /** A script asked for while no activity was there to run it. */
    private static final class QueuedScript {
        @NonNull final String script;
        @NonNull final ScriptExitListener onExit;

        QueuedScript(@NonNull String script, @NonNull ScriptExitListener onExit) {
            this.script = script;
            this.onExit = onExit;
        }
    }

    @NonNull private final Context context;
    /** The activity lending its shell and its screen; null between one activity and the next. */
    @Nullable private Host host;
    /**
     * Scripts this runner owed while it had no host — the window manager coming back after a
     * desktop ended mid-relaunch, say. Run, in order, once a host can run them.
     */
    @NonNull private final List<QueuedScript> queued = new java.util.ArrayList<>();
    @NonNull private final Handler handler = new Handler(Looper.getMainLooper());
    @NonNull private final X11ElectronSandboxStore sandboxStore;
    @NonNull private final X11AppSettingsStore appSettings;
    @NonNull private final X11GpuProfileStore profileStore;
    @NonNull private final GraphicsGuard guard;
    @Nullable private LinuxAppCatalog.LinuxApp pending;
    /** The desktop holding the display, from the moment its script starts until it exits. */
    @Nullable private LinuxAppCatalog.LinuxApp runningSession;
    /** Mirrors {@link #runningSession} != null for readers off the main thread (the front-window touch lookup). */
    private static volatile boolean sDesktopRunning;

    /** Whether a desktop session is running on the display: per-app settings stay out of it. */
    public static boolean isDesktopRunning() {
        return sDesktopRunning;
    }

    /** The app id of the running desktop, for readers off the main thread; null when none runs. */
    @Nullable private static volatile String sRunningDesktopId;

    /** Whether the desktop running is the one with app id {@code appId}. */
    public static boolean isDesktopRunning(@NonNull String appId) {
        return appId.equals(sRunningDesktopId);
    }

    /**
     * Sets the running desktop, and when that changes whether one runs, tells the display to
     * re-read its preferences: the per-app touch mode applies again the moment the desktop ends.
     */
    private void setRunningSession(@Nullable LinuxAppCatalog.LinuxApp app) {
        runningSession = app;
        sRunningDesktopId = app == null ? null : app.id;
        boolean running = app != null;
        if (running == sDesktopRunning) return;
        sDesktopRunning = running;
        try {
            android.content.Intent intent = new android.content.Intent(
                com.termux.x11.LoriePreferences.ACTION_PREFERENCES_CHANGED);
            intent.putExtra("key", "x11_desktop_session");
            intent.setPackage(context.getPackageName());
            context.sendBroadcast(intent);
        } catch (RuntimeException ignored) {
            // No broadcast, no refresh until the next window change; never a failed launch.
        }
    }
    /** The desktop waiting for {@link #runningSession} to be stopped so it can have the display. */
    @Nullable private LinuxAppCatalog.LinuxApp takeOver;
    /** Whether this server start has already been looked at for a missing window manager. */
    private boolean bareStartChecked;
    private final Runnable giveUp = this::giveUp;

    private void giveUp() {
        if (pending == null) return;
        pending = null;
        notice(context.getString(com.termux.R.string.termux_x11_app_display_failed));
    }

    public X11LinuxAppRunner(@NonNull Context context, @NonNull Host host) {
        this(context, host, false);
    }

    private X11LinuxAppRunner(@NonNull Context context, @Nullable Host host, boolean unused) {
        this.context = context.getApplicationContext();
        this.host = host;
        this.sandboxStore = new X11ElectronSandboxStore(this.context);
        this.appSettings = new X11AppSettingsStore(this.context);
        this.profileStore = new X11GpuProfileStore(this.context);
        this.guard = GraphicsGuard.get(this.context);
    }

    /**
     * An activity lends its shell and screen to this runner. A later activity simply takes over
     * from an earlier one — two can overlap for a moment while one is being replaced — and
     * anything owed while there was none is run now if this one can run it.
     */
    public void attach(@NonNull Host host) {
        this.host = host;
        runQueued();
    }

    /**
     * {@code host}'s activity is going. Only its own loan ends: the runner keeps everything it
     * knows, because the processes it describes keep running, and a destroy — a configuration
     * relaunch above all — must never stop, restart or orphan any of them. A host that has
     * already been replaced changes nothing.
     */
    public void detach(@NonNull Host host) {
        if (this.host != host) return;
        this.host = null;
    }

    /**
     * The host can run scripts now — its service connected after it attached. Runs what was owed
     * while it could not.
     */
    public void onHostReady() {
        runQueued();
    }

    /** Whether an activity currently lends this runner its shell and screen. */
    @VisibleForTesting
    boolean hasHost() {
        return host != null;
    }

    private void runQueued() {
        Host current = host;
        while (current != null && !queued.isEmpty()) {
            QueuedScript next = queued.get(0);
            // The service is not bound yet: keep the rest for onHostReady.
            if (!current.runScript(next.script, next.onExit)) return;
            queued.remove(0);
        }
    }

    /**
     * Runs {@code script} through the host. With no host — between one activity and the next —
     * the script waits for the next one and counts as started: what asks for a script while
     * detached is always something already under way (a desktop ending, a retry, a safety net),
     * never a tap waiting on an answer.
     */
    private boolean runScript(@NonNull String script, @NonNull ScriptExitListener onExit) {
        return runScript(script, onExit, null);
    }

    private boolean runScript(@NonNull String script, @NonNull ScriptExitListener onExit,
                              @Nullable java.util.function.IntConsumer onPid) {
        Host current = host;
        if (current == null) {
            Logger.logInfo(LOG_TAG, "No activity to run a script in; it runs when one comes");
            queued.add(new QueuedScript(script, onExit));
            return true;
        }
        return current.runScript(script, onExit, onPid);
    }

    /** Tells the user {@code message}, when there is an activity to tell it in. */
    private void notice(@NonNull String message) {
        Host current = host;
        if (current != null) current.showNotice(message);
        else Logger.logInfo(LOG_TAG, "Notice with no activity to show it: " + message);
    }

    /**
     * The drawer tapped {@code app}, or launcherctl asked for it. Always continues on the main
     * thread: the host shows the display window and reads the controller, both of which are the
     * activity's, and the API server calls in from a worker.
     */
    public void run(@NonNull LinuxAppCatalog.LinuxApp app) {
        run(app, false);
    }

    /** {@link #run(LinuxAppCatalog.LinuxApp)}; {@code newWindow} starts another copy though a window is open. */
    public void run(@NonNull LinuxAppCatalog.LinuxApp app, boolean newWindow) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post(() -> run(app, newWindow));
            return;
        }
        Host current = host;
        if (current == null) {
            // Only an activity asks, through its own hook, so this is a race with its going.
            Logger.logWarn(LOG_TAG, "No activity to run " + app.id + " from; nothing was started");
            return;
        }
        offerPieces(app, LinuxDisplayBackend.X11);
        // D2: a desktop takes the whole display, so a second one asks first. Two desktops on one
        // display is nothing X or the desktops themselves refuse — it just leaves two panels and
        // two settings daemons fighting over the same screen — so this is the only thing standing
        // between the user and that mess.
        if (app.session && runningSession != null) {
            if (runningSession.id.equals(app.id)) {
                // Already the desktop on the display: the tap only has to show it.
                current.showDisplayWindow();
                return;
            }
            String message = context.getString(com.termux.R.string.termux_x11_session_replace,
                runningSession.name, app.name);
            current.askBeforeReplacingSession(message, () -> replaceSession(app));
            return;
        }
        // Nothing to switch on: the display window opens, and the display starts below if it is
        // not running (ADR 0008).
        current.showDisplayWindow();
        if (current.isDisplayRunning()) {
            // A second tap on an app that already has a window brings it forward; another copy
            // would only be one more window to lose.
            if (!newWindow && !app.session && current.raiseWindowFor(app)) return;
            launch(app, false);
            return;
        }
        // The server needs a moment; the app runs when the controller says the display is up.
        pending = app;
        handler.removeCallbacks(giveUp);
        handler.postDelayed(giveUp, START_TIMEOUT_MS);
        current.startDisplay();
    }

    /** The controller's running state changed. */
    public void onDisplayRunningChanged(boolean running) {
        if (!running) {
            bareStartChecked = false;
            endDesktopWithDisplay();
            return;
        }
        if (pending == null) {
            manageBareDisplay();
            startWithOnce(false);
            return;
        }
        LinuxAppCatalog.LinuxApp app = pending;
        pending = null;
        handler.removeCallbacks(giveUp);
        // The display is up because this runner just asked for it: the manager it starts may not
        // be there yet, and a desktop must wait for it rather than race it.
        launch(app, true);
        startWithOnce(app.session);
    }

    /**
     * A desktop dies with the display it ran on, and its script's exit may never be reported (a
     * daemon it left behind can hold the script's output open). The bookkeeping ends here: the
     * desktop is no longer the running one, and the pid file it left names nothing. The user
     * stopped the display, so this is not a kill to tell them about. The script's own exit, if it
     * comes later, is stale and {@link #onSessionExited} ignores it.
     */
    private void endDesktopWithDisplay() {
        if (runningSession == null) return;
        Logger.logInfo(LOG_TAG, "Display stopped; " + runningSession.id + " ended with it");
        setRunningSession(null);
        takeOver = null;
        EXECUTOR.execute(() -> new java.io.File(SESSION_PID_PATH).delete());
    }

    /**
     * The server last handled by {@link #startWithOnce}, for when the marker file cannot be read
     * back. Main thread and the worker, so volatile.
     */
    @Nullable private volatile String startWithServer;

    /**
     * #166: the display's Start with choice, run once per server start whatever brought the
     * display up ({@link DisplayStartWith}). The choice, the server and the marker are all file
     * work, so they are read on the worker; the launch goes through the same paths a drawer tap
     * takes. {@code desktopArriving}: the tap that started the display was itself a desktop.
     */
    private void startWithOnce(boolean desktopArriving) {
        boolean desktopOnDisplay = desktopArriving || runningSession != null || takeOver != null;
        EXECUTOR.execute(() -> {
            TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(context);
            if (preferences == null) return;
            DisplayStartWith.Choice choice = DisplayStartWith.parse(preferences.getX11StartWith(),
                preferences.getX11StartWithCommand());
            if (choice.kind == DisplayStartWith.Kind.NOTHING) return;
            String server = X11ServerProcesses.runningServerIdentity(context.getPackageName());
            String marked = DisplayStartWith.readMarker();
            if (marked == null) marked = startWithServer;
            DisplayStartWith.Decision decision =
                DisplayStartWith.decide(choice, server, marked, desktopOnDisplay);
            if (decision.mark && server != null) {
                startWithServer = server;
                DisplayStartWith.writeMarker(server);
            }
            if (decision.action == DisplayStartWith.Action.START_DESKTOP) {
                ProotDistro.Container container =
                    ProotDistro.byName(ProotDistro.installed(), choice.distro);
                if (container == null || !DisplayStartWith.hasXfce(container)) {
                    String label = DisplayStartWith.distroLabel(choice.distro);
                    handler.post(() -> notice(context.getString(
                        com.termux.R.string.termux_x11_start_with_desktop_missing, label)));
                    return;
                }
                LinuxAppCatalog.LinuxApp desktop = DisplayStartWith.desktopApp(container);
                handler.post(() -> {
                    // A drawer tap may have put a desktop on the display in the meantime.
                    if (runningSession != null || takeOver != null) return;
                    Logger.logInfo(LOG_TAG, "Starting " + desktop.id + " with the display");
                    launch(desktop, true);
                });
            } else if (decision.action == DisplayStartWith.Action.START_COMMAND) {
                LinuxAppCatalog.LinuxApp command = DisplayStartWith.commandApp(choice.command);
                GpuChoice gpu = guard.inUse(X11GpuProbe.probe(context));
                GraphicsGuard.Use use = guard.begin(gpu.profile);
                String script = gpuServerBlock(gpu.server)
                    + script(command, X11DisplayHostController.displayName(),
                        X11AppLaunchEnv.forDisplay(LinuxDisplayBackend.X11, gpu.env));
                handler.post(() -> runStartCommand(script, use));
            }
        });
    }

    /**
     * Runs the Start with command once. A command that fails within {@link #QUICK_FAIL_MS} is
     * reported; nothing is retried, since the user's command is not D7's Electron crash.
     */
    private void runStartCommand(@NonNull String script, @Nullable GraphicsGuard.Use use) {
        com.termux.app.sound.LauncherSound.get(context).onNeed();
        long started = android.os.SystemClock.elapsedRealtime();
        Logger.logInfo(LOG_TAG, "Running the display's start command");
        boolean ran = runScript(script, exitCode -> {
            Logger.logInfo(LOG_TAG, "The display's start command exited with " + exitCode);
            if (use != null) use.ended();
            boolean quick = android.os.SystemClock.elapsedRealtime() - started < QUICK_FAIL_MS;
            if (exitCode != 0 && quick) {
                notice(context.getString(com.termux.R.string.termux_x11_start_with_failed));
            }
        });
        if (ran) return;
        if (use != null) use.ended();
        notice(context.getString(com.termux.R.string.termux_x11_start_with_failed));
    }

    /**
     * A display the user started from a shell, upstream's way, has no window manager: nothing
     * passed it {@code -xstartup}. Give it the configured one, once per server start. The wait
     * lets a desktop started some other way take the screen first; a manager that finds the
     * screen taken exits, and {@link #windowManagerScript} leaves the pid file alone then.
     */
    private void manageBareDisplay() {
        if (bareStartChecked || runningSession != null) return;
        bareStartChecked = true;
        EXECUTOR.execute(() -> {
            if (!X11ServerProcesses.anyWithoutSession(context.getPackageName())) return;
            String startWm = X11WindowManager.startCommand(configuredWindowManager());
            if (startWm == null) return;
            String pidFile = ProotDistro.singleQuote(X11WindowManager.WM_PID_PATH);
            // A manager of ours that is already running means there is nothing to do.
            String script = "wm=$(cat " + pidFile + " 2>/dev/null)\n"
                + "[ -n \"$wm\" ] && kill -0 \"$wm\" 2>/dev/null && exit 0\n"
                + "sleep 5\n"
                + windowManagerScript(startWm, X11DisplayHostController.displayName());
            handler.post(() -> {
                Logger.logInfo(LOG_TAG, "Starting the window manager on a display started from a shell");
                runScript(script, ignored -> { });
            });
        });
    }

    /**
     * D2, after the user said yes: stop the desktop that has the display, and give it to
     * {@code app} once it is actually gone. The stop script does the waiting — it is the one that
     * can see the process — so this simply runs {@code app} when that script comes back.
     *
     * <p>The stopped desktop's own script will report its exit too, whenever the host gets around
     * to it. Either order is safe: {@link #onSessionExited} only ever acts for the desktop that is
     * still the running one, and while a take-over is in flight it leaves the window manager off,
     * because the desktop arriving next wants the display to itself just as much.
     */
    private void replaceSession(@NonNull LinuxAppCatalog.LinuxApp app) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post(() -> replaceSession(app));
            return;
        }
        if (runningSession == null) {
            runOnChosenDisplay(app);
            return;
        }
        Logger.logInfo(LOG_TAG, "Stopping " + runningSession.id + " to make room for " + app.id);
        takeOver = app;
        boolean started = runScript(stopSessionScript(), exitCode -> {
            LinuxAppCatalog.LinuxApp next = takeOver;
            takeOver = null;
            setRunningSession(null);
            if (next != null) runOnChosenDisplay(next);
        });
        if (started) return;
        takeOver = null;
        notice(context.getString(com.termux.R.string.termux_x11_session_failed));
    }

    /** {@code app} on the display Settings chooses: Wayland Display's window, else X11 Display. */
    private void runOnChosenDisplay(@NonNull LinuxAppCatalog.LinuxApp app) {
        if (!runUnderWayland(app)) run(app);
    }

    /**
     * A desktop's script has exited: the display is its own again. Anything but the desktop that
     * is still the running one is stale — a take-over has already moved on from it — and says
     * nothing about what is on the display now.
     */
    private void onSessionExited(@NonNull LinuxAppCatalog.LinuxApp app, int exitCode,
                                 @Nullable String windowManagerRestart) {
        if (runningSession != app) return;
        setRunningSession(null);
        waylandDesktopDisplay = WaylandDesktopServer.NO_DISPLAY;
        if (X11AppSettingsStore.sScaleListener == scaleListener) X11AppSettingsStore.sScaleListener = null;
        Logger.logInfo(LOG_TAG, "Desktop " + app.id + " ended with " + exitCode);
        // Killed by Android's process limit, most likely, unless a take-over's stop sent it.
        com.termux.app.processlimit.ProcessLimitNotice.get(context).onChildKilled(
            com.termux.app.processlimit.ProcessLimitPolicy.isKillExit(exitCode), takeOver != null);
        // D1: the manager that stood down comes back — unless another desktop is on its way in,
        // which would only have to stand it down again.
        if (windowManagerRestart == null || takeOver != null) return;
        runScript(windowManagerRestart, ignored -> { });
    }

    /**
     * Builds and runs the app's script. Decides from the remembered store (off the main thread,
     * alongside the GPU probe, so a remembered app costs no more than an ordinary one) whether the
     * first attempt already needs the flag.
     */
    private void launch(@NonNull LinuxAppCatalog.LinuxApp app, boolean displayJustStarted) {
        offerPieces(app, LinuxDisplayBackend.X11);
        // A Linux app is a first need for sound: the launcher's server starts if it has not, and
        // the app's task is handed its address like every shell (LauncherSound).
        com.termux.app.sound.LauncherSound sound = com.termux.app.sound.LauncherSound.get(context);
        sound.onNeed();
        // The probe may build a GL context the first time; off the main thread, then back.
        EXECUTOR.execute(() -> {
            // A distro reaches the server over loopback with the cookie, through a drop-in of its
            // own, written before the login that reads it.
            sound.prepareContainer(app.container);
            // A desktop is never the Electron crash D7 remembers, and --no-sandbox is a flag no
            // desktop has ever heard of, so the whole retry stays out of a session's way.
            boolean noSandbox = !app.session && shouldStartWithNoSandbox(app);
            String display = X11DisplayHostController.displayName();
            // The app's own graphics and scale (a desktop has no scale; its graphics are its own pick or the display's).
            GpuChoice gpu = appGraphics(app);
            GraphicsGuard.Use use = guard.begin(gpu.profile);
            // This launch is X11 Display's (runUnderWayland answered no): kept off Wayland.
            List<String> env = X11AppLaunchEnv.forDisplay(LinuxDisplayBackend.X11, appEnv(app, gpu));
            // Reading the setting and looking for the binary are both file work, so they happen
            // here beside the probe rather than on the main thread when the desktop ends.
            String configured = app.session || displayJustStarted ? configuredWindowManager() : "";
            String stopWm = app.session
                ? X11WindowManager.stopCommand(X11WindowManager.command(configured),
                    displayJustStarted)
                : null;
            String startWm = app.session ? X11WindowManager.startCommand(configured) : null;
            // An app whose tap started the display waits for the manager the server is about to
            // start, or its window maps unmanaged and keeps its own size.
            String awaitWm = !app.session && displayJustStarted
                && X11WindowManager.command(configured) != null
                ? X11WindowManager.awaitCommand(X11WindowManager.AWAIT_MANAGER_FOR_APP_TRIES)
                : null;
            // A virgl profile's server first: without it, GALLIUM_DRIVER=virpipe has nothing to
            // talk to. A retry finds it already running.
            String script = gpuServerBlock(gpu.server) + (app.session
                ? sessionScript(app, display, env, stopWm)
                : script(app, display, env, noSandbox, awaitWm));
            String restart = startWm == null ? null : windowManagerScript(startWm, display);
            handler.post(() -> {
                Logger.logInfo(LOG_TAG, "Running " + app.id + " on the display"
                    + (app.session ? " as a desktop" : "")
                    + (noSandbox ? " with --no-sandbox" : "")
                    + " with graphics " + (gpu.profile == null ? "default" : gpu.profile.id));
                if (gpu.fellBack) {
                    notice(context.getString(com.termux.R.string.termux_x11_gpu_pick_missing));
                }
                runAndWatch(app, script, noSandbox, display, env, restart, null, null, null, use);
            });
        });
    }

    private static boolean inContainer(@NonNull LinuxAppCatalog.LinuxApp app) {
        return !app.container.name.isEmpty();
    }

    /** The graphics {@code app} is launched with. Worker thread: the probe may build a GL context. */
    @NonNull
    private GpuChoice appGraphics(@NonNull LinuxAppCatalog.LinuxApp app) {
        X11GpuProbe.Result gpu = X11GpuProbe.probe(context);
        return appChoice(gpu, app, profileStore.pick(), appSettings.gpuProfile(app.id),
            profileStore.drawsInSoftware(app.id), guard.evidence(gpu));
    }

    /**
     * The decision behind {@link #appGraphics}, pure. An app known to break on virgl
     * ({@link X11VirglBrokenApps}) draws in software there, unless its own Graphics row names a
     * profile: that choice is the user's. The user's stored list is never written.
     */
    @NonNull
    static GpuChoice appChoice(@NonNull X11GpuProbe.Result probe, @NonNull LinuxAppCatalog.LinuxApp app,
                               @NonNull String displayPick, @Nullable String ownProfile,
                               boolean userSoftware, @NonNull GraphicsEvidence evidence) {
        boolean container = inContainer(app);
        String pick = X11AppLaunchEnv.gpuPick(app.session, container, displayPick, ownProfile);
        boolean software = X11AppLaunchEnv.drawsInSoftware(app.session, container, userSoftware);
        GpuChoice choice = installedEnv(probe, pick, software, evidence);
        if (!software && !app.session && !X11AppSettings.isGpuProfile(ownProfile)
                && X11VirglBrokenApps.drawsInSoftware(app.desktopFile, choice.profile)) {
            return installedEnv(probe, pick, true, evidence);
        }
        return choice;
    }

    /** {@code gpu}'s exports, then {@code app}'s scale lines: what an app's script exports. */
    @NonNull
    private List<String> appEnv(@NonNull LinuxAppCatalog.LinuxApp app, @NonNull GpuChoice gpu) {
        return appEnv(app, gpu, true);
    }

    /**
     * {@code gpu}'s exports, and {@code app}'s scale lines when {@code toolkitScale}. Under Wayland
     * Display the app's Scale is its window's scale (LinuxWindowsController), so the toolkit
     * variables are left out: on top of it they would scale the app twice.
     */
    @NonNull
    private List<String> appEnv(@NonNull LinuxAppCatalog.LinuxApp app, @NonNull GpuChoice gpu,
                                boolean toolkitScale) {
        List<String> env = new java.util.ArrayList<>(gpu.env);
        if (toolkitScale) env.addAll(X11AppLaunchEnv.scaleLines(app.session, appSettings.scale(app.id)));
        return env;
    }

    /**
     * A drawer tap that {@link LinuxDisplayBackend#forApp} sends to Wayland Display: {@code app} opens in its own window on
     * the Linux windows screen, and no Display page or X server is involved. Answers false when the
     * tap stays with X11 Display ({@link #run}): the choice is X11 Display, or {@code app} is a
     * whole desktop in a proot-distro container ({@link LinuxDisplayBackend#forApp}); an app in a
     * container opens as a window too, rendering in software inside it. A whole desktop opens as one window in an X server of
     * its own ({@link #launchDesktopOnWayland}). Main thread.
     */
    public boolean runUnderWayland(@NonNull LinuxAppCatalog.LinuxApp app) {
        return runUnderWayland(app, false);
    }

    /** {@link #runUnderWayland(LinuxAppCatalog.LinuxApp)}; {@code newWindow} never goes to an open window instead. */
    public boolean runUnderWayland(@NonNull LinuxAppCatalog.LinuxApp app, boolean newWindow) {
        LinuxDisplayBackend backend = LinuxDisplayBackend.forApp(WaylandSupport.available(),
            LinuxDisplayBackend.current(context), appSettings.display(app.id), app.session,
            isWaylandDesktop(app), app.container.kind == ProotDistro.Container.Kind.DISTRO);
        if (backend != LinuxDisplayBackend.WAYLAND) return false;
        // On every open, not only a start: a desktop that is already running (one that outlived
        // the launcher's process, too) is gone to without a launch.
        offerPieces(app, LinuxDisplayBackend.WAYLAND);
        // D2 as on X11 Display: one desktop at a time, and a second one asks first. A tap on the
        // running desktop goes on to the launch below, which shows its window.
        if (app.session && runningSession != null && !runningSession.id.equals(app.id)) {
            Host current = host;
            if (current != null) {
                current.askBeforeReplacingSession(context.getString(
                    com.termux.R.string.termux_x11_session_replace, runningSession.name, app.name),
                    () -> replaceSession(app));
            }
            return true;
        }
        WaylandAppRunner.shared(context).launch(new WaylandAppRunner.Launch() {
            @Override
            public void run(@NonNull String waylandDisplay, @Nullable String xDisplay) {
                // The app still launches: a Wayland app needs no X server, and the catalogue
                // cannot say which apps are X11-only.
                if (isWaylandDesktop(app)) {
                    launchWaylandDesktop(app, waylandDisplay);
                    return;
                }
                // A desktop without Xwayland cannot open at all and says so on every tap
                // (launchDesktopOnWayland); an app may still open as a Wayland client.
                if (!app.session && xDisplay == null && WaylandAppRunner.xwaylandBinary() == null) {
                    noticeXwaylandOnce();
                }
                if (app.session) launchDesktopOnWayland(app, waylandDisplay, xDisplay);
                else launchOnWayland(app, waylandDisplay, xDisplay);
            }

            @Override
            public void failed() {
                notice(context.getString(com.termux.R.string.linux_wayland_start_failed));
            }

            @Override
            public String key() {
                // No key: the launch is never matched to a window already open.
                return newWindow ? null : app.id;
            }

            @Override
            public String app() {
                return app.id;
            }

            @Override
            public String name() {
                return app.name;
            }
        });
        return true;
    }

    /**
     * {@link #launch} for Wayland Display, once its host runs: the same graphics, scale, sound and
     * D7 watch as on the X11 Display, with {@code WAYLAND_DISPLAY} added and {@code DISPLAY} the
     * host's Xwayland. No window manager is waited for: the launcher is the window manager.
     */
    private void launchOnWayland(@NonNull LinuxAppCatalog.LinuxApp app, @NonNull String waylandDisplay,
                                 @Nullable String xDisplay) {
        com.termux.app.sound.LauncherSound sound = com.termux.app.sound.LauncherSound.get(context);
        sound.onNeed();
        EXECUTOR.execute(() -> {
            sound.prepareContainer(app.container);
            boolean noSandbox = shouldStartWithNoSandbox(app);
            String display = xDisplay == null ? "" : xDisplay;
            com.termux.app.wayland.LinuxAppX11Route.Route asked = com.termux.app.wayland.LinuxAppX11Route
                .resolve(appSettings.viaX11(app.id), app.exec);
            com.termux.app.wayland.LinuxAppX11Route.Route route = com.termux.app.wayland.LinuxAppX11Route
                .usable(asked, LinuxWindowsEnv.displayNumber(xDisplay));
            if (route != asked) {
                Logger.logInfo(LOG_TAG, app.id + " asked to run through X11 but Xwayland has no display;"
                    + " using the automatic environment");
            }
            // The route's variables beat the entry's own env words, and the flag Electron and Chromium
            // read beats their environment hint (Automatic: unchanged).
            LinuxAppCatalog.LinuxApp launched = app.withExec(
                com.termux.app.wayland.LinuxAppX11Route.forLaunch(app.exec, route));
            if (app.container.kind == ProotDistro.Container.Kind.DISTRO) {
                // An app in a container: the socket's directory is bound in and the login carries
                // the variables; the prefix's graphics stay out (software rendering in the distro).
                ProotDistro.LoginExtras login = new ProotDistro.LoginExtras(
                    com.termux.app.wayland.LinuxWindowsProot.binds(waylandDisplay),
                    com.termux.app.wayland.LinuxWindowsProot.env(waylandDisplay,
                        LinuxWindowsEnv.displayNumber(xDisplay), route));
                List<String> none = java.util.Collections.emptyList();
                String script = script(launched, display, none, noSandbox, null, login);
                handler.post(() -> {
                    Logger.logInfo(LOG_TAG, "Running " + app.id + " under Wayland Display in "
                        + app.container.name + (noSandbox ? " with --no-sandbox" : ""));
                    runAndWatch(launched, script, noSandbox, display, none, null,
                        pid -> WaylandAppRunner.shared(context).processStarted(app.id, pid), login,
                        com.termux.app.wayland.LinuxAppTag.app(app.id));
                });
                return;
            }
            GpuChoice gpu = appGraphics(app);
            GraphicsGuard.Use use = guard.begin(gpu.profile);
            com.termux.app.wayland.MesaWaylandOverlay.Answer mesa = usesMesaOverlay(gpu.profile)
                ? com.termux.app.wayland.MesaWaylandOverlay.check() : null;
            List<String> env = waylandAppEnv(waylandDisplay, xDisplay, gpu.profile,
                appEnv(app, gpu, false), mesa, route);
            // The add-on is a nicety for virgl, a need for Zink: only Zink is told it is missing.
            if (mesa != null && gpu.profile == X11GpuProbe.Profile.TURNIP_ZINK) noticeMesaOnce(mesa);
            String script = gpuServerBlock(gpu.server) + script(launched, display, env, noSandbox, null);
            handler.post(() -> {
                Logger.logInfo(LOG_TAG, "Running " + app.id + " under Wayland Display"
                    + (noSandbox ? " with --no-sandbox" : "")
                    + " with graphics " + (gpu.profile == null ? "default" : gpu.profile.id));
                if (gpu.fellBack) {
                    notice(context.getString(com.termux.R.string.termux_x11_gpu_pick_missing));
                }
                runAndWatch(launched, script, noSandbox, display, env, null,
                    pid -> WaylandAppRunner.shared(context).processStarted(app.id, pid), null,
                    com.termux.app.wayland.LinuxAppTag.app(app.id), use);
            });
        });
    }

    /**
     * A desktop made for Wayland: read from the prefix's Wayland sessions ({@link
     * LinuxAppCatalog.LinuxApp#waylandSession}) or one the desktop catalogue makes for Wayland.
     * It always opens under Wayland Display ({@link LinuxDisplayBackend#forApp}). Pure.
     */
    static boolean isWaylandDesktop(@NonNull LinuxAppCatalog.LinuxApp app) {
        return app.waylandSession || DesktopsPage.isWaylandSession(app.session, app.desktopNames);
    }

    /**
     * A Wayland desktop (sway, labwc), once the host runs: its own command, run with the shell's
     * environment and no wrapper ({@link #waylandDesktopScript}). It becomes one Linux window of
     * the host, which knows it by its launch tag ({@link com.termux.app.wayland.LinuxAppTag#waylandDesktop})
     * and sizes it in real pixels. It is the running desktop for the one-desktop rule, and the
     * same stop script ends it.
     */
    private void launchWaylandDesktop(@NonNull LinuxAppCatalog.LinuxApp app,
                                      @NonNull String waylandDisplay) {
        // Already running: the launch has shown the Linux windows screen.
        if (runningSession != null && runningSession.id.equals(app.id)) return;
        if (runningSession != null) {
            Logger.logInfo(LOG_TAG, "Not running " + app.id + ": " + runningSession.id
                + " is already running");
            return;
        }
        com.termux.app.sound.LauncherSound.get(context).onNeed();
        EXECUTOR.execute(() -> {
            // It picks no driver for its apps, so Mesa and GTK 4 take what they find: not one that froze the phone.
            String noVulkanDriver = vulkanFroze(guard.froze().keySet()) ? X11GpuProbe.probe(context).noVulkanDriver : null;
            String script = waylandDesktopScript(app, waylandDisplay, noVulkanDriver);
            handler.post(() -> {
                // A second tap meanwhile.
                if (runningSession != null) return;
                Logger.logInfo(LOG_TAG, "Running " + app.id + " under Wayland Display as a Wayland desktop");
                runAndWatch(app, script, false, "", java.util.Collections.emptyList(), null,
                    pid -> WaylandAppRunner.shared(context).processStarted(app.id, pid), null,
                    com.termux.app.wayland.LinuxAppTag.waylandDesktop(app.id));
            });
        });
    }

    /**
     * The shell line that runs a Wayland desktop: the shell's own runtime folder default
     * ({@link RuntimeFolderProfile#prefixLaunchBlock}), the launcher's socket as
     * {@code WAYLAND_DISPLAY} (the desktop opens as its window and gives its own apps a socket of
     * its own), the pid written down with the session marker so {@link #stopSessionScript} can
     * end it, and then the desktop's own command in place of the shell. {@code noVulkanDriver}
     * ({@link X11GpuProbe.Result#noVulkanDriver}) is exported too unless null. Pure.
     */
    @NonNull
    static String waylandDesktopScript(@NonNull LinuxAppCatalog.LinuxApp app,
                                       @NonNull String waylandDisplay, @Nullable String noVulkanDriver) {
        return RuntimeFolderProfile.prefixLaunchBlock()
            + "export WAYLAND_DISPLAY=" + ProotDistro.singleQuote(waylandDisplay) + "\n"
            + wlrootsDefaults(app)
            + (noVulkanDriver == null ? "" : exportLine(noVulkanDriver))
            + "cd \"$HOME\"\n"
            + "mkdir -p " + ProotDistro.singleQuote(TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH) + "\n"
            + "export " + SESSION_MARKER_VAR + "=$$\n"
            + sessionDesktopLine(app)
            + "echo $$ > " + ProotDistro.singleQuote(SESSION_PID_PATH) + "\n"
            + "exec " + app.command() + "\n";
    }

    /** The Wayland desktops built on wlroots, by the program their {@code Exec} names. */
    private static final List<String> WLROOTS_DESKTOPS = Arrays.asList("sway", "labwc");

    /**
     * Renderer and allocator defaults for a wlroots desktop nested in the host's window: the
     * phone has no DRM node, so wlroots' GL renderer fails with "failed to create gbm device".
     * Pixman and shm draw into the host's window. {@code WLR_BACKENDS} is not set: with
     * {@code WAYLAND_DISPLAY} naming the host's socket wlroots picks its Wayland backend. The
     * shell's own value wins ({@code ${VAR:=default}}). Empty for any other desktop. Pure.
     */
    @VisibleForTesting
    @NonNull
    static String wlrootsDefaults(@NonNull LinuxAppCatalog.LinuxApp app) {
        String binary = LinuxAppCatalog.execBinary(app.exec);
        binary = binary.substring(binary.lastIndexOf('/') + 1);
        if (!WLROOTS_DESKTOPS.contains(binary)) return "";
        return ": \"${WLR_RENDERER:=pixman}\" \"${WLR_ALLOCATOR:=shm}\"\n"
            + "export WLR_RENDERER WLR_ALLOCATOR\n";
    }

    /**
     * The last window of the Wayland desktop {@code key} closed: the desktop ends with it. When
     * the desktop ended first this finds nothing to stop. Main thread.
     */
    private void waylandDesktopWindowClosed(@NonNull String key) {
        if (runningSession == null || !runningSession.id.equals(key) || takeOver != null) return;
        Logger.logInfo(LOG_TAG, "The window of " + key + " closed; ending the desktop");
        runScript(stopSessionScript(), ignored -> { });
    }

    /**
     * A whole desktop under Wayland Display, once the host runs: its session script as on X11
     * Display (environment, bus, pid file, log, the same graphics), with no window manager of
     * ours to stand down, and its own rootful X server started first ({@link WaylandDesktopServer}).
     * The desktop is one window; nothing inside it is told about the Wayland socket.
     */
    private void launchDesktopOnWayland(@NonNull LinuxAppCatalog.LinuxApp app,
                                        @NonNull String waylandDisplay, @Nullable String xDisplay) {
        // Already running: the launch has shown the Linux windows screen, which is all a second
        // tap asks for.
        if (runningSession != null && runningSession.id.equals(app.id)) return;
        com.termux.app.sound.LauncherSound sound = com.termux.app.sound.LauncherSound.get(context);
        sound.onNeed();
        EXECUTOR.execute(() -> {
            sound.prepareContainer(app.container);
            String xwayland = WaylandDesktopServer.xwaylandBinary();
            int number = xwayland == null ? WaylandDesktopServer.NO_DISPLAY
                : WaylandDesktopServer.pickDisplay(WaylandDesktopServer.takenDisplays(),
                    LinuxWindowsEnv.displayNumber(xDisplay));
            if (xwayland == null || number == WaylandDesktopServer.NO_DISPLAY) {
                Logger.logWarn(LOG_TAG, "No X server for " + app.id + ": "
                    + (xwayland == null ? "no Xwayland" : "no free display number"));
                // No Xwayland is something to install (Linux apps open in changed after set-up),
                // so the notice offers it rather than only saying the desktop failed.
                if (xwayland == null) {
                    handler.post(() -> offerMissing(com.termux.R.string.linux_desktop_xwayland_missing_title,
                        com.termux.R.string.linux_desktop_xwayland_missing_sub,
                        com.termux.R.string.linux_desktop_xwayland_missing_tap_sub,
                        com.termux.R.string.linux_missing_nothing));
                } else {
                    handler.post(() -> notice(context.getString(
                        com.termux.R.string.linux_wayland_desktop_screen_failed)));
                }
                return;
            }
            GpuChoice gpu = appGraphics(app);
            GraphicsGuard.Use use = guard.begin(gpu.profile);
            // The desktop draws at the whole factor at or above its app's Scale (the rail's stop)
            // or the default for the screen's shorter side, and its window shows it scaled down
            // to the stop (WaylandDesktopServer.hostScale).
            android.util.DisplayMetrics metrics = context.getResources().getDisplayMetrics();
            float scale = com.termux.app.wayland.LinuxDisplayScale.windowScale(
                appSettings.scale(app.id), metrics.density,
                Math.min(metrics.widthPixels, metrics.heightPixels));
            List<String> env = new java.util.ArrayList<>(appEnv(app, gpu));
            env.addAll(WaylandDesktopServer.scaleEnv(scale, scaleKind(app)));
            int[] size = WaylandDesktopServer.startSize(context, scale);
            String display = ":" + number;
            String script = gpuServerBlock(gpu.server) + sessionScript(app, display, env, null,
                WaylandDesktopServer.startBlock(xwayland, waylandDisplay, number, size[0], size[1],
                    scale), scale);
            handler.post(() -> {
                // A desktop that got there first while this one was being prepared keeps the
                // screen; the tap that lost the race is dropped rather than starting a second.
                if (runningSession != null) {
                    Logger.logInfo(LOG_TAG, "Not running " + app.id + ": " + runningSession.id
                        + " is already running");
                    if (use != null) use.ended();
                    return;
                }
                Logger.logInfo(LOG_TAG, "Running " + app.id + " under Wayland Display as a desktop on "
                    + display + " at " + size[0] + "x" + size[1] + " scale " + scale
                    + " with graphics " + (gpu.profile == null ? "default" : gpu.profile.id));
                if (gpu.fellBack) {
                    notice(context.getString(com.termux.R.string.termux_x11_gpu_pick_missing));
                }
                waylandDesktopDisplay = number;
                X11AppSettingsStore.sScaleListener = scaleListener;
                runAndWatch(app, script, false, display, env, null,
                    pid -> WaylandAppRunner.shared(context).processStarted(app.id, pid), null,
                    com.termux.app.wayland.LinuxAppTag.desktop(number, app.id), use);
            });
        });
    }

    /**
     * The desktop the Linux windows host runs for an earlier launcher process, by the host's token;
     * null when none is known. Main thread.
     */
    @Nullable private Long survivingDesktopToken;

    /**
     * The host runs an app an earlier launcher process started. A desktop among them is this
     * runner's running desktop again, as if this process had started it: a second tap shows it,
     * its Scale reaches it live, and its end is heard. Apps need nothing here (their windows come
     * back through the host's notes). The catalogue is read on the worker.
     */
    private void survivorRunning(long token, @NonNull String tag) {
        com.termux.app.wayland.LinuxAppTag.Parsed parsed = com.termux.app.wayland.LinuxAppTag.parse(tag);
        if (parsed == null || !parsed.desktop) return;
        if (runningSession != null || (survivingDesktopToken != null && survivingDesktopToken == token)) return;
        EXECUTOR.execute(() -> {
            LinuxAppCatalog.LinuxApp app = LinuxAppCatalog.find(
                LinuxAppCatalog.scan(LinuxAppCatalog.roots()), parsed.key);
            handler.post(() -> adoptDesktop(token, parsed, app));
        });
    }

    private void adoptDesktop(long token, @NonNull com.termux.app.wayland.LinuxAppTag.Parsed parsed,
                              @Nullable LinuxAppCatalog.LinuxApp app) {
        if (app == null || !app.session) {
            Logger.logWarn(LOG_TAG, "The running desktop " + parsed.key + " is not in the catalogue");
            return;
        }
        // Started here meanwhile, or already ended: nothing to take back.
        if (runningSession != null || !survivorTokens.contains(token)) return;
        Logger.logInfo(LOG_TAG, "Desktop " + app.id + " on :" + parsed.display + " is still running");
        survivingDesktopToken = token;
        survivingDesktop = app;
        setRunningSession(app);
        // A Wayland desktop has no X server of its own and no live Scale.
        if (parsed.wayland) return;
        waylandDesktopDisplay = parsed.display;
        X11AppSettingsStore.sScaleListener = scaleListener;
    }

    /** Tokens of the survivors the host reports as running; main thread. */
    @NonNull private final java.util.Set<Long> survivorTokens = new java.util.HashSet<>();

    private final com.termux.app.wayland.WaylandAppRunner.SurvivorListener survivorListener =
        new com.termux.app.wayland.WaylandAppRunner.SurvivorListener() {
            @Override
            public void survivorRunning(long token, @NonNull String tag, int pid) {
                survivorTokens.add(token);
                guard.survivor(token, true);
                X11LinuxAppRunner.this.survivorRunning(token, tag);
            }

            @Override
            public void survivorExited(long token, @NonNull String tag, int exitCode) {
                survivorTokens.remove(token);
                guard.survivor(token, false);
                if (survivingDesktopToken == null || survivingDesktopToken != token) return;
                LinuxAppCatalog.LinuxApp app = survivingDesktop;
                survivingDesktopToken = null;
                survivingDesktop = null;
                // Only while it is still the running desktop (onSessionExited checks).
                if (app != null) onSessionExited(app, exitCode, null);
            }
        };

    /** The desktop {@link #survivingDesktopToken} names; main thread. */
    @Nullable private LinuxAppCatalog.LinuxApp survivingDesktop;

    /** Reaches the running desktop when its app's Scale changes; set while a desktop runs. */
    private final java.util.function.Consumer<String> scaleListener =
        appId -> handler.post(() -> applyScaleToRunningDesktop(appId));

    /**
     * The desktop's Scale was read once, at its start; a new stop reaches an XFCE desktop already
     * running by writing the new factor into it ({@link WaylandDesktopServer#liveScaleScript}),
     * in the desktop's own world, while its window's new configure resizes the root. Anything
     * else keeps its factor until it starts again. Main thread.
     */
    private void applyScaleToRunningDesktop(@NonNull String appId) {
        LinuxAppCatalog.LinuxApp app = runningSession;
        Host current = host;
        if (app == null || current == null || !app.id.equals(appId)
            || waylandDesktopDisplay == WaylandDesktopServer.NO_DISPLAY) return;
        android.util.DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        float scale = com.termux.app.wayland.LinuxDisplayScale.windowScale(
            appSettings.scale(app.id), metrics.density,
            Math.min(metrics.widthPixels, metrics.heightPixels));
        String script = WaylandDesktopServer.liveScaleScript(scaleKind(app), scale, waylandDesktopDisplay);
        if (script.isEmpty()) return;
        Logger.logInfo(LOG_TAG, "Scale " + scale + " to the running " + app.id);
        current.runScript(ProotDistro.loginCommand(app.container, script), exitCode -> { });
    }

    /** The display number of the desktop running under Wayland Display, or -1. Main thread. */
    private int waylandDesktopDisplay = WaylandDesktopServer.NO_DISPLAY;

    private static final java.util.Set<com.termux.app.wayland.MesaWaylandOverlay.State> MESA_NOTICED =
        java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static final java.util.concurrent.atomic.AtomicBoolean XWAYLAND_NOTICED =
        new java.util.concurrent.atomic.AtomicBoolean();

    /** When {@link #offerXwayland} last showed; uptime. Main thread. */
    private long xwaylandOfferedAt = -com.termux.app.notice.AppNoticeItem.Hold.UNDO.ms;

    /**
     * One notice per launcher process when an app opens under Wayland Display with no Xwayland, whether
     * it needs one or not. An app that then fails is told on every open ({@link Watch#resolve}).
     */
    private void noticeXwaylandOnce() {
        if (XWAYLAND_NOTICED.compareAndSet(false, true)) offerXwayland();
    }

    /**
     * X11 apps need Xwayland under Wayland Display: a notice whose tap runs Install what's missing. Notices
     * queue, so one that is still up (the same launch showed it) is not followed by another.
     */
    private void offerXwayland() {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - xwaylandOfferedAt < com.termux.app.notice.AppNoticeItem.Hold.UNDO.ms) return;
        xwaylandOfferedAt = now;
        offerMissing(com.termux.R.string.linux_xwayland_missing_title,
            com.termux.R.string.linux_xwayland_missing_sub, com.termux.R.string.linux_desktop_xwayland_missing_tap_sub,
            com.termux.R.string.linux_missing_nothing);
    }

    /**
     * A notice about a Wayland Display launch whose tap runs Install what's missing for Wayland on
     * the install screen (the app's own Display choice may differ from the global one); when the
     * look finds nothing to install, {@code nothing} says why instead. Only the Termux edition's
     * list holds these pieces, so elsewhere the notice only says what is wrong ({@code sub}).
     */
    private void offerMissing(int title, int sub, int tapSub, int nothing) {
        if (com.termux.app.AppEdition.of(context.getPackageName()) != com.termux.app.AppEdition.TERMUX) {
            com.termux.app.notice.AppNotice.show(context, com.termux.app.notice.AppNoticeItem.Kind.INFO,
                context.getString(title), context.getString(sub), true);
            return;
        }
        LinuxAppsMissingOffer.offer(context, LinuxDisplayBackend.WAYLAND, title, tapSub, nothing);
    }

    /**
     * {@code app} opens on {@code display}: when the phone lacks pieces it would use, a notice offers
     * them, once for each ({@link LinuxAppPiecesOffer}). It opens as it is meanwhile. Not on an open
     * that already shows a notice for a piece the app cannot do without: no Xwayland
     * ({@link #noticeXwaylandOnce}, and a desktop's on every open) or no graphics add-on
     * ({@link #noticeMesaOnce}). Main thread.
     */
    private void offerPieces(@NonNull LinuxAppCatalog.LinuxApp app, @NonNull LinuxDisplayBackend display) {
        boolean wayland = display == LinuxDisplayBackend.WAYLAND;
        // Read before this open's launch marks them told.
        boolean xwaylandTells = wayland && !isWaylandDesktop(app) && (app.session || !XWAYLAND_NOTICED.get());
        boolean graphicsTells = wayland && !app.session && !inContainer(app);
        java.util.Set<com.termux.app.wayland.MesaWaylandOverlay.State> graphicsTold =
            new java.util.HashSet<>(MESA_NOTICED);
        LinuxAppPiecesOffer.onOpen(context, app, display, configuredWindowManager(), facts ->
            xwaylandTells && WaylandAppRunner.xwaylandBinary() == null
                || graphicsTells && facts.driver == X11GpuProbe.Profile.TURNIP_ZINK && !graphicsTold.contains(facts.graphicsAddOn)
                    && facts.graphicsAddOn != com.termux.app.wayland.MesaWaylandOverlay.State.USE
                    && appGraphics(app).profile == X11GpuProbe.Profile.TURNIP_ZINK);
    }

    /**
     * The catalogue desktop whose missing pieces opening {@code app} checks for, or null: a
     * Termux session of a desktop the catalogue knows, in the prefix, on the Termux edition.
     * XFCE is also known by its program or {@code DesktopNames} alone ({@link #scaleKind}). Pure.
     */
    @androidx.annotation.Nullable
    static DesktopCatalogue.Desktop piecesDesktop(@NonNull LinuxAppCatalog.LinuxApp app,
                                                  @NonNull com.termux.app.AppEdition edition) {
        if (!app.session || app.container.kind != ProotDistro.Container.Kind.PREFIX
                || edition != com.termux.app.AppEdition.TERMUX) {
            return null;
        }
        if (WaylandDesktopServer.KIND_XFCE.equals(scaleKind(app))) return DesktopCatalogue.XFCE;
        for (DesktopCatalogue.Desktop desktop : DesktopCatalogue.all()) {
            if (DesktopsPage.isSessionOf(desktop, app)) return desktop;
        }
        return null;
    }

    /**
     * One notice per launcher process per state when the graphics add-on is missing or out of
     * date: its tap runs Install what's missing, which installs or updates it.
     */
    private void noticeMesaOnce(@NonNull com.termux.app.wayland.MesaWaylandOverlay.Answer mesa) {
        int title;
        int sub;
        int tapSub;
        if (mesa.state == com.termux.app.wayland.MesaWaylandOverlay.State.MISSING) {
            title = com.termux.R.string.linux_mesa_missing_title;
            sub = com.termux.R.string.linux_mesa_missing_sub;
            tapSub = com.termux.R.string.linux_mesa_missing_tap_sub;
        } else if (mesa.state == com.termux.app.wayland.MesaWaylandOverlay.State.MISMATCH) {
            title = com.termux.R.string.linux_mesa_stale_title;
            sub = com.termux.R.string.linux_mesa_stale_sub;
            tapSub = com.termux.R.string.linux_mesa_stale_tap_sub;
        } else {
            return;
        }
        if (!MESA_NOTICED.add(mesa.state)) return;
        // Tapped while the store has no add-on for this Mesa yet: say so, not nothing at all.
        handler.post(() -> offerMissing(title, sub, tapSub, com.termux.R.string.settings_gui_apps_addon_unavailable));
    }

    /**
     * An app's exports under Wayland Display: {@link LinuxWindowsEnv#forClient} (the socket's
     * absolute path, so {@code XDG_RUNTIME_DIR} is left alone, the X display and the toolkit
     * hints), then {@code appEnv} with the Wayland GPU lines ({@link LinuxWindowsEnv#gpuEnv}). Pure.
     */
    @NonNull
    static List<String> waylandEnv(@NonNull String waylandDisplay, @Nullable String xDisplay,
                                   @Nullable String gpuProfile, @NonNull List<String> appEnv) {
        return waylandEnv(waylandDisplay, xDisplay, gpuProfile, appEnv,
            com.termux.app.wayland.LinuxAppX11Route.Route.NATIVE_OR_AUTO);
    }

    /** {@link #waylandEnv(String, String, String, List)} with the client lines of a Run through X11 {@code route}. */
    @NonNull
    static List<String> waylandEnv(@NonNull String waylandDisplay, @Nullable String xDisplay,
                                   @Nullable String gpuProfile, @NonNull List<String> appEnv,
                                   @NonNull com.termux.app.wayland.LinuxAppX11Route.Route route) {
        List<String> env = new java.util.ArrayList<>(com.termux.app.wayland.LinuxAppX11Route.clientLines(
            route, waylandDisplay, LinuxWindowsEnv.displayNumber(xDisplay), gpuProfile));
        env.addAll(LinuxWindowsEnv.gpuEnv(appEnv, gpuProfile));
        return env;
    }

    /**
     * Everything graphics-related a prefix app gets under Wayland Display, native or through
     * Xwayland alike: {@link #waylandEnv}, then the patched Mesa overlay ({@code mesa}, checked
     * only for the profiles in {@link #usesMesaOverlay}; null leaves it out). {@link #launchOnWayland} and the
     * graphics benchmark ({@link #waylandExports}) both build it here. Pure.
     */
    @NonNull
    static List<String> waylandAppEnv(@NonNull String waylandDisplay, @Nullable String xDisplay,
                                      @Nullable X11GpuProbe.Profile profile, @NonNull List<String> appEnv,
                                      @Nullable com.termux.app.wayland.MesaWaylandOverlay.Answer mesa) {
        return waylandAppEnv(waylandDisplay, xDisplay, profile, appEnv, mesa,
            com.termux.app.wayland.LinuxAppX11Route.Route.NATIVE_OR_AUTO);
    }

    /** {@link #waylandAppEnv(String, String, X11GpuProbe.Profile, List, com.termux.app.wayland.MesaWaylandOverlay.Answer)} for a Run through X11 {@code route}. */
    @NonNull
    static List<String> waylandAppEnv(@NonNull String waylandDisplay, @Nullable String xDisplay,
                                      @Nullable X11GpuProbe.Profile profile, @NonNull List<String> appEnv,
                                      @Nullable com.termux.app.wayland.MesaWaylandOverlay.Answer mesa,
                                      @NonNull com.termux.app.wayland.LinuxAppX11Route.Route route) {
        List<String> lines = waylandEnv(waylandDisplay, xDisplay, profile == null ? null : profile.id,
            appEnv, route);
        if (mesa == null) return lines;
        // Only turnip-zink takes the overlay's Turnip; the virgl profiles take its EGL library.
        return LinuxWindowsEnv.withMesaOverlay(lines,
            profile == X11GpuProbe.Profile.TURNIP_ZINK ? mesa : mesa.libraryOnly());
    }

    /**
     * Whether an app on {@code profile} under Wayland Display gets the patched Mesa overlay: the
     * profiles whose frames reach the display through Mesa's Wayland code (Turnip with Zink, and
     * virgl, whose software path draws into buffers the host lends).
     */
    static boolean usesMesaOverlay(@Nullable X11GpuProbe.Profile profile) {
        return profile == X11GpuProbe.Profile.TURNIP_ZINK
            || profile == X11GpuProbe.Profile.VIRGL
            || profile == X11GpuProbe.Profile.VIRGL_ANGLE;
    }

    /**
     * The exports the graphics benchmark's windowed pass evals before it starts a test client
     * under Wayland Display ({@code launcherctl x11 gpu --wayland-env}): what an app picked to
     * {@code profile} gets, in the lines {@link #script} writes. {@code mesa} as in
     * {@link #waylandAppEnv}. Pure.
     */
    @NonNull
    public static String waylandExports(@NonNull X11GpuProbe.Recommendation profile,
                                        @NonNull String waylandDisplay, @Nullable String xDisplay,
                                        @Nullable com.termux.app.wayland.MesaWaylandOverlay.Answer mesa) {
        StringBuilder out = new StringBuilder();
        for (String line : waylandAppEnv(waylandDisplay, xDisplay, profile.profile, profile.env,
                usesMesaOverlay(profile.profile) ? mesa : null)) {
            out.append(exportLine(line));
        }
        return out.toString();
    }

    /** The window manager the user has configured, or empty when there is none. */
    @NonNull
    private String configuredWindowManager() {
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(context);
        return preferences == null ? "" : preferences.getX11WindowManager();
    }

    /** Whether a first attempt at {@code app} should start with the flag already, from D7's memory. */
    @VisibleForTesting
    boolean shouldStartWithNoSandbox(@NonNull LinuxAppCatalog.LinuxApp app) {
        return sandboxStore.needsNoSandbox(app.id);
    }

    /**
     * Runs {@code script} and watches for D7's quick-fail window. Nothing here holds up the app
     * itself: {@link Host#runScript} starts the task asynchronously and returns immediately, the
     * same as it always did, and the script's own last line simply {@code exec}s into the app —
     * this only reacts, afterwards, to whichever of two things happens first, both on the main
     * thread so a plain flag on {@link Watch} is all that is needed to let only one of them act:
     * the process exits (pushed straight from {@link ScriptExitListener}, never read back off a
     * field), or the window elapses with no word of that, which is read as success.
     */
    @VisibleForTesting
    void runAndWatch(@NonNull LinuxAppCatalog.LinuxApp app, @NonNull String script, boolean noSandbox,
                      @NonNull String display, @NonNull List<String> env) {
        runAndWatch(app, script, noSandbox, display, env, null);
    }

    /**
     * {@link #runAndWatch(LinuxAppCatalog.LinuxApp, String, boolean, String, List)} carrying what
     * starts the window manager again when a desktop ends (D1). It belongs to this one launch and
     * to nothing else, so it rides along with the watch rather than sitting in a field that a
     * later launch would have to remember to clear.
     */
    @VisibleForTesting
    void runAndWatch(@NonNull LinuxAppCatalog.LinuxApp app, @NonNull String script, boolean noSandbox,
                      @NonNull String display, @NonNull List<String> env,
                      @Nullable String windowManagerRestart) {
        runAndWatch(app, script, noSandbox, display, env, windowManagerRestart, null);
    }

    /** As above, and {@code onPid} hears the pid of every process the launch (and its retry) starts. */
    @VisibleForTesting
    void runAndWatch(@NonNull LinuxAppCatalog.LinuxApp app, @NonNull String script, boolean noSandbox,
                      @NonNull String display, @NonNull List<String> env,
                      @Nullable String windowManagerRestart,
                      @Nullable java.util.function.IntConsumer onPid) {
        runAndWatch(app, script, noSandbox, display, env, windowManagerRestart, onPid, null);
    }

    /** As above; {@code login} is a container app's Wayland Display login, kept for the retry. */
    @VisibleForTesting
    void runAndWatch(@NonNull LinuxAppCatalog.LinuxApp app, @NonNull String script, boolean noSandbox,
                      @NonNull String display, @NonNull List<String> env,
                      @Nullable String windowManagerRestart,
                      @Nullable java.util.function.IntConsumer onPid,
                      @Nullable ProotDistro.LoginExtras login) {
        runAndWatch(app, script, noSandbox, display, env, windowManagerRestart, onPid, login, null);
    }

    /**
     * As above; {@code hostTag} ({@link com.termux.app.wayland.LinuxAppTag}) runs the app in the
     * Linux windows host's process rather than as a task of the launcher's, so it lives on when
     * the launcher's process dies. Under Wayland Display only; null runs it as a task.
     */
    @VisibleForTesting
    void runAndWatch(@NonNull LinuxAppCatalog.LinuxApp app, @NonNull String script, boolean noSandbox,
                      @NonNull String display, @NonNull List<String> env,
                      @Nullable String windowManagerRestart,
                      @Nullable java.util.function.IntConsumer onPid,
                      @Nullable ProotDistro.LoginExtras login, @Nullable String hostTag) {
        runAndWatch(app, script, noSandbox, display, env, windowManagerRestart, onPid, login, hostTag, null);
    }

    /** As above; {@code use} is the graphics driver the app draws with, let go when the app has ended. */
    private void runAndWatch(@NonNull LinuxAppCatalog.LinuxApp app, @NonNull String script, boolean noSandbox,
                      @NonNull String display, @NonNull List<String> env,
                      @Nullable String windowManagerRestart,
                      @Nullable java.util.function.IntConsumer onPid,
                      @Nullable ProotDistro.LoginExtras login, @Nullable String hostTag,
                      @Nullable GraphicsGuard.Use use) {
        new Watch(app, display, env, windowManagerRestart, onPid, login, hostTag, use).start(script, noSandbox);
        if (app.session && windowManagerRestart != null) {
            handler.postDelayed(() -> windowManagerSafetyNet(app, windowManagerRestart),
                WM_SAFETY_NET_MS);
        }
    }

    /**
     * D1's floor (user, 2026-09-22): a desktop that brings no window manager of its own must not
     * leave the display with none at all. Standing ours down is unconditional, so a desktop whose
     * manager never starts — or crashes on the way up — would otherwise leave windows that cannot
     * be raised, moved or closed. That is a worse display than the one D1 set out to fix.
     *
     * <p>Nothing has to detect whether a manager is there, because X already does: only one client
     * may hold the window-manager selection, so simply trying to start ours again is the test.
     * A desktop that brought its own gets a refusal that costs nothing and changes nothing — the
     * script above exits without touching the pid file; a display with none gets ours back.
     *
     * <p>The wait is long on purpose. Claiming the screen out from under a desktop whose manager
     * is merely slow would cause exactly the fault this guards against, only with the blame
     * reversed, so the net is set well after any manager would have taken it.
     */
    private void windowManagerSafetyNet(@NonNull LinuxAppCatalog.LinuxApp app,
                                        @NonNull String windowManagerRestart) {
        // Anything but the desktop still on the display is stale: it ended, or a take-over moved
        // on from it, and either way its window manager is not this net's business any more.
        if (runningSession != app) return;
        runScript(windowManagerRestart, ignored -> { });
    }

    /**
     * One launch's watch. A fresh instance is also what a retry starts, since it is really a new
     * attempt with its own window, not a continuation of the one that just failed.
     */
    private final class Watch {
        private final LinuxAppCatalog.LinuxApp app;
        private final String display;
        private final List<String> env;
        @Nullable private final String windowManagerRestart;
        @Nullable private final java.util.function.IntConsumer onPid;
        @Nullable private final ProotDistro.LoginExtras login;
        /** Runs the app in the Linux windows host under this tag; null runs it as a task. */
        @Nullable private final String hostTag;
        /** The graphics driver the app draws with; null for software, and once a retry has it. */
        @Nullable private GraphicsGuard.Use use;
        private final Runnable timeout = () -> resolve(false);
        private boolean noSandbox;
        private boolean decided;

        Watch(@NonNull LinuxAppCatalog.LinuxApp app, @NonNull String display,
              @NonNull List<String> env, @Nullable String windowManagerRestart,
              @Nullable java.util.function.IntConsumer onPid,
              @Nullable ProotDistro.LoginExtras login, @Nullable String hostTag,
              @Nullable GraphicsGuard.Use use) {
            this.use = use;
            this.login = login;
            this.onPid = onPid;
            this.app = app;
            this.display = display;
            this.env = env;
            this.windowManagerRestart = windowManagerRestart;
            this.hostTag = hostTag;
        }

        void start(@NonNull String script, boolean noSandbox) {
            this.noSandbox = noSandbox;
            ScriptExitListener onExit = exitCode -> {
                exited(exitCode);
                endUse();
            };
            boolean started = hostTag != null && runInHost(script, onExit);
            if (!started) started = runScript(script, onExit, onPid);
            if (started) {
                if (app.session) setRunningSession(app);
                handler.postDelayed(timeout, QUICK_FAIL_MS);
                return;
            }
            // No shell to run the app in — the service is not bound, or it refused the task. There
            // is nothing to watch and nothing to learn from it, but a tap that opens no app must
            // never simply do nothing: this is the one path that used to end in silence.
            decided = true;
            Logger.logWarn(LOG_TAG, "No shell to run " + app.id + " in; nothing was started");
            endUse();
            notice(failureNotice(app));
        }

        private void endUse() {
            if (use != null) use.ended();
            use = null;
        }

        private void exited(int exitCode) {
            if (exitCode == com.termux.app.wayland.WaylandAppRunner.EXIT_HOST_GONE) {
                // The host went, and the app with it: nothing about the app to learn or retry.
                Logger.logInfo(LOG_TAG, app.id + " ended with the Linux windows host");
                if (app.session) onSessionExited(app, exitCode, windowManagerRestart);
                decided = true;
                handler.removeCallbacks(timeout);
                return;
            }
            // Said for every app, at info so a release build's logcat has it: 128 + n is the
            // app ended by signal n (143 SIGTERM, 137 SIGKILL), anything else is its own exit.
            if (!app.session) Logger.logInfo(LOG_TAG, app.id + " exited with " + exitCode);
            // A desktop's exit is news whenever it comes, not only inside the window: it is
            // what says the display is free again and the window manager can come back.
            if (app.session) onSessionExited(app, exitCode, windowManagerRestart);
            // A desktop under Wayland Display whose own X server did not come up: said
            // whenever it comes, since the wait for the server outlasts the quick-fail window.
            if (app.session && exitCode == WaylandDesktopServer.EXIT_NO_SCREEN) {
                noScreen();
                return;
            }
            // 127 is the shell's "command not found": a flag cannot fix that, so no retry.
            if (!app.session && exitCode == COMMAND_NOT_FOUND) {
                commandMissing();
                return;
            }
            resolve(isQuickFailure(exitCode));
        }

        /**
         * Runs {@code script} as a child of the Linux windows host, its output in its own log
         * file; false when the host cannot take it, and the caller runs it as a task instead.
         */
        private boolean runInHost(@NonNull String script, @NonNull ScriptExitListener onExit) {
            String tag = hostTag;
            if (tag == null) return false;
            return com.termux.app.wayland.WaylandAppRunner.shared(context).runInHost(tag,
                com.termux.app.wayland.LinuxAppTag.logPath(TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH, app.id),
                script, new com.termux.app.wayland.WaylandAppRunner.AppRun() {
                    @Override
                    public void started(int pid) {
                        if (onPid != null) onPid.accept(pid);
                    }

                    @Override
                    public void exited(int exitCode) {
                        onExit.onExit(exitCode);
                    }
                });
        }

        /** The desktop's X server did not start: settle, and say so even after the window. */
        private void noScreen() {
            decided = true;
            handler.removeCallbacks(timeout);
            notice(context.getString(com.termux.R.string.linux_wayland_desktop_screen_failed));
        }

        /** The command is not installed: settle without retrying or touching the sandbox store. */
        private void commandMissing() {
            if (decided) return;
            decided = true;
            handler.removeCallbacks(timeout);
            notice(context.getString(com.termux.R.string.termux_x11_app_command_missing,
                app.name, LinuxAppCatalog.execBinary(app.exec)));
        }

        /**
         * {@code quickFailure} is what actually happened, decided by whichever of the exit callback
         * or {@link #timeout} got here first — the other is cancelled, or simply finds
         * {@link #decided} already set and does nothing. Both read {@link #noSandbox} as it was set
         * by {@link #start}, before either could possibly fire.
         * <ul>
         *   <li>not a quick failure: if this attempt was flagged, remember it (harmless to repeat if
         *       it already was).</li>
         *   <li>quick failure, plain: one retry with the flag, from the same {@code display}/
         *       {@code env} — nothing about the app or the device changed in the last few seconds,
         *       so there is nothing left to probe again.</li>
         *   <li>quick failure, flagged: the flag is not helping (or never did for a remembered app),
         *       so forget it and tell the user, the same way a display that never came up does. An
         *       app that had no X display is told what would give it one.</li>
         * </ul>
         */
        private void resolve(boolean quickFailure) {
            if (decided) return;
            decided = true;
            handler.removeCallbacks(timeout);
            if (!quickFailure) {
                if (noSandbox) sandboxStore.remember(app.id);
                return;
            }
            if (app.session) {
                // A desktop that dies at once mostly died because something already holds the
                // display — exactly D7's shape, and nothing D7's flag can help with. The user is
                // told; nothing is retried and nothing is remembered.
                Logger.logWarn(LOG_TAG, "Desktop " + app.id + " did not start");
                notice(failureNotice(app));
                return;
            }
            if (noSandbox) {
                sandboxStore.forget(app.id);
                // An empty display: under Wayland Display there was no Xwayland to give the app.
                if (display.isEmpty() && WaylandAppRunner.xwaylandBinary() == null) offerXwayland();
                else notice(context.getString(
                    display.isEmpty() && WaylandAppRunner.shared(context).xwaylandWaitsForClose()
                        ? com.termux.R.string.linux_close_others_first
                        : com.termux.R.string.termux_x11_app_launch_failed));
                return;
            }
            Logger.logInfo(LOG_TAG, "Retrying " + app.id + " on the display with --no-sandbox");
            GraphicsGuard.Use same = use;
            use = null;
            new Watch(app, display, env, null, onPid, login, hostTag, same)
                .start(script(app, display, env, true, null, login), true);
        }
    }

    /** What a POSIX shell exits with when the command it was asked to run is not there. */
    private static final int COMMAND_NOT_FOUND = 127;

    /** A process that has already exited with a non-zero code within the quick-fail window. */
    static boolean isQuickFailure(int exitCode) {
        return exitCode != 0;
    }

    /** What a tap that opened nothing says, in the words of the thing it was trying to open. */
    @NonNull
    private String failureNotice(@NonNull LinuxAppCatalog.LinuxApp app) {
        return context.getString(app.session ? com.termux.R.string.termux_x11_session_failed
            : com.termux.R.string.termux_x11_app_launch_failed);
    }

    /** What one launch is given for graphics, and how it came to be. */
    public static final class GpuChoice {
        /** {@code KEY=VALUE} lines to export; empty leaves Mesa to its own default. */
        @NonNull public final List<String> env;
        /** The profile those lines select; null when nothing fits at all. */
        @Nullable public final X11GpuProbe.Profile profile;
        /** The user picked a profile that is not installed here, so software stood in for it. */
        public final boolean fellBack;
        /**
         * The helper the profile needs running before the app opens GL, without the trailing
         * {@code &} ({@code virgl_test_server_android --angle-gl}); null when it needs none.
         */
        @Nullable public final String server;

        GpuChoice(@NonNull List<String> env, @Nullable X11GpuProbe.Profile profile, boolean fellBack) {
            this(env, profile, fellBack, null);
        }

        GpuChoice(@NonNull X11GpuProbe.Recommendation r) {
            this(r.env, r.profile, false, r.serverCommand == null ? null
                : r.serverCommand.replaceAll("\\s*&\\s*$", ""));
        }

        private GpuChoice(@NonNull List<String> env, @Nullable X11GpuProbe.Profile profile,
                          boolean fellBack, @Nullable String server) {
            this.env = env;
            this.profile = profile;
            this.fellBack = fellBack;
            this.server = server;
        }

        /** This choice with {@code noVulkanDriver} ({@link X11GpuProbe.Result#noVulkanDriver}) exported too. */
        @NonNull
        private GpuChoice without(@Nullable String noVulkanDriver) {
            if (noVulkanDriver == null || env.contains(noVulkanDriver)) return this;
            List<String> lines = new java.util.ArrayList<>(env);
            lines.add(noVulkanDriver);
            return new GpuChoice(lines, profile, fellBack, server);
        }
    }

    /**
     * The lines that start a profile's helper ({@link GpuChoice#server}) before the app, once:
     * nothing when one with the same program name already runs, so a second app or a second tap
     * does not start a second server. Detached from the script, so it outlives the app it came
     * up for and the next app finds it; its output goes nowhere. Empty for no helper. Pure.
     */
    @NonNull
    static String gpuServerBlock(@Nullable String server) {
        if (server == null || server.trim().isEmpty()) return "";
        String program = server.trim().split("\\s+")[0];
        return "if ! pgrep -f " + ProotDistro.singleQuote(serverPattern(program))
            + " >/dev/null 2>&1; then\n"
            + "(" + server.trim() + " >/dev/null 2>&1 &)\n"
            + "sleep 1\n"
            + "fi\n";
    }

    /**
     * The {@code pgrep -f} pattern that finds {@code program} running: its name, bare or after a
     * directory, at the start of a command line. Anchored because the block runs inside
     * {@code bash -c <script>}, whose command line holds the name too; a plain name matched that
     * shell, so the server was never started and every GL app aborted in Mesa. Pure.
     */
    @NonNull
    static String serverPattern(@NonNull String program) {
        return "^([^ ]*/)?" + program.replace(".", "[.]") + "( |$)";
    }

    /**
     * The graphics a launch gets (#162), in this order:
     * <ul>
     *   <li>{@code appInSoftware} (the app's own "draw in software" switch): software, whatever the
     *       pick. Its exports replace a virgl driver from anywhere, which is what the reporter's
     *       {@code env -u GALLIUM_DRIVER} wrapper did by hand.</li>
     *   <li>a picked profile: its exports when it is installed; software otherwise, and
     *       {@link GpuChoice#fellBack} says so, so the user is told.</li>
     *   <li>a picked profile that froze this phone since: software, until the user picks it again.</li>
     *   <li>{@link X11GpuProfileStore#AUTO}: what this phone has shown works
     *       ({@link GraphicsEvidence#automatic}), else software. Software is exported here, and kept
     *       off a Vulkan driver in the prefix: left to itself Mesa draws with whatever it finds.</li>
     * </ul>
     * Once a Vulkan driver has frozen this phone, every choice that is not itself one is kept off
     * them, so an app that looks for Vulkan by itself does not reach it.
     * Pure, so the composition is tested.
     */
    @NonNull
    public static GpuChoice installedEnv(@NonNull X11GpuProbe.Result gpu, @NonNull String pick,
                                         boolean appInSoftware, @NonNull GraphicsEvidence evidence) {
        GpuChoice choice = choice(gpu, pick, appInSoftware, evidence);
        if (!vulkanFroze(evidence.froze) || choice.profile == X11GpuProbe.Profile.TURNIP_ZINK
            || choice.profile == X11GpuProbe.Profile.VULKAN_WRAPPER) return choice;
        return choice.without(gpu.noVulkanDriver);
    }

    private static boolean vulkanFroze(@NonNull java.util.Set<String> froze) {
        return froze.contains(X11GpuProbe.Profile.TURNIP_ZINK.id) || froze.contains(X11GpuProbe.Profile.VULKAN_WRAPPER.id);
    }

    @NonNull
    private static GpuChoice choice(@NonNull X11GpuProbe.Result gpu, @NonNull String pick,
                                    boolean appInSoftware, @NonNull GraphicsEvidence evidence) {
        X11GpuProbe.Recommendation software = gpu.software();
        if (appInSoftware) return new GpuChoice(software.env, X11GpuProbe.Profile.SOFTWARE, false);
        X11GpuProbe.Profile picked = X11GpuProbe.Profile.of(pick);
        if (picked != null && !evidence.froze.contains(picked.id)) {
            X11GpuProbe.Recommendation r = gpu.find(picked);
            if (r != null && (r.installed || picked == X11GpuProbe.Profile.SOFTWARE)) {
                return new GpuChoice(r);
            }
            return new GpuChoice(software.env, X11GpuProbe.Profile.SOFTWARE, true);
        }
        X11GpuProbe.Recommendation automatic = picked == null ? evidence.automatic(gpu) : software;
        GpuChoice choice = new GpuChoice(automatic);
        return automatic.profile == X11GpuProbe.Profile.SOFTWARE ? choice.without(gpu.noVulkanDriver) : choice;
    }

    /** Whether {@code env} routes OpenGL through the virgl server ({@code GALLIUM_DRIVER=virpipe}). */
    static boolean usesVirgl(@NonNull List<String> env) {
        return env.contains("GALLIUM_DRIVER=virpipe");
    }

    /**
     * The shell line that runs the app: the display, the GPU environment, fcitx5's when it is
     * there ({@link #inputMethodBlock}), the cursor theme lines of a prefix app
     * ({@link #cursorBlock}), the home directory,
     * then the app's command — its own, or a {@code proot-distro login} around it when the app is
     * installed in a container. The touch environment goes in first so a GPU profile still has the
     * last word over anything it sets. Pure, so the composition is tested.
     */
    @NonNull
    static String script(@NonNull LinuxAppCatalog.LinuxApp app, @NonNull String display,
                         @NonNull List<String> env) {
        return script(app, display, env, false);
    }

    /**
     * {@link #script(LinuxAppCatalog.LinuxApp, String, List)} with {@code noSandbox} choosing
     * between the app's own command and D7's retry, {@code app.commandWith("--no-sandbox")}.
     */
    @NonNull
    static String script(@NonNull LinuxAppCatalog.LinuxApp app, @NonNull String display,
                         @NonNull List<String> env, boolean noSandbox) {
        return script(app, display, env, noSandbox, null);
    }

    /**
     * The same, first running {@code awaitWindowManager} ({@link X11WindowManager#awaitCommand})
     * when it is not null: the wait for the manager on a display the launch has just started.
     */
    @NonNull
    static String script(@NonNull LinuxAppCatalog.LinuxApp app, @NonNull String display,
                         @NonNull List<String> env, boolean noSandbox,
                         @Nullable String awaitWindowManager) {
        return script(app, display, env, noSandbox, awaitWindowManager, null);
    }

    /**
     * The same, with {@code login} for an app in a container that opens under Wayland Display:
     * the bind and variables its {@code proot-distro login} carries ({@link ProotDistro#loginCommand}).
     */
    @NonNull
    static String script(@NonNull LinuxAppCatalog.LinuxApp app, @NonNull String display,
                         @NonNull List<String> env, boolean noSandbox,
                         @Nullable String awaitWindowManager,
                         @Nullable ProotDistro.LoginExtras login) {
        StringBuilder script = new StringBuilder();
        script.append("export DISPLAY=").append(display).append('\n');
        if (app.container.isPrefix()) script.append(RuntimeFolderProfile.prefixLaunchBlock());
        for (String line : TOUCH_ENV) script.append(exportLine(line));
        for (String line : env) script.append(exportLine(line));
        // The prefix's fcitx5 and its modules are the prefix's: a container has neither, and its
        // apps keep the cursor guess until that follow-up is verified on a phone.
        if (app.container.isPrefix()) script.append(cursorBlock()).append(inputMethodBlock(display));
        script.append("cd \"$HOME\"\n");
        if (awaitWindowManager != null) script.append(awaitWindowManager);
        // An Electron app under a virgl profile also draws in software (#162): its own GPU path
        // through the virgl server has frozen whole phones, and Chromium's software path is fine.
        String extraArgs = noSandbox
            ? (usesVirgl(env) ? "--no-sandbox --disable-gpu" : "--no-sandbox") : "";
        script.append("exec ").append(noSandbox || login != null ? app.commandWith(extraArgs, login) : app.command())
            .append('\n');
        return script.toString();
    }

    /**
     * {@code line} ({@code NAME=value}) as the shell line that exports it. A value the shell would
     * split or end early ({@code QT_QPA_PLATFORM=wayland;xcb} ran {@code xcb} as a command) is
     * quoted: single quotes, or double quotes when it expands a variable such as
     * {@code ${LD_LIBRARY_PATH:+...}}. A plain value is written as it is. Pure.
     */
    @NonNull
    static String exportLine(@NonNull String line) {
        int eq = line.indexOf('=');
        if (eq <= 0) return "export " + line + "\n";
        String value = line.substring(eq + 1);
        boolean needsQuotes = false;
        for (int i = 0; i < value.length() && !needsQuotes; i++) {
            needsQuotes = " \t;&|<>()*?[]#`!\"'\\".indexOf(value.charAt(i)) >= 0;
        }
        if (!needsQuotes) return "export " + line + "\n";
        String name = line.substring(0, eq + 1);
        if (value.indexOf('$') < 0) return "export " + name + ProotDistro.singleQuote(value) + "\n";
        // Expanded on purpose: escape only what ends or changes a double-quoted word.
        String escaped = value.replace("\\", "\\\\").replace("\"", "\\\"").replace("`", "\\`");
        return "export " + name + "\"" + escaped + "\"\n";
    }

    /**
     * The lines that give a prefix app a cursor theme: where an Xcursor lookup searches, and a
     * theme when the user has none. Toolkits that do their own lookup (Rust and gpui apps) search
     * {@code /usr/share/icons}, which the prefix does not have. Used in {@link #script} for
     * prefix apps only: a desktop chooses its own theme and a container's {@code /usr/share/icons}
     * is already the default path. The prefix path has no quotes or spaces, so it sits as plain
     * text inside the double-quoted word. {@code core} leaves the cursor to the X server's own
     * font, the same as finding no theme. Shell builtins and {@code [} only, no variable left
     * set beyond the two exports. Pure, so the text is tested.
     */
    @NonNull
    static String cursorBlock() {
        String prefix = TermuxConstants.TERMUX_PREFIX_DIR_PATH;
        String icons = prefix + "/share/icons";
        return "export XCURSOR_PATH=\"${XCURSOR_PATH:-$HOME/.local/share/icons:$HOME/.icons:"
            + icons + ":" + prefix + "/share/pixmaps}\"\n"
            + "if [ -z \"${XCURSOR_THEME:-}\" ] && [ ! -d \"$HOME/.local/share/icons/default\" ]"
            + " && [ ! -d \"$HOME/.icons/default\" ]"
            + " && [ ! -d " + ProotDistro.singleQuote(icons + "/default") + " ]; then\n"
            + "if [ -d " + ProotDistro.singleQuote(icons + "/Adwaita/cursors") + " ]; then\n"
            + "export XCURSOR_THEME=Adwaita\n"
            + "else\n"
            + "export XCURSOR_THEME=core\n"
            + "fi\n"
            + "fi\n";
    }

    /**
     * The lines that hand an app fcitx5 (#129): the toolkits' input-method modules, and the
     * display's session bus, which is where the helper started fcitx5 — a GTK or Qt module talks
     * to fcitx5 over D-Bus alone, so an app on any other bus never reaches it, and its text
     * fields never report focus.
     *
     * <p>Only when fcitx5 is installed and the helper's bus for this display is actually up: its
     * socket is there and the helper that made it is still alive, by the pid it keeps beside it.
     * A helper killed outright leaves the socket behind, and an app given a bus nobody answers on
     * is worse off than one given none. The test is shell builtins only, no process started.
     * Without fcitx5 the app is run exactly as it always was. Pure, so the composition is tested.
     */
    @NonNull
    static String inputMethodBlock(@NonNull String display) {
        String bus = X11CliInstaller.imBusPath(display);
        String pid = X11CliInstaller.imHelperPidPath(display);
        StringBuilder block = new StringBuilder();
        block.append("if [ -x ").append(ProotDistro.singleQuote(X11CliInstaller.FCITX5_PATH))
            .append(" ] && [ -S ").append(ProotDistro.singleQuote(bus)).append(" ]")
            .append(" && { read -r termux_x11_im_pid < ").append(ProotDistro.singleQuote(pid))
            .append("; } 2>/dev/null && kill -0 \"$termux_x11_im_pid\" 2>/dev/null; then\n");
        for (String line : INPUT_METHOD_ENV) block.append("export ").append(line).append('\n');
        block.append("export DBUS_SESSION_BUS_ADDRESS=")
            .append(ProotDistro.singleQuote("unix:path=" + bus)).append('\n');
        block.append("fi\n");
        return block.toString();
    }

    /**
     * The shell line that runs a whole desktop. Everything an app's script does, and then what
     * only a desktop needs:
     * <ul>
     *   <li>the window manager the launcher started stands down (D1), identified by the
     *       configuration file the launcher gave it so that nothing else can be mistaken for it.
     *       {@code stopWindowManager} is null when there is none to stop, or none this launcher
     *       can tell from the user's own.</li>
     *   <li>the shell writes down the process id it is about to become. It {@code exec}s from
     *       here on — into the desktop itself in the prefix, into {@code proot-distro login} for a
     *       container — so that one number is the handle {@link #stopSessionScript} needs later,
     *       and the host gives us no other.</li>
     *   <li>the session's own environment, which has to be set where the desktop will read it:
     *       inside the container for a container's desktop, since no host variable crosses a
     *       login that is not on {@code ProotDistro.FORWARDED_ENV}. That is the whole reason
     *       {@link #sessionBody} is a script of its own rather than more lines up here.</li>
     * </ul>
     * Pure, so the composition is tested; nothing about an ordinary app's script changes.
     */
    @NonNull
    static String sessionScript(@NonNull LinuxAppCatalog.LinuxApp app, @NonNull String display,
                                @NonNull List<String> env, @Nullable String stopWindowManager) {
        return sessionScript(app, display, env, stopWindowManager, null);
    }

    /**
     * {@link #sessionScript(LinuxAppCatalog.LinuxApp, String, List, String)} with
     * {@code beforeDesktop} run after the output goes to the session log and the pid is written
     * down, just before the desktop: the start of a desktop's own X server under Wayland Display
     * ({@link WaylandDesktopServer#startBlock}), which then logs to the same file and is watched
     * against that pid. Null adds nothing.
     */
    @NonNull
    static String sessionScript(@NonNull LinuxAppCatalog.LinuxApp app, @NonNull String display,
                                @NonNull List<String> env, @Nullable String stopWindowManager,
                                @Nullable String beforeDesktop) {
        return sessionScript(app, display, env, stopWindowManager, beforeDesktop, null);
    }

    /**
     * {@link #sessionScript(LinuxAppCatalog.LinuxApp, String, List, String, String)} with the
     * desktop's {@code scale}, which an XFCE desktop's session body writes into its settings once
     * its bus is up ({@link WaylandDesktopServer#desktopScaleBlock}). Null writes nothing.
     */
    @NonNull
    static String sessionScript(@NonNull LinuxAppCatalog.LinuxApp app, @NonNull String display,
                                @NonNull List<String> env, @Nullable String stopWindowManager,
                                @Nullable String beforeDesktop, @Nullable Float scale) {
        StringBuilder script = new StringBuilder();
        script.append("export DISPLAY=").append(display).append('\n');
        if (app.container.isPrefix()) script.append(RuntimeFolderProfile.prefixLaunchBlock());
        for (String line : TOUCH_ENV) script.append(exportLine(line));
        for (String line : env) script.append(exportLine(line));
        script.append(DROP_INHERITED_BUS);
        // The prefix desktop's apps are the prefix's, like a prefix app: give them fcitx5 so a
        // focused text field opens the Android keyboard. A container has neither it nor its modules.
        if (app.container.isPrefix()) {
            script.append(inputMethodBlock(display));
            script.append(menuDirsBlock());
        }
        script.append("cd \"$HOME\"\n");
        if (stopWindowManager != null) script.append(stopWindowManager).append('\n');
        script.append("mkdir -p ")
            .append(ProotDistro.singleQuote(TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH))
            .append('\n');
        // From here the desktop talks to a file, not to the host's pipes (see SESSION_LOG_PATH).
        script.append("exec > ").append(ProotDistro.singleQuote(SESSION_LOG_PATH)).append(" 2>&1\n");
        script.append("export ").append(SESSION_MARKER_VAR).append("=$$\n");
        script.append(sessionDesktopLine(app));
        script.append("echo $$ > ").append(ProotDistro.singleQuote(SESSION_PID_PATH)).append('\n');
        if (beforeDesktop != null) script.append(beforeDesktop);
        String body = sessionBody(app, scale, xDisplayNumber(display));
        if (app.container.isPrefix()) script.append(body);
        else script.append("exec ").append(ProotDistro.loginCommand(app.container, body)).append('\n');
        return script.toString();
    }

    /**
     * The line exporting {@link #SESSION_DESKTOP_VAR} for {@code app}'s catalogue desktop, or
     * nothing for a desktop the catalogue does not know. Pure.
     */
    @NonNull
    static String sessionDesktopLine(@NonNull LinuxAppCatalog.LinuxApp app) {
        for (DesktopCatalogue.Desktop desktop : DesktopCatalogue.all()) {
            if (DesktopsPage.isSessionOf(desktop, app)) {
                // Catalogue ids are plain lowercase words.
                return "export " + SESSION_DESKTOP_VAR + "=" + desktop.id + "\n";
            }
        }
        return "";
    }

    /**
     * Puts {@code $PREFIX/local/share} ahead of the data dirs a prefix desktop reads, so its menu
     * lists the apps the store installs there (their entries are in {@code local/share/applications},
     * which the launcher's drawer reads too). A value the session already had is kept after it.
     */
    @NonNull
    static String menuDirsBlock() {
        String prefix = TermuxConstants.TERMUX_PREFIX_DIR_PATH;
        return "export XDG_DATA_DIRS=" + ProotDistro.singleQuote(prefix + "/local/share")
            + ":\"${XDG_DATA_DIRS:-" + prefix + "/share}\"\n";
    }

    /**
     * What a desktop is started with, in its own world — the prefix's or a container's. Three
     * things, none of which anything else in Termux sets:
     * <ul>
     *   <li>{@code XDG_RUNTIME_DIR} for a container's desktop, made before it is used: nothing in
     *       a container sets one, and a desktop's own pieces expect it. A prefix desktop is left
     *       with its shells' value, so their sockets (herdr-core's) are found from both.</li>
     *   <li>{@code XDG_SESSION_TYPE}, and {@code XDG_CURRENT_DESKTOP} from the session file's own
     *       {@code DesktopNames} when it named any — which is what the key is for.</li>
     *   <li>the session's marker and the watcher that ends everything carrying it once the
     *       desktop is gone ({@link #SESSION_END_BLOCK}).</li>
     *   <li>a session bus, but only for a desktop that starts none itself
     *       ({@link #NO_BUS_OF_THEIR_OWN}), only when there is not one already (the inherited one
     *       was dropped, {@link #DROP_INHERITED_BUS}; the display's fcitx5 bus counts), and only
     *       when {@code dbus-launch} is actually installed: it lives in Termux's main repository,
     *       not in x11, so it can be missing even where the desktop is not.</li>
     * </ul>
     */
    @NonNull
    static String sessionBody(@NonNull LinuxAppCatalog.LinuxApp app) {
        return sessionBody(app, null, -1);
    }

    /** The number in a display name such as {@code :3}, or -1. */
    private static int xDisplayNumber(@NonNull String display) {
        try {
            return Integer.parseInt(display.substring(display.indexOf(':') + 1));
        } catch (RuntimeException e) {
            return -1;
        }
    }

    /**
     * The settings daemon family a desktop belongs to, for its scale
     * ({@link WaylandDesktopServer#KIND_XFCE}), or null: by the program its {@code Exec} names,
     * else by the {@code DesktopNames} its session file gave.
     */
    @Nullable
    static String scaleKind(@NonNull LinuxAppCatalog.LinuxApp app) {
        if (!app.session) return null;
        String binary = LinuxAppCatalog.execBinary(app.exec);
        binary = binary.substring(binary.lastIndexOf('/') + 1);
        if (binary.equals("startxfce4") || binary.equals("xfce4-session")) {
            return WaylandDesktopServer.KIND_XFCE;
        }
        for (String name : app.desktopNames.split("[:;]")) {
            if (name.equalsIgnoreCase("XFCE")) return WaylandDesktopServer.KIND_XFCE;
        }
        return null;
    }

    /**
     * {@link #sessionBody(LinuxAppCatalog.LinuxApp)} with the desktop's {@code scale} and X
     * display number: after the bus is up, an XFCE desktop's settings get the scale and the bus
     * address is recorded for a later Scale stop ({@link WaylandDesktopServer#desktopScaleBlock}).
     */
    @NonNull
    static String sessionBody(@NonNull LinuxAppCatalog.LinuxApp app, @Nullable Float scale,
                              int xDisplay) {
        StringBuilder body = new StringBuilder();
        // A prefix desktop keeps the runtime folder its shells have (ADR 0036, set by the launch
        // block above): tools that keep a socket there, such as herdr-core, then find the same one
        // inside the desktop as outside it. A container's is the one its login profile gives.
        if (!app.container.isPrefix()) {
            body.append("export XDG_RUNTIME_DIR=\"").append(RuntimeFolderProfile.CONTAINER_FOLDER)
                .append("\"\n");
            body.append("mkdir -p \"$XDG_RUNTIME_DIR\" && chmod 700 \"$XDG_RUNTIME_DIR\"\n");
        }
        body.append("export XDG_SESSION_TYPE=x11\n");
        if (!app.desktopNames.isEmpty()) {
            body.append("export XDG_CURRENT_DESKTOP=")
                .append(ProotDistro.singleQuote(app.desktopNames)).append('\n');
        }
        body.append(SESSION_END_BLOCK);
        if (needsOwnBus(app)) {
            body.append("if [ -z \"$DBUS_SESSION_BUS_ADDRESS\" ]")
                .append(" && command -v dbus-launch > /dev/null 2>&1; then\n");
            body.append(OWN_BUS_BLOCK);
            body.append("fi\n");
        }
        body.append(ACTIVATION_ENV_BLOCK);
        if (scale != null && xDisplay >= 0) {
            body.append(WaylandDesktopServer.desktopScaleBlock(scaleKind(app), scale, xDisplay));
        }
        body.append("exec ").append(app.exec).append('\n');
        return body.toString();
    }

    /** Whether this desktop has to be handed a session bus, by the program its {@code Exec} names. */
    @VisibleForTesting
    static boolean needsOwnBus(@NonNull LinuxAppCatalog.LinuxApp app) {
        if (!app.session) return false;
        String binary = LinuxAppCatalog.execBinary(app.exec);
        int slash = binary.lastIndexOf('/');
        return NO_BUS_OF_THEIR_OWN.contains(slash < 0 ? binary : binary.substring(slash + 1));
    }

    /**
     * The shell line that stops the desktop on the display and waits for it to actually be gone,
     * so whatever runs next is not racing its teardown. The pid is the one
     * {@link #sessionScript}'s shell wrote down before it became the desktop, which is the only
     * handle there is — the host runs scripts and hands back exit codes, and keeps nothing to stop.
     *
     * <p>It asks first and insists afterwards: a desktop told to go closes its own clients, which
     * killing it outright would not, and the wait is bounded so this script always ends.
     */
    @NonNull
    static String stopSessionScript() {
        return stopSessionScript(null);
    }

    /**
     * {@link #stopSessionScript()}, only when the running desktop is {@code desktopId}
     * ({@link #SESSION_DESKTOP_VAR}): any other desktop, and its pid file, are left alone. Null
     * stops whichever desktop runs.
     */
    @NonNull
    static String stopSessionScript(@Nullable String desktopId) {
        String pidFile = ProotDistro.singleQuote(SESSION_PID_PATH);
        String onlyThis = desktopId == null ? ""
            : "tr '\\0' '\\n' < \"/proc/$pid/environ\" 2>/dev/null | grep -qxF "
                + ProotDistro.singleQuote(SESSION_DESKTOP_VAR + "=" + desktopId) + " || exit 0\n";
        return "pid=$(cat " + pidFile + " 2>/dev/null)\n"
            + onlyThis
            + "rm -f " + pidFile + "\n"
            + "[ -n \"$pid\" ] || exit 0\n"
            // A pid file outlives its desktop; the pid may now be anyone's. Only a process that
            // carries this session's marker (its own pid, exported before it exec'd) is ours.
            + "tr '\\0' '\\n' < \"/proc/$pid/environ\" 2>/dev/null"
            + " | grep -qx \"" + SESSION_MARKER_VAR + "=$pid\" || exit 0\n"
            + "kill \"$pid\" 2>/dev/null\n"
            + "n=0\n"
            + "while [ \"$n\" -lt 40 ] && kill -0 \"$pid\" 2>/dev/null; do\n"
            + "sleep 0.25\n"
            + "n=$((n+1))\n"
            + "done\n"
            + "kill -9 \"$pid\" 2>/dev/null\n"
            + "exit 0\n";
    }

    /**
     * The shell line that starts the window manager again on {@code display}, after a desktop has
     * finished with it (D1). It needs the display named the same way everything else on it does;
     * the server hands its own {@code -xstartup} that variable, and nothing hands it to this.
     *
     * <p>It writes down the pid the way the wrapper did — this shell {@code exec}s into the
     * manager, so {@code $$} is the manager — because the next desktop stops what that file names
     * and nothing else. {@code command} is {@link X11WindowManager#startCommand}, never the
     * wrapper: that one is the server's own child and sleeps for the life of the display.
     */
    @NonNull
    static String windowManagerScript(@NonNull String command, @NonNull String display) {
        String pidFile = ProotDistro.singleQuote(X11WindowManager.WM_PID_PATH);
        return "export DISPLAY=" + display + "\n"
            + command + " &\n"
            + "wm=$!\n"
            // Only one client may hold the window-manager selection, so a manager that finds the
            // screen already taken exits at once. That is what the safety net below leans on: a
            // moment's wait tells a real start from a refusal, and a refusal must not touch the
            // pid file — writing it would name a process that is already gone, and the cleanup
            // below would then take away the file naming the manager that really is running.
            + "sleep 1\n"
            + "kill -0 \"$wm\" 2>/dev/null || exit 0\n"
            + "echo \"$wm\" > " + pidFile + "\n"
            + "wait \"$wm\"\n"
            // Ours while it ran, and nobody else's afterwards.
            + "[ \"$(cat " + pidFile + " 2>/dev/null)\" = \"$wm\" ] && rm -f " + pidFile + "\n";
    }
}
