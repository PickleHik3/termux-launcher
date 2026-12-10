package com.termux.app.launcher.az;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.paging.AzWarmPlan;
import com.termux.app.launcher.paging.DockPagingModel;

import java.util.ArrayList;
import java.util.List;

/**
 * The apps the A-Z scrub fans beside the thumb: the letter the finger holds, its ranked matches,
 * the page of them showing, and the focus the finger rests on. The one place this state lives, so
 * the Dock's strip, the pull tab and Search's slide-up all read the same fan.
 *
 * <p>Pure: the catalogue and its ranking come in through {@link Source}; the strip's laid-out
 * rectangle goes in with {@link #setGeometry}. Nothing here draws or launches.
 */
public final class AzStripMatches {

    /** Where the matches come from. */
    public interface Source {
        /** Whether the catalogue is loaded; a cold start answers false and warms itself. */
        boolean ready();

        /** The apps for {@code letter}, most used first. */
        @NonNull
        List<LauncherAppEntry> ranked(char letter);
    }

    /** What a finger at a point over the fan is on: which slot, and which paging end. */
    public static final class Pick {
        /** The slot under the finger, or -1. */
        public final int slot;
        /** {@link AzFloatingStripPolicy#EDGE_LEFT}, {@link AzFloatingStripPolicy#EDGE_RIGHT} or none. */
        public final int edge;
        public final boolean paged;
        @Nullable public final LauncherAppEntry entry;
        /** The slot's icon, screen px; meaningless without an entry. */
        public final float iconLeft;
        public final float iconTop;
        public final float iconRight;
        public final float iconBottom;

        Pick(int slot, int edge, boolean paged, @Nullable LauncherAppEntry entry,
             float iconLeft, float iconTop, float iconRight, float iconBottom) {
            this.slot = slot;
            this.edge = edge;
            this.paged = paged;
            this.entry = entry;
            this.iconLeft = iconLeft;
            this.iconTop = iconTop;
            this.iconRight = iconRight;
            this.iconBottom = iconBottom;
        }
    }

    @NonNull private final Source mSource;
    @Nullable private Character mLetter;
    @NonNull private List<LauncherAppEntry> mCandidates = new ArrayList<>();
    private int mPageIndex = 0;
    private int mSlots = 1;
    private int mLastSlot = -1;
    @Nullable private AzFloatingStripPolicy.Strip mGeometry;
    /** The letter this touch last warmed; null between touches. */
    @Nullable private Character mWarmed;

    public AzStripMatches(@NonNull Source source) {
        mSource = source;
    }

    /**
     * Filters the catalogue for {@code letter}, {@code slots} to a page.
     *
     * @return true when the letter has matches to show
     */
    public boolean preview(char letter, int slots) {
        if (!mSource.ready()) return false;
        char normalized = Character.toUpperCase(letter);
        int safeSlots = Math.max(1, slots);
        if (mLetter == null || mLetter != normalized || mSlots != safeSlots) {
            mPageIndex = 0;
            mLastSlot = -1;
        }
        mLetter = normalized;
        mSlots = safeSlots;
        mCandidates = mSource.ranked(normalized);
        mPageIndex = DockPagingModel.clampPage(mPageIndex, pageCount());
        return !mCandidates.isEmpty();
    }

    /**
     * The first page of {@code letter}'s matches, once per letter per touch, for the caller to
     * render ahead; empty when this letter was warmed already or there is nothing to warm.
     */
    @NonNull
    public List<LauncherAppEntry> warm(char letter, int slots) {
        char normalized = Character.toUpperCase(letter);
        if (mWarmed != null && !AzWarmPlan.shouldWarm(normalized, mWarmed)) {
            return java.util.Collections.emptyList();
        }
        mWarmed = normalized;
        if (!mSource.ready()) return java.util.Collections.emptyList();
        return AzWarmPlan.firstPage(mSource.ranked(normalized), Math.max(1, slots));
    }

    /** The touch is over; the next one may warm the same letter again. */
    public void endWarm() {
        mWarmed = null;
    }

    /** The page of matches showing, in slot order. */
    @NonNull
    public List<LauncherAppEntry> visible() {
        int slots = Math.max(1, mSlots);
        int start = AzFloatingStripPolicy.pageStart(mCandidates.size(), mPageIndex, slots);
        List<LauncherAppEntry> out = new ArrayList<>(slots);
        for (int i = start; i < mCandidates.size() && out.size() < slots; i++) out.add(mCandidates.get(i));
        return out;
    }

    public int pageCount() {
        return AzFloatingStripPolicy.pageCount(mCandidates.size(), Math.max(1, mSlots));
    }

    /** How many icons a page holds as last previewed; 1 until a letter has been previewed. */
    public int slots() {
        return mSlots;
    }

    public int pageIndex() {
        return mPageIndex;
    }

    public boolean hasMatches() {
        return mLetter != null && !mCandidates.isEmpty();
    }

    /** Which slot the last {@link #pick} landed on, so the fan can draw the focus there. */
    public int focusedSlot() {
        return mLastSlot;
    }

    /** The fan as it was laid out, on the screen focus is resolved on. */
    public void setGeometry(@Nullable AzFloatingStripPolicy.Strip strip) {
        mGeometry = strip;
    }

    /** Turns the page; the finger stays put, so only the contents change. */
    public boolean pageBy(int delta) {
        int pages = pageCount();
        if (delta == 0 || pages <= 1) return false;
        mPageIndex = DockPagingModel.wrap(mPageIndex + delta, pages);
        mLastSlot = -1;
        return true;
    }

    /**
     * What the finger at the screen point is on. The point and the answer are both on the screen,
     * where the fan was laid out: it is one row of icons reading left to right on every edge, so
     * its slots and its paging ends are the same arithmetic wherever the strip stands.
     */
    @NonNull
    public Pick pick(float screenX, float screenY, float density) {
        boolean paged = pageCount() > 1;
        AzFloatingStripPolicy.Strip strip = mGeometry;
        int edge = AzFloatingStripPolicy.edgeAt(strip, screenX, paged, density);
        List<LauncherAppEntry> visible = visible();
        int slot = hasMatches() ? AzFloatingStripPolicy.slotAt(strip, screenX, screenY, mLastSlot, density) : -1;
        if (strip == null || slot < 0 || slot >= visible.size()) {
            mLastSlot = -1;
            return new Pick(-1, edge, paged, null, 0f, 0f, 0f, 0f);
        }
        mLastSlot = slot;
        float half = strip.iconSizePx * 0.5f;
        float centre = strip.slotCenterX(slot);
        return new Pick(slot, edge, paged, visible.get(slot), centre - half, strip.top, centre + half, strip.bottom);
    }

    /** Drops everything held, artwork references included. */
    public void clear() {
        mLetter = null;
        mCandidates = new ArrayList<>();
        mPageIndex = 0;
        mSlots = 1;
        mLastSlot = -1;
        mGeometry = null;
    }
}
