package com.termux.app;

import android.app.Activity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.termux.app.material.M3;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.system.Os;
import android.text.TextUtils;
import android.util.Pair;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import android.view.WindowManager;
import com.termux.R;
import com.termux.shared.file.FileUtils;
import com.termux.shared.shell.command.ExecutionCommand;
import com.termux.shared.shell.command.runner.app.AppShell;
import com.termux.shared.termux.crash.TermuxCrashUtils;
import com.termux.shared.termux.file.TermuxFileUtils;
import com.termux.shared.logger.Logger;
import com.termux.shared.markdown.MarkdownUtils;
import com.termux.shared.errors.Error;
import com.termux.shared.android.PackageUtils;
import com.termux.shared.android.SELinuxUtils;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxUtils;
import com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment;
import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import static com.termux.shared.termux.TermuxConstants.TERMUX_PREFIX_DIR;
import static com.termux.shared.termux.TermuxConstants.TERMUX_PREFIX_DIR_PATH;
import static com.termux.shared.termux.TermuxConstants.TERMUX_STAGING_PREFIX_DIR;
import static com.termux.shared.termux.TermuxConstants.TERMUX_STAGING_PREFIX_DIR_PATH;

/**
 * Install the Termux bootstrap packages if necessary by following the below steps:
 * <p/>
 * (1) If $PREFIX already exist, assume that it is correct and be done. Note that this relies on that we do not create a
 * broken $PREFIX directory below.
 * <p/>
 * (2) A progress dialog is shown with "Installing..." message and a spinner.
 * <p/>
 * (3) A staging directory, $STAGING_PREFIX, is cleared if left over from broken installation below.
 * <p/>
 * (4) The architecture is determined, and its zip is downloaded and checked: {@link BootstrapPackage}.
 * <p/>
 * (5) The zip, containing entries relative to the $PREFIX, is extracted by a zip input stream continuously
 * encountering zip file entries:
 * <p/>
 * (5.1) If the zip entry encountered is SYMLINKS.txt, go through it and remember all symlinks to setup.
 * <p/>
 * (5.2) For every other zip entry, extract it into $STAGING_PREFIX and set execute permissions if necessary.
 */
public final class TermuxInstaller {

    private static final String LOG_TAG = "TermuxInstaller";
    /** How long the download may go without a connection, or without a byte, before it fails. */
    private static final int DOWNLOAD_TIMEOUT_MS = 30_000;
    private static final String BOOTSTRAP_SECOND_STAGE_OLD_PATH = "etc/termux/bootstrap/termux-bootstrap-second-stage.sh";
    private static final String BOOTSTRAP_SECOND_STAGE_NEW_PATH = "etc/termux/termux-bootstrap/second-stage/termux-bootstrap-second-stage.sh";

    /** Whether the prefix holds a bootstrap: its login binary is in place. Reads one file's status. */
    static boolean isBootstrapInstalled() {
        return new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/login").isFile();
    }

    /**
     * Performs bootstrap setup if necessary.
     *
     * <p>
     * An install already running is joined rather than started again: {@link BootstrapRun}.
     *
     * @param whenSettled runs on the main thread once the install has ended, installed or failed
     *                    (after its progress dialog is gone); not run when there is no install
     * @param shownElsewhere asked whenever there is something to say: true while the first launch
     *                    is up, which shows the progress and the failure on its own pages
     * @return whether an install is running
     */
    static boolean setupBootstrapIfNeeded(final Activity activity, final Runnable whenDone,
                                          @Nullable final Runnable whenSettled,
                                          final BooleanSupplier shownElsewhere) {
        // Before the prefix is looked at: it already has its login binary in the second stage.
        if (sRun.isRunning()) {
            Logger.logInfo(LOG_TAG, "A bootstrap install is already running; waiting for it.");
            sRun.join(new Waiter(activity, whenDone, whenSettled, shownElsewhere));
            return true;
        }
        // A failed setup waits for the person: see BootstrapRecovery.
        if (sFailure != null) {
            Logger.logInfo(LOG_TAG, "The last bootstrap install failed; waiting to be asked again.");
            return false;
        }
        String bootstrapErrorMessage;
        Error filesDirectoryAccessibleError;
        // This will also call Context.getFilesDir(), which should ensure that termux files directory
        // is created if it does not already exist
        filesDirectoryAccessibleError = TermuxFileUtils.isTermuxFilesDirectoryAccessible(activity, true, true);
        boolean isFilesDirectoryAccessible = filesDirectoryAccessibleError == null;
        // Termux can only be run as the primary user (device owner) since only that
        // account has the expected file system paths. Verify that:
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !PackageUtils.isCurrentUserThePrimaryUser(activity)) {
            bootstrapErrorMessage = activity.getString(R.string.bootstrap_error_not_primary_user_message, MarkdownUtils.getMarkdownCodeForString(TERMUX_PREFIX_DIR_PATH, false));
            Logger.logError(LOG_TAG, "isFilesDirectoryAccessible: " + isFilesDirectoryAccessible);
            Logger.logError(LOG_TAG, bootstrapErrorMessage);
            fail(activity, BootstrapRecovery.Failure.unsupported(bootstrapErrorMessage), whenDone, whenSettled, shownElsewhere);
            return false;
        }
        // Android assigns the SELinux domain from the highest target sdk version in the app's
        // sharedUserId group and remembers it until every member is uninstalled, so the app can be
        // put in a domain that forbids executing anything under $PREFIX even though it targets
        // sdk 28 itself. Check before touching the prefix: the bootstrap would extract fine and
        // then fail deep inside its second stage, and the prefix would be deleted with it.
        String restrictedDomain = getRestrictedSELinuxDomain();
        if (restrictedDomain != null) {
            Logger.logError(LOG_TAG, "isFilesDirectoryAccessible: " + isFilesDirectoryAccessible);
            fail(activity, execRestricted(activity, restrictedDomain), whenDone, whenSettled, shownElsewhere);
            return false;
        }
        if (!isFilesDirectoryAccessible) {
            bootstrapErrorMessage = Error.getMinimalErrorString(filesDirectoryAccessibleError);
            //noinspection SdCardPath
            if (PackageUtils.isAppInstalledOnExternalStorage(activity) && !TermuxConstants.TERMUX_FILES_DIR_PATH.equals(activity.getFilesDir().getAbsolutePath().replaceAll("^/data/user/0/", "/data/data/"))) {
                bootstrapErrorMessage += "\n\n" + activity.getString(R.string.bootstrap_error_installed_on_portable_sd, MarkdownUtils.getMarkdownCodeForString(TERMUX_PREFIX_DIR_PATH, false));
            }
            fail(activity, BootstrapRecovery.Failure.at(BootstrapRecovery.Step.PREPARE, bootstrapErrorMessage), whenDone, whenSettled, shownElsewhere);
            return false;
        }
        // If prefix directory exists, even if its a symlink to a valid directory and symlink is not broken/dangling
        if (FileUtils.directoryFileExists(TERMUX_PREFIX_DIR_PATH, true)) {
            if (TermuxFileUtils.isTermuxPrefixDirectoryEmpty()) {
                Logger.logInfo(LOG_TAG, "The termux prefix directory \"" + TERMUX_PREFIX_DIR_PATH + "\" exists but is empty or only contains specific unimportant files.");
            } else {
                String loginBinaryPath = TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/login";
                Error loginBinaryError = FileUtils.validateRegularFileExistenceAndPermissions(
                    "termux login binary", loginBinaryPath, TERMUX_PREFIX_DIR_PATH,
                    FileUtils.APP_EXECUTABLE_FILE_PERMISSIONS, true, true, false
                );
                if (loginBinaryError == null) {
                    whenDone.run();
                    return false;
                }
                Logger.logWarn(LOG_TAG, "The termux prefix directory exists but bootstrap appears incomplete/broken. Reinstalling bootstrap. " +
                    Error.getMinimalErrorString(loginBinaryError));
            }
        } else if (FileUtils.fileExists(TERMUX_PREFIX_DIR_PATH, false)) {
            Logger.logInfo(LOG_TAG, "The termux prefix directory \"" + TERMUX_PREFIX_DIR_PATH + "\" does not exist but another file exists at its destination.");
        }
        sRun.join(new Waiter(activity, whenDone, whenSettled, shownElsewhere));
        final Context context = activity.getApplicationContext();
        new Thread(() -> {
            BootstrapRecovery.Failure failure = install(context);
            new Handler(Looper.getMainLooper()).post(() -> onInstallEnded(failure));
        }, "TermuxBootstrap").start();
        return true;
    }

    /** The install this process runs, and the activities waiting for it. Main thread. */
    private static final BootstrapRun<Waiter> sRun = new BootstrapRun<>();

    /** An activity that waits for the install, with the progress it shows meanwhile. */
    private static final class Waiter {
        final Activity activity;
        final Runnable whenDone;
        @Nullable final Runnable whenSettled;
        final BooleanSupplier shownElsewhere;
        @Nullable final AlertDialog progress;

        Waiter(Activity activity, Runnable whenDone, @Nullable Runnable whenSettled,
               BooleanSupplier shownElsewhere) {
            this.activity = activity;
            this.whenDone = whenDone;
            this.whenSettled = whenSettled;
            this.shownElsewhere = shownElsewhere;
            this.progress = shownElsewhere.getAsBoolean() ? null : showInstallProgress(activity);
        }

        boolean isGone() {
            return activity.isFinishing() || activity.isDestroyed();
        }
    }

    /** Why the last install failed, until another is asked for ({@link #forgetFailure}). Main thread. */
    @Nullable private static BootstrapRecovery.Failure sFailure;

    /** Whether the terminal's setup failed and waits to be asked again. */
    static boolean hasFailed() {
        return sFailure != null;
    }

    /** Whether the terminal's setup runs now. */
    static boolean isInstalling() {
        return sRun.isRunning();
    }

    /** Whether there is a terminal to use, for what waits for one. */
    @NonNull
    static com.termux.app.setup.TerminalState state() {
        return com.termux.app.setup.TerminalState.of(isBootstrapInstalled(), sRun.isRunning(), sFailure != null,
            sFailure != null && sFailure.canRetry());
    }

    /** Whether a shell started now would find its packages, as far as this process's setup goes. */
    static boolean allowsShells() {
        return sFailure == null && !sRun.isRunning();
    }

    /** Explains the failure again, for someone who asked for a terminal. */
    static void explainFailure(@NonNull Activity activity, @NonNull Runnable retry) {
        if (sFailure != null) BootstrapRecovery.show(activity, sFailure, retry);
    }

    /** Lets the next {@link #setupBootstrapIfNeeded} install again. */
    static void forgetFailure() {
        sFailure = null;
    }

    /** Keeps {@code failure}, reports it and explains it. Main thread. */
    private static void fail(@NonNull Activity activity, @NonNull BootstrapRecovery.Failure failure,
                             @NonNull Runnable whenDone, @Nullable Runnable whenSettled,
                             @NonNull BooleanSupplier shownElsewhere) {
        sFailure = failure;
        Logger.logErrorExtended(LOG_TAG, "Bootstrap Error:\n" + failure.text);
        if (shownElsewhere.getAsBoolean()) return;
        sendBootstrapCrashReportNotification(activity, failure.text);
        try {
            explainFailure(activity, () -> {
                forgetFailure();
                setupBootstrapIfNeeded(activity, whenDone, whenSettled, shownElsewhere);
            });
        } catch (WindowManager.BadTokenException e) {
            // The activity is gone; the failure is explained when a terminal is next asked for.
        }
    }

    /** Tells the activities still here; with none left, the last one's {@code whenDone} still runs. */
    private static void onInstallEnded(@Nullable BootstrapRecovery.Failure failure) {
        List<Waiter> waited = sRun.finish();
        List<Waiter> told = new ArrayList<>();
        for (Waiter waiter : waited) if (!waiter.isGone()) told.add(waiter);
        if (told.isEmpty()) told.add(waited.get(waited.size() - 1));
        if (failure == null) {
            cancelBootstrapErrorNotifications(told.get(0).activity);
            for (Waiter waiter : told) waiter.whenDone.run();
        } else {
            Waiter last = told.get(told.size() - 1);
            fail(last.activity, failure, last.whenDone, last.whenSettled, last.shownElsewhere);
        }
        for (Waiter waiter : waited) {
            try {
                if (waiter.progress != null) waiter.progress.dismiss();
            } catch (RuntimeException e) {
                // Activity already dismissed - ignore.
            }
        }
        for (Waiter waiter : told) if (waiter.whenSettled != null) waiter.whenSettled.run();
    }

    /** Downloads the bootstrap and puts it in place; null when it is installed. Off the main thread. */
    @Nullable
    private static BootstrapRecovery.Failure install(@NonNull Context context) {
        BootstrapRecovery.Step step = BootstrapRecovery.Step.PREPARE;
        final File downloaded = new File(context.getCacheDir(), "bootstrap.zip");
        try {
            Logger.logInfo(LOG_TAG, "Installing " + TermuxConstants.TERMUX_APP_NAME + " bootstrap packages.");
            Error error;
            // Delete prefix staging directory or any file at its destination
            error = FileUtils.deleteFile("termux prefix staging directory", TERMUX_STAGING_PREFIX_DIR_PATH, true);
            if (error != null) {
                return BootstrapRecovery.Failure.at(step, Error.getErrorMarkdownString(error));
            }
            // Delete prefix directory or any file at its destination
            error = FileUtils.deleteFile("termux prefix directory", TERMUX_PREFIX_DIR_PATH, true);
            if (error != null) {
                return BootstrapRecovery.Failure.at(step, Error.getErrorMarkdownString(error));
            }
            // Create prefix staging directory if it does not already exist and set required permissions
            error = TermuxFileUtils.isTermuxPrefixStagingDirectoryAccessible(true, true);
            if (error != null) {
                return BootstrapRecovery.Failure.at(step, Error.getErrorMarkdownString(error));
            }
            // Create prefix directory if it does not already exist and set required permissions
            error = TermuxFileUtils.isTermuxPrefixDirectoryAccessible(true, true);
            if (error != null) {
                return BootstrapRecovery.Failure.at(step, Error.getErrorMarkdownString(error));
            }
            final byte[] buffer = new byte[8096];
            final List<Pair<String, String>> symlinks = new ArrayList<>(50);
            final List<String> executables = new ArrayList<>(128);
            step = BootstrapRecovery.Step.DOWNLOAD;
            Logger.logInfo(LOG_TAG, "Downloading " + BootstrapPackage.RELEASE + ".");
            BootstrapPackage.forArch(determineTermuxArchName()).download(downloaded, DOWNLOAD_TIMEOUT_MS);
            step = BootstrapRecovery.Step.INSTALL;
            Logger.logInfo(LOG_TAG, "Extracting bootstrap zip to prefix staging directory \"" + TERMUX_STAGING_PREFIX_DIR_PATH + "\".");
            try (ZipInputStream zipInput = new ZipInputStream(new BufferedInputStream(new FileInputStream(downloaded)))) {
                ZipEntry zipEntry;
                while ((zipEntry = zipInput.getNextEntry()) != null) {
                    if (zipEntry.getName().equals("SYMLINKS.txt")) {
                        BufferedReader symlinksReader = new BufferedReader(new InputStreamReader(zipInput));
                        String line;
                        while ((line = symlinksReader.readLine()) != null) {
                            String[] parts = line.split("←");
                            if (parts.length != 2)
                                throw new RuntimeException("Malformed symlink line: " + line);
                            String oldPath = parts[0];
                            String newPath = TERMUX_STAGING_PREFIX_DIR_PATH + "/" + parts[1];
                            symlinks.add(Pair.create(oldPath, newPath));
                            error = ensureDirectoryExists(new File(newPath).getParentFile());
                            if (error != null) {
                                return BootstrapRecovery.Failure.at(step, Error.getErrorMarkdownString(error));
                            }
                        }
                    } else if (zipEntry.getName().equals("EXECUTABLES.txt")) {
                        BufferedReader executablesReader = new BufferedReader(new InputStreamReader(zipInput));
                        String line;
                        while ((line = executablesReader.readLine()) != null) {
                            executables.add(line);
                        }
                    } else {
                        String zipEntryName = zipEntry.getName();
                        File targetFile = new File(TERMUX_STAGING_PREFIX_DIR_PATH, zipEntryName);
                        boolean isDirectory = zipEntry.isDirectory();
                        error = ensureDirectoryExists(isDirectory ? targetFile : targetFile.getParentFile());
                        if (error != null) {
                            return BootstrapRecovery.Failure.at(step, Error.getErrorMarkdownString(error));
                        }
                        if (!isDirectory) {
                            try (FileOutputStream outStream = new FileOutputStream(targetFile)) {
                                int readBytes;
                                while ((readBytes = zipInput.read(buffer)) != -1) outStream.write(buffer, 0, readBytes);
                            }
                            if (zipEntryName.startsWith("bin/") || zipEntryName.startsWith("libexec") ||
                                zipEntryName.startsWith("lib/apt/apt-helper") || zipEntryName.startsWith("lib/apt/methods") ||
                                zipEntryName.equals(BOOTSTRAP_SECOND_STAGE_OLD_PATH) ||
                                zipEntryName.equals(BOOTSTRAP_SECOND_STAGE_NEW_PATH)) {
                                //noinspection OctalInteger
                                Os.chmod(targetFile.getAbsolutePath(), 0700);
                            }
                        }
                    }
                }
            }
            for (String executable : executables) {
                try {
                    //noinspection OctalInteger
                    Os.chmod(TERMUX_STAGING_PREFIX_DIR + "/" + executable, 0700);
                } catch (Throwable t) {
                    Logger.logError(LOG_TAG, "EXECUTABLES error: " + TERMUX_STAGING_PREFIX_DIR + "/" + executable + t);
                }
            }
            if (symlinks.isEmpty())
                throw new RuntimeException("No SYMLINKS.txt encountered");
            for (Pair<String, String> symlink : symlinks) {
                Os.symlink(symlink.first, symlink.second);
            }
            Logger.logInfo(LOG_TAG, "Moving termux prefix staging to prefix directory.");
            error = BootstrapRun.moveIntoPlace(TERMUX_STAGING_PREFIX_DIR, TERMUX_PREFIX_DIR);
            if (error != null) return BootstrapRecovery.Failure.at(step, Error.getErrorMarkdownString(error));

            // Run Termux bootstrap second stage
            step = BootstrapRecovery.Step.CONFIGURE;
            Logger.logInfo(LOG_TAG, "Running Termux bootstrap second stage.");
            String termuxBootstrapSecondStageFile = TERMUX_PREFIX_DIR_PATH + "/" + BOOTSTRAP_SECOND_STAGE_NEW_PATH;
            if (!FileUtils.fileExists(termuxBootstrapSecondStageFile, false)) {
                termuxBootstrapSecondStageFile = TERMUX_PREFIX_DIR_PATH + "/" + BOOTSTRAP_SECOND_STAGE_OLD_PATH;
            }
            if (FileUtils.fileExists(termuxBootstrapSecondStageFile, false)) {
                String termuxBashFile = TERMUX_PREFIX_DIR_PATH + "/bin/bash";
                ExecutionCommand executionCommand = new ExecutionCommand(-1,
                        termuxBashFile, new String[]{termuxBootstrapSecondStageFile}, null,
                        null, ExecutionCommand.Runner.APP_SHELL.getName(), false);
                executionCommand.commandLabel = "Termux Bootstrap Second Stage Command";
                executionCommand.backgroundCustomLogLevel = Logger.LOG_LEVEL_NORMAL;
                AppShell appShell = AppShell.execute(context, executionCommand, null, new TermuxShellEnvironment(), null, true);
                if (appShell == null || !executionCommand.isSuccessful() || executionCommand.resultData.exitCode != 0) {
                    // If the domain flipped while the bootstrap was being installed, the prefix is
                    // intact and only unexecutable. Keep it: deleting it destroys the evidence and
                    // makes every retry download the bootstrap again to fail the same way.
                    String domain = getRestrictedSELinuxDomain();
                    if (domain != null) {
                        Logger.logError(LOG_TAG, "Keeping the termux prefix directory, the second stage could not be executed in the restricted SELinux domain \"" + domain + "\".");
                        return execRestricted(context, domain);
                    }
                    // Delete prefix directory as otherwise when app is restarted, the broken prefix directory would be used and logged into
                    error = FileUtils.deleteFile("termux prefix directory", TERMUX_PREFIX_DIR_PATH, true);
                    if (error != null)
                        Logger.logErrorExtended(LOG_TAG, error.toString());

                    return BootstrapRecovery.Failure.at(step, MarkdownUtils.getMarkdownCodeForString(executionCommand.toString(), true));
                }
            }

            Logger.logInfo(LOG_TAG, "Bootstrap packages installed successfully.");
            // Recreate env file since termux prefix was wiped earlier
            TermuxShellEnvironment.writeEnvironmentToFile(context);
            // The mirror waits for the bootstrap; a fresh install gets its file at once.
            try {
                com.termux.app.network.AndroidDnsMirror.get(context).syncNow();
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "DNS file after bootstrap", e);
            }
            return null;
        } catch (Exception e) {
            return BootstrapRecovery.Failure.at(step, Logger.getStackTracesMarkdownString(null, Logger.getStackTracesStringArray(e)));
        } finally {
            downloaded.delete();
        }
    }

    /** SELinux forbids running anything the app installs; nothing the app can do changes that. */
    @NonNull
    private static BootstrapRecovery.Failure execRestricted(@NonNull Context context, @NonNull String domain) {
        return BootstrapRecovery.Failure.unsupported(context.getString(
            R.string.bootstrap_error_exec_restricted_message,
            MarkdownUtils.getMarkdownCodeForString(domain, false),
            getSharedUidPackagesBlockingExecution(context)));
    }

    /**
     * Get the SELinux domain the app is running in if that domain forbids executing files under the
     * app data directory, which makes every binary under {@code $PREFIX} unrunnable.
     *
     * @return Returns the domain, or {@code null} if execution is not restricted.
     */
    @Nullable
    private static String getRestrictedSELinuxDomain() {
        String seContext = SELinuxUtils.getContext();
        if (!SELinuxUtils.isAppDataFileExecutionRestricted(Build.VERSION.SDK_INT, seContext))
            return null;
        return SELinuxUtils.getDomain(seContext);
    }

    /**
     * Get a markdown list of the installed packages that share the app's user id and target a sdk
     * version that puts the whole shared user in a restricted SELinux domain, which is what causes
     * {@link #getRestrictedSELinuxDomain()} to be non-null in the first place.
     *
     * @return Returns the list, or an empty {@link String} if there is nothing to name.
     */
    @NonNull
    private static String getSharedUidPackagesBlockingExecution(@NonNull Context context) {
        String[] packageNames;
        try {
            packageNames = context.getPackageManager().getPackagesForUid(Process.myUid());
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to get the packages sharing the app user id", e);
            return "";
        }
        if (packageNames == null || packageNames.length < 2)
            return "";
        List<String> culprits = new ArrayList<>();
        for (String packageName : packageNames) {
            if (context.getPackageName().equals(packageName))
                continue;
            ApplicationInfo applicationInfo = PackageUtils.getApplicationInfoForPackage(context, packageName);
            if (applicationInfo == null)
                continue;
            int targetSdk = PackageUtils.getTargetSDKForPackage(applicationInfo);
            if (targetSdk >= Build.VERSION_CODES.Q)
                culprits.add("- " + MarkdownUtils.getMarkdownCodeForString(packageName, false) + " (target sdk " + targetSdk + ")");
        }
        if (culprits.isEmpty())
            return "";
        return "\n\n" + context.getString(R.string.bootstrap_error_exec_restricted_shared_uid_packages) + "\n" + TextUtils.join("\n", culprits);
    }

    /** The installer's progress: a modal Material dialog with an indeterminate linear indicator. */
    private static AlertDialog showInstallProgress(final Activity activity) {
        int pad = Math.round(24 * activity.getResources().getDisplayMetrics().density);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(pad, pad, pad, pad);
        TextView message = new TextView(activity);
        message.setText(activity.getString(R.string.bootstrap_installer_body));
        M3.textAppearance(message, com.google.android.material.R.attr.textAppearanceBodyMedium);
        body.addView(message, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearProgressIndicator bar = new LinearProgressIndicator(activity);
        bar.setIndeterminate(true);
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        barParams.topMargin = pad;
        body.addView(bar, barParams);
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
            .setView(body)
            .setCancelable(false)
            .create();
        dialog.show();
        return dialog;
    }

    private static final String BOOTSTRAP_ERROR_TITLE = TermuxConstants.TERMUX_APP_NAME + " Bootstrap Error";

    /** The terminal is set up: the reports of the tries before it are old news. */
    private static void cancelBootstrapErrorNotifications(@NonNull Context context) {
        android.app.NotificationManager manager = context.getSystemService(android.app.NotificationManager.class);
        if (manager == null) return;
        try {
            for (android.service.notification.StatusBarNotification shown : manager.getActiveNotifications()) {
                CharSequence title = shown.getNotification().extras.getCharSequence(android.app.Notification.EXTRA_TITLE);
                if (title != null && BOOTSTRAP_ERROR_TITLE.contentEquals(title)) manager.cancel(shown.getId());
            }
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Could not clear the setup's error notification", e);
        }
    }

    private static void sendBootstrapCrashReportNotification(Activity activity, String message) {
        final String title = BOOTSTRAP_ERROR_TITLE;
        // Add info of all install Termux plugin apps as well since their target sdk or installation
        // on external/portable sd card can affect Termux app files directory access or exec.
        TermuxCrashUtils.sendCrashReportNotification(activity, LOG_TAG, title, null, "## " + title + "\n\n" + message + "\n\n" + TermuxUtils.getTermuxDebugMarkdownString(activity), true, false, TermuxUtils.AppInfoMode.TERMUX_AND_PLUGIN_PACKAGES, true);
    }

    /** Links the phone's shared folders under {@code ~/storage}, unless something is there: linking anew empties it. */
    public static void linkStorageIfMissing(@NonNull Context context) {
        if (holdsNothing(TermuxConstants.TERMUX_STORAGE_HOME_DIR)) setupStorageSymlinks(context);
    }

    @VisibleForTesting
    static boolean holdsNothing(@NonNull File dir) {
        if (Files.notExists(dir.toPath(), LinkOption.NOFOLLOW_LINKS)) return true;
        String[] held = Files.isSymbolicLink(dir.toPath()) ? null : dir.list();
        return held != null && held.length == 0;
    }

    static void setupStorageSymlinks(final Context context) {
        final String LOG_TAG = "termux-storage";
        final String title = TermuxConstants.TERMUX_APP_NAME + " Setup Storage Error";
        Logger.logInfo(LOG_TAG, "Setting up storage symlinks.");
        new Thread() {

            public void run() {
                try {
                    Error error;
                    File storageDir = TermuxConstants.TERMUX_STORAGE_HOME_DIR;
                    error = FileUtils.clearDirectory("~/storage", storageDir.getAbsolutePath());
                    if (error != null) {
                        Logger.logErrorAndShowToast(context, LOG_TAG, error.getMessage());
                        Logger.logErrorExtended(LOG_TAG, "Setup Storage Error\n" + error.toString());
                        TermuxCrashUtils.sendCrashReportNotification(context, LOG_TAG, title, null, "## " + title + "\n\n" + Error.getErrorMarkdownString(error), true, false, TermuxUtils.AppInfoMode.TERMUX_PACKAGE, true);
                        return;
                    }
                    Logger.logInfo(LOG_TAG, "Setting up storage symlinks at ~/storage/shared, ~/storage/downloads, ~/storage/dcim, ~/storage/pictures, ~/storage/music and ~/storage/movies for directories in \"" + Environment.getExternalStorageDirectory().getAbsolutePath() + "\".");
                    // Get primary storage root "/storage/emulated/0" symlink
                    File sharedDir = Environment.getExternalStorageDirectory();
                    Os.symlink(sharedDir.getAbsolutePath(), new File(storageDir, "shared").getAbsolutePath());
                    File documentsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS);
                    Os.symlink(documentsDir.getAbsolutePath(), new File(storageDir, "documents").getAbsolutePath());
                    File downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                    Os.symlink(downloadsDir.getAbsolutePath(), new File(storageDir, "downloads").getAbsolutePath());
                    File dcimDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM);
                    Os.symlink(dcimDir.getAbsolutePath(), new File(storageDir, "dcim").getAbsolutePath());
                    File picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES);
                    Os.symlink(picturesDir.getAbsolutePath(), new File(storageDir, "pictures").getAbsolutePath());
                    File musicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC);
                    Os.symlink(musicDir.getAbsolutePath(), new File(storageDir, "music").getAbsolutePath());
                    File moviesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES);
                    Os.symlink(moviesDir.getAbsolutePath(), new File(storageDir, "movies").getAbsolutePath());
                    File podcastsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PODCASTS);
                    Os.symlink(podcastsDir.getAbsolutePath(), new File(storageDir, "podcasts").getAbsolutePath());
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                        File audiobooksDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_AUDIOBOOKS);
                        Os.symlink(audiobooksDir.getAbsolutePath(), new File(storageDir, "audiobooks").getAbsolutePath());
                    }
                    // Dir 0 should ideally be for primary storage
                    // https://cs.android.com/android/platform/superproject/+/android-12.0.0_r32:frameworks/base/core/java/android/app/ContextImpl.java;l=818
                    // https://cs.android.com/android/platform/superproject/+/android-12.0.0_r32:frameworks/base/core/java/android/os/Environment.java;l=219
                    // https://cs.android.com/android/platform/superproject/+/android-12.0.0_r32:frameworks/base/core/java/android/os/Environment.java;l=181
                    // https://cs.android.com/android/platform/superproject/+/android-12.0.0_r32:frameworks/base/services/core/java/com/android/server/StorageManagerService.java;l=3796
                    // https://cs.android.com/android/platform/superproject/+/android-7.0.0_r36:frameworks/base/services/core/java/com/android/server/MountService.java;l=3053
                    // Create "Android/data/com.termux" symlinks
                    File[] dirs = context.getExternalFilesDirs(null);
                    if (dirs != null && dirs.length > 0) {
                        for (int i = 0; i < dirs.length; i++) {
                            File dir = dirs[i];
                            if (dir == null)
                                continue;
                            String symlinkName = "external-" + i;
                            Logger.logInfo(LOG_TAG, "Setting up storage symlinks at ~/storage/" + symlinkName + " for \"" + dir.getAbsolutePath() + "\".");
                            Os.symlink(dir.getAbsolutePath(), new File(storageDir, symlinkName).getAbsolutePath());
                        }
                    }
                    // Create "Android/media/com.termux" symlinks
                    dirs = context.getExternalMediaDirs();
                    if (dirs != null && dirs.length > 0) {
                        for (int i = 0; i < dirs.length; i++) {
                            File dir = dirs[i];
                            if (dir == null)
                                continue;
                            String symlinkName = "media-" + i;
                            Logger.logInfo(LOG_TAG, "Setting up storage symlinks at ~/storage/" + symlinkName + " for \"" + dir.getAbsolutePath() + "\".");
                            Os.symlink(dir.getAbsolutePath(), new File(storageDir, symlinkName).getAbsolutePath());
                        }
                    }
                    Logger.logInfo(LOG_TAG, "Storage symlinks created successfully.");
                } catch (Exception e) {
                    Logger.logErrorAndShowToast(context, LOG_TAG, e.getMessage());
                    Logger.logStackTraceWithMessage(LOG_TAG, "Setup Storage Error: Error setting up link", e);
                    TermuxCrashUtils.sendCrashReportNotification(context, LOG_TAG, title, null, "## " + title + "\n\n" + Logger.getStackTracesMarkdownString(null, Logger.getStackTracesStringArray(e)), true, false, TermuxUtils.AppInfoMode.TERMUX_PACKAGE, true);
                }
            }
        }.start();
    }

    private static Error ensureDirectoryExists(File directory) {
        return FileUtils.createDirectoryFile(directory.getAbsolutePath());
    }

    private static String determineTermuxArchName() {
        // Note that we cannot use System.getProperty("os.arch") since that may give e.g. "aarch64"
        // while a 64-bit runtime may not be installed (like on the Samsung Galaxy S5 Neo).
        // Instead we search through the supported abi:s on the device, see:
        // http://developer.android.com/ndk/guides/abis.html
        // Note that we search for abi:s in preferred order (the ordering of the
        // Build.SUPPORTED_ABIS list) to avoid e.g. installing arm on an x86 system where arm
        // emulation is available.
        for (String androidArch : Build.SUPPORTED_ABIS) {
            switch(androidArch) {
                case "arm64-v8a":
                    return "aarch64";
                case "armeabi-v7a":
                    return "arm";
                case "x86_64":
                    return "x86_64";
                case "x86":
                    return "i686";
            }
        }
        throw new RuntimeException("Unable to determine arch from Build.SUPPORTED_ABIS =  " + Arrays.toString(Build.SUPPORTED_ABIS));
    }
}
