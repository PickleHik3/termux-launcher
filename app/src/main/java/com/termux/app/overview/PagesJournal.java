package com.termux.app.overview;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.journal.EditJournal;
import com.termux.app.journal.StepStack;

/**
 * The pages' domain in edit mode's one Undo history ({@link EditJournal#DOMAIN_PAGES}): each
 * move, add and removal of an empty page is one step, held as the move that takes it back. Undo
 * takes the newest back; Revert takes them all back, so the pages stand in the order they opened
 * in. Removing a page that holds something is not a step: what it held is gone for good, and the
 * question before it says so. Pure over {@link Ops}.
 */
public final class PagesJournal implements EditJournal.Domain {

    /** What the pages do, by index (Home's pages from 0, Workspaces from 1). */
    public interface Ops {
        /** Home page {@code from} goes to index {@code to}; false when it stayed. */
        boolean moveHomePage(int from, int to);
        /** Workspace {@code from} goes to number {@code to}; false when it stayed. */
        boolean moveWorkspace(int from, int to);
        /** A blank Home page stands at index {@code at} (past the last: at the end); its index, or -1. */
        int addHomePage(int at);
        /** Home page {@code index} goes when it is empty; false when it is not or stayed. */
        boolean removeEmptyHomePage(int index);
        /** Workspace {@code number} closes when only its one fresh window is in it; false otherwise. */
        boolean removeFreshWorkspace(int number);
    }

    private enum Kind { MOVE_HOME, MOVE_WORKSPACE, ADD_HOME, ADD_WORKSPACE, REMOVE_HOME }

    private static final class Step {
        final Kind kind;
        final int a;
        final int b;

        Step(Kind kind, int a, int b) {
            this.kind = kind;
            this.a = a;
            this.b = b;
        }
    }

    @NonNull private final Ops mOps;
    @NonNull private final StepStack<Step> mSteps = new StepStack<>();
    @Nullable private EditJournal mJournal;

    public PagesJournal(@NonNull Ops ops) {
        mOps = ops;
    }

    /** Joins {@code journal} (a new visit), dropping the steps of the last; null leaves it. */
    public void attach(@Nullable EditJournal journal) {
        if (mJournal == journal) return;
        if (mJournal != null) mJournal.unregister(this);
        mJournal = journal;
        mSteps.clear();
        if (journal != null) journal.register(this);
    }

    public void movedHomePage(int from, int to) {
        record(new Step(Kind.MOVE_HOME, from, to));
    }

    public void movedWorkspace(int from, int to) {
        record(new Step(Kind.MOVE_WORKSPACE, from, to));
    }

    public void addedHomePage(int index) {
        record(new Step(Kind.ADD_HOME, index, 0));
    }

    public void addedWorkspace(int number) {
        record(new Step(Kind.ADD_WORKSPACE, number, 0));
    }

    public void removedEmptyHomePage(int index) {
        record(new Step(Kind.REMOVE_HOME, index, 0));
    }

    private void record(@NonNull Step step) {
        EditJournal journal = mJournal;
        if (journal == null) return;
        journal.recorded(this, mSteps.push(step));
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

    private boolean take(@NonNull Step step) {
        switch (step.kind) {
            case MOVE_HOME: return mOps.moveHomePage(step.b, step.a);
            case MOVE_WORKSPACE: return mOps.moveWorkspace(step.b, step.a);
            case ADD_HOME: return mOps.removeEmptyHomePage(step.a);
            case ADD_WORKSPACE: return mOps.removeFreshWorkspace(step.a);
            case REMOVE_HOME: return mOps.addHomePage(step.a) >= 0;
            default: return false;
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
        return false;
    }
}
