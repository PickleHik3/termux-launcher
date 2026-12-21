package com.termux.app.memory;

/**
 * How far the launcher lets go when memory runs short (ADR 0065), cheapest to rebuild first; each
 * step includes the ones before it. On Android 14 and later the launcher judges the step itself
 * ({@link MemoryStepPolicy}); before that Android's running levels name it. Each step is handed to
 * the stores as the running trim level that already meant it ({@link #trimLevel()}), so a store
 * reads one number whichever judged it.
 */
public enum MemoryStep {
    /** Nothing to let go. */
    NONE(0),
    /** What is neither on screen nor one gesture away: far windows, blur amounts no glass shows. */
    FAR(MemoryStepPolicy.TRIM_RUNNING_MODERATE),
    /** The neighbours too; animated terminal images keep only the frame they show. */
    NEIGHBOURS(MemoryStepPolicy.TRIM_RUNNING_LOW),
    /** Everything but what is on screen; Live glass falls back to the stored frame. */
    FRONT_ONLY(MemoryStepPolicy.TRIM_RUNNING_CRITICAL);

    private final int mTrimLevel;

    MemoryStep(int trimLevel) {
        mTrimLevel = trimLevel;
    }

    /** The {@code ComponentCallbacks2} running level that means this step; 0 for {@link #NONE}. */
    public int trimLevel() {
        return mTrimLevel;
    }
}
