package com.termux.app.editmode;

/**
 * Whether a slider's drag applies on every tick (<b>live</b>) or waits for a pause
 * ({@link SliderSettlePolicy}, <b>settled</b>), decided by what applies cost on this phone. Pure:
 * it is fed the cost of an apply (the frame it produced, in ms) and answers for the next drag.
 *
 * <p>One verdict per setting, because the costs differ by orders (Opacity on glass, a Dock height
 * that resizes the terminal, a corner radius) and a cheap setting should not be held back by an
 * expensive one. At most {@link #MAX_KEYS} are kept, the oldest forgotten first (back to the seed),
 * so what is held is a few ints per setting and nothing grows.
 *
 * <p>Falling is quick and recovering is slow, so a phone near the line does not flap: in a live
 * drag two slow samples among the last {@value #WINDOW}, or one stall, fall to settled
 * <i>inside</i> that drag; a settled setting goes live only after {@value #FAST_RUN} fast samples
 * in a row, taken in drags that did not fall, and only at the next drag's start.
 *
 * <p>Every number is a reasoned starting value; nothing was measured on a device. Tune with the
 * recipe in project-docs/device-checks.md.
 */
final class SliderPace {

    /** A frame this long is a visible hitch: three frames at 60 Hz. */
    static final long SLOW_MS = 48;
    /** One frame this long is a stall on its own (the Itel RS4's drags ran 150-250 ms per frame). */
    static final long STALL_MS = 120;
    /** A frame this short keeps up with the finger on a 60 Hz panel (1.5 frames), and under it is "fast". */
    static final long FAST_MS = 24;
    /** The last samples a live setting is judged by. */
    static final int WINDOW = 4;
    /** Slow samples within the window that fall to settled: one slow frame can be a GC, two are the phone. */
    static final int SLOW_OF_WINDOW = 2;
    /** Fast samples in a row before a settled setting goes live: stricter than falling, which takes two. */
    static final int FAST_RUN = 6;
    /** Settings remembered; more than the sliders one card shows. */
    static final int MAX_KEYS = 16;

    private static final int WINDOW_MASK = (1 << WINDOW) - 1;

    private final boolean mSeedSettled;
    private final int[] mKey = new int[MAX_KEYS];
    private final boolean[] mVerdictSettled = new boolean[MAX_KEYS];
    private final boolean[] mDragSettled = new boolean[MAX_KEYS];
    private final boolean[] mFell = new boolean[MAX_KEYS];
    private final int[] mSlowBits = new int[MAX_KEYS];
    private final int[] mFastRun = new int[MAX_KEYS];
    private final int[] mDragSamples = new int[MAX_KEYS];
    private final long[] mDragWorst = new long[MAX_KEYS];
    private int mCount;
    private int mEvict;

    /** {@code seedSettled}: a phone the app already knows is weak starts every setting settled. */
    SliderPace(boolean seedSettled) {
        mSeedSettled = seedSettled;
    }

    /** A drag of {@code key} starts: it runs in the verdict the earlier drags left. */
    void begin(int key) {
        int s = slot(key, true);
        mDragSettled[s] = mVerdictSettled[s];
        mFell[s] = false;
        mDragSamples[s] = 0;
        mDragWorst[s] = 0;
    }

    /** Whether the drag in progress for {@code key} waits for pauses (it may fall to it mid-drag). */
    boolean settledNow(int key) {
        int s = slot(key, false);
        return s < 0 ? mSeedSettled : mDragSettled[s];
    }

    /** The verdict the next drag of {@code key} starts with. */
    boolean verdictSettled(int key) {
        int s = slot(key, false);
        return s < 0 ? mSeedSettled : mVerdictSettled[s];
    }

    /** An apply of {@code key} cost the frame {@code ms}. */
    void sample(int key, long ms) {
        int s = slot(key, false);
        if (s < 0) return;
        mDragSamples[s]++;
        if (ms > mDragWorst[s]) mDragWorst[s] = ms;
        if (!mDragSettled[s]) {
            int bits = ((mSlowBits[s] << 1) | (ms > SLOW_MS ? 1 : 0)) & WINDOW_MASK;
            mSlowBits[s] = bits;
            if (ms >= STALL_MS || Integer.bitCount(bits) >= SLOW_OF_WINDOW) {
                mVerdictSettled[s] = true;
                mDragSettled[s] = true;
                mFell[s] = true;
                mFastRun[s] = 0;
                mSlowBits[s] = 0;
            }
        } else if (!mFell[s]) {
            if (ms <= FAST_MS) {
                if (++mFastRun[s] >= FAST_RUN) mVerdictSettled[s] = false;
            } else {
                mFastRun[s] = 0;
                if (ms > SLOW_MS) mVerdictSettled[s] = true;
            }
        }
    }

    /** How many samples the drag in progress for {@code key} took; for the debug line. */
    int dragSamples(int key) {
        int s = slot(key, false);
        return s < 0 ? 0 : mDragSamples[s];
    }

    /** The worst of them, in ms; for the debug line. */
    long dragWorst(int key) {
        int s = slot(key, false);
        return s < 0 ? 0 : mDragWorst[s];
    }

    private int slot(int key, boolean create) {
        for (int i = 0; i < mCount; i++) if (mKey[i] == key) return i;
        if (!create) return -1;
        int s;
        if (mCount < MAX_KEYS) {
            s = mCount++;
        } else {
            s = mEvict;
            mEvict = (mEvict + 1) % MAX_KEYS;
        }
        mKey[s] = key;
        mVerdictSettled[s] = mSeedSettled;
        mDragSettled[s] = mSeedSettled;
        mFell[s] = false;
        mSlowBits[s] = 0;
        mFastRun[s] = 0;
        mDragSamples[s] = 0;
        mDragWorst[s] = 0;
        return s;
    }
}
