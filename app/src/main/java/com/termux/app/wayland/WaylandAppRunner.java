package com.termux.app.wayland;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;
import android.os.SystemClock;
import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;
import android.view.Display;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.x11.X11DisplayServerState;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Opens Linux apps under Wayland Display: starts the Linux windows host when it is not running,
 * hands each waiting launch the host's socket once it runs, and brings up the Linux windows
 * screen (the Linux windows in the row, {@link LinuxWindowsController}). The app itself is run by whoever asked
 * ({@link Launch#run}), as a Termux task with the same environment X11 Display gives it.
 *
 * <p>One per process, main thread only. It stays bound to {@link LinuxWindowsService} while the
 * host runs, so it can stop the host once no window has existed for {@link #IDLE_STOP_MS} after
 * the last one closed, and lets go of it when the host stops.
 */
public final class WaylandAppRunner {

    private static final String LOG_TAG = "TLWayland";

    /**
     * The directory the host's socket is in: the prefix's tmp itself, Termux's usual runtime
     * directory, beside the X sockets (see {@link LinuxWindowsEnv}).
     */
    public static final String SOCKET_DIR = TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH;
    /** The socket the host listens on, in {@link #SOCKET_DIR}. */
    public static final String SOCKET_NAME = "wayland-0";
    /** The service's process, as {@code android:process} names it in the manifest. */
    private static final String HOST_PROCESS_SUFFIX = ":linuxwindows";

    /** How long a tap waits for the host to run before it is given up on. */
    @VisibleForTesting static final long START_TIMEOUT_MS = 15_000L;
    /** How long the host runs with no window after the last one closed. */
    @VisibleForTesting static final long IDLE_STOP_MS = 30_000L;

    /** One app waiting for the host. Main thread. */
    public interface Launch {
        /**
         * The host runs: start the app. {@code waylandDisplay} is the socket's absolute path, for
         * {@code WAYLAND_DISPLAY}; {@code xDisplay} the host's Xwayland display for {@code DISPLAY},
         * or null when it is not known.
         */
        void run(@NonNull String waylandDisplay, @Nullable String xDisplay);

        /** The host did not come up; the app was not started. */
        void failed();

        /**
         * The app's identity, for telling a second tap on an app whose window is open from a first
         * (its catalogue id); null for a launch that is never matched to a window.
         */
        @Nullable
        default String key() {
            return null;
        }

        /** The app's catalogue id, set for a launch without a {@link #key} too; null when it has none. */
        @Nullable
        default String app() {
            return key();
        }

        /** What the app is called. */
        @Nullable
        default String name() {
            return null;
        }
    }

    @Nullable private static WaylandAppRunner sShared;

    /** The process's runner. Main thread only. */
    @NonNull
    public static WaylandAppRunner shared(@NonNull Context context) {
        if (sShared == null) sShared = new WaylandAppRunner(context);
        return sShared;
    }

    /** The absolute socket path apps get as {@code WAYLAND_DISPLAY}. */
    @NonNull
    public static String socketPath() {
        return SOCKET_DIR + "/" + SOCKET_NAME;
    }

    @NonNull private final Context context;
    @NonNull private final Handler main = new Handler(Looper.getMainLooper());
    @NonNull private final List<Launch> pending = new ArrayList<>();

    @Nullable private ILinuxWindows service;
    @Nullable private IBinder binder;
    private boolean bound;
    /** This runner started the service (not only bound it), so it is the one to stop it. */
    private boolean serviceStarted;
    /** This runner asked the host to start and has not heard it run or fail since. */
    private boolean startAsked;
    private boolean running;
    /** The host has told this binding its state at least once (the replay after addCallback). */
    private boolean stateKnown;
    /**
     * The host said STARTING since this runner asked it to start, so a STOPPED now is the answer
     * to that start and not a state from before it.
     */
    private boolean startingSeen;
    /** Xwayland's display the host last reported (":0"); null when none. */
    @Nullable private String xDisplay;
    /**
     * Gave up waiting for Xwayland's display (the wait ran out, or Xwayland failed or went): no
     * launch waits for it again until the host stops. A display reported late still reaches the
     * launches after it; one that failed or went never comes back in the same host run.
     */
    private boolean xWaitExpired;
    /**
     * This runner started the host before Xwayland was installed: it has none to give, however long a
     * launch waits, until it is started again ({@link #restartForXwayland}).
     */
    private boolean startedWithoutXwayland;
    /** When this runner last started an app in the host ({@link #runInHost}); uptime. */
    private long lastRunAt = -IDLE_STOP_MS;
    /** Live windows, counted from the host's callbacks; reset on every (re)attach. */
    private int windows;
    /** Which window is which launched app; see {@link LinuxAppWindowMatcher}. Main thread. */
    @NonNull private final LinuxAppWindowMatcher matcher =
        new LinuxAppWindowMatcher(WaylandAppRunner::parentPid);
    /** Wayland Display is the main setting: new shells get its variables. Owns nothing else. */
    private boolean waylandChosen;
    /** The socket the launcher listens on whenever the build has Wayland Display; null until then. */
    @Nullable private WaylandSocketOwner socketOwner;
    /** A client is waiting on the launcher's socket for the host to start. */
    private boolean connectionWaiting;
    /** Scales chosen on the rail for windows with no app to keep them (started from a shell); by window id. Main thread. */
    @NonNull private final java.util.Map<Long, Float> windowScales = new java.util.HashMap<>();
    /** The host's replay after this binding's addCallback is over; launches wait for it. Main thread. */
    private boolean replayEnded;
    /** Apps this process asked the host to run ({@link #runInHost}), by token, until they exit. Main thread. */
    @NonNull private final java.util.Map<Long, AppRun> runs = new java.util.HashMap<>();
    /** Apps the host runs that an earlier launcher process started: token to tag. Main thread. */
    @NonNull private final java.util.Map<Long, String> survivors = new java.util.HashMap<>();
    @Nullable private WindowAppListener windowAppListener;
    @Nullable private SurvivorListener survivorListener;
    @Nullable private DesktopWindowListener desktopWindowListener;
    /**
     * Keys of the Wayland desktops the host runs ({@link LinuxAppTag#waylandDesktop}), started by
     * this process or an earlier one, until they exit: their windows are the desktop. Main thread.
     */
    @NonNull private final java.util.Set<String> waylandDesktops = new java.util.HashSet<>();
    /** Makes tokens unique within this process; the clock makes them unique across processes. */
    private int tokenCount;

    /** The exit code a run is told when the host went away before it heard the app's own. */
    public static final int EXIT_HOST_GONE = -2;

    /** One app run in the host ({@link #runInHost}). Main thread. */
    public interface AppRun {
        /** Its process is running as {@code pid}. */
        void started(int pid);

        /**
         * It ended with {@code exitCode} (128 + n for signal n), -1 when it could not start, or
         * {@link #EXIT_HOST_GONE} when the host went before its exit was heard.
         */
        void exited(int exitCode);
    }

    /** Told when a window's app or kept scale comes back from the host after a restart. Main thread. */
    public interface WindowAppListener {
        void windowAppRestored(long id);
    }

    /**
     * Told of the apps the host runs that an earlier launcher process started ({@link LinuxAppTag}),
     * so a restarted launcher can know them again. Main thread.
     */
    public interface SurvivorListener {
        /** Running as {@code pid}; may be told again for the same token after a reconnect. */
        void survivorRunning(long token, @NonNull String tag, int pid);

        /** Ended with {@code exitCode}, or {@link #EXIT_HOST_GONE}. */
        void survivorExited(long token, @NonNull String tag, int exitCode);
    }

    /** Told when the last window of a running Wayland desktop closes. Main thread. */
    public interface DesktopWindowListener {
        void waylandDesktopWindowClosed(@NonNull String key);
    }

    private final Runnable startTimeout = () -> {
        if (!pending.isEmpty()) {
            Log.w(LOG_TAG, "the host did not run within " + START_TIMEOUT_MS + " ms");
            failPending();
        }
    };

    private final Runnable xWaitTimeout = () -> {
        Log.w(LOG_TAG, "Xwayland reported no display within " + START_TIMEOUT_MS + " ms; launching without DISPLAY");
        xWaitExpired = true;
        dispatchPending();
    };

    private final Runnable idleStop = this::stopIfIdle;

    private final Runnable connectionTimeout = () -> {
        if (!connectionWaiting) return;
        Log.w(LOG_TAG, "the host did not run within " + START_TIMEOUT_MS + " ms for a waiting client");
        connectionWaiting = false;
        rearmSocket();
    };

    private final IBinder.DeathRecipient death = () -> main.post(this::onHostGone);

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder b) {
            binder = b;
            service = ILinuxWindows.Stub.asInterface(b);
            windows = 0;
            // The host replays its live windows next, with their notes and its processes.
            matcher.clearWindows();
            windowScales.clear();
            replayEnded = false;
            try {
                b.linkToDeath(death, 0);
                service.addCallback(callback);
            } catch (RemoteException e) {
                onHostGone();
                return;
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            onHostGone();
        }
    };

    private final ILinuxWindowsCallback.Stub callback = new ILinuxWindowsCallback.Stub() {
        @Override
        public void onAttached(int interfaceVersion, int hostPid) {
            main.post(() -> attached(interfaceVersion));
        }

        @Override
        public void onHostState(int state, String message) {
            main.post(() -> hostState(state, message));
        }

        @Override
        public void onXDisplay(String display) {
            main.post(() -> xDisplayReported(display));
        }

        @Override
        public void onClipboardText(String text) {}

        @Override
        public void onFullscreenRequest(long id, boolean fullscreen) {}

        @Override
        public void onMoveRequest(long id) {}

        @Override
        public void onWindowMenuRequest(long id) {}

        @Override
        public void onTextInput(long id, boolean active, int contentHint, int contentPurpose) {}

        @Override
        public void onActivationRequest(long id) {}

        @Override
        public void onIdleInhibit(long id, boolean inhibited) {}

        @Override
        public void onAttention(long id, boolean on) {}

        @Override
        public void onWindowIcon(long id, String name, int edge, int[] argb) {}

        @Override
        public void onWindowLayer(long id, int anchor, int keyboard, int marginTop, int marginRight,
                                  int marginBottom, int marginLeft, int width, int height) {}

        @Override
        public void onWindowCreated(long id, String title, String appId, int clientPid, int flags, long parentId) {
            main.post(() -> {
                windows++;
                main.removeCallbacks(idleStop);
                matcher.windowCreated(id, clientPid, (flags & ILinuxWindows.WINDOW_X11) != 0,
                    SystemClock.uptimeMillis());
                // The host keeps the match for a launcher that restarts while the app runs; a
                // replayed window's own note follows it.
                if ((flags & ILinuxWindows.WINDOW_REPLAYED) == 0 && matcher.keyFor(id) != null) sendNote(id);
                // A new window gets its place in the row from the Linux windows' controller,
                // which hears the host itself (spec #384).
            });
        }

        @Override
        public void onWindowChanged(long id, String title, String appId, int width, int height) {}

        @Override
        public void onWindowDestroyed(long id) {
            main.post(() -> {
                String key = matcher.keyFor(id);
                matcher.windowDestroyed(id);
                // Closing a Wayland desktop's window ends the desktop: a nested compositor whose
                // window is gone keeps running with no output, so its runner stops it.
                if (key != null && waylandDesktops.contains(key) && matcher.windowFor(key) < 0
                        && desktopWindowListener != null) {
                    desktopWindowListener.waylandDesktopWindowClosed(key);
                }
                windowScales.remove(id);
                if (windows > 0) windows--;
                if (windows == 0) armIdleStop();
            });
        }

        @Override
        public void onAppStarted(long token, String tag, int pid) {
            main.post(() -> appStarted(token, tag, pid));
        }

        @Override
        public void onAppExited(long token, String tag, int exitCode) {
            main.post(() -> appExited(token, tag, exitCode));
        }

        @Override
        public void onWindowNote(long id, String note) {
            main.post(() -> windowNote(id, note));
        }

        // The launcher's view of a window's layer is the controller's (LinuxLayers).
        @Override
        public void onSurfacePresented(long id, int token) {}

        @Override
        public void onWindowOpaque(long id, boolean opaque) {}

        @Override
        public void onWindowClearCorner(long id, int px) {}

        @Override
        public void onWindowLeastSize(long id, int width, int height) {}

        @Override
        public void onWindowEdgeRows(long id, int top, int bottom) {}

        @Override
        public void onLayerBytes(long id, long bytes) {}

        @Override
        public void onLayerLost(long id) {}

        @Override
        public void onPointerIcon(long id, int icon) {}

        @Override
        public void onWindowPicture(long id, int width, int height, int[] argb) {}

        @Override
        public void onIdleStopRefused() {
            main.post(WaylandAppRunner.this::idleStopRefused);
        }

        @Override
        public void onReplayEnd() {
            main.post(() -> {
                if (service == null) return;
                replayEnded = true;
                if (running) dispatchPending();
            });
        }
    };

    private void appStarted(long token, @Nullable String tag, int pid) {
        if (service == null) return;
        AppRun run = runs.get(token);
        if (run != null) {
            if (pid > 0) run.started(pid);
            return;
        }
        if (tag == null) return;
        LinuxAppTag.Parsed parsed = LinuxAppTag.parse(tag);
        if (parsed == null) return;
        // Started by an earlier launcher process: its windows come back by their notes, and a
        // native window by its pid as well.
        if ((!parsed.desktop || parsed.wayland) && pid > 0) matcher.started(parsed.key, pid);
        if (parsed.wayland) waylandDesktops.add(parsed.key);
        survivors.put(token, tag);
        if (survivorListener != null) survivorListener.survivorRunning(token, tag, pid);
    }

    private void appExited(long token, @Nullable String tag, int exitCode) {
        LinuxAppTag.Parsed parsed = LinuxAppTag.parse(tag);
        if (parsed != null && parsed.wayland) waylandDesktops.remove(parsed.key);
        AppRun run = runs.remove(token);
        if (run != null) {
            run.exited(exitCode);
            return;
        }
        String known = survivors.remove(token);
        if (known != null && survivorListener != null) survivorListener.survivorExited(token, known, exitCode);
    }

    /** A replayed window's note: the app it was opened for, or the scale kept for it. */
    private void windowNote(long id, @Nullable String note) {
        if (service == null) return;
        LinuxAppTag.Note parsed = LinuxAppTag.parseNote(note);
        if (parsed == null) return;
        if (parsed.key != null) matcher.restore(id, parsed.key);
        if (parsed.scale > 0f) windowScales.put(id, parsed.scale);
        if (windowAppListener != null) windowAppListener.windowAppRestored(id);
    }

    /** Tells the host what to keep for window {@code id}: its app, or the scale kept for it. */
    private void sendNote(long id) {
        ILinuxWindows s = service;
        if (s == null) return;
        Float scale = windowScales.get(id);
        String note = LinuxAppTag.note(matcher.keyFor(id), scale == null ? 0f : scale);
        try {
            s.setWindowNote(id, note);
        } catch (RemoteException ignored) {
        }
    }

    /** Every run and survivor still waiting for its exit hears that the host went. */
    private void endRuns() {
        if (!runs.isEmpty()) {
            List<AppRun> gone = new ArrayList<>(runs.values());
            runs.clear();
            for (AppRun run : gone) run.exited(EXIT_HOST_GONE);
        }
        if (!survivors.isEmpty()) {
            java.util.Map<Long, String> gone = new java.util.HashMap<>(survivors);
            survivors.clear();
            if (survivorListener == null) return;
            for (java.util.Map.Entry<Long, String> e : gone.entrySet()) {
                survivorListener.survivorExited(e.getKey(), e.getValue(), EXIT_HOST_GONE);
            }
        }
    }

    /**
     * Runs {@code script} for the app tagged {@code tag} ({@link LinuxAppTag}) as a child of the
     * host's process, with the environment a Termux task gets, so it outlives the launcher's
     * process; {@code run} hears its pid and exit. False, with nothing started, when the host does
     * not run or cannot be reached: the caller runs it its own way. Main thread.
     */
    public boolean runInHost(@NonNull String tag, @NonNull String logPath, @NonNull String script,
                             @NonNull AppRun run) {
        ILinuxWindows s = service;
        if (s == null || !running) return false;
        String[][] command;
        try {
            command = taskCommand(context, script);
        } catch (RuntimeException e) {
            Log.w(LOG_TAG, "cannot prepare " + tag + ": " + e);
            return false;
        }
        long token = (System.currentTimeMillis() << 12) | (tokenCount++ & 0xFFF);
        runs.put(token, run);
        lastRunAt = SystemClock.uptimeMillis();
        try {
            s.runApp(token, tag, command[0], command[1], TermuxConstants.TERMUX_HOME_DIR_PATH, logPath);
        } catch (RemoteException e) {
            runs.remove(token);
            return false;
        }
        LinuxAppTag.Parsed parsed = LinuxAppTag.parse(tag);
        if (parsed != null && parsed.wayland) waylandDesktops.add(parsed.key);
        return true;
    }

    /**
     * The argv and environment {@code script} runs with, the same a Termux task gets
     * ({@code TermuxService#createTermuxTask}): the host's shell, Termux's environment and the
     * launcher's sound server.
     */
    @NonNull
    private static String[][] taskCommand(@NonNull Context context, @NonNull String script) {
        String shell = com.termux.app.x11.NixProfile.hostShellPath();
        String[] args = {"-c", script};
        com.termux.shared.shell.command.ExecutionCommand command =
            new com.termux.shared.shell.command.ExecutionCommand(
                com.termux.shared.termux.shell.TermuxShellManager.getNextShellId(), shell, args, null,
                TermuxConstants.TERMUX_HOME_DIR_PATH,
                com.termux.shared.shell.command.ExecutionCommand.Runner.APP_SHELL.getName(), false);
        command.setShellCommandShellEnvironment = true;
        com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment environment =
            new com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment();
        String[] argv = environment.setupShellCommandArguments(shell, args);
        java.util.HashMap<String, String> env = environment.setupShellCommandEnvironment(context, command);
        java.util.HashMap<String, String> sound =
            com.termux.app.sound.LauncherSound.get(context).environmentForNewShell();
        if (sound != null) env.putAll(sound);
        List<String> list = com.termux.shared.shell.command.environment.ShellEnvironmentUtils
            .convertEnvironmentToEnviron(env);
        java.util.Collections.sort(list);
        return new String[][]{argv, list.toArray(new String[0])};
    }

    /** The one listener for windows whose app comes back after a restart; the Linux windows' controller. */
    public void setWindowAppListener(@Nullable WindowAppListener listener) {
        windowAppListener = listener;
    }

    /** Clears {@code listener} if it is still the one set. */
    public void clearWindowAppListener(@NonNull WindowAppListener listener) {
        if (windowAppListener == listener) windowAppListener = null;
    }

    /** The one listener for apps an earlier launcher process started; told at once of those known. */
    public void setDesktopWindowListener(@Nullable DesktopWindowListener listener) {
        desktopWindowListener = listener;
    }

    /**
     * Whether window {@code windowId} is a Wayland desktop's ({@link LinuxAppTag#waylandDesktop}):
     * configured in real pixels, with no Scale among its controls. Main thread.
     */
    public boolean isWaylandDesktopWindow(long windowId) {
        String key = matcher.keyFor(windowId);
        return key != null && waylandDesktops.contains(key);
    }

    public void setSurvivorListener(@Nullable SurvivorListener listener) {
        survivorListener = listener;
        if (listener == null || survivors.isEmpty()) return;
        for (java.util.Map.Entry<Long, String> e : new java.util.HashMap<>(survivors).entrySet()) {
            listener.survivorRunning(e.getKey(), e.getValue(), 0);
        }
    }

    private WaylandAppRunner(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    /**
     * Opens one app under Wayland Display: at once when the host runs, else once it does. Several
     * may wait together; each runs in the order asked.
     */
    /** The catalogue id of the app window {@code windowId} was opened for, or null when none is known. */
    @Nullable
    public String keyFor(long windowId) {
        return matcher.keyFor(windowId);
    }

    public void launch(@NonNull Launch launch) {
        String key = launch.key();
        if (key != null && running && service != null) {
            long window = matcher.windowFor(key);
            if (window >= 0) {
                // The app's window is still open: go to it, and start nothing.
                if (windowsSurface != null) windowsSurface.showWindow(window);
                return;
            }
        }
        String app = launch.app();
        if (app != null && windowsSurface != null) windowsSurface.appOpening(app, launch.name());
        pending.add(launch);
        main.removeCallbacks(idleStop);
        main.removeCallbacks(startTimeout);
        main.postDelayed(startTimeout, START_TIMEOUT_MS);
        if (service == null) {
            // The state replay after the bind brings the host up.
            if (!bound) connect();
            return;
        }
        boolean opening = !runs.isEmpty() && SystemClock.uptimeMillis() - lastRunAt < IDLE_STOP_MS;
        if (!idleStopAsked && restartForXwayland(running && startedWithoutXwayland, xwaylandBinary() != null,
                windows, opening)) {
            // The launch waits as for any stop: refused, it starts; stopped, the host starts again for it.
            Log.i(LOG_TAG, "Xwayland was installed since the host started; starting it again");
            askToStop(false);
        }
        switch (launchRoute(running, idleStopAsked, stateKnown, startAsked)) {
            case DISPATCH:
                dispatchPending();
                break;
            case START:
                // Connected to a stopped host: the state replay has come and gone.
                startHost();
                break;
            case HOLD:
            case WAIT:
                break;
        }
    }

    private void connect() {
        Intent intent = new Intent(context, LinuxWindowsService.class);
        try {
            // Started as well as bound, so the host outlives this binding.
            context.startService(intent);
            serviceStarted = true;
            bound = context.bindService(intent, connection, Context.BIND_AUTO_CREATE);
        } catch (RuntimeException e) {
            Log.w(LOG_TAG, "cannot reach the host service: " + e);
            bound = false;
        }
        if (!bound) failPending();
    }

    private void disconnect() {
        idleStopAsked = false;
        if (binder != null) {
            try {
                binder.unlinkToDeath(death, 0);
            } catch (RuntimeException ignored) {
            }
        }
        if (service != null) {
            try {
                service.removeCallback(callback);
            } catch (RemoteException ignored) {
            }
        }
        if (bound) {
            try {
                context.unbindService(connection);
            } catch (IllegalArgumentException ignored) {
            }
        }
        bound = false;
        if (serviceStarted) {
            // Unbound and no longer started: with nobody else bound the service is destroyed and
            // its process ends (LinuxWindowsService.onDestroy). The next launch starts it afresh.
            serviceStarted = false;
            try {
                context.stopService(new Intent(context, LinuxWindowsService.class));
            } catch (RuntimeException e) {
                Log.w(LOG_TAG, "cannot stop the host service: " + e);
            }
        }
        binder = null;
        service = null;
        running = false;
        startAsked = false;
        stateKnown = false;
        replayEnded = false;
        endRuns();
        windows = 0;
        matcher.clear();
        waylandDesktops.clear();
        windowScales.clear();
        xDisplay = null;
        xWaitExpired = false;
        startedWithoutXwayland = false;
        connectionWaiting = false;
        main.removeCallbacks(connectionTimeout);
        publishToSessions();
        main.removeCallbacks(idleStop);
        main.removeCallbacks(xWaitTimeout);
        rearmSocket();
    }

    /**
     * The main Display setting changed, or the launcher came up. The choice only decides which
     * variables new shells get; it never stops the host or closes anything. In a build with
     * Wayland Display the launcher listens on the socket either way, so a client started anywhere
     * finds a display and the host starts on its first connection. Main thread; never throws.
     */
    public void setWaylandChosen(boolean chosen) {
        waylandChosen = chosen;
        if (WaylandSocketPolicy.ownsSocket(com.termux.app.wayland.WaylandSupport.available())) {
            // A host an earlier launcher process left running holds its Linux apps: listen to it
            // now, so they are known again (their apps, scales, a desktop) before any tap.
            if (!bound && hostProcessRunning()) connect();
            if (socketOwner == null) socketOwner = new WaylandSocketOwner(socketPath(), main, this::onConnectionWaiting);
            if (prepareSocketDir() && socketOwner.open() && !running && !startAsked) socketOwner.arm();
        }
        publishToSessions();
    }

    private static boolean owned() {
        return WaylandSocketPolicy.ownsSocket(com.termux.app.wayland.WaylandSupport.available());
    }

    /** The socket for the host to take over, or null for it to bind the path itself. */
    @Nullable
    ParcelFileDescriptor listenSocketForHost() {
        if (!owned() || socketOwner == null) return null;
        socketOwner.disarm();
        return socketOwner.dupForHost();
    }

    /** A client connected to the launcher's socket while the host is not running: start it. */
    private void onConnectionWaiting() {
        if (!owned()) return;
        if (running || startAsked) return;
        connectionWaiting = true;
        main.removeCallbacks(idleStop);
        main.removeCallbacks(connectionTimeout);
        main.postDelayed(connectionTimeout, START_TIMEOUT_MS);
        if (service != null && stateKnown) {
            startHost();
            return;
        }
        if (!bound) connect();
    }

    /**
     * The host is not running (stopped, died, did not start): clients left waiting on the socket
     * get an error rather than waiting forever, and the next one starts the host again.
     */
    private void rearmSocket() {
        if (!owned() || socketOwner == null || running || startAsked || connectionWaiting) return;
        if (!socketOwner.isListening() && !(prepareSocketDir() && socketOwner.open())) {
            publishToSessions();
            return;
        }
        socketOwner.dropWaiting();
        socketOwner.arm();
        publishToSessions();
    }

    /**
     * Tells new terminal sessions where the display is ({@code X11DisplayServerState}): the socket
     * and Xwayland's display while the host runs, nothing once it stops. A new session starts with
     * no {@code XDG_RUNTIME_DIR} (one its rc file sets later is not known here), so it gets the
     * socket's path.
     */
    private void publishToSessions() {
        // Taken first: the environment setWaylandDisplays computes excludes this display.
        com.termux.app.x11.X11DisplayServerState.setXwaylandTaken(running ? xDisplay : null);
        X11DisplayServerState.setWaylandDisplays(
            WaylandSocketPolicy.publishesToShells(waylandChosen, running,
                socketOwner != null && socketOwner.isListening())
                ? LinuxWindowsEnv.waylandDisplay(SOCKET_DIR, SOCKET_NAME, null) : null,
            running ? xDisplay : null);
    }

    private void xDisplayReported(@Nullable String display) {
        if (service == null) return;
        XReport report = xReport(display, replayEnded, running);
        xDisplay = report == XReport.READY ? display : null;
        publishToSessions();
        if (report == XReport.NOT_YET) return;
        // Not again for this host run: a stop or a restart clears it with the rest of its state.
        if (report == XReport.GONE) xWaitExpired = true;
        main.removeCallbacks(xWaitTimeout);
        // Launches held for an idle stop wait for its answer, not for Xwayland.
        if (running && !idleStopAsked) dispatchPending();
    }

    /** What the host's report of Xwayland's display means for the launches waiting on it. */
    @VisibleForTesting
    enum XReport {
        /** Xwayland is ready: launches go with DISPLAY. */
        READY,
        /** Xwayland will not come up for this host run: launches go without DISPLAY. */
        GONE,
        /** Nothing to act on yet: launches keep waiting for Xwayland. */
        NOT_YET
    }

    /**
     * A running host reports an empty display, outside the replay, only when Xwayland failed to
     * start or went: a stop or a death sends its state first ({@code LinuxWindowsService}). The
     * replay's empty display is the host's state as it stands, which is also how a starting
     * Xwayland looks.
     */
    @VisibleForTesting
    static XReport xReport(@Nullable String display, boolean replayEnded, boolean running) {
        if (display != null && !display.isEmpty()) return XReport.READY;
        return replayEnded && running ? XReport.GONE : XReport.NOT_YET;
    }

    private void attached(int interfaceVersion) {
        if (interfaceVersion == ILinuxWindows.VERSION) return;
        Log.w(LOG_TAG, "host speaks version " + interfaceVersion + ", the launcher " + ILinuxWindows.VERSION);
        failPending();
        disconnect();
    }

    private void hostState(int state, @Nullable String message) {
        if (service == null) return;
        stateKnown = true;
        switch (state) {
            case ILinuxWindows.STATE_RUNNING: {
                // A host this runner started: windows from here on are new.
                running = true;
                startAsked = false;
                boolean forConnection = pending.isEmpty();
                connectionWaiting = false;
                main.removeCallbacks(connectionTimeout);
                if (socketOwner != null) socketOwner.disarm();
                publishToSessions();
                dispatchPending();
                // Started for a client of the socket: stop again if it never opens a window.
                if (forConnection && windows == 0) armIdleStop();
                break;
            }
            case ILinuxWindows.STATE_STARTING:
                startingSeen = true;
                break;
            case ILinuxWindows.STATE_STOPPED:
            case ILinuxWindows.STATE_DIED:
                running = false;
                idleStopAsked = false;
                windows = 0;
                matcher.clear();
                waylandDesktops.clear();
                windowScales.clear();
                xDisplay = null;
                xWaitExpired = false;
                publishToSessions();
                main.removeCallbacks(idleStop);
                main.removeCallbacks(xWaitTimeout);
                switch (onHostStopped(startAsked, startingSeen, pending.isEmpty(), connectionWaiting)) {
                    case IGNORE:
                        // A state from before this runner's start; the start's own answer follows.
                        break;
                    case RELEASE:
                        // Nothing to open: let go, so the host's process can end.
                        disconnect();
                        break;
                    case RESTART:
                        startHost();
                        break;
                    default:
                        Log.w(LOG_TAG, "the host did not start: " + message);
                        failPending();
                        connectionWaiting = false;
                        disconnect();
                        break;
                }
                break;
            default:
                // STATE_UNAVAILABLE: this build has no host.
                failPending();
                disconnect();
                break;
        }
    }

    /** What a stopped or died host asks of the runner. */
    @VisibleForTesting
    enum StoppedAction {
        /** A state from before the runner's start; wait for the start's own answer. */
        IGNORE,
        /** Nothing is waiting: unbind and stop the service, so its process ends. */
        RELEASE,
        /** Something is waiting and no start is in flight: bind stays, start again. */
        RESTART,
        /** The start asked for did not come up: fail the launches, then release. */
        FAIL
    }

    @VisibleForTesting
    @NonNull
    static StoppedAction onHostStopped(boolean startAsked, boolean startingSeen, boolean pendingEmpty,
                                       boolean connectionWaiting) {
        if (startAsked && !startingSeen) return StoppedAction.IGNORE;
        if (pendingEmpty && !connectionWaiting) return StoppedAction.RELEASE;
        return startAsked ? StoppedAction.FAIL : StoppedAction.RESTART;
    }

    /** The host process died or the binding broke. */
    private void onHostGone() {
        boolean wasConnected = service != null || bound;
        disconnect();
        if (wasConnected) failPending();
    }

    /** One notice per launcher process when the keyboard layout data is missing. */
    private static final java.util.concurrent.atomic.AtomicBoolean KEYMAP_NOTICED =
        new java.util.concurrent.atomic.AtomicBoolean();

    private void startHost() {
        if (service == null) return;
        if (!prepareSocketDir()) {
            failPending();
            connectionWaiting = false;
            main.removeCallbacks(connectionTimeout);
            if (socketOwner != null) socketOwner.dropWaiting();
            return;
        }
        startAsked = true;
        startingSeen = false;
        HostStart start = hostStart(context);
        startedWithoutXwayland = start.xwaylandBinary == null;
        if (start.xkbConfigRoot == null && KEYMAP_NOTICED.compareAndSet(false, true)) {
            com.termux.app.notice.AppNotice.show(context,
                com.termux.app.notice.AppNoticeItem.Kind.INFO,
                context.getString(com.termux.R.string.linux_keymap_missing_title),
                context.getString(com.termux.R.string.linux_keymap_missing_sub), true);
        }
        try {
            service.start(SOCKET_DIR, start.xkbConfigRoot, start.xwaylandBinary, start.width,
                start.height, start.scale, start.framePeriodNanos, listenSocketForHost());
        } catch (RemoteException e) {
            onHostGone();
        }
    }

    /** Makes the socket's directory (the prefix's tmp) with the runtime directory's 0700; false when it cannot be made. */
    private static boolean prepareSocketDir() {
        File dir = new File(SOCKET_DIR);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            Log.w(LOG_TAG, "cannot create " + SOCKET_DIR);
            return false;
        }
        try {
            Os.chmod(SOCKET_DIR, 0700);
        } catch (ErrnoException e) {
            Log.w(LOG_TAG, "chmod " + SOCKET_DIR + ": " + e.getMessage());
        }
        return true;
    }

    private void dispatchPending() {
        // A host that was already running is still replaying what it runs (onReplayEnd runs this
        // again): an app whose window it replays is gone to, not started a second time.
        if (pending.isEmpty() || !replayEnded) return;
        main.removeCallbacks(startTimeout);
        if (xDisplay == null && !xWaitExpired && !startedWithoutXwayland && xwaylandBinary() != null) {
            // Xwayland was asked for and has not reported its display yet; the report runs this again.
            main.removeCallbacks(xWaitTimeout);
            main.postDelayed(xWaitTimeout, START_TIMEOUT_MS);
            return;
        }
        main.removeCallbacks(xWaitTimeout);
        List<Launch> launches = new ArrayList<>(pending);
        pending.clear();
        String wayland = socketPath();
        String x = xwaylandDisplay();
        for (Launch launch : launches) {
            String key = launch.key();
            long open = key == null ? -1L : matcher.windowFor(key);
            if (open >= 0) {
                if (windowsSurface != null) windowsSurface.showWindow(open);
                continue;
            }
            if (key != null) matcher.launched(key, SystemClock.uptimeMillis());
            launch.run(wayland, x);
        }
    }

    private void failPending() {
        main.removeCallbacks(startTimeout);
        main.removeCallbacks(xWaitTimeout);
        startAsked = false;
        if (pending.isEmpty()) return;
        List<Launch> launches = new ArrayList<>(pending);
        pending.clear();
        for (Launch launch : launches) launch.failed();
    }

    private void armIdleStop() {
        idleRefusals = 0;
        armIdleTimer();
    }

    private void armIdleTimer() {
        main.removeCallbacks(idleStop);
        if (running) main.postDelayed(idleStop, IDLE_STOP_MS);
    }

    /**
     * How many times in a row the host may refuse an idle stop before a window that is not drawn
     * yet stops counting: a program that created a window and never draws it holds the host for
     * this many more periods of IDLE_STOP_MS, not for good, and the timer ends there.
     */
    @VisibleForTesting static final int IDLE_REFUSALS_MAX = 4;

    /** What the idle timer does when it fires. The host decides either stop it is asked for. */
    @VisibleForTesting
    enum IdleAction {
        /** A window is open or one of the launcher's own launches waits: nothing. */
        NONE,
        /** Ask the host to stop unless a client has a window open or opening. */
        ASK,
        /**
         * Ask the host to stop unless a window is open: it refused IDLE_REFUSALS_MAX times for
         * one that never drew. A window that drew in the meantime, which the launcher may not
         * have heard of yet, still holds it.
         */
        ASK_OPEN_ONLY
    }

    /**
     * {@code windows} is the launcher's count of announced windows, {@code refusals} how often
     * the host refused in a row since that count last reached 0.
     */
    @VisibleForTesting
    static IdleAction idleAction(boolean running, int windows, boolean pendingLaunches, int refusals) {
        if (!running || windows > 0 || pendingLaunches) return IdleAction.NONE;
        return refusals >= IDLE_REFUSALS_MAX ? IdleAction.ASK_OPEN_ONLY : IdleAction.ASK;
    }

    /** Where a launch asked for on a bound host goes. */
    @VisibleForTesting
    enum LaunchRoute {
        /** The host runs: start the app now. */
        DISPATCH,
        /**
         * An idle stop is with the host and not answered: the launch waits. Refused, it starts;
         * stopped, the host is started again for it ({@link #onHostStopped}).
         */
        HOLD,
        /** The host is stopped: start it. */
        START,
        /** A start or the state replay is on its way and brings the launch along. */
        WAIT
    }

    @VisibleForTesting
    static LaunchRoute launchRoute(boolean running, boolean idleStopAsked, boolean stateKnown, boolean startAsked) {
        if (running) return idleStopAsked ? LaunchRoute.HOLD : LaunchRoute.DISPATCH;
        return stateKnown && !startAsked ? LaunchRoute.START : LaunchRoute.WAIT;
    }

    /** Refusals in a row; see {@link #idleAction}. */
    private int idleRefusals;

    /** An idle stop was sent and neither a refusal nor the host's stop came back yet. */
    private boolean idleStopAsked;

    private void stopIfIdle() {
        if (service == null || idleStopAsked) return;
        IdleAction action = idleAction(running, windows, !pending.isEmpty(), idleRefusals);
        if (action == IdleAction.NONE) return;
        boolean openOnly = action == IdleAction.ASK_OPEN_ONLY;
        Log.i(LOG_TAG, openOnly
            ? "a Linux window never opened; stopping the host unless one is open"
            : "no Linux window for " + IDLE_STOP_MS + " ms; stopping the host if no window is opening");
        askToStop(openOnly);
    }

    private void askToStop(boolean openOnly) {
        try {
            service.stopIfIdle(openOnly);
            idleStopAsked = true;
        } catch (RemoteException ignored) {
        }
    }

    /**
     * Whether a launch first has the host started again, for the Xwayland installed since it started
     * ({@code without}): not while a window is open or an app is on its way to one, which the stop would end.
     */
    @VisibleForTesting
    static boolean restartForXwayland(boolean without, boolean installed, int windows, boolean opening) {
        return without && installed && windows == 0 && !opening;
    }

    /** Whether X11 apps get a display only once the open Linux apps are closed: Xwayland came after the host. */
    public boolean xwaylandWaitsForClose() {
        return running && startedWithoutXwayland && xwaylandBinary() != null;
    }

    /** The host kept running: a window is opening, or one was announced on the way here. */
    private void idleStopRefused() {
        if (!idleStopAsked) return;
        idleStopAsked = false;
        idleRefusals++;
        Log.i(LOG_TAG, "a Linux window is open or opening; not stopping the host (" + idleRefusals + ")");
        if (!pending.isEmpty()) {
            // A launch asked for while the stop was with the host.
            dispatchPending();
        } else if (windows == 0) {
            armIdleTimer();
        }
    }

    /**
     * The X display the host's Xwayland serves, for {@code DISPLAY}, as the host reported it
     * ({@link ILinuxWindowsCallback#onXDisplay}); null when none came, and an X11-only app then
     * has no display.
     */
    @Nullable
    private String xwaylandDisplay() {
        return xDisplay;
    }

    /**
     * The app window {@code windowId} was opened for: the launch key, which is the catalogue
     * app's id ({@code LinuxAppCatalog.LinuxApp#id}, the key of its per-app settings); null for a
     * window started from a shell or not yet matched. Main thread.
     */
    @Nullable
    public String appFor(long windowId) {
        return matcher.keyFor(windowId);
    }

    /**
     * The app a window of process {@code clientPid} belongs to, as {@link #appFor} will say once the
     * window is matched; null when no launch had that process. Main thread.
     */
    @Nullable
    public String appOfProcess(int clientPid) {
        return matcher.keyByPid(clientPid);
    }

    /**
     * The scale chosen on the rail for window {@code windowId} when it has no app to store it
     * for ({@link #appFor} null), kept while the window is open; 0 when none. Main thread.
     */
    public float windowScale(long windowId) {
        Float scale = windowScales.get(windowId);
        return scale == null ? 0f : scale;
    }

    /** Keeps {@code scale} for window {@code windowId} while it is open; main thread. */
    public void setWindowScale(long windowId, float scale) {
        if (scale > 0f) windowScales.put(windowId, scale);
        else windowScales.remove(windowId);
        sendNote(windowId);
    }

    /** A launch started process {@code pid} for the app {@code key}; main thread. */
    public void processStarted(@NonNull String key, int pid) {
        matcher.started(key, pid);
    }

    /** The parent of {@code pid} from /proc, or 0 when it is gone or unreadable. */
    private static int parentPid(int pid) {
        try {
            byte[] bytes = java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("/proc/" + pid + "/stat"));
            return LinuxAppWindowMatcher.parentFromStat(new String(bytes, java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.io.IOException | RuntimeException e) {
            return 0;
        }
    }

    /**
     * Where Linux windows show (spec #384): the row's controller, set while the launcher's
     * activity lives; null otherwise.
     */
    public interface WindowsSurface {
        /** Goes to window {@code id}; false when it is not open there. */
        boolean showWindow(long id);

        /** The user opened {@code app}, called {@code name}: its window comes up in a while. */
        void appOpening(@NonNull String app, @Nullable String name);
    }

    @Nullable private WindowsSurface windowsSurface;

    /** The Linux windows' place on screen; null when the activity is gone. Main thread. */
    public void setWindowsSurface(@Nullable WindowsSurface surface) {
        windowsSurface = surface;
    }

    /** Whether the host's process is alive (one of this app's own, so it is listed). */
    private boolean hostProcessRunning() {
        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return false;
        List<ActivityManager.RunningAppProcessInfo> processes = am.getRunningAppProcesses();
        if (processes == null) return false;
        String name = context.getPackageName() + HOST_PROCESS_SUFFIX;
        for (ActivityManager.RunningAppProcessInfo process : processes) {
            if (name.equals(process.processName)) return true;
        }
        return false;
    }

    /** What the host is started with; the Linux windows screen's developer Start uses it too. */
    static final class HostStart {
        @Nullable final String xkbConfigRoot;
        @Nullable final String xwaylandBinary;
        final int width;
        final int height;
        final float scale;
        final long framePeriodNanos;

        HostStart(@Nullable String xkbConfigRoot, @Nullable String xwaylandBinary, int width,
                  int height, float scale, long framePeriodNanos) {
            this.xkbConfigRoot = xkbConfigRoot;
            this.xwaylandBinary = xwaylandBinary;
            this.width = width;
            this.height = height;
            this.scale = scale;
            this.framePeriodNanos = framePeriodNanos;
        }
    }

    /**
     * The prefix's keymap data and {@code Xwayland} (each null when missing), and the default
     * display's real size and refresh period with the output scale ({@link LinuxDisplayScale#current}:
     * the screen's density, which X apps under Xwayland keep).
     */
    @NonNull
    static HostStart hostStart(@NonNull Context context) {
        File xkb = new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH + "/share/X11/xkb");
        String xkbRoot = xkb.isDirectory() ? xkb.getAbsolutePath() : null;
        String xwayland = xwaylandBinary();
        if (xwayland == null) Log.w(LOG_TAG, "no executable Xwayland; X11 apps have no display");
        float scale = LinuxDisplayScale.current(context);
        Point size = new Point();
        long framePeriodNanos = 0L;
        DisplayManager displays = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
        Display display = displays == null ? null : displays.getDisplay(Display.DEFAULT_DISPLAY);
        if (display != null) {
            display.getRealSize(size);
            float refresh = display.getRefreshRate();
            framePeriodNanos = framePeriodNanos(refresh);
        }
        return new HostStart(xkbRoot, xwayland, size.x, size.y, scale, framePeriodNanos);
    }

    /** The prefix's Xwayland when it is executable; null otherwise. */
    @Nullable
    public static String xwaylandBinary() {
        File bin = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/Xwayland");
        return bin.canExecute() ? bin.getAbsolutePath() : null;
    }

    /** The host's frame tick for a display refreshing {@code refreshHz} times a second; 0 means 60 Hz. */
    static long framePeriodNanos(float refreshHz) {
        return refreshHz > 1f ? (long) (1_000_000_000L / refreshHz) : 0L;
    }
}
