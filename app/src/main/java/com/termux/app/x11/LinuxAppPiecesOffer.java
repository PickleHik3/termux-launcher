package com.termux.app.x11;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import com.termux.R;
import com.termux.app.AppEdition;
import com.termux.app.fragments.settings.termux.InstallRunFragment;
import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;
import com.termux.app.notice.AppNotice;
import com.termux.app.notice.AppNoticeItem;
import com.termux.app.sound.LauncherSound;
import com.termux.app.wayland.LinuxDisplayBackend;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Predicate;

/**
 * Offers the pieces a Linux app would use and the phone lacks, at the moment one opens: a desktop
 * installed with {@code pkg} rather than Set up Linux apps has no text-field keyboard, and an older
 * XFCE no wallpaper. It goes by what is installed, not by whether set-up ran, says each missing
 * piece once, and its tap installs all of them on the install screen. Termux edition only: VAJ's
 * repository is not checked for these packages, and nix has its own way.
 */
final class LinuxAppPiecesOffer {

    private static final String LOG_TAG = "LinuxAppPiecesOffer";
    /** The missing packages already told about. Left out of settings backups by its prefix. */
    @VisibleForTesting static final String KEY_TOLD = "launcher_install_pieces_told";

    /** One look at a time, so two opens in a row do not both tell. */
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "linux-app-pieces");
        thread.setDaemon(true);
        return thread;
    });

    private LinuxAppPiecesOffer() {}

    /**
     * {@code app} opens on {@code display}. {@code saidAnyway} (off the main thread): this open has
     * a notice of its own whose tap installs the same things, so this one keeps quiet.
     */
    @MainThread
    static void onOpen(@NonNull Context context, @NonNull LinuxAppCatalog.LinuxApp app,
                       @NonNull LinuxDisplayBackend display, @NonNull String windowManager,
                       @NonNull Predicate<LinuxAppsNeeds.Facts> saidAnyway) {
        if (AppEdition.of(context.getPackageName()) != AppEdition.TERMUX) return;
        EXECUTOR.execute(() -> {
            try {
                look(context, app, display, windowManager, saidAnyway);
            } catch (RuntimeException e) {
                // Nothing to offer is the safe answer.
                Logger.logWarn(LOG_TAG, "Could not look for what " + app.id + " lacks: " + e);
            }
        });
    }

    @WorkerThread
    private static void look(@NonNull Context context, @NonNull LinuxAppCatalog.LinuxApp app,
                             @NonNull LinuxDisplayBackend display, @NonNull String windowManager,
                             @NonNull Predicate<LinuxAppsNeeds.Facts> saidAnyway) {
        // The launcher's own install may be bringing them right now.
        if (InstallRun.isBusy()) return;
        LinuxAppsNeeds.Facts facts = LinuxAppsNeedsProbe.facts(context, display);
        // No package database that can be read: nothing is known to be missing.
        if (facts.installed.isEmpty()) return;
        LinuxAppsNeeds.Missing shared = LinuxAppsNeeds.missing(facts);
        DesktopCatalogue.Desktop desktop = X11LinuxAppRunner.piecesDesktop(app, facts.edition);
        String[] own = desktop == null ? new String[0] : desktop.packages();
        File prefix = new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH);
        List<String> ownMissing = DesktopPieces.missingFromInstalledDesktop(own,
            file -> new File(prefix, file).exists());

        boolean distro = app.container.kind == ProotDistro.Container.Kind.DISTRO;
        List<String> used = used(LinuxAppsNeeds.wanted(facts.edition, display, facts.driver), display,
            app.session, distro, windowManager,
            LauncherSound.get(context).status() != LauncherSound.Status.OFF);
        for (String name : own) if (!used.contains(name)) used.add(name);
        List<String> missing = new ArrayList<>();
        for (String name : used) if (shared.packages.contains(name) || ownMissing.contains(name)) missing.add(name);

        SharedPreferences store = GuiAppsSetupGuide.preferences(context);
        Set<String> told = new HashSet<>(store.getStringSet(KEY_TOLD, Collections.emptySet()));
        boolean tell = !told.containsAll(missing);
        if (tell && saidAnyway.test(facts)) return;
        Set<String> toldNow = toldAfter(told, used, missing);
        if (!toldNow.equals(told)) store.edit().putStringSet(KEY_TOLD, toldNow).apply();
        if (!tell) return;

        Logger.logInfo(LOG_TAG, "Opening " + app.id + " without " + missing);
        InstallJob job = job(context, missing, shared.graphicsAddOn && !distro, display);
        new Handler(Looper.getMainLooper()).post(() -> AppNotice.shell(context,
            context.getString(app.session ? R.string.linux_desktop_pieces_title : R.string.linux_app_pieces_title),
            context.getString(R.string.linux_app_pieces_sub),
            null, true, () -> InstallRunFragment.run(context, job),
            // Long enough to read the offer and reach for it.
            AppNoticeItem.Hold.UNDO.ms));
    }

    /**
     * The install of {@code missing}, and of the graphics add-on. The sound add-on is left out: the
     * server gets it by itself (SoundAddOn), unless it was removed.
     */
    @NonNull
    static InstallJob job(@NonNull Context context, @NonNull List<String> missing, boolean graphicsAddOn,
                          @NonNull LinuxDisplayBackend display) {
        String command = LinuxAppsNeeds.command(new LinuxAppsNeeds.Missing(missing, graphicsAddOn, false),
            AppEdition.of(context.getPackageName()));
        return InstallJob.of(InstallJob.Kind.MISSING, command)
            // Named by what it installs: another install of missing pieces does not stand in for it.
            .named("", "pieces " + String.join(" ", missing))
            .checkedBy(() -> Collections.disjoint(missing,
                LinuxAppsNeeds.missing(LinuxAppsNeedsProbe.facts(context, display)).packages));
    }

    /**
     * What of {@code wanted} this open uses. The window manager is for apps on X11 Display, and only
     * while it is the one configured: a desktop brings its own and Wayland Display needs none. A
     * distro draws in software, so the phone's graphics packages are nothing to it. The sound
     * server is not missed while the Sound switch is off. Pure.
     */
    @NonNull
    static List<String> used(@NonNull List<String> wanted, @NonNull LinuxDisplayBackend display,
                             boolean session, boolean distro, @NonNull String windowManager, boolean sound) {
        List<String> used = new ArrayList<>(wanted);
        if (display == LinuxDisplayBackend.WAYLAND || session
            || !windowManager.trim().startsWith(GuiAppsSetup.WINDOW_MANAGER_PACKAGE)) {
            used.remove(GuiAppsSetup.WINDOW_MANAGER_PACKAGE);
        }
        if (distro) used.removeAll(LinuxAppsNeeds.graphicsPackages(AppEdition.TERMUX, X11GpuProbe.Profile.TURNIP_ZINK));
        if (!sound) used.remove(GuiAppsSetup.AUDIO_PACKAGE);
        return used;
    }

    /**
     * What has been told about once this open has been looked at: {@code told}, less the pieces of
     * {@code looked} that are there now (gone again later is news again), plus {@code missing}. Pure.
     */
    @NonNull
    static Set<String> toldAfter(@NonNull Set<String> told, @NonNull Collection<String> looked,
                                 @NonNull Collection<String> missing) {
        Set<String> after = new LinkedHashSet<>(told);
        after.removeAll(new HashSet<>(looked));
        after.addAll(missing);
        return after;
    }
}
