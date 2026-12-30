package com.termux.app;

import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.ContextThemeWrapper;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import com.jakewharton.processphoenix.ProcessPhoenix;
import com.termux.BuildConfig;
import com.termux.R;
import com.termux.app.terminal.MaterialTerminalColorScheme;
import com.termux.app.terminal.TermuxTerminalSessionActivityClient;
import com.termux.app.theme.templates.ThemeTemplates;
import com.termux.shared.errors.Error;
import com.termux.shared.android.ProcessUtils;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxBootstrap;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.crash.TermuxCrashUtils;
import com.termux.shared.termux.file.TermuxFileUtils;
import com.termux.shared.termux.settings.preferences.TerminalContrastLevel;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties;
import com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment;
import com.termux.shared.termux.shell.am.TermuxAmSocketServer;
import com.termux.shared.termux.shell.TermuxShellManager;
import com.termux.shared.theme.NightMode;
import com.termux.shared.termux.theme.TermuxThemeUtils;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.notice.AppNotice;
import com.termux.launcherctl.LauncherCtlApiServer;
import com.termux.launcherctl.LauncherCtlStartPolicy;
import com.termux.privileged.lane.PrivilegedLaneServer;

import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class TermuxApplication extends Application {

    private static final String LOG_TAG = "TermuxApplication";

    /**
     * Set once {@link #onCreate()} has done enough setup that a configuration change is worth
     * acting on. A callback that arrived while this was still false would be racing shell manager
     * and preference setup for no reason: nothing has read a wallpaper or written a session yet.
     */
    private volatile boolean mReady;

    /** {@code UI_MODE_NIGHT_MASK} bits last seen, so only an actual day/night flip does anything. */
    private volatile int mLastNightModeMask;
    /** The screen scale (dpi) the icon artwork was last sized for. */
    private volatile int mLastDensityDpi;

    /**
     * One thread for the start-up installers' asset compare-and-write, so they leave the main
     * thread without racing each other. The thread only exists once something is queued.
     */
    private static final ExecutorService INSTALLER_EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "TermuxInstallers");
        thread.setDaemon(true);
        return thread;
    });

    /** Where the start-up installers do their file work; see {@link #INSTALLER_EXECUTOR}. */
    @NonNull
    static Executor installerExecutor() {
        return INSTALLER_EXECUTOR;
    }

    public void onCreate() {
        super.onCreate();
        if (ProcessPhoenix.isPhoenixProcess(this)) {
            return;
        }
        Context context = getApplicationContext();
        com.termux.app.terminal.io.ExtraKeyActionLabels.registerIcons();
        // Set crash handler for the app
        TermuxCrashUtils.setDefaultCrashHandler(this);
        // Set log config for the app
        setLogConfig(context);
        if (isTaiRuntimeProcess(context)) {
            Logger.logInfo(LOG_TAG, "Starting TAI runtime process");
            return;
        }
        // The Linux windows host's process runs only LinuxWindowsService.
        String processName = currentProcessName(context);
        if (processName != null && processName.endsWith(":linuxwindows")) {
            Logger.logInfo(LOG_TAG, "Starting Linux windows process");
            return;
        }
        Logger.logDebug("Starting Application");
        // The install screen's notification opens the screen through this door; an install the
        // last process was running when it died is found here, and its notice says so.
        com.termux.app.install.InstallScreen.setDoor(
            com.termux.app.fragments.settings.termux.InstallRunFragment::intent);
        // A change of Linux apps open in, from any door, offers what that display lacks.
        com.termux.app.x11.LinuxAppsMissingOffer.watchDisplayChoice(context);
        com.termux.app.install.InstallRun.get(context);
        // Before any shell, restored sessions included (ADR 0036); a no-op until the prefix exists.
        com.termux.app.x11.ShellEnvironmentFiles.ensurePrefix(context);
        // Every transient message in the app — including the ones raised from termux-shared, which
        // cannot see the app module — lands in the in-app notice chip rather than a stock toast.
        AppNotice.install(this);
        AppInSight.install(this);
        Logger.setNoticePresenter(AppNotice::show);
        // Set TermuxBootstrap.TERMUX_APP_PACKAGE_MANAGER and TermuxBootstrap.TERMUX_APP_PACKAGE_VARIANT
        TermuxBootstrap.setTermuxPackageManagerAndVariant(BuildConfig.TERMUX_PACKAGE_VARIANT);
        // Terminal name and version reported to applications via XTVERSION ("CSI > 0 q")
        com.termux.terminal.TerminalEmulator.setXtVersion(BuildConfig.VERSION_NAME);
        // Before any session: whether a crash keeps the Ghostty core off, and memory pressure for it.
        com.termux.app.terminal.GhosttyFailSafes.install(this);
        // Before any session or pixel store: how much this phone lets the launcher hold (ADR 0065).
        // The terminal sizes its image quota by the phone already, so it takes only the step-down.
        com.termux.terminal.TerminalEmulator.setImageFrameQuotaScale(
            com.termux.app.memory.MemoryBudget.of(this).stepDownFactor());
        // Fold the old per-surface glass values into Global plus overrides. Must run before anything
        // reads a surface value, because every one of those reads now resolves through the link.
        TermuxAppSharedPreferences surfacePreferences = TermuxAppSharedPreferences.build(context);
        // Read before the wall migration stores its version: an earlier build ran it already.
        boolean wallMigrationStoredBefore = false;
        if (surfacePreferences != null) {
            // Decided once, before any migration below writes a bookkeeping key: a first run holds
            // only the log level, and every later check would otherwise see it as an upgrade.
            final boolean freshInstall = surfacePreferences.isFreshInstall();
            // An upgrade keeps the drawer type it had; decided on the real freshness, which the
            // appearance reset below would otherwise turn into "fresh".
            surfacePreferences.pinDrawerViewType(freshInstall);
            // An upgrade keeps its Dock without names under the icons.
            surfacePreferences.pinDockNames(freshInstall);
            // An upgrade keeps the Assistant's page without the terminal effect.
            surfacePreferences.pinAssistantEffect(freshInstall);
            // An upgrade with Rows of apps off keeps its bigger Dock icons.
            surfacePreferences.foldBarAppRows();
            // An upgrade's Linux apps keep opening as they did.
            surfacePreferences.pinLinuxAppsAlone(freshInstall);
            // They keep their display too.
            surfacePreferences.pinLinuxDisplayBackend(com.termux.app.wayland.LinuxDisplayBackend.keepsX11(
                freshInstall, Build.VERSION.SDK_INT, AppEdition.of(getPackageName())));
            // An upgrade starts the Drawer's Bottom search bar from its default, once.
            surfacePreferences.forgetDrawerSearchBottom(freshInstall);
            // An upgrade keeps the drawer categories it had; a newer default is offered, not added.
            if (surfacePreferences.getSharedPreferences() != null)
                com.termux.app.launcher.data.LauncherCategoryListStore.pinForUpgrade(
                    surfacePreferences.getSharedPreferences(), freshInstall);
            // An upgrade keeps the windows' Corners and Gap it wore before desktop tiles.
            if (surfacePreferences.getSharedPreferences() != null)
                com.termux.app.tiling.desktop.PaneLookPin.run(surfacePreferences.getSharedPreferences(), freshInstall);
            // The rim's switch and colour become one colour (the rim is always drawn), once.
            if (surfacePreferences.getSharedPreferences() != null)
                com.termux.app.tiling.desktop.PaneRimFold.run(surfacePreferences.getSharedPreferences(), freshInstall);
            // An install from before the wall rework takes Start in from its usage mode, once.
            android.content.SharedPreferences nudgeStore = surfacePreferences.getSharedPreferences();
            wallMigrationStoredBefore = nudgeStore != null && nudgeStore.contains(
                com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
                    .KEY_WALL_MIGRATION_VERSION);
            WallReworkMigration.migrateIfNeeded(surfacePreferences.getSharedPreferences());
            // The wall's pages are seeded from Start in, the default Home page, Use as and the
            // widget repository's page count, once; the count is read before anything changes it.
            com.termux.app.look.WallPagesMigration.migrateIfNeeded(
                surfacePreferences.getSharedPreferences(),
                () -> com.termux.app.launcher.widget.LauncherWidgetRepository.create(context)
                    .pageCount(),
                com.termux.app.wall.WallPagesStore.open(context));
            // The look's halves became pages (ADR 0015 §6): tell the preferences which page the
            // Terminal is, then fold the old half keys into wall values and Terminal-page
            // overrides, once, before any look migration or activity reads a look.
            com.termux.app.wall.WallPages.Page terminalPage =
                com.termux.app.wall.WallPagesStore.open(context).current().terminal();
            int terminalId = terminalPage == null ? -1 : terminalPage.id;
            surfacePreferences.getSharedPreferences().edit().putInt(
                com.termux.shared.termux.settings.preferences.PageLookKeys.KEY_TERMINAL_PAGE_ID,
                terminalId).apply();
            TermuxAppSharedPreferences.setTerminalPageId(terminalId);
            // With no Terminal page the Terminal's differing values have nowhere to go; the
            // upgrade still runs and records its version.
            com.termux.app.look.HalfLookUpgrade.run(
                new com.termux.app.look.PrefsLookStore(surfacePreferences.getSharedPreferences()),
                terminalId, -1);
            // The Display page the wall upgrade created starts with the Terminal page's look.
            com.termux.app.look.WallPagesMigration.copyLookToUpgradedDisplay(
                surfacePreferences.getSharedPreferences(),
                new com.termux.app.look.PrefsLookStore(surfacePreferences.getSharedPreferences()),
                terminalId);
            // Android's High contrast text, read before anything is dressed (#518).
            com.termux.app.chrome.AndroidReading.refresh(context);
            // A build with a higher appearance reset number puts everything the Appearance editor
            // owns back to a new install's, once; the look steps below then run as on a new
            // install. After the wall and page steps, which it keeps; never throws.
            // An install coming from v1 starts its look and layout fresh, once (ADR 0037); the look
            // steps below then run as on a new install. After the wall's pages, which it reads.
            final boolean fromV1 = com.termux.app.upgrade.TrmxUpgrade.runOnce(context, freshInstall);
            // A user's own keyboard layout file is the keyboard, once, v1 upgrade or not (#513).
            com.termux.app.upgrade.TrmxUpgrade.keepOwnKeyboardOnce(context, freshInstall);
            // Tidy dictation that went to the online model by itself keeps it, as its own pick, once.
            com.termux.ai.TidyOnlineCarryOver.runOnce(context);
            final boolean lookFresh = com.termux.app.surfaces.AppearanceReset.runAtStartUp(
                context, surfacePreferences, freshInstall) || freshInstall || fromV1;
            // Every look value moves into the one grid (ADR 0017), once, before the glass
            // controls' start-up work reads and writes looks through it.
            com.termux.app.wall.WallPagesStore wallStore =
                com.termux.app.wall.WallPagesStore.open(context);
            java.util.List<Integer> lookPageIds = new java.util.ArrayList<>();
            for (com.termux.app.wall.WallPages.Page page : wallStore.current().allPages())
                lookPageIds.add(page.id);
            surfacePreferences.migrateLookGrid(lookPageIds, lookFresh);
            // The Looks of 2026-12-09 (Clear takes Liquid's values), once, after the reset and the
            // grid hold the glass's numbers.
            com.termux.app.look.StoredTrmxLookStore.adoptLooks(
                new com.termux.app.look.PrefsLookStore(surfacePreferences.getSharedPreferences()),
                com.termux.app.look.StoredTrmxLookStore.physicalOver(surfacePreferences), lookFresh);
            // The glass controls' storage (the Tint amount, the Glass curve), once, then an install
            // still on a shipped Look whose values have since moved takes them now.
            com.termux.app.surfaces.GlassControlsMigration.runAtStartUp(surfacePreferences,
                lookFresh);
            // Margin is one number for every page: the Margin Home wore becomes Global's, once.
            com.termux.shared.termux.settings.preferences.LookGridMarginMigration.run(
                new com.termux.shared.termux.settings.preferences.LookGrid.PrefsStore(
                    surfacePreferences.getSharedPreferences()));
        }
        // Init app wide SharedProperties loaded from termux.properties
        TermuxAppSharedProperties properties = TermuxAppSharedProperties.init(context);
        // Init app wide shell manager
        TermuxShellManager shellManager = TermuxShellManager.init(context);
        // Set NightMode.APP_NIGHT_MODE
        TermuxThemeUtils.setAppNightMode(properties.getNightMode());
        // The upgrade nudge (appearance overhaul §6) is decided once, after the migrations.
        com.termux.app.setup.GlassResetNudgeCard.decideAtStart(context, surfacePreferences,
            properties.getNightMode(), wallMigrationStoredBefore);
        // Check and create termux files directory. If failed to access it like in case of secondary
        // user or external sd card installation, then don't run files directory related code
        Error error = TermuxFileUtils.isTermuxFilesDirectoryAccessible(this, true, true);
        boolean isTermuxFilesDirectoryAccessible = error == null;
        if (isTermuxFilesDirectoryAccessible) {
            Logger.logInfo(LOG_TAG, "Termux files directory is accessible");
            error = TermuxFileUtils.isAppsTermuxAppDirectoryAccessible(true, true);
            if (error != null) {
                Logger.logErrorExtended(LOG_TAG, "Create apps/termux-app directory failed\n" + error);
                return;
            }
            // Setup termux-am-socket server; the nix edition's termux-am/termux-setup-storage
            // clients depend on it, and the run-termux-am-socket-server property defaults true.
            TermuxAmSocketServer.setupTermuxAmSocketServer(context);
        } else {
            Logger.logErrorExtended(LOG_TAG, "Termux files directory is not accessible\n" + error);
        }
        // The privileged lane's socket (@<package>.priv): catalog tools that run as shell through
        // Shizuku. It starts whether or not Shizuku is there, so a client always gets an answer.
        PrivilegedLaneServer.getInstance().start(context);
        // Any revival of the main process (a package update brings it back as a service or
        // notification-listener host) binds the API; the activity's own call stays as a no-op
        // repeat. The start runs on the server's executor, not here.
        com.termux.app.assistant.NamedTerminals.shared().giveAgents(context);
        com.termux.launcherctl.TerminalRoutes.answeredBy(com.termux.app.assistant.NamedTerminals::shared);
        if (LauncherCtlStartPolicy.startsAtApplicationStart(currentProcessName(context),
            context.getPackageName())) {
            LauncherCtlApiServer.getInstance().ensureStartedAsync(context);
            if (isTermuxFilesDirectoryAccessible) com.termux.app.assistant.LauncherSkill.start(context);
        }
        // terl.conf: one watch, and a check for a file changed while the app was not running.
        com.termux.app.settings.TrmxConfWatcher.start(context,
            () -> com.termux.app.terminal.TerminalActionDispatcher.getInstance().redressChrome());
        // Init TermuxShellEnvironment constants and caches after everything has been setup including termux-am-socket server
        TermuxShellEnvironment.init(this);
        if (isTermuxFilesDirectoryAccessible) {
            // Stays synchronous: it writes under $PREFIX, which the bootstrap installer checks for
            // emptiness and replaces wholesale. The two installers below write only under ~/.termux
            // and run once per process, mostly on the installer thread.
            TermuxShellEnvironment.writeEnvironmentToFile(this);
            TermuxShellIntegrationInstaller.ensureInstalled(this);
            TermuxLauncherConfigInstaller.ensureInstalled(this);
        }
        mLastDensityDpi = context.getResources().getConfiguration().densityDpi;
        mLastNightModeMask = context.getResources().getConfiguration().uiMode
            & Configuration.UI_MODE_NIGHT_MASK;
        mReady = true;
    }

    @Override
    public void onTerminate() {
        super.onTerminate();
        LauncherCtlApiServer.getInstance().stop();
    }

    /**
     * The one config bit this class cares about: day/night. {@code TermuxActivity} only sees this
     * when it is next created, and while it is merely stopped — the ordinary case, since it is the
     * home screen and outlives being backgrounded — Android defers that recreation until the
     * activity is restarted rather than delivering it immediately (see
     * {@code TermuxTerminalSessionActivityClient.refreshMaterialTerminalColorsIfNeeded}'s javadoc
     * for the foreground half of this same path). Meanwhile any shell already running against
     * {@code ~/.termux/material-colors.sh} and the enabled theme templates — tmux's status line, a
     * live starship or herdr prompt — would keep painting the contrast the wallpaper wore before the
     * flip until the user reopens the launcher. This re-derives the export and reruns the template
     * pass from here instead, off the UI thread, so those tools do not have to wait.
     *
     * <p>It does push the new palette into the live sessions (D2) — the shells are running whether
     * an activity is or not, and a terminal wearing the palette from before the flip is the symptom
     * the whole path exists for. What it still leaves alone is everything that needs a live
     * activity: repainting a view, the window background, the in-app keyboard. All of that happens
     * unconditionally the moment {@code TermuxActivity.onCreate} next runs, recreated exactly
     * because this same config bit moved.
     */
    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (!mReady) return;
        if (newConfig.densityDpi != mLastDensityDpi) {
            mLastDensityDpi = newConfig.densityDpi;
            LauncherAppDataProvider scaled = LauncherAppDataProvider.peekInstance();
            if (scaled != null) scaled.onDisplayScaleChanged();
        }
        int nightModeMask = newConfig.uiMode & Configuration.UI_MODE_NIGHT_MASK;
        if (nightModeMask == mLastNightModeMask) return;
        mLastNightModeMask = nightModeMask;
        // An app or an icon pack can ship a night version of an icon, and no package changes to tell of it.
        LauncherAppDataProvider apps = LauncherAppDataProvider.peekInstance();
        if (apps != null && apps.hasLoadedApps()) apps.refreshAfterPackageChange(null, null);
        refreshThemeTemplatesForNightModeFlip(newConfig);
    }

    /**
     * Only the dynamic-wallpaper palette depends on day/night: the static from-scheme path derives
     * every role from {@code ~/.termux/colors.properties} through {@code LauncherSchemeTheme}, which
     * this deliberately does not touch — mutually exclusive with dynamic colors, and unaffected by
     * this event.
     *
     * <p>Passes are ordered through the same {@link ThemeTemplates} applier and the same background
     * thread the activity's own refresh uses, so whichever call lands last — this one or the
     * activity's, should the two race on resume — wins outright; the other stops between templates
     * rather than redoing finished work.
     *
     * <p>The sessions are told last, and from the export thread: the files the shells re-read have
     * to be on disk before anything tells them to re-read (D2). The ping itself has to happen on the
     * main looper — the session list is the one an activity's adapter observes — so the hand-off is
     * a post from there.
     */
    private void refreshThemeTemplatesForNightModeFlip(@NonNull Configuration newConfig) {
        Context context = getApplicationContext();
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(context, false);
        if (preferences == null || !preferences.isTerminalDynamicColorsEnabled()) return;
        TerminalContrastLevel level =
            com.termux.app.chrome.LegibilityLevel.terminalContrast(preferences);
        Configuration effectiveConfig = withPinnedNightMode(newConfig);
        ThemeTemplates.exportPaletteAndRunPassAsync(context, () -> {
            Context configuredContext = context.createConfigurationContext(effectiveConfig);
            // In the app-only picture's colours while the launcher wears them (ADR 0011).
            Context themedContext = com.termux.app.theme.AppOnlyWallpaperColors.wrap(
                new ContextThemeWrapper(configuredContext,
                    R.style.Theme_TermuxActivity_DayNight_NoActionBar));
            // No pane can be measured from here: the active palette stands on the ground the
            // activity last measured in this mode, so a flip does not undo a wallpaper's polarity.
            // The panes wear pale ink in the dark theme, as the activity's own build has them.
            return MaterialTerminalColorScheme.createPaletteSetOnLastGround(themedContext, level);
        }, palettes -> new Handler(Looper.getMainLooper()).post(
            () -> TermuxTerminalSessionActivityClient.pushExportedPaletteToLiveSessions(
                palettes.active())));
    }

    /**
     * {@code config} with the day/night bits the app is actually wearing.
     *
     * <p>{@code termux.properties}' {@code night-mode} can pin the app to day or night, and the
     * activity pins it with {@code setLocalNightMode} — so a system flip moves the configuration
     * delivered here without moving a single colour the app displays. Deriving from the raw
     * configuration exported the opposite palette to every shell, and nothing undid it: the activity
     * is not recreated by a flip it does not follow, and its resume check finds an unchanged
     * signature and stops. The flip is still worth following through — the wallpaper may have
     * changed with it — but it has to be followed in the mode the app is pinned to.
     */
    @NonNull
    @VisibleForTesting
    static Configuration withPinnedNightMode(@NonNull Configuration config) {
        NightMode nightMode = NightMode.getAppNightMode();
        if (nightMode == NightMode.SYSTEM) return config;
        Configuration pinned = new Configuration(config);
        pinned.uiMode = (pinned.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
            | (nightMode.forcesNight()
                ? Configuration.UI_MODE_NIGHT_YES
                : Configuration.UI_MODE_NIGHT_NO);
        return pinned;
    }

    public static void setLogConfig(Context context) {
        Logger.setDefaultLogTag(TermuxConstants.TERMUX_APP_NAME);
        // Load the log level from shared preferences and set it to the {@link Logger.CURRENT_LOG_LEVEL}
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(context);
        if (preferences == null)
            return;
        preferences.setLogLevel(null, preferences.getLogLevel());
    }

    private boolean isTaiRuntimeProcess(Context context) {
        String processName = currentProcessName(context);
        return processName != null && processName.endsWith(":tai_runtime");
    }

    private String currentProcessName(Context context) {
        // Application.getProcessName() answers locally; the running-processes query is a binder
        // call into the system server, kept only for the releases without it.
        String processName = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
            ? Application.getProcessName() : null;
        if (processName == null)
            processName = ProcessUtils.getAppProcessNameForPid(context, android.os.Process.myPid());
        return processName;
    }
}
