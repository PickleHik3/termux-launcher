package com.termux.app.overview;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.journal.EditJournal;
import com.termux.app.journal.StepStack;

import java.util.HashMap;
import java.util.Map;

/**
 * The pages' domain in edit mode's one Undo history ({@link EditJournal#DOMAIN_PAGES}): each Home
 * page or Workspace added from the Add sheet is one step. Undo takes the newest away again; Revert
 * takes them all, so the pages stand as the visit opened on them.
 *
 * <p>A step names its page by identity, never by position: a Home page by its wall id, a Workspace
 * by its own id (not by a pane it holds: panes move between Workspaces). Positions change under a
 * step (another page went, Workspaces renumbered), identities do not; a step whose page has gone
 * since is spent and Undo passes over it. A Home page that comes back gets a new wall id, and the
 * steps that named it follow it.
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
        /** Workspace {@code from} goes to number {@code to}; false when it stayed. */
        boolean moveWorkspace(int from, int to);
        /** A blank Home page stands at index {@code at} (past the last: at the end); its index, or -1. */
        int addHomePage(int at);
        /** How many items and floats Home page {@code index} holds. */
        int homePageContents(int index);
        /** Home page {@code index} goes when it is empty; false when it is not or stayed. */
        boolean removeEmptyHomePage(int index);
        /** A Workspace with a fresh terminal stands after the others; its number, or 0. */
        int addWorkspace();
        /** The id of the one pane Workspace {@code number} holds; 0 when it holds none or several. */
        long freshPane(int number);
        /** The highest pane id handed out so far; panes made later have a higher one. */
        long newestPaneId();
        /**
         * Workspace {@code number} closes when only its fresh pane {@code paneId} is in it; false
         * when it is still there (it holds more, or its shell asked first and has not been answered
         * yes), true with nothing closed when another pane stands in it now.
         */
        boolean removeFreshWorkspace(int number, long paneId);
        /** What the empty Home page {@code index} is, kept so it can be put back after it goes: its name and look. */
        @Nullable Object keepHomePage(int index);
        /** Puts back a page {@link #keepHomePage} kept, at index {@code at}; its new wall id, or -1. */
        int putBackHomePage(@NonNull Object kept, int at);
    }

    private enum Kind { ADD_HOME, ADD_WORKSPACE, REVERT }

    private static final class Step {
        final Kind kind;
        /** A Home page's wall id when the step was made ({@link #mPutBack} follows it); -1 for a Workspace. */
        final int id;
        /** A Workspace's key ({@link Ops#workspaceKey}); 0 for a Home page. */
        long key;
        /** The fresh pane an added Workspace was made with; 0 otherwise or until it arrives. */
        long pane;
        /** The newest pane id when an added Workspace's step was made: its fresh pane is above it. */
        long floor;
        /** The number an added Workspace was given. */
        final int number;
        /** What a Revert took back, in the order it did: its undo makes each again, the last first. */
        @NonNull java.util.List<Undone> undone = java.util.Collections.emptyList();
        /** The steps a Revert covers, those with nothing left to take back too. */
        @NonNull java.util.List<Step> covers = java.util.Collections.emptyList();
        /** Under a Revert that took this step back: there is nothing of it to take now. */
        boolean taken;
        /** {@link PagesJournal#mStandIn} before a Revert. */
        int standIn = -1;

        Step(Kind kind, int id, int number) {
            this.kind = kind;
            this.id = id;
            this.number = number;
        }
    }

    /** A step a Revert took back, with what it takes to make it again. */
    private static final class Undone {
        final Step step;
        /** Where its page stood just before it was taken back. */
        final int at;
        /** What an added Home page was, kept as it went. */
        @Nullable final Object kept;

        Undone(Step step, int at, @Nullable Object kept) {
            this.step = step;
            this.at = at;
            this.kept = kept;
        }
    }

    /** What a rebuild carries for the rebuilt window's domain. */
    private static final class Parked {
        final StepStack<Step> steps;
        final Map<Integer, Integer> putBack;
        final int standIn;

        Parked(StepStack<Step> steps, Map<Integer, Integer> putBack, int standIn) {
            this.steps = steps;
            this.putBack = putBack;
            this.standIn = standIn;
        }
    }

    /** Steps parked over a rebuild of the window. */
    @Nullable private static Parked sParked;

    @NonNull private final Ops mOps;
    @NonNull private final StepStack<Step> mSteps = new StepStack<>();
    /** A Home page that went and came back: its wall id before it went, to the one it has now. */
    @NonNull private final Map<Integer, Integer> mPutBack = new HashMap<>();
    /**
     * The wall id of an added page that stayed as its step was taken back, Home having no other: it
     * goes once Home has one again. -1 for none.
     */
    private int mStandIn = -1;
    /** Added Workspaces whose first pane had not arrived when the step was made. */
    @NonNull private final java.util.List<Step> mPending = new java.util.ArrayList<>();
    /** The last Revert stopped at an added Home page, which goes only once nothing stands on it. */
    private boolean mHeldByContents;
    @Nullable private EditJournal mJournal;

    public PagesJournal(@NonNull Ops ops) {
        mOps = ops;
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
        mStandIn = -1;
        // Edit mode leaving for a rebuild detaches after parking: the parked steps stay for the
        // rebuilt window's attach, which takes them or lets them go.
        if (journal == null) return;
        Parked parked = sParked;
        sParked = null;
        if (parked != null && journal.awaits(EditJournal.DOMAIN_PAGES)) {
            mSteps.copyFrom(parked.steps);
            mPutBack.putAll(parked.putBack);
            mStandIn = parked.standIn;
        }
        journal.register(this);
    }

    /** The window is being rebuilt under edit mode: the steps wait for the rebuilt window's domain. */
    public void park() {
        sParked = mJournal != null && !(mSteps.isEmpty() && mPutBack.isEmpty())
            ? new Parked(mSteps.copy(), new HashMap<>(mPutBack), mStandIn) : null;
    }

    public void addedHomePage(int index) {
        int id = mOps.homePageId(index);
        if (id >= 0) record(new Step(Kind.ADD_HOME, id, 0));
    }

    /** The newest pane id now: taken just before a Workspace is added, so its fresh pane is above it. */
    public long paneMark() {
        return mOps.newestPaneId();
    }

    /** As {@link #addedWorkspace(int, long)} with no mark: any single pane of it may be its fresh one. */
    public void addedWorkspace(int number) {
        addedWorkspace(number, 0);
    }

    /** Workspace {@code number} was added; {@code mark} is {@link #paneMark} from just before. */
    public void addedWorkspace(int number, long mark) {
        // The new Workspace's shell can arrive after this call: the step then learns who it is
        // (learn, or Undo) instead of being dropped.
        Step step = new Step(Kind.ADD_WORKSPACE, -1, number);
        step.floor = mark;
        resolve(step);
        if (step.pane == 0) mPending.add(step);
        record(step);
    }

    /** The first pane of an added Workspace has arrived since its step was made: the step takes it. */
    public void learn() {
        for (int i = mPending.size() - 1; i >= 0; i--) {
            Step step = mPending.get(i);
            resolve(step);
            if (step.pane != 0) mPending.remove(i);
        }
    }

    /** Names the Workspace and pane of an added Workspace's step once the Workspace holds one pane. */
    private void resolve(@NonNull Step step) {
        if (step.pane != 0) return;
        long pane = mOps.freshPane(step.number);
        // A pane older than the step is the user's, moved in: never this step's to close.
        if (pane <= step.floor) return;
        long key = pane == 0 ? 0 : mOps.workspaceKey(step.number);
        if (key == 0) return;
        step.key = key;
        step.pane = pane;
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
        if (step.taken) return true;
        switch (step.kind) {
            case ADD_HOME: {
                if (alone(step)) {
                    // Home needs a page: this one is as good as gone.
                    mStandIn = idNow(step.id);
                    return true;
                }
                int now = mOps.homePageIndex(idNow(step.id));
                return now < 0 || mOps.removeEmptyHomePage(now);
            }
            case ADD_WORKSPACE: {
                resolve(step);
                // No pane ever arrived: there is nothing this step made to take back.
                if (step.pane == 0) return true;
                int now = mOps.workspaceNumber(step.key);
                return now <= 0 || mOps.removeFreshWorkspace(now, step.pane);
            }
            case REVERT: {
                // One that could not be made again has nothing to take back.
                int stood = mStandIn;
                for (int i = step.undone.size() - 1; i >= 0; i--) makeAgain(step.undone.get(i));
                for (Step covered : step.covers) covered.taken = false;
                dropSince(stood, step.standIn);
                return true;
            }
            default:
                return false;
        }
    }

    /** What it takes to make {@code step} again, read before it is taken back; null when it has nothing to take. */
    @Nullable
    private Undone undone(@NonNull Step step) {
        if (step.kind == Kind.ADD_HOME) {
            int now = mOps.homePageIndex(idNow(step.id));
            return now < 0 ? null : new Undone(step, now, mOps.keepHomePage(now));
        }
        resolve(step);
        int now = step.pane == 0 ? 0 : mOps.workspaceNumber(step.key);
        return now <= 0 ? null : new Undone(step, now, null);
    }

    /** Makes a step a Revert took back again: its page stands where it stood, under a new id. */
    private void makeAgain(@NonNull Undone undone) {
        Step step = undone.step;
        if (step.kind == Kind.ADD_HOME) {
            int id = undone.kept == null ? -1
                : mOps.putBackHomePage(undone.kept, Math.min(undone.at, mOps.homePageCount()));
            if (id >= 0) standsAs(step.id, id);
            return;
        }
        step.floor = mOps.newestPaneId();
        int number = mOps.addWorkspace();
        if (number <= 0) return;
        toNumber(number, undone.at);
        step.key = 0;
        step.pane = 0;
        resolve(step);
        if (step.pane == 0) mPending.add(step);
    }

    /** The stand-in {@code stood} goes, Home having another page again, unless it was {@code before} the Revert too. */
    private void dropSince(int stood, int before) {
        int id = stood < 0 ? -1 : idNow(stood);
        int now = id < 0 || before >= 0 && idNow(before) == id || takesBack(id) ? -1 : mOps.homePageIndex(id);
        if (now < 0 || mOps.homePageCount() < 2 || !mOps.removeEmptyHomePage(now)) return;
        if (mStandIn >= 0 && idNow(mStandIn) == id) mStandIn = before;
    }

    private void toNumber(int now, int at) {
        int to = Math.max(1, Math.min(at, mOps.workspaceCount()));
        if (now > 0 && now != to) mOps.moveWorkspace(now, to);
    }

    /** The Home page first known as {@code id}, and by every id since, stands as {@code now}. */
    private void standsAs(int id, int now) {
        java.util.Set<Integer> names = new java.util.LinkedHashSet<>();
        for (Integer name = id; name != null && names.add(name); ) name = mPutBack.get(name);
        for (Integer name : names) {
            if (name == now) mPutBack.remove(name);
            else mPutBack.put(name, now);
        }
    }

    @Override public boolean revertAsStep() {
        java.util.List<Undone> undone = new java.util.ArrayList<>();
        java.util.List<Step> covers = new java.util.ArrayList<>();
        int standIn = mStandIn;
        boolean all = takeStanding(undone, covers);
        if (covers.isEmpty()) return all;
        // What went back is a step of its own, those that refused still stand.
        Step revert = new Step(Kind.REVERT, -1, 0);
        revert.undone = undone;
        revert.covers = covers;
        revert.standIn = standIn;
        record(revert);
        return all;
    }

    /**
     * Takes back every step that stands, newest first; false when one refused. {@code covers} gets
     * those that went back, {@code undone} what it takes to make them again.
     */
    private boolean takeStanding(@NonNull java.util.List<Undone> undone, @NonNull java.util.List<Step> covers) {
        boolean all = true;
        mHeldByContents = false;
        for (Step step : standing()) {
            if (mHeldByContents && step.kind != Kind.ADD_HOME) continue;
            Undone again = undone(step);
            boolean stays = alone(step);
            if (!take(step)) {
                all = false;
                if (step.kind != Kind.ADD_HOME) break;
                // It goes once the widgets' own history has cleared it; the other pages go on.
                mHeldByContents = true;
                continue;
            }
            step.taken = true;
            covers.add(step);
            if (again != null && !stays) undone.add(again);
        }
        return all;
    }

    /** Whether {@code step} added the page that is now, blank, the only one Home has. */
    private boolean alone(@NonNull Step step) {
        if (step.kind != Kind.ADD_HOME || step.taken || mOps.homePageCount() != 1) return false;
        int now = mOps.homePageIndex(idNow(step.id));
        return now >= 0 && mOps.homePageContents(now) <= 0;
    }

    /** The steps no Revert has taken back, newest first. */
    @NonNull
    private java.util.List<Step> standing() {
        java.util.List<Step> out = new java.util.ArrayList<>();
        java.util.List<Step> steps = mSteps.steps();
        for (int i = steps.size() - 1; i >= 0; i--) {
            Step step = steps.get(i);
            if (step.kind != Kind.REVERT && !step.taken) out.add(step);
        }
        return out;
    }

    /** Whether the visit added Home page {@code id}, and Revert has still to take it away. */
    public boolean takesBack(int id) {
        for (Step step : standing()) if (step.kind == Kind.ADD_HOME && idNow(step.id) == idNow(id)) return true;
        return false;
    }

    /** Whether Revert has still to take a Home page away. */
    public boolean homePagesChanged() {
        for (Step step : standing()) if (step.kind == Kind.ADD_HOME) return true;
        return false;
    }

    /** Home page {@code id} went with the last widget on it, and stands as {@code now} with its widgets back. */
    public void homePageCameBack(int id, int now) {
        if (mJournal != null) standsAs(id, now);
    }

    /** The wall id of the Home page once known as {@code id}: one put back has a new one. */
    public int homePageNow(int id) {
        return idNow(id);
    }

    @Override public boolean revertAll() {
        // Should one refuse, Undo passes over those that went back.
        boolean all = takeStanding(new java.util.ArrayList<>(), new java.util.ArrayList<>());
        if (all) mSteps.clear();
        return all;
    }

    @Override public boolean waitsForWidgets() {
        return mHeldByContents;
    }

    @Override public void forget(long token) {
        mSteps.forget(token);
    }

    @Override public boolean survivesRebuild() {
        // Under edit mode the visit's steps are parked over the rebuild (park, then attach).
        return true;
    }
}
