package com.termux.app.things;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What is selected in edit mode, by thing id, oldest first. A tap {@link #select selects} one thing
 * alone; a hold {@link #add adds} one more (the newest is the {@link #primary}, whose path the bar
 * shows and whose card is up); a tap on empty space {@link #clear clears}. Pure.
 */
public final class Selection {

    @NonNull private final ArrayList<String> mIds = new ArrayList<>();
    /** Bumped on every change, so a reader can tell whether it moved since it last looked. */
    private int mVersion;
    /** Something stands over what is selected: it stays selected, and nothing is drawn on it. */
    private boolean mCovered;

    /** Selects {@code id} alone; false when it already stood alone. */
    public boolean select(@NonNull String id) {
        if (mIds.size() == 1 && mIds.get(0).equals(id)) return false;
        mIds.clear();
        mIds.add(id);
        mVersion++;
        return true;
    }

    /**
     * Adds {@code id} to what is selected and makes it the newest; a thing already selected only
     * becomes the newest. False when nothing changed.
     */
    public boolean add(@NonNull String id) {
        int at = mIds.indexOf(id);
        if (at == mIds.size() - 1 && at >= 0) return false;
        if (at >= 0) mIds.remove(at);
        mIds.add(id);
        mVersion++;
        return true;
    }

    /** Takes {@code id} out; false when it was not selected. */
    public boolean remove(@NonNull String id) {
        if (!mIds.remove(id)) return false;
        mVersion++;
        return true;
    }

    /** Clears the selection; false when it was empty. */
    public boolean clear() {
        if (mIds.isEmpty()) return false;
        mIds.clear();
        mVersion++;
        return true;
    }

    /** The newest selected thing, or null when nothing is selected. */
    @Nullable
    public String primary() {
        return mIds.isEmpty() ? null : mIds.get(mIds.size() - 1);
    }

    public boolean contains(@Nullable String id) {
        return id != null && mIds.contains(id);
    }

    public boolean isEmpty() {
        return mIds.isEmpty();
    }

    public int size() {
        return mIds.size();
    }

    /** The selected ids, oldest first; a view that does not change with the selection. */
    @NonNull
    public List<String> ids() {
        return Collections.unmodifiableList(new ArrayList<>(mIds));
    }

    public int version() {
        return mVersion;
    }

    /** Says whether something covers the things; false when that is no news. */
    public boolean cover(boolean covered) {
        if (mCovered == covered) return false;
        mCovered = covered;
        return true;
    }

    /** Whether rings, handles and tags stay away for now, though the selection stands. */
    public boolean covered() {
        return mCovered;
    }
}
