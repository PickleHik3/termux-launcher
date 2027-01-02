package com.termux.app.terminal;

import androidx.annotation.NonNull;

import com.termux.app.page.WindowStateMark;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Which panes are asking for the user, and why. One method sets it ({@link #set}); every cause
 * that means "look at this pane" goes through it: the terminal bell (which OSC 9, OSC 777, OSC 99
 * and {@code launcherctl notify} all ring), an agent reporting {@code blocked}, a progress
 * report in the error state, and (Trmx's windows) a command gone quiet on a question. A pane is
 * asking while any cause holds.
 *
 * <p>A pane can also be finished ({@link #setFinished}): its program reported done or its command
 * ended while unseen. That is no request (the rim does not glow for it) but a window's state mark
 * ({@link #mark}, #488), and focusing the pane clears it with the rest ({@link #clear}).
 *
 * <p>Keyed by pane id (the shell's pid), plain Java so the rules are JVM-testable. Main thread only.
 */
public final class PaneAttention {

    /** Why a pane wants the user; each is its own bit so causes clear independently. */
    public enum Cause {
        BELL, BLOCKED, PROGRESS_ERROR,
        /** A Linux app asked for the user: an activation request it may not make, or X11 urgency. */
        URGENT,
        /** A command went quiet with a question on screen while unseen (Trmx's panes, #488). */
        QUESTION;

        int bit() { return 1 << ordinal(); }
    }

    /** Told when a pane's {@link #mark} changes, which includes every time it starts or stops asking. */
    public interface Listener {
        void onPaneAttentionChanged(int paneId);
    }

    private final Map<Integer, Integer> mCauses = new HashMap<>();
    private final Set<Integer> mFinished = new HashSet<>();
    private Listener mListener;

    public void setListener(Listener listener) {
        mListener = listener;
    }

    /** Raise or drop one cause for a pane. The listener fires only when the pane's mark changes. */
    public void set(int paneId, @NonNull Cause cause, boolean on) {
        Integer held = mCauses.get(paneId);
        int before = held == null ? 0 : held;
        int after = on ? before | cause.bit() : before & ~cause.bit();
        if (after == before) return;
        WindowStateMark was = mark(paneId);
        if (after == 0) mCauses.remove(paneId);
        else mCauses.put(paneId, after);
        tell(paneId, was);
    }

    public boolean isSet(int paneId) {
        return mCauses.containsKey(paneId);
    }

    /** Mark the pane finished, or not: its program reported done, or it is running again. */
    public void setFinished(int paneId, boolean on) {
        if (on == mFinished.contains(paneId)) return;
        WindowStateMark was = mark(paneId);
        if (on) mFinished.add(paneId);
        else mFinished.remove(paneId);
        tell(paneId, was);
    }

    /** The pane's state mark: attention while any cause holds, else finished, else none. */
    @NonNull
    public WindowStateMark mark(int paneId) {
        return WindowStateMark.of(mCauses.containsKey(paneId), mFinished.contains(paneId));
    }

    /** The user focused the pane: every cause is acknowledged, and a finish seen. */
    public void clear(int paneId) {
        boolean asked = mCauses.remove(paneId) != null;
        boolean finished = mFinished.remove(paneId);
        if ((asked || finished) && mListener != null) mListener.onPaneAttentionChanged(paneId);
    }

    /** Forget panes that no longer exist. */
    public void retain(@NonNull Set<Integer> livePaneIds) {
        for (Iterator<Integer> it = mCauses.keySet().iterator(); it.hasNext(); ) {
            if (!livePaneIds.contains(it.next())) it.remove();
        }
        mFinished.retainAll(livePaneIds);
    }

    private void tell(int paneId, @NonNull WindowStateMark was) {
        if (mark(paneId) != was && mListener != null) mListener.onPaneAttentionChanged(paneId);
    }
}
