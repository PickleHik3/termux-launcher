package com.termux.shared.termux.shell.command.environment;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.termux.shared.errors.Error;
import com.termux.shared.file.FileUtils;
import com.termux.shared.logger.Logger;
import com.termux.shared.shell.command.ExecutionCommand;
import com.termux.shared.shell.command.environment.AndroidShellEnvironment;
import com.termux.shared.shell.command.environment.ShellEnvironmentUtils;
import com.termux.shared.shell.command.environment.TerminalTerm;
import com.termux.shared.termux.TermuxBootstrap;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties;
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants;
import com.termux.shared.termux.shell.TermuxShellUtils;
import java.nio.charset.Charset;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Environment for Termux.
 */
public class TermuxShellEnvironment extends AndroidShellEnvironment {

    private static final String LOG_TAG = "TermuxShellEnvironment";

    /**
     * Environment variable for the termux {@link TermuxConstants#TERMUX_PREFIX_DIR_PATH}.
     */
    public static final String ENV_PREFIX = "PREFIX";

    /** Value exported as {@link #ENV_TERM_PROGRAM}, identifying this terminal to capability detectors. */
    public static final String TERM_PROGRAM_NAME = "termux-launcher";

    /**
     * Environment variable naming the pane a shell is running in, i.e. its
     * {@code TerminalSession.mHandle} — the same id the {@code /v1/panes} routes address. It is what
     * lets a process in a shell talk about its own pane without being told which one it is.
     */
    public static final String ENV_LAUNCHER_PANE = "TERMUX_LAUNCHER_PANE";

    /** Set for a shell whose welcome ({@code motd.sh}) shows its logo arriving; elsewhere it stands still. */
    public static final String ENV_LAUNCHER_WELCOME = "TERMUX_LAUNCHER_WELCOME";

    /** Where {@code tlstore} and other tools put the programs the user adds in their home folder. */
    private static final String USER_BIN_DIR_PATH = TermuxConstants.TERMUX_HOME_DIR_PATH + "/.local/bin";

    public TermuxShellEnvironment() {
        super();
        shellCommandShellEnvironment = new TermuxShellCommandShellEnvironment();
    }

    /**
     * Init {@link TermuxShellEnvironment} constants and caches.
     */
    public synchronized static void init(@NonNull Context currentPackageContext) {
        TermuxAppShellEnvironment.setTermuxAppEnvironment(currentPackageContext);
    }

    /**
     * Init {@link TermuxShellEnvironment} constants and caches.
     */
    public synchronized static void writeEnvironmentToFile(@NonNull Context currentPackageContext) {
        HashMap<String, String> environmentMap = new TermuxShellEnvironment().getEnvironment(currentPackageContext, false);
        String environmentString = ShellEnvironmentUtils.convertEnvironmentToDotEnvFile(environmentMap);
        // Write environment string to temp file and then move to final location since otherwise
        // writing may happen while file is being sourced/read
        Error error = FileUtils.writeTextToFile("termux.env.tmp", TermuxConstants.TERMUX_ENV_TEMP_FILE_PATH, Charset.defaultCharset(), environmentString, false);
        if (error != null) {
            Logger.logErrorExtended(LOG_TAG, error.toString());
            return;
        }
        error = FileUtils.moveRegularFile("termux.env.tmp", TermuxConstants.TERMUX_ENV_TEMP_FILE_PATH, TermuxConstants.TERMUX_ENV_FILE_PATH, true);
        if (error != null) {
            Logger.logErrorExtended(LOG_TAG, error.toString());
        }
    }

    /** {@code DISPLAY} for new shells while an embedded display runs and the user asked for it. */
    private static volatile String sDisplayForNewSessions;

    /**
     * Put {@code DISPLAY=<display>} into every shell started from now on, or stop doing so with
     * null. The launcher sets this while its embedded X display is running and the opt-in is on;
     * nothing is written into rc files, and shells already running are not touched.
     */
    public static void setDisplayForNewSessions(@Nullable String display) {
        sDisplayForNewSessions = display == null || display.trim().isEmpty() ? null : display.trim();
    }

    @Nullable
    public static String getDisplayForNewSessions() {
        return sDisplayForNewSessions;
    }

    /** {@code WAYLAND_DISPLAY} for new shells while the launcher's Wayland display runs. */
    private static volatile String sWaylandDisplayForNewSessions;

    /**
     * Put {@code WAYLAND_DISPLAY=<display>} into every shell started from now on, or stop doing so
     * with null; as {@link #setDisplayForNewSessions}, nothing already running is touched.
     */
    public static void setWaylandDisplayForNewSessions(@Nullable String display) {
        sWaylandDisplayForNewSessions = display == null || display.trim().isEmpty() ? null : display.trim();
    }

    @Nullable
    public static String getWaylandDisplayForNewSessions() {
        return sWaylandDisplayForNewSessions;
    }

    /** Further {@code NAME -> value} lines for new shells while an embedded display runs. */
    private static volatile Map<String, String> sDisplayExtrasForNewSessions = Collections.emptyMap();

    /**
     * Put {@code extras} into every shell started from now on (empty to stop); as
     * {@link #setDisplayForNewSessions}, nothing already running is touched. The launcher sets the
     * lines its display wants beside {@code DISPLAY} and {@code WAYLAND_DISPLAY}.
     */
    public static void setDisplayExtrasForNewSessions(@NonNull Map<String, String> extras) {
        sDisplayExtrasForNewSessions = Collections.unmodifiableMap(new HashMap<>(extras));
    }

    @NonNull
    public static Map<String, String> getDisplayExtrasForNewSessions() {
        return sDisplayExtrasForNewSessions;
    }

    /**
     * Get shell environment for Termux.
     */
    @NonNull
    @Override
    public HashMap<String, String> getEnvironment(@NonNull Context currentPackageContext, boolean isFailSafe) {
        // Termux environment builds upon the Android environment
        HashMap<String, String> environment = super.getEnvironment(currentPackageContext, isFailSafe);
        String display = sDisplayForNewSessions;
        if (display != null) environment.put("DISPLAY", display);
        String waylandDisplay = sWaylandDisplayForNewSessions;
        if (waylandDisplay != null) environment.put("WAYLAND_DISPLAY", waylandDisplay);
        environment.putAll(sDisplayExtrasForNewSessions);
        HashMap<String, String> termuxAppEnvironment = TermuxAppShellEnvironment.getEnvironment(currentPackageContext);
        if (termuxAppEnvironment != null)
            environment.putAll(termuxAppEnvironment);
        TermuxAppSharedProperties properties = TermuxAppSharedProperties.getProperties();
        String configuredTerm = properties == null ? null : properties.getPropertyValue(
            TermuxPropertyConstants.KEY_TERMINAL_TERM, TerminalTerm.DEFAULT_VALUE, true);
        environment.put(ENV_TERM, TerminalTerm.resolve(configuredTerm));

        /*
        HashMap<String, String> termuxApiAppEnvironment = TermuxAPIShellEnvironment.getEnvironment(currentPackageContext);
        if (termuxApiAppEnvironment != null)
            environment.putAll(termuxApiAppEnvironment);
         */

        environment.put(ENV_HOME, TermuxConstants.TERMUX_HOME_DIR_PATH);
        environment.put(ENV_PREFIX, TermuxConstants.TERMUX_PREFIX_DIR_PATH);
        // Identify the hosting terminal so capability detectors that never query the tty
        // (chafa's terminal db and everything built on it) can recognize this terminal.
        environment.put(ENV_TERM_PROGRAM, TERM_PROGRAM_NAME);
        if (termuxAppEnvironment != null && termuxAppEnvironment.containsKey(TermuxAppShellEnvironment.ENV_TERMUX_VERSION))
            environment.put(ENV_TERM_PROGRAM_VERSION, termuxAppEnvironment.get(TermuxAppShellEnvironment.ENV_TERMUX_VERSION));
        // If failsafe is not enabled, then we keep default PATH and TMPDIR so that system binaries can be used
        if (!isFailSafe) {
            environment.put(ENV_TMPDIR, TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH);
            if (TermuxBootstrap.isAppPackageVariantAPTAndroid5()) {
                // Termux in android 5/6 era shipped busybox binaries in applets directory
                environment.put(ENV_PATH, TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + ":" + TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/applets");
                environment.put(ENV_LD_LIBRARY_PATH, TermuxConstants.TERMUX_LIB_PREFIX_DIR_PATH);
            } else {
                // Termux binaries on Android 7+ rely on DT_RUNPATH, so LD_LIBRARY_PATH should be unset by default
                environment.put(ENV_PATH, TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH);
                environment.remove(ENV_LD_LIBRARY_PATH);
            }
        }
        return environment;
    }

    /** The {@code PATH} that finds the user's own programs before Termux's of the same name. */
    @NonNull
    public static String withUserPrograms(@Nullable String path) {
        return path == null || path.isEmpty() ? USER_BIN_DIR_PATH : USER_BIN_DIR_PATH + ":" + path;
    }

    /**
     * The library Termux's {@code login} loads into a shell, so that a script which starts with
     * "#!/usr/bin/env" finds Termux's programs; null where it is not installed.
     */
    @Nullable
    public static String execPreload() {
        // Newest first, as login picks them.
        for (String name : new String[] {"libtermux-exec-ld-preload.so", "libtermux-exec.so"}) {
            java.io.File library = new java.io.File(TermuxConstants.TERMUX_LIB_PREFIX_DIR_PATH, name);
            if (library.isFile()) return library.getPath();
        }
        return null;
    }

    /**
     * As {@link #getEnvironment}, and terminals, tasks and Linux apps
     * ({@link ExecutionCommand#setShellCommandShellEnvironment}) find {@link #withUserPrograms the
     * user's programs}. Installs and the sound server, which are not run as tasks, keep to Termux's,
     * and so does failsafe, which has to start when something in the home folder is broken.
     */
    @NonNull
    @Override
    public HashMap<String, String> setupShellCommandEnvironment(@NonNull Context currentPackageContext, @NonNull ExecutionCommand executionCommand) {
        HashMap<String, String> environment = super.setupShellCommandEnvironment(currentPackageContext, executionCommand);
        if (executionCommand.setShellCommandShellEnvironment && !executionCommand.isFailsafe)
            environment.put(ENV_PATH, withUserPrograms(environment.get(ENV_PATH)));
        return environment;
    }

    @NonNull
    @Override
    public String getDefaultWorkingDirectoryPath() {
        return TermuxConstants.TERMUX_HOME_DIR_PATH;
    }

    @NonNull
    @Override
    public String getDefaultBinPath() {
        return TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH;
    }

    @NonNull
    @Override
    public String[] setupShellCommandArguments(@NonNull String executable, String[] arguments) {
        return TermuxShellUtils.setupShellCommandArguments(executable, arguments);
    }
}
