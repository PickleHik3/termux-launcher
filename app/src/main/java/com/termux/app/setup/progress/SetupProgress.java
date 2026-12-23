package com.termux.app.setup.progress;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.AnyThread;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.ai.TaiDownloadHub;
import com.termux.ai.TaiDownloadQueue;
import com.termux.ai.TaiModelStore;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.termux.InstallRunFragment;
import com.termux.app.fragments.settings.termux.TaiModelCentreFragment;
import com.termux.app.fragments.settings.termux.X11DisplayPreferencesFragment;
import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;
import com.termux.app.install.InstallScreen;
import com.termux.app.setup.MesaFirstSetup;
import com.termux.app.setup.MesaSetupRun;
import com.termux.app.setup.FirstFont;
import com.termux.app.setup.ShellNews;
import com.termux.app.fonts.FontInstallCoordinator;
import com.termux.app.fragments.settings.termux.TermuxFontsPreferencesFragment;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * What setup still has going, read from the install runner, the model downloads and the graphics
 * step as they are: it keeps no progress of its own, so a screen made again says what is true now.
 * It listens only while someone shows it. Main thread.
 */
@MainThread
public final class SetupProgress {

    /** A download that failed longer ago than this is history, not setup. */
    private static final long FAILED_DOWNLOAD_MS = 24L * 60L * 60L * 1000L;

    @Nullable private static SetupProgress instance;

    @NonNull private final Context app;
    @NonNull private final SetupStatus.Dismissed dismissed = new SetupStatus.Dismissed();
    @NonNull private final List<Runnable> watchers = new ArrayList<>();
    @NonNull private BooleanSupplier terminalFailed = () -> false;
    @NonNull private BooleanSupplier terminalPreparing = () -> false;
    @NonNull private List<TaiDownloadHub.Snapshot> downloads = Collections.emptyList();
    @Nullable private SetupStatus told;
    @NonNull private List<SetupStatus> toldAll = Collections.emptyList();
    private final InstallRun.Listener onInstall = this::changed;
    private final FontInstallCoordinator.Listener onFont = progress -> changed();
    private final TaiDownloadHub.Listener onDownloads = now -> {
        downloads = now;
        changed();
    };

    private SetupProgress(@NonNull Context app) {
        this.app = app;
    }

    @NonNull
    public static SetupProgress get(@NonNull Context context) {
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        if (instance == null || instance.app != app) instance = new SetupProgress(app);
        return instance;
    }

    /** Whether the terminal's own setup failed, and whether it runs: the installer's to say. */
    public void setTerminal(@NonNull BooleanSupplier failed, @NonNull BooleanSupplier preparing) {
        terminalFailed = failed;
        terminalPreparing = preparing;
    }

    /** Runs {@code watcher} whenever {@link #shown} or anything else outstanding became another. */
    public void watch(@NonNull Runnable watcher) {
        if (watchers.contains(watcher)) return;
        watchers.add(watcher);
        if (watchers.size() > 1) return;
        InstallRun.get(app).addListener(onInstall);
        // Hands over what is downloading right away.
        TaiDownloadHub.get(app).addListener(onDownloads);
        FontInstallCoordinator.getInstance(app).addListener(onFont);
        told = shown();
        toldAll = all();
    }

    public void unwatch(@NonNull Runnable watcher) {
        if (!watchers.remove(watcher) || !watchers.isEmpty()) return;
        InstallRun.get(app).removeListener(onInstall);
        TaiDownloadHub.get(app).removeListener(onDownloads);
        FontInstallCoordinator.getInstance(app).removeListener(onFont);
    }

    /** Looks again after something that tells nobody by itself: the terminal's setup, the graphics step. */
    public void check() {
        changed();
    }

    /** {@link #check} from any thread. */
    @AnyThread
    public static void checkSoon(@NonNull Context context) {
        new Handler(Looper.getMainLooper()).post(() -> get(context).check());
    }

    /** Runs at every line an install writes: only another status is told. */
    private void changed() {
        List<SetupStatus> all = all();
        SetupStatus now = dismissed.first(all);
        if (SetupStatus.same(now, told) && SetupStatus.same(all, toldAll)) return;
        told = now;
        toldAll = all;
        for (Runnable watcher : new ArrayList<>(watchers)) watcher.run();
    }

    /** The one to show on Home and the Workspace: the first outstanding one not sent away, or null. */
    @Nullable
    public SetupStatus shown() {
        return dismissed.first(all());
    }

    /** The one Settings names, sent away or not; null when nothing is outstanding. */
    @Nullable
    public SetupStatus outstanding() {
        List<SetupStatus> all = allOutstanding();
        return all.isEmpty() ? null : all.get(0);
    }

    /** The first set-up that stopped, which only the user can go on with and has not sent away, or null. */
    @Nullable
    public SetupStatus needsUser() {
        for (SetupStatus status : allOutstanding())
            if (status.isStoppedSetup() && !dismissed.holds(status)) return status;
        return null;
    }

    /** Everything that still runs, waits or needs the user, sent away or not. */
    @NonNull
    public List<SetupStatus> allOutstanding() {
        if (watchers.isEmpty()) downloads = TaiDownloadHub.get(app).snapshot();
        List<SetupStatus> all = all();
        all.removeIf(status -> status.kind == SetupStatus.Kind.READY);
        return all;
    }

    /** Puts {@code status} away; it comes back only as {@link SetupStatus.Dismissed} says. */
    public void dismiss(@NonNull SetupStatus status) {
        dismissed.add(status);
        if (status.about == SetupStatus.About.SHELL) ShellNews.told(app);
        if (status.about == SetupStatus.About.FONT && status.kind == SetupStatus.Kind.ATTENTION) FirstFont.told(app);
        changed();
    }

    @NonNull
    private List<SetupStatus> all() {
        SetupStatus.Parts parts = new SetupStatus.Parts();
        parts.terminalFailed = terminalFailed.getAsBoolean();
        InstallRun run = InstallRun.get(app);
        parts.install = run.state();
        parts.job = run.job();
        parts.startedAtMs = run.startedAtMs();
        parts.terminalPreparing = terminalPreparing.getAsBoolean();
        parts.next = run.next();
        parts.nextWaits = run.waitsForTerminal();
        parts.unfinished = run.unfinished();
        long since = System.currentTimeMillis() - FAILED_DOWNLOAD_MS;
        for (TaiDownloadHub.Snapshot download : downloads) {
            if (download.isLive()) {
                parts.modelsLive = true;
                continue;
            }
            if (download.updatedAtMs <= since) continue;
            // One the user paused is theirs to go on with, and nothing to report.
            if (TaiDownloadQueue.continuesByItself(download.record)) parts.modelsWaiting = true;
            else if (TaiModelStore.STATE_FAILED.equals(download.status)
                || (TaiModelStore.STATE_PAUSED.equals(download.status)
                    && !TaiModelStore.PAUSED_USER.equals(download.pausedReason)))
                parts.modelFailedAtMs = Math.max(parts.modelFailedAtMs, download.updatedAtMs);
        }
        parts.graphicsWaiting = MesaSetupRun.cardState(app) == MesaFirstSetup.CardState.WAITING;
        FirstFont.State font = FirstFont.state(app);
        parts.fontLive = font == FirstFont.State.INSTALLING;
        parts.fontFailed = font == FirstFont.State.FAILED;
        parts.shellReady = run.state() != InstallRun.State.RUNNING && ShellNews.ready(app);
        return SetupStatus.of(parts);
    }

    /** {@code status} in words. */
    @NonNull
    public static String text(@NonNull Context context, @NonNull SetupStatus status) {
        boolean attention = status.kind == SetupStatus.Kind.ATTENTION;
        switch (status.about) {
            case TERMINAL: return context.getString(attention ? R.string.bootstrap_error_title
                : R.string.flow_terminal_preparing);
            case MODELS: return context.getString(attention ? R.string.setup_progress_models_failed
                : status.kind == SetupStatus.Kind.WAITING ? R.string.setup_progress_models_waiting
                : R.string.setup_progress_models);
            case FONT: return context.getString(attention ? R.string.setup_progress_font_failed
                : R.string.setup_progress_font);
            case SHELL: return context.getString(R.string.setup_progress_shell_ready);
            case GRAPHICS: return context.getString(R.string.setup_progress_graphics_waiting);
            case INSTALL:
            default:
                String title = InstallScreen.title(context, status.job);
                if (attention) return context.getString(R.string.setup_progress_failed, title);
                if (status.kind == SetupStatus.Kind.WAITING)
                    return context.getString(R.string.setup_progress_waits_terminal, title);
                // "Removing XFCE" says it already.
                return status.job == null || status.job.kind == InstallJob.Kind.DESKTOP_REMOVE ? title
                    : context.getString(R.string.setup_progress_installing, title);
        }
    }

    /** {@code status} in the two words a Workspace's top bar has room for. */
    @NonNull
    static String shortText(@NonNull Context context, @NonNull SetupStatus status) {
        switch (status.kind) {
            case ATTENTION: return context.getString(R.string.setup_progress_short_attention);
            case WAITING: return context.getString(R.string.setup_progress_short_waiting);
            case READY: return context.getString(R.string.setup_progress_short_shell_ready);
            case WORKING:
            default: return context.getString(R.string.setup_progress_short_working);
        }
    }

    /** The terminal's setup is explained on Home, where a retry starts it: asked for from Settings. */
    private static boolean explainTerminal;

    /** Whether Home was opened to explain the terminal's failed setup; asked once. */
    public static boolean takeExplainTerminal() {
        boolean asked = explainTerminal;
        explainTerminal = false;
        return asked;
    }

    /** Opens where {@code status} is followed and tried again; the install screen for null. */
    public static void open(@NonNull Context context, @Nullable SetupStatus status) {
        // Home says how the terminal's setup goes; there is no screen of its own for it.
        if (status != null && status.about == SetupStatus.About.TERMINAL
            && status.kind == SetupStatus.Kind.WORKING) return;
        if (status != null && status.about == SetupStatus.About.SHELL) {
            // Read; there is nowhere to go for it.
            get(context).dismiss(status);
            return;
        }
        Intent intent;
        // From a Settings page the screen goes on top of it, so Back returns there.
        SettingsActivity settings = context instanceof SettingsActivity ? (SettingsActivity) context : null;
        if (settings != null && settings.getSupportFragmentManager().isStateSaved()) return;
        if (status != null && status.about == SetupStatus.About.MODELS) {
            if (settings != null) {
                settings.openScreen(TaiModelCentreFragment.class, R.string.tai_model_centre_title, null);
                return;
            }
            intent = SettingsActivity.createFragmentIntent(context, TaiModelCentreFragment.class,
                R.string.tai_model_centre_title);
        } else if (status != null && status.about == SetupStatus.About.FONT) {
            if (settings != null) {
                settings.openScreen(TermuxFontsPreferencesFragment.class,
                    R.string.termux_fonts_preferences_title, null);
                return;
            }
            intent = SettingsActivity.createFragmentIntent(context, TermuxFontsPreferencesFragment.class,
                R.string.termux_fonts_preferences_title);
        } else if (status != null && status.about == SetupStatus.About.GRAPHICS) {
            if (settings != null) {
                settings.openScreen(X11DisplayPreferencesFragment.class,
                    R.string.settings_terminal_sub_linux_apps_title, null);
                return;
            }
            intent = SettingsActivity.createFragmentIntent(context, X11DisplayPreferencesFragment.class,
                R.string.settings_terminal_sub_linux_apps_title);
        } else if (status != null && status.about == SetupStatus.About.TERMINAL) {
            explainTerminal = true;
            intent = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
        } else {
            if (status != null && status.kept != null) InstallRun.get(context).recall(status.kept);
            if (settings != null) {
                InstallRunFragment.open(settings);
                return;
            }
            intent = InstallScreen.intent(context);
        }
        if (intent == null) return;
        if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(intent);
        } catch (RuntimeException ignored) {
            // A Settings that cannot open must not take Home with it.
        }
    }
}
