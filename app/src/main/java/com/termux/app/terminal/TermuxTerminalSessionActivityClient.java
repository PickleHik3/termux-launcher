package com.termux.app.terminal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import com.termux.R;
import com.termux.app.notice.AppNotice;
import com.termux.app.notice.AppNoticeItem;
import com.termux.app.terminal.rename.TerminalRenameTarget;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.shared.termux.terminal.TermuxTerminalSessionClientBase;
import com.termux.shared.termux.TermuxConstants;
import com.termux.app.TermuxService;
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants;
import com.termux.shared.termux.terminal.io.BellHandler;
import com.termux.shared.logger.Logger;
import com.termux.terminal.KittyClipboard;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The launcher as a {@link ShellScreen}: what the shells in its Workspaces and on its Home pages
 * say reaches it through {@link SessionReports}, and it reaches the activity through
 * {@link TerminalHost} rather than directly.
 */
public class TermuxTerminalSessionActivityClient extends TermuxTerminalSessionClientBase implements ShellScreen {

    @NonNull private final Context mContext;

    @NonNull private final TerminalHost mHost;

    /**
     * Upper bound on live shells, counted across every session, window, and pane.
     *
     * <p>Upstream Termux allowed 8 because a session was a whole screen. Here a single session can
     * hold several windows, each with several panes, so 8 is roughly three windows of work — a
     * budget a normal split-pane layout exhausts. 32 keeps a bound on runaway shell creation
     * without treating ordinary use as abuse.
     */
    public static final int MAX_SESSIONS = 32;
    private static final long FOREGROUND_REFRESH_DEFER_MS = 120L;

    private SoundPool mBellSoundPool;

    private int mBellSoundId;

    private static final String LOG_TAG = "TermuxTerminalSessionActivityClient";
    private final Handler mUiHandler = new Handler(Looper.getMainLooper());

    /** Reads the name of a program asking for the clipboard from /proc, off the main thread. */
    private static final java.util.concurrent.ExecutorService PROGRAM_NAME_READER =
        java.util.concurrent.Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "termux-clipboard-program");
            thread.setDaemon(true);
            return thread;
        });

    private boolean mTerminalScreenUpdatePending;
    /** Sessions with a coalesced screen-update posted but not yet drawn (one entry per pane). */
    private final java.util.Set<TerminalSession> mPendingScreenUpdateSessions = new java.util.HashSet<>();
    /** Scratch for {@link #paneCanBeSeen}, so the on-screen test allocates nothing per burst. */
    private final android.graphics.Rect mPaneVisibleRect = new android.graphics.Rect();
    private boolean mForegroundRefreshPending;

    /**
     * How long the measured ground has to stay put before the palette is asked to follow it. A
     * keyboard slide or a split re-dresses each pane in turn, and the band's mean moves with each;
     * one rebuild after they settle, not one per pane.
     */
    private static final long GROUND_SETTLE_MS = 150L;
    private final Runnable mGroundSettledRunnable = this::onTerminalTextGroundSettled;
    @NonNull private final TerminalFonts mFonts;
    private final Runnable mForegroundTerminalRefreshRunnable;

    /**
     * Lazy mode as last read, or null to read it again. Asked for on every posted redraw, so it is
     * kept here and dropped whenever the preference changes, and on every start in case another
     * process wrote it.
     */
    @Nullable private Boolean mLazyModeEnabled;
    /** The store {@link #mLazyModeListener} is registered on, while started. */
    @Nullable private android.content.SharedPreferences mLazyModeStore;
    /** Held here: the store keeps its listeners weakly. */
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener mLazyModeListener =
        (store, key) -> {
            if (key == null || com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants
                .TERMUX_APP.KEY_LAZY_MODE.equals(key)) mLazyModeEnabled = null;
        };

    /**
     * Notifications, the progress ring and the clipboard: the escape callbacks below hand these
     * straight to it, and {@link TerminalActionDispatcher} reaches the same object for the local
     * API's routes, so each signal has exactly one implementation.
     */
    @NonNull private final ShellSignals mSignals;

    /** Which program-status records have already alerted, and when each session last did. */
    @NonNull private final ProgramStatusAlerts mProgramStatusAlerts = new ProgramStatusAlerts();

    /** Pastes, and a program's picture reads and writes: see {@link TerminalClipboard}. */
    @NonNull private final TerminalClipboard mClipboard;

    /** Asks before a program reads the clipboard; built at the first request. */
    @Nullable private ClipboardReadConsent mClipboardConsent;

    public TermuxTerminalSessionActivityClient(@NonNull Context context, @NonNull TerminalHost host) {
        this.mContext = context;
        this.mHost = host;
        this.mSignals = new ShellSignals(context, new ShellSignals.Screen() {
            @Override public boolean isVisible() {
                return mHost.isVisible();
            }

            @Override @Nullable public TerminalSession shellInFront() {
                return mHost.shellInFront();
            }

            @Override @Nullable public String windowKey(@NonNull TerminalSession session) {
                TerminalPaneController panes = mHost.paneController();
                TerminalPaneController.Window window = panes == null ? null : panes.windowOf(session);
                return window == null ? null : "w" + window.id;
            }

            @Override public void noteAttention(@NonNull TerminalSession session) {
                mHost.noteShellAttention(session);
            }

            @Override public void refreshHeaders() {
                mHost.scheduleHeaderRefresh();
            }

            @Override @Nullable public String describe(@NonNull TerminalSession session) {
                return toToastTitle(session);
            }

            @Override public void bringToFront(@NonNull TerminalSession session) {
                goToShellOf(session);
            }
        });
        this.mClipboard = TerminalClipboard.create(context, mSignals);
        this.mFonts = new TerminalFonts(context, new TerminalFonts.Host() {
            @Override public void onFontConfig(@NonNull TerminalFontConfig.Result config) {
                TerminalPaneController panes = mHost.paneController();
                if (panes != null) panes.applyCursorTrailKittyConfig(config);
            }

            @Override public void showFontErrors(@NonNull String text) {
                mHost.showToast(text, true);
            }
        });
        this.mForegroundTerminalRefreshRunnable = () -> {
            mForegroundRefreshPending = false;
            if (!mHost.isVisible()) return;
            if (mHost.currentSession() != null) {
                mHost.focusedView().onScreenUpdated();
            }
        };
    }

    // --- ShellScreen ---

    @Override
    public boolean isVisible() {
        return mHost.isVisible();
    }

    @Override
    public boolean showsShell(@NonNull TerminalSession session) {
        if (mHost.viewForSession(session) != null) return true;
        TerminalPaneController panes = mHost.paneController();
        return panes != null && panes.windowOf(session) != null;
    }

    @Override
    public boolean takesLooseShells() {
        return true;
    }

    /**
     * Should be called when onCreate() is called
     */
    public void onCreate() {
        // The wallpaper can move inside a draw; the palette and the windows' text follow it from a
        // post, once it has settled.
        mHost.setTerminalTextGroundListener(this::onTerminalTextGroundMoving);
        TerminalPalette.shared().open(mWearer);
        // Set terminal fonts and colors
        checkForFontAndColors();
    }

    /** The activity is gone: another decides the palette from here on. */
    public void onDestroy() {
        TerminalPalette.shared().close(mWearer);
    }

    /**
     * Should be called when onStart() is called
     */
    public void onStart() {
        TerminalPalette.shared().open(mWearer);
        mLazyModeEnabled = null;
        watchLazyMode();
        // The service has connected, but data may have changed since we were last in the foreground.
        // Get the session stored in shared preferences stored by {@link #onStop} if its valid,
        // otherwise get the last session currently running.
        if (mHost.service() != null) {
            setCurrentSession(getCurrentStoredSessionOrLast());
            termuxSessionListNotifyUpdated();
        }
        if (shouldDeferForegroundScreenRefresh()) {
            scheduleDeferredForegroundRefresh();
        } else {
            mHost.focusedView().onScreenUpdated();
        }
    }

    /**
     * Should be called when onResume() is called
     */
    public void onResume() {
        // Just initialize the mBellSoundPool and load the sound, otherwise bell might not run
        // the first time bell key is pressed and play() is called, since sound may not be loaded
        // quickly enough before the call to play(). https://stackoverflow.com/questions/35435625
        loadBellSoundPool();
        // A kill while Home was away is said once the return has settled: the phantom trim runs
        // while the launcher is in the background, and a frozen process only hears of the exits
        // as it comes back, before the notice pill can show anything.
        mResumed = true;
        onFrontPaneMaybeChanged();
        if (!mHeldKilledShellNotices.isEmpty())
            mMainHandler.postDelayed(this::sayHeldKilledShellNotices, KILLED_SHELL_NOTICE_DELAY_MS);
    }

    private void sayHeldKilledShellNotices() {
        if (!mResumed) return;
        List<String> held = mHeldKilledShellNotices;
        mHeldKilledShellNotices = new ArrayList<>();
        for (String text : held) mHost.showTerminalNotice(text, AppNoticeItem.Hold.REFUSAL);
    }

    /**
     * Should be called when onPause() is called: a shell killed from here on, as the launcher
     * leaves the screen, is said at the next resume.
     */
    public void onPause() {
        mResumed = false;
    }

    /**
     * Should be called when onStop() is called
     */
    public void onStop() {
        // Store current session in shared preferences so that it can be restored later in
        // {@link #onStart} if needed.
        setCurrentStoredSession();
        // Release mBellSoundPool resources, specially to prevent exceptions like the following to be thrown
        // java.util.concurrent.TimeoutException: android.media.SoundPool.finalize() timed out after 10 seconds
        // Bell is not played in background anyways
        // Related: https://stackoverflow.com/a/28708351/14686958
        releaseBellSoundPool();
        mTerminalScreenUpdatePending = false;
        mPendingScreenUpdateSessions.clear();
        mForegroundRefreshPending = false;
        mUiHandler.removeCallbacks(mForegroundTerminalRefreshRunnable);
        unwatchLazyMode();
    }

    private void watchLazyMode() {
        unwatchLazyMode();
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences = mHost.preferences();
        android.content.SharedPreferences store = preferences == null ? null : preferences.getSharedPreferences();
        if (store == null) return;
        store.registerOnSharedPreferenceChangeListener(mLazyModeListener);
        mLazyModeStore = store;
    }

    private void unwatchLazyMode() {
        if (mLazyModeStore != null) mLazyModeStore.unregisterOnSharedPreferenceChangeListener(mLazyModeListener);
        mLazyModeStore = null;
        mLazyModeEnabled = null;
    }

    private boolean isLazyModeEnabled() {
        Boolean cached = mLazyModeEnabled;
        if (cached != null) return cached;
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences = mHost.preferences();
        boolean enabled = preferences != null && preferences.isLazyModeEnabled();
        // Only a value something will tell us about is kept; otherwise it is read each time, as before.
        if (mLazyModeStore != null && preferences != null
            && preferences.getSharedPreferences() == mLazyModeStore) mLazyModeEnabled = enabled;
        return enabled;
    }

    public void onImeVisibilityChanged(boolean visible) {
        if (visible && mForegroundRefreshPending) {
            mUiHandler.removeCallbacks(mForegroundTerminalRefreshRunnable);
            mForegroundTerminalRefreshRunnable.run();
        }
    }

    public void onReloadActivityStyling() {
        // Set terminal fonts and colors
        TerminalPalette.shared().reload(mWearer);
        mFonts.apply(mHost.paneViews(), true);
    }

    @Override
    public void onTextChanged(@NonNull TerminalSession changedSession) {
        if (!mHost.isVisible()) {
            com.termux.view.TerminalView hidden = mHost.viewForSession(changedSession);
            if (hidden != null) hidden.noteScreenMissed();
            return;
        }
        // Every screen update is output activity — this is tmux's monitor-activity. Noted above the
        // early return below: windows other than the active one have no TerminalView, so their
        // activity would otherwise never register.
        mHost.noteShellActivity(changedSession);
        // Split-pane: redraw whichever pane is showing the changed session (may be the
        // non-active pane). Coalesce per-session so two live panes never drop each other's frames.
        com.termux.view.TerminalView changedView = mHost.viewForSession(changedSession);
        if (changedView == null)
            return;
        // A shell printing into a pane on another Workspace is asking for a repaint of pixels
        // nobody can see. Idle on Home that was a re-render per output burst, sixteen times a
        // second, each one a full TerminalView.onDraw with its URL scan behind it. The view is
        // told instead and draws itself once as it comes into sight; everything above this line
        // — the activity's notion of shell activity, the emulator, the scrollback, titles and
        // bells — is untouched.
        if (!paneCanBeSeen(changedView)) {
            changedView.noteScreenMissed();
            return;
        }
        if (!mPendingScreenUpdateSessions.add(changedSession))
            return;
        mTerminalScreenUpdatePending = true;
        Runnable redraw = () -> redrawChangedSession(changedSession);
        // Under a flood of output the main thread is mostly *parsing* bytes, and where this redraw is
        // posted decides how it interleaves with that parsing. Measured over four configurations:
        //
        //   - With the status clock animating, the frame clock is already ticking, so a plain post
        //     yields many thin frames (median 5ms, 1.9% janky) — the best of the four.
        //   - In lazy mode nothing else animates, and a plain post lands behind the queued parsing:
        //     the screen refreshed ~15 times a second in 15ms frames with 47ms gaps, 11% janky.
        //     Posting to the frame clock instead interleaves redraw with parsing, which brings that
        //     to 2.7% janky with a quarter of the slow-UI-thread events.
        //   - Using the frame clock while the clock animates is slightly worse than the plain post
        //     (median 7ms, 3% janky): it competes with an already-ticking frame source.
        //
        // So: the frame clock exactly when nothing else is driving frames.
        //
        // Only a view on the window has a frame clock. Off it, postOnAnimation parks the redraw in
        // the view's own queue until an attach that may never come, and the session stays in the
        // coalescing set meanwhile, so every later burst is swallowed and the pane shows nothing new
        // until a resize or a stop jogs it. A plain post always runs.
        boolean pumpFrames = isLazyModeEnabled() && changedView.isAttachedToWindow();
        if (pumpFrames) {
            com.termux.app.window.FirstLayout.nextFrame(changedView, redraw);
        } else {
            mUiHandler.post(redraw);
        }
    }

    /** Draws the pane a pending screen update was for, if it is still there to be seen. */
    private void redrawChangedSession(@NonNull TerminalSession changedSession) {
        mPendingScreenUpdateSessions.remove(changedSession);
        mTerminalScreenUpdatePending = !mPendingScreenUpdateSessions.isEmpty();
        com.termux.view.TerminalView view = mHost.viewForSession(changedSession);
        if (view == null)
            return;
        if (!mHost.isVisible()) {
            view.noteScreenMissed();
            return;
        }
        // The pane went out of sight between the post and this frame: it draws itself on return.
        if (!paneCanBeSeen(view)) {
            view.noteScreenMissed();
            return;
        }
        drawScreen(view);
    }

    /**
     * Whether this pane can be seen: by its own answer, whose change to yes draws what it missed,
     * so a pane still sliding in from outside its frame counts; or by the pixels it has, as a
     * column held partly in view does before a render tells it so.
     */
    @VisibleForTesting
    boolean paneCanBeSeen(@NonNull com.termux.view.TerminalView view) {
        return view.isPaneOnScreen() || view.isShown() && view.getGlobalVisibleRect(mPaneVisibleRect);
    }

    /**
     * Paint a pane's screen. The one line of this class that actually draws, kept as its own call
     * so a JVM test can count redraws: {@link com.termux.view.TerminalView} is final, so there is
     * no stub of it to count them on.
     */
    @VisibleForTesting
    void drawScreen(@NonNull com.termux.view.TerminalView view) {
        view.onScreenUpdated();
    }

    private boolean shouldDeferForegroundScreenRefresh() {
        return false;
    }

    private void scheduleDeferredForegroundRefresh() {
        mForegroundRefreshPending = true;
        mUiHandler.removeCallbacks(mForegroundTerminalRefreshRunnable);
        mUiHandler.postDelayed(mForegroundTerminalRefreshRunnable, FOREGROUND_REFRESH_DEFER_MS);
    }

    @Override
    public void onTitleChanged(@NonNull TerminalSession updatedSession) {
        if (!mHost.isVisible())
            return;
        // Deliberately no corner notice here. A title changes whenever a command starts, finishes, or
        // reports progress, which made the notice fire several times a second for one background job.
        // A window says so on its own pill and needs no transient copy of the same news.
        //
        // The chips do care: an agent's title is how it says its turn started or ended, so the bar
        // is repainted on the same coalesced beat as output rather than at the next label poll.
        mHost.scheduleHeaderRefresh();
        termuxSessionListNotifyUpdated();
    }

    /** A pane that goes with its shell doesn't flash a line that asks for Enter on its way out. */
    @Override
    public boolean showsExitLine(@NonNull TerminalSession session) {
        com.termux.app.terminal.TerminalPaneController panes = mHost.paneController();
        return panes == null || panes.windowOf(session) == null
            || KilledShellNotice.keepsPane(session.getExitStatus(), session.isFinishRequested())
            || shellNeverStarted(session);
    }

    @Nullable
    @Override
    public String exitLine(@NonNull TerminalSession session) {
        return shellNeverStarted(session) ? mContext.getString(R.string.terminal_shell_never_started) : null;
    }

    /** Whether {@code session} was a pane's own shell that could not start ({@link FailedShellStart}). */
    private boolean shellNeverStarted(@NonNull TerminalSession session) {
        TermuxService service = mHost.service();
        com.termux.app.terminal.TerminalPaneController panes = mHost.paneController();
        com.termux.app.terminal.TerminalPaneController.Window window = panes == null ? null : panes.windowOf(session);
        // A Terminal widget says itself that its shell is gone; Bash takes the place of a pane.
        if (service == null || session.isRunning() || window == null || !window.isWorkspacePaneFloat()) return false;
        TermuxSession started = service.getTermuxSessionForTerminalSession(session);
        String[] arguments = started == null ? null : started.getExecutionCommand().arguments;
        // TermuxSession.execute marks the shell it chose itself the way login(1) does.
        boolean login = arguments != null && arguments.length > 0 && arguments[0].startsWith("-");
        return FailedShellStart.failed(login, session.getExitStatus(), session.isFinishRequested(),
            session.getLastTypedUptimeMs() != 0L, session.getLifetimeMs());
    }

    /** What opens Bash in the pane of a shell that never started. */
    private final com.termux.app.tiling.desktop.TilingDesktop.FailsafeShells mBash =
            new com.termux.app.tiling.desktop.TilingDesktop.FailsafeShells() {
        @Override public boolean ready() {
            return mHost.service() != null;
        }

        @Override @Nullable public TerminalSession create(@Nullable String cwd) {
            TermuxService service = mHost.service();
            if (service == null) return null;
            String bin = TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH;
            TermuxSession bash = service.createTermuxSession("/system/bin/sh",
                FailedShellStart.bashArguments(bin + "/bash", bin + "/login", TermuxConstants.TERMUX_HOME_DIR_PATH),
                null, cwd, false, null);
            return bash == null ? null : bash.getTerminalSession();
        }
    };

    @Override
    public void onSessionFinished(@NonNull TerminalSession finishedSession) {
        mProgramStatusAlerts.forget(finishedSession);
        if (mClipboardConsent != null) mClipboardConsent.onSessionFinished(finishedSession);
        // Before anything below drops its pane: the host reads its status and whether it is the
        // shell on screen.
        mHost.onShellFinished(finishedSession);
        // Nothing to paint for a shell that has ended, and no reason to hold it here until the
        // wall next moves.
        // A shell closed just before the activity was built again still tells the old one. Finishing
        // that one would take the new one along: to Android they are the same activity.
        if (!mHost.isHostAlive()) return;
        TermuxService service = mHost.service();
        if (service == null || service.wantsToStop()) {
            // The service wants to stop as soon as possible.
            mHost.finishActivityIfNotFinishing();
            return;
        }
        // Split panes / windows: route the finished shell through the pane controller first.
        com.termux.app.terminal.TerminalPaneController panes = mHost.paneController();
        boolean inWindow = panes != null && panes.windowOf(finishedSession) != null;
        if (inWindow && KilledShellNotice.keepsPane(finishedSession.getExitStatus(),
                finishedSession.isFinishRequested())) {
            // A signal nobody here sent (Android's phantom-process limit, the low-memory killer, a
            // `kill` from another shell): the pane stays with its "[Process completed (signal N)]"
            // line until Enter, as in stock Termux, rather than its window vanishing unexplained.
            // The snow plays on the pane as it is; nothing waits for it.
            panes.screenEvent(finishedSession, PaneScreenEvent.Kind.DEATH_SNOW, false);
            showKilledShellNotice(finishedSession);
            mHost.scheduleHeaderRefresh();
            mHost.rebuildDrawerSessions();
            termuxSessionListNotifyUpdated();
            return;
        }
        if (inWindow && shellNeverStarted(finishedSession)) {
            // The pane stays with what the shell said on its way out; Enter opens Bash.
            mHost.scheduleHeaderRefresh();
            mHost.rebuildDrawerSessions();
            termuxSessionListNotifyUpdated();
            return;
        }
        // The pane switches off before it goes, whether the shell was closed or left with `exit`; the
        // snow is for one that was killed, whose pane stays (above).
        if (inWindow && panes.switchOff(finishedSession, () -> finishedSessionAfterHold(finishedSession))) return;
        removeFinishedPaneOrSession(service, finishedSession);
    }

    /**
     * The rest of {@link #onSessionFinished} once the pane has switched off: the host and the
     * service are fetched again, and nothing happens when either is gone.
     */
    private void finishedSessionAfterHold(@NonNull TerminalSession finishedSession) {
        if (!mHost.isHostAlive()) return;
        TermuxService service = mHost.service();
        if (service == null) return;
        if (service.wantsToStop()) {
            mHost.finishActivityIfNotFinishing();
            return;
        }
        removeFinishedPaneOrSession(service, finishedSession);
    }

    /**
     * What {@link #onSessionFinished} does with a finished shell that keeps no pane: its pane (and
     * window) closes, or, for a shell no pane holds, the session is removed by the exit rules.
     */
    private void removeFinishedPaneOrSession(@NonNull TermuxService service,
                                             @NonNull TerminalSession finishedSession) {
        com.termux.app.terminal.TerminalPaneController panes = mHost.paneController();
        if (panes != null && closeFinishedPane(panes, service, finishedSession)) return;
        int index = service.getIndexOfSession(finishedSession);
        // For plugin commands that expect the result back, we should immediately close the session
        // and send the result back instead of waiting fo the user to press enter.
        // The plugin can handle/show errors itself.
        boolean isPluginExecutionCommandWithPendingResult = false;
        TermuxSession termuxSession = service.getTermuxSession(index);
        if (termuxSession != null) {
            isPluginExecutionCommandWithPendingResult = termuxSession.getExecutionCommand().isPluginExecutionCommandWithPendingResult();
            if (isPluginExecutionCommandWithPendingResult)
                Logger.logVerbose(LOG_TAG, "The \"" + finishedSession.mSessionName + "\" session will be force finished automatically since result in pending.");
        }
        if (mHost.isVisible() && finishedSession != mHost.typingShell()) {
            // Show indicator for non-current sessions that exit.
            // Verify that session was not removed before we got told about it finishing:
            if (index >= 0)
                mHost.showTerminalNotice(toToastTitle(finishedSession) + " - exited",
                    AppNoticeItem.Hold.INFO);
        }
        if (mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)) {
            // On Android TV devices we need to use older behaviour because we may
            // not be able to have multiple launcher icons.
            if (service.getTermuxSessionsSize() > 1 || isPluginExecutionCommandWithPendingResult) {
                removeFinishedSession(finishedSession);
            }
        } else {
            // Once we have a separate launcher icon for the failsafe session, it
            // should be safe to auto-close session on exit code '0' or '130'.
            if (finishedSession.getExitStatus() == 0 || finishedSession.getExitStatus() == 130 || isPluginExecutionCommandWithPendingResult) {
                removeFinishedSession(finishedSession);
            }
        }
    }

    /** The signal paths this client feeds, for the local API to feed the same way. */
    @NonNull
    public ShellSignals signals() {
        return mSignals;
    }

    /** An OSC 52 write, or the terminal's own copy: one clipboard path, see {@link ShellSignals}. */
    @Override
    public void onCopyTextToClipboard(@NonNull TerminalSession session, String text) {
        if (text != null) mSignals.clipboardWrite(text);
    }

    /**
     * The selection toolbar's Paste, the keyboards' paste keys and the extra-keys PASTE: the
     * clipboard into the focused pane, while the launcher is on screen. What the paste is — text,
     * a picture's path, a paste event — is {@link TerminalClipboard#paste}'s to decide.
     */
    @Override
    public void onPasteTextFromClipboard(@Nullable TerminalSession session) {
        pasteWhereTypingGoes();
    }

    /**
     * The clipboard into the terminal that has the keys. Where none has, a surface that takes Ctrl+V has all of it (the
     * Assistant's message field); else its first line goes where typed letters go: on Home that is Search.
     */
    public void pasteWhereTypingGoes() {
        if (!mHost.isVisible())
            return;
        if (mHost.typingShell() != null) {
            com.termux.view.TerminalView view = mHost.typingView();
            if (view != null && view.mEmulator != null) mClipboard.paste(view.mEmulator);
            return;
        }
        if (mHost.overlaysConsumeCodePoint('v', true)) return;
        String text = ClipboardText.forContext(mContext).read();
        if (text == null) return;
        int[] typed = text.trim().codePoints().limit(TYPED_PASTE_LIMIT).toArray();
        for (int codePoint : typed) {
            if (Character.isISOControl(codePoint)) return;
            mHost.overlaysConsumeCodePoint(codePoint, false);
        }
    }

    /** As much of a pasted line as Search takes. */
    private static final int TYPED_PASTE_LIMIT = 200;

    /**
     * A picture the in-app keyboard's paste offers in place of the clipboard (a fresh screenshot),
     * into the focused pane while the launcher is on screen; saved and pasted like a clipboard one.
     */
    public void pasteContentIntoFocused(@NonNull Uri uri, @NonNull String mime) {
        if (!mHost.isVisible())
            return;
        com.termux.view.TerminalView view = mHost.typingView();
        if (view != null && view.mEmulator != null)
            mClipboard.pasteContent(view.mEmulator, uri, mime, () -> {});
    }

    /** Paste the clipboard into {@code emulator}'s pane; for callers that already chose the pane. */
    public void pasteClipboard(@NonNull TerminalEmulator emulator) {
        mClipboard.paste(emulator);
    }

    /** A picture a keyboard inserted into {@code emulator}'s pane; see {@link TerminalClipboard#pasteContent}. */
    public void pasteContent(@NonNull TerminalEmulator emulator, @NonNull Uri uri, @NonNull String mime,
                             @NonNull Runnable release) {
        mClipboard.pasteContent(emulator, uri, mime, release);
    }

    /** An OSC 5522 read: text at once, a picture from the worker. See {@link TerminalClipboard#read}. */
    @Override
    public void onReadClipboard(@NonNull TerminalSession session, boolean pasted,
                                @NonNull KittyClipboard.ReadCallback callback) {
        mClipboard.read(session.getEmulator(), pasted, callback);
    }

    /** An OSC 5522 write that carried pictures; text alone still arrives at {@link #onCopyTextToClipboard}. */
    @Override
    public void onWriteClipboard(@NonNull TerminalSession session, @NonNull Map<String, byte[]> images,
                                 @Nullable String text) {
        mClipboard.write(images, text);
    }

    /**
     * Answer an OSC 52 clipboard read query ({@code ESC ] 52 ; c ; ? BEL}). Null (the read refused
     * — launcher not visible or the setting off — or nothing on the clipboard) reads as an empty
     * clipboard to the caller, which still answers the query rather than leaving the program
     * hanging. The rules themselves are {@link ShellSignals#clipboardReadRefusal()}.
     */
    @Override
    public String onReadTextFromClipboard(@NonNull TerminalSession session) {
        return mSignals.clipboardRead();
    }

    /**
     * A clipboard read on the Fast engine: whether the program may have it is
     * {@link ClipboardReadConsent}'s call, which may ask on a sheet.
     */
    @Override
    public void onClipboardReadRequest(@NonNull TerminalSession session,
                                       @NonNull com.termux.terminal.ClipboardReadRequest request) {
        clipboardConsent().onRequest(session, new ClipboardReadConsent.Request() {
            @Override public void allow(@Nullable String text) { request.allow(text); }
            @Override public void deny() { request.deny(); }
            @Override public boolean isPasted() { return request.isPasted(); }
            @Override public boolean isListingOnly() { return request.isListingOnly(); }
        });
    }

    /** The front pane or the launcher's visibility may have changed: queued clipboard reads may be due. */
    public void onFrontPaneMaybeChanged() {
        if (mClipboardConsent != null) mClipboardConsent.onFrontMaybeChanged();
        mSignals.frontMaybeChanged();
    }

    @NonNull
    private ClipboardReadConsent clipboardConsent() {
        if (mClipboardConsent == null) {
            mClipboardConsent = new ClipboardReadConsent(new ClipboardReadConsent.Ui() {
                private boolean mSheetOpen;
                /** The card this policy showed; closing closes it and no other. */
                @Nullable private android.view.View mSheetCard;

                @Override public boolean isReadSettingOn() {
                    com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences =
                        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(mContext, false);
                    return preferences != null && preferences.isOsc52ClipboardReadEnabled();
                }

                @Nullable @Override public Object frontSession() {
                    return mHost.shellInFront();
                }

                @Override public void resolveProgramName(@NonNull Object session,
                                                         @NonNull ClipboardReadConsent.NameCallback done) {
                    // The process group is taken now, so the name belongs to the program that
                    // asked; /proc is read off the main thread.
                    final int pgid = ((TerminalSession) session).getForegroundProcessGroup();
                    if (pgid <= 0) {
                        done.onName(null);
                        return;
                    }
                    PROGRAM_NAME_READER.execute(() -> {
                        final String name = TerminalSession.programNameOf(pgid);
                        mUiHandler.post(() -> done.onName(name));
                    });
                }

                @Nullable @Override public String readClipboard() {
                    return com.termux.shared.interact.ShareUtils.getTextStringFromClipboardIfSet(mContext, true);
                }

                @Override public boolean showSheet(@Nullable String programName,
                                                   @NonNull ClipboardReadConsent.Callback callback) {
                    TerminalSheetController sheet = mHost.sheetController();
                    android.widget.LinearLayout body = TerminalSheetViews.body(mContext);
                    TerminalSheetViews.addMenuRow(body, mContext.getString(R.string.clipboard_read_deny),
                        () -> callback.onChoice(ClipboardReadConsent.Choice.DENY));
                    TerminalSheetViews.addMenuRow(body, mContext.getString(R.string.clipboard_read_once),
                        () -> callback.onChoice(ClipboardReadConsent.Choice.ONCE));
                    TerminalSheetViews.addMenuRow(body, mContext.getString(R.string.clipboard_read_session),
                        () -> callback.onChoice(ClipboardReadConsent.Choice.SESSION));
                    if (programName != null)
                        TerminalSheetViews.addMenuRow(body,
                            mContext.getString(R.string.clipboard_read_always, programName),
                            () -> callback.onChoice(ClipboardReadConsent.Choice.ALWAYS));
                    String title = programName != null
                        ? mContext.getString(R.string.clipboard_read_title, programName)
                        : mContext.getString(R.string.clipboard_read_title_unnamed);
                    mSheetOpen = true;
                    boolean shown = sheet.show(title, body, false, null, () -> {
                        mSheetOpen = false;
                        mSheetCard = null;
                        callback.onDismissed();
                    });
                    if (!shown) mSheetOpen = false;
                    else if (mSheetOpen) mSheetCard = sheet.topCard();
                    return shown;
                }

                @Override public void closeSheet() {
                    if (!mSheetOpen) return;
                    mSheetOpen = false;
                    android.view.View card = mSheetCard;
                    mSheetCard = null;
                    mHost.sheetController().dismiss(card);
                }
            }, new ClipboardReadGrants(
                com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(mContext, false)));
        }
        return mClipboardConsent;
    }

    @Override
    public void onBell(@NonNull TerminalSession session) {
        // Marked before the visibility and behaviour gates: the pill is not a sound, and a bell that
        // rang while the launcher was in the background is exactly the one the user needs to find.
        mHost.noteShellAttention(session);
        mSignals.bell(session);
        if (!mHost.isVisible())
            return;
        // Whatever the bell behaviour, ignore included: the tear is the pane's, not a sound.
        TerminalPaneController bellPanes = mHost.paneController();
        if (bellPanes != null) bellPanes.screenEvent(session, PaneScreenEvent.Kind.BELL_TEAR, false);
        raiseAttentionNotice(session);
        switch(mHost.properties().getBellBehaviour()) {
            case TermuxPropertyConstants.IVALUE_BELL_BEHAVIOUR_VIBRATE:
                BellHandler.getInstance(mContext).doBell();
                break;
            case TermuxPropertyConstants.IVALUE_BELL_BEHAVIOUR_BEEP:
                loadBellSoundPool();
                if (mBellSoundPool != null)
                    mBellSoundPool.play(mBellSoundId, 1.f, 1.f, 1, 0, 1.f);
                break;
            case TermuxPropertyConstants.IVALUE_BELL_BEHAVIOUR_IGNORE:
                // Ignore the bell character.
                break;
        }
    }

    /**
     * A terminal notification (OSC 9, OSC 777) is a bell with words: the window is marked the
     * same way, and the message itself is shown as an in-app notice — from any window, since
     * unlike a bell it says something. See {@link ShellSignals#notice}.
     */
    @Override
    public void onNotification(@NonNull TerminalSession session, String title, String body) {
        mSignals.terminalMessage(session, title, body);
    }

    /**
     * A program's own status moved. The window bar is asked to repaint (the host coalesces those
     * into one pass per refresh interval), and a record that needs the user, finished or failed
     * is shown as an in-app notice when its pane is not the one in front.
     */
    @Override
    public void onProgramStatusChanged(@NonNull TerminalSession session,
                                       @NonNull java.util.List<com.termux.terminal.ProgramStatus> raised) {
        mHost.scheduleHeaderRefresh();
        TerminalEmulator current = session.getEmulator();
        if (current != null) mProgramStatusAlerts.retainCurrent(session, current.getProgramStatus());
        if (current != null) mSignals.programStatus(session, raised, current.getProgramStatus());
        if (raised.isEmpty()) return;
        // Done finishes the pane's window (#488: its tick); running again unfinishes it.
        TerminalPaneController panes = mHost.paneController();
        if (panes != null) {
            for (com.termux.terminal.ProgramStatus record : raised) {
                Boolean finished = WindowStateMark.finishedBy(record.state);
                if (finished != null) panes.setPaneFinished(session, finished);
            }
        }
        if (session == mHost.shellInFront()) return;
        long now = android.os.SystemClock.uptimeMillis();
        TerminalEmulator emulator = session.getEmulator();
        for (com.termux.terminal.ProgramStatus record : raised) {
            if (!mProgramStatusAlerts.shouldAlert(session, record, now)) continue;
            String app = emulator == null ? "" : emulator.getProgramStatus().resolvedApp(record);
            String tag = mSignals.sessionTag(session);
            String name = !app.isEmpty() ? app : record.title;
            boolean named = !name.isEmpty();
            if (!named) name = tag == null ? "" : tag;
            String headline;
            switch (record.state) {
                case BLOCKED: headline = mContext.getString(R.string.notice_program_needs_input, name); break;
                case DONE: headline = mContext.getString(R.string.notice_program_done, name); break;
                default: headline = mContext.getString(R.string.notice_program_error, name); break;
            }
            String detail = ProgramStatusLabel.oneLine(record.message, 200);
            if (named && tag != null && !tag.isEmpty()) {
                detail = detail.isEmpty() ? tag : detail + " · " + tag;
            }
            mSignals.statusNotice(session, headline, detail);
        }
    }

    /** OSC 99: the phone's notification shade, through the same path the local API uses. */
    @Override
    public void onKittyNotification(@NonNull TerminalSession session,
                                    @NonNull com.termux.terminal.KittyNotification notification) {
        mSignals.notify(session, notification);
    }

    @Override
    public void onKittyNotificationClose(@NonNull TerminalSession session, @NonNull String id) {
        mSignals.notifyClose(session, id);
    }

    /**
     * A program asked for a mouse pointer shape. Only a mouse or trackpad has a pointer to change;
     * the two touch ways of driving a mouse here draw nothing on screen, so there is nothing else
     * to give the shape to.
     */
    @Override
    public void onPointerShapeChanged(@NonNull TerminalSession session, @Nullable String shape) {
        com.termux.view.TerminalView view = mHost.viewForSession(session);
        if (view != null) view.setRequestedPointerShape(shape);
    }

    /** A tapped notice: to the shell's pane, or to the Terminal when the shell has closed since. */
    private void goToShellOf(@NonNull TerminalSession session) {
        if (mHost.goToShell(session)) return;
        if (session.isRunning()) setCurrentSession(session);
        else mHost.goToWallPage("terminal");
    }

    /**
     * A bell from a shell the user is not looking at gets a notice they can act on: it is drawn in
     * the attention accent, and tapping it goes to that pane or window.
     *
     * <p>Only for shells that are somewhere else. A bell from the pane already on screen needs no
     * signpost — the user is looking straight at it — and a notice for it would fire on every
     * completion beep of whatever they are running.
     */
    private void raiseAttentionNotice(@NonNull TerminalSession session) {
        if (session == mHost.typingShell())
            return;
        String title = toToastTitle(session);
        if (title == null || title.isEmpty())
            return;
        AppNotice.shell(mContext,
            mContext.getString(R.string.notice_shell_wants_attention, title),
            null, R.drawable.ic_rl_bell, true, () -> goToShellOf(session));
    }

    @Override
    public void onColorsChanged(@NonNull TerminalSession changedSession) {
        if (mHost.currentSession() == changedSession)
            updateBackgroundColor();
    }

    /**
     * Load mBellSoundPool
     */
    private synchronized void loadBellSoundPool() {
        if (mBellSoundPool == null) {
            mBellSoundPool = new SoundPool.Builder().setMaxStreams(1).setAudioAttributes(new AudioAttributes.Builder().setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build()).build();
            try {
                mBellSoundId = mBellSoundPool.load(mContext, com.termux.shared.R.raw.bell, 1);
            } catch (Exception e){
                // Catch java.lang.RuntimeException: Unable to resume activity {com.termux/com.termux.app.TermuxActivity}: android.content.res.Resources$NotFoundException: File res/raw/bell.ogg from drawable resource ID
                Logger.logStackTraceWithMessage(LOG_TAG, "Failed to load bell sound pool", e);
            }
        }
    }

    /**
     * Release mBellSoundPool resources
     */
    private synchronized void releaseBellSoundPool() {
        if (mBellSoundPool != null) {
            mBellSoundPool.release();
            mBellSoundPool = null;
        }
    }

    /**
     * Try switching to session.
     */
    public void setCurrentSession(TerminalSession session) {
        if (session == null)
            return;
        mHost.activateSessionInPanes(session);
        updateBackgroundColor();
    }

    /** A new shell the caller asked to keep the current session beside: a tile, the focus staying. */
    public void adoptSessionQuietly(TerminalSession session) {
        if (session != null) mHost.adoptShellQuietly(session);
    }

    public void switchToSession(boolean forward) {
        // Cycle through drawer-visible sessions (tabs), skipping secondary pane shells.
        TerminalHost.Sessions tabs = mHost.sessions();
        int size = tabs.count();
        if (size == 0)
            return;
        TerminalSession reference = mHost.currentSession();
        int index = tabs.indexOf(reference);
        if (index < 0)
            index = 0;
        if (forward) {
            if (++index >= size)
                index = 0;
        } else {
            if (--index < 0)
                index = size - 1;
        }
        setCurrentSession(tabs.at(index));
    }

    public void switchToSession(int index) {
        // Index into the drawer-visible (tab) list.
        TerminalHost.Sessions tabs = mHost.sessions();
        if (index < 0 || index >= tabs.count())
            return;
        setCurrentSession(tabs.at(index));
    }

    /**
     * Prompts for a new name for the focused pane, in the anchored editor.
     *
     * <p>Deliberately not the drawer's row rename: with split panes on a drawer row <i>is</i> a
     * session, so that path renames the session. This one always names the shell, which is what
     * {@code pane.rename_prompt} means in both modes. Returns false when there is no focused pane.
     */
    public boolean promptCurrentPaneRename() {
        if (mHost.typingShell() == null) return false;
        return mHost.beginTerminalRename(TerminalRenameTarget.PANE);
    }

    /**
     * Legacy dialog for the pane name, used only when there is no in-app keyboard for the anchored
     * editor to be typed with.
     */
    @SuppressLint("InflateParams")
    public void promptCurrentPaneRenameDialog() {
        final TerminalSession session = mHost.typingShell();
        if (session == null) return;
        mHost.showTextInputDialog(R.string.title_rename_pane, session.mSessionName,
            R.string.action_rename_session_confirm, text -> {
                renameSession(session, text);
                termuxSessionListNotifyUpdated();
            });
    }

    /**
     * Renames the focused pane without prompting.
     *
     * <p>Seam for the {@code pane.rename} registry action and for a naming backend. An empty name
     * restores the unnamed default, mirroring what an emptied editor does and keeping this
     * symmetric with {@code window.rename} and {@code session.rename}.
     */
    public boolean renameCurrentPaneTo(@Nullable String name) {
        TerminalSession session = mHost.currentSession();
        if (session == null || name == null) return false;
        String trimmed = TerminalNamePolicy.normalizePane(name) == null
            ? "" : TerminalNamePolicy.normalizePane(name);
        renameSession(session, trimmed.isEmpty() ? null : trimmed);
        termuxSessionListNotifyUpdated();
        return true;
    }

    private void renameSession(TerminalSession sessionToRename, String text) {
        if (sessionToRename == null)
            return;
        sessionToRename.mSessionName = text;
        TermuxService service = mHost.service();
        if (service != null) {
            TermuxSession termuxSession = service.getTermuxSessionForTerminalSession(sessionToRename);
            if (termuxSession != null)
                termuxSession.getExecutionCommand().shellName = text;
        }
    }

    public void addNewSession(boolean isFailSafe, String sessionName) {
        TerminalSession currentSession = mHost.currentSession();
        // getCwd() answers with the shell's own OSC 7 report when it has one, so a new pane opens
        // where the user is rather than where /proc last saw the session's process.
        String workingDirectory = currentSession == null
            ? mHost.properties().getDefaultWorkingDirectory()
            : currentSession.getCwd();
        addNewSessionAtWorkingDirectory(workingDirectory, isFailSafe, sessionName);
    }

    /**
     * New session (the key binding, {@code pane.new}): as {@link #addNewSession}.
     */
    public void addNewSessionInPlace(boolean isFailSafe, String sessionName) {
        addNewSession(isFailSafe, sessionName);
    }

    /** Create and select a fresh shell at an explicitly chosen CWD. Used by session cloning. */
    public boolean addNewSessionAtWorkingDirectory(@Nullable String workingDirectory,
                                                   boolean isFailSafe,
                                                   @Nullable String sessionName) {
        TermuxService service = mHost.service();
        if (service == null)
            return false;
        if (service.getTermuxSessionsSize() >= MAX_SESSIONS) {
            // A modal with an OK button interrupts a keyboard-driven flow for something the user
            // can do nothing about mid-dialog. The window and pane paths report this on the notice
            // chip; match them. This branch returns before createShellForCwd, so the same event
            // never produces two presentations.
            mHost.showTerminalNotice(
                mContext.getString(R.string.title_max_terminals_reached) + " — "
                    + mContext.getString(R.string.msg_max_terminals_reached),
                AppNoticeItem.Hold.REFUSAL);
            return false;
        } else {
            if (workingDirectory == null) {
                workingDirectory = mHost.properties().getDefaultWorkingDirectory();
            }
            TermuxSession newTermuxSession = service.createTermuxSession(null, null, null, workingDirectory, isFailSafe, sessionName);
            if (newTermuxSession == null)
                return false;
            TerminalSession newTerminalSession = newTermuxSession.getTerminalSession();
            setCurrentSession(newTerminalSession);
            return true;
        }
    }

    public void setCurrentStoredSession() {
        TerminalSession currentSession = mHost.currentSession();
        if (currentSession != null)
            mHost.preferences().setCurrentSession(currentSession.mHandle);
        else
            mHost.preferences().setCurrentSession(null);
    }

    /**
     * The current session as stored or the last one if that does not exist.
     */
    public TerminalSession getCurrentStoredSessionOrLast() {
        TerminalSession stored = getCurrentStoredSession();
        if (stored != null) {
            // If a stored session is in the list of currently running sessions, then return it
            return stored;
        } else {
            // Else return the last session currently running
            TermuxService service = mHost.service();
            if (service == null)
                return null;
            TermuxSession termuxSession = service.getLastTermuxSession();
            if (termuxSession != null)
                return termuxSession.getTerminalSession();
            else
                return null;
        }
    }

    /** The stored current session if it still runs, else null (no fallback). */
    public TerminalSession getCurrentStoredSession() {
        String sessionHandle = mHost.preferences().getCurrentSession();
        // If no session is stored in shared preferences
        if (sessionHandle == null)
            return null;
        // Check if the session handle found matches one of the currently running sessions
        TermuxService service = mHost.service();
        if (service == null)
            return null;
        return service.getTerminalSessionForHandle(sessionHandle);
    }

    /**
     * Whether the service keeps running once it holds no shell: Home stays on screen after the
     * Terminal's last shell, so the activity must outlive it, and the activity finishes when its
     * service stops. See {@link TerminalHost#staysWhenTerminalEmpty()}.
     */
    public boolean keepsServiceWhenEmpty() {
        return mHost.staysWhenTerminalEmpty();
    }

    /** The service took or released the wake lock, or another pane asked for it. */
    public void onWakeLockChanged() {
        mHost.onWakeLockChanged();
    }

    public void removeFinishedSession(TerminalSession finishedSession) {
        // Return pressed with finished session - remove it.
        TermuxService service = mHost.service();
        if (service == null)
            return;
        // A pane kept after a kill (onSessionFinished) closes the way an exited pane does.
        com.termux.app.terminal.TerminalPaneController panes = mHost.paneController();
        if (shellNeverStarted(finishedSession) && mHost.restartPane(finishedSession, mBash)) {
            mHost.rebuildDrawerSessions();
            termuxSessionListNotifyUpdated();
            return;
        }
        if (panes != null && closeFinishedPane(panes, service, finishedSession)) return;
        int index = service.killTermuxSession(finishedSession);
        int size = service.getTermuxSessionsSize();
        if (size == 0) {
            // The home screen does not close with its last shell: the Terminal is simply empty.
            mHost.rebuildDrawerSessions();
        } else {
            if (index >= size) {
                index = size - 1;
            }
            TermuxSession termuxSession = service.getTermuxSession(index);
            if (termuxSession != null)
                setCurrentSession(termuxSession.getTerminalSession());
        }
    }

    /**
     * Drop a finished shell's pane through the pane controller, its window too when it was the
     * last pane. False, changing nothing, when the controller does not hold the shell.
     */
    private boolean closeFinishedPane(@NonNull com.termux.app.terminal.TerminalPaneController panes,
                                      @NonNull TermuxService service,
                                      @NonNull TerminalSession finishedSession) {
        int result = panes.onSessionFinished(finishedSession);
        if (result == com.termux.app.terminal.TerminalPaneController.FINISHED_PANE) {
            // A pane with siblings closed; its window lives on. Kill the shell, refresh drawer.
            service.killTermuxSession(finishedSession);
            mHost.rebuildDrawerSessions();
            termuxSessionListNotifyUpdated();
            return true;
        }
        if (result == com.termux.app.terminal.TerminalPaneController.FINISHED_WINDOW) {
            // The window's last pane closed; drop the window from its session (and the session
            // if that was its last window), then switch to whatever remains.
            service.killTermuxSession(finishedSession);
            termuxSessionListNotifyUpdated();
            return true;
        }
        // FINISHED_UNKNOWN: shell not tracked by the controller.
        return false;
    }

    /** When the last killed-shell notice was raised, so a burst of kills says it once. */
    private long mLastKilledShellNoticeAt;
    /** Killed-shell notices raised while Home was not on screen, said at the next resume. */
    private List<String> mHeldKilledShellNotices = new ArrayList<>();
    /** Between onResume and onPause: whether a notice raised now can be seen. */
    private boolean mResumed;
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    /** How long after a resume the held notices wait for the return to settle. */
    private static final long KILLED_SHELL_NOTICE_DELAY_MS = 600L;

    private void showKilledShellNotice(@NonNull TerminalSession session) {
        // Ahead of the quiet window: the notice in Settings and the sheets is its own, and the
        // pane stays only for a signal nobody here sent (KilledShellNotice.keepsPane).
        com.termux.app.processlimit.ProcessLimitNotice.get(mContext).onChildKilled(
            com.termux.app.processlimit.ProcessLimitPolicy.isKillSignal(-session.getExitStatus()), false);
        long now = android.os.SystemClock.uptimeMillis();
        if (now - mLastKilledShellNoticeAt < KilledShellNotice.QUIET_MS) return;
        mLastKilledShellNoticeAt = now;
        int signal = -session.getExitStatus();
        String title = toToastTitle(session);
        List<String> texts = new ArrayList<>();
        texts.add(mContext.getString(R.string.msg_shell_killed_by_signal,
            title == null ? mContext.getString(R.string.msg_shell_killed_shell) : title, signal));
        // Its own notice after the first: the pill holds two lines, and the way out is the part
        // that has to be read whole.
        if (KilledShellNotice.mayBePhantomLimit(signal, android.os.Build.VERSION.SDK_INT))
            texts.add(mContext.getString(R.string.msg_shell_killed_phantom_hint));
        mHeldKilledShellNotices = texts;
        if (mResumed) sayHeldKilledShellNotices();
    }

    public void termuxSessionListNotifyUpdated() {
        mHost.notifySessionListUpdated();
    }

    String toToastTitle(TerminalSession session) {
        TermuxService service = mHost.service();
        if (service == null)
            return null;
        return ShellTag.of(service, session, mHost.sessions().nameOf(session));
    }

    public void checkForFontAndColors() {
        applyTerminalColors();
        mFonts.apply(mHost.paneViews(), false);
    }

    /** Builds the palette from what these panes stand on: see {@link TerminalPalette}. */
    public void applyTerminalColors() {
        TerminalPalette.shared().apply(mWearer);
    }

    /**
     * {@link #applyTerminalColors} only if something it depends on moved. For resume, configuration
     * changes, wallpaper-colour callbacks and the measured ground settling, which fire either way.
     */
    public void refreshMaterialTerminalColorsIfNeeded() {
        // Cheap and on every door here, the settled ground included: each window's text follows
        // what it stands on whether or not the palette is rebuilt.
        if (mHost.preferences() != null) holdPaneTextToFloor();
        TerminalPalette.shared().refresh(mWearer);
    }

    /** The configured font on one pane. */
    public void applyFontToView(com.termux.view.TerminalView view) {
        mFonts.apply(view);
    }

    /** These panes, to the palette. */
    private final TerminalPalette.Wearer mWearer = new TerminalPalette.Wearer() {
        @NonNull @Override public Context context() {
            return mContext;
        }

        @Nullable @Override public com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences() {
            return mHost.preferences();
        }

        @Override public int textGround() {
            return mHost.terminalTextGround();
        }

        @Override public boolean isLauncher() {
            return true;
        }

        @Override public boolean isVisible() {
            return mHost.isVisible();
        }

        @Override public void onPaletteChanged() {
            for (com.termux.view.TerminalView view : mHost.paneViews()) view.invalidate();
            holdPaneTextToFloor();
            updateBackgroundColor();
        }
    };

    /** Holds every pane's text to its contrast floor on what its window shows now. */
    private void holdPaneTextToFloor() {
        double floor = TerminalPalette.contrastFloor(mHost.preferences());
        // Panes held to pale ink wear it whatever the backdrop voted: the floor never darkens it
        // (round 6: near-black text over a bright wallpaper).
        boolean heldPale = mHost.terminalInkHeldPale();
        for (com.termux.view.TerminalView view : mHost.paneViews()) {
            if (view == null) continue;
            view.setContrastFloor(floor);
            view.setContrastHeldPale(heldPale);
        }
        TerminalPaneController panes = mHost.paneController();
        if (panes != null) panes.layGroundsAgain();
    }

    /** What the text stands on is moving (a wallpaper, a Look, an Opacity drag): follow it once it rests. */
    public void onTerminalTextGroundMoving() {
        mUiHandler.removeCallbacks(mGroundSettledRunnable);
        mUiHandler.postDelayed(mGroundSettledRunnable, GROUND_SETTLE_MS);
    }

    private void onTerminalTextGroundSettled() {
        android.os.Trace.beginSection("Terminal.groundSettled");
        try {
            if (mHost.isHostAlive()) refreshMaterialTerminalColorsIfNeeded();
        } finally {
            android.os.Trace.endSection();
        }
    }

    /**
     * Push the "Clipboard Cleanup" preference into every live session's emulator, the same way
     * {@link TerminalPalette} pushes a palette change: an emulator has no preferences
     * access of its own, and a toggle should not need its shell reopened to take effect. Called
     * for a newly shown session and again on the settings-return refresh.
     */
    public void applyClipboardCleanupPreference() {
        boolean clipboardCleanup = mHost.preferences() == null
            || mHost.preferences().isClipboardCleanupEnabled();
        TermuxService service = mHost.service();
        if (service != null) {
            for (TermuxSession termuxSession : service.getTermuxSessions()) {
                TerminalSession session = termuxSession.getTerminalSession();
                if (session != null && session.getEmulator() != null) {
                    session.getEmulator().setClipboardCleanupEnabled(clipboardCleanup);
                }
            }
            return;
        }
        TerminalSession session = mHost.currentSession();
        if (session != null && session.getEmulator() != null) {
            session.getEmulator().setClipboardCleanupEnabled(clipboardCleanup);
        }
    }

    public void updateBackgroundColor() {
        mHost.updateWindowBackgroundForCurrentSession();
    }
}
