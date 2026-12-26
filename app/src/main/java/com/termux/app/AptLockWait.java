package com.termux.app;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import com.termux.app.install.InstallScript;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Lets a package command typed in the terminal wait for the launcher's own install instead of
 * failing on apt's lock: one apt setting in the prefix, the same wait the launcher's jobs use
 * ({@link InstallScript#LOCK_WAIT_SECONDS}). apt says what it waits for, and Ctrl-C ends it. It
 * covers installing and removing; apt has no such wait for refreshing the package lists.
 *
 * <p>Written where it is missing and never changed after, so an edited one stays. The name sorts
 * first, so any other file there wins. A prefix without apt has no such folder and gets nothing.
 */
final class AptLockWait {

    private static final String LOG_TAG = "AptLockWait";
    @VisibleForTesting static final String FILE = "etc/apt/apt.conf.d/00trmx-lock-wait";

    private AptLockWait() {}

    /** Off the main thread, once the prefix is in place. */
    static void ensure() {
        TermuxApplication.installerExecutor().execute(() -> {
            try {
                write(TermuxConstants.TERMUX_PREFIX_DIR);
            } catch (IOException | RuntimeException e) {
                Logger.logWarn(LOG_TAG, "Could not write apt's lock wait: " + e.getMessage());
            }
        });
    }

    @VisibleForTesting
    static void write(@NonNull File prefix) throws IOException {
        File file = new File(prefix, FILE);
        File folder = file.getParentFile();
        if (folder == null || !folder.isDirectory() || file.exists()) return;
        Files.write(file.toPath(), ("// Wait for another install to finish instead of failing at once (seconds).\n"
            + "DPkg::Lock::Timeout \"" + InstallScript.LOCK_WAIT_SECONDS + "\";\n").getBytes(StandardCharsets.UTF_8));
    }
}
