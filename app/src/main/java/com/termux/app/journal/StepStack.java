package com.termux.app.journal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A domain's own Undo steps (whole-layout snapshots, for the widgets and the Dock), each with the
 * token {@link EditJournal} knows it by. Tokens only grow, so a token never names two steps.
 * Oldest first; the last is the next Undo. Not thread-safe.
 */
public final class StepStack<T> {

    private final List<T> mSteps = new ArrayList<>();
    private final List<Long> mTokens = new ArrayList<>();
    private long mNext = 1;

    /** Adds a step at the end and returns its token. */
    public long push(@NonNull T step) {
        mSteps.add(step);
        mTokens.add(mNext);
        return mNext++;
    }

    public boolean isEmpty() {
        return mSteps.isEmpty();
    }

    public int size() {
        return mSteps.size();
    }

    @Nullable
    public T peekLast() {
        return mSteps.isEmpty() ? null : mSteps.get(mSteps.size() - 1);
    }

    /** The steps, oldest first; a copy. */
    @NonNull
    public List<T> steps() {
        return new ArrayList<>(mSteps);
    }

    /** The token of the last step, or 0 when there is none. */
    public long lastToken() {
        return mTokens.isEmpty() ? 0 : mTokens.get(mTokens.size() - 1);
    }

    @Nullable
    public T removeLast() {
        if (mSteps.isEmpty()) return null;
        mTokens.remove(mTokens.size() - 1);
        return mSteps.remove(mSteps.size() - 1);
    }

    /** Lets go of the oldest step. */
    public void removeFirst() {
        if (mSteps.isEmpty()) return;
        mSteps.remove(0);
        mTokens.remove(0);
    }

    /** A copy holding the same steps under the same tokens; it hands out tokens after them. */
    @NonNull
    public StepStack<T> copy() {
        StepStack<T> copy = new StepStack<>();
        copy.copyFrom(this);
        return copy;
    }

    /** Takes {@code other}'s steps, their tokens and its next token in place of its own. */
    public void copyFrom(@NonNull StepStack<T> other) {
        if (other == this) return;
        mSteps.clear();
        mTokens.clear();
        mSteps.addAll(other.mSteps);
        mTokens.addAll(other.mTokens);
        mNext = other.mNext;
    }

    public void clear() {
        mSteps.clear();
        mTokens.clear();
    }

    public boolean has(long token) {
        return mTokens.contains(token);
    }

    /** Puts {@code change} of each step in its place; tokens and order stay. */
    public void replaceAll(@NonNull java.util.function.UnaryOperator<T> change) {
        mSteps.replaceAll(change);
    }

    /** Drops the step with this token, wherever it is; false when it is not here. */
    public boolean forget(long token) {
        int index = mTokens.indexOf(token);
        if (index < 0) return false;
        mTokens.remove(index);
        mSteps.remove(index);
        return true;
    }
}
