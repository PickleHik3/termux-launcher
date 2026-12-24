package com.termux.app.sound;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.AppEdition;
import com.termux.app.install.InstallRun;
import com.termux.app.notice.AppNotice;
import com.termux.app.setup.MesaSetupRun;
import com.termux.app.store.InstalledPackageVersion;
import com.termux.app.store.StoreCatalogue;
import com.termux.app.store.TlstoreInstaller;
import com.termux.app.x11.LinuxAppsNeeds;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Brings the sound server tlstore's fixed AAudio sink ({@link SoundOverlay}) without being asked,
 * whoever installed {@code pulseaudio}: "Set up Linux apps" installs both, but a desktop installed
 * with {@code pkg} brings only the server, whose own sink hangs after a pause. It is a small
 * download from the store that needs no package manager, and a notice says it is under way. One the
 * user removed stays removed.
 *
 * <p>{@link #next} is pure. {@link #look} is called on the sound worker; the install runs on a
 * thread of its own, since sound must not wait for a download.
 */
final class SoundAddOn {

    /** What to do now. */
    enum Step {
        /** Nothing to install: another edition, removed by the user, or none in the store fits. */
        NOTHING,
        /** An install is on that will settle by itself: look again shortly. */
        SOON,
        /** No network, or a failed try resting: the next time sound is needed is soon enough. */
        LATER,
        INSTALL
    }

    interface Host {
        /** Runs {@code task} on the sound worker after {@code delayMs}. */
        void later(long delayMs, @NonNull Runnable task);

        /** The launcher's server is still the one to bring it to: Sound on, no setup of the user's own. */
        boolean wanted();

        /** The fixed sink is installed and fits the server. Sound worker. */
        void installed();
    }

    private static final String LOG_TAG = "SoundAddOn";
    private static final String TLSTORE = SoundPaths.BIN + "/tlstore";
    /** Left once the add-on has been here, so its absence later is the user's doing. */
    private static final String HAD_MARKER = SoundPaths.STATE_DIR + "/had-" + SoundOverlay.ITEM_ID;
    private static final long LOOK_AGAIN_MS = 15_000;
    /** Ten minutes of looks, as long as {@link ServerArrival} waits for the same install. */
    private static final int LOOKS = 40;
    private static final long REST_AFTER_FAILURE_MS = 30L * 60L * 1000L;
    /** Tries in one life of the launcher. */
    private static final int MAX_TRIES = 5;
    private static final long INSTALL_LIMIT_MS = 5L * 60L * 1000L;

    @NonNull private final Context context;
    @NonNull private final Host host;
    // Sound worker only.
    private boolean installing;
    private boolean lookPending;
    private int looks;
    private int failures;
    private long failedAt;
    private boolean waits;

    SoundAddOn(@NonNull Context context, @NonNull Host host) {
        this.context = context;
        this.host = host;
    }

    /**
     * @param edition   this build's edition: the add-on is built for com.termux's server only
     * @param had       the add-on has been here before
     * @param present   its module is here now, for whichever release
     * @param installed the installed {@code pulseaudio} version, or null while it is half installed
     * @param listed    the version the store lists the add-on at, or null
     * @param busy      an install of the launcher's own runs, which may bring the add-on itself
     * @param online    some network reaches the internet
     * @param resting   the last try failed a short while ago
     */
    @NonNull
    static Step next(@NonNull AppEdition edition, boolean had, boolean present, @Nullable String installed,
                     @Nullable String listed, boolean busy, boolean online, boolean resting) {
        if (edition != AppEdition.TERMUX || (had && !present)) return Step.NOTHING;
        if (installed == null) return Step.SOON;
        if (!LinuxAppsNeeds.fits(listed, installed)) return Step.NOTHING;
        if (busy) return Step.SOON;
        return online && !resting ? Step.INSTALL : Step.LATER;
    }

    /** Whether the last look left something to do, so a return to the launcher looks again. */
    boolean waits() {
        return waits;
    }

    /** The add-on is here, and the server uses it or ({@code inUse} false) is still to be moved to it. */
    void isHere(boolean inUse) {
        waits = !inUse;
        noteIsHere();
    }

    /** From now on, gone means removed. */
    private void noteIsHere() {
        File marker = new File(HAD_MARKER);
        if (marker.exists()) return;
        try {
            Files.createDirectories(marker.getParentFile().toPath());
            marker.createNewFile();
        } catch (IOException | RuntimeException e) {
            Logger.logWarn(LOG_TAG, "Could not note the sound add-on: " + e.getMessage());
        }
    }

    /** The server runs without the fixed sink: install it when there is one to install. */
    void look() {
        looks = 0;
        lookNow();
    }

    private void lookNow() {
        if (installing || failures >= MAX_TRIES) return;
        boolean present = SoundOverlay.present();
        if (present) noteIsHere();
        boolean had = present || new File(HAD_MARKER).exists();
        boolean resting = failures > 0
            && android.os.SystemClock.elapsedRealtime() - failedAt < REST_AFTER_FAILURE_MS;
        // The main thread's to make; until it has, nothing of the launcher's installs.
        boolean busy = InstallRun.isBusy();
        Step step = next(AppEdition.of(context.getPackageName()), had, present,
            InstalledPackageVersion.installed("pulseaudio"),
            StoreCatalogue.version(SoundOverlay.ITEM_ID, readText(TlstoreInstaller.refreshedCatalogFile()),
                readText(TlstoreInstaller.shippedCatalogFile())),
            busy, MesaSetupRun.isOnline(context), resting);
        waits = step == Step.SOON || step == Step.LATER;
        if (step == Step.SOON) lookAgain();
        if (step == Step.INSTALL && new File(TLSTORE).canExecute()) install();
    }

    private void lookAgain() {
        if (lookPending || looks >= LOOKS) return;
        lookPending = true;
        looks++;
        host.later(LOOK_AGAIN_MS, () -> {
            lookPending = false;
            if (!host.wanted()) return;
            if (SoundOverlay.check()) host.installed();
            else lookNow();
        });
    }

    private void install() {
        installing = true;
        Logger.logInfo(LOG_TAG, "Installing the fixed sound sink");
        // Nobody asked for this download, so it says what it is; a later try does not say it again.
        if (failures == 0) AppNotice.show(context, R.drawable.ic_rl_download,
            context.getString(R.string.sound_add_on_downloading), true);
        Thread thread = new Thread(() -> {
            boolean ran = runInstall();
            host.later(0, () -> {
                installing = false;
                boolean works = ran && SoundOverlay.check();
                Logger.logInfo(LOG_TAG, "The fixed sound sink " + (works ? "is installed" : "did not install"));
                if (works) {
                    noteIsHere();
                    host.installed();
                    return;
                }
                failures++;
                failedAt = android.os.SystemClock.elapsedRealtime();
                waits = true;
            });
        }, "launcher-sound-add-on");
        thread.setDaemon(true);
        thread.start();
    }

    private boolean runInstall() {
        Process process = null;
        try {
            Map<String, String> env = new TermuxShellEnvironment().getEnvironment(context, false);
            env.put("TLSTORE_ASSUME_YES", "1");
            ProcessBuilder builder = new ProcessBuilder(TLSTORE, "install", SoundOverlay.ITEM_ID)
                .redirectErrorStream(true)
                .redirectOutput(new File("/dev/null"));
            builder.directory(new File(SoundPaths.HOME));
            builder.environment().clear();
            builder.environment().putAll(env);
            process = builder.start();
            process.getOutputStream().close();
            return process.waitFor(INSTALL_LIMIT_MS, TimeUnit.MILLISECONDS) && process.exitValue() == 0;
        } catch (IOException | RuntimeException e) {
            Logger.logWarn(LOG_TAG, "tlstore did not run: " + e.getMessage());
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } finally {
            if (process != null) process.destroy();
        }
    }

    @Nullable
    private static String readText(@NonNull File file) {
        try {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
