package com.termux.app;

import android.os.FileObserver;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_SERVICE;

import java.io.File;

/**
 * Which pane ran {@code termux-wake-lock}. The start it sends does not say, and what sent it has
 * often ended by the time the start arrives; but the script is opened about a second before, and is
 * sure to be running then. So its file is watched, one inotify watch with no polling, and its pane read as it
 * opens. Something else that sends the action (a script's own {@code am}) is looked for on arrival.
 */
final class WakeLockAsker {

    private static final String SCRIPT = "termux-wake-lock";
    /** A start later than this after its script opened is another one's. */
    private static final long BELONGS_MS = 15_000;

    @NonNull private final File mFile = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, SCRIPT);
    @Nullable private FileObserver mWatch;
    /** Waits in the script's folder for it to come back; only while it is gone. */
    @Nullable private FileObserver mWait;
    @Nullable private String mPane;
    private long mSeenAt;

    /** Watches the script once it is there: a first start comes before the terminal is installed. */
    synchronized void watch() {
        if (mWatch != null) return;
        if (!mFile.exists()) {
            awaitScript();
            if (!mFile.exists()) return;
        }
        stopWaiting();
        mWatch = new FileObserver(mFile.getPath(),
                FileObserver.OPEN | FileObserver.DELETE_SELF | FileObserver.MOVE_SELF) {
            @Override public void onEvent(int event, @Nullable String path) {
                if ((event & FileObserver.OPEN) != 0) opened();
                else if ((event & (FileObserver.DELETE_SELF | FileObserver.MOVE_SELF)) != 0) replaced(this);
            }
        };
        mWatch.startWatching();
    }

    /** An update takes the old file away some time before it puts the new one there. */
    private void awaitScript() {
        File folder = mFile.getParentFile();
        if (mWait != null || folder == null || !folder.isDirectory()) return;
        mWait = new FileObserver(folder.getPath(), FileObserver.CREATE | FileObserver.MOVED_TO) {
            @Override public void onEvent(int event, @Nullable String path) {
                if (SCRIPT.equals(path)) returned(this);
            }
        };
        mWait.startWatching();
    }

    private synchronized void returned(@NonNull FileObserver wait) {
        if (mWait == wait) watch();
    }

    private void stopWaiting() {
        if (mWait != null) mWait.stopWatching();
        mWait = null;
    }

    synchronized void stop() {
        stopWaiting();
        if (mWatch != null) mWatch.stopWatching();
        mWatch = null;
    }

    /** An update put another file in its place. */
    private synchronized void replaced(@NonNull FileObserver watch) {
        if (mWatch != watch) return;
        stop();
        watch();
    }

    private void opened() {
        String pane = RunningPrograms.paneAsking(TERMUX_SERVICE.ACTION_WAKE_LOCK, SCRIPT);
        if (pane == null) return;
        synchronized (this) {
            mPane = pane;
            mSeenAt = SystemClock.elapsedRealtime();
        }
    }

    /** The handle of the pane the start that has just arrived came from; null for none (the notification's button). */
    @Nullable
    String take() {
        synchronized (this) {
            String pane = mPane;
            mPane = null;
            if (pane != null && SystemClock.elapsedRealtime() - mSeenAt < BELONGS_MS) return pane;
        }
        return RunningPrograms.paneAsking(TERMUX_SERVICE.ACTION_WAKE_LOCK, SCRIPT);
    }
}
