package com.termux.app.controlbar;

import com.termux.app.launcher.items.carry.DockDropPolicy;
import com.termux.app.launcher.items.carry.DockReorderPolicy;

/**
 * An app icon carried over Home's App deck under Trmx: one carried in from Home or the app drawer,
 * or one of the deck's own pins lifted off it. It answers where the icons on the page in view
 * stand while the gap is open, which way a rest at either end turns the page, and where in the
 * pin list the icon lands when it is let go. The timing and the parting are v1's dock row's
 * ({@link DockReorderPolicy}), the page spill and the edge turns {@link DockDropPolicy}'s. A rest
 * on the middle of a pin that can take the carried app ({@link #begin}'s {@code mergeable}) arms it
 * to take the app as a folder, as Home's icons do; a release then answers -1 and
 * {@link #mergeTarget} names the pin.
 *
 * <p>Pure: positions are the deck's own ({@link AppDeckLayout.Geometry}), times are passed in. One
 * instance serves every carry; {@link #begin} starts the next.
 */
public final class DeckDropModel {

    private static final boolean[] NO_MERGE = new boolean[0];

    /** Whether pin i (of the whole list) takes the carried app as a folder; reused. */
    private boolean[] mergeable = new boolean[8];
    /** The same for the page in view, as the reorder reads it; reused. */
    private boolean[] pageMergeable = new boolean[8];
    /** The pin the last release put the carried app into, or -1. */
    private int mergeTarget = -1;
    private final DockReorderPolicy reorder = new DockReorderPolicy();
    private int total;
    private int perPage = 1;
    private int page;
    /** The lifted pin's index in the whole list, or -1 for an icon from outside. */
    private int source = -1;
    private boolean active;

    /**
     * Starts a carry over the deck.
     *
     * @param total   how many pins the deck holds, the lifted one included
     * @param perPage how many a page holds
     * @param page    the page in view
     * @param source  the lifted pin's index, or -1 for an icon carried in from outside
     */
    public void begin(int total, int perPage, int page, int source) {
        begin(total, perPage, page, source, null);
    }

    /**
     * {@link #begin(int, int, int, int)}, where pin i takes the carried app as a folder when
     * {@code mergeable[i]} (read here, not kept; null for none).
     */
    public void begin(int total, int perPage, int page, int source, boolean[] mergeable) {
        int n = Math.max(0, total);
        if (this.mergeable.length < n) this.mergeable = new boolean[n];
        for (int i = 0; i < n; i++) {
            this.mergeable[i] = mergeable != null && i < mergeable.length && mergeable[i];
        }
        mergeTarget = -1;
        this.total = Math.max(0, total);
        this.perPage = Math.max(1, perPage);
        this.source = source >= 0 && source < this.total ? source : -1;
        this.active = true;
        turnTo(page);
    }

    /** The page in view changed under the carried icon: the gap starts again on that page. */
    public void turnTo(int page) {
        this.page = Math.max(0, Math.min(pageCount() - 1, page));
        int first = this.page * perPage;
        int onPage = Math.max(0, Math.min(perPage, total - first));
        int local = source >= first && source < first + onPage ? source - first : -1;
        if (pageMergeable.length < onPage) pageMergeable = new boolean[Math.max(onPage, perPage)];
        boolean any = false;
        for (int i = 0; i < onPage; i++) {
            pageMergeable[i] = first + i < mergeable.length && mergeable[first + i] && first + i != source;
            any |= pageMergeable[i];
        }
        reorder.begin(onPage, perPage, local, any ? pageMergeable : NO_MERGE);
    }

    /** Ends the carry: nothing is parted any more. */
    public void end() {
        active = false;
        reorder.leave();
    }

    public boolean active() {
        return active;
    }

    /** The icon left the deck: the gap goes back to where it started. */
    public void leave() {
        reorder.leave();
    }

    /** How many pages the deck shows during this carry. */
    public int pageCount() {
        return AppDeckLayout.pageCount(total, perPage);
    }

    public int page() {
        return page;
    }

    /**
     * The finger is at {@code x} (view pixels) over a deck whose first slot's left is
     * {@code firstSlotLeft} and whose targets are {@code targetPx} wide.
     *
     * @return whether the icons' places changed
     */
    public boolean hover(float x, float firstSlotLeft, float targetPx, long nowMs) {
        if (!active || !(targetPx > 0f)) return false;
        float along = Math.max(0f, x - firstSlotLeft);
        int slot = Math.min(perPage, (int) Math.floor(along / targetPx));
        float ratio = Math.max(0f, Math.min(1f, along / targetPx - slot));
        return reorder.hover(slot, ratio, nowMs);
    }

    /**
     * The finger is over {@code slot} of the page (0 to the page's count, from
     * {@link AppDeckLayout.Geometry#slotAt}), {@code ratio} of the way across it.
     *
     * @return whether the icons' places changed
     */
    public boolean hoverSlot(int slot, float ratio, long nowMs) {
        if (!active) return false;
        return reorder.hover(Math.max(0, Math.min(perPage, slot)), Math.max(0f, Math.min(1f, ratio)), nowMs);
    }

    /** Commits a parting that is due; returns whether the icons' places changed. */
    public boolean tick(long nowMs) {
        return active && reorder.tick(nowMs);
    }

    /** When {@link #tick} next has something to commit, or -1. */
    public long nextDueMs() {
        return active ? reorder.nextDueMs() : -1L;
    }

    /**
     * Which way a rest at {@code x} turns the page ({@link DockDropPolicy#edgeDirection}): -1, +1,
     * or 0, for a deck from {@code deckLeft} to {@code deckRight} with ends {@code bandPx} wide.
     */
    public int edgeDirection(float x, float deckLeft, float deckRight, float bandPx) {
        if (!active) return 0;
        return DockDropPolicy.edgeDirection(x - deckLeft, deckRight - deckLeft, bandPx, page,
            pageCount());
    }

    /**
     * How many slots pin {@code index} (of the whole list) stands from its own slot now: +1 for an
     * icon parted to the right of the gap, 0 for one that has not moved or is on another page.
     */
    public int shift(int index) {
        if (!active) return 0;
        int first = page * perPage;
        int local = index - first;
        if (local < 0 || local >= perPage || index >= total) return 0;
        return reorder.shownSlot(local) - local;
    }

    /** The pin (of the whole list) armed to take the carried app as a folder, or -1. */
    public int armed() {
        int armed = active ? reorder.armed() : -1;
        return armed < 0 ? -1 : page * perPage + armed;
    }

    /** The pin the last {@link #release} put the carried app into as a folder, or -1. */
    public int mergeTarget() {
        return mergeTarget;
    }

    /** Whether pin {@code index} is the lifted one, hidden while it is carried. */
    public boolean isSource(int index) {
        return active && index == source;
    }

    /**
     * Settles a release. A release on an armed pin answers -1 and names it in {@link #mergeTarget}.
     * For an icon from outside, the index the new pin takes in the list (a
     * full page gives its last pin to the next); for a lifted pin, the index it takes once it has
     * left its own (the list is as long as before). -1 when nothing moves: no gap was ever under
     * the finger, or the lifted pin went back to its own slot.
     */
    public int release() {
        mergeTarget = -1;
        if (!active) return -1;
        DockReorderPolicy.Kind kind = reorder.release();
        if (kind == DockReorderPolicy.Kind.MERGE) {
            mergeTarget = page * perPage + reorder.index();
            return -1;
        }
        if (kind != DockReorderPolicy.Kind.INSERT) return -1;
        int first = page * perPage;
        int at = reorder.index();
        boolean ownPage = source >= first && source < first + perPage;
        if (source >= 0 && ownPage) {
            // The page's list without the lifted pin: its slot p is the pin's new index.
            return first + at;
        }
        int wanted = DockDropPolicy.insertIndex(page, perPage, total, first + at);
        if (source < 0) return wanted;
        // Lifted from another page: it leaves its own first, so the pins after it step back.
        int landed = source < wanted ? wanted - 1 : wanted;
        return landed == source ? -1 : landed;
    }
}
