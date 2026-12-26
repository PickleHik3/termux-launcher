package com.termux.app;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.errors.Error;
import com.termux.shared.file.FileUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * The one bootstrap install a process may run, and who waits for it. The launcher's activity can
 * be made again while the bootstrap downloads (a dark theme switch, a font change); the new one
 * joins the running install, since a second would delete the staging directory under the first.
 * Main thread only, except {@link #moveIntoPlace}.
 *
 * @param <W> who waits for the install's end
 */
final class BootstrapRun<W> {

    /** How often the move is tried when something keeps writing into the prefix. */
    private static final int MOVE_ATTEMPTS = 5;

    private final List<W> mWaiting = new ArrayList<>();
    private boolean mRunning;

    boolean isRunning() {
        return mRunning;
    }

    /** Waits for the install; true when none is running and the caller is to start it. */
    boolean join(@NonNull W waiter) {
        mWaiting.add(waiter);
        if (mRunning) return false;
        mRunning = true;
        return true;
    }

    /** The install ended: everyone who waited, in the order they came. The next join starts anew. */
    @NonNull
    List<W> finish() {
        List<W> waited = new ArrayList<>(mWaiting);
        mWaiting.clear();
        mRunning = false;
        return waited;
    }

    /**
     * Moves the extracted bootstrap to {@code prefix}. A directory is only replaced while empty,
     * and the launcher's display puts its socket back in the prefix's tmp when the launcher comes
     * to the front, so whatever arrived there during the download is deleted first.
     *
     * @return why it did not move, or null once it has
     */
    @Nullable
    static Error moveIntoPlace(@NonNull File staging, @NonNull File prefix) {
        Error error = null;
        for (int i = 0; i < MOVE_ATTEMPTS; i++) {
            error = FileUtils.deleteFile("termux prefix directory", prefix.getAbsolutePath(), true);
            if (staging.renameTo(prefix)) return null;
        }
        return error != null ? error : new Error("Moving termux prefix staging to prefix directory failed");
    }
}
