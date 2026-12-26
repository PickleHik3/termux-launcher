package com.termux.app.setup.practice;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Practice on the launcher itself: which move comes next, and what to say for where the user stands
 * now. A move counts however it was made. Someone who wandered off is told the way back, never that
 * they did it wrong. Pure: {@link PracticeCoach} reads the launcher and shows the answer.
 */
public final class Practice {

    /** The moves, in the order they are asked for. */
    enum Move { TERMINALS, WINDOW, TERMINAL, RESIZE, OVERVIEW, HOME }

    /** What to do now. */
    public enum Say {
        /** Nothing yet: the practice windows are not open. */
        WAIT,
        /** From Home to the terminals. */
        TERMINALS,
        /** From a place below the practice windows, back up to them. */
        BACK_UP,
        NEXT_WINDOW, OVERVIEW, PICK_WINDOW, NEW_TERMINAL, DRAG_GAP, HOME,
        /** Every move is made. */
        DONE
    }

    /** What the launcher shows. */
    public static final class Now {
        /** The practice windows are open. */
        public boolean open;
        /** Pages or panes are moving: what shows is not settled yet. */
        public boolean moving;
        public boolean home;
        /** How many places below the practice windows the one in front stands; 0 with them in front. */
        public int below;
        /** Which of the practice windows is in front, and how many panes they hold in all. */
        public int window;
        public int panes;
        /** The window in front has a gap to drag. */
        public boolean gap;
        public boolean overview;
        /** How many times a pane was given another size. */
        public int resizes;

        boolean there() {
            return !home && below == 0;
        }
    }

    @NonNull private final List<Move> mMoves;
    private final boolean mSwipes;
    private final boolean mOverview;
    private int mAt;
    @NonNull private Say mSay = Say.WAIT;
    private static final long DONE_MS = 10_000L;
    private static final long LEFT_MS = 10 * 60_000L;

    /** The move in hand has seen the launcher, so what it compares with is known. */
    private boolean mBegun;
    private int mWindow;
    private int mPanes;
    private int mResizes;
    private boolean mSawOverview;

    /**
     * @param home     there is a Home page to leave and come back to
     * @param swipes   a swipe on the Dock moves; switched off, the moves made with it are left out
     * @param overview the Dock has a button for Overview
     * @param terminal the Dock has a button for a new terminal
     * @param gaps     panes stand beside each other with a gap to drag; folded into tabs they do not
     */
    public Practice(boolean home, boolean swipes, boolean overview, boolean terminal, boolean gaps) {
        mSwipes = swipes;
        mOverview = overview;
        List<Move> moves = new ArrayList<>();
        if (home && swipes) moves.add(Move.TERMINALS);
        if (swipes) moves.add(Move.WINDOW);
        if (terminal) moves.add(Move.TERMINAL);
        if (gaps) moves.add(Move.RESIZE);
        if (overview) moves.add(Move.OVERVIEW);
        if (home && swipes) moves.add(Move.HOME);
        mMoves = Collections.unmodifiableList(moves);
    }

    public int count() {
        return mMoves.size();
    }

    /** The move in hand, from 0; {@link #count} once all are made. */
    public int at() {
        return mAt;
    }

    @NonNull
    public Say say() {
        return mSay;
    }

    /** Whether practice starts on Home; else among the practice windows. */
    public boolean startsAtHome() {
        return !mMoves.isEmpty() && mMoves.get(0) == Move.TERMINALS;
    }

    /**
     * Whether practice starts in the second window: a new terminal is asked for first, and the first
     * window is full.
     */
    public boolean startsAtSecondWindow() {
        return !mMoves.isEmpty() && mMoves.get(0) == Move.TERMINAL;
    }

    /** Takes in what the launcher shows; true when there is something else to say now. */
    public boolean see(@NonNull Now now) {
        if (mSay == Say.DONE || now.moving || !now.open) return false;
        int at = mAt;
        while (mAt < mMoves.size() && made(mMoves.get(mAt), now)) {
            mAt++;
            mBegun = false;
        }
        Say say = mAt == mMoves.size() ? Say.DONE : next(mMoves.get(mAt), now);
        boolean changed = say != mSay || at != mAt;
        mSay = say;
        return changed;
    }

    /**
     * Whether practice ends by itself after {@code stillMs} with no touch, key or new card: at its end
     * once that is read, before it when nobody is practising any more.
     */
    public boolean endsAfter(long stillMs) {
        return stillMs >= (mSay == Say.DONE ? DONE_MS : LEFT_MS);
    }

    /** The launcher made the move itself, to show it. */
    public void shown() {
        // Every other move shows in what the launcher has in front; a size that could not change does not.
        if (mSay == Say.DRAG_GAP) mResizes--;
    }

    private boolean made(@NonNull Move move, @NonNull Now now) {
        switch (move) {
            case TERMINALS: return now.there() && !now.overview;
            case HOME: return now.home && !now.overview;
            default: break;
        }
        if (!mBegun) {
            // It begins where the user has the practice windows before them.
            if (!now.there()) return false;
            mBegun = true;
            mWindow = now.window;
            mPanes = now.panes;
            mResizes = now.resizes;
            mSawOverview = false;
        }
        switch (move) {
            case WINDOW: return now.there() && !now.overview && now.window != mWindow;
            case OVERVIEW:
                if (now.overview) mSawOverview = true;
                else if (mSawOverview && now.there()) return true;
                else mSawOverview = false;
                return false;
            case TERMINAL:
                // One closed meanwhile is not one to open again first.
                mPanes = Math.min(mPanes, now.panes);
                return now.panes > mPanes;
            case RESIZE:
            default: return now.resizes != mResizes;
        }
    }

    @NonNull
    private Say next(@NonNull Move move, @NonNull Now now) {
        // Overview stands over everything: a tap in it is the way on, whichever move is in hand.
        if (now.overview) return Say.PICK_WINDOW;
        if (move == Move.HOME) return Say.HOME;
        if (now.home) return Say.TERMINALS;
        if (now.below > 0) return Say.BACK_UP;
        switch (move) {
            case WINDOW: return Say.NEXT_WINDOW;
            case OVERVIEW: return Say.OVERVIEW;
            case TERMINAL: return Say.NEW_TERMINAL;
            default:
                // The first window has gaps whatever became of the others.
                return now.gap ? Say.DRAG_GAP : mSwipes ? Say.NEXT_WINDOW : mOverview ? Say.OVERVIEW : Say.DRAG_GAP;
        }
    }
}
