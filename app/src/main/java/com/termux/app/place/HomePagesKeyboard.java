package com.termux.app.place;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wall.WallPages;

import java.util.List;

/**
 * The docked keyboard while Home slides between two of its own pages. Each Home page keeps its own
 * keyboard: where one of the two has it up, it rides in or out with that page, and the page that
 * comes to rest takes its own ({@link Host#atRest}).
 */
public final class HomePagesKeyboard {

    public interface Host {
        /** How far Home's pages stand from rest, in widths; positive shows the page on the left. */
        float shift();

        /** Whether the pages are on their way to a rest. */
        boolean settling();

        /** The index of the page in front. */
        int pageIndex();

        @NonNull WallPages pages();

        /** Changes when a page's stored layout or keyboard does. */
        int revision();

        /** Page {@code pageId}'s own keyboard ({@link PlaceKeyboard#pageKeyboard}). */
        int keyboardOf(int pageId);

        /** Whether the wall itself slides, which then moves the keyboard. */
        boolean wallSlides();

        /** The keyboard between the two pages' own, {@code progress} of the way across. */
        void ride(int leaving, int arriving, float progress, int leavesDirection);

        /** The two pages keep it alike: it stays where it is. */
        void endRide();

        /** A page came to rest: it takes its own keyboard. */
        void atRest();
    }

    @NonNull private final Host mHost;
    /** Whether the pages moved since they last came to rest. */
    private boolean mMoved;
    private boolean mRides;

    // The step last read, so that its later frames read none of it again.
    private int mIndex = -1;
    private int mSide;
    private int mRevision;
    @Nullable private WallPages mPages;
    private int mFront = PlaceKeyboard.PAGE_REST;
    private int mBeside = PlaceKeyboard.PAGE_REST;

    public HomePagesKeyboard(@NonNull Host host) {
        mHost = host;
    }

    /** One frame of Home's pages moving, or their rest. */
    public void onShifted() {
        float shift = mHost.shift();
        if (shift == 0f) {
            if (!mMoved || mHost.settling()) return;
            mMoved = false;
            if (mRides) {
                mRides = false;
                mHost.endRide();
            }
            mHost.atRest();
            return;
        }
        mMoved = true;
        if (mHost.wallSlides()) return;
        int side = shift > 0f ? -1 : 1;
        readStep(side);
        boolean rides = mFront != PlaceKeyboard.PAGE_REST && mBeside != PlaceKeyboard.PAGE_REST
            && mFront != mBeside;
        if (rides) {
            mHost.ride(mFront, mBeside, Math.min(1f, Math.abs(shift)),
                KeyboardRide.leavesDirectionOf(side));
        } else if (mRides) {
            mHost.endRide();
        }
        mRides = rides;
    }

    private void readStep(int side) {
        int index = mHost.pageIndex();
        int revision = mHost.revision();
        WallPages pages = mHost.pages();
        if (index == mIndex && side == mSide && revision == mRevision && pages == mPages) return;
        mIndex = index;
        mSide = side;
        mRevision = revision;
        mPages = pages;
        List<Integer> ids = pages.homePageIdsForRepository();
        mFront = keyboardAt(ids, index);
        mBeside = keyboardAt(ids, index + side);
    }

    private int keyboardAt(@NonNull List<Integer> ids, int index) {
        return index < 0 || index >= ids.size() ? PlaceKeyboard.PAGE_REST
            : mHost.keyboardOf(ids.get(index));
    }
}
