package com.termux.app.editmode;

/**
 * Whether a slider's drag applies on every tick (<b>live</b>) or waits for a pause
 * ({@link SliderSettlePolicy}, <b>settled</b>), decided by what applies cost on this phone. Pure:
 * it is fed the cost of an apply (the frame it produced, in ms) and answers for the next drag.
 *
 * <p>One verdict per setting, because the costs differ by orders (Opacity on glass, a Dock height
 * that resizes the terminal, a corner radius) and a cheap setting should not be held back by an
 * expensive one. At most {@link #MAX_KEYS} are kept, the least recently used forgotten first, so
 * what is held is a few ints per setting and nothing grows.
 *
 * <p>The phone is judged by its first stall, not by each setting's: once a live drag has stalled, a
 * setting that has no samples of its own yet (never seen, forgotten, or begun and never sampled)
 * starts settled, where the seed (the RAM tier) only says what a phone that has shown nothing
 * starts as. That start is only a presumption, so the setting's own first sample decides it: at or
 * under {@link #SLOW_MS} the next drag is live, above it the settled verdict is the setting's own
 * and it earns live through the fast run. A false flag therefore costs one stepped drag per setting
 * and place. A phone seeded weak is not presuming: its settled start is the seed and stays until
 * the fast run. Settings with samples of their own keep their own verdict.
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
    /**
     * Settings remembered. The keys are a slider's setting times the place it ran in (Home or a
     * Workspace): about 36 slider settings that wait on a pause (Opacity and Blur of the bar,
     * keyboard and windows, the Look's custom Opacity, Blur, Tint, Corners, Margin, Depth, Shine,
     * Edge, Grain, the keyboard's six sizes, the Workspace and Text rows, the widget's own Opacity)
     * times two places is about 72. 128 holds every one at once, so least recently used never has
     * to throw away a settled verdict in ordinary use (about 40 bytes each, 5 KB in all).
     */
    static final int MAX_KEYS = 128;

    private static final int WINDOW_MASK = (1 << WINDOW) - 1;

    private final boolean mSeedSettled;
    private final int[] mKey = new int[MAX_KEYS];
    private final boolean[] mVerdictSettled = new boolean[MAX_KEYS];
    private final boolean[] mDragSettled = new boolean[MAX_KEYS];
    private final boolean[] mFell = new boolean[MAX_KEYS];
    private final int[] mSlowBits = new int[MAX_KEYS];
    private final int[] mFastRun = new int[MAX_KEYS];
    private final boolean[] mOwn = new boolean[MAX_KEYS];
    /** The drag in progress began settled only by the presumption: its first sample decides. */
    private final boolean[] mPresumed = new boolean[MAX_KEYS];
    private final long[] mUsed = new long[MAX_KEYS];
    private final int[] mDragSamples = new int[MAX_KEYS];
    private final long[] mDragWorst = new long[MAX_KEYS];
    private int mCount;
    private long mClock;
    /**
     * A sample of {@value #STALL_MS} ms or more was taken in a live drag: this phone has shown itself
     * slow. Only a stall sets it, because a fall on two slow (48-120 ms) samples is what a fast
     * phone's terminal-resize sliders (Text size, Keyboard height, Dock height on a Workspace) do
     * routinely, and one setting's cost says nothing of the rest; a stall is a frame of three or
     * more hitches that no setting costs on a phone that keeps up (the Itel RS4 reads 150-250 ms
     * from its first sample). Samples taken while settled do not set it: they are a settled
     * apply's, which does the whole job in one frame.
     */
    private boolean mShownSlow;

    /** {@code seedSettled}: a phone the app already knows is weak starts every setting settled. */
    SliderPace(boolean seedSettled) {
        mSeedSettled = seedSettled;
    }

    /** What a setting with no samples of its own starts as. */
    private boolean presumedSettled() {
        return mSeedSettled || mShownSlow;
    }

    /** A drag of {@code key} starts: it runs in the verdict the earlier drags left. */
    void begin(int key) {
        int s = slot(key, true);
        mPresumed[s] = false;
        if (!mOwn[s]) {
            mVerdictSettled[s] = presumedSettled();
            mPresumed[s] = mVerdictSettled[s] && !mSeedSettled;
        }
        mDragSettled[s] = mVerdictSettled[s];
        mFell[s] = false;
        mDragSamples[s] = 0;
        mDragWorst[s] = 0;
    }

    /** Whether the drag in progress for {@code key} waits for pauses (it may fall to it mid-drag). */
    boolean settledNow(int key) {
        int s = slot(key, false);
        return s < 0 ? presumedSettled() : mDragSettled[s];
    }

    /** The verdict the next drag of {@code key} starts with. */
    boolean verdictSettled(int key) {
        int s = slot(key, false);
        return s < 0 || !mOwn[s] ? presumedSettled() : mVerdictSettled[s];
    }

    /** An apply of {@code key} cost the frame {@code ms}. */
    void sample(int key, long ms) {
        int s = slot(key, false);
        if (s < 0) return;
        mOwn[s] = true;
        if (!mDragSettled[s] && ms >= STALL_MS) mShownSlow = true;
        mDragSamples[s]++;
        if (ms > mDragWorst[s]) mDragWorst[s] = ms;
        if (mPresumed[s]) {
            // The presumption was the phone's, not this setting's: its own first sample decides.
            mPresumed[s] = false;
            if (ms <= SLOW_MS) {
                mVerdictSettled[s] = false;
                return;
            }
        }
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
        for (int i = 0; i < mCount; i++) {
            if (mKey[i] == key) {
                mUsed[i] = ++mClock;
                return i;
            }
        }
        if (!create) return -1;
        int s;
        if (mCount < MAX_KEYS) {
            s = mCount++;
        } else {
            s = 0;
            for (int i = 1; i < MAX_KEYS; i++) if (mUsed[i] < mUsed[s]) s = i;
        }
        mKey[s] = key;
        mUsed[s] = ++mClock;
        mOwn[s] = false;
        mVerdictSettled[s] = presumedSettled();
        mDragSettled[s] = presumedSettled();
        mFell[s] = false;
        mPresumed[s] = false;
        mSlowBits[s] = 0;
        mFastRun[s] = 0;
        mDragSamples[s] = 0;
        mDragWorst[s] = 0;
        return s;
    }
}
