package com.termux.app.tiling.desktop;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.Beyond;
import com.termux.app.tiling.ScreenDrag;
import com.termux.app.tiling.ScreenDragPolicy;
import com.termux.app.tiling.Windows;
import com.termux.app.wall.PagesDrag;

/**
 * The tiling desktop under a {@link ScreenDrag}. Where the drag sets off decides once what moves:
 * the stack of places, the row of windows, or Home's pages; the finger then only writes that one
 * thing's translation, and the desktop's own step runs when it lets go.
 */
final class DesktopScreenDrag implements ScreenDrag {

    /** What the drag asks of the desktop. */
    interface Desk {
        /** Whether nothing else holds the screen: a carried pane, an edge being sized. */
        boolean free();

        /** The place in front: Home 0, Workspace n its number. */
        int level();

        /** What lies {@code direction} ({@link Windows#LEFT} to {@link Windows#DOWN}) of the place in front; null where the stack stays put. */
        @Nullable Beyond beyond(int direction);

        /**
         * The pane one window (folded, one tab) {@code step} away: {@link Windows#NONE} for none,
         * {@link Windows#EDGE} where the row goes on to another place.
         */
        long paneBeside(int step);

        /** Home's pages; null where they do not turn. */
        @Nullable PagesDrag homePages();

        /** The stack is under the finger, heading {@code toward}: what it shows is made ready. */
        void placeDragBegan(@NonNull Beyond toward);

        /** Goes to the place {@code direction}, the stack carrying on from where it stands at {@code velocityPx} px/s. */
        void landPlace(int direction, float velocityPx);

        /** The stack goes back to the place in front, or is there already. */
        void placeDragBack(float velocityPx);

        /** Focus goes to {@link #paneBeside}; false when it did not move. */
        boolean landWindow(int step);
    }

    /** What a drag moves. */
    enum Moves { NOTHING, PLACES, WINDOWS, PAGES }

    @NonNull private final Desk mDesk;
    @NonNull private final TilingDesktopView mView;
    private final float mDensity;
    @Nullable private Watcher mWatcher;
    @NonNull private Moves mMoves = Moves.NOTHING;
    @Nullable private PagesDrag mPages;
    private boolean mSideways;
    private int mLevel;

    DesktopScreenDrag(@NonNull Desk desk, @NonNull TilingDesktopView view, float density) {
        mDesk = desk;
        mView = view;
        mDensity = density;
    }

    void setWatcher(@Nullable Watcher watcher) {
        mWatcher = watcher;
    }

    /** The direction a finger's {@code step} (-1 back, 1 on) goes. */
    private static int direction(boolean sideways, int step) {
        return sideways ? step < 0 ? Windows.LEFT : Windows.RIGHT : step < 0 ? Windows.UP : Windows.DOWN;
    }

    /** What lies either way of the place the finger set off from, on its axis. */
    @Nullable private Beyond mBefore;
    @Nullable private Beyond mAfter;

    private boolean leads(int step) {
        Beyond there = step < 0 ? mBefore : mAfter;
        return there != null && there.exists;
    }

    @NonNull
    private Moves movesFor(int step, @Nullable PagesDrag pages) {
        if (!mSideways) return mBefore != null || mAfter != null ? Moves.PLACES : Moves.NOTHING;
        if (mDesk.level() == 0) {
            // The Assistant beside a Workspace is the stack's to move; beside Home it is one of Home's pages.
            if (mBefore != null) return Moves.PLACES;
            if (pages != null && pages.canTurn(step)) return Moves.PAGES;
            if (leads(step)) return Moves.PLACES;
            return pages != null ? Moves.PAGES : Moves.NOTHING;
        }
        return mDesk.paneBeside(step) == Windows.EDGE && leads(step) ? Moves.PLACES : Moves.WINDOWS;
    }

    @Override
    public boolean begin(boolean sideways, int step) {
        if (mMoves != Moves.NOTHING) {
            // Another bar's finger has the screen: the first one keeps it.
            if (holds()) return false;
            cancel();
        }
        if (step == 0 || !mDesk.free()) return false;
        mSideways = sideways;
        mLevel = mDesk.level();
        mBefore = mDesk.beyond(direction(sideways, -1));
        mAfter = mDesk.beyond(direction(sideways, 1));
        PagesDrag pages = mLevel == 0 || sideways ? mDesk.homePages() : null;
        Moves moves = movesFor(step, pages);
        switch (moves) {
            case PLACES:
                Beyond toward = step < 0 ? mBefore : mAfter;
                // Beside Workspace 1, Home comes in with its last page.
                if (sideways && toward != null && toward.level == 0 && !toward.assistant && mLevel > 0 && pages != null)
                    pages.showLast();
                if (toward != null) mDesk.placeDragBegan(toward);
                mView.placeDragBegin(mLevel);
                break;
            case WINDOWS:
                if (!mView.rowDragBegin(mLevel)) return false;
                break;
            case PAGES:
                if (pages == null || !pages.begin(step)) return false;
                mPages = pages;
                break;
            default:
                return false;
        }
        mMoves = moves;
        return true;
    }

    @Override
    public boolean canStep(int step) {
        if (step == 0) return false;
        switch (mMoves) {
            case PLACES: return leads(step);
            case WINDOWS:
                long beside = mDesk.paneBeside(step);
                return beside == Windows.EDGE ? leads(step) : beside != Windows.NONE;
            case PAGES: return mPages != null && mPages.canTurn(step);
            default: return false;
        }
    }

    @Override
    public float commitPx() {
        if (mMoves == Moves.PAGES && mPages != null) return mPages.commitPx();
        return (mMoves == Moves.PLACES ? ScreenDragPolicy.PLACE_COMMIT_DP : ScreenDragPolicy.WINDOW_COMMIT_DP) * mDensity;
    }

    /** Whether what the drag took is still its own: anything else that moved the screen has it now. */
    private boolean holds() {
        if (mDesk.level() != mLevel) return false;
        return mMoves == Moves.PLACES ? mView.placeDragging() : mMoves != Moves.WINDOWS || mView.rowDragging();
    }

    @Override
    public void follow(float travelPx, float commitPx) {
        if (mMoves == Moves.NOTHING || !holds()) return;
        switch (mMoves) {
            case PLACES:
                mView.placeDragTo(travelPx, mBefore, mAfter);
                break;
            case WINDOWS:
                mView.rowDragTo(travelPx);
                break;
            default:
                if (mPages != null) mPages.follow(travelPx);
                break;
        }
        int step = ScreenDragPolicy.heading(travelPx);
        tell(step, canStep(step) ? ScreenDragPolicy.share(travelPx, commitPx) : 0f);
    }

    private void tell(int step, float share) {
        if (mWatcher != null) mWatcher.onScreenDragged(mSideways, step, share);
    }

    @Override
    public int end(float travelPx, float velocityPx, float commitPx) {
        int step = holds() ? ScreenDragPolicy.release(travelPx, velocityPx, commitPx, mDensity) : 0;
        return finish(canStep(step) ? step : 0, travelPx, velocityPx);
    }

    @Override
    public void cancel() {
        finish(0, 0f, 0f);
    }

    /** Lands {@code step}, or goes back at 0; the step landed. */
    private int finish(int step, float travelPx, float velocityPx) {
        Moves moves = mMoves;
        PagesDrag pages = mPages;
        mMoves = Moves.NOTHING;
        mPages = null;
        if (moves == Moves.NOTHING) return 0;
        switch (moves) {
            case PLACES:
                if (step != 0) mDesk.landPlace(direction(mSideways, step), velocityPx);
                else mDesk.placeDragBack(velocityPx);
                break;
            case WINDOWS:
                step = mView.rowDragEnd(velocityPx, step == 0 ? null : landWindow(step)) ? step : 0;
                break;
            default:
                if (pages != null) pages.end(step, travelPx, velocityPx);
                break;
        }
        if (mWatcher != null) mWatcher.onScreenDragEnded(mSideways, step);
        return step;
    }

    @NonNull
    private java.util.function.BooleanSupplier landWindow(int step) {
        return () -> mDesk.landWindow(step);
    }
}
