package com.termux.app.controlbar;

import android.graphics.RectF;

import androidx.annotation.NonNull;

import com.termux.app.launcher.icon.AppDeckGeometry;

import java.util.ArrayList;
import java.util.List;

/**
 * An App deck on its way from one width to another ({@link DockRoomMove}): its plane, its page line and
 * each icon, from where they stood to where the deck now places them. An icon that changes its page or
 * no longer fits leaves past the plane's edge, and one that comes enters there. Pure: the deck is placed
 * once, and {@link DeckDrawer} draws what this says for the frame.
 */
final class DeckMove {

    /** The deck as it was placed before, and its page then. */
    @NonNull private final AppDeckLayout.Geometry mWas = new AppDeckLayout.Geometry();
    private float mWasPage;
    /** The apps it held and where each was drawn as the move began: centre across, centre down, diameter. */
    @NonNull private List<String> mWasKeys = new ArrayList<>();
    @NonNull private float[] mStart = new float[0];
    @NonNull private final RectF mPlaneFrom = new RectF();
    private float mRadiusFrom;
    /** Each app shown now, as an index into those that set out; -1 for one that came. */
    @NonNull private int[] mCameFrom = new int[0];
    /** Those that set out and are shown no more. */
    @NonNull private final List<Integer> mGone = new ArrayList<>();
    private float mAt = 1f;
    private boolean mRunning;
    private float mDensity = 1f;
    @NonNull private final float[] mTemp = new float[4];

    /** Remembers where everything is drawn now, {@code keys} on {@code deck} at {@code page}, on the way or at rest. */
    void take(@NonNull AppDeckLayout.Geometry deck, float page, @NonNull List<String> keys, float density) {
        mDensity = density;
        float[] start = new float[3 * keys.size()];
        for (int i = 0; i < keys.size(); i++) {
            icon(deck, page, i, mTemp);
            System.arraycopy(mTemp, 0, start, 3 * i, 3);
        }
        RectF plane = new RectF();
        float radius = plane(deck, plane);
        mPlaneFrom.set(plane);
        mRadiusFrom = radius;
        mStart = start;
        mWas.set(deck);
        mWasPage = page;
        mWasKeys = new ArrayList<>(keys);
        mRunning = false;
        mAt = 1f;
    }

    /** Sets out from what {@link #take} saw to {@code keys} as the deck places them now. */
    void begin(@NonNull List<String> keys) {
        mCameFrom = new int[keys.size()];
        mGone.clear();
        for (int i = 0; i < mCameFrom.length; i++) mCameFrom[i] = mWasKeys.indexOf(keys.get(i));
        for (int i = 0; i < mWasKeys.size(); i++) if (!keys.contains(mWasKeys.get(i))) mGone.add(i);
        mRunning = true;
        mAt = 0f;
    }

    void at(float f) {
        mAt = f;
    }

    void end() {
        mRunning = false;
        mAt = 1f;
        mGone.clear();
    }

    /** The plane on this frame, into {@code out}; returns its corner. */
    float plane(@NonNull AppDeckLayout.Geometry deck, @NonNull RectF out) {
        out.set(deck.plateLeft, deck.deckTop, deck.deckRight, deck.deckBottom);
        if (!mRunning) return deck.radiusPx;
        out.set(way(mPlaneFrom.left, out.left), way(mPlaneFrom.top, out.top), way(mPlaneFrom.right, out.right),
            way(mPlaneFrom.bottom, out.bottom));
        return way(mRadiusFrom, deck.radiusPx);
    }

    /**
     * App {@code index} on this frame, with {@code page} in front, into {@code out}: its centre across and
     * down in view pixels, its diameter, and how much of it shows.
     */
    void icon(@NonNull AppDeckLayout.Geometry deck, float page, int index, @NonNull float[] out) {
        float x = centreX(deck, index, page);
        float y = deck.slotCentreY(deck.slotOf(index));
        float across = AppDeckGeometry.diameterPx(deck.iconDensity(mDensity));
        out[3] = 1f;
        if (mRunning && index < mCameFrom.length) {
            int was = mCameFrom[index];
            x = way(was >= 0 ? mStart[3 * was] : centreX(mWas, index, mWasPage), x);
            y = way(was >= 0 ? mStart[3 * was + 1] : y, y);
            across = way(was >= 0 ? mStart[3 * was + 2] : across, across);
            if (was < 0) out[3] = mAt;
        }
        out[0] = x;
        out[1] = y;
        out[2] = across;
    }

    /** How many icons set out that the deck shows no more. */
    int gone() {
        return mGone.size();
    }

    /**
     * Gone icon {@code index} on this frame, into {@code cell}: where it stood when the deck was drawn at
     * rest; returns how far across from there it is now, and {@link #goneShown} how much of it shows.
     */
    float gone(@NonNull AppDeckLayout.Geometry deck, float page, int index, @NonNull RectF cell) {
        int was = mGone.get(index);
        float stood = centreX(mWas, was, mWasPage);
        cell.set(stood - mWas.targetPx / 2f, mWas.deckTop, stood + mWas.targetPx / 2f, mWas.deckBottom);
        return way(mStart[3 * was], centreX(deck, was, page)) - stood;
    }

    float goneShown() {
        return 1f - mAt;
    }

    /**
     * The page line on this frame, into {@code out}: its left, one page's stretch, the lit stretch's left
     * and how much of the line shows, since a deck that has one page now or had one before draws none there;
     * then how long it is. Returns how many pages share it; 0 when there is no line.
     */
    int pageLine(@NonNull AppDeckLayout.Geometry deck, float page, @NonNull float[] out) {
        boolean had = mRunning && mWas.pages > 1;
        boolean has = deck.pages > 1;
        if (!had && !has) return 0;
        RectF plane = new RectF();
        plane(deck, plane);
        float inset = deck.pageLineLeft() - deck.plateLeft;
        if (mRunning) inset = way(mWas.pageLineLeft() - mWas.plateLeft, inset);
        float length = Math.max(0f, plane.width() - 2f * inset);
        int pages = has ? deck.pages : mWas.pages;
        float stretch = length / pages;
        float lit = (has ? page : mWasPage) * stretch;
        if (had && has && mWas.pages != deck.pages) {
            float before = length / mWas.pages;
            lit = way(mWasPage * before, lit);
            stretch = way(before, stretch);
        } else if (had && has) {
            lit = way(mWasPage * stretch, lit);
        }
        out[0] = plane.left + inset;
        out[1] = stretch;
        out[2] = out[0] + lit;
        out[3] = had == has ? 1f : has ? mAt : 1f - mAt;
        out[4] = length;
        return pages;
    }

    /** App {@code index}'s centre across with page {@code page} in front, on a page past the last too. */
    private static float centreX(@NonNull AppDeckLayout.Geometry deck, int index, float page) {
        return (deck.pageOf(index) - page) * deck.pageWidth() + deck.slotLeft(deck.slotOf(index)) + deck.targetPx / 2f;
    }

    private float way(float from, float to) {
        return from + (to - from) * mAt;
    }
}
