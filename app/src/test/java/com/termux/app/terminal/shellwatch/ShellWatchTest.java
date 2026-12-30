package com.termux.app.terminal.shellwatch;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.AgentStatus;
import com.termux.app.terminal.WindowStateMark;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Shell watch through its interface: shells in, marks out, on a clock the test steps. */
public class ShellWatchTest {

    private static final int PID = 41;

    // ---- fakes ----------------------------------------------------------------------------------

    private static final class FakeShell implements ShellWatch.Shell {
        final int pid;
        String screen = "$ make\n";
        /** The bottom rows when they differ from the screen's text; null to use the screen. */
        String screenTail;
        boolean progressError;

        FakeShell(int pid) {
            this.pid = pid;
        }

        @Override public int pid() { return pid; }
        @Override public long lastInputMs() { return 0L; }
        @Nullable @Override public String title() { return "make"; }
        @Override public boolean fullScreen() { return false; }
        @Override public boolean progressError() { return progressError; }
        @Nullable @Override public String screen() { return screen; }
        @Nullable @Override public String screenTail() { return screenTail == null ? screen : screenTail; }
    }

    private static final class FakeSource implements ShellWatch.Source {
        final List<ShellWatch.Shell> shells = new ArrayList<>();
        int onScreen;
        int listed;

        @NonNull @Override public List<ShellWatch.Shell> shells() {
            listed++;
            return new ArrayList<>(shells);
        }
        @Override public int onScreenPid() { return onScreen; }
    }

    private static final class FakeForeground implements ShellWatch.Foreground {
        final Map<Integer, WindowForegroundResolver.ForegroundInfo> readings = new HashMap<>();
        final List<List<Integer>> asked = new ArrayList<>();

        @Nullable @Override public WindowForegroundResolver.ForegroundInfo get(int pid) {
            return readings.get(pid);
        }

        @Override public void refresh(@NonNull List<Integer> pids, long nowMs) {
            asked.add(new ArrayList<>(pids));
        }
    }

    /** A clock the test steps; a task runs when the clock passes its due time. */
    private static final class FakeTicker implements ShellWatch.Ticker {
        private static final class Task {
            final Runnable runnable;
            final long dueMs;

            Task(Runnable runnable, long dueMs) {
                this.runnable = runnable;
                this.dueMs = dueMs;
            }
        }

        long now = 1_000L;
        final List<Task> tasks = new ArrayList<>();

        @Override public long nowMs() { return now; }

        @Override public void post(@NonNull Runnable task, long delayMs) {
            tasks.add(new Task(task, now + delayMs));
        }

        @Override public void cancel(@NonNull Runnable task) {
            for (Iterator<Task> it = tasks.iterator(); it.hasNext(); ) {
                if (it.next().runnable == task) it.remove();
            }
        }

        void advance(long ms) {
            long until = now + ms;
            while (true) {
                Task next = null;
                for (Task task : tasks) {
                    if (task.dueMs <= until && (next == null || task.dueMs < next.dueMs)) next = task;
                }
                if (next == null) break;
                tasks.remove(next);
                now = Math.max(now, next.dueMs);
                next.runnable.run();
            }
            now = until;
        }
    }

    private final FakeSource source = new FakeSource();
    private final FakeForeground foreground = new FakeForeground();
    private final FakeTicker ticker = new FakeTicker();
    private int marksChanged;
    private int shellsChanged;
    private final ShellWatch watch = new ShellWatch(source, foreground, ticker,
        new ShellWatch.Listener() {
            @Override public void marksChanged() { marksChanged++; }
            @Override public void shellsChanged() { shellsChanged++; }
        });
    private final FakeShell shell = new FakeShell(PID);

    {
        source.shells.add(shell);
    }

    /** Steady output for {@code ms}, as a build writing its log does. */
    private void workFor(long ms) {
        for (long t = 0; t < ms; t += 100L) {
            watch.output(PID, 0L);
            ticker.advance(100L);
        }
    }

    // ---- tests ----------------------------------------------------------------------------------

    @Test
    public void aCommandThatWorksThenGoesQuietUnseenIsFinished() {
        workFor(3_000L);
        int before = marksChanged;

        ticker.advance(ShellPhaseTracker.QUIET_MS + ShellActivityTracker.DECAY_MS + 500L);

        assertEquals(WindowStateMark.FINISHED, watch.mark(PID));
        assertTrue("the desktop is told to redraw", marksChanged > before);
    }

    @Test
    public void aCommandThatStopsOnAQuestionAsks() {
        shell.screen = "Overwrite existing file? [y/N]\n";
        workFor(3_000L);

        ticker.advance(ShellPhaseTracker.QUIET_MS + ShellActivityTracker.DECAY_MS + 500L);

        assertEquals(WindowStateMark.ATTENTION, watch.mark(PID));
    }

    @Test
    public void comingOnScreenClearsTheQuestionAndTheFinish() {
        shell.screen = "Continue? [y/N]\n";
        workFor(3_000L);
        ticker.advance(ShellPhaseTracker.QUIET_MS + ShellActivityTracker.DECAY_MS + 500L);
        assertEquals(WindowStateMark.ATTENTION, watch.mark(PID));

        source.onScreen = PID;
        watch.onScreenChanged();

        assertEquals(WindowStateMark.NONE, watch.mark(PID));
    }

    @Test
    public void aCommandOnScreenLeavesNoMark() {
        source.onScreen = PID;
        workFor(3_000L);

        ticker.advance(ShellPhaseTracker.QUIET_MS + ShellActivityTracker.DECAY_MS + 500L);

        assertEquals(WindowStateMark.NONE, watch.mark(PID));
    }

    @Test
    public void anAgentAtRestIsNotWorkingWhileItsScreenStillMoves() {
        // A background shell under an idle agent keeps writing: its own report outranks output.
        watch.agentReport(PID, AgentStatus.AGENT_CLAUDE, AgentStatus.State.IDLE);
        workFor(3_000L);

        ticker.advance(ShellPhaseTracker.QUIET_MS + ShellActivityTracker.DECAY_MS + 500L);

        assertEquals(WindowStateMark.NONE, watch.mark(PID));
    }

    @Test
    public void anAgentThatSaysItWorksFinishesWhenItSaysIdle() {
        watch.agentReport(PID, AgentStatus.AGENT_CLAUDE, AgentStatus.State.WORKING);
        // Its spinner redraws while it works.
        workFor(3_000L);
        watch.agentReport(PID, AgentStatus.AGENT_CLAUDE, AgentStatus.State.IDLE);

        ticker.advance(ShellPhaseTracker.QUIET_MS + ShellActivityTracker.DECAY_MS + 500L);

        assertEquals(WindowStateMark.FINISHED, watch.mark(PID));
    }

    @Test
    public void aBlockedAgentAsksUntilItGoesOn() {
        watch.agentReport(PID, AgentStatus.AGENT_CLAUDE, AgentStatus.State.BLOCKED);
        assertEquals(WindowStateMark.ATTENTION, watch.mark(PID));

        watch.agentReport(PID, AgentStatus.AGENT_CLAUDE, AgentStatus.State.WORKING);
        assertEquals(WindowStateMark.NONE, watch.mark(PID));
    }

    @Test
    public void anAgentWaitsWithAQuestionOrDoneUntilItIsSeen() {
        assertEquals(null, watch.waiting(PID));
        watch.agentReport(PID, AgentStatus.AGENT_CLAUDE, AgentStatus.State.BLOCKED);
        assertTrue(watch.waiting(PID).asks);
        assertEquals(AgentStatus.AGENT_CLAUDE, watch.waiting(PID).agent);
        watch.agentReport(PID, AgentStatus.AGENT_CLAUDE, AgentStatus.State.WORKING);
        assertEquals(null, watch.waiting(PID));
        workFor(3_000L);
        watch.agentReport(PID, AgentStatus.AGENT_CLAUDE, AgentStatus.State.IDLE);
        ticker.advance(ShellPhaseTracker.QUIET_MS + ShellActivityTracker.DECAY_MS + 500L);
        assertFalse(watch.waiting(PID).asks);
        source.onScreen = PID;
        watch.onScreenChanged();
        assertEquals(null, watch.waiting(PID));
    }

    @Test
    public void whatAnAgentRangItsBellForIsToldWhenItIsRead() {
        watch.agentReport(PID, AgentStatus.AGENT_CLAUDE, AgentStatus.State.WORKING);
        watch.bell(PID);
        assertEquals("it still works, for all that is known", null, watch.waiting(PID));
        int before = marksChanged;
        watch.agentReport(PID, AgentStatus.AGENT_CLAUDE, AgentStatus.State.BLOCKED);
        assertTrue(watch.waiting(PID).asks);
        assertTrue("the mark is the same, what it stands for is not", marksChanged > before);
        before = marksChanged;
        ticker.advance(ShellWatch.LOOK_DELAY_MS + 100L);
        assertEquals("told once", before, marksChanged);
        watch.agentReport(PID, AgentStatus.AGENT_CLAUDE, AgentStatus.State.WORKING);
        assertEquals(null, watch.waiting(PID));
        assertTrue("answered in its own terminal", marksChanged > before);
    }

    @Test
    public void anAgentWhoseShellClosedWaitsNoMore() {
        watch.start();
        watch.agentReport(PID, AgentStatus.AGENT_CLAUDE, AgentStatus.State.BLOCKED);
        ticker.advance(ShellWatch.LOOK_DELAY_MS + 100L);
        int before = marksChanged;
        source.shells.clear();
        ticker.advance(ShellWatch.POLL_MS + ShellWatch.LOOK_DELAY_MS + 100L);
        assertEquals(null, watch.waiting(PID));
        assertTrue(marksChanged > before);
    }

    /** Claude Code 2.1's model picker, as it stood on the phone: a highlighted numbered row. */
    private static final String CLAUDE_MODEL_PICKER = "  Select model\n"
        + "  Your pick is the default for new sessions. For other models, use --model.\n\n"
        + "    1. Default (recommended)  Use the default model\n"
        + "  \u276F 2. Opus \u2714                 Best for everyday, complex tasks\n"
        + "    3. Fable                  Most capable\n\n"
        + "  s to use this session only \u00B7 Enter to save \u00B7 Esc to cancel\n";

    private void foregroundIs(String program) {
        foreground.readings.put(PID, new WindowForegroundResolver.ForegroundInfo(false, PID + 1,
            program, null, java.util.Collections.singletonList(program), 0d, ticker.now));
    }

    @Test
    public void anAgentsPickerIsNotAQuestion() {
        foregroundIs("claude");
        shell.screen = CLAUDE_MODEL_PICKER;
        workFor(3_000L);

        ticker.advance(ShellPhaseTracker.QUIET_MS + ShellActivityTracker.DECAY_MS + 500L);

        assertFalse(watch.mark(PID) == WindowStateMark.ATTENTION);
    }

    @Test
    public void anAgentsPickerAboveBlankRowsIsNotAQuestion() {
        // A fresh session: the picker is drawn under the banner and the pane is not full, so
        // the bottom rows the agent rules read are mostly blank and miss the picker's header.
        foregroundIs("claude");
        shell.screen = "~/project $ claude\n Claude Code\n\n" + CLAUDE_MODEL_PICKER
            + "\n\n\n\n\n\n\n\n\n\n\n";
        shell.screenTail = "  s to use this session only \u00B7 Enter to save \u00B7 Esc to cancel\n"
            + "\n\n\n\n\n\n\n\n\n\n\n";
        workFor(3_000L);

        ticker.advance(ShellPhaseTracker.QUIET_MS + ShellActivityTracker.DECAY_MS + 500L);

        assertFalse(watch.mark(PID) == WindowStateMark.ATTENTION);
    }

    @Test
    public void anAgentsUnknownPromptStillAsks() {
        // Gemini's rules end in "anything else is resting": a prompt they do not know must still ask.
        foregroundIs("gemini");
        shell.screen = "Apply this change?\n\u276F 1. Yes\n  2. No\n";
        workFor(3_000L);

        ticker.advance(ShellPhaseTracker.QUIET_MS + ShellActivityTracker.DECAY_MS + 500L);

        assertEquals(WindowStateMark.ATTENTION, watch.mark(PID));
    }

    @Test
    public void theSameScreenUnderAnotherProgramStillAsks() {
        foregroundIs("fzf");
        shell.screen = CLAUDE_MODEL_PICKER;
        workFor(3_000L);

        ticker.advance(ShellPhaseTracker.QUIET_MS + ShellActivityTracker.DECAY_MS + 500L);

        assertEquals(WindowStateMark.ATTENTION, watch.mark(PID));
    }

    @Test
    public void aBellOffScreenAsksUntilSeen() {
        assertTrue(watch.bell(PID));
        assertEquals(WindowStateMark.ATTENTION, watch.mark(PID));
        ticker.advance(10_000L);
        assertEquals(WindowStateMark.ATTENTION, watch.mark(PID));

        source.onScreen = PID;
        watch.onScreenChanged();

        assertEquals(WindowStateMark.NONE, watch.mark(PID));
    }

    @Test
    public void aBellOnScreenLeavesNoMark() {
        source.onScreen = PID;

        watch.bell(PID);

        assertEquals(WindowStateMark.NONE, watch.mark(PID));
    }

    @Test
    public void aProgramThatReportsDoneIsFinishedAndRunningAgainTakesItBack() {
        watch.programReported(PID, true);
        assertEquals(WindowStateMark.FINISHED, watch.mark(PID));

        watch.programReported(PID, false);
        assertEquals(WindowStateMark.NONE, watch.mark(PID));
    }

    @Test
    public void aProgressErrorAsks() {
        shell.progressError = true;
        watch.lookSoon();
        ticker.advance(ShellWatch.LOOK_DELAY_MS);

        assertEquals(WindowStateMark.ATTENTION, watch.mark(PID));
    }

    @Test
    public void aShellThatLeavesTheSourceLeavesNoMark() {
        watch.bell(PID);
        source.shells.clear();

        watch.lookSoon();
        ticker.advance(ShellWatch.LOOK_DELAY_MS);

        assertEquals(WindowStateMark.NONE, watch.mark(PID));
        assertFalse(watch.owns(PID));
    }

    @Test
    public void aShellThatIsNotTheDesktopsIsLeftToTheCaller() {
        int other = 99;

        assertFalse(watch.output(other, 0L));
        assertFalse(watch.bell(other));
        assertFalse(watch.programReported(other, true));
        assertFalse(watch.agentReport(other, null, AgentStatus.State.WORKING));
        assertEquals(WindowStateMark.NONE, watch.mark(other));
    }

    @Test
    public void aNewShellIsOwnedBeforeTheNextLook() {
        FakeShell later = new FakeShell(77);
        source.shells.add(later);

        assertTrue(watch.bell(77));
        assertEquals(WindowStateMark.ATTENTION, watch.mark(77));
    }

    @Test
    public void theForegroundIsReadWhileStartedAndNotAfter() {
        watch.start();
        assertEquals(Collections.singletonList(Collections.singletonList(PID)), foreground.asked);

        ticker.advance(ShellWatch.POLL_MS);
        assertEquals(2, foreground.asked.size());

        watch.stop();
        ticker.advance(5 * ShellWatch.POLL_MS);
        assertEquals(2, foreground.asked.size());
    }

    @Test
    public void nothingIsReadWhileThereAreNoShells() {
        source.shells.clear();

        watch.start();
        ticker.advance(5 * ShellWatch.POLL_MS);

        assertTrue(foreground.asked.isEmpty());
        assertTrue("no timer is left behind at rest", ticker.tasks.isEmpty());
    }

    @Test
    public void aShellTheForegroundSaysIsBackAtItsPromptFinishesAtOnce() {
        workFor(3_000L);
        foreground.readings.put(PID, new WindowForegroundResolver.ForegroundInfo(true, -1, null, null,
            Collections.emptyList(), -1d, ticker.now));

        watch.onForegroundRead();

        assertEquals(WindowStateMark.FINISHED, watch.mark(PID));
    }

    @Test
    public void shellsNotOwnedAskedInTurnListTheDesktopOnce() {
        watch.lookSoon();
        ticker.advance(ShellWatch.LOOK_DELAY_MS);
        int listed = source.listed;
        for (int round = 0; round < 3; round++) {
            assertFalse(watch.owns(PID + 1));
            assertFalse(watch.owns(PID + 2));
        }
        assertEquals(listed + 2, source.listed);
        assertTrue(watch.owns(PID));
    }
}
