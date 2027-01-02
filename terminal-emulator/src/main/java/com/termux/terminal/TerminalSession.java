package com.termux.terminal;

import android.annotation.SuppressLint;
import android.os.Build;
import android.os.Handler;
import android.os.Message;
import android.os.SystemClock;
import android.os.Trace;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;

/**
 * A terminal session, consisting of a process coupled to a terminal interface.
 * <p>
 * The subprocess will be executed by the constructor, and when the size is made known by a call to
 * {@link #updateSize(int, int, int, int)} terminal emulation will begin and threads will be spawned to handle the subprocess I/O.
 * All terminal emulation and callback methods will be performed on the main thread.
 * <p>
 * The child process may be exited forcefully by using the {@link #finishIfRunning()} method.
 * <p>
 * NOTE: The terminal session may outlive the EmulatorView, so be careful with callbacks!
 * <p>
 * Not final only so that tests can stand in for the shell side with a capturing subclass.
 */
public class TerminalSession extends TerminalOutput {

    /** Per-session instrumentation seam; returning true consumes native resizing in tests. */
    public interface SizeUpdateObserver {
        boolean onUpdateSize(int columns, int rows, int cellWidthPixels, int cellHeightPixels);
    }

    private SizeUpdateObserver mSizeUpdateObserver;

    private static final int MSG_NEW_INPUT = 1;

    private static final int MSG_PROCESS_EXITED = 4;

    /**
     * Stable id for this pane, used by everything outside the emulator that has to name one. It is
     * accepted from the caller so the same value can be exported into the shell's own environment,
     * which is created before this object is.
     */
    public final String mHandle;

    /**
     * The AI coding agent that last reported a conversation id for this pane, and that id (both
     * null when none did). Written by {@code launcherctl agent session} through the launcher and
     * read when the arrangement is saved, so a restored pane resumes its own conversation.
     */
    public volatile String mAgentName;
    public volatile String mAgentSessionId;

    TerminalEmulator mEmulator;

    private boolean mShellWaits;

    /** The rows, columns, cell width and cell height the shell is still to hear of, or null. */
    private int[] mSizeKept;

    static final int PROCESS_OUTPUT_QUEUE_BYTES = 64 * 1024;

    /**
     * A queue written to from a separate thread when the process outputs, and read by main thread to process by
     * terminal emulator.
     */
    final ByteQueue mProcessToTerminalIOQueue = new ByteQueue(PROCESS_OUTPUT_QUEUE_BYTES);
    /**
     * A queue written to from the main thread due to user interaction, and read by another thread which forwards by
     * writing to the {@link #mTerminalFileDescriptor}.
     */
    final ByteQueue mTerminalToProcessIOQueue = new ByteQueue(4096);

    /**
     * Buffer to write translate code points into utf8 before writing to mTerminalToProcessIOQueue
     */
    private final byte[] mUtf8InputBuffer = new byte[5];

    /**
     * Callback which gets notified when a session finishes or changes title.
     */
    TerminalSessionClient mClient;

    /**
     * The pid of the shell process. 0 if not started and -1 if finished running.
     */
    int mShellPid;

    /**
     * The exit status of the shell process. Only valid if ${@link #mShellPid} is -1.
     */
    int mShellExitStatus;

    /**
     * When anything was last written towards the process, on the {@link android.os.SystemClock#uptimeMillis()}
     * clock, or 0 while nothing has been. Everything reaching the pty from this side is input — a
     * keystroke, a paste, a bound sequence — so this is what lets a caller tell a shell echoing what
     * the user is typing apart from a command producing output on its own.
     */
    private volatile long mLastWriteUptimeMs;

    /** The same without the terminal's own answers to what its programs ask it, such as its size or colours. */
    private volatile long mLastTypedUptimeMs;

    /** When the process started and ended, {@link SystemClock#uptimeMillis}; 0 until then. */
    private volatile long mStartedUptimeMs, mEndedUptimeMs;

    /** The thread that is feeding output to the emulator now: what it writes meanwhile are answers. */
    private volatile Thread mAnswering;

    /**
     * Whether to show bold text with bright colors.
     */
    private boolean mBoldWithBright;

    /**
     * Whether the session writes "[Process completed … - press Enter]" when its process ends.
     * Off for a read-only session that says how it ended elsewhere and takes no Enter.
     */
    public boolean mShowsExitLine = true;

    /** Whether {@link #finishIfRunning()} ended the process, rather than a signal from elsewhere. */
    private boolean mFinishRequested;

    /** Whether the app has dropped this session ({@link #release}). */
    private boolean mReleased;

    /**
     * The file descriptor referencing the master half of a pseudo-terminal pair, resulting from calling
     * {@link JNI#createSubprocess(String, String, String[], String[], int[], int, int, int, int)}.
     */
    private int mTerminalFileDescriptor;

    /**
     * Set by the application for user identification of session, not by terminal.
     */
    public String mSessionName;

    final Handler mMainThreadHandler = new MainThreadHandler();

    private final String mShellPath;

    private final String mCwd;

    private final String[] mArgs;

    private final String[] mEnv;

    private final Integer mTranscriptRows;

    private static final String LOG_TAG = "TerminalSession";

    @Override
    public String getTerminfoName() {
        return termValue(mEnv);
    }

    /** The value of the {@code TERM=} entry of an environment array, or null when there is none. */
    static String termValue(String[] env) {
        if (env == null) return null;
        for (String entry : env) {
            if (entry != null && entry.startsWith("TERM=")) return entry.substring(5);
        }
        return null;
    }

    public TerminalSession(String shellPath, String cwd, String[] args, String[] env, Integer transcriptRows, TerminalSessionClient client) {
        this(shellPath, cwd, args, env, transcriptRows, client, null);
    }

    public TerminalSession(String shellPath, String cwd, String[] args, String[] env, Integer transcriptRows, TerminalSessionClient client, String handle) {
        this.mHandle = handle == null || handle.isEmpty() ? UUID.randomUUID().toString() : handle;
        this.mShellPath = shellPath;
        this.mCwd = cwd;
        this.mArgs = args;
        this.mEnv = env;
        this.mTranscriptRows = transcriptRows;
        this.mClient = client;
    }

    /**
     * @param client The {@link TerminalSessionClient} interface implementation to allow
     *               for communication between {@link TerminalSession} and its client.
     */
    public void updateTerminalSessionClient(TerminalSessionClient client) {
        mClient = client;
        if (mEmulator != null)
            mEmulator.updateTerminalSessionClient(client);
    }

    /** Inform the attached pty of the new size and reflow or initialize the emulator. */
    public void updateSize(int columns, int rows, int cellWidthPixels, int cellHeightPixels) {
        if (mSizeUpdateObserver != null && mSizeUpdateObserver.onUpdateSize(columns, rows,
            cellWidthPixels, cellHeightPixels)) return;
        if (mEmulator == null) {
            initializeEmulator(columns, rows, cellWidthPixels, cellHeightPixels);
        } else {
            Trace.beginSection("Terminal.resize");
            try {
                if (mShellWaits) mSizeKept = new int[] {rows, columns, cellWidthPixels, cellHeightPixels};
                else JNI.setPtyWindowSize(mTerminalFileDescriptor, rows, columns, cellWidthPixels, cellHeightPixels);
                mEmulator.resize(columns, rows, cellWidthPixels, cellHeightPixels);
            } finally {
                Trace.endSection();
            }
        }
    }

    /**
     * While {@link #printToScreen} lays another program's words on the screen, the shell is not told a new
     * size: it stands at its prompt and would draw that again, in the middle of them. It hears the newest
     * once it no longer waits. Main thread.
     */
    public void setShellWaits(boolean waits) {
        mShellWaits = waits;
        int[] kept = mSizeKept;
        if (waits || kept == null) return;
        mSizeKept = null;
        JNI.setPtyWindowSize(mTerminalFileDescriptor, kept[0], kept[1], kept[2], kept[3]);
    }

    public void setSizeUpdateObserverForTests(SizeUpdateObserver observer) {
        mSizeUpdateObserver = observer;
    }

    /**
     * The terminal title as set through escape sequences or null if none set.
     */
    public String getTitle() {
        return (mEmulator == null) ? null : mEmulator.getTitle();
    }

    /**
     * Set the terminal emulator's window size and start terminal emulation.
     *
     * @param columns The number of columns in the terminal window.
     * @param rows    The number of rows in the terminal window.
     */
    public void initializeEmulator(int columns, int rows, int cellWidthPixels, int cellHeightPixels) {
        mEmulator = new TerminalEmulator(this, mBoldWithBright, columns, rows, cellWidthPixels, cellHeightPixels, mTranscriptRows, mClient);
        chooseEngine(GhosttyCore.isRequested(DebugSwitch.SYSTEM_PROPERTIES));

        int[] processId = new int[1];
        mTerminalFileDescriptor = JNI.createSubprocess(mShellPath, mCwd, mArgs, mEnv, processId, rows, columns, cellWidthPixels, cellHeightPixels);
        mShellPid = processId[0];
        mStartedUptimeMs = SystemClock.uptimeMillis();
        mClient.setTerminalShellPid(this, mShellPid);
        final FileDescriptor terminalFileDescriptorWrapped = wrapFileDescriptor(mTerminalFileDescriptor, mClient);
        new Thread("TermSessionInputReader[pid=" + mShellPid + "]") {

            @Override
            public void run() {
                try (InputStream termIn = new FileInputStream(terminalFileDescriptorWrapped)) {
                    final byte[] buffer = new byte[64 * 1024];
                    while (true) {
                        int read = termIn.read(buffer);
                        if (read == -1)
                            return;
                        if (!mProcessToTerminalIOQueue.write(buffer, 0, read))
                            return;
                        onProcessOutputQueued();
                    }
                } catch (Exception e) {
                    // Ignore, just shutting down.
                }
            }
        }.start();
        new Thread("TermSessionOutputWriter[pid=" + mShellPid + "]") {

            @Override
            public void run() {
                final byte[] buffer = new byte[4096];
                try (FileOutputStream termOut = new FileOutputStream(terminalFileDescriptorWrapped)) {
                    while (true) {
                        int bytesToWrite = mTerminalToProcessIOQueue.read(buffer, true);
                        if (bytesToWrite == -1)
                            return;
                        termOut.write(buffer, 0, bytesToWrite);
                    }
                } catch (IOException e) {
                    // Ignore.
                }
            }
        }.start();
        new Thread("TermSessionWaiter[pid=" + mShellPid + "]") {

            @Override
            public void run() {
                int processExitCode = JNI.waitFor(mShellPid);
                mMainThreadHandler.sendMessage(mMainThreadHandler.obtainMessage(MSG_PROCESS_EXITED, processExitCode));
            }
        }.start();
    }

    /**
     * Held for the whole of one {@link #write} call. The queue gives up its own lock while it waits
     * for room, so without this a keystroke written on the main thread could land inside a reply a
     * worker thread is writing (an {@code OSC 5522} picture packet is larger than the queue).
     */
    private final Object mWriteLock = new Object();

    /**
     * Write data to the shell process. One call reaches the process whole, never interleaved with
     * another call's bytes.
     */
    @Override
    public void write(byte[] data, int offset, int count) {
        if (mShellPid > 0) {
            Trace.beginSection("Terminal.write");
            try {
                synchronized (mWriteLock) {
                    mLastWriteUptimeMs = android.os.SystemClock.uptimeMillis();
                    if (mAnswering != Thread.currentThread()) mLastTypedUptimeMs = mLastWriteUptimeMs;
                    mTerminalToProcessIOQueue.write(data, offset, count);
                }
            } finally {
                Trace.endSection();
            }
        }
    }

    /**
     * When this session was last written to, on the {@code SystemClock.uptimeMillis()} clock, or 0
     * while it never has been.
     */
    public long getLastWriteUptimeMs() {
        return mLastWriteUptimeMs;
    }

    /** {@link #getLastWriteUptimeMs}, but for what the terminal answered its programs by itself. */
    public long getLastTypedUptimeMs() {
        return mLastTypedUptimeMs;
    }

    /**
     * Write the Unicode code point to the terminal encoded in UTF-8.
     */
    public void writeCodePoint(boolean prependEscape, int codePoint) {
        if (codePoint > 1114111 || (codePoint >= 0xD800 && codePoint <= 0xDFFF)) {
            // 1114111 (= 2**16 + 1024**2 - 1) is the highest code point, [0xD800,0xDFFF] is the surrogate range.
            throw new IllegalArgumentException("Invalid code point: " + codePoint);
        }
        int bufferPosition = 0;
        if (prependEscape)
            mUtf8InputBuffer[bufferPosition++] = 27;
        if (codePoint <= /* 7 bits */
        0b1111111) {
            mUtf8InputBuffer[bufferPosition++] = (byte) codePoint;
        } else if (codePoint <= /* 11 bits */
        0b11111111111) {
            /* 110xxxxx leading byte with leading 5 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b11000000 | (codePoint >> 6));
            /* 10xxxxxx continuation byte with following 6 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | (codePoint & 0b111111));
        } else if (codePoint <= /* 16 bits */
        0b1111111111111111) {
            /* 1110xxxx leading byte with leading 4 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b11100000 | (codePoint >> 12));
            /* 10xxxxxx continuation byte with following 6 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | ((codePoint >> 6) & 0b111111));
            /* 10xxxxxx continuation byte with following 6 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | (codePoint & 0b111111));
        } else {
            /* We have checked codePoint <= 1114111 above, so we have max 21 bits = 0b111111111111111111111 */
            /* 11110xxx leading byte with leading 3 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b11110000 | (codePoint >> 18));
            /* 10xxxxxx continuation byte with following 6 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | ((codePoint >> 12) & 0b111111));
            /* 10xxxxxx continuation byte with following 6 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | ((codePoint >> 6) & 0b111111));
            /* 10xxxxxx continuation byte with following 6 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | (codePoint & 0b111111));
        }
        write(mUtf8InputBuffer, 0, bufferPosition);
    }

    public TerminalEmulator getEmulator() {
        return mEmulator;
    }

    /**
     * Configure whether bold text should be rendered with bright colors.
     * This value is consumed when the emulator instance is initialized.
     */
    public void setBoldWithBright(boolean boldWithBright) {
        mBoldWithBright = boldWithBright;
    }

    /**
     * Notify the {@link #mClient} that the screen has changed.
     *
     * <p>A synchronized update (private mode 2026) holds the notification back: the emulator keeps
     * parsing, but the client goes on showing the frame from before the hold began, so a program
     * repainting in several writes never shows half a frame. The hold is bounded — see
     * {@link TerminalEmulator#SYNCHRONIZED_UPDATE_TIMEOUT_MILLIS} — and this is the only place that
     * arms the wake-up for it, so a program that dies between "begin" and "end" cannot leave the
     * pane frozen: the held frame is delivered when the deadline passes whether or not another byte
     * ever arrives. Everything else the client hears about — the bell, the title, colors,
     * notifications — goes its own way and is not held.
     */
    protected void notifyScreenUpdate() {
        if (mEmulator != null && mEmulator.isScreenUpdateHeld()) {
            // One wake-up per hold: re-posting on every write would push the deadline out forever.
            mMainThreadHandler.removeCallbacks(mSynchronizedUpdateRelease);
            mMainThreadHandler.postDelayed(mSynchronizedUpdateRelease,
                mEmulator.screenUpdateHoldRemainingMillis() + 1);
            return;
        }
        mMainThreadHandler.removeCallbacks(mSynchronizedUpdateRelease);
        mClient.onTextChanged(this);
    }

    /**
     * Deliver the frame a synchronized update has been holding, once its timeout has passed. Going
     * back through {@link #notifyScreenUpdate()} keeps one path to the client: if the hold somehow
     * still stands, this re-arms instead of painting.
     */
    private final Runnable mSynchronizedUpdateRelease = this::notifyScreenUpdate;

    /**
     * Reset state for terminal emulator state.
     */
    public void reset() {
        mEmulator.reset();
        notifyScreenUpdate();
    }

    private static final ShellTerminator.ProcessTable PROCESS_TABLE = new ProcSessionTable();

    /**
     * Finish this terminal session by hanging up every process group in the shell's session, then
     * killing whatever the session still holds.
     *
     * <p>The session, not the shell's process group, is what covers a pane's jobs: an interactive
     * shell with job control gives every foreground and background job a group of its own, so a
     * group signal reached none of them. The native child setsid()s before opening the slave pty,
     * so the session id is the shell's pid and every descendant keeps it. All six kill sites funnel
     * through here and every one of them wants these semantics — including
     * TermuxSession.killIfExecuting, whose background RunCommand shells are setsid'd the same way —
     * so no call site changes.
     *
     * <p>Safe from MSG_PROCESS_EXITED, the UI and TermuxService alike: the escalation is posted to
     * the main looper, and mShellPid is set to -1 by cleanupResources on that same thread.
     */
    public void finishIfRunning() {
        if (!isRunning()) return;
        mFinishRequested = true;
        ShellTerminator.terminate(mShellPid, OsConstants.SIGHUP, OsConstants.SIGKILL,
            this::sendSignal, mMainThreadHandler::postDelayed, PROCESS_TABLE, () -> mShellPid);
    }

    private boolean sendSignal(int pid, int signal) {
        try {
            // A negative pid is plain POSIX kill(2), which bionic passes straight through, so the
            // process-group form needs no JNI of its own.
            Os.kill(pid, signal);
            return true;
        } catch (ErrnoException e) {
            Logger.logWarn(mClient, LOG_TAG,
                "Failed sending signal " + signal + " to " + pid + ": " + e.getMessage());
            return false;
        }
    }

    /**
     * Cleanup resources when the process exits.
     */
    void cleanupResources(int exitStatus) {
        synchronized (this) {
            mShellPid = -1;
            mShellExitStatus = exitStatus;
            mEndedUptimeMs = SystemClock.uptimeMillis();
        }
        // Stop the reader and writer threads, and close the I/O streams
        mTerminalToProcessIOQueue.close();
        mProcessToTerminalIOQueue.close();
        JNI.close(mTerminalFileDescriptor);
    }

    /**
     * The process has ended: leave the line that says so. The terminal stays as it is until the app
     * drops the session ({@link #release}), so a pane that stays can still be scrolled and read; one
     * already dropped is freed here.
     */
    void endTerminal(int exitCode) {
        if (mEmulator == null) return;
        // A pending kitty animation tick sits on the main looper holding this session's emulator,
        // both its buffers and every stored frame, and re-arms itself each time it runs — so a
        // closed pane keeps its images alive, and keeps decoding them, for the life of the process.
        // The emulator is only safe to touch from the main thread, which is where this runs.
        mEmulator.shutdownKittyGraphics();
        // Working and blocked records end with the process (OSC 7501); done and error stay.
        mEmulator.onProgramStatusProcessExit();
        if (mReleased) closeTerminal();
        if (mShowsExitLine && mClient.showsExitLine(this)) {
            String exitDescription = "\r\n[Process completed";
            if (exitCode > 0) {
                // Non-zero process exit.
                exitDescription += " (code " + exitCode + ")";
            } else if (exitCode < 0) {
                // Negated signal.
                exitDescription += " (signal " + (-exitCode) + ")";
            }
            String own = mClient.exitLine(this);
            mEmulator.appendExitLine(own != null ? "\r\n[" + own + "]" : exitDescription + " - press Enter]");
        }
        // A finished pane that stays compresses its history like any quiet one.
        onGhosttyOutput();
    }

    /**
     * The app has dropped this session: no pane will show it and nothing will read its text again.
     * Frees the native terminal behind it, now or, while its process still runs, as soon as that has
     * ended. A finished session keeps its terminal until this is called, so its text can still be
     * read, searched and scrolled. Main thread only.
     */
    public void release() {
        mReleased = true;
        if (!isRunning()) closeTerminal();
    }

    private void closeTerminal() {
        mGhosttyIdleCompressor.cancel();
        if (mEmulator != null) mEmulator.closeGhosttyCore();
    }

    /**
     * The one place a new session's engine is decided: Ghostty when the Terminal engine setting or
     * the debug property {@code debug.tl.terminal_core=ghostty} asks for it (either is enough), the
     * library loads, and the crash guard has not turned it off ({@link TerminalEngine#useGhostty}).
     * Otherwise Standard, with one log line saying why when Ghostty was asked for. After a native
     * crash the stored choice is left as the user set it (GhosttyCrashGuard).
     */
    void chooseEngine(boolean propertyAsksGhostty) {
        boolean preferred = mClient != null && mClient.prefersGhosttyEngine();
        if (!preferred && !propertyAsksGhostty) return;
        boolean blocked = GhosttyCrashGuard.isDisabledAfterCrash();
        // Checked only when asked for: the first check loads the library.
        boolean available = !blocked && GhosttyNative.isAvailable();
        if (!TerminalEngine.useGhostty(preferred, propertyAsksGhostty, available, blocked)) {
            if (blocked) {
                Logger.logWarn(mClient, LOG_TAG, "Terminal core: ghostty off after a crash, using the Java core ("
                    + GhosttyCrashGuard.disabledReason() + ")");
            } else {
                Throwable why = GhosttyNative.loadError();
                Logger.logWarn(mClient, LOG_TAG, "Terminal core: ghostty unavailable, using the Java core"
                    + (why == null ? "" : " (" + why + ")"));
            }
            return;
        }
        try {
            if (mEmulator.useGhosttyCore()) {
                Logger.logInfo(mClient, LOG_TAG, "Terminal core: ghostty");
                return;
            }
            Logger.logWarn(mClient, LOG_TAG, "Terminal core: ghostty would not start, using the Java core");
        } catch (Throwable t) {
            mEmulator.releaseGhosttyCore();
            Logger.logWarn(mClient, LOG_TAG, "Terminal core: ghostty failed, using the Java core (" + t + ")");
        }
    }

    @Override
    public void titleChanged(String oldTitle, String newTitle) {
        mClient.onTitleChanged(this);
    }

    public synchronized boolean isRunning() {
        return mShellPid != -1;
    }

    /**
     * The process group in the foreground of this session's pty (tcgetpgrp, no file I/O), or -1
     * when the session is not running or it cannot be read. {@link #programNameOf} names it.
     */
    public int getForegroundProcessGroup() {
        final int fd;
        synchronized (this) {
            if (mShellPid == -1) return -1;
            fd = mTerminalFileDescriptor;
        }
        try {
            final int pgid = JNI.getForegroundProcessGroup(fd);
            return pgid > 0 ? pgid : -1;
        } catch (Throwable t) {
            return -1;
        }
    }

    /**
     * The name of process {@code pgid} from /proc/pgid/comm, or null when it cannot be read.
     * File I/O: call it off the main thread.
     */
    @androidx.annotation.Nullable
    public static String programNameOf(int pgid) {
        if (pgid <= 0) return null;
        try {
            final byte[] raw = java.nio.file.Files.readAllBytes(new File("/proc/" + pgid + "/comm").toPath());
            final String name = new String(raw, StandardCharsets.UTF_8).trim();
            return name.isEmpty() ? null : name;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Whether the process ended because {@link #finishIfRunning()} asked it to. */
    public boolean isFinishRequested() {
        return mFinishRequested;
    }

    /** How long the process ran, ms; so far, while it runs. */
    public long getLifetimeMs() {
        long ended = mEndedUptimeMs;
        return (ended == 0L ? SystemClock.uptimeMillis() : ended) - mStartedUptimeMs;
    }

    /**
     * Only valid if not {@link #isRunning()}.
     */
    public synchronized int getExitStatus() {
        return mShellExitStatus;
    }

    @Override
    public void onCopyTextToClipboard(String text) {
        mClient.onCopyTextToClipboard(this, text);
    }

    @Override
    public void onPasteTextFromClipboard() {
        mClient.onPasteTextFromClipboard(this);
    }

    @Override
    public String onReadTextFromClipboard() {
        return mClient.onReadTextFromClipboard(this);
    }

    @Override
    public void onClipboardReadRequest(@NonNull ClipboardReadRequest request) {
        mClient.onClipboardReadRequest(this, request);
    }

    @Override
    public void onReadClipboard(boolean pasted, KittyClipboard.ReadCallback callback) {
        mClient.onReadClipboard(this, pasted, callback);
    }

    @Override
    public void onWriteClipboard(java.util.Map<String, byte[]> images, String text) {
        mClient.onWriteClipboard(this, images, text);
    }

    @Override
    public void onBell() {
        mClient.onBell(this);
    }

    @Override
    public void onNotification(String title, String body) {
        mClient.onNotification(this, title, body);
    }

    @Override
    public void onKittyNotification(KittyNotification notification) {
        mClient.onKittyNotification(this, notification);
    }

    @Override
    public void onCommandFinished(int exitCode) {
        if (mClient != null) mClient.onCommandFinished(this, exitCode);
    }

    @Override
    public void onProgramStatusChanged(@NonNull List<ProgramStatus> raised) {
        mClient.onProgramStatusChanged(this, raised);
    }

    @Override
    public void onKittyNotificationClose(String id) {
        mClient.onKittyNotificationClose(this, id);
    }

    @Override
    public void onPointerShapeChanged(String shape) {
        mClient.onPointerShapeChanged(this, shape);
    }

    /**
     * The user tapped a notification this shell put up, or its button number. Answers the program
     * when it asked to be told.
     */
    public void notificationActivated(String id, int button) {
        TerminalEmulator emulator = getEmulator();
        if (emulator != null) emulator.kittyNotificationActivated(id, button);
    }

    /** A notification this shell put up went away without being tapped. */
    public void notificationClosed(String id) {
        TerminalEmulator emulator = getEmulator();
        if (emulator != null) emulator.kittyNotificationClosed(id);
    }

    @Override
    public void onColorsChanged() {
        mClient.onColorsChanged(this);
    }

    @Override
    public void postTerminalUpdate(Runnable update) {
        mMainThreadHandler.post(() -> {
            update.run();
            notifyScreenUpdate();
        });
    }

    @Override
    public void onScreenChanged() {
        // Inside a drained slice the slice itself notifies once when the emulator is done with it,
        // so a chunk holding several synchronized frames costs the client one update, not one per
        // frame. The screen is drawn once per vsync, after the whole slice, either way.
        if (mAppendingProcessOutput) return;
        notifyScreenUpdate();
    }

    /** Set while a drained slice is inside {@link TerminalEmulator#append}; main thread only. */
    private boolean mAppendingProcessOutput;

    @Override
    public void postTerminalUpdateDelayed(Runnable update, long delayMillis) {
        // The runnable is also its own message token, which is what makes the post withdrawable
        // by identity below. Nothing is notified here: an animation tick asks for its own redraw,
        // and only when a frame someone can see actually moved.
        mMainThreadHandler.postAtTime(update, update, SystemClock.uptimeMillis() + delayMillis);
    }

    @Override
    public void cancelTerminalUpdateDelayed(Runnable update) {
        mMainThreadHandler.removeCallbacksAndMessages(update);
    }

    public int getPid() {
        return mShellPid;
    }

    /**
     * The directory the shell last reported with OSC 7, or null if it never did. It is the shell's
     * own answer, so it follows the shell into places /proc cannot see, and it is null whenever the
     * shell integration is not loaded — callers fall back to {@link #getCwd()}.
     */
    public String getReportedWorkingDirectory() {
        return (mEmulator == null) ? null : mEmulator.getReportedWorkingDirectory();
    }

    /** The folder the shell starts in, whether or not it has started. */
    public String getStartDirectory() {
        return mCwd;
    }

    /**
     * Returns the shell's working directory or null if it was unavailable.
     */
    public String getCwd() {
        // What the shell says beats what /proc knows: OSC 7 follows a subshell, and /proc only ever
        // knew the session's own process. It is trusted only while it still names a folder on this
        // device, so a stale or invented report falls through to the reading below.
        String reported = getReportedWorkingDirectory();
        if (reported != null && new File(reported).isDirectory()) {
            return reported;
        }
        if (mShellPid < 1) {
            return null;
        }
        try {
            final String cwdSymlink = String.format("/proc/%s/cwd/", mShellPid);
            String outputPath = new File(cwdSymlink).getCanonicalPath();
            String outputPathWithTrailingSlash = outputPath;
            if (!outputPath.endsWith("/")) {
                outputPathWithTrailingSlash += '/';
            }
            if (!cwdSymlink.equals(outputPathWithTrailingSlash)) {
                return outputPath;
            }
        } catch (IOException | SecurityException e) {
            Logger.logStackTraceWithMessage(mClient, LOG_TAG, "Error getting current directory", e);
        }
        return null;
    }

    private static FileDescriptor wrapFileDescriptor(int fileDescriptor, TerminalSessionClient client) {
        FileDescriptor result = new FileDescriptor();
        try {
            Field descriptorField;
            try {
                descriptorField = FileDescriptor.class.getDeclaredField("descriptor");
            } catch (NoSuchFieldException e) {
                // For desktop java:
                descriptorField = FileDescriptor.class.getDeclaredField("fd");
            }
            descriptorField.setAccessible(true);
            descriptorField.set(result, fileDescriptor);
        } catch (NoSuchFieldException | IllegalAccessException | IllegalArgumentException e) {
            Logger.logStackTraceWithMessage(client, LOG_TAG, "Error accessing FileDescriptor#descriptor private field", e);
            System.exit(1);
        }
        return result;
    }

    /**
     * How much shell output the emulator takes in one go. A turn hands over slices until its time
     * budget is spent, so the slice is the granularity of that budget: a turn overruns it by at most
     * one slice's parsing.
     */
    static final int DRAIN_SLICE_BYTES = 16 * 1024;

    /**
     * The first slice of a turn; each one after it is twice the last, up to
     * {@link #DRAIN_SLICE_BYTES}. A program that sends pictures as files writes about 150 bytes for
     * each, and the emulator reads the file as it parses them: a full slice of those is a hundred
     * pictures, which held the main thread for up to 140 ms on the test phone. Text takes no longer
     * for it: 11 MB went through there in the same three seconds.
     */
    static final int FIRST_DRAIN_SLICE_BYTES = 512;

    /**
     * How long one main-thread turn may spend parsing shell output before it yields to the frame
     * clock and input: half a frame at 120 Hz, so even the fastest panel keeps half of every frame
     * for drawing while a flood lasts.
     */
    static final long DRAIN_BUDGET_NANOS = 4_000_000L;

    private final byte[] mReceiveBuffer = new byte[DRAIN_SLICE_BYTES];

    /** The clock a turn's budget is read from; a test in this package steps it by hand. */
    LongSupplier mNanoClock = System::nanoTime;

    /** How many bytes the last {@link #handleNewInput} turn parsed; a test hook. */
    int mLastTurnBytes;

    /**
     * Parse at most {@code most} bytes of waiting shell output, without telling the client or, with
     * the Ghostty core, mirroring it (see {@link #flushBatchedOutput()}). Main thread only.
     *
     * @return the bytes parsed, 0 when nothing was waiting
     */
    private int appendProcessOutputSlice(int most) {
        int bytesRead = mProcessToTerminalIOQueue.read(mReceiveBuffer, most, false);
        if (bytesRead <= 0) return 0;
        // Named in system traces so the parsing's share of the UI thread can be read next to
        // Terminal.render and the frame clock: this is the emulator's only entry point for shell
        // output, and it runs on the main thread by design.
        Trace.beginSection("Terminal.append");
        mAppendingProcessOutput = true;
        try {
            mEmulator.appendBatched(mReceiveBuffer, bytesRead);
        } finally {
            mAppendingProcessOutput = false;
            Trace.endSection();
        }
        return bytesRead;
    }

    /**
     * Bring the emulator up to date with the slices parsed since the last call: with the Ghostty
     * core this copies its screen and the rows it scrolled off into the Java buffers, once per turn
     * however many slices it took. Nothing to do with the Java core.
     */
    private void flushBatchedOutput() {
        if (!mEmulator.isGhosttyCoreActive()) return;
        Trace.beginSection("Terminal.mirror");
        try {
            mEmulator.flushBatchedOutput();
        } finally {
            Trace.endSection();
        }
    }

    /**
     * Move at most one slice of waiting shell output into the emulator and tell the client. Main
     * thread only.
     *
     * @return whether the slice came back full, so more output may still be waiting
     */
    boolean drainProcessOutputSlice() {
        int bytesRead = appendProcessOutputSlice(DRAIN_SLICE_BYTES);
        if (bytesRead <= 0) return false;
        flushBatchedOutput();
        onGhosttyOutput();
        LatencyProbe.outputArrived();
        notifyScreenUpdate();
        return bytesRead == mReceiveBuffer.length;
    }

    /**
     * One main-thread turn of shell output: slices until the queue runs dry or
     * {@link #DRAIN_BUDGET_NANOS} is spent, then one screen update for the lot. The update goes
     * through {@link #notifyScreenUpdate}, so a synchronized update still holds it exactly as it
     * held a per-slice one: only the state after the turn's last byte counts either way.
     *
     * @return whether the turn stopped on its budget with more output still waiting
     */
    private boolean drainProcessOutputTurn() {
        boolean tracing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && Trace.isEnabled();
        long start = mNanoClock.getAsLong();
        int total = 0;
        int slice = FIRST_DRAIN_SLICE_BYTES;
        boolean more;
        do {
            int bytesRead = appendProcessOutputSlice(slice);
            total += bytesRead;
            more = bytesRead == slice;
            slice = Math.min(slice * 2, DRAIN_SLICE_BYTES);
        } while (more && mNanoClock.getAsLong() - start < DRAIN_BUDGET_NANOS);
        mLastTurnBytes = total;
        if (tracing) traceDrainTurn(total, more);
        if (total > 0) {
            flushBatchedOutput();
            onGhosttyOutput();
            LatencyProbe.outputArrived();
            notifyScreenUpdate();
        }
        return more;
    }

    /**
     * Puts {@code count} bytes on the screen as if a program in the terminal had printed them; the shell
     * knows nothing of them. What the shell printed before comes first. Main thread.
     */
    public void printToScreen(byte[] data, int count) {
        if (mEmulator == null) return;
        mAnswering = Thread.currentThread();
        try {
            if (drainProcessOutputTurn()) requestNewInputTurn();
            mEmulator.append(data, count);
        } finally {
            mAnswering = null;
        }
        onGhosttyOutput();
        notifyScreenUpdate();
    }

    private long mTraceParsedBytes;
    private long mTraceBudgetHits;
    private String mTraceParsedName;
    private String mTraceQueuedName;
    private String mTraceBudgetName;

    /**
     * Per-session counters for the heavy-mix round: bytes parsed so far, bytes still waiting in the
     * queue after the turn (full means the program is being slowed down) and turns that stopped on
     * the budget. Only called while a trace is recording; the names are built once.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    private void traceDrainTurn(int total, boolean stoppedOnBudget) {
        if (mTraceParsedName == null) {
            String id = mHandle.length() > 6 ? mHandle.substring(0, 6) : mHandle;
            mTraceParsedName = "Term.parsed:" + id;
            mTraceQueuedName = "Term.queued:" + id;
            mTraceBudgetName = "Term.budgetHit:" + id;
        }
        mTraceParsedBytes += total;
        if (stoppedOnBudget) mTraceBudgetHits++;
        Trace.setCounter(mTraceParsedName, mTraceParsedBytes);
        Trace.setCounter(mTraceQueuedName, mProcessToTerminalIOQueue.available());
        Trace.setCounter(mTraceBudgetName, mTraceBudgetHits);
    }

    /**
     * Move everything the shell wrote before it exited into the emulator, so the exit line lands
     * after the last byte. A slice may have re-posted the rest of a burst behind the exit message;
     * this takes it here instead. Bounded by one queue's worth, which is everything that can have
     * been waiting when the exit was handled, so a stray process still writing to the pty cannot
     * hold the main thread.
     */
    void drainProcessOutputBeforeExit() {
        int budget = PROCESS_OUTPUT_QUEUE_BYTES;
        while (budget > 0 && drainProcessOutputSlice()) budget -= DRAIN_SLICE_BYTES;
    }

    /**
     * Whether a {@link #MSG_NEW_INPUT} is posted and not yet handled. At most one ever is: a link
     * that delivers its stream in small segments makes every pty read a write here, and posting
     * one message per write once queued ten thousand a second ahead of the frame clock.
     *
     * <p>The reader writes its bytes and then tries to set the flag; the handler clears the flag and
     * then drains. So a write either lands before the clear, and the drain that follows reads it,
     * or lands after it, and the reader finds the flag clear and posts the next turn itself.
     */
    final AtomicBoolean mNewInputPending = new AtomicBoolean();

    /** Posts {@link #MSG_NEW_INPUT}; a test in this package counts the posts and runs them by hand. */
    Runnable mNewInputPoster = () -> mMainThreadHandler.sendEmptyMessage(MSG_NEW_INPUT);

    /** Reader thread: bytes were just written to {@link #mProcessToTerminalIOQueue}. */
    void onProcessOutputQueued() {
        requestNewInputTurn();
    }

    /** Post a {@link #MSG_NEW_INPUT} unless one is already waiting. Any thread. */
    private void requestNewInputTurn() {
        if (mNewInputPending.compareAndSet(false, true)) mNewInputPoster.run();
    }

    /** One {@link #MSG_NEW_INPUT} turn on the main thread. */
    void handleNewInput() {
        mNewInputPending.set(false);
        boolean more;
        mAnswering = Thread.currentThread();
        try {
            more = drainProcessOutputTurn();
        } finally {
            mAnswering = null;
        }
        if (more) {
            // More of the burst is waiting: let the frame clock and input run before the next turn.
            requestNewInputTurn();
        }
    }

    // Fail-safes and memory.

    /** Where the idle compressor's callbacks go; a test in this package swaps in a fake. */
    GhosttyIdleCompressor.Scheduler mGhosttyIdleScheduler = new GhosttyIdleCompressor.Scheduler() {
        @Override
        public void postDelayed(Runnable runnable, long delayMillis) {
            mMainThreadHandler.postDelayed(runnable, delayMillis);
        }

        @Override
        public void cancel(Runnable runnable) {
            mMainThreadHandler.removeCallbacks(runnable);
        }
    };

    /** Compresses a Ghostty pane's history once its output goes quiet; idle with the Java core. */
    final GhosttyIdleCompressor mGhosttyIdleCompressor = new GhosttyIdleCompressor(
        new GhosttyIdleCompressor.Scheduler() {
            @Override
            public void postDelayed(Runnable runnable, long delayMillis) {
                mGhosttyIdleScheduler.postDelayed(runnable, delayMillis);
            }

            @Override
            public void cancel(Runnable runnable) {
                mGhosttyIdleScheduler.cancel(runnable);
            }
        },
        () -> mEmulator == null ? -1 : mEmulator.compressGhosttyIdleStep());

    /** A turn of output reached the emulator: with the Ghostty core, compress once it goes quiet. */
    private void onGhosttyOutput() {
        if (mEmulator.isGhosttyCoreActive()) mGhosttyIdleCompressor.onOutput();
        else mGhosttyIdleCompressor.cancel();
    }

    @SuppressLint("HandlerLeak")
    class MainThreadHandler extends Handler {

        @Override
        public void handleMessage(Message msg) {
            if (msg.what == MSG_PROCESS_EXITED) {
                drainProcessOutputBeforeExit();
                int exitCode = (Integer) msg.obj;
                cleanupResources(exitCode);
                endTerminal(exitCode);
                notifyScreenUpdate();
                mClient.onSessionFinished(TerminalSession.this);
            } else {
                handleNewInput();
            }
        }
    }
}
