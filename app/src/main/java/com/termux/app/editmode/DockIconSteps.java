package com.termux.app.editmode;

/**
 * The Apps item's Icon size slider and Spacing stepper, pure. Icon size goes from {@link #LEAST_SIZE}
 * percent to the largest that fits this phone's Dock, and at its end stores {@link #MOST_SIZE}, so the
 * icons go on filling the Dock when what stands in it changes; Spacing goes from Auto (the even spread) through
 * {@link #LEAST_GAP} to {@link #MOST_GAP} dp, and a step down from the least returns to Auto.
 */
public final class DockIconSteps {

    public static final int LEAST_SIZE = 70;
    public static final int FULL_SIZE = 100;
    public static final int SIZE_STEP = 2;
    /** As big as fits: what the slider stores at its end, past any size a dock holds. */
    public static final int MOST_SIZE =
        com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.MAX_TRMX_BAR_APP_ICON_SIZE;
    public static final int LEAST_GAP = 4;
    public static final int GAP_STEP = 4;
    public static final int MOST_GAP = 32;

    private DockIconSteps() {}

    /**
     * The size the dock draws for {@code stored}: held to the last whole step at or under
     * {@code largest} (what the row holds), never below today's when that is all it holds.
     */
    public static int shownSize(int stored, int largest) {
        return Math.max(LEAST_SIZE, Math.min(stored, mostSize(largest)));
    }

    /** The biggest size the slider offers: the last whole step at or under {@code largest}. */
    public static int mostSize(int largest) {
        if (largest <= FULL_SIZE) return FULL_SIZE;
        return FULL_SIZE + (largest - FULL_SIZE) / SIZE_STEP * SIZE_STEP;
    }

    /** What the slider stores for {@code size}: {@link #MOST_SIZE} at its end ({@link #mostSize}). */
    public static int storedSize(int size, int largest) {
        return size >= mostSize(largest) ? MOST_SIZE : size;
    }

    /** What a step of {@code by} from {@code stored} stores: {@link EditSession.Bar#GAP_AUTO} below the least. */
    public static int stepGap(int stored, int by) {
        if (stored < 0) return by > 0 ? LEAST_GAP : EditSession.Bar.GAP_AUTO;
        int next = stored + by * GAP_STEP;
        if (next < LEAST_GAP) return EditSession.Bar.GAP_AUTO;
        return Math.min(MOST_GAP, next);
    }
}
