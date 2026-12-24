package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * The accent thumb of a pages pill (#485, board "Motion"), pure: one shape that travels to the
 * lit pip in {@link #TRAVEL_MS} on the emphasized curve, or, with animation off or reduced motion,
 * cross-fades there in {@link #FADE_MS}. It runs on the caller's clock (ms), so it moves even when
 * the system's animators are off; between moves it is still and nothing repaints.
 *
 * <p>A pip's position is its index along the strip; {@link #slotAt} is where the thumb stands now,
 * a fraction between two pips while it travels, and {@link #edges} turns that into px on a
 * {@link MarkStrip}. {@link #coverAt} is how much of the thumb stands over a pip, which takes the
 * pip's label from its idle ink to {@link #inkOnAccent}. Built for the Home pages; a pane pill
 * can drive one the same way.
 */
public final class PillThumb {

    /** How long the thumb travels to the next pip, ms (board "Motion": indicator thumb). */
    public static final long TRAVEL_MS = 200L;
    /** The cross-fade that stands in for travel with animation off or reduced motion, ms. */
    public static final long FADE_MS = 100L;

    /** The pip it travels from, as a slot (a fraction while a move was cut short). */
    private float mFrom = -1f;
    /** The lit pip; -1 for none, which draws no thumb. */
    private int mTo = -1;
    private long mStart;
    private long mDuration;
    private boolean mFade;
    /** How far a finger moving the screen holds it off its pip, in slots. */
    private float mLean;

    /** Whether a pip change cross-fades instead of travelling. */
    public static boolean fades(boolean animationOff, boolean reducedMotion) {
        return animationOff || reducedMotion;
    }

    /**
     * How long a move takes: {@link #FADE_MS} when it {@code fade}s, else {@link #TRAVEL_MS} at
     * the launcher's Animation speed {@code speed} (its multiplier).
     */
    public static long durationMs(boolean fade, float speed) {
        if (fade) return FADE_MS;
        return Math.max(0L, Math.round(TRAVEL_MS * (double) speed));
    }

    /** Stands the thumb on pip {@code lit} now (-1: none), stopping any move. */
    public void snap(int lit) {
        mTo = lit;
        mFrom = lit;
        mDuration = 0L;
        mFade = false;
        mLean = 0f;
    }

    /** A finger moves the screen toward another pip: the thumb stands {@code slots} off its own, where a move had it at rest. */
    public void lean(float slots) {
        if (mTo < 0) return;
        mFrom = mTo;
        mDuration = 0L;
        mFade = false;
        mLean = slots;
    }

    /**
     * The finger let go with the pip unchanged: the thumb goes back from where it leans, at once when
     * {@code fade} or with no time. A pip that changed takes it from there instead ({@link #retarget}).
     * True while it moves.
     */
    public boolean settle(long now, boolean fade, long durationMs) {
        if (mLean == 0f) return movingAt(now);
        float from = slotAt(now);
        snap(mTo);
        if (fade || durationMs <= 0L) return false;
        mFrom = from;
        mStart = now;
        mDuration = durationMs;
        return true;
    }

    /** Whether a finger holds it off its pip. */
    public boolean leaning() {
        return mLean != 0f;
    }

    /**
     * Moves the thumb to pip {@code lit} from where it stands at {@code now}: travelling, or
     * cross-fading when {@code fade}, over {@code durationMs}. A thumb with nowhere to come from
     * (none lit before, or none now) or no time snaps. True when it moves.
     */
    public boolean retarget(int lit, long now, boolean fade, long durationMs) {
        if (lit == mTo) return movingAt(now);
        if (mTo < 0 || lit < 0 || durationMs <= 0L) {
            snap(lit);
            return false;
        }
        // From where it stands: a travelling thumb's slot now; a fading one's more visible pip.
        mFrom = mFade && movingAt(now)
            ? (fractionAt(now) < 0.5f ? mFrom : mTo)
            : slotAt(now);
        mLean = 0f;
        mTo = lit;
        mStart = now;
        mDuration = durationMs;
        mFade = fade;
        return true;
    }

    /** Whether it is moving at {@code now}; at rest the pill draws once and is still. */
    public boolean movingAt(long now) {
        return mDuration > 0L && now - mStart < mDuration;
    }

    /** The lit pip; -1 for none. */
    public int lit() {
        return mTo;
    }

    private float fractionAt(long now) {
        if (mDuration <= 0L) return 1f;
        float t = (now - mStart) / (float) mDuration;
        return t <= 0f ? 0f : Math.min(1f, t);
    }

    /** Where the thumb stands at {@code now}, in pips; -1 with none lit. */
    public float slotAt(long now) {
        if (mTo < 0) return -1f;
        if (mFade) return mTo;
        return mFrom + (mTo - mFrom) * CubicCurve.EMPHASIZED.at(fractionAt(now)) + mLean;
    }

    /** The thumb's opacity at {@link #slotAt}: 1 once there, rising over a cross-fade, 0 with none. */
    public float arrivingAlphaAt(long now) {
        if (mTo < 0) return 0f;
        return mFade ? fractionAt(now) : 1f;
    }

    /** Where the leaving thumb of a cross-fade stands, in pips. */
    public float leavingSlot() {
        return mFrom;
    }

    /** The leaving thumb's opacity: falling over a cross-fade, else 0 (one shape travels). */
    public float leavingAlphaAt(long now) {
        if (!mFade || mFrom < 0f) return 0f;
        return 1f - fractionAt(now);
    }

    /** How much of the thumb stands over pip {@code pip} at {@code now}, 0..1. */
    public float coverAt(int pip, long now) {
        if (mTo < 0) return 0f;
        if (!mFade) return Math.max(0f, 1f - Math.abs(slotAt(now) - pip));
        float cover = pip == mTo ? arrivingAlphaAt(now) : 0f;
        return Math.min(1f, cover + leavingAlphaAt(now) * Math.max(0f, 1f - Math.abs(mFrom - pip)));
    }

    /**
     * The start and end along {@code strip} of a cell standing at {@code slot}, written into
     * {@code out}: a cell's own at a whole pip, slid between two cells' between them; held to the
     * strip's first and last cells.
     */
    public static void edges(@NonNull MarkStrip strip, float slot, @NonNull float[] out) {
        int last = strip.count() - 1;
        if (last < 0) {
            out[0] = 0f;
            out[1] = 0f;
            return;
        }
        float held = Math.max(0f, Math.min(last, slot));
        int a = (int) Math.floor(held);
        int b = Math.min(last, a + 1);
        float f = held - a;
        out[0] = strip.cellStart(a) + (strip.cellStart(b) - strip.cellStart(a)) * f;
        out[1] = strip.cellEnd(a) + (strip.cellEnd(b) - strip.cellEnd(a)) * f;
    }

    /**
     * The label's ink on the thumb: the accent's own hue taken dark on a light accent (as the
     * board's #062a44 on #9bd4fa), white on a dark one.
     */
    public static int inkOnAccent(int accent) {
        int r = (accent >> 16) & 0xFF;
        int g = (accent >> 8) & 0xFF;
        int b = accent & 0xFF;
        double luma = (0.299 * r + 0.587 * g + 0.114 * b) / 255d;
        if (luma <= 0.5) return 0xFFFFFFFF;
        return 0xFF000000 | (dark(r) << 16) | (dark(g) << 8) | dark(b);
    }

    /** How much of a light accent's channel its dark ink keeps. */
    private static final float DARK_SHARE = 0.18f;

    private static int dark(int channel) {
        return Math.round(channel * DARK_SHARE);
    }

    /** {@code from} mixed toward {@code to} by {@code amount} (0..1), every channel alpha too. */
    public static int blend(int from, int to, float amount) {
        float t = Math.max(0f, Math.min(1f, amount));
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int a = (from >>> shift) & 0xFF;
            int z = (to >>> shift) & 0xFF;
            out |= (Math.round(a + (z - a) * t) & 0xFF) << shift;
        }
        return out;
    }
}
