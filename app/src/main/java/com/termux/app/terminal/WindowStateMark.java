package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.shellwatch.ShellPhaseTracker;
import com.termux.terminal.ProgramStatus;

/**
 * The state a window wears as a mark wherever it is shown (#488): on its frame's top right, after
 * its name on a folded tab and on its pip in the dock. Two states draw, and they differ in shape as
 * well as colour: {@link #ATTENTION} (a bell on amber; a solid dot on the pip) and {@link #FINISHED}
 * (a tick on green; a ring on the pip).
 *
 * <p>Read from the terminal's own signalling ({@link PaneAttention}): every cause there that asks
 * for the user is attention; a program reporting itself done ({@code OSC 7501}) or a command going
 * quiet after a stretch of work while unseen ({@link ShellPhaseTracker}) is finished. Both clear by
 * the one rule {@link PaneAttention#clear} keeps: the user focusing the pane. Pure.
 */
public enum WindowStateMark {
    NONE, ATTENTION, FINISHED;

    /** A pane's mark: asking wins over finished, since it needs the user and finished does not. */
    @NonNull
    public static WindowStateMark of(boolean asking, boolean finished) {
        return asking ? ATTENTION : finished ? FINISHED : NONE;
    }

    /** A window of several panes wears the most urgent of theirs. */
    @NonNull
    public static WindowStateMark fold(@NonNull WindowStateMark a, @NonNull WindowStateMark b) {
        return a.rank() >= b.rank() ? a : b;
    }

    private int rank() {
        return this == ATTENTION ? 2 : this == FINISHED ? 1 : 0;
    }

    /**
     * What a program's own status report ({@code OSC 7501}) says of its pane being finished: done
     * finishes it, working or blocked means it is running again (null: no news). An error is not a
     * finish; it asks for the user through {@link PaneAttention} where the signalling raises it.
     */
    @Nullable
    public static Boolean finishedBy(@NonNull ProgramStatus.State state) {
        switch (state) {
            case DONE: return Boolean.TRUE;
            case WORKING:
            case BLOCKED: return Boolean.FALSE;
            default: return null;
        }
    }

    /** What the shell's phase says of its pane being finished: done finishes it, working unfinishes it. */
    @Nullable
    public static Boolean finishedBy(@NonNull ShellPhaseTracker.Phase phase) {
        switch (phase) {
            case DONE: return Boolean.TRUE;
            case WORKING: return Boolean.FALSE;
            default: return null;
        }
    }

    /** What the shell's phase says of its pane asking: a question on screen asks, working again does not. */
    @Nullable
    public static Boolean asksBy(@NonNull ShellPhaseTracker.Phase phase) {
        switch (phase) {
            case ATTENTION: return Boolean.TRUE;
            case WORKING: return Boolean.FALSE;
            default: return null;
        }
    }
}
