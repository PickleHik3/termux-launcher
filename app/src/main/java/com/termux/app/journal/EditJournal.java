package com.termux.app.journal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The one Undo history of edit mode. Every domain (edit mode's looks, the widgets, the Dock, page
 * order, the wallpaper picture) keeps its own model of what a step is; the journal only records,
 * in the order they were made, which domain made each step ({@link Domain#id()} and a token the
 * domain handed out), and gives Undo back to that domain. Revert ({@link #revertAsStep}) is one more
 * step on top of the others, so Undo takes it back and then goes on through what came before it;
 * leaving without keeping ({@link #revert}) ends the history instead. Pure: no Android types, and the screen's thread owns it.
 *
 * <p>Rules the domains rely on:
 * <ul>
 * <li>Bounded: at most {@link #MAX_ENTRIES} entries. Past it the oldest entry goes and its domain
 * is told ({@link Domain#forget}); a domain must tolerate its oldest step being forgotten.</li>
 * <li>A step that went away on its own (set from outside and kept there, joined into the step
 * before it, undone through the domain's own button) leaves a dead entry: {@link Domain#hasStep}
 * says false, and the journal skips and drops it. This is how the "set from outside stays" rule
 * stays inside the looks domain (EditSession).</li>
 * <li>One edit that several domains take part in is one step: what they record inside {@link
 * #grouped} is a group, and one Undo takes the whole group back, so no state the user never had is
 * shown between its parts. A Revert is such a group. A group survives a rebuild.</li>
 * <li>After a rebuild ({@link #save}, {@link #restore}) only the entries of domains whose
 * {@link Domain#survivesRebuild()} is true remain, in their order. Entries of in-memory domains
 * that do not say so (the wallpaper's) are dropped: their steps went with the window. The widgets,
 * the Dock, the pages and the keyboard's keys park theirs over the rebuild and take them back
 * when restored entries {@link #awaits} them.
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

        /**
         * Puts back what this domain held when edit mode opened, whatever is left of its step
         * history, for good: edit mode is being left. True when done (or there was nothing to put
         * back), false when the store refused and the domain still holds its edits.
         */
        boolean revertAll();

        /**
         * The Revert button: puts back what this domain held when edit mode opened as one more
         * step, reported as any other, whose undo brings the edits back. The steps before it stay.
         * Reports nothing when nothing differs. False as for {@link #revertAll}.
         */
        boolean revertAsStep();

        /** Whether what this domain refused in the last Revert can go once the widgets are back. */
        default boolean waitsForWidgets() {
            return false;
        }

        /** One Undo is over, every part of its step, whichever domains it was. */
        default void undone() {
        }

        /** The journal let go of the step {@code token}: drop it. */
        void forget(long token);

        /** Whether the domain's steps outlive a rebuild of the window (carried as text). */
        boolean survivesRebuild();
    }

    private static final class Entry {
        @NonNull final String id;
        final long token;
        @Nullable Domain domain;
        /** The entry recorded just before this one in the same group, or null: it goes back with this. */
        @Nullable Entry partner;
        /** Its domain's part of a Revert: that domain's entries before it are no change any more. */
        boolean revert;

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
    /** Every domain that recorded a step since {@link #clear}, even after its steps left the window. */
    private final List<Domain> mTouched = new ArrayList<>();
    /** Whether the entries came from {@link #restore} and no step was recorded since. */
    private boolean mRestored;
    private boolean mJoining;
    /** Domains a rebuilt window's journal had touched, waiting for them to register again. */
    private final List<String> mPendingTouched = new ArrayList<>();
    /** The entry the group under way recorded last, or null while none is open or none was recorded. */
    @Nullable private Entry mGroupLast;
    private boolean mGrouping;
    /** A revert is under way: the bound waits for it, so a kept revert step never evicts a refused domain's step. */
    private boolean mReverting;
    /** What the Revert under way has recorded. */
    private final List<Entry> mRevertEntries = new ArrayList<>();
    /** Runs when the steps change; see {@link #listen}. */
    @Nullable private Runnable mListener;

    /**
     * {@code changed} runs each time the steps Undo can take change: one was made, taken back or
     * reverted, or went on its own. It may run in the middle of the edit that made the step, so it
     * reads the journal only once that edit is over. Null for nobody.
     */
    public void listen(@Nullable Runnable changed) {
        mListener = changed;
    }

    /** A domain's steps went on their own, by no Undo or Revert of the journal's ({@link Domain#hasStep}). */
    public void stepsWent() {
        tell();
    }

    private void tell() {
        if (mListener != null) mListener.run();
    }

    /**
     * Makes the domain known. A domain with the id of one registered before replaces it (a session
     * rebuilt after a recreate); entries that belong to that id move to the new instance.
     */
    public void register(@NonNull Domain domain) {
        for (int i = 0; i < mDomains.size(); i++) {
            if (mDomains.get(i).id().equals(domain.id())) mDomains.remove(i--);
        }
        for (int i = 0; i < mTouched.size(); i++) {
            if (mTouched.get(i).id().equals(domain.id())) mTouched.set(i, domain);
        }
        mDomains.add(domain);
        for (int i = mEntries.size() - 1; i >= 0; i--) {
            Entry e = mEntries.get(i);
            if (!e.id.equals(domain.id())) continue;
            // Only restored entries wait for a domain; another live instance's tokens are its own
            // and mean nothing to this one.
            if (e.domain == null) {
                e.domain = domain;
                // A domain that takes back carried steps has changed something this visit, even
                // when Undo then walks all of them off the list.
                if (!mTouched.contains(domain)) mTouched.add(domain);
            } else if (e.domain != domain) {
                mEntries.remove(i);
            }
        }
        if (mPendingTouched.remove(domain.id()) && !mTouched.contains(domain)) mTouched.add(domain);
        tell();
    }

    /**
     * The domain goes away (detached, or its window ended): it and its entries leave the journal,
     * so the journal can never undo into a domain that no longer reports.
     */
    public void unregister(@NonNull Domain domain) {
        mDomains.remove(domain);
        mTouched.remove(domain);
        for (int i = mEntries.size() - 1; i >= 0; i--) {
            if (mEntries.get(i).domain == domain) mEntries.remove(i);
        }
        tell();
    }

    /** Whether the newest live entry is this domain's step {@code token}. */
    public boolean isNewest(@NonNull Domain domain, long token) {
        if (size() == 0) return false;
        Entry top = mEntries.get(mEntries.size() - 1);
        return top.domain == domain && top.token == token;
    }

    /**
     * Runs {@code join}, in which edit mode's domains register one after the other. One can record a
     * step as it joins, for an add that landed while the window was rebuilt: the carried steps of
     * those still to come wait for them.
     */
    public void joining(@NonNull Runnable join) {
        mJoining = true;
        try {
            join.run();
        } finally {
            mJoining = false;
        }
    }

    /** A domain has a change on its way that is no step yet: a Revert asks it too. */
    public void touched(@NonNull Domain domain) {
        if (!mTouched.contains(domain)) mTouched.add(domain);
    }

    /** A domain pushed a step: {@code token} is its handle for it. Call it once the step is kept. */
    public void recorded(@NonNull Domain domain, long token) {
        if (mRestored && !mJoining) {
            // Whatever a domain never claimed after the rebuild is not coming back.
            pruneUnclaimed();
            mRestored = false;
        }
        // Entries whose step is gone must not push out live ones, so they go before the bound.
        prune();
        touched(domain);
        Entry entry = new Entry(domain.id(), token, domain);
        if (mGrouping) {
            entry.partner = mGroupLast;
            mGroupLast = entry;
        }
        if (mReverting) {
            entry.revert = true;
            mRevertEntries.add(entry);
        }
        mEntries.add(entry);
        if (!mReverting) bound();
        tell();
    }

    /**
     * Runs {@code edit}, which records steps of one or more domains: they are one step for Undo.
     * A step the edit records nobody else's joins; with one recorded it is an ordinary step.
     */
    public void grouped(@NonNull Runnable edit) {
        if (mGrouping) {
            edit.run();
            return;
        }
        mGrouping = true;
        mGroupLast = null;
        try {
            edit.run();
        } finally {
            mGrouping = false;
            mGroupLast = null;
        }
    }

    /** Lets the oldest entries go past {@link #MAX_ENTRIES}, telling their domains. */
    private void bound() {
        bound(null);
    }

    /**
     * As {@link #bound()}, but the steps of the domains in {@code keep} (those a revert could not
     * put back) are not let go: the oldest other entry goes, and with none the list stays long
     * until a later step or revert settles it.
     */
    private void bound(@Nullable List<Domain> keep) {
        while (mEntries.size() > MAX_ENTRIES) {
            int at = -1;
            for (int i = 0; i < mEntries.size() && at < 0; i++) {
                Domain d = mEntries.get(i).domain;
                if (keep == null || d == null || !keep.contains(d)) at = i;
            }
            if (at < 0) return;
            Entry oldest = mEntries.remove(at);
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
        if (mJoining) return;
        for (int i = mEntries.size() - 1; i >= 0; i--) {
            if (mEntries.get(i).domain == null) mEntries.remove(i);
        }
    }

    public boolean canUndo() {
        return size() > 0;
    }

    /**
     * How many steps stand since edit mode opened or, after a Revert, since that. The steps of a
     * domain that refused the Revert still stand, so they still count.
     */
    public int changes() {
        size();
        int count = 0;
        java.util.Set<String> reverted = new java.util.HashSet<>();
        for (int i = mEntries.size() - 1; i >= 0; i--) {
            Entry e = mEntries.get(i);
            if (e.revert) reverted.add(e.id);
            else if (!reverted.contains(e.id)) count++;
        }
        return count;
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
        // The rest of its group goes back with it, newest first; one that declines stays.
        Entry partner = top.partner;
        while (partner != null && partner.live() && mEntries.contains(partner)
                && partner.domain.undoLast()) {
            mEntries.remove(partner);
            partner = partner.partner;
        }
        for (Domain d : new ArrayList<>(mDomains)) d.undone();
        tell();
        return true;
    }

    /** What {@link #revert} did. */
    public enum RevertResult {
        /** No domain had changed anything. */
        NOTHING,
        /** Every domain that changed something is back to how it opened. */
        DONE,
        /** At least one domain could not be put back; its steps are still in the history. */
        REFUSED
    }

    /**
     * The Revert button: every domain that changed something since edit mode opened goes back to
     * how it was then, as one step. Undo brings all of it back, then goes on through the steps
     * before it. A domain that refuses keeps its edits and the result is {@link
     * RevertResult#REFUSED}; the others are reverted regardless.
     */
    @NonNull
    public RevertResult revertAsStep() {
        List<Domain> asked = changed();
        if (asked.isEmpty()) return RevertResult.NOTHING;
        // The wallpaper's part goes first, so it is the last Undo reaches: a photo comes back on a
        // worker, and its step answers only later.
        asked.sort(java.util.Comparator.comparing(d -> !DOMAIN_WALLPAPER.equals(d.id())));
        List<Domain> refusing = new ArrayList<>();
        mReverting = true;
        mRevertEntries.clear();
        try {
            grouped(() -> refusing.addAll(putBack(asked, Domain::revertAsStep)));
            settle(asked, refusing);
        } finally {
            mReverting = false;
            mRevertEntries.clear();
        }
        bound(refusing);
        tell();
        return refusing.isEmpty() ? RevertResult.DONE : RevertResult.REFUSED;
    }

    /**
     * Asks each domain with {@code back}; those that refused. The widgets and the pages wait for
     * each other, so they take turns: the widgets first, since an added page goes only once nothing
     * stands on it and what a removed page held may need the place of a widget added since; then the
     * pages; then the widgets again, for the pages that are there only now. Another round only when
     * a page still held something.
     */
    @NonNull
    private static List<Domain> putBack(@NonNull List<Domain> asked,
                                        @NonNull java.util.function.Predicate<Domain> back) {
        Domain pages = null;
        Domain widgets = null;
        for (Domain d : asked) {
            if (DOMAIN_PAGES.equals(d.id())) pages = d;
            if (DOMAIN_WIDGETS.equals(d.id())) widgets = d;
        }
        List<Domain> refusing = new ArrayList<>();
        for (Domain d : asked) {
            if (d == pages && widgets != null) continue;
            boolean done = back.test(d);
            if (d == widgets && pages != null) {
                boolean pagesDone = false;
                for (int round = 0; round < PAGE_ROUNDS && !pagesDone; round++) {
                    pagesDone = back.test(pages);
                    done = back.test(widgets);
                    if (!pagesDone && !pages.waitsForWidgets()) break;
                }
                if (!pagesDone) refusing.add(pages);
            }
            if (!done) refusing.add(d);
        }
        return refusing;
    }

    /** How often {@link #putBack} lets the pages wait for the widgets before it gives up. */
    private static final int PAGE_ROUNDS = 3;

    /**
     * What a Revert leaves of the steps before it. A domain that refused still holds its edits, so
     * what it did put back is a step like any other. One with nothing to put back is as it opened,
     * its steps having cancelled out: they go, so nothing is left to count.
     */
    private void settle(@NonNull List<Domain> asked, @NonNull List<Domain> refusing) {
        for (Domain d : asked) {
            boolean recorded = false;
            for (Entry e : mRevertEntries) {
                if (e.domain != d) continue;
                recorded = true;
                if (refusing.contains(d)) e.revert = false;
            }
            if (recorded || refusing.contains(d)) continue;
            for (int i = mEntries.size() - 1; i >= 0; i--) {
                Entry e = mEntries.get(i);
                if (e.domain != d) continue;
                if (e.revert) break;
                mEntries.remove(i);
                d.forget(e.token);
            }
        }
    }

    /** Every domain with something to put back, the newest step's first. */
    @NonNull
    private List<Domain> changed() {
        size();
        List<Domain> out = new ArrayList<>();
        for (int i = mEntries.size() - 1; i >= 0; i--) {
            Domain d = mEntries.get(i).domain;
            if (d != null && !out.contains(d)) out.add(d);
        }
        for (Domain d : mTouched) if (!out.contains(d)) out.add(d);
        return out;
    }

    /**
     * Edit mode is left without keeping: every domain that changed something since it opened goes
     * back to how it was then, including a domain whose steps have all left the bounded history, and
     * its steps go. A domain that refuses keeps its entries (Undo still works for it) and the result
     * is {@link RevertResult#REFUSED}; the others are reverted regardless.
     */
    @NonNull
    public RevertResult revert() {
        List<Domain> asked = changed();
        if (asked.isEmpty()) return RevertResult.NOTHING;
        List<Domain> refusing;
        List<Entry> before = new ArrayList<>(mEntries);
        mReverting = true;
        mRevertEntries.clear();
        try {
            refusing = putBack(asked, Domain::revertAll);
            // Only now: one asked twice may have refused the second time.
            before.removeIf(e -> !asked.contains(e.domain) || refusing.contains(e.domain));
            mEntries.removeAll(before);
            for (Domain d : asked) if (!refusing.contains(d)) mTouched.remove(d);
            // The domain lets go of the steps the journal no longer offers.
            for (Entry e : before) if (e.domain.hasStep(e.token)) e.domain.forget(e.token);
        } finally {
            mReverting = false;
            mRevertEntries.clear();
        }
        bound(refusing);
        tell();
        return refusing.isEmpty() ? RevertResult.DONE : RevertResult.REFUSED;
    }

    /** Edit mode closed: the history ends. */
    public void clear() {
        mEntries.clear();
        mTouched.clear();
        mPendingTouched.clear();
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
        Entry written = null;
        for (Entry e : mEntries) {
            if (e.domain != null && !e.domain.survivesRebuild()) continue;
            if (out.length() > 0) out.append(',');
            out.append(e.id).append(':').append(e.token);
            if (e.revert) out.append(REVERT);
            // Joined only where its partner is the entry written just before it.
            if (e.partner != null && e.partner == written) out.append(JOINED);
            written = e;
        }
        // The domains touched since opening, so Revert after the rebuild still asks one whose
        // steps all left the bounded window.
        StringBuilder touched = new StringBuilder();
        for (Domain d : mTouched) {
            // A domain with an entry carried is asked anyway; only one whose steps all went is named.
            if (!d.survivesRebuild() || carries(d)) continue;
            if (touched.length() > 0) touched.append(',');
            touched.append(d.id());
        }
        for (String id : mPendingTouched) {
            if (touched.length() > 0) touched.append(',');
            touched.append(id);
        }
        if (touched.length() > 0) out.append(TOUCHED).append(touched);
        return out.toString();
    }

    /**
     * Whether the domain {@code id} has steps or a touched mark carried over a rebuild ({@link
     * #restore}) still waiting for it to register: a domain that keeps its steps in memory takes
     * them back only then.
     */
    public boolean awaits(@NonNull String id) {
        for (Entry e : mEntries) if (e.domain == null && e.id.equals(id)) return true;
        return mPendingTouched.contains(id);
    }

    private boolean carries(@NonNull Domain domain) {
        for (Entry e : mEntries) if (e.domain == domain) return true;
        return false;
    }

    /** Parts {@link #save}'s entries from the ids of the domains touched. */
    private static final char TOUCHED = '/';
    /** Ends an entry of {@link #save}'s text that goes back with the entry before it. */
    private static final char JOINED = '+';
    /** Follows the token of an entry of {@link #save}'s text that is part of a Revert. */
    private static final char REVERT = '~';

    /**
     * Reads {@link #save}'s text into the journal, replacing its entries. Each entry joins its
     * domain when that is registered (before or after this call) and is dropped if no domain claims
     * it by the next recorded step or Undo, or if the domain's new instance no longer holds the
     * step. Malformed text leaves the journal empty.
     */
    public void restore(@Nullable String saved) {
        clear();
        if (saved == null || saved.isEmpty()) return;
        int cut = saved.indexOf(TOUCHED);
        String touched = cut < 0 ? "" : saved.substring(cut + 1);
        if (cut >= 0) saved = saved.substring(0, cut);
        List<Entry> read = new ArrayList<>();
        for (String part : saved.isEmpty() ? new String[0] : saved.split(",", -1)) {
            int colon = part.indexOf(':');
            if (colon <= 0) return;
            long token;
            boolean joined = part.endsWith(String.valueOf(JOINED));
            if (joined) part = part.substring(0, part.length() - 1);
            boolean revert = part.endsWith(String.valueOf(REVERT));
            if (revert) part = part.substring(0, part.length() - 1);
            try {
                token = Long.parseLong(part.substring(colon + 1));
            } catch (NumberFormatException e) {
                return;
            }
            String id = part.substring(0, colon);
            Domain domain = null;
            for (Domain d : mDomains) if (d.id().equals(id)) domain = d;
            Entry entry = new Entry(id, token, domain);
            entry.revert = revert;
            if (joined && !read.isEmpty()) entry.partner = read.get(read.size() - 1);
            read.add(entry);
        }
        mEntries.addAll(read);
        for (Entry e : read) if (e.domain != null && !mTouched.contains(e.domain)) mTouched.add(e.domain);
        for (String id : touched.split(",")) {
            if (id.isEmpty()) continue;
            Domain known = null;
            for (Domain d : mDomains) if (d.id().equals(id)) known = d;
            if (known == null) {
                if (!mPendingTouched.contains(id)) mPendingTouched.add(id);
            } else if (!mTouched.contains(known)) {
                mTouched.add(known);
            }
        }
        mRestored = true;
    }
}
