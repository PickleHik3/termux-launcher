package com.termux.app.place;

import android.os.Trace;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.PageKind;
import com.termux.app.wall.PageRef;
import com.termux.app.wall.PaneWallController;
import com.termux.app.wall.PaneWallLayout;

/**
 * Runs a {@link PageSlide} off the wall's frames: begins it on the first frame that shows the
 * other page, and moves the docked keyboard and the inks with the wall. Transforms and colours
 * only; the landing lays the page out ({@code TermuxActivity#settlePlaceChrome}).
 */
public final class PageSlideController {

    /** What only the activity can give. */
    public interface Host {
        /** The wall; null before it is built. */
        @Nullable PaneWallController walls();

        /** The page the wall is committed to. */
        @NonNull PageKind front();

        /** Whether the slide may move the keyboard: nothing else holds it, and motion is on. */
        boolean mayMove();

        /** Whether this slide has moved anything the landing has to put back. */
        boolean moved();

        void setMoved();

        /** Whether {@code page} rests with the keyboard up. */
        boolean restsWithKeyboard(@NonNull PageKind page);

        /** The docked keyboard's height as laid out; 0 while none is. */
        int keyboardPx();

        /** How far below its layout the keyboard is drawn. */
        float keyboardDownPx();

        /** {@code page} as a slide reads it when it begins. */
        @NonNull PageSlide.End endOf(@NonNull PageKind page);

        int arrangementRevision();

        /** A slide began: the inks and glass of both pages are read once, before they move. */
        void onBegan(@NonNull PageRef here, @NonNull PageRef there);

        /** The inks {@code share} of the way from the one page's to the other's. */
        void inks(float share);
    }

    @NonNull private final PageSlide mSlide;
    @NonNull private final Host mHost;
    /** The share the inks last had; NaN before a slide's first. */
    private float mInkShare = Float.NaN;

    public PageSlideController(@NonNull PageSlide slide, @NonNull Host host) {
        mSlide = slide;
        mHost = host;
    }

    /** One frame of the wall, {@code offsetPx} from the rest of the page it is committed to. */
    public void onWallMoved(float offsetPx) {
        Trace.beginSection("Wall.pageSlide");
        try {
            move(offsetPx);
        } finally {
            Trace.endSection();
        }
    }

    private void move(float offsetPx) {
        PaneWallController walls = mHost.walls();
        if (walls == null) return;
        PaneWallLayout wall = walls.wall();
        // A wall that never moved has nothing to put back, and its landing owns the rest.
        if (!wall.isMoving() && offsetPx == 0f && !mHost.moved()) return;
        if (!mHost.mayMove()) return;
        WallFrame frame = WallFrame.at(walls.slideCellKinds(), walls.currentCellIndex(), offsetPx,
            wall.getWidth());
        begin(frame);
        float inks = mSlide.inkShare(frame);
        if (!Float.isNaN(inks)) {
            mHost.setMoved();
            if (inks != mInkShare) {
                mInkShare = inks;
                mHost.inks(inks);
            }
        }
        boolean wasDown = mHost.keyboardDownPx() != 0f;
        if (mSlide.frame(frame, keyboardReveal(frame), mHost.keyboardPx()) != 0f || wasDown)
            mHost.setMoved();
    }

    private void begin(@NonNull WallFrame frame) {
        PageKind here = mHost.front();
        PageKind there = frame.besides(here);
        if (there == null || mSlide.running()) return;
        PageSlide.End from = mHost.endOf(here);
        PageSlide.End to = mHost.endOf(there);
        mSlide.begin(from, to, mHost.arrangementRevision());
        mInkShare = Float.NaN;
        mHost.onBegan(from.page, to.page);
    }

    /** How much of the keyboard shows: each page's own rest at its end, eased between them. */
    private float keyboardReveal(@NonNull WallFrame frame) {
        float left = mHost.restsWithKeyboard(frame.left) ? 1f : 0f;
        if (frame.left == frame.right) return left;
        float right = mHost.restsWithKeyboard(frame.right) ? 1f : 0f;
        return left + (right - left) * SeamFade.share(frame.fraction);
    }
}
