package com.termux.app.terminal;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import com.termux.R;
import com.termux.app.notice.AppNotice;
import com.termux.app.notice.AppNoticeItem;
import com.termux.app.terminal.rename.TerminalRenameTarget;
import com.termux.shared.termux.shell.TermuxShellManager;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.shared.termux.terminal.TermuxTerminalSessionClientBase;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TerminalContrastLevel;
import com.termux.app.TermuxService;
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants;
import com.termux.shared.termux.terminal.io.BellHandler;
import com.termux.shared.logger.Logger;
import com.termux.app.theme.LauncherSchemeTheme;
import com.termux.app.theme.LauncherThemeTokens;
import com.termux.app.theme.SchemeColors;
import com.termux.app.theme.templates.PaletteSet;
import com.termux.app.theme.templates.ThemeTemplates;
import com.termux.terminal.KittyClipboard;
import com.termux.terminal.TerminalColorScheme;
import com.termux.terminal.TerminalColors;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TerminalSessionClient;
import com.termux.terminal.TextStyle;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * The {@link TerminalSessionClient} implementation that may require an {@link Activity} for its
 * interface methods, which it reaches through {@link TerminalHost} rather than through the activity
 * itself.
 */
public class TermuxTerminalSessionActivityClient extends TermuxTerminalSessionClientBase {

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
    /**
     * Sessions whose screen moved while the terminal place was off the wall, so no redraw was
     * posted for them. One entry per pane; each is drawn exactly once when the terminal can be
     * seen again, whatever the shell printed in the meantime.
     */
    private final java.util.Set<TerminalSession> mDeferredScreenUpdateSessions = new java.util.HashSet<>();
    /** Scratch for {@link #paneCanBeSeen}, so the on-screen test allocates nothing per burst. */
    private final android.graphics.Rect mPaneVisibleRect = new android.graphics.Rect();
    private boolean mForegroundRefreshPending;
    private int mLastMaterialTerminalPaletteSignature;

    /**
     * The palette moved with no service bound, so the shells it keeps still wear the old one. For
     * the process, as the palette is: a window rebuilt before it is bound leaves this to the next.
     */
    private static boolean sSessionsOweColors;
    /** The ink the live palette wears, so the next build keeps it near the crossover. */
    @Nullable private com.termux.app.chrome.ChromeInk.Polarity mTerminalInkPolarity;
    /**
     * How long the measured ground has to stay put before the palette is asked to follow it. A
     * keyboard slide or a split re-dresses each pane in turn, and the band's mean moves with each;
     * one rebuild after they settle, not one per pane.
     */
    private static final long GROUND_SETTLE_MS = 150L;
    private final Runnable mGroundSettledRunnable = this::onTerminalTextGroundSettled;
    /**
     * {@link #schemeSignature} at the last non-dynamic apply: the contrast level, the
     * colors.properties stamp and the ground. {@code Long.MIN_VALUE} while the wallpaper palette
     * is on, so turning it off always reloads the scheme.
     */
    private long mLastSchemeSignature = Long.MIN_VALUE;
    @NonNull private String mLastFontErrorSummary = "";
    /** The resolved faces, so a new pane does not re-read and re-scan the font config. */
    private final TerminalFontMemo mFontMemo = new TerminalFontMemo();
    /** The faces each pane wears, so that a pane is handed a font only when it changed. */
    private final java.util.Map<com.termux.view.TerminalView, TerminalFontLoader.Faces> mWornFaces =
        new java.util.WeakHashMap<>();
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
        this.mSignals = new ShellSignals(context, host, new ShellSignals.Notices() {
            @Override @Nullable public String describe(@NonNull TerminalSession session) {
                return toToastTitle(session);
            }

            @Override public void bringToFront(@NonNull TerminalSession session) {
                goToShellOf(session);
            }
        });
        this.mClipboard = TerminalClipboard.create(context, mSignals);
        this.mForegroundTerminalRefreshRunnable = () -> {
            mForegroundRefreshPending = false;
            if (!mHost.isVisible()) return;
            if (mHost.currentSession() != null) {
                mHost.focusedView().onScreenUpdated();
            }
        };
    }

    /**
     * Should be called when onCreate() is called
     */
    public void onCreate() {
        // The pane band's measured ground can move inside a draw; the palette follows it from a
        // post, once it has settled, and only when the move changes what the signature sees.
        mHost.setTerminalTextGroundListener(this::onTerminalTextGroundMoving);
        // Until a pane is sampled, the text stands on the ground the last run measured, and keeps
        // the ink it wore there: the first palette of a launch is then the one the first sample
        // confirms, not one it flips.
        if (mTerminalInkPolarity == null)
            mTerminalInkPolarity = MaterialTerminalColorScheme.lastGroundPolarity(mContext);
        mHost.seedTerminalTextGround(MaterialTerminalColorScheme.lastGroundColor(mContext));
        // Set terminal fonts and colors
        checkForFontAndColors();
    }

    /** The running shells are at hand: they take a palette that was built before they were. */
    public void onServiceConnected() {
        if (!sSessionsOweColors) return;
        sSessionsOweColors = false;
        resetAllSessionColors();
        for (com.termux.view.TerminalView view : mHost.paneViews())
            view.invalidate();
    }

    /**
     * Should be called when onStart() is called
     */
    public void onStart() {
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
        mDeferredScreenUpdateSessions.clear();
        mForegroundRefreshPending = false;
        mUiHandler.removeCallbacks(mForegroundTerminalRefreshRunnable);
        unwatchLazyMode();
    }

    private void watchLazyMode() {
        unwatchLazyMode();
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences = mHost.preferences();
        android.content.SharedPreferences store = preferences == null ? null : preferences.getSharedPreferences();
        if (store == null) return;
        com.termux.shared.settings.preferences.PreferenceDraft.listen(store, mLazyModeListener);
        mLazyModeStore = store;
    }

    private void unwatchLazyMode() {
        if (mLazyModeStore != null) com.termux.shared.settings.preferences.PreferenceDraft.unlisten(mLazyModeStore, mLazyModeListener);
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
        applyTerminalColors();
        applyTerminalFonts(true);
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
        // A shell printing into a terminal that is a whole place away — the wall rests on Widgets
        // or on the Display — is asking for a repaint of pixels nobody can see. Idle on the Home
        // place that was a re-render per output burst, sixteen times a second, each one a full
        // TerminalView.onDraw with its URL scan behind it. Remember the pane instead and draw it
        // once when the terminal comes back; everything above this line — the activity's notion of
        // shell activity, the emulator, the scrollback, titles and bells — is untouched.
        if (!mHost.isTerminalPlaceOnScreen() && !paneCanBeSeen(changedView)) {
            mDeferredScreenUpdateSessions.add(changedSession);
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
        // The wall left for another place between the post and this frame: hand the pane to
        // the deferred set rather than drawing it, so the one redraw happens on return.
        if (!mHost.isTerminalPlaceOnScreen() && !paneCanBeSeen(view)) {
            mDeferredScreenUpdateSessions.add(changedSession);
            view.noteScreenMissed();
            return;
        }
        drawScreen(view);
    }

    /**
     * The terminal place can be seen again — the wall moved, committed to the terminal, or came to
     * rest on it. Every pane whose screen changed while it was away is drawn once, here and not on
     * a post: a slide towards the terminal must not show a frame of stale text on the way in.
     *
     * <p>Called for any wall movement, so it has to be free when nothing was deferred, which it is:
     * an empty set and a return.
     */
    public void onTerminalPlaceMayBeVisible() {
        if (mDeferredScreenUpdateSessions.isEmpty())
            return;
        if (!mHost.isVisible())
            return;
        android.os.Trace.beginSection("Terminal.placeMayBeVisible");
        try {
            // Taken and emptied before a single pane is drawn, so a redraw that lands us back
            // here — an accessibility event, a listener — finds nothing owed rather than the same
            // list again.
            java.util.List<TerminalSession> deferred =
                new ArrayList<>(mDeferredScreenUpdateSessions);
            mDeferredScreenUpdateSessions.clear();
            for (TerminalSession session : deferred) {
                com.termux.view.TerminalView view = mHost.viewForSession(session);
                // Coming into sight it may have drawn itself already.
                if (view != null && view.isScreenMissed())
                    drawScreen(view);
            }
        } finally {
            android.os.Trace.endSection();
        }
    }

    /**
     * Whether this pane really has pixels on screen, asked of the view hierarchy rather than of the
     * wall's own record of which place it rests on.
     *
     * <p>The wall's page is bookkeeping and can disagree with what the user is looking at; when it
     * does, believing it strands the terminal, because output is then filed for a redraw that only
     * the next wall movement delivers — the screen sits frozen until something jogs it, and a
     * keyboard opening is what people find. So the wall may only withhold a redraw for a pane the
     * hierarchy also says is not showing. Off on another place the two agree, the pane is clipped
     * away, and the saved repaints are saved exactly as before.
     */
    @VisibleForTesting
    boolean paneCanBeSeen(@NonNull com.termux.view.TerminalView view) {
        return view.isShown() && view.getGlobalVisibleRect(mPaneVisibleRect);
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
        mHost.scheduleWindowBarRefresh();
        termuxSessionListNotifyUpdated();
    }

    @Override
    public void onSessionFinished(@NonNull TerminalSession finishedSession) {
        // Ahead of everything below: a session that held the in-app keyboard down for a program
        // running in it (tlstore-ui's `keyboard.hide --hold`) must not leave it stuck down just
        // because the shell exited instead of asking nicely with `keyboard.show`.
        TerminalActionDispatcher.getInstance().onSessionFinished(finishedSession);
        mProgramStatusAlerts.forget(finishedSession);
        mSignals.sessionFinished(finishedSession);
        if (mClipboardConsent != null) mClipboardConsent.onSessionFinished(finishedSession);
        // Before anything below drops its pane: the host reads its status and whether it is the
        // shell on screen.
        mHost.onShellFinished(finishedSession);
        // Nothing to paint for a shell that has ended, and no reason to hold it here until the
        // wall next moves.
        mDeferredScreenUpdateSessions.remove(finishedSession);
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
            panes.screenEvent(finishedSession, PaneScreenEvent.Kind.DEATH_SNOW);
            showKilledShellNotice(finishedSession);
            mHost.scheduleWindowBarRefresh();
            mHost.rebuildDrawerSessions();
            termuxSessionListNotifyUpdated();
            return;
        }
        // The pane plays its closing event before it goes: off for a close someone asked for while
        // the shell ran, snow for a shell that ended on its own. The pane stays for the event's
        // length, then goes as it would have at once; without an event it goes at once.
        if (inWindow) {
            PaneScreenEvent.Kind closing = finishedSession.isFinishRequested()
                ? PaneScreenEvent.Kind.POWER_OFF : PaneScreenEvent.Kind.DEATH_SNOW;
            if (panes.screenEvent(finishedSession, closing)
                && panes.postOnHost(() -> finishedSessionAfterHold(finishedSession),
                    closing.durationMs))
                return;
        }
        removeFinishedPaneOrSession(service, finishedSession);
    }

    /**
     * The rest of {@link #onSessionFinished} once a closing event has played: the host and the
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
        if (mHost.isVisible() && finishedSession != mHost.currentSession()) {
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
        if (!mHost.isVisible())
            return;
        com.termux.view.TerminalView view = mHost.focusedView();
        if (view != null && view.mEmulator != null)
            mClipboard.paste(view.mEmulator);
    }

    /**
     * A picture the in-app keyboard's paste offers in place of the clipboard (a fresh screenshot),
     * into the focused pane while the launcher is on screen; saved and pasted like a clipboard one.
     */
    public void pasteContentIntoFocused(@NonNull Uri uri, @NonNull String mime) {
        if (!mHost.isVisible())
            return;
        com.termux.view.TerminalView view = mHost.focusedView();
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

                @Override public boolean isTerminalShowing() {
                    return mHost.isVisible() && mHost.isTerminalShowing();
                }

                @Nullable @Override public Object frontSession() {
                    return mHost.currentSession();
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
        if (bellPanes != null) bellPanes.screenEvent(session, PaneScreenEvent.Kind.BELL_TEAR);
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
        mHost.scheduleWindowBarRefresh();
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
        boolean inFront = mHost.isVisible() && mHost.isTerminalShowing()
            && session == mHost.currentSession();
        if (inFront) return;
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
        if (session == mHost.currentSession())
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

    @Override
    public void onTerminalCursorStateChange(boolean enabled) {
        // A program running in a hidden pane (a TUI spinner, an agent) can toggle the cursor twice a
        // second, and each toggle used to log and stop/restart the blinker. While the activity is not
        // visible there is nothing to blink and the blinker is already stopped (TermuxTerminalViewClient
        // .onStop), and onStart starts it again from the emulator's current cursor state.
        if (!shouldApplyCursorStateChange(mHost.isVisible())) return;
        // If cursor is to enabled now, then start cursor blinking if blinking is enabled
        // otherwise stop cursor blinking
        mHost.focusedView().setTerminalCursorBlinkerState(enabled, false);
    }

    /** Whether a cursor show/hide from the emulator should touch the blinker: only while the activity is visible. */
    static boolean shouldApplyCursorStateChange(boolean activityVisible) {
        return activityVisible;
    }

    @Override
    public void setTerminalShellPid(@NonNull TerminalSession terminalSession, int pid) {
        TermuxService service = mHost.service();
        if (service == null)
            return;
        TermuxSession termuxSession = service.getTermuxSessionForTerminalSession(terminalSession);
        if (termuxSession != null)
            termuxSession.getExecutionCommand().mPid = pid;
    }

    /**
     * Should be called when onResetTerminalSession() is called
     */
    public void onResetTerminalSession() {
        // Ensure blinker starts again after reset if cursor blinking was disabled before reset like
        // with "tput civis" which would have called onTerminalCursorStateChange()
        mHost.focusedView().setTerminalCursorBlinkerState(true, true);
    }

    @Override
    public boolean prefersGhosttyEngine() {
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences = mHost.preferences();
        return preferences != null
            && com.termux.terminal.TerminalEngine.isGhosttyPreference(preferences.getTerminalEngine());
    }

    @Override
    public Integer getTerminalCursorStyle() {
        return mHost.properties().getTerminalCursorStyle();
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
        // Which way the session list was walked, for the vertical arrival: sessions move on the
        // other axis from windows, so the animation itself says which switch just happened.
        // Session travel is a session-list boundary crossing, judged on session numbers, NOT on
        // drawer indices: the drawer keys off the focused pane's shell, which is absent from the
        // tab list whenever a secondary split pane holds focus — every switch made from such a
        // pane used to silently skip its animation.
        int fromNumber = mHost.sessions().currentNumber();
        int toNumber = mHost.sessions().numberOf(session);
        boolean travelled = fromNumber > 0 && toNumber > 0 && fromNumber != toNumber;
        // A brand-new shell is appended to the session list, so — niri's language — it arrives
        // the same way "next session" does: the old session is carried off and the new one
        // scrolls in from beyond the end of the list.
        boolean created = fromNumber > 0 && toNumber <= 0;
        // Captured before the pane tree is swapped so the arrival has an outgoing half to slide
        // away.
        if (travelled || created)
            mHost.captureTerminalDeparture();
        // Route through the split-pane model: shows the session's tab (primary + optional
        // secondary pane) and focuses the pane displaying this session.
        if (mHost.activateSessionInPanes(session)) {
            if (travelled)
                mHost.animateSessionArrival(toNumber >= fromNumber ? 1 : -1);
            else if (created)
                mHost.animateSessionLifecycleArrival(1);
            // No "[1] fish in ~" chip here any more: the action hint already narrates the switch,
            // and two stacked notices for one keypress read as noise. The indicator view stays for
            // notices that carry real news — an exited session, a refused split.
        }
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
        TerminalSession reference = tabs.currentTabPrimary();
        if (reference == null)
            reference = mHost.currentSession();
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
        if (mHost.currentSession() == null) return false;
        return mHost.beginTerminalRename(TerminalRenameTarget.PANE);
    }

    /**
     * Legacy dialog for the pane name, used only when there is no in-app keyboard for the anchored
     * editor to be typed with.
     */
    @SuppressLint("InflateParams")
    public void promptCurrentPaneRenameDialog() {
        final TerminalSession session = mHost.currentSession();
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
        final int indexOfSession = service.getIndexOfSession(session);
        if (indexOfSession < 0)
            return null;
        // Number by the launcher's tmux-style session, not by raw shell count: every pane and
        // window is its own service shell, so the service index kept flashing "[3]" for what the
        // user sees as their second session.
        int sessionNumber = mHost.sessions().numberOf(session);
        if (sessionNumber < 1) sessionNumber = indexOfSession + 1;
        StringBuilder toastTitle = new StringBuilder("[" + sessionNumber + "]");
        String sessionName = mHost.sessions().nameOf(session);
        if (TextUtils.isEmpty(sessionName)) sessionName = session.mSessionName;
        if (!TextUtils.isEmpty(sessionName)) {
            toastTitle.append(" ").append(sessionName);
        }
        String title = session.getTitle();
        if (!TextUtils.isEmpty(title)) {
            // Space to "[${NR}] or newline after session name:
            toastTitle.append(TextUtils.isEmpty(sessionName) ? " " : "\n");
            toastTitle.append(title);
        }
        return toastTitle.toString();
    }

    public void checkForFontAndColors() {
        applyTerminalColors();
        applyTerminalFonts(false);
    }

    /**
     * Rebuild the terminal palette and hand it to every session.
     *
     * <p>Split from the font half because a wallpaper change has no business re-reading font config
     * from disk and rebuilding typefaces, which is what the combined path did on every refresh.
     */
    public void applyTerminalColors() {
        int[] worn = TerminalColors.COLOR_SCHEME.mDefaultColors.clone();
        try {
            boolean dynamic = mHost.preferences() != null
                && mHost.preferences().isTerminalDynamicColorsEnabled();
            final Properties props;
            if (dynamic) {
                TerminalContrastLevel level =
                    com.termux.app.chrome.LegibilityLevel.terminalContrast(mHost.preferences());
                // What the text stands on: the palette's own background while the terminal is
                // opaque, the measured glass ground while it is translucent.
                int ground = mHost.terminalTextGround();
                // The pane band's own verdict, when it has one: the ground is its worst end for
                // that ink, and judging the ink again there flips it (see decidedInk).
                com.termux.app.chrome.ChromeInk.Polarity band = mHost.terminalBandPolarity();
                com.termux.app.chrome.ChromeInk.Polarity leaning = decidedInk(band, ground);
                // The glass floors are on while the panes are evened out, set before the build.
                MaterialTerminalColorScheme.setGlassFloors(true);
                props = MaterialTerminalColorScheme.create(mContext, level, ground, leaning,
                    inkIsDecided(band));
                mTerminalInkPolarity = MaterialTerminalColorScheme.polarityOf(props);
                MaterialTerminalColorScheme.rememberGround(mContext, ground, mTerminalInkPolarity);
                mLastMaterialTerminalPaletteSignature = MaterialTerminalColorScheme.signature(
                    mContext, level, ground, leaning, inkIsDecided(band));
                mLastSchemeSignature = Long.MIN_VALUE;
                // The active roles are built here, on the main thread, from the activity's theme, so
                // the files describe the same palette the terminal just took. The dark and light
                // halves, which only the files and templates use, are derived on the writer thread
                // off forced-mode contexts that only it touches, so the templates can dress a tool
                // for the mode the phone is not in without costing this thread two theme builds.
                ThemeTemplates.exportPaletteAndRunPassAsync(mContext,
                    MaterialTerminalColorScheme.paletteSetSource(mContext, level, props));
            } else {
                Properties loaded = new Properties();
                mLastMaterialTerminalPaletteSignature = 0;
                File colorsFile = TermuxConstants.TERMUX_COLOR_PROPERTIES_FILE;
                if (colorsFile.isFile()) {
                    try (InputStream in = new FileInputStream(colorsFile)) {
                        loaded.load(in);
                    }
                }
                // The Contrast row moves a fixed scheme too: its foreground and ANSI colours, on
                // the same ground the wallpaper palette is measured against. Default is the scheme
                // as loaded.
                TerminalContrastLevel level =
                    com.termux.app.chrome.LegibilityLevel.terminalContrast(mHost.preferences());
                // The ground is this scheme's own background over the wallpaper: worn first, so it
                // is not measured on the colours being replaced.
                TerminalColors.COLOR_SCHEME.updateWith(colorKeysOnly(loaded));
                int ground = mHost.terminalTextGround();
                props = SchemeContrast.apply(loaded, ground, level);
                // With or without a custom theme: rewrite the material-colors files from the scheme
                // so shells do not keep the old wallpaper palette.
                exportSchemeColorFiles(props);
            }
            TerminalColors.COLOR_SCHEME.updateWith(colorKeysOnly(props));
            // Signed on the ground these colours give, which is what the next refresh reads.
            if (!dynamic) mLastSchemeSignature = schemeSignature(
                com.termux.app.chrome.LegibilityLevel.terminalContrast(mHost.preferences()),
                mHost.terminalTextGround());
            // A new activity takes its palette before it is bound to the shells of the last one.
            sSessionsOweColors = mHost.service() == null && (sSessionsOweColors
                || !java.util.Arrays.equals(worn, TerminalColors.COLOR_SCHEME.mDefaultColors));
            resetAllSessionColors();
            // A reset repaints nothing by itself: the emulator's onColorsChanged only reaches the
            // window background. Every other door here (resume, a configuration change, a return
            // from Settings) redraws the window anyway; the Appearance editor's Legibility does
            // not, so without this the panes kept the old palette on screen until their next
            // output. The row cache sees the palette move and re-records each row.
            for (com.termux.view.TerminalView view : mHost.paneViews())
                view.invalidate();
            applyTextBackdropToPanes();
            updateBackgroundColor();
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Error in applyTerminalColors()", e);
        }
    }

    /**
     * Export the scheme-derived roles to {@code material-colors.properties} / {@code .sh}.
     *
     * <p>The wallpaper path already writes those files, and the bundled fish, tmux and Neovim
     * configs read them — so a scheme that only reached the terminal left every one of those
     * consumers describing a palette the user had just replaced. Same file, same key names, one
     * source of truth whichever way the colours were chosen.
     */
    private void exportSchemeColorFiles(@NonNull Properties terminalProps) {
        // Unlike the wallpaper export, every input here is a file and some arithmetic — no theme
        // attributes, no resources — so the whole thing including the derivation runs on the writer
        // thread rather than costing the activity two stats and a palette build during onCreate.
        final Properties snapshot = new Properties();
        snapshot.putAll(terminalProps);
        ThemeTemplates.exportPaletteAndRunPassAsync(mContext, () -> {
            Properties exported = schemeExport(LauncherSchemeTheme.tokens(), snapshot);
            // One palette, and honestly so: a scheme file is a scheme file whatever the phone's
            // night setting says, so there is no second mode to derive and no mode file to write.
            return PaletteSet.of(exported);
        });
    }

    /**
     * The exported role file for a terminal wearing {@code terminalProps}, with the colours those
     * leave out filled in the way the terminal fills them. Without a scheme ({@code tokens} null)
     * the terminal is on Termux's default colours, so the roles come from those: leaving the files
     * alone would keep describing the wallpaper palette just turned off.
     */
    @NonNull
    @VisibleForTesting
    static Properties schemeExport(@Nullable LinkedHashMap<String, Integer> tokens,
                                   @NonNull Properties terminalProps) {
        Properties terminal = colorKeysOnly(terminalProps);
        TerminalColorScheme resolved = new TerminalColorScheme();
        resolved.updateWith(terminal);
        int[] colors = resolved.mDefaultColors;
        terminal.setProperty("background", SchemeColors.hex(colors[TextStyle.COLOR_INDEX_BACKGROUND]));
        terminal.setProperty("foreground", SchemeColors.hex(colors[TextStyle.COLOR_INDEX_FOREGROUND]));
        terminal.setProperty("cursor", SchemeColors.hex(colors[TextStyle.COLOR_INDEX_CURSOR]));
        for (int i = 0; i < 16; i++) terminal.setProperty("color" + i, SchemeColors.hex(colors[i]));

        if (tokens == null) tokens = LauncherThemeTokens.derive(SchemeColors.from(terminal));
        Properties exported = LauncherSchemeTheme.exportProperties(tokens);
        exported.setProperty("background", exported.getProperty("surface"));
        exported.setProperty("on_background", exported.getProperty("on_surface"));
        for (String key : terminal.stringPropertyNames()) {
            exported.setProperty("terminal_" + key, terminal.getProperty(key));
        }
        MaterialTerminalColorScheme.addDerivedKeys(exported);
        return exported;
    }

    /**
     * The terminal palette inside an exported role file: the {@code terminal_}-prefixed keys, with
     * the prefix taken off and everything that is not a palette key dropped.
     *
     * <p>The export also carries noctalia's aliases — {@code terminal_normal_black} and friends,
     * and {@code terminal_selection_bg} — which are descriptions of the palette rather than slots in
     * it. {@code TerminalColorScheme.updateWith()} throws on the first of those, mid-iteration, so
     * they are dropped here rather than half applied there.
     */
    @NonNull
    @VisibleForTesting
    static Properties terminalColorsOf(@NonNull Properties exported) {
        Properties terminal = new Properties();
        String prefix = "terminal_";
        for (String key : exported.stringPropertyNames()) {
            if (!key.startsWith(prefix)) continue;
            String name = key.substring(prefix.length());
            if (isTerminalColorKey(name)) terminal.setProperty(name, exported.getProperty(key));
        }
        return terminal;
    }

    /**
     * The colour entries of {@code props}, with everything else dropped and logged.
     *
     * <p>{@code TerminalColorScheme.updateWith()} throws on the first key or colour it cannot read, and it
     * throws while iterating an unordered map — so one stray line in a hand-written
     * {@code colors.properties} does not merely get ignored, it leaves the palette partially applied
     * and skips the session reset and the background update that follow. Filtering here keeps a bad
     * line cosmetic.
     */
    @VisibleForTesting
    static Properties colorKeysOnly(@NonNull Properties props) {
        Properties filtered = new Properties();
        for (String key : props.stringPropertyNames()) {
            String value = props.getProperty(key).trim();
            if (isTerminalColorKey(key) && TerminalColors.parse(value) != 0) {
                filtered.setProperty(key, value);
            } else {
                Logger.logWarn(LOG_TAG, "Ignoring terminal palette property '" + key + "': '" + value + "'");
            }
        }
        return filtered;
    }

    private static boolean isTerminalColorKey(@NonNull String key) {
        switch (key) {
            case "foreground":
            case "background":
            case "cursor":
                return true;
            default:
                break;
        }
        if (!key.startsWith("color")) return false;
        String index = key.substring("color".length());
        if (index.isEmpty()) return false;
        for (int i = 0; i < index.length(); i++) {
            if (!Character.isDigit(index.charAt(i))) return false;
        }
        return index.length() <= 3 && Integer.parseInt(index) < TextStyle.NUM_INDEXED_COLORS;
    }

    /**
     * Apply the configured faces to every pane that has a renderer and wears others. A new font
     * makes a pane a new renderer, and this runs on every change of pane.
     *
     * @param reload load the faces afresh, for a config edit or a return from Settings
     */
    private void applyTerminalFonts(boolean reload) {
        try {
            TerminalFontMemo.Entry loaded = reload ? mFontMemo.reload() : mFontMemo.current();
            TerminalFontConfig.Result config = loaded.config;
            TerminalFontLoader.Faces faces = loaded.faces;
            reportFontErrors(faces.errors);
            for (com.termux.view.TerminalView v : mHost.paneViews()) {
                if (v.isFontInitialized() && mWornFaces.get(v) != faces) wear(v, faces);
            }
            // kitty.conf's cursor_trail* directives are read from the same file, at the same time.
            if (mHost.paneController() != null)
                mHost.paneController().applyCursorTrailKittyConfig(config);
            mHost.requestFlushDockGeometryUpdate();
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Error in applyTerminalFonts()", e);
        }
    }

    /** Apply the configured terminal font (nerd-font typeface) to a single pane view. */
    public void applyFontToView(com.termux.view.TerminalView view) {
        if (view == null || !view.isFontInitialized())
            return;
        try {
            TerminalFontLoader.Faces faces = mFontMemo.current().faces;
            for (String error : faces.errors) Logger.logError(LOG_TAG, "Font config: " + error);
            wear(view, faces);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Error in applyFontToView()", e);
        }
    }

    private void wear(@NonNull com.termux.view.TerminalView view,
                      @NonNull TerminalFontLoader.Faces faces) {
        view.setTypeface(faces.regular, faces.bold, faces.italic, faces.boldItalic,
            faces.symbolMaps, faces.ligaturePolicy, faces.fontFeatures,
            faces.fontVariations, faces.fontMetricsAdjustments,
            faces.boxDrawingPolicy, fallbackTypefaces(faces), faces.symbolExpansion);
        mWornFaces.put(view, faces);
    }

    /**
     * The {@code fallback_font} chain in config order, as the renderer's array form. The app's own
     * symbols face comes last, so a prompt's icons show in a font that has none.
     */
    private android.graphics.Typeface[] fallbackTypefaces(@NonNull TerminalFontLoader.Faces faces) {
        java.util.List<android.graphics.Typeface> chain = new java.util.ArrayList<>(faces.fallbackFonts);
        android.graphics.Typeface symbols =
            com.termux.shared.termux.font.NerdFontSpans.typeface(mContext);
        if (symbols != null) chain.add(symbols);
        return chain.toArray(new android.graphics.Typeface[0]);
    }

    private void reportFontErrors(@NonNull java.util.List<String> errors) {
        String summary = android.text.TextUtils.join("\n", errors);
        if (summary.equals(mLastFontErrorSummary)) return;
        mLastFontErrorSummary = summary;
        if (errors.isEmpty()) return;
        for (String error : errors) Logger.logError(LOG_TAG, "Font config: " + error);
        mHost.showToast(mContext.getResources().getQuantityString(
            R.plurals.terminal_font_config_errors, errors.size(), errors.size()), true);
    }

    private static long colorsFileStamp() {
        File f = TermuxConstants.TERMUX_COLOR_PROPERTIES_FILE;
        if (!f.isFile()) return -1L;
        return f.lastModified() * 31L + f.length();
    }

    /**
     * What a fixed scheme's palette depends on: the colors.properties stamp, the contrast level
     * and, away from Default, the ground's tone bucket (the same buckets the wallpaper palette's
     * signature uses), so a ground that merely wobbles does not rebuild it.
     */
    @VisibleForTesting
    static long schemeSignature(@NonNull TerminalContrastLevel level, int ground) {
        long groundKey = level == TerminalContrastLevel.DEFAULT ? 0L
            : android.graphics.Color.alpha(ground) == 0 ? -1L
            : 1L + MaterialTerminalColorScheme.groundToneBucket(ground);
        return ((colorsFileStamp() * 31L) + level.ordinal()) * 31L + groundKey;
    }

    /**
     * Rebuild the palette only if the Material roles, the contrast level or the ground the text
     * stands on actually moved. This is the path for resume, configuration changes, wallpaper-colour
     * callbacks and the pane band's measured ground settling: they fire whether or not
     * anything changed, and the work behind them is a full HCT palette build, a recolour and repaint of
     * every session, and two file writes that open shells watch.
     */
    public void refreshMaterialTerminalColorsIfNeeded() {
        if (mHost.preferences() == null) return;
        // Cheap and on every door here, the settled ground included: the panes' text floor
        // follows the measured backdrop whether or not the palette is rebuilt.
        applyTextBackdropToPanes();
        if (!mHost.preferences().isTerminalDynamicColorsEnabled()) {
            // A fixed scheme is re-read and re-contrasted only when the file, the level or (away
            // from Default) the ground moved.
            long signature = schemeSignature(
                com.termux.app.chrome.LegibilityLevel.terminalContrast(mHost.preferences()),
                mHost.terminalTextGround());
            if (signature != mLastSchemeSignature) applyTerminalColors();
            return;
        }
        int ground = mHost.terminalTextGround();
        com.termux.app.chrome.ChromeInk.Polarity band = mHost.terminalBandPolarity();
        int signature = MaterialTerminalColorScheme.signature(mContext,
            com.termux.app.chrome.LegibilityLevel.terminalContrast(mHost.preferences()),
            ground, decidedInk(band, ground), inkIsDecided(band));
        if (signature == mLastMaterialTerminalPaletteSignature) return;
        applyTerminalColors();
    }

    /**
     * The ink the palette is built with on {@code ground}: the pane band's verdict ({@code band})
     * when it has one, else the leaning the glass gives ({@link #inkLeaning}). The band weighs
     * both inks against every pane's shortfall and hands the palette its worst end for the ink it
     * chose; asked again on that end alone, the palette sent the ink to the other side, the band
     * then re-measured for that ink and moved the worst end with it, and on a wallpaper neither
     * ink reads at the level's target the two flipped each other on every pass (Harder, the
     * screen recording of 2026-10-29). The signature asks here too, so a verdict that moves
     * rebuilds the palette and one that stands leaves it alone.
     */
    @Nullable
    private com.termux.app.chrome.ChromeInk.Polarity decidedInk(
            @Nullable com.termux.app.chrome.ChromeInk.Polarity band, int ground) {
        com.termux.app.chrome.ChromeInk.Polarity decided = band != null ? band : inkLeaning(ground);
        return TerminalSurfacePolicy.trmxWindowInk(isNightTheme(), decided);
    }

    /**
     * Whether {@link #decidedInk} is a verdict the palette takes as it is: the band's, or the
     * dark theme's windows ({@link TerminalSurfacePolicy#trmxWindowInk}), which the
     * ground must not weigh over again.
     */
    private boolean inkIsDecided(@Nullable com.termux.app.chrome.ChromeInk.Polarity band) {
        return band != null || isNightTheme();
    }

    /** Whether the activity wears its dark theme (the app's night mode, pinned or the system's). */
    private boolean isNightTheme() {
        return (mContext.getResources().getConfiguration().uiMode
            & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
            == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    /**
     * The ink the palette is built leaning to on {@code ground}: the glass's, not the theme's
     * ({@link TerminalSurfacePolicy#inkLeaning}). The build and the signature both ask here, so an
     * opacity that crosses the line rebuilds the palette, and one that does not leaves it alone.
     */
    @Nullable
    private com.termux.app.chrome.ChromeInk.Polarity inkLeaning(int ground) {
        int opacity = mHost.preferences() != null
            ? mHost.preferences().getTerminalBackgroundOpacity() : 100;
        return TerminalSurfacePolicy.inkLeaning(android.graphics.Color.alpha(ground) != 0,
            opacity, mTerminalInkPolarity);
    }

    /**
     * Hand every pane what its default-background text really stands on, so the renderer holds it
     * to its contrast floor there ({@code TerminalRenderer#setContrastBackdrop}). A pane re-records
     * its rows only when the backdrop moved past {@code ContrastFloor.BACKDROP_TOLERANCE}.
     */
    private void applyTextBackdropToPanes() {
        int backdrop = mHost.terminalTextSurface();
        double floor = terminalContrastFloor(mHost.preferences());
        // Panes held to pale ink wear it whatever the backdrop voted: the floor never darkens it
        // (round 6: near-black text over a bright wallpaper).
        boolean heldPale = mHost.terminalInkHeldPale();
        for (com.termux.view.TerminalView view : mHost.paneViews()) {
            if (view == null) continue;
            view.setContrastBackdrop(backdrop);
            view.setContrastFloor(floor);
            view.setContrastHeldPale(heldPale);
        }
    }

    /**
     * The contrast the user's Terminal contrast level asks normal text to hold: Softer 3:1,
     * Default 4.5:1, Harder 7:1, with wallpaper colours or a fixed scheme alike
     * ({@link SchemeContrast} moves a fixed scheme to the same targets).
     */
    public static double terminalContrastFloor(
            @Nullable com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences) {
        if (preferences == null && !com.termux.app.chrome.AndroidReading.highContrastText())
            return com.termux.view.ContrastFloor.TEXT;
        return com.termux.app.chrome.LegibilityLevel.terminalContrast(preferences).bodyTarget;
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
     * Reload the palette in every live session.
     *
     * <p>Through {@code resetColorsToScheme} rather than {@code mColors.reset()} directly: that is
     * the emulator's own door, and it repaints and then reports the flip to a program that asked for
     * mode 2031 ({@code CSI ?997;1|2 n}). The report is per class change — see
     * {@code TerminalEmulator.notifyColorPreferenceIfChanged}, which keeps {@code mLastReportedDark}
     * and returns without writing when the new background is the same dark-or-light as the last one
     * reported — so the activity's own recreate reaching here after the background refresh already
     * pushed the same palette is a repaint and nothing more, not a second ping.
     */
    private void resetAllSessionColors() {
        TermuxService service = mHost.service();
        if (service != null) {
            for (TermuxSession termuxSession : service.getTermuxSessions()) {
                TerminalSession session = termuxSession.getTerminalSession();
                if (session != null && session.getEmulator() != null) {
                    session.getEmulator().resetColorsToScheme();
                }
            }
            return;
        }
        TerminalSession session = mHost.currentSession();
        if (session != null && session.getEmulator() != null) {
            session.getEmulator().resetColorsToScheme();
        }
    }

    /**
     * Push an exported palette into every live session with no activity in sight.
     *
     * <p>The background day/night refresh (D2) has no session client and no service binding of its
     * own — it is the application object reacting to a configuration change while the activity is
     * merely stopped. The sessions are still there though, in the shell manager the service keeps
     * them in, and a shell whose colours moved has to be told: without this the terminal kept the
     * palette the wallpaper wore before the flip until the user reopened the launcher, however
     * fresh the exported files beside it were.
     *
     * <p>Must run on the main thread: the session list is the one an activity's adapter observes.
     */
    public static void pushExportedPaletteToLiveSessions(@NonNull Properties exported) {
        Properties terminal = terminalColorsOf(exported);
        if (terminal.isEmpty()) return;
        TerminalColors.COLOR_SCHEME.updateWith(terminal);
        TermuxShellManager shellManager = TermuxShellManager.getShellManager();
        if (shellManager == null) return;
        // Copied: a session that dies while its colours are being reset must not take the loop with
        // it, and this list is only ever mutated on this thread.
        for (TermuxSession termuxSession : new ArrayList<>(shellManager.mTermuxSessions)) {
            if (termuxSession == null) continue;
            TerminalSession session = termuxSession.getTerminalSession();
            if (session != null && session.getEmulator() != null) {
                session.getEmulator().resetColorsToScheme();
            }
        }
    }

    /**
     * Push the "Clipboard Cleanup" preference into every live session's emulator, the same way
     * {@link #resetAllSessionColors()} pushes a palette change: an emulator has no preferences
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
