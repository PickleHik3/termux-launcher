package com.termux.app.terminal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.terminal.ProgramStatus;
import com.termux.terminal.ProgramStatusStore;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Decides whether a program-status record that was just raised is worth an in-app notice: only
 * blocked, done and error; not again for the same session, id and state until that id's state has
 * changed; and at most one per session in {@link #WINDOW_MS}, the rest dropped rather than queued.
 * Time is passed in so the rules are testable. {@link #finishes} says what a record means for the window's mark.
 */
public final class ProgramStatusAlerts {

    static final long WINDOW_MS = 2000L;

    private final Map<Object, Map<String, ProgramStatus.State>> mLastAlerted = new IdentityHashMap<>();
    private final Map<Object, Long> mLastAt = new IdentityHashMap<>();

    /** Whether {@code record} should alert now; when true it is recorded as alerted. */
    public boolean shouldAlert(@NonNull Object session, @NonNull ProgramStatus record, long nowMs) {
        ProgramStatus.State s = record.state;
        if (s != ProgramStatus.State.BLOCKED && s != ProgramStatus.State.DONE
            && s != ProgramStatus.State.ERROR) return false;
        Map<String, ProgramStatus.State> byId = mLastAlerted.get(session);
        if (byId != null && byId.get(record.id) == s) return false;
        Long last = mLastAt.get(session);
        if (last != null && nowMs - last < WINDOW_MS) return false;
        if (byId == null) {
            byId = new HashMap<>();
            mLastAlerted.put(session, byId);
        }
        byId.put(record.id, s);
        mLastAt.put(session, nowMs);
        return true;
    }

    /**
     * The session's records moved: an id whose record is gone or no longer in the state it alerted
     * for is armed again, so blocked, then working, then blocked alerts twice. Called on every
     * change, before {@link #shouldAlert}.
     */
    public void retainCurrent(@NonNull Object session, @NonNull ProgramStatusStore store) {
        Map<String, ProgramStatus.State> byId = mLastAlerted.get(session);
        if (byId == null) return;
        byId.entrySet().removeIf(entry -> {
            ProgramStatus current = store.get(entry.getKey());
            return current == null || current.state != entry.getValue();
        });
    }

    /**
     * What a program's own status report ({@code OSC 7501}) says of its pane being finished: done
     * finishes it, working or blocked means it is running again (null: no news). An error is not a
     * finish; it asks for the user through {@link PaneAttention} where the signalling raises it.
     */
    @Nullable
    public static Boolean finishes(@NonNull ProgramStatus.State state) {
        switch (state) {
            case DONE: return Boolean.TRUE;
            case WORKING:
            case BLOCKED: return Boolean.FALSE;
            default: return null;
        }
    }

    /** The session ended. */
    public void forget(@NonNull Object session) {
        mLastAlerted.remove(session);
        mLastAt.remove(session);
    }
}
