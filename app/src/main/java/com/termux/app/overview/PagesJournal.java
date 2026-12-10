package com.termux.app.overview;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.journal.EditJournal;
import com.termux.app.journal.StepStack;

import java.util.HashMap;
import java.util.Map;

/**
 * The pages' domain in edit mode's one Undo history ({@link EditJournal#DOMAIN_PAGES}): each
 * move, add and removal of a Home page that can come back whole is one step, held as the move that
 * takes it back. Undo takes the newest back; Revert takes them all back, so the pages stand in the
 * order they opened in. Removing a Workspace, or a Home page holding an app's widget, is not a
 * step: its shells or widget ids are gone for good, and the question before it says so.
 *
 * <p>A step names its page by identity, never by position: a Home page by its wall id, a Workspace
 * by its own id (not by a window it holds: windows move between Workspaces). Positions change under a step (another page went, Workspaces renumbered),
 * identities do not; a step whose page has gone since is spent and Undo passes over it. A Home page
 * put back gets a new wall id, and the older steps that named it follow it.
 *
 * <p>The steps live in memory: over a rebuild of the window they are {@link #park parked} and the
 * rebuilt window's domain takes them back while the restored journal {@link EditJournal#awaits
 * awaits} them. Pure over {@link Ops}.
 */
public final class PagesJournal implements EditJournal.Domain {

    /** What the pages do, by index (Home's pages from 0, Workspaces from 1), and who they are. */
    public interface Ops {
        int homePageCount();
        /** Home page {@code index}'s wall id; -1 for none. */
        int homePageId(int index);
        /** The index of the Home page with wall id {@code id}; -1 when it is gone. */
        int homePageIndex(int id);
        /** How many Workspaces can be moved or be a move's destination: not the empty one waiting at the end. */
        int workspaceCount();
        /** Who Workspace {@code number} is, whatever it holds or whatever number it takes later; 0 for none. */
        long workspaceKey(int number);
        /** The number of the Workspace {@code key} names; 0 when it is gone. */
        int workspaceNumber(long key);
        /** Home page {@code from} goes to index {@code to}; false when it stayed. */
        boolean moveHomePage(int from, int to);
        /** Workspace {@code from} goes to number {@code to}; false when it stayed. */
        boolean moveWorkspace(int from, int to);
        /** A blank Home page stands at index {@code at} (past the last: at the end); its index, or -1. */
        int addHomePage(int at);
        /** Home page {@code index} goes when it is empty; false when it is not or stayed. */
        boolean removeEmptyHomePage(int index);
        /** The id of the one window Workspace {@code number} holds; 0 when it holds none or several. */
        long freshWindow(int number);
        /** The highest window id handed out so far; windows made later have a higher one. */
        long newestWindowId();
        /**
         * Workspace {@code number} closes when only its fresh window {@code windowId} is in it; false
         * when it is still there (it holds more, or its shell asked first and has not been answered
         * yes), true with nothing closed when another window stands in it now.
         */
        boolean removeFreshWorkspace(int number, long windowId);
        /**
         * What Home page {@code index} is, kept so it can be put back after it goes: its name, its
         * look and what it holds. Null when it cannot come back whole (an app's widget on it).
         */
        @Nullable Object keepHomePage(int index);
        /** Puts back a page {@link #keepHomePage} kept, at index {@code at}; its new wall id, or -1. */
        int putBackHomePage(@NonNull Object kept, int at);
    }

    private enum Kind { MOVE_HOME, MOVE_WORKSPACE, ADD_HOME, ADD_WORKSPACE, REMOVE_HOME, ADD_DISPLAY }

    private static final class Step {
        final Kind kind;
        /** A Home page's wall id when the step was made ({@link #mPutBack} follows it); -1 for a Workspace. */
        final int id;
        /** A Workspace's key ({@link Ops#workspaceKey}); 0 for a Home page. */
        long key;
        /** The fresh window an added Workspace was made with; 0 otherwise or until it arrives. */
        long window;
        /** The newest window id when an added Workspace's step was made: its fresh window is above it. */
        long floor;
        /** The index or number it stood at before the step. */
        final int was;
        /** What a removed Home page held. */
        @Nullable final Object kept;

        Step(Kind kind, int id, long key, int was, @Nullable Object kept) {
            this(kind, id, key, 0, was, kept);
        }

        Step(Kind kind, int id, long key, long window, int was, @Nullable Object kept) {
            this.kind = kind;
            this.id = id;
            this.key = key;
            this.window = window;
            this.was = was;
            this.kept = kept;
        }
    }

    /** What a rebuild carries for the rebuilt window's domain. */
    private static final class Parked {
        final StepStack<Step> steps;
        final Map<Integer, Integer> putBack;

        Parked(StepStack<Step> steps, Map<Integer, Integer> putBack) {
            this.steps = steps;
            this.putBack = putBack;
        }
    }

    /** Steps parked over a rebuild of the window. */
    @Nullable private static Parked sParked;

    @NonNull private final Ops mOps;
    @NonNull private final StepStack<Step> mSteps = new StepStack<>();
    /** A Home page put back by Undo: its wall id before it went, to the one it has now. */
    @NonNull private final Map<Integer, Integer> mPutBack = new HashMap<>();
    /** Added Workspaces whose first window had not arrived when the step was made. */
    @NonNull private final java.util.List<Step> mPending = new java.util.ArrayList<>();
    @Nullable private EditJournal mJournal;
    /** Takes an added Display place back; null when the pages offer none. */
    @Nullable private com.termux.app.tiling.DisplayPlaceEdit mDisplay;

    public PagesJournal(@NonNull Ops ops) {
        mOps = ops;
    }

    /** Who takes the Display place away when its add is undone. */
    public void setDisplayPlaceEdit(@Nullable com.termux.app.tiling.DisplayPlaceEdit display) {
        mDisplay = display;
    }

    /**
     * Joins {@code journal} (edit mode opened); null leaves it (edit mode closed). A new visit starts
     * with no steps, except a rebuilt window's, which takes back the steps parked over the rebuild.
     */
    public void attach(@Nullable EditJournal journal) {
        if (mJournal == journal) return;
        if (mJournal != null) mJournal.unregister(this);
        mJournal = journal;
        mSteps.clear();
        mPutBack.clear();
        mPending.clear();
        // Edit mode leaving for a rebuild detaches after parking: the parked steps stay for the
        // rebuilt window's attach, which takes them or lets them go.
        if (journal == null) return;
        Parked parked = sParked;
        sParked = null;
        if (parked != null && journal.awaits(EditJournal.DOMAIN_PAGES)) {
            mSteps.copyFrom(parked.steps);
            mPutBack.putAll(parked.putBack);
        }
        journal.register(this);
    }

    /** The window is being rebuilt under edit mode: the steps wait for the rebuilt window's domain. */
    public void park() {
        sParked = mJournal != null && !mSteps.isEmpty()
            ? new Parked(mSteps.copy(), new HashMap<>(mPutBack)) : null;
    }

    /** Home page {@code to} is the one that stood at {@code from}. */
    public void movedHomePage(int from, int to) {
        int id = mOps.homePageId(to);
        if (id >= 0) record(new Step(Kind.MOVE_HOME, id, 0, from, null));
    }

    /** Workspace {@code to} is the one that was numbered {@code from}. */
    public void movedWorkspace(int from, int to) {
        long key = mOps.workspaceKey(to);
        if (key != 0) record(new Step(Kind.MOVE_WORKSPACE, -1, key, from, null));
    }

    public void addedHomePage(int index) {
        int id = mOps.homePageId(index);
        if (id >= 0) record(new Step(Kind.ADD_HOME, id, 0, index, null));
    }

    /** The newest window id now: taken just before a Workspace is added, so its fresh window is above it. */
    public long windowMark() {
        return mOps.newestWindowId();
    }

    /** As {@link #addedWorkspace(int, long)} with no mark: any single window of it may be its fresh one. */
    public void addedWorkspace(int number) {
        addedWorkspace(number, 0);
    }

    /** Workspace {@code number} was added; {@code mark} is {@link #windowMark} from just before. */
    public void addedWorkspace(int number, long mark) {
        // The new Workspace's shell can arrive after this call: the step then learns who it is
        // (learn, or Undo) instead of being dropped.
        Step step = new Step(Kind.ADD_WORKSPACE, -1, 0, 0, number, null);
        step.floor = mark;
        resolve(step);
        if (step.window == 0) mPending.add(step);
        record(step);
    }

    /** The first window of an added Workspace has arrived since its step was made: the step takes it. */
    public void learn() {
        for (int i = mPending.size() - 1; i >= 0; i--) {
            Step step = mPending.get(i);
            resolve(step);
            if (step.window != 0) mPending.remove(i);
        }
    }

    /** Names the Workspace and window of an added Workspace's step once the Workspace holds one window. */
    private void resolve(@NonNull Step step) {
        if (step.window != 0) return;
        long window = mOps.freshWindow(step.was);
        // A window older than the step is the user's, moved in: never this step's to close.
        if (window <= step.floor) return;
        long key = window == 0 ? 0 : mOps.workspaceKey(step.was);
        if (key == 0) return;
        step.key = key;
        step.window = window;
    }

    /** The Display place was added at {@code number}: Undo takes that one away, if it is still there. */
    public void addedDisplayPlace(int number) {
        long key = mOps.workspaceKey(number);
        if (key != 0) record(new Step(Kind.ADD_DISPLAY, -1, key, number, null));
    }

    /**
     * Home page {@code id} went from index {@code index}; {@code kept} is what {@link
     * Ops#keepHomePage} kept of it just before. Null kept: it cannot come back, and is no step.
     */
    public void removedHomePage(int id, int index, @Nullable Object kept) {
        if (kept != null) record(new Step(Kind.REMOVE_HOME, id, 0, index, kept));
    }

    private void record(@NonNull Step step) {
        EditJournal journal = mJournal;
        if (journal == null) return;
        learn();
        journal.recorded(this, mSteps.push(step));
    }

    /** The wall id Home page {@code id} has now, after any puts back. */
    private int idNow(int id) {
        Integer next = mPutBack.get(id);
        for (int guard = 0; next != null && guard < 64; guard++) {
            id = next;
            next = mPutBack.get(id);
        }
        return id;
    }

    @NonNull @Override public String id() {
        return EditJournal.DOMAIN_PAGES;
    }

    @Override public boolean hasStep(long token) {
        return mSteps.has(token);
    }

    @Override public boolean undoLast() {
        Step step = mSteps.peekLast();
        if (step == null || !take(step)) return false;
        mSteps.removeLast();
        return true;
    }

    /** Takes {@code step} back; true too when its page has gone since and there is nothing to take. */
    private boolean take(@NonNull Step step) {
        switch (step.kind) {
            case MOVE_HOME: {
                int now = mOps.homePageIndex(idNow(step.id));
                if (now < 0) return true;
                int to = Math.min(step.was, mOps.homePageCount() - 1);
                return now == to || mOps.moveHomePage(now, to);
            }
            case MOVE_WORKSPACE: {
                int now = mOps.workspaceNumber(step.key);
                if (now <= 0) return true;
                int to = Math.max(1, Math.min(step.was, mOps.workspaceCount()));
                return now == to || mOps.moveWorkspace(now, to);
            }
            case ADD_HOME: {
                int now = mOps.homePageIndex(idNow(step.id));
                return now < 0 || mOps.removeEmptyHomePage(now);
            }
            case ADD_WORKSPACE: {
                resolve(step);
                // No window ever arrived: there is nothing this step made to take back.
                if (step.window == 0) return true;
                int now = mOps.workspaceNumber(step.key);
                return now <= 0 || mOps.removeFreshWorkspace(now, step.window);
            }
            case ADD_DISPLAY: {
                // Gone since (removed from its menu): there is nothing to take back.
                com.termux.app.tiling.DisplayPlaceEdit display = mDisplay;
                if (display != null && mOps.workspaceNumber(step.key) > 0) display.removeDisplayPlace();
                return true;
            }
            case REMOVE_HOME: {
                if (step.kept == null) return false;
                int id = mOps.putBackHomePage(step.kept, Math.min(step.was, mOps.homePageCount()));
                if (id < 0) return false;
                // The older steps that named the page find it under its new id.
                if (id != step.id) mPutBack.put(step.id, id);
                return true;
            }
            default:
                return false;
        }
    }

    @Override public boolean revertAll() {
        while (!mSteps.isEmpty()) {
            if (!undoLast()) return false;
        }
        return true;
    }

    @Override public void forget(long token) {
        mSteps.forget(token);
    }

    @Override public boolean survivesRebuild() {
        // Under edit mode the visit's steps are parked over the rebuild (park, then attach).
        return true;
    }
}
