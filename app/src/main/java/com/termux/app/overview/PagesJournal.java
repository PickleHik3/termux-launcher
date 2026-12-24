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
 * by its own id (not by a pane it holds: panes move between Workspaces). Positions change under a step (another page went, Workspaces renumbered),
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
        /** How many items and floats Home page {@code index} holds. */
        int homePageContents(int index);
        /** Home page {@code index} goes when it is empty; false when it is not or stayed. */
        boolean removeEmptyHomePage(int index);
        /** Home page {@code index} goes with what is on it; false when it stayed. */
        boolean removeHomePage(int index);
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
        /**
         * What Home page {@code index} is, kept so it can be put back after it goes: its name, its
         * look and what it holds. Null when it cannot come back whole (an app's widget on it).
         */
        @Nullable Object keepHomePage(int index);
        /** Puts back a page {@link #keepHomePage} kept, at index {@code at}; its new wall id, or -1. */
        int putBackHomePage(@NonNull Object kept, int at);
    }

    private enum Kind {
        MOVE_HOME(true), MOVE_WORKSPACE(false), ADD_HOME(true), ADD_WORKSPACE(false), REMOVE_HOME(true),
        ADD_DISPLAY(false), REVERT(false);

        /** Whether it is a step of one of Home's pages. */
        final boolean home;

        Kind(boolean home) {
            this.home = home;
        }
    }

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
        /** The index or number it stood at before the step. */
        final int was;
        /** The Home pages that stood before a Home page then, by wall id, the nearest last. */
        @NonNull java.util.List<Integer> after = java.util.Collections.emptyList();
        /** What a removed Home page held. */
        @Nullable final Object kept;
        /** What a Revert took back, in the order it did: its undo makes each again, the last first. */
        @NonNull java.util.List<Undone> undone = java.util.Collections.emptyList();
        /** The steps a Revert covers, those with nothing left to take back too. */
        @NonNull java.util.List<Step> covers = java.util.Collections.emptyList();
        /** Under a Revert that took this step back: there is nothing of it to take now. */
        boolean taken;
        /** {@link PagesJournal#mStandIn} when a Home page was removed, or before a Revert. */
        int standIn = -1;

        Step(Kind kind, int id, long key, int was, @Nullable Object kept) {
            this(kind, id, key, 0, was, kept);
        }

        Step(Kind kind, int id, long key, long pane, int was, @Nullable Object kept) {
            this.kind = kind;
            this.id = id;
            this.key = key;
            this.pane = pane;
            this.was = was;
            this.kept = kept;
        }
    }

    /** A step a Revert took back, with what it takes to make it again. */
    private static final class Undone {
        final Step step;
        /** Where its page stood just before it was taken back; a stand-in, for a removed page it went for. */
        final int at;
        /** What an added Home page was, kept as it went, or that stand-in. */
        @Nullable final Object kept;
        /** {@link PagesJournal#mStandIn} just before it was taken back. */
        final int standIn;

        Undone(Step step, int at, @Nullable Object kept, int standIn) {
            this.step = step;
            this.at = at;
            this.kept = kept;
            this.standIn = standIn;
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
    /** A Home page put back by Undo: its wall id before it went, to the one it has now. */
    @NonNull private final Map<Integer, Integer> mPutBack = new HashMap<>();
    /** Added Workspaces whose first pane had not arrived when the step was made. */
    @NonNull private final java.util.List<Step> mPending = new java.util.ArrayList<>();
    /**
     * The page that stands in for none, by wall id: added, taken back, and still there because Home
     * had no other. It goes as a page removed before that is put back; -1 for none.
     */
    private int mStandIn = -1;
    /** The blank page {@link #makeAgain} added in this Undo of a Revert, so Home keeps one; -1 for none. */
    private int mPutIn = -1;
    /** The last page that came back without being the user's own empty one ({@link #homePageCameBack}); -1 for none. */
    private int mBlankBack = -1;
    /** The last Revert stopped at an added Home page, which goes only once nothing stands on it. */
    private boolean mHeldByContents;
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
        mStandIn = -1;
        mBlankBack = -1;
        mPending.clear();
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

    /** Home page {@code to} is the one that stood at {@code from}. */
    public void movedHomePage(int from, int to) {
        int id = mOps.homePageId(to);
        if (id >= 0) record(placed(new Step(Kind.MOVE_HOME, id, 0, from, null)));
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
        Step step = new Step(Kind.ADD_WORKSPACE, -1, 0, 0, number, null);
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
        long pane = mOps.freshPane(step.was);
        // A pane older than the step is the user's, moved in: never this step's to close.
        if (pane <= step.floor) return;
        long key = pane == 0 ? 0 : mOps.workspaceKey(step.was);
        if (key == 0) return;
        step.key = key;
        step.pane = pane;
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
        if (kept == null) return;
        Step step = placed(new Step(Kind.REMOVE_HOME, id, 0, index, kept));
        step.standIn = mStandIn;
        record(step);
    }

    /** {@code step} of a Home page with the pages it stood after, read now that it has moved or gone. */
    @NonNull
    private Step placed(@NonNull Step step) {
        java.util.List<Integer> others = homePagesBut(step.id);
        step.after = new java.util.ArrayList<>(others.subList(0, Math.min(step.was, others.size())));
        return step;
    }

    @NonNull
    private java.util.List<Integer> homePagesBut(int id) {
        java.util.List<Integer> others = new java.util.ArrayList<>();
        for (int i = 0; i < mOps.homePageCount(); i++) if (mOps.homePageId(i) != id) others.add(mOps.homePageId(i));
        return others;
    }

    /** Where {@code step}'s Home page goes back: after the nearest page it stood after that is still there. */
    private int placeOf(@NonNull Step step) {
        java.util.List<Integer> others = homePagesBut(idNow(step.id));
        for (int i = step.after.size() - 1; i >= 0; i--) {
            int at = others.indexOf(idNow(step.after.get(i)));
            if (at >= 0) return at + 1;
        }
        return 0;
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
            case MOVE_HOME: {
                int now = mOps.homePageIndex(idNow(step.id));
                if (now < 0) return true;
                int to = placeOf(step);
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
                if (alone(step)) {
                    // Home needs a page: this one is as good as gone.
                    mStandIn = idNow(step.id);
                    return true;
                }
                return now < 0 || mOps.removeEmptyHomePage(now);
            }
            case ADD_WORKSPACE: {
                resolve(step);
                // No pane ever arrived: there is nothing this step made to take back.
                if (step.pane == 0) return true;
                int now = mOps.workspaceNumber(step.key);
                return now <= 0 || mOps.removeFreshWorkspace(now, step.pane);
            }
            case ADD_DISPLAY: {
                // Gone since (removed from its menu): there is nothing to take back.
                com.termux.app.tiling.DisplayPlaceEdit display = mDisplay;
                if (display != null && mOps.workspaceNumber(step.key) > 0) display.removeDisplayPlace();
                return true;
            }
            case REMOVE_HOME: {
                if (step.kept == null) return false;
                int standIn = standInFor(step);
                int id = mOps.putBackHomePage(step.kept, placeOf(step));
                if (id < 0) return false;
                // The older steps that named the page find it under its new id.
                standsAs(step.id, id);
                if (standIn >= 0) mOps.removeEmptyHomePage(mOps.homePageIndex(standIn));
                mStandIn = step.standIn;
                return true;
            }
            case REVERT: {
                // One that could not be made again has nothing to take back.
                java.util.Set<Step> left = new java.util.HashSet<>();
                int stood = mStandIn;
                mPutIn = -1;
                for (int i = step.undone.size() - 1; i >= 0; i--) {
                    if (!makeAgain(step.undone.get(i))) left.add(step.undone.get(i).step);
                }
                dropPutIn();
                for (Step covered : step.covers) covered.taken = left.contains(covered);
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
        switch (step.kind) {
            case MOVE_HOME:
            case ADD_HOME: {
                int now = mOps.homePageIndex(idNow(step.id));
                if (now < 0) return null;
                return new Undone(step, now, step.kind == Kind.ADD_HOME ? mOps.keepHomePage(now) : null, mStandIn);
            }
            case REMOVE_HOME: {
                int standIn = mOps.homePageIndex(standInFor(step));
                return new Undone(step, standIn, standIn < 0 ? null : mOps.keepHomePage(standIn), mStandIn);
            }
            case ADD_WORKSPACE:
                resolve(step);
                if (step.pane == 0) return null;
                // fall through
            case MOVE_WORKSPACE:
            case ADD_DISPLAY: {
                int now = mOps.workspaceNumber(step.key);
                return now <= 0 ? null : new Undone(step, now, null, mStandIn);
            }
            default:
                return new Undone(step, step.was, null, mStandIn);
        }
    }

    /**
     * Makes a step a Revert took back again; one whose page is gone meanwhile is left. False when a
     * removed page could not go again, and so is Home's.
     */
    private boolean makeAgain(@NonNull Undone undone) {
        Step step = undone.step;
        switch (step.kind) {
            case MOVE_HOME: {
                int now = mOps.homePageIndex(idNow(step.id));
                int to = Math.min(undone.at, mOps.homePageCount() - 1);
                if (now >= 0 && now != to) mOps.moveHomePage(now, to);
                return true;
            }
            case ADD_HOME: {
                int id = undone.kept == null ? -1
                    : mOps.putBackHomePage(undone.kept, Math.min(undone.at, mOps.homePageCount()));
                if (id >= 0) standsAs(step.id, id);
                return true;
            }
            case REMOVE_HOME: {
                int now = mOps.homePageIndex(idNow(step.id));
                if (now < 0) return true;
                mStandIn = undone.standIn;
                if (undone.kept != null) {
                    int id = mOps.putBackHomePage(undone.kept, undone.at <= now ? undone.at : undone.at + 1);
                    if (id >= 0) standsAs(undone.standIn, id);
                }
                if (mOps.homePageCount() == 1) mStandIn = mPutIn = mOps.homePageId(mOps.addHomePage(1));
                return mOps.removeHomePage(mOps.homePageIndex(idNow(step.id)));
            }
            case MOVE_WORKSPACE:
                toNumber(mOps.workspaceNumber(step.key), undone.at);
                return true;
            case ADD_WORKSPACE: {
                long key = step.key;
                step.floor = mOps.newestPaneId();
                int number = mOps.addWorkspace();
                if (number <= 0) return true;
                toNumber(number, undone.at);
                step.key = 0;
                step.pane = 0;
                resolve(step);
                if (step.pane == 0) mPending.add(step);
                else named(key, step.key);
                return true;
            }
            case ADD_DISPLAY: {
                com.termux.app.tiling.DisplayPlaceEdit display = mDisplay;
                int number = display == null ? 0 : display.addDisplayPlace(undone.at);
                if (number > 0) named(step.key, mOps.workspaceKey(number));
                return true;
            }
            default:
                return true;
        }
    }

    /**
     * The blank page the Undo of a Revert put in goes when a later part of it gave Home another page;
     * still Home's only one, it is the stand-in, whatever that later part made of {@link #mStandIn}.
     * So is a blank page the widgets brought back, once no other is left beside it.
     */
    private void dropPutIn() {
        int now = mPutIn < 0 ? -1 : mOps.homePageIndex(mPutIn);
        int back = mBlankBack < 0 ? -1 : mOps.homePageIndex(idNow(mBlankBack));
        if (now >= 0 && mOps.homePageCount() == 1) mStandIn = mPutIn;
        else if (now >= 0 && mOps.removeEmptyHomePage(now) && mStandIn == mPutIn) mStandIn = -1;
        else if (back >= 0 && mOps.homePageCount() == 1 && mOps.homePageContents(back) <= 0) mStandIn = mBlankBack;
        mPutIn = -1;
        mBlankBack = -1;
    }

    /** The stand-in {@code stood} goes, Home having another page again, unless it was {@code before} the Revert too. */
    private void dropSince(int stood, int before) {
        int id = stood < 0 ? -1 : idNow(stood);
        int now = id < 0 || before >= 0 && idNow(before) == id || takesBack(id) ? -1 : mOps.homePageIndex(id);
        if (now < 0 || mOps.homePageCount() < 2 || !mOps.removeEmptyHomePage(now)) return;
        if (mStandIn >= 0 && idNow(mStandIn) == id) mStandIn = before;
    }

    /** The stand-in that goes as {@code step}'s removed page is put back, by wall id: none when it stood then too. */
    private int standInFor(@NonNull Step step) {
        int id = mStandIn < 0 ? -1 : idNow(mStandIn);
        int now = id < 0 ? -1 : mOps.homePageIndex(id);
        if (now < 0 || mOps.homePageContents(now) > 0 || takesBack(id)) return -1;
        return step.standIn >= 0 && idNow(step.standIn) == id ? -1 : id;
    }

    private void toNumber(int now, int at) {
        int to = Math.max(1, Math.min(at, mOps.workspaceCount()));
        if (now > 0 && now != to) mOps.moveWorkspace(now, to);
    }

    /** The Workspace every step knows as {@code key} is {@code now}: it closed and was made again. */
    private void named(long key, long now) {
        if (key == 0 || now == 0) return;
        for (Step step : mSteps.steps()) {
            if (step.key == key) step.key = now;
            for (Undone undone : step.undone) if (undone.step.key == key) undone.step.key = now;
        }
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
        Step revert = new Step(Kind.REVERT, -1, 0, 0, null);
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
        java.util.ArrayDeque<Step> left = new java.util.ArrayDeque<>(standing());
        java.util.Set<Step> putOff = new java.util.HashSet<>();
        boolean all = true;
        mHeldByContents = false;
        for (Step step = left.poll(); step != null; step = left.poll()) {
            if (mHeldByContents && !step.kind.home) continue;
            // The one page Home has can go once an older step has put another back.
            if (alone(step) && putOff.add(step)) {
                left.add(step);
                continue;
            }
            Undone again = undone(step);
            boolean stays = alone(step);
            if (!take(step)) {
                all = false;
                if (step.kind != Kind.ADD_HOME) break;
                // What is on it may belong on a page an older step puts back, so Home's go on.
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
        return stands(Kind.ADD_HOME, id);
    }

    /** Whether the visit removed Home page {@code id}, and Revert has still to put it back. */
    public boolean putsBack(int id) {
        return stands(Kind.REMOVE_HOME, id);
    }

    private boolean stands(Kind kind, int id) {
        for (Step step : standing()) if (step.kind == kind && idNow(step.id) == idNow(id)) return true;
        return false;
    }

    /** Whether Revert has still to take back a step of Home's pages. */
    public boolean homePagesChanged() {
        for (Step step : standing()) if (step.kind.home) return true;
        return false;
    }

    /**
     * Home page {@code id} went with the last widget on it, and stands as {@code now} with its widgets
     * back. {@code waits}: should it be empty, it is not the user's own; it only waits for this
     * history's turn.
     */
    public void homePageCameBack(int id, int now, boolean waits) {
        if (mJournal == null) return;
        standsAs(id, now);
        if (waits) mBlankBack = now;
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
