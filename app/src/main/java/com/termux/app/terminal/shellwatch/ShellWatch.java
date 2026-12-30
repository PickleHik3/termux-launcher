package com.termux.app.terminal.shellwatch;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.AgentScreenRules;
import com.termux.app.terminal.AgentStatus;
import com.termux.app.terminal.AgentStatusTracker;
import com.termux.app.terminal.PaneAttention;
import com.termux.app.terminal.WindowStateMark;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * What every shell on the desktop tells the launcher, read in one place: whether it works, asks
 * for the user or finished, which agent runs in it, and what program has the terminal.
 *
 * <p>The desktop hands Shell watch its live shells and the one on screen ({@link Source}). The
 * terminal hands it each shell's output, bell, agent report and program report; each of those
 * answers false for a shell that is not the desktop's, which the caller then handles as before.
 * Shell watch keeps the rules and runs its own timers ({@link Ticker}): a quiet command is judged
 * when it is due, an output burst comes down when it decays, and the foreground is read every
 * {@link #POLL_MS} while the launcher is started ({@link #start}, {@link #stop}).
 *
 * <p>A shell's mark (the bell, a question on screen, a blocked agent, a progress error, a finish)
 * is set and cleared here only. The shell on screen never takes one, and coming on screen clears
 * what it had. {@link Listener#marksChanged} says when a mark moved; {@link Listener#shellsChanged}
 * says a look happened, so what shows titles and programs can read again.
 *
 * <p>Main thread only, as the terminal's callbacks and the scheduler are.
 */
public final class ShellWatch {

    /** One shell, read when Shell watch looks at it. */
    public interface Shell {
        int pid();

        /** Uptime of the user's last input to the shell; 0 when there was none. */
        long lastInputMs();

        @Nullable String title();

        /** Whether a full-screen program holds the alternate screen. */
        boolean fullScreen();

        /** Whether a program's progress report is in the error state. */
        boolean progressError();

        /** The whole screen as text, or null when unreadable. Read once per quiet spell. */
        @Nullable String screen();

        /** The bottom rows the agent rules read, or null when unreadable. */
        @Nullable String screenTail();
    }

    /** The desktop's live shells, and the one the user is looking at. */
    public interface Source {
        @NonNull List<Shell> shells();

        /** The shell on screen: the launcher in front and its window focused; 0 for none. */
        int onScreenPid();
    }

    /** What has the terminal in each shell, read from the system off the main thread. */
    public interface Foreground {
        @Nullable WindowForegroundResolver.ForegroundInfo get(int pid);

        /** Asks for a new reading. {@link ShellWatch#onForegroundRead} follows when it changed. */
        void refresh(@NonNull List<Integer> pids, long nowMs);
    }

    /** The clock and the scheduler the timers run on. */
    public interface Ticker {
        long nowMs();

        void post(@NonNull Runnable task, long delayMs);

        void cancel(@NonNull Runnable task);
    }

    public interface Listener {
        /** A shell's mark changed, or what {@link #waiting} says of it: redraw the marks and the rims. */
        void marksChanged();

        /** A look happened: redraw what shows a shell's title or program. */
        void shellsChanged();
    }

    /** Output is gathered into one look this long after it. */
    static final long LOOK_DELAY_MS = 250L;
    /** How often the foreground is read while the launcher is started. */
    static final long POLL_MS = 2000L;
    /** The user's own typing echoes back: output this soon after input is not work. */
    static final long INPUT_GRACE_MS = ShellActivityTracker.INPUT_ECHO_MS;
    /** A timer due now still waits this long, and every timer this much past its due time. */
    private static final long MIN_WAIT_MS = 50L;
    private static final long WAIT_SLACK_MS = 20L;

    @NonNull private final Source mSource;
    @NonNull private final Foreground mForeground;
    @NonNull private final Ticker mTicker;
    @NonNull private final Listener mListener;

    private final ShellActivityTracker mActivity = new ShellActivityTracker();
    private final ShellPhaseTracker mPhases = new ShellPhaseTracker();
    private final AgentStatusTracker mAgents = new AgentStatusTracker();
    private final PaneAttention mMarks = new PaneAttention();

    /** The shells the source listed at the last look; a miss asks the source again. */
    private final Set<Integer> mOwned = new HashSet<>();
    /**
     * Shells asked about since the last look that are not the desktop's (a Home float's), so their
     * output, which arrives on every screen update, does not list the desktop's shells each time.
     */
    private final Set<Integer> mNotOwned = new HashSet<>();

    /** The agents that wait, as the listener last knew them: with a question or done. */
    private final Map<Integer, Boolean> mWaits = new HashMap<>();

    private final Runnable mLook = this::look;
    private final Runnable mWake = this::look;
    private final Runnable mPoll = this::poll;
    private boolean mLookPending;
    private boolean mMarksMoved;
    private boolean mStarted;
    private boolean mPolling;

    public ShellWatch(@NonNull Source source, @NonNull Foreground foreground,
                      @NonNull Ticker ticker, @NonNull Listener listener) {
        mSource = source;
        mForeground = foreground;
        mTicker = ticker;
        mListener = listener;
        mMarks.setListener(paneId -> mMarksMoved = true);
    }

    // ---- what the terminal tells ----------------------------------------------------------------

    /** Output from {@code pid}: it counts toward work, and a look follows shortly. */
    public boolean output(int pid, long lastInputMs) {
        if (!owns(pid)) return false;
        long now = mTicker.nowMs();
        mActivity.noteActivity(pid, now, lastInputMs);
        mActivity.pruneBefore(now - 4 * ShellActivityTracker.DECAY_MS);
        lookSoon();
        return true;
    }

    /** {@code pid} rang the bell, or a message rang it: it asks for the user unless on screen. */
    public boolean bell(int pid) {
        if (!owns(pid)) return false;
        raise(pid, PaneAttention.Cause.BELL, true, mSource.onScreenPid());
        flushMarks();
        return true;
    }

    /** The agent in {@code pid} reported its state itself; a null state takes the report back. */
    public boolean agentReport(int pid, @Nullable String agent, @Nullable AgentStatus.State state) {
        if (!owns(pid)) return false;
        if (mAgents.report(pid, agent, state, mTicker.nowMs())) {
            raise(pid, PaneAttention.Cause.BLOCKED, state == AgentStatus.State.BLOCKED,
                mSource.onScreenPid());
            flushMarks();
            mListener.shellsChanged();
            // The phase reads the report on the next look, as it reads output.
            lookSoon();
        }
        return true;
    }

    /** A program in {@code pid} reported itself done (true), or running again (false). */
    public boolean programReported(int pid, boolean finished) {
        if (!owns(pid)) return false;
        finish(pid, finished, mSource.onScreenPid());
        flushMarks();
        return true;
    }

    // ---- what the desktop tells -----------------------------------------------------------------

    /** Something a shell shows may have moved (a title): look again shortly. */
    public void lookSoon() {
        if (mLookPending) return;
        mLookPending = true;
        mTicker.post(mLook, LOOK_DELAY_MS);
    }

    /**
     * The shell on screen may have changed (focus moved, the launcher came to the front): what it
     * asked for and a finish are acknowledged at once. Cheap, so the desktop may say it after every
     * render; the shells themselves are read at the next look.
     */
    public void onScreenChanged() {
        int onScreen = mSource.onScreenPid();
        if (owns(onScreen)) {
            mPhases.markSeen(onScreen);
            mMarks.clear(onScreen);
        }
        flushMarks();
    }

    /** A new foreground reading arrived. */
    public void onForegroundRead() {
        look();
    }

    /** The launcher is started: read the foreground every {@link #POLL_MS}. */
    public void start() {
        if (mStarted) return;
        mStarted = true;
        poll();
    }

    /** The launcher stopped: no more foreground reads until {@link #start}. */
    public void stop() {
        mStarted = false;
        mPolling = false;
        mTicker.cancel(mPoll);
    }

    // ---- what it answers ------------------------------------------------------------------------

    /** {@code pid}'s mark: asks for the user, finished, or none. */
    @NonNull
    public WindowStateMark mark(int pid) {
        return mMarks.mark(pid);
    }

    /** An agent that has something for the user. */
    public static final class Waiting {
        /** As {@link AgentStatus#agent}. */
        @NonNull public final String agent;
        /** It asks; else it is done. */
        public final boolean asks;

        Waiting(@NonNull String agent, boolean asks) {
            this.agent = agent;
            this.asks = asks;
        }
    }

    /**
     * What the agent in {@code pid} waits with, while its shell has a mark; null for no agent. A bell
     * alone does not say which: one that rang it at the end of its turn is done.
     */
    @Nullable
    public Waiting waiting(int pid) {
        AgentStatus status = mAgents.get(pid);
        if (status == null || status.state == AgentStatus.State.WORKING || mMarks.mark(pid) == WindowStateMark.NONE) return null;
        return new Waiting(status.agent, status.state == AgentStatus.State.BLOCKED
            || mPhases.phaseOf(pid) == ShellPhaseTracker.Phase.ATTENTION);
    }

    /** What has the terminal in {@code pid}, as last read; null before the first reading. */
    @Nullable
    public WindowForegroundResolver.ForegroundInfo foreground(int pid) {
        return mForeground.get(pid);
    }

    /** Whether {@code pid} is one of the desktop's shells. */
    public boolean owns(int pid) {
        if (pid <= 0) return false;
        if (mOwned.contains(pid)) return true;
        if (mNotOwned.contains(pid)) return false;
        remember(mSource.shells());
        if (mOwned.contains(pid)) return true;
        mNotOwned.add(pid);
        return false;
    }

    // ---- the look -------------------------------------------------------------------------------

    private void look() {
        mLookPending = false;
        mTicker.cancel(mLook);
        long now = mTicker.nowMs();
        List<Shell> shells = mSource.shells();
        mNotOwned.clear();
        remember(shells);
        mPhases.retain(mOwned);
        mAgents.retain(mOwned);
        mMarks.retain(mOwned);
        int onScreen = mSource.onScreenPid();
        if (mOwned.contains(onScreen)) {
            mPhases.markSeen(onScreen);
            mMarks.clear(onScreen);
        }
        for (Shell shell : shells) observe(shell, onScreen, now);
        wakeWhenDue(now);
        if (mStarted && !mPolling && !shells.isEmpty()) poll();
        flushMarks();
        mListener.shellsChanged();
    }

    private void observe(@NonNull Shell shell, int onScreen, long now) {
        int pid = shell.pid();
        if (pid <= 0) return;
        WindowForegroundResolver.ForegroundInfo info = mForeground.get(pid);
        AgentStatus.State agent = observeAgent(shell, info, now);
        raise(pid, PaneAttention.Cause.BLOCKED, agent == AgentStatus.State.BLOCKED, onScreen);
        raise(pid, PaneAttention.Cause.PROGRESS_ERROR, shell.progressError(), onScreen);
        ShellPhaseTracker.Phase phase = mPhases.observe(pid, now, working(shell, info, now),
            info != null, info != null && info.idle,
            // An agent's own picker or viewer looks like a question to the general cues and is
            // not one. Every other screen of an agent still goes through them, for the prompts
            // its own rules do not know.
            () -> !onAgentsOwnPicker(shell) && ShellAttentionCues.looksLikeQuestion(shell.screen()),
            pid == onScreen);
        Boolean finished = WindowStateMark.finishedBy(phase);
        if (finished != null) finish(pid, finished, onScreen);
        Boolean asks = WindowStateMark.asksBy(phase);
        if (asks != null) raise(pid, PaneAttention.Cause.QUESTION, asks, onScreen);
    }

    /**
     * Whether the shell's command works right now. An agent that said so itself, by hook or by
     * title, answers for its own shell: output is a poor proxy for an agent's turn. Every other
     * shell is judged by {@link ShellWorkingPolicy}.
     */
    private boolean working(@NonNull Shell shell, @Nullable WindowForegroundResolver.ForegroundInfo info,
                            long now) {
        int pid = shell.pid();
        AgentStatus status = mAgents.get(pid);
        if (status != null && (status.source == AgentStatus.Source.TITLE
            || status.source == AgentStatus.Source.HOOK)) {
            return status.state == AgentStatus.State.WORKING;
        }
        return ShellWorkingPolicy.isWorking(now, shell.lastInputMs(), INPUT_GRACE_MS, info,
            shell.fullScreen(), mActivity.isWorking(pid, now));
    }

    private boolean onAgentsOwnPicker(@NonNull Shell shell) {
        AgentStatus status = mAgents.get(shell.pid());
        // The lines the cues read, not the bottom rows the agent rules read: a picker drawn in
        // a pane that is not yet full has blank rows under it.
        String screen = shell.screen();
        return status != null && screen != null && AgentScreenRules.holds(status.agent,
            ShellAttentionCues.tail(screen, ShellAttentionCues.TAIL_LINES));
    }

    /** The agent reading for one shell, from its foreground and (when due) its screen. */
    @Nullable
    private AgentStatus.State observeAgent(@NonNull Shell shell,
                                           @Nullable WindowForegroundResolver.ForegroundInfo info,
                                           long now) {
        int pid = shell.pid();
        String agent = info == null || info.idle ? null
            : AgentStatus.kindFor(info.processName, info.command);
        // An unreadable foreground is not evidence the agent left: a hooked shell keeps its state.
        if (agent == null && info == null && mAgents.isHooked(pid)) {
            AgentStatus held = mAgents.get(pid);
            return held == null ? null : held.state;
        }
        mAgents.observe(pid, agent, shell.title(),
            info != null && info.isWorkingAsOf(now, shell.lastInputMs()), shell::screenTail, now);
        AgentStatus status = mAgents.get(pid);
        return status == null ? null : status.state;
    }

    // ---- marks ----------------------------------------------------------------------------------

    /** Raises or drops one cause. The shell on screen is not asking, so raising it is ignored. */
    private void raise(int pid, @NonNull PaneAttention.Cause cause, boolean on, int onScreen) {
        if (on && pid == onScreen) return;
        mMarks.set(pid, cause, on);
    }

    /** Finishes the shell or takes the finish back. The shell on screen has nothing to report. */
    private void finish(int pid, boolean on, int onScreen) {
        if (on && pid == onScreen) return;
        mMarks.setFinished(pid, on);
    }

    private void flushMarks() {
        // A bell raises the mark at once; what the agent rang it for is read after.
        for (int pid : mOwned) {
            Waiting now = waiting(pid);
            Boolean asks = now == null ? null : now.asks;
            if (!Objects.equals(asks, asks == null ? mWaits.remove(pid) : mWaits.put(pid, asks))) mMarksMoved = true;
        }
        // A shell that closed waits no more.
        if (mWaits.keySet().retainAll(mOwned)) mMarksMoved = true;
        if (!mMarksMoved) return;
        mMarksMoved = false;
        mListener.marksChanged();
    }

    // ---- timers ---------------------------------------------------------------------------------

    /** One wake at the soonest moment a quiet command is judged or an output burst comes down. */
    private void wakeWhenDue(long now) {
        mTicker.cancel(mWake);
        long due = soonest(mPhases.nextJudgementMs(now), mActivity.nextExpiryMs(now));
        if (due < 0L) return;
        mTicker.post(mWake, Math.max(MIN_WAIT_MS, due - now) + WAIT_SLACK_MS);
    }

    private static long soonest(long a, long b) {
        if (a < 0L) return b;
        if (b < 0L) return a;
        return Math.min(a, b);
    }

    private void poll() {
        mTicker.cancel(mPoll);
        if (!mStarted) return;
        List<Integer> pids = new ArrayList<>();
        for (Shell shell : mSource.shells()) ResolverPids.add(pids, shell.pid());
        // One that waits was closed: nothing else may come of that.
        if (!pids.containsAll(mWaits.keySet())) lookSoon();
        mPolling = !pids.isEmpty();
        if (!mPolling) return;
        mForeground.refresh(pids, mTicker.nowMs());
        mTicker.post(mPoll, POLL_MS);
    }

    /**
     * The source's shells as the ones owned. A look forgets the shells not owned too (one may have
     * joined since); a miss in {@link #owns} keeps them, so callers asking about other shells in
     * turn do not each list the desktop again.
     */
    private void remember(@NonNull List<Shell> shells) {
        mOwned.clear();
        for (Shell shell : shells) {
            if (shell.pid() > 0) mOwned.add(shell.pid());
        }
    }
}
