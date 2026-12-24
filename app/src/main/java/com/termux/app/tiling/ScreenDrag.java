package com.termux.app.tiling;

/**
 * The screen as something a finger outside the panes moves: a swipe on the Dock, on its top row or
 * on a pane's title bar carries the place, the window or Home's page in front along with it (spec
 * dock-drag-navigation-2026-12-23). One drag moves one step at most, along the axis it began on.
 *
 * <p>Steps are signed as the stack and the row count: 1 is the Workspace below, the window or the
 * Home page to the right; -1 the one before. Travel is the finger's, px, positive down or right, so
 * a finger going up or left (negative) brings step 1.
 */
public interface ScreenDrag {

    /**
     * A finger set off {@code sideways} (else up or down), heading for {@code step}. False when the
     * screen does not move now; nothing else is called then.
     */
    boolean begin(boolean sideways, int step);

    /** Whether there is something {@code step} away on the axis of the drag under way. */
    boolean canStep(int step);

    /** How far a slow finger goes before letting go lands a step, px, on a screen with room for it. */
    float commitPx();

    /** The finger has gone {@code travelPx} from where it landed; {@code commitPx} is what lands a step now. */
    void follow(float travelPx, float commitPx);

    /**
     * The finger let go at {@code travelPx}, moving at {@code velocityPx} px/s. Lands the step
     * {@link ScreenDragPolicy#release} answers, or goes back; the step landed.
     */
    int end(float travelPx, float velocityPx, float commitPx);

    /** The finger was taken away: the screen goes back. */
    void cancel();

    /** Told how the drag goes, for what shows it beside the screen itself: the Dock's marks and arrows. */
    interface Watcher {
        /** The drag has gone {@code share} (0 to 1) of what lands {@code step}; 0 at rest or where nothing stands. */
        void onScreenDragged(boolean sideways, int step, float share);

        /** The drag is over, having landed {@code step} (0: it went back). */
        void onScreenDragEnded(boolean sideways, int step);
    }
}
