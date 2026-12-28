package com.termux.app;

import android.annotation.SuppressLint;
import com.termux.app.network.AndroidDnsMirror;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.net.wifi.WifiManager;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.system.Os;
import android.system.OsConstants;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import com.termux.R;
import com.termux.app.event.SystemEventReceiver;
import com.termux.app.terminal.TermuxTerminalSessionActivityClient;
import com.termux.app.terminal.TermuxTerminalSessionServiceClient;
import com.termux.shared.termux.plugins.TermuxPluginUtils;
import com.termux.shared.data.IntentUtils;
import com.termux.shared.net.uri.UriUtils;
import com.termux.shared.errors.Errno;
import com.termux.shared.shell.ShellUtils;
import com.termux.shared.shell.command.runner.app.AppShell;
import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties;
import com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment;
import com.termux.shared.termux.shell.TermuxShellUtils;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_SERVICE;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.shell.TermuxShellManager;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.shared.termux.terminal.TermuxTerminalSessionClientBase;
import com.termux.shared.logger.Logger;
import com.termux.shared.notification.NotificationUtils;
import com.termux.shared.android.PermissionUtils;
import com.termux.shared.data.DataUtils;
import com.termux.shared.shell.command.ExecutionCommand;
import com.termux.shared.shell.command.ExecutionCommand.Runner;
import com.termux.shared.shell.command.ExecutionCommand.ShellCreateMode;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TerminalSessionClient;
import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntConsumer;

/**
 * A service holding a list of {@link TermuxSession} in {@link TermuxShellManager#mTermuxSessions} and background {@link AppShell}
 * in {@link TermuxShellManager#mTermuxTasks}, showing a foreground notification while running so that it is not terminated.
 * The user interacts with the session through {@link TermuxActivity}, but this service may outlive
 * the activity when the user or the system disposes of the activity. In that case the user may
 * restart {@link TermuxActivity} later to yet again access the sessions.
 * <p/>
 * In order to keep both terminal sessions and spawned processes (who may outlive the terminal sessions) alive as long
 * as wanted by the user this service is a foreground service, {@link Service#startForeground(int, Notification)}.
 * <p/>
 * Optionally may hold a wake and a wifi lock, in which case that is shown in the notification - see
 * {@link #buildNotification()}.
 */
public final class TermuxService extends Service implements AppShell.AppShellClient, TermuxSession.TermuxSessionClient {

    /**
     * This service is only bound from inside the same process and never uses IPC.
     */
    class LocalBinder extends Binder {

        public final TermuxService service = TermuxService.this;
    }

    private final IBinder mBinder = new LocalBinder();

    private final Handler mHandler = new Handler(Looper.getMainLooper());

    /**
     * The full implementation of the {@link TerminalSessionClient} interface to be used by {@link TerminalSession}
     * that holds activity references for activity related functions.
     * Note that the service may often outlive the activity, so need to clear this reference.
     */
    private TermuxTerminalSessionActivityClient mTermuxTerminalSessionActivityClient;

    /**
     * Every activity client currently attached, so a second activity instance (a launch on another
     * display) coming and going hands the sessions back to the first instead of to nobody.
     */
    private final com.termux.app.terminal.TerminalSessionClientRoster<TermuxTerminalSessionActivityClient>
        mActivityClientRoster = new com.termux.app.terminal.TerminalSessionClientRoster<>();

    /**
     * The basic implementation of the {@link TerminalSessionClient} interface to be used by {@link TerminalSession}
     * that does not hold activity references and only a service reference.
     */
    private final TermuxTerminalSessionServiceClient mTermuxTerminalSessionServiceClient = new TermuxTerminalSessionServiceClient(this);

    /**
     * Termux app shared properties manager, loaded from termux.properties
     */
    private TermuxAppSharedProperties mProperties;

    /**
     * Termux app shell manager
     */
    private TermuxShellManager mShellManager;

    /**
     * The wake lock and wifi lock are always acquired and released together.
     */
    private PowerManager.WakeLock mWakeLock;

    private WifiManager.WifiLock mWifiLock;

    /** The handle of the pane that asked for the wake lock last; null when none did (the notification's button). */
    @Nullable private String mWakeLockPane;
    private final WakeLockAsker mWakeLockAsker = new WakeLockAsker();

    /**
     * If the user has executed the {@link TERMUX_SERVICE#ACTION_STOP_SERVICE} intent.
     */
    boolean mWantsToStop = false;

    private static final String LOG_TAG = "TermuxService";

    /**
     * Marks the styling broadcast sent for the first shell, so the activity can tell it from a
     * reload asked for by Settings, launcherctl or Termux:Styling and skip it when nothing it
     * styled from can have changed.
     */
    static final String EXTRA_FIRST_SESSION_RESTYLE = "first_session_restyle";

    @Override
    public void onCreate() {
        LifecycleTrail.service("create", null);
        Logger.logVerbose(LOG_TAG, "onCreate");
        // Get Termux app SharedProperties without loading from disk since TermuxApplication handles
        // load and TermuxActivity handles reloads
        mProperties = TermuxAppSharedProperties.getProperties();
        mShellManager = TermuxShellManager.getShellManager();
        AppInSight.listen(mSight);
        mWakeLockAsker.watch();
        com.termux.app.install.InstallRun.get(this).addListener(mInstalls);
        mInstalling = com.termux.app.install.InstallRun.isBusy();
        settleNotification();
        SystemEventReceiver.registerPackageUpdateEvents(this);
        autostartEmbeddedDisplay();
        openWaylandSocket();
        // Linux programs' resolver file follows Android's active network; fails soft.
        AndroidDnsMirror.get(this).start();
    }

    /**
     * Wayland Display listens on its socket from the moment the launcher's process is up, not
     * only once the home screen was shown. Posted, so it never delays this service coming up;
     * the runner fails soft, and this service lives in the main process only.
     */
    private void openWaylandSocket() {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            try {
                if (!com.termux.app.wayland.WaylandSupport.available()) {
                    com.termux.app.wayland.WaylandSupport.clearLeftovers(this);
                    return;
                }
                com.termux.app.wayland.WaylandAppRunner.shared(this).setWaylandChosen(
                    com.termux.app.wayland.LinuxDisplayBackend.current(this)
                        == com.termux.app.wayland.LinuxDisplayBackend.WAYLAND);
            } catch (RuntimeException e) {
                Logger.logWarn(LOG_TAG, "cannot open the Wayland socket: " + e);
            }
        });
    }

    /** The "Start the display with the launcher" opt-in: a background task, as if typed. */
    private void autostartEmbeddedDisplay() {
        String[] argv = com.termux.app.x11.X11Autostart.commandToRun(this);
        if (argv == null) return;
        LifecycleTrail.service("display-autostart", argv[0]);
        createTermuxTask(argv[0], java.util.Arrays.copyOfRange(argv, 1, argv.length), null,
            TermuxConstants.TERMUX_HOME_DIR_PATH);
    }

    @SuppressLint("Wakelock")
    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Logger.logDebug(LOG_TAG, "onStartCommand");
        // First of all: what asked may be ending.
        String wakeLockPane = intent != null && TERMUX_SERVICE.ACTION_WAKE_LOCK.equals(intent.getAction())
            ? mWakeLockAsker.take() : null;
        // A command, or a start Android was promised a notification for, shows it first: it may have
        // come by startForegroundService(). What the service needs is settled once it is carried out.
        if (intent != null && (intent.getAction() != null || intent.hasExtra(EXTRA_PROMISED))) {
            runStartForeground();
            if (intent.getAction() != null && !AppInSight.now()) {
                // What it starts is taken to be at work until the first look.
                mWorking = true;
                mLooks.removeCallbacks(mLook);
                mLooks.postDelayed(mLook, LOOK_AFTER_LEAVING_MS);
            }
        }
        String action = null;
        if (intent != null) {
            Logger.logVerboseExtended(LOG_TAG, "Intent Received:\n" + IntentUtils.getIntentString(intent));
            action = intent.getAction();
        }
        if (action != null) {
            switch(action) {
                case TERMUX_SERVICE.ACTION_STOP_SERVICE:
                    Logger.logDebug(LOG_TAG, "ACTION_STOP_SERVICE intent received");
                    actionStopService();
                    break;
                case TERMUX_SERVICE.ACTION_WAKE_LOCK:
                    Logger.logDebug(LOG_TAG, "ACTION_WAKE_LOCK intent received");
                    Logger.logInfo(LOG_TAG, "The wake lock was asked for by pane " + wakeLockPane);
                    if (wakeLockPane != null) mWakeLockPane = wakeLockPane;
                    actionAcquireWakeLock();
                    tellWakeLock();
                    break;
                case TERMUX_SERVICE.ACTION_WAKE_UNLOCK:
                    Logger.logDebug(LOG_TAG, "ACTION_WAKE_UNLOCK intent received");
                    actionReleaseWakeLock(true);
                    break;
                case TERMUX_SERVICE.ACTION_SERVICE_EXECUTE:
                    Logger.logDebug(LOG_TAG, "ACTION_SERVICE_EXECUTE intent received");
                    actionServiceExecute(intent);
                    break;
                case TERMUX_SERVICE.ACTION_SERVICE_STOP:
                    Logger.logDebug(LOG_TAG, "ACTION_SERVICE_STOP intent received");
                    actionServiceStop(intent);
                    break;
                default:
                    Logger.logError(LOG_TAG, "Invalid action: \"" + action + "\"");
                    break;
            }
        }
        settleNotification();
        // If this service really do get killed, there is no point restarting it automatically - let the user do on next
        // start of {@link Term):
        return Service.START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        LifecycleTrail.service("destroy", "wantsToStop=" + mWantsToStop);
        mStopping = true;
        AppInSight.unlisten(mSight);
        mWakeLockAsker.stop();
        com.termux.app.install.InstallRun.get(this).removeListener(mInstalls);
        mLooks.removeCallbacks(mLook);
        Logger.logVerbose(LOG_TAG, "onDestroy");
        // The bus socket lives in the tmp that is emptied next; the server's own does not.
        com.termux.app.sound.LauncherSound.get(this).onServiceStopping();
        AndroidDnsMirror.get(this).stop();
        TermuxShellUtils.clearTermuxTMPDIR(true);
        actionReleaseWakeLock(false);
        if (!mWantsToStop)
            killAllTermuxExecutionCommands();
        TermuxShellManager.onAppExit(this);
        SystemEventReceiver.unregisterPackageUpdateEvents(this);
        runStopForeground();
        letGo();
    }

    @Override
    public IBinder onBind(Intent intent) {
        Logger.logVerbose(LOG_TAG, "onBind");
        return mBinder;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        Logger.logVerbose(LOG_TAG, "onUnbind");
        if (ACTION_KEEP.equals(intent.getAction())) return false;
        // Since we cannot rely on {@link TermuxActivity.onDestroy()} to always complete,
        // we unset clients here as well if it failed, so that we do not leave service and session
        // clients with references to the activity. onUnbind means the last activity is gone, so
        // every attached client goes.
        for (TermuxTerminalSessionActivityClient client : detachAllActivityClients())
            unsetTermuxTerminalSessionClient(client);
        // Only rebuilt (a font size, a language): the next one binds in a moment, and a service that
        // stopped meanwhile for having no shell yet would close it.
        if (sActivityReturns) {
            sActivityReturns = false;
            return false;
        }
        // An empty service kept running for the Home it showed has no reason to stay once the
        // activity is gone: it stops, as plain Termux's does with its last shell.
        updateNotification();
        return false;
    }

    /**
     * The activity that is unbinding is being rebuilt, not closed. Static, because a start that is
     * rebuilt at once (the launcher's night mode differs from the phone's) goes before the service
     * it asked for exists, and the service then meets that unbinding first.
     */
    private static boolean sActivityReturns;

    /** The activity goes for a configuration change: its unbinding leaves an empty service running. */
    static void expectActivityBack() {
        sActivityReturns = true;
    }

    /** On a start that Android was promised a notification for, though the service needs none. */
    private static final String EXTRA_PROMISED = "promised_notification";
    /** The binding the service keeps to itself while it shows no notification. */
    private static final String ACTION_KEEP = "com.termux.app.keep_service";

    /** Whether the notification is up, and the service a foreground one. */
    private boolean mInShade;
    /** It has asked to stop; a start under way changes nothing any more. */
    private boolean mStopping;
    /** A program was at work when last looked, with the app out of sight. */
    private boolean mWorking;
    private boolean mInstalling;
    /** Long enough for a hop to another app and back to show nothing; Android's own checks start later. */
    private static final long LOOK_AFTER_LEAVING_MS = 10_000L;
    private static final long LOOK_AGAIN_MS = 60_000L;
    private final android.os.Handler mLooks = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable mLook = this::lookForWork;
    private final Runnable mSight = this::onSightChanged;
    private final com.termux.app.install.InstallRun.Listener mInstalls = this::onInstallChanged;
    private final Runnable mInstallSeen = this::onInstallSeen;
    private boolean mKept;
    private final android.content.ServiceConnection mKeep = new android.content.ServiceConnection() {
        @Override public void onServiceConnected(android.content.ComponentName name, IBinder service) {}
        @Override public void onServiceDisconnected(android.content.ComponentName name) {}
    };

    /**
     * Whether the service shows its notification. Terminal only is an app among others and always
     * does. As the Home screen the launcher keeps the service itself, so nothing stands in the
     * shade, unless a wake lock is held (asked for, and it uses power) or a program works while the
     * app is out of sight: Android ends an app whose programs use the processor in the background,
     * all its shells with it, and spares one that shows a notification.
     */
    static boolean showsNotification(@NonNull com.termux.app.wall.UseAs useAs, boolean wakeLock,
                                     boolean worksOutOfSight) {
        return useAs == com.termux.app.wall.UseAs.TERMINAL || wakeLock || worksOutOfSight;
    }

    /** Starts the service for a launcher window, which binds to it next. */
    static void start(@NonNull Context context) {
        Intent intent = new Intent(context, TermuxService.class);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O
            || !showsNotification(com.termux.app.settings.UseAsSetting.read(context), false, false)) {
            try {
                context.startService(intent);
                return;
            } catch (IllegalStateException behindOthers) {
                // The window is made behind another app: only a start with a notification is let through.
                Logger.logDebug(LOG_TAG, "Quiet start refused: " + behindOthers.getMessage());
            }
        }
        context.startForegroundService(intent.putExtra(EXTRA_PROMISED, true));
    }

    /** Use as changed: the notification comes or goes with it. */
    void refreshNotification() {
        settleNotification();
    }

    private synchronized void settleNotification() {
        if (mStopping) return;
        if (!showsNotification(com.termux.app.settings.UseAsSetting.read(this), mWakeLock != null, worksOutOfSight())) {
            // Android drops a quiet start a minute after the app leaves the screen, and the shells
            // would go with it: the binding comes first.
            keep();
            if (mInShade) runStopForeground();
        } else if (mInShade) {
            ((NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE)).notify(TermuxConstants.TERMUX_APP_NOTIFICATION_ID, buildNotification());
        } else {
            // The binding stays: Android may have dropped the start the service was made with.
            runStartForeground();
        }
    }

    private boolean worksOutOfSight() {
        return !AppInSight.now() && (mWorking || mInstalling || !mShellManager.mTermuxTasks.isEmpty());
    }

    /** An install starts by itself once the terminal is ready, which may be after the user has left. */
    private void onInstallChanged() {
        // The next one in line starts in the same breath as one ends.
        mLooks.removeCallbacks(mInstallSeen);
        mLooks.post(mInstallSeen);
    }

    private void onInstallSeen() {
        boolean installing = com.termux.app.install.InstallRun.isBusy();
        if (installing == mInstalling) return;
        mInstalling = installing;
        settleNotification();
    }

    private void onSightChanged() {
        mLooks.removeCallbacks(mLook);
        if (!AppInSight.now()) {
            mLooks.postDelayed(mLook, LOOK_AFTER_LEAVING_MS);
            return;
        }
        mWorking = false;
        settleNotification();
    }

    /** Out of sight, looks for a program at work, and once one is found looks on until it has ended. */
    private void lookForWork() {
        if (mStopping || AppInSight.now()) return;
        List<Integer> sessions = new ArrayList<>();
        for (TermuxSession session : new ArrayList<>(mShellManager.mTermuxSessions))
            sessions.add(session.getTerminalSession().getPid());
        String packageName = getPackageName();
        new Thread(() -> {
            RunningPrograms programs = RunningPrograms.read();
            boolean works = programs != null && programs.any(sessions, packageName);
            mLooks.post(() -> {
                if (mStopping || AppInSight.now()) return;
                mWorking = works;
                settleNotification();
                mLooks.removeCallbacks(mLook);
                if (works) mLooks.postDelayed(mLook, LOOK_AGAIN_MS);
            });
        }, "RunningPrograms").start();
    }

    private void keep() {
        if (mKept) return;
        mKept = getApplicationContext().bindService(
            new Intent(this, TermuxService.class).setAction(ACTION_KEEP), mKeep, Context.BIND_AUTO_CREATE);
    }

    private void letGo() {
        if (!mKept) return;
        mKept = false;
        getApplicationContext().unbindService(mKeep);
    }

    /**
     * Make service run in foreground mode.
     */
    private void runStartForeground() {
        mInShade = true;
        setupNotificationChannel();
        startForeground(TermuxConstants.TERMUX_APP_NOTIFICATION_ID, buildNotification());
    }

    /**
     * Make service leave foreground mode.
     */
    private void runStopForeground() {
        mInShade = false;
        stopForeground(true);
    }

    /**
     * Request to stop service.
     */
    private void requestStopService() {
        Logger.logDebug(LOG_TAG, "Requesting to stop service");
        mStopping = true;
        runStopForeground();
        letGo();
        stopSelf();
    }

    /**
     * Process action to stop service.
     */
    private void actionStopService() {
        LifecycleTrail.service("stop-action", "Exit");
        mWantsToStop = true;
        // Exit is itself the arrangement (wall rework slice 9): the next cold start shows exactly
        // what Exit leaves, an empty Terminal. Written before the shells die; the activity's
        // autosave stands down once mWantsToStop is set.
        try {
            new com.termux.app.terminal.TerminalWorkspaceStore().saveAutosave(null);
        } catch (com.termux.app.terminal.TerminalWorkspace.WorkspaceException e) {
            Logger.logWarn(LOG_TAG, "Could not autosave the empty arrangement on exit: " + e.getMessage());
        }
        killAllTermuxExecutionCommands();
        requestStopService();
    }

    /**
     * Kill all TermuxSessions and TermuxTasks by sending SIGKILL to their processes.
     *
     * For TermuxSessions, all sessions will be killed, whether user manually exited Termux or if
     * onDestroy() was directly called because of unintended shutdown. The processing of results
     * will only be done if user manually exited termux or if the session was started by a plugin
     * which **expects** the result back via a pending intent.
     *
     * For TermuxTasks, only tasks that were started by a plugin which **expects** the result
     * back via a pending intent will be killed, whether user manually exited Termux or if
     * onDestroy() was directly called because of unintended shutdown. The processing of results
     * will always be done for the tasks that are killed. The remaining processes will keep on
     * running until the termux app process is killed by android, like by OOM, so we let them run
     * as long as they can.
     *
     * Some plugin execution commands may not have been processed and added to mTermuxSessions and
     * mTermuxTasks lists before the service is killed, so we maintain a separate
     * mPendingPluginExecutionCommands list for those, so that we can notify the pending intent
     * creators that execution was cancelled.
     *
     * Note that if user didn't manually exit Termux and if onDestroy() was directly called because
     * of unintended shutdown, like android deciding to kill the service, then there will be no
     * guarantee that onDestroy() will be allowed to finish and termux app process may be killed before
     * it has finished. This means that in those cases some results may not be sent back to their
     * creators for plugin commands but we still try to process whatever results can be processed
     * despite the unreliable behaviour of onDestroy().
     *
     * Note that if don't kill the processes started by plugins which **expect** the result back
     * and notify their creators that they have been killed, then they may get stuck waiting for
     * the results forever like in case of commands started by Termux:Tasker or RUN_COMMAND intent,
     * since once TermuxService has been killed, no result will be sent back. They may still get
     * stuck if termux app process gets killed, so for this case reasonable timeout values should
     * be used, like in Tasker for the Termux:Tasker actions.
     *
     * We make copies of each list since items are removed inside the loop.
     */
    private synchronized void killAllTermuxExecutionCommands() {
        boolean processResult;
        Logger.logDebug(LOG_TAG, "Killing TermuxSessions=" + mShellManager.mTermuxSessions.size() + ", TermuxTasks=" + mShellManager.mTermuxTasks.size() + ", PendingPluginExecutionCommands=" + mShellManager.mPendingPluginExecutionCommands.size());
        List<TermuxSession> termuxSessions = new ArrayList<>(mShellManager.mTermuxSessions);
        List<AppShell> termuxTasks = new ArrayList<>(mShellManager.mTermuxTasks);
        List<ExecutionCommand> pendingPluginExecutionCommands = new ArrayList<>(mShellManager.mPendingPluginExecutionCommands);
        for (int i = 0; i < termuxSessions.size(); i++) {
            ExecutionCommand executionCommand = termuxSessions.get(i).getExecutionCommand();
            processResult = mWantsToStop || executionCommand.isPluginExecutionCommandWithPendingResult();
            termuxSessions.get(i).killIfExecuting(this, processResult);
            if (!processResult)
                mShellManager.mTermuxSessions.remove(termuxSessions.get(i));
            termuxSessions.get(i).getTerminalSession().release();
        }
        for (int i = 0; i < termuxTasks.size(); i++) {
            ExecutionCommand executionCommand = termuxTasks.get(i).getExecutionCommand();
            if (executionCommand.isPluginExecutionCommandWithPendingResult())
                termuxTasks.get(i).killIfExecuting(this, true);
            else
                mShellManager.mTermuxTasks.remove(termuxTasks.get(i));
        }
        for (int i = 0; i < pendingPluginExecutionCommands.size(); i++) {
            ExecutionCommand executionCommand = pendingPluginExecutionCommands.get(i);
            if (!executionCommand.shouldNotProcessResults() && executionCommand.isPluginExecutionCommandWithPendingResult()) {
                if (executionCommand.setStateFailed(Errno.ERRNO_CANCELLED.getCode(), this.getString(com.termux.shared.R.string.error_execution_cancelled))) {
                    TermuxPluginUtils.processPluginExecutionCommandResult(this, LOG_TAG, executionCommand);
                }
            }
        }
        
        reapOrphanedProcesses();
    }

    /**
     * SIGTERM the processes that the killed sessions and tasks may have left behind, so a nix or
     * proot tree does not keep running after everything that owned it is gone.
     *
     * Every android process of this app has to be skipped, our own included: {@link Os#kill} on our
     * own pid tears down the whole app. The check used to compare the cmdline against a hardcoded
     * "com.termux", so on every edition with a different applicationId — the nix and vaj ones —
     * this killed the app process itself, and it did so on each and every session exit, which read
     * as a crash. Processes of another uid raise an {@code ErrnoException} rather than dying, so each
     * kill is guarded separately instead of aborting the whole sweep on the first foreign pid.
     *
     * The launcher's sound processes, and the helper's own children, are spared: the sound server
     * outlives every shell, and Sound off is what stops it (decision 1 of the sound spec).
     */
    private void reapOrphanedProcesses() {
        RunningPrograms processes = RunningPrograms.read();
        if (processes == null) {
            Logger.logWarn(LOG_TAG, "Cannot list /proc to reap orphaned processes");
            return;
        }
        int ownPid = android.os.Process.myPid();
        int reaped = 0;
        java.util.Set<Integer> spared =
            com.termux.app.sound.LauncherSound.spares(processes.argv, processes.parents);
        for (int pid : processes.argv.keySet()) {
            if (pid == ownPid || spared.contains(pid) || isProcessOfThisApp(pid))
                continue;
            try {
                Os.kill(pid, OsConstants.SIGTERM);
                reaped++;
            } catch (Exception e) {
                // Belongs to another uid (EPERM) or exited while we were looking at it (ESRCH).
            }
        }
        Logger.logDebug(LOG_TAG, "Sent SIGTERM to " + reaped + " orphaned processes");
    }

    /**
     * Whether {@code pid} is an android process of this app, which includes the plugin apps that
     * run under our shared uid and any {@code :process} of our own.
     */
    private boolean isProcessOfThisApp(int pid) {
        String packageName = getPackageName();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream("/proc/" + pid + "/cmdline")))) {
            String cmdline = reader.readLine();
            if (cmdline == null)
                return false;
            // /proc/<pid>/cmdline is NUL separated and NUL trims away as whitespace.
            cmdline = cmdline.trim();
            return cmdline.equals(packageName)
                || cmdline.startsWith(packageName + ":")
                || cmdline.startsWith(packageName + ".");
        } catch (Exception e) {
            return false;
        }
    }
	
    /**
     * Process action to acquire Power and Wi-Fi WakeLocks.
     */
    @SuppressLint({ "WakelockTimeout", "BatteryLife" })
    private void actionAcquireWakeLock() {
        if (mWakeLock != null) {
            Logger.logDebug(LOG_TAG, "Ignoring acquiring WakeLocks since they are already held");
            return;
        }
        Logger.logDebug(LOG_TAG, "Acquiring WakeLocks");
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        mWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TermuxConstants.TERMUX_APP_NAME.toLowerCase() + ":service-wakelock");
        mWakeLock.acquire();
        // http://tools.android.com/tech-docs/lint-in-studio-2-3#TOC-WifiManager-Leak
        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        mWifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, TermuxConstants.TERMUX_APP_NAME.toLowerCase());
        mWifiLock.acquire();
        if (!PermissionUtils.checkIfBatteryOptimizationsDisabled(this)) {
            PermissionUtils.requestDisableBatteryOptimizations(this);
        }
        updateNotification();
        Logger.logDebug(LOG_TAG, "WakeLocks acquired successfully");
    }

    /**
     * Process action to release Power and Wi-Fi WakeLocks.
     */
    private void actionReleaseWakeLock(boolean updateNotification) {
        if (mWakeLock == null && mWifiLock == null) {
            Logger.logDebug(LOG_TAG, "Ignoring releasing WakeLocks since none are already held");
            return;
        }
        Logger.logDebug(LOG_TAG, "Releasing WakeLocks");
        if (mWakeLock != null) {
            mWakeLock.release();
            mWakeLock = null;
        }
        mWakeLockPane = null;
        tellWakeLock();
        if (mWifiLock != null) {
            mWifiLock.release();
            mWifiLock = null;
        }
        if (updateNotification)
            updateNotification();
        Logger.logDebug(LOG_TAG, "WakeLocks released successfully");
    }

    private void tellWakeLock() {
        TermuxTerminalSessionActivityClient client = mTermuxTerminalSessionActivityClient;
        if (client != null) client.onWakeLockChanged();
    }

    /** Whether the wake lock is held, whoever asked for it. */
    boolean holdsWakeLock() {
        return mWakeLock != null;
    }

    /** The handle of the pane that asked for the wake lock last, which may have closed since; null for none. */
    @Nullable
    String wakeLockPane() {
        return mWakeLockPane;
    }

    private void actionServiceStop(Intent intent) {
        if (intent == null) {
            Logger.logError(LOG_TAG, "Ignoring null intent to actionServiceStop");
            return;
        }

        String shellName = IntentUtils.getStringExtraIfSet(intent, TERMUX_SERVICE.EXTRA_SHELL_NAME, null);
        if (shellName == null) {
            Logger.logError(LOG_TAG, "Ignoring intent since it did not contain explicit shell name");
            return;
        }

        int sigkillDelayOnStop = IntentUtils.getIntegerExtraIfSet(intent, TERMUX_SERVICE.EXTRA_SIGKILL_DELAY_ON_STOP, 5000);
        AppShell appShell = getTermuxTaskForShellName(shellName);
        while (appShell != null) {
            appShell.terminateIfExecuting(getApplicationContext(), sigkillDelayOnStop, true);
            appShell = getTermuxTaskForShellName(shellName);
        }
    }

    /** Process {@link TERMUX_SERVICE#ACTION_SERVICE_EXECUTE} intent to execute a shell command in
     * a foreground TermuxSession or in a background TermuxTask. */
    private void actionServiceExecute(Intent intent) {
        if (intent == null) {
            Logger.logError(LOG_TAG, "Ignoring null intent to actionServiceExecute");
            return;
        }
        ExecutionCommand executionCommand = new ExecutionCommand(TermuxShellManager.getNextShellId());
        executionCommand.executableUri = intent.getData();
        executionCommand.isPluginExecutionCommand = true;
        // If EXTRA_RUNNER is passed, use that, otherwise check EXTRA_BACKGROUND and default to Runner.TERMINAL_SESSION
        executionCommand.runner = IntentUtils.getStringExtraIfSet(intent, TERMUX_SERVICE.EXTRA_RUNNER, (intent.getBooleanExtra(TERMUX_SERVICE.EXTRA_BACKGROUND, false) ? Runner.APP_SHELL.getName() : Runner.TERMINAL_SESSION.getName()));
        if (Runner.runnerOf(executionCommand.runner) == null) {
            String errmsg = this.getString(R.string.error_termux_service_invalid_execution_command_runner, executionCommand.runner);
            executionCommand.setStateFailed(Errno.ERRNO_FAILED.getCode(), errmsg);
            TermuxPluginUtils.processPluginExecutionCommandError(this, LOG_TAG, executionCommand, false);
            return;
        }
        if (executionCommand.executableUri != null) {
            Logger.logVerbose(LOG_TAG, "uri: \"" + executionCommand.executableUri + "\", path: \"" + executionCommand.executableUri.getPath() + "\", fragment: \"" + executionCommand.executableUri.getFragment() + "\"");
            // Get full path including fragment (anything after last "#")
            executionCommand.executable = UriUtils.getUriFilePathWithFragment(executionCommand.executableUri);
            executionCommand.arguments = IntentUtils.getStringArrayExtraIfSet(intent, TERMUX_SERVICE.EXTRA_ARGUMENTS, null);
            if (Runner.APP_SHELL.equalsRunner(executionCommand.runner))
                executionCommand.stdin = IntentUtils.getStringExtraIfSet(intent, TERMUX_SERVICE.EXTRA_STDIN, null);
            executionCommand.backgroundCustomLogLevel = IntentUtils.getIntegerExtraIfSet(intent, TERMUX_SERVICE.EXTRA_BACKGROUND_CUSTOM_LOG_LEVEL, null);
        }
        executionCommand.workingDirectory = IntentUtils.getStringExtraIfSet(intent, TERMUX_SERVICE.EXTRA_WORKDIR, null);
        executionCommand.isFailsafe = intent.getBooleanExtra(TERMUX_ACTIVITY.EXTRA_FAILSAFE_SESSION, false);
        executionCommand.sessionAction = intent.getStringExtra(TERMUX_SERVICE.EXTRA_SESSION_ACTION);
        executionCommand.shellName = IntentUtils.getStringExtraIfSet(intent, TERMUX_SERVICE.EXTRA_SHELL_NAME, null);
        executionCommand.shellCreateMode = IntentUtils.getStringExtraIfSet(intent, TERMUX_SERVICE.EXTRA_SHELL_CREATE_MODE, null);
        executionCommand.commandLabel = IntentUtils.getStringExtraIfSet(intent, TERMUX_SERVICE.EXTRA_COMMAND_LABEL, "Execution Intent Command");
        executionCommand.commandDescription = IntentUtils.getStringExtraIfSet(intent, TERMUX_SERVICE.EXTRA_COMMAND_DESCRIPTION, null);
        executionCommand.commandHelp = IntentUtils.getStringExtraIfSet(intent, TERMUX_SERVICE.EXTRA_COMMAND_HELP, null);
        executionCommand.pluginAPIHelp = IntentUtils.getStringExtraIfSet(intent, TERMUX_SERVICE.EXTRA_PLUGIN_API_HELP, null);
        executionCommand.resultConfig.resultPendingIntent = intent.getParcelableExtra(TERMUX_SERVICE.EXTRA_PENDING_INTENT);
        executionCommand.resultConfig.resultDirectoryPath = IntentUtils.getStringExtraIfSet(intent, TERMUX_SERVICE.EXTRA_RESULT_DIRECTORY, null);
        if (executionCommand.resultConfig.resultDirectoryPath != null) {
            executionCommand.resultConfig.resultSingleFile = intent.getBooleanExtra(TERMUX_SERVICE.EXTRA_RESULT_SINGLE_FILE, false);
            executionCommand.resultConfig.resultFileBasename = IntentUtils.getStringExtraIfSet(intent, TERMUX_SERVICE.EXTRA_RESULT_FILE_BASENAME, null);
            executionCommand.resultConfig.resultFileOutputFormat = IntentUtils.getStringExtraIfSet(intent, TERMUX_SERVICE.EXTRA_RESULT_FILE_OUTPUT_FORMAT, null);
            executionCommand.resultConfig.resultFileErrorFormat = IntentUtils.getStringExtraIfSet(intent, TERMUX_SERVICE.EXTRA_RESULT_FILE_ERROR_FORMAT, null);
            executionCommand.resultConfig.resultFilesSuffix = IntentUtils.getStringExtraIfSet(intent, TERMUX_SERVICE.EXTRA_RESULT_FILES_SUFFIX, null);
        }
        if (executionCommand.shellCreateMode == null)
            executionCommand.shellCreateMode = ShellCreateMode.ALWAYS.getMode();
        // Add the execution command to pending plugin execution commands list
        mShellManager.mPendingPluginExecutionCommands.add(executionCommand);
        if (Runner.APP_SHELL.equalsRunner(executionCommand.runner))
            executeTermuxTaskCommand(executionCommand);
        else if (Runner.TERMINAL_SESSION.equalsRunner(executionCommand.runner))
            executeTermuxSessionCommand(executionCommand);
        else {
            String errmsg = getString(R.string.error_termux_service_unsupported_execution_command_runner, executionCommand.runner);
            executionCommand.setStateFailed(Errno.ERRNO_FAILED.getCode(), errmsg);
            TermuxPluginUtils.processPluginExecutionCommandError(this, LOG_TAG, executionCommand, false);
        }
    }

    /**
     * Execute a shell command in background TermuxTask.
     */
    private void executeTermuxTaskCommand(ExecutionCommand executionCommand) {
        if (executionCommand == null)
            return;
        Logger.logDebug(LOG_TAG, "Executing background \"" + executionCommand.getCommandIdAndLabelLogString() + "\" TermuxTask command");
        // Transform executable path to shell/session name, e.g. "/bin/do-something.sh" => "do-something.sh".
        if (executionCommand.shellName == null && executionCommand.executable != null)
            executionCommand.shellName = ShellUtils.getExecutableBasename(executionCommand.executable);
        AppShell newTermuxTask = null;
        ShellCreateMode shellCreateMode = processShellCreateMode(executionCommand);
        if (shellCreateMode == null)
            return;
        if (ShellCreateMode.NO_SHELL_WITH_NAME.equals(shellCreateMode)) {
            newTermuxTask = getTermuxTaskForShellName(executionCommand.shellName);
            if (newTermuxTask != null)
                Logger.logVerbose(LOG_TAG, "Existing TermuxTask with \"" + executionCommand.shellName + "\" shell name found for shell create mode \"" + shellCreateMode.getMode() + "\"");
            else
                Logger.logVerbose(LOG_TAG, "No existing TermuxTask with \"" + executionCommand.shellName + "\" shell name found for shell create mode \"" + shellCreateMode.getMode() + "\"");
        }
        if (newTermuxTask == null)
            newTermuxTask = createTermuxTask(executionCommand);
    }

    /**
     * Create a TermuxTask.
     */
    @Nullable
    public AppShell createTermuxTask(String executablePath, String[] arguments, String stdin, String workingDirectory) {
        return createTermuxTask(new ExecutionCommand(TermuxShellManager.getNextShellId(), executablePath, arguments, stdin, workingDirectory, Runner.APP_SHELL.getName(), false));
    }

    /**
     * Create a TermuxTask.
     */
    @Nullable
    public synchronized AppShell createTermuxTask(ExecutionCommand executionCommand) {
        if (executionCommand == null)
            return null;
        Logger.logDebug(LOG_TAG, "Creating \"" + executionCommand.getCommandIdAndLabelLogString() + "\" TermuxTask");
        if (!Runner.APP_SHELL.equalsRunner(executionCommand.runner)) {
            Logger.logDebug(LOG_TAG, "Ignoring wrong runner \"" + executionCommand.runner + "\" command passed to createTermuxTask()");
            return null;
        }
        com.termux.app.x11.ShellEnvironmentFiles.ensurePrefix(this);
        executionCommand.setShellCommandShellEnvironment = true;
        if (Logger.getLogLevel() >= Logger.LOG_LEVEL_VERBOSE)
            Logger.logVerboseExtended(LOG_TAG, executionCommand.toString());
        // The launcher's sound server and bus, for a task that plays sound (a Linux app above all).
        AppShell newTermuxTask = AppShell.execute(this, executionCommand, this, new TermuxShellEnvironment(),
            com.termux.app.sound.LauncherSound.get(this).environmentForNewShell(), false);
        if (newTermuxTask == null) {
            Logger.logError(LOG_TAG, "Failed to execute new TermuxTask command for:\n" + executionCommand.getCommandIdAndLabelLogString());
            // If the execution command was started for a plugin, then process the error
            if (executionCommand.isPluginExecutionCommand)
                TermuxPluginUtils.processPluginExecutionCommandError(this, LOG_TAG, executionCommand, false);
            else {
                Logger.logError(LOG_TAG, "Set log level to debug or higher to see error in logs");
                Logger.logErrorPrivateExtended(LOG_TAG, executionCommand.toString());
            }
            return null;
        }
        mShellManager.mTermuxTasks.add(newTermuxTask);
        // Remove the execution command from the pending plugin execution commands list since it has
        // now been processed
        if (executionCommand.isPluginExecutionCommand)
            mShellManager.mPendingPluginExecutionCommands.remove(executionCommand);
        updateNotification();
        return newTermuxTask;
    }

    /**
     * Callers that want a {@link AppShell}'s exit code without racing its worker thread's write to
     * {@link ExecutionCommand#resultData}: {@link #onAppShellExited} already reads it safely, since
     * {@code mHandler.post} carrying it here is a real happens-before edge the writing thread
     * crosses; a listener registered here is called from inside that same posted block, on this
     * same main thread, instead of polling the raw field from an unrelated timer.
     */
    private final Map<AppShell, IntConsumer> mAppShellExitListeners = new ConcurrentHashMap<>();

    /** Registers {@code onExit} to be told {@code shell}'s exit code; see {@link #mAppShellExitListeners}. */
    public void notifyOnAppShellExit(@NonNull AppShell shell, @NonNull IntConsumer onExit) {
        mAppShellExitListeners.put(shell, onExit);
    }

    /** Drops what {@link #notifyOnAppShellExit} registered for {@code shell}: whoever asked is going. */
    public void forgetAppShellExit(@NonNull AppShell shell) {
        mAppShellExitListeners.remove(shell);
    }

    /**
     * Callback received when a TermuxTask finishes.
     */
    @Override
    public void onAppShellExited(final AppShell termuxTask) {
        mHandler.post(() -> {
            if (termuxTask != null) {
                ExecutionCommand executionCommand = termuxTask.getExecutionCommand();
                Logger.logVerbose(LOG_TAG, "The onTermuxTaskExited() callback called for \"" + executionCommand.getCommandIdAndLabelLogString() + "\" TermuxTask command");
                // If the execution command was started for a plugin, then process the results
                if (executionCommand != null && executionCommand.isPluginExecutionCommand)
                    TermuxPluginUtils.processPluginExecutionCommandResult(this, LOG_TAG, executionCommand);
                mShellManager.mTermuxTasks.remove(termuxTask);
                IntConsumer exitListener = mAppShellExitListeners.remove(termuxTask);
                if (exitListener != null && executionCommand != null && executionCommand.resultData.exitCode != null)
                    exitListener.accept(executionCommand.resultData.exitCode);
            }
            updateNotification();
        });
    }

    /**
     * Execute a shell command in a foreground {@link TermuxSession}.
     */
    private void executeTermuxSessionCommand(ExecutionCommand executionCommand) {
        if (executionCommand == null)
            return;
        Logger.logDebug(LOG_TAG, "Executing foreground \"" + executionCommand.getCommandIdAndLabelLogString() + "\" TermuxSession command");
        // Transform executable path to shell/session name, e.g. "/bin/do-something.sh" => "do-something.sh".
        if (executionCommand.shellName == null && executionCommand.executable != null)
            executionCommand.shellName = ShellUtils.getExecutableBasename(executionCommand.executable);
        TermuxSession newTermuxSession = null;
        ShellCreateMode shellCreateMode = processShellCreateMode(executionCommand);
        if (shellCreateMode == null)
            return;
        if (ShellCreateMode.NO_SHELL_WITH_NAME.equals(shellCreateMode)) {
            newTermuxSession = getTermuxSessionForShellName(executionCommand.shellName);
            if (newTermuxSession != null)
                Logger.logVerbose(LOG_TAG, "Existing TermuxSession with \"" + executionCommand.shellName + "\" shell name found for shell create mode \"" + shellCreateMode.getMode() + "\"");
            else
                Logger.logVerbose(LOG_TAG, "No existing TermuxSession with \"" + executionCommand.shellName + "\" shell name found for shell create mode \"" + shellCreateMode.getMode() + "\"");
        }
        if (newTermuxSession == null)
            newTermuxSession = createTermuxSession(executionCommand);
        if (newTermuxSession == null)
            return;
        handleSessionAction(DataUtils.getIntFromString(executionCommand.sessionAction, TERMUX_SERVICE.VALUE_EXTRA_SESSION_ACTION_SWITCH_TO_NEW_SESSION_AND_OPEN_ACTIVITY), newTermuxSession.getTerminalSession());
    }

    /**
     * Create a {@link TermuxSession}.
     * Currently called by {@link TermuxTerminalSessionActivityClient#addNewSession(boolean, String)} to add a new {@link TermuxSession}.
     */
    @Nullable
    public TermuxSession createTermuxSession(String executablePath, String[] arguments, String stdin, String workingDirectory, boolean isFailSafe, String sessionName) {
        ExecutionCommand executionCommand = new ExecutionCommand(TermuxShellManager.getNextShellId(), executablePath, arguments, stdin, workingDirectory, Runner.TERMINAL_SESSION.getName(), isFailSafe);
        executionCommand.shellName = sessionName;
        return createTermuxSession(executionCommand);
    }

    /**
     * Create a {@link TermuxSession}.
     */
    @Nullable
    public TermuxSession createTermuxSession(ExecutionCommand executionCommand) {
        return createTermuxSession(executionCommand, false);
    }

    /**
     * Create a {@link TermuxSession}.
     *
     * @param welcome its welcome's logo arrives moving
     */
    @Nullable
    public synchronized TermuxSession createTermuxSession(ExecutionCommand executionCommand, boolean welcome) {
        if (executionCommand == null)
            return null;
        Logger.logDebug(LOG_TAG, "Creating \"" + executionCommand.getCommandIdAndLabelLogString() + "\" TermuxSession");
        if (!Runner.TERMINAL_SESSION.equalsRunner(executionCommand.runner)) {
            Logger.logDebug(LOG_TAG, "Ignoring wrong runner \"" + executionCommand.runner + "\" command passed to createTermuxSession()");
            return null;
        }
        // Before the packages are in place a shell falls back to Android's own, where nothing the
        // user knows works, and its files would stand in the installer's way. Failsafe is that shell.
        if (!executionCommand.isFailsafe && !TermuxInstaller.allowsShells()) {
            Logger.logWarn(LOG_TAG, "Not starting a session: the terminal is not set up");
            // Whoever sent it is waiting for an answer.
            if (executionCommand.isPluginExecutionCommand) {
                executionCommand.setStateFailed(com.termux.shared.errors.Errno.ERRNO_FAILED.getCode(),
                    getString(R.string.bootstrap_error_title));
                TermuxPluginUtils.processPluginExecutionCommandError(this, LOG_TAG, executionCommand, false);
                mShellManager.mPendingPluginExecutionCommands.remove(executionCommand);
            }
            return null;
        }
        executionCommand.setShellCommandShellEnvironment = true;
        executionCommand.terminalTranscriptRows = mProperties.getTerminalTranscriptRows();
        if (Logger.getLogLevel() >= Logger.LOG_LEVEL_VERBOSE)
            Logger.logVerboseExtended(LOG_TAG, executionCommand.toString());
        // If the execution command was started for a plugin, only then will the stdout be set
        // Otherwise if command was manually started by the user like by adding a new terminal session,
        // then no need to set stdout
        // The shell environment's files are in place before any shell reads them (ADR 0036).
        com.termux.app.x11.ShellEnvironmentFiles.ensurePrefix(this);
        // A session is a first need for sound: the launcher's server starts on its own worker,
        // and the shell gets the server's address now, which never changes.
        com.termux.app.sound.LauncherSound sound = com.termux.app.sound.LauncherSound.get(this);
        HashMap<String, String> environment = sound.environmentForNewShell();
        if (welcome) {
            if (environment == null) environment = new HashMap<>();
            environment.put(TermuxShellEnvironment.ENV_LAUNCHER_WELCOME, "1");
        }
        TermuxSession newTermuxSession = TermuxSession.execute(this, executionCommand, getTermuxTerminalSessionClient(), this, new TermuxShellEnvironment(), environment, executionCommand.isPluginExecutionCommand);
        sound.onNeed();
        if (newTermuxSession == null) {
            Logger.logError(LOG_TAG, "Failed to execute new TermuxSession command for:\n" + executionCommand.getCommandIdAndLabelLogString());
            // If the execution command was started for a plugin, then process the error
            if (executionCommand.isPluginExecutionCommand)
                TermuxPluginUtils.processPluginExecutionCommandError(this, LOG_TAG, executionCommand, false);
            else {
                Logger.logError(LOG_TAG, "Set log level to debug or higher to see error in logs");
                Logger.logErrorPrivateExtended(LOG_TAG, executionCommand.toString());
            }
            return null;
        }
        if (welcome) com.termux.app.terminal.WelcomeLogo.rest(newTermuxSession.getTerminalSession(), mHandler);
        newTermuxSession.getTerminalSession().setBoldWithBright(mProperties.shouldDrawBoldTextWithBrightColors());
        boolean firstSession = mShellManager.mTermuxSessions.isEmpty();
        mShellManager.mTermuxSessions.add(newTermuxSession);
        mWakeLockAsker.watch();
        // Remove the execution command from the pending plugin execution commands list since it has
        // now been processed
        if (executionCommand.isPluginExecutionCommand)
            mShellManager.mPendingPluginExecutionCommands.remove(executionCommand);
        // Notify the activity that the sessions list has been updated if it is in the foreground
        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.termuxSessionListNotifyUpdated();
        updateNotification();
        // The first session may arrive before the activity has styled itself (upstream's case, a
        // service started ahead of its activity), so it still asks for a styling pass. Every later
        // shell — a split, a new window, a restored workspace — inherits the styling already on
        // screen: its pane view is configured by the pane host and its emulator takes the current
        // colour scheme. Broadcasting for those re-inflated the extra keys, the keyboard and the
        // accessory chrome (~300 ms of main thread) right under the split's reveal animation.
        // No need to recreate the activity since it likely just started and theme should already have applied.
        // Marked, so an activity that styled itself moments ago and has installed nothing since
        // (every cold start: it is the activity that asked for this shell) does not restyle again.
        if (firstSession) {
            Intent stylingIntent = new Intent(TERMUX_ACTIVITY.ACTION_RELOAD_STYLE);
            stylingIntent.putExtra(TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY, false);
            stylingIntent.putExtra(EXTRA_FIRST_SESSION_RESTYLE, true);
            stylingIntent.setPackage(getPackageName());
            sendBroadcast(stylingIntent);
        }
        return newTermuxSession;
    }

    /**
     * Close a session whether or not its shell is still running, and drop it from the list now.
     *
     * <p>Closing a pane, window, or session from the UI has to work on live shells, and
     * finishing the session alone cannot do that: {@code finish()} returns early while the
     * process runs, leaving the shell alive and its entry in the list. Every such close then leaked one terminal against the {@code MAX_SESSIONS} budget until the app was killed.
     *
     * <p>Removal is synchronous rather than left to the {@link #onTermuxSessionExited} callback,
     * so the freed slot is visible to the very next create call. The later callback for the same
     * session is harmless — the list removal is idempotent.
     */
    public synchronized int killTermuxSession(TerminalSession sessionToKill) {
        int index = getIndexOfSession(sessionToKill);
        if (index < 0)
            return -1;
        TermuxSession termuxSession = mShellManager.mTermuxSessions.get(index);
        // Completes an already-exited session; a no-op while the shell is running.
        termuxSession.finish();
        // SIGKILLs a running shell; a no-op once the command has executed.
        termuxSession.killIfExecuting(this, false);
        mShellManager.mTermuxSessions.remove(termuxSession);
        termuxSession.getTerminalSession().release();
        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.termuxSessionListNotifyUpdated();
        updateNotification();
        return index;
    }

    /**
     * Callback received when a {@link TermuxSession} finishes.
     */
    @Override
    public void onTermuxSessionExited(final TermuxSession termuxSession) {
        if (termuxSession != null) {
            ExecutionCommand executionCommand = termuxSession.getExecutionCommand();
            Logger.logVerbose(LOG_TAG, "The onTermuxSessionExited() callback called for \"" + executionCommand.getCommandIdAndLabelLogString() + "\" TermuxSession command");
            // If the execution command was started for a plugin, then process the results
            if (executionCommand != null && executionCommand.isPluginExecutionCommand)
                TermuxPluginUtils.processPluginExecutionCommandResult(this, LOG_TAG, executionCommand);
            mShellManager.mTermuxSessions.remove(termuxSession);
            termuxSession.getTerminalSession().release();
            // Notify the activity that the sessions list has been updated if it is in the
            // foreground
            if (mTermuxTerminalSessionActivityClient != null)
                mTermuxTerminalSessionActivityClient.termuxSessionListNotifyUpdated();
        }
        updateNotification();
    }

    private ShellCreateMode processShellCreateMode(@NonNull ExecutionCommand executionCommand) {
        if (ShellCreateMode.ALWAYS.equalsMode(executionCommand.shellCreateMode))
            // Default
            return ShellCreateMode.ALWAYS;
        else if (ShellCreateMode.NO_SHELL_WITH_NAME.equalsMode(executionCommand.shellCreateMode))
            if (DataUtils.isNullOrEmpty(executionCommand.shellName)) {
                TermuxPluginUtils.setAndProcessPluginExecutionCommandError(this, LOG_TAG, executionCommand, false, getString(R.string.error_termux_service_execution_command_shell_name_unset, executionCommand.shellCreateMode));
                return null;
            } else {
                return ShellCreateMode.NO_SHELL_WITH_NAME;
            }
        else {
            TermuxPluginUtils.setAndProcessPluginExecutionCommandError(this, LOG_TAG, executionCommand, false, getString(R.string.error_termux_service_unsupported_execution_command_shell_create_mode, executionCommand.shellCreateMode));
            return null;
        }
    }

    /**
     * Process session action for new session.
     */
    private void handleSessionAction(int sessionAction, TerminalSession newTerminalSession) {
        Logger.logDebug(LOG_TAG, "Processing sessionAction \"" + sessionAction + "\" for session \"" + newTerminalSession.mSessionName + "\"");
        switch(sessionAction) {
            case TERMUX_SERVICE.VALUE_EXTRA_SESSION_ACTION_SWITCH_TO_NEW_SESSION_AND_OPEN_ACTIVITY:
                setCurrentStoredTerminalSession(newTerminalSession);
                if (mTermuxTerminalSessionActivityClient != null)
                    mTermuxTerminalSessionActivityClient.setCurrentSession(newTerminalSession);
                startTermuxActivity();
                break;
            case TERMUX_SERVICE.VALUE_EXTRA_SESSION_ACTION_KEEP_CURRENT_SESSION_AND_OPEN_ACTIVITY:
                if (getTermuxSessionsSize() == 1)
                    setCurrentStoredTerminalSession(newTerminalSession);
                if (mTermuxTerminalSessionActivityClient != null)
                    mTermuxTerminalSessionActivityClient.adoptSessionQuietly(newTerminalSession);
                startTermuxActivity();
                break;
            case TERMUX_SERVICE.VALUE_EXTRA_SESSION_ACTION_SWITCH_TO_NEW_SESSION_AND_DONT_OPEN_ACTIVITY:
                setCurrentStoredTerminalSession(newTerminalSession);
                if (mTermuxTerminalSessionActivityClient != null)
                    mTermuxTerminalSessionActivityClient.setCurrentSession(newTerminalSession);
                break;
            case TERMUX_SERVICE.VALUE_EXTRA_SESSION_ACTION_KEEP_CURRENT_SESSION_AND_DONT_OPEN_ACTIVITY:
                if (getTermuxSessionsSize() == 1)
                    setCurrentStoredTerminalSession(newTerminalSession);
                if (mTermuxTerminalSessionActivityClient != null)
                    mTermuxTerminalSessionActivityClient.adoptSessionQuietly(newTerminalSession);
                break;
            default:
                Logger.logError(LOG_TAG, "Invalid sessionAction: \"" + sessionAction + "\". Force using default sessionAction.");
                handleSessionAction(TERMUX_SERVICE.VALUE_EXTRA_SESSION_ACTION_SWITCH_TO_NEW_SESSION_AND_OPEN_ACTIVITY, newTerminalSession);
                break;
        }
    }

    /**
     * Launch the {@link }TermuxActivity} to bring it to foreground.
     */
    private void startTermuxActivity() {
        // For android >= 10, apps require Display over other apps permission to start foreground activities
        // from background (services). If it is not granted, then TermuxSessions that are started will
        // show in Termux notification but will not run until user manually clicks the notification.
        if (PermissionUtils.validateDisplayOverOtherAppsPermissionForPostAndroid10(this, true)) {
            TermuxActivity.startTermuxActivity(this);
        } else {
            TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(this);
            if (preferences == null)
                return;
            if (preferences.arePluginErrorNotificationsEnabled(false))
                Logger.showToast(this, this.getString(R.string.error_display_over_other_apps_permission_not_granted_to_start_terminal), true);
        }
    }

    /**
     * If {@link TermuxActivity} has not bound to the {@link TermuxService} yet or is destroyed, then
     * interface functions requiring the activity should not be available to the terminal sessions,
     * so we just return the {@link #mTermuxTerminalSessionServiceClient}. Once {@link TermuxActivity} bind
     * callback is received, it should call {@link #setTermuxTerminalSessionClient} to set the
     * {@link TermuxService#mTermuxTerminalSessionActivityClient} so that further terminal sessions are directly
     * passed the {@link TermuxTerminalSessionActivityClient} object which fully implements the
     * {@link TerminalSessionClient} interface.
     *
     * @return Returns the {@link TermuxTerminalSessionActivityClient} if {@link TermuxActivity} has bound with
     * {@link TermuxService}, otherwise {@link TermuxTerminalSessionServiceClient}.
     */
    public synchronized TermuxTerminalSessionClientBase getTermuxTerminalSessionClient() {
        if (mTermuxTerminalSessionActivityClient != null)
            return mTermuxTerminalSessionActivityClient;
        else
            return mTermuxTerminalSessionServiceClient;
    }

    /**
     * This should be called when {@link TermuxActivity#onServiceConnected} is called to set the
     * {@link TermuxService#mTermuxTerminalSessionActivityClient} variable and update the {@link TerminalSession}
     * and {@link TerminalEmulator} clients in case they were passed {@link TermuxTerminalSessionServiceClient}
     * earlier.
     *
     * @param termuxTerminalSessionActivityClient The {@link TermuxTerminalSessionActivityClient} object that fully
     * implements the {@link TerminalSessionClient} interface.
     */
    public synchronized void setTermuxTerminalSessionClient(TermuxTerminalSessionActivityClient termuxTerminalSessionActivityClient) {
        sActivityReturns = false;
        mActivityClientRoster.attach(termuxTerminalSessionActivityClient);
        applyActivityClient(termuxTerminalSessionActivityClient);
    }

    /** Point every session at {@code client}, or at the headless service client when null. */
    private void applyActivityClient(@Nullable TermuxTerminalSessionActivityClient client) {
        mTermuxTerminalSessionActivityClient = client;
        TermuxTerminalSessionClientBase target = client != null ? client : mTermuxTerminalSessionServiceClient;
        for (int i = 0; i < mShellManager.mTermuxSessions.size(); i++) mShellManager.mTermuxSessions.get(i).getTerminalSession().updateTerminalSessionClient(target);
    }

    private synchronized List<TermuxTerminalSessionActivityClient> detachAllActivityClients() {
        return mActivityClientRoster.detachAll();
    }

    /**
     * This should be called when {@link TermuxActivity} has been destroyed and in {@link #onUnbind(Intent)}
     * so that the {@link TermuxService} and {@link TerminalSession} and {@link TerminalEmulator}
     * clients do not hold an activity references.
     */
    public synchronized void unsetTermuxTerminalSessionClient(TermuxTerminalSessionActivityClient termuxTerminalSessionActivityClient) {
        boolean wasCurrent = mTermuxTerminalSessionActivityClient == termuxTerminalSessionActivityClient;
        TermuxTerminalSessionActivityClient next = mActivityClientRoster.detach(termuxTerminalSessionActivityClient);
        // A departing non-current client (a second instance that never took over) changes nothing;
        // a departing current one hands the sessions to whoever attached before it, or to nobody.
        if (wasCurrent || next != mTermuxTerminalSessionActivityClient)
            applyActivityClient(next);
    }

    /** Where a tap on the session notification goes: the launcher as it is, nothing opened. */
    @NonNull
    public static PendingIntent tapIntent(@NonNull Context context) {
        return PendingIntent.getActivity(context, com.termux.app.notice.NotificationTap.SESSION.code(),
            TermuxActivity.newInstance(context), PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification buildNotification() {
        Resources res = getResources();
        PendingIntent contentIntent = tapIntent(this);


        int sessionCount = getTermuxSessionsSize();
        int taskCount = mShellManager.mTermuxTasks.size();
        String notificationText = res.getQuantityString(R.plurals.service_notification_sessions, sessionCount, sessionCount);
        if (taskCount > 0) {
            notificationText += ", " + res.getQuantityString(R.plurals.service_notification_tasks, taskCount, taskCount);
        }
        if (com.termux.app.settings.UseAsSetting.read(this) != com.termux.app.wall.UseAs.TERMINAL && worksOutOfSight())
            notificationText = res.getString(R.string.service_notification_working);
        final boolean wakeLockHeld = mWakeLock != null;
        if (wakeLockHeld)
            notificationText += " " + res.getString(R.string.service_notification_wake_lock);
        // Set notification priority
        // If holding a wake or wifi lock consider the notification of high priority since it's using power,
        // otherwise use a low priority
        int priority = (wakeLockHeld) ? NotificationCompat.PRIORITY_HIGH : NotificationCompat.PRIORITY_LOW;
        // Build the notification
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, TermuxConstants.TERMUX_APP_NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_service_notification)
                .setColor(0xFF607D8B)
                .setContentTitle(res.getString(R.string.application_name))
                .setContentText(notificationText)
                .setContentIntent(contentIntent)
                .setOngoing(true)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setPriority(priority);
        // Set Exit button action
        Intent exitIntent = new Intent(this, TermuxService.class).setAction(TERMUX_SERVICE.ACTION_STOP_SERVICE);
        builder.addAction(android.R.drawable.ic_delete, res.getString(R.string.notification_action_exit), PendingIntent.getService(this, 0, exitIntent, PendingIntent.FLAG_IMMUTABLE));


        // Set Wakelock button actions
        String newWakeAction = wakeLockHeld ? TERMUX_SERVICE.ACTION_WAKE_UNLOCK : TERMUX_SERVICE.ACTION_WAKE_LOCK;
        Intent toggleWakeLockIntent = new Intent(this, TermuxService.class).setAction(newWakeAction);
        String actionTitle = res.getString(wakeLockHeld ? R.string.notification_action_wake_unlock : R.string.notification_action_wake_lock);
        int actionIcon = wakeLockHeld ? android.R.drawable.ic_lock_idle_lock : android.R.drawable.ic_lock_lock;
        builder.addAction(actionIcon, actionTitle, PendingIntent.getService(this, 0, toggleWakeLockIntent, PendingIntent.FLAG_IMMUTABLE));


        return builder.build();
    }

    private void setupNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O)
            return;
        NotificationUtils.setupNotificationChannel(this, TermuxConstants.TERMUX_APP_NOTIFICATION_CHANNEL_ID, TermuxConstants.TERMUX_APP_NOTIFICATION_CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW);
    }

    /**
     * Update the shown foreground service notification after making any changes that affect it.
     */
    private synchronized void updateNotification() {
        if (mWakeLock == null && mShellManager.mTermuxSessions.isEmpty() && mShellManager.mTermuxTasks.isEmpty()
            && !activityKeepsServiceWhenEmpty()) {
            // Exit if we are updating after the user disabled all locks with no sessions or tasks running.
            // Not while the launcher shows Home over an empty Terminal: the activity binds without
            // BIND_AUTO_CREATE, so a stopped service disconnects it (onServiceDisconnected) and it
            // finishes, dropping the user to another launcher (WallRow.lastShellClosedShowsHome).
            LifecycleTrail.service("stop", "nothing left to run and the activity does not keep it");
            requestStopService();
        } else {
            settleNotification();
        }
    }

    /**
     * Whether the attached activity outlives the last shell: Home stays on screen over an empty
     * Terminal, and the activity finishes when this service stops. False with no activity attached.
     */
    private boolean activityKeepsServiceWhenEmpty() {
        TermuxTerminalSessionActivityClient client = mTermuxTerminalSessionActivityClient;
        return client != null && client.keepsServiceWhenEmpty();
    }

    private void setCurrentStoredTerminalSession(TerminalSession terminalSession) {
        if (terminalSession == null)
            return;
        // Make the newly created session the current one to be displayed
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(this);
        if (preferences == null)
            return;
        preferences.setCurrentSession(terminalSession.mHandle);
    }

    public synchronized boolean isTermuxSessionsEmpty() {
        return mShellManager.mTermuxSessions.isEmpty();
    }

    public synchronized int getTermuxSessionsSize() {
        return mShellManager.mTermuxSessions.size();
    }

    public synchronized List<TermuxSession> getTermuxSessions() {
        return mShellManager.mTermuxSessions;
    }

    @Nullable
    public synchronized TermuxSession getTermuxSession(int index) {
        if (index >= 0 && index < mShellManager.mTermuxSessions.size())
            return mShellManager.mTermuxSessions.get(index);
        else
            return null;
    }

    @Nullable
    public synchronized TermuxSession getTermuxSessionForTerminalSession(TerminalSession terminalSession) {
        if (terminalSession == null)
            return null;
        for (int i = 0; i < mShellManager.mTermuxSessions.size(); i++) {
            if (mShellManager.mTermuxSessions.get(i).getTerminalSession().equals(terminalSession))
                return mShellManager.mTermuxSessions.get(i);
        }
        return null;
    }

    public synchronized TermuxSession getLastTermuxSession() {
        return mShellManager.mTermuxSessions.isEmpty() ? null : mShellManager.mTermuxSessions.get(mShellManager.mTermuxSessions.size() - 1);
    }

    public synchronized int getIndexOfSession(TerminalSession terminalSession) {
        if (terminalSession == null)
            return -1;
        for (int i = 0; i < mShellManager.mTermuxSessions.size(); i++) {
            if (mShellManager.mTermuxSessions.get(i).getTerminalSession().equals(terminalSession))
                return i;
        }
        return -1;
    }

    public synchronized TerminalSession getTerminalSessionForHandle(String sessionHandle) {
        TerminalSession terminalSession;
        for (int i = 0, len = mShellManager.mTermuxSessions.size(); i < len; i++) {
            terminalSession = mShellManager.mTermuxSessions.get(i).getTerminalSession();
            if (terminalSession.mHandle.equals(sessionHandle))
                return terminalSession;
        }
        return null;
    }

    public synchronized AppShell getTermuxTaskForShellName(String name) {
        if (DataUtils.isNullOrEmpty(name))
            return null;
        AppShell appShell;
        for (int i = 0, len = mShellManager.mTermuxTasks.size(); i < len; i++) {
            appShell = mShellManager.mTermuxTasks.get(i);
            String shellName = appShell.getExecutionCommand().shellName;
            if (shellName != null && shellName.equals(name))
                return appShell;
        }
        return null;
    }

    public synchronized TermuxSession getTermuxSessionForShellName(String name) {
        if (DataUtils.isNullOrEmpty(name))
            return null;
        TermuxSession termuxSession;
        for (int i = 0, len = mShellManager.mTermuxSessions.size(); i < len; i++) {
            termuxSession = mShellManager.mTermuxSessions.get(i);
            String shellName = termuxSession.getExecutionCommand().shellName;
            if (shellName != null && shellName.equals(name))
                return termuxSession;
        }
        return null;
    }

    public boolean wantsToStop() {
        return mWantsToStop;
    }
}
