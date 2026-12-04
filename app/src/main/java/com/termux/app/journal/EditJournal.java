package com.termux.app.journal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The one Undo history of edit mode. Every domain (edit mode's looks, the widgets, the Dock, page
 * order, the wallpaper picture) keeps its own model of what a step is; the journal only records,
 * in the order they were made, which domain made each step ({@link Domain#id()} and a token the
 * domain handed out), and gives Undo back to that domain. Revert asks every domain that has steps
 * to revert. Pure: no Android types, and the screen's thread owns it.
 *
 * <p>Rules the domains rely on:
 * <ul>
 * <li>Bounded: at most {@link #MAX_ENTRIES} entries. Past it the oldest entry goes and its domain
 * is told ({@link Domain#forget}); a domain must tolerate its oldest step being forgotten.</li>
 * <li>A step that went away on its own (set from outside and kept there, joined into the step
 * before it, undone through the domain's own button) leaves a dead entry: {@link Domain#hasStep}
 * says false, and the journal skips and drops it. This is how the "set from outside stays" rule
 * stays inside the looks domain (EditSession).</li>
 * <li>After a rebuild ({@link #save}, {@link #restore}) only the entries of domains whose
 * {@link Domain#survivesRebuild()} is true remain, in their order. Entries of in-memory domains
 * (the widgets, the Dock editor's session) are dropped: their steps went with the window.
 * Restored entries wait until their domain registers, and are dropped if its new instance does not
 * hold the step.</li>
 * </ul>
 */
public final class EditJournal {

    /** How many steps Undo holds across all domains; the oldest is let go past it. */
    public static final int MAX_ENTRIES = 50;

    /** Domain ids in use; any other id must avoid ',' and ':'. */
    public static final String DOMAIN_LOOKS = "looks";
    public static final String DOMAIN_WIDGETS = "widgets";
    public static final String DOMAIN_DOCK = "dock";
    public static final String DOMAIN_PAGES = "pages";
    public static final String DOMAIN_WALLPAPER = "wallpaper";

    /** One kind of change, with its own idea of a step. */
    public interface Domain {
        /** A stable name with no ',' or ':' in it. */
        @NonNull String id();

        /** Whether the step {@code token} (one this domain reported) can still be undone. */
        boolean hasStep(long token);

        /**
         * Undoes this domain's most recent step, which is the one the journal reached. False when
         * nothing was undone (the store refused); the journal then keeps the entry.
         */
        boolean undoLast();

        /** Puts back what this domain held when edit mode opened; a revert kept as a step is reported. */
        void revertAll();

        /** The journal let go of the step {@code token}, the oldest of this domain's: drop it. */
        void forget(long token);

        /** Whether the domain's steps outlive a rebuild of the window (carried as text). */
        boolean survivesRebuild();
    }

    private static final class Entry {
        @NonNull final String id;
        final long token;
        @Nullable Domain domain;

        Entry(@NonNull String id, long token, @Nullable Domain domain) {
            this.id = id;
            this.token = token;
            this.domain = domain;
        }

        boolean live() {
            return domain != null && domain.hasStep(token);
        }
    }

    /** Oldest first; the last entry is the next Undo. Restored entries may have no domain yet. */
    private final List<Entry> mEntries = new ArrayList<>();
    private final List<Domain> mDomains = new ArrayList<>();
    /** Whether the entries came from {@link #restore} and no step was recorded since. */
    private boolean mRestored;

    /**
     * Makes the domain known. A domain with the id of one registered before replaces it (a session
     * rebuilt after a recreate); entries that belong to that id move to the new instance.
     */
    public void register(@NonNull Domain domain) {
        for (int i = 0; i < mDomains.size(); i++) {
            if (mDomains.get(i).id().equals(domain.id())) mDomains.remove(i--);
        }
        mDomains.add(domain);
        for (Entry e : mEntries) if (e.id.equals(domain.id())) e.domain = domain;
    }

    /** A domain pushed a step: {@code token} is its handle for it. Call it once the step is kept. */
    public void recorded(@NonNull Domain domain, long token) {
        if (mRestored) {
            // Whatever a domain never claimed after the rebuild is not coming back.
            for (int i = mEntries.size() - 1; i >= 0; i--) {
                if (mEntries.get(i).domain == null) mEntries.remove(i);
            }
            mRestored = false;
        }
        mEntries.add(new Entry(domain.id(), token, domain));
        while (mEntries.size() > MAX_ENTRIES) {
            Entry oldest = mEntries.remove(0);
            if (oldest.domain != null) oldest.domain.forget(oldest.token);
        }
    }

    /** Drops entries whose step is gone. Restored entries still waiting for their domain stay. */
    private void prune() {
        for (int i = mEntries.size() - 1; i >= 0; i--) {
            Entry e = mEntries.get(i);
            if (e.domain != null && !e.live()) mEntries.remove(i);
        }
    }

    /** Drops what no domain will ever answer for: the entries that never found theirs. */
    private void pruneUnclaimed() {
        for (int i = mEntries.size() - 1; i >= 0; i--) {
            if (mEntries.get(i).domain == null) mEntries.remove(i);
        }
    }

    public boolean canUndo() {
        return size() > 0;
    }

    /** How many steps Undo can take back across every domain. */
    public int size() {
        prune();
        pruneUnclaimed();
        return mEntries.size();
    }

    /**
     * Takes back the latest step of whichever domain made it. False when there is none, or the
     * domain declined (its entry stays).
     */
    public boolean undo() {
        if (size() == 0) return false;
        Entry top = mEntries.get(mEntries.size() - 1);
        if (!top.domain.undoLast()) return false;
        mEntries.remove(top);
        return true;
    }

    /**
     * Puts every domain that has steps back to how it was when edit mode opened. The history is
     * emptied first; a domain that keeps its revert as a step reports it, so Undo right after
     * Revert takes that domain's revert back. False when there was nothing to revert.
     */
    public boolean revert() {
        if (size() == 0) return false;
        List<Domain> asked = new ArrayList<>();
        for (int i = mEntries.size() - 1; i >= 0; i--) {
            Domain d = mEntries.get(i).domain;
            if (!asked.contains(d)) asked.add(d);
        }
        mEntries.clear();
        for (Domain d : asked) d.revertAll();
        return true;
    }

    /** Edit mode closed: the history ends. */
    public void clear() {
        mEntries.clear();
        mRestored = false;
    }

    // ---------------------------------------------------------------- surviving a rebuild

    /**
     * The order as text for the window about to be rebuilt: "id:token,id:token", oldest first, only
     * the entries of domains whose steps survive a rebuild. Empty when there are none.
     */
    @NonNull
    public String save() {
        prune();
        StringBuilder out = new StringBuilder();
        for (Entry e : mEntries) {
            if (e.domain != null && !e.domain.survivesRebuild()) continue;
            if (out.length() > 0) out.append(',');
            out.append(e.id).append(':').append(e.token);
        }
        return out.toString();
    }

    /**
     * Reads {@link #save}'s text into the journal, replacing its entries. Each entry joins its
     * domain when that is registered (before or after this call) and is dropped if no domain claims
     * it by the next recorded step or Undo, or if the domain's new instance no longer holds the
     * step. Malformed text leaves the journal empty.
     */
    public void restore(@Nullable String saved) {
        clear();
        if (saved == null || saved.isEmpty()) return;
        List<Entry> read = new ArrayList<>();
        for (String part : saved.split(",", -1)) {
            int colon = part.indexOf(':');
            if (colon <= 0) return;
            long token;
            try {
                token = Long.parseLong(part.substring(colon + 1));
            } catch (NumberFormatException e) {
                return;
            }
            String id = part.substring(0, colon);
            Domain domain = null;
            for (Domain d : mDomains) if (d.id().equals(id)) domain = d;
            read.add(new Entry(id, token, domain));
        }
        mEntries.addAll(read);
        mRestored = true;
    }
}
