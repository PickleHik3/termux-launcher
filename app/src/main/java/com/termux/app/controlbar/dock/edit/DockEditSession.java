package com.termux.app.controlbar.dock.edit;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockRefusal;

import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.journal.EditJournal;
import com.termux.app.journal.StepStack;

/**
 * One opening of the Dock editor: what was there ({@link #start}), what is there now
 * ({@link #current}) and the steps Undo holds. Changes apply at once through a {@link Sink}; a
 * step the sink refuses is rolled back and reported as a refusal. Revert puts back what was there
 * at the start, and is itself a step Undo can take back. Not thread-safe: the screen's thread owns it.
 */
public final class DockEditSession {

    /** How many steps Undo holds; the oldest is let go past it. */
    public static final int MAX_UNDO_STEPS = 50;

    /** Where a step goes: the store. */
    public interface Sink {
        /** Saves {@code layouts}; false when the store refuses them, with nothing changed. */
        boolean save(@NonNull DockLayouts layouts);

        /** What the store holds now, which can change while the editor is open. */
        @NonNull
        DockLayouts live();
    }

    @NonNull private DockLayouts mStart;
    @NonNull private final DockLayouts mShipped;
    @NonNull private final Sink mSink;
    /** The editing session the last step belonged to, and where the session stood after it. */
    @Nullable private Object mJoinKey;
    private int mJoinPosition;
    @NonNull private final StepStack<DockLayouts> mUndo = new StepStack<>();
    @Nullable private EditJournal mJournal;
    private int mPosition;
    @NonNull private DockLayouts mCurrent;
    /** What this session last loaded or saved: the store holding anything else means it changed elsewhere. */
    @NonNull private DockLayouts mKnown;

    /**
     * @param layouts the layouts when the editor opened
     * @param shipped the shipped layouts, which each layout's Reset goes back to
     */
    public DockEditSession(@NonNull DockLayouts layouts, @NonNull DockLayouts shipped, @NonNull Sink sink) {
        mStart = layouts;
        mCurrent = layouts;
        mKnown = layouts;
        mShipped = shipped;
        mSink = sink;
    }

    /**
     * Reports every step to {@code journal} from now on, and takes Undo and Revert from it (the
     * "dock" domain). Steps keep working through this session's own {@link #undo} and
     * {@link #revert} too; the journal skips what they took. Null detaches.
     */
    public void attachJournal(@Nullable EditJournal journal) {
        if (mJournal != null && mJournal != journal) mJournal.unregister(mDomain);
        mJournal = journal;
        if (journal != null) journal.register(mDomain);
    }

    /**
     * Who takes the journal's Undo and Revert for this session: the editor, so what it shows and a
     * label being typed follow the step. Null: the session's own {@link #undo} and {@link #revert}.
     */
    public interface JournalSteps {
        /** As {@link #undo}: null when done, else why not. */
        @Nullable DockEdit.Result undo();

        /** As {@link #revert}: null when done, else why not. */
        @Nullable DockEdit.Result revert();
    }

    @Nullable private JournalSteps mJournalSteps;
    /** Set while the journal's Revert drives the session: its commit reports no step. */
    private boolean mQuiet;

    public void setJournalSteps(@Nullable JournalSteps steps) {
        mJournalSteps = steps;
    }

    private final EditJournal.Domain mDomain = new EditJournal.Domain() {
        @NonNull @Override public String id() {
            return EditJournal.DOMAIN_DOCK;
        }

        @Override public boolean hasStep(long token) {
            return mUndo.has(token);
        }

        @Override public boolean undoLast() {
            JournalSteps steps = mJournalSteps;
            return (steps != null ? steps.undo() : undo()) == null;
        }

        @Override public boolean revertAsStep() {
            JournalSteps steps = mJournalSteps;
            return (steps != null ? steps.revert() : revert()) == null;
        }

        @Override public boolean revertAll() {
            JournalSteps steps = mJournalSteps;
            // The journal's Revert ends the Dock's history at the start: it is no step of its own.
            mQuiet = true;
            try {
                if ((steps != null ? steps.revert() : revert()) != null) return false;
            } finally {
                mQuiet = false;
            }
            mUndo.clear();
            mPosition = 0;
            mJoinKey = null;
            return true;
        }

        @Override public void forget(long token) {
            mUndo.forget(token);
        }

        @Override public boolean survivesRebuild() {
            // Parked over the rebuild by the Dock's provider and taken back by the rebuilt window's
            // session ({@link #park}, {@link #takeBack}).
            return true;
        }
    };

    /**
     * What a session carries over a rebuild of the window (a theme change recreates it): where the
     * visit started, where it stands, and its Undo steps under the tokens the journal knows them by.
     */
    public static final class Parked {
        @NonNull final DockLayouts start;
        @NonNull final DockLayouts current;
        @NonNull final DockLayouts known;
        @NonNull final StepStack<DockLayouts> undo;
        final int position;

        Parked(@NonNull DockLayouts start, @NonNull DockLayouts current, @NonNull DockLayouts known,
               @NonNull StepStack<DockLayouts> undo, int position) {
            this.start = start;
            this.current = current;
            this.known = known;
            this.undo = undo;
            this.position = position;
        }
    }

    /** This session as it stands, for the rebuilt window's session to {@link #takeBack}. */
    @NonNull
    public Parked park() {
        return new Parked(mStart, mCurrent, mKnown, mUndo.copy(), mPosition);
    }

    /**
     * Continues the visit {@code parked} over a rebuild: its start, its steps (Undo and Revert reach
     * the Dock as it was before the visit) and where it stood. What the store took since is adopted
     * as a change made elsewhere. Call before {@link #attachJournal}, so the carried entries find
     * their steps.
     */
    public void takeBack(@NonNull Parked parked) {
        mStart = parked.start;
        mCurrent = parked.current;
        mKnown = parked.known;
        mUndo.copyFrom(parked.undo);
        mPosition = parked.position;
        mJoinKey = null;
        syncWithStore();
    }

    @NonNull
    public DockLayouts start() {
        return mStart;
    }

    @NonNull
    public DockLayouts current() {
        return mCurrent;
    }

    /** The shipped layouts, for {@link DockEdit#reset}. */
    @NonNull
    public DockLayouts shipped() {
        return mShipped;
    }

    /**
     * Applies a step: null when it worked, else the refusal (the operation's own, or the
     * store's), with nothing changed. A step that changes nothing is not kept for Undo.
     */
    @Nullable
    public DockEdit.Result apply(@Nullable DockEdit.Result result) {
        mJoinKey = null;
        return applyStep(result);
    }

    /**
     * Applies a step that joins the previous one while nothing else was applied between them and
     * both carry the same {@code key}: one editing session (a label typed) is one step for Undo,
     * however many times it is applied. Otherwise it is an ordinary step that later calls may join.
     */
    @Nullable
    public DockEdit.Result applyJoining(@Nullable DockEdit.Result result, @NonNull Object key) {
        if (syncWithStore()) {
            mJoinKey = null;
            return CHANGED_ELSEWHERE;
        }
        if (result == null) return DockEdit.Result.refused(DockRefusal.NO_LAYOUT);
        DockLayouts next = result.layouts();
        if (next == null) return result.reason() == null ? DockEdit.Result.refused(DockRefusal.NOT_ALLOWED) : result;
        if (next.equals(mCurrent)) return null;
        if (key.equals(mJoinKey) && mPosition == mJoinPosition && !mUndo.isEmpty()
            && (mJournal == null || mJournal.isNewest(mDomain, mUndo.lastToken()))) {
            if (!mSink.save(next)) return REFUSED_BY_SINK;
            mCurrent = next;
            mKnown = next;
            // A session that ended where it began leaves no step: Undo would close the card and change nothing.
            if (next.equals(mUndo.peekLast())) {
                mUndo.removeLast();
                mPosition--;
                mJoinKey = null;
            }
            return null;
        }
        DockEdit.Result refused = commit(next);
        if (refused == null) {
            mJoinKey = key;
            mJoinPosition = mPosition;
        }
        return refused;
    }

    @Nullable
    private DockEdit.Result applyStep(@Nullable DockEdit.Result result) {
        // A step worked out from the layouts before the store moved would put back what changed elsewhere.
        if (syncWithStore()) return CHANGED_ELSEWHERE;
        if (result == null) return DockEdit.Result.refused(DockRefusal.NO_LAYOUT);
        DockLayouts next = result.layouts();
        if (next == null) return result.reason() == null ? DockEdit.Result.refused(DockRefusal.NOT_ALLOWED) : result;
        if (next.equals(mCurrent)) return null;
        return commit(next);
    }

    /** Whether Undo has a step to take back. */
    public boolean canUndo() {
        return !mUndo.isEmpty();
    }

    /** How many steps Undo holds. */
    public int changes() {
        return mUndo.size();
    }

    /**
     * Where the session stands in its steps: one more for each edit, one less for each Undo, and 0
     * again when the session restarts. Unlike {@link #changes} it does not stop at the history's
     * bound, so a place noted earlier still compares after old steps were dropped.
     */
    public int position() {
        return mPosition;
    }

    /** The identity of the newest step (0 with none): it names that step for as long as it is in the history, never another. */
    public long lastStepToken() {
        return mUndo.lastToken();
    }

    /** Whether the step named by {@code token} is the newest one Undo holds. */
    public boolean isNewestStep(long token) {
        return token != 0L && mUndo.lastToken() == token;
    }

    /** Takes back the last step: null when done, else why not (nothing to undo, or the store refused). */
    @Nullable
    public DockEdit.Result undo() {
        mJoinKey = null;
        syncWithStore();
        DockLayouts previous = mUndo.peekLast();
        if (previous == null) return DockEdit.Result.refused(DockRefusal.NOTHING_TO_UNDO);
        if (!mSink.save(previous)) return REFUSED_BY_SINK;
        mUndo.removeLast();
        mPosition--;
        mCurrent = previous;
        mKnown = previous;
        return null;
    }

    /** Whether the layouts differ from what was there when the editor opened. */
    public boolean dirty() {
        return !mCurrent.equals(mStart);
    }

    /** Puts back what was there at the start, as one step Undo can take back; null when done. */
    @Nullable
    public DockEdit.Result revert() {
        mJoinKey = null;
        syncWithStore();
        if (!dirty()) return null;
        return commit(mStart);
    }

    @Nullable
    private DockEdit.Result commit(@NonNull DockLayouts next) {
        if (!mSink.save(next)) return REFUSED_BY_SINK;
        long token = mUndo.push(mCurrent);
        while (mUndo.size() > MAX_UNDO_STEPS) mUndo.removeFirst();
        if (mJournal != null && !mQuiet) mJournal.recorded(mDomain, token);
        mPosition++;
        mCurrent = next;
        mKnown = next;
        return null;
    }

    /**
     * When the store no longer holds what this session saved or loaded (a layout followed a
     * setting that changed, or a file was applied), takes what it holds now as the current state.
     * Only the parts that changed elsewhere (a layout, Linux apps' own one or the link, the named
     * buttons) are taken, into {@link #start} and every Undo step too: what changed elsewhere stays
     * through Undo and Revert, and what this session changed still goes back. Nothing is saved;
     * Undo and Revert go on from there; a step worked out from the layouts before is refused
     * ({@link #CHANGED_ELSEWHERE}), as the editor now shows what the store holds. True when the
     * store had moved.
     */
    private boolean syncWithStore() {
        DockLayouts live = mSink.live();
        if (live.equals(mKnown)) return false;
        DockLayouts known = mKnown;
        mStart = adopt(mStart, known, live);
        mUndo.replaceAll(step -> adopt(step, known, live));
        mCurrent = adopt(mCurrent, known, live);
        mKnown = live;
        return true;
    }

    private static final DockEdit.Result CHANGED_ELSEWHERE = DockEdit.Result.refused(DockRefusal.CHANGED_ELSEWHERE);

    /** {@code into} with each part that differs between {@code known} and {@code live} taken from {@code live}. */
    @NonNull
    static DockLayouts adopt(@NonNull DockLayouts into, @NonNull DockLayouts known, @NonNull DockLayouts live) {
        DockLayout home = pick(into, known, live, DockLayoutKind.HOME);
        DockLayout terminal = pick(into, known, live, DockLayoutKind.TERMINAL);
        DockLayout linuxApps = java.util.Objects.equals(known.ownLinuxApps(), live.ownLinuxApps())
            ? into.ownLinuxApps() : live.ownLinuxApps();
        java.util.Map<String, DockButton> buttons =
            known.buttons().equals(live.buttons()) ? into.buttons() : live.buttons();
        DockLayouts out = new DockLayouts(home, terminal, linuxApps, pick(into, known, live, DockLayoutKind.ASSISTANT), buttons);
        return out.equals(into) ? into : out;
    }

    @NonNull
    private static DockLayout pick(@NonNull DockLayouts into, @NonNull DockLayouts known, @NonNull DockLayouts live,
                                   @NonNull DockLayoutKind kind) {
        return known.of(kind).equals(live.of(kind)) ? into.of(kind) : live.of(kind);
    }

    private static final DockEdit.Result REFUSED_BY_SINK = DockEdit.Result.refused(DockRefusal.NOT_SAVED);
}
