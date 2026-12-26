package com.termux.app.wall;

/**
 * Home's pages under a finger outside them: a drag on the Dock, its top row or a title bar that goes
 * sideways on Home. A step is 1 for the page to the right, -1 for the one to the left; travel is the
 * finger's, px, positive to the right.
 */
public interface PagesDrag {

    /** Whether a page stands {@code step} away from the one in front. */
    boolean canTurn(int step);

    /** How far a slow drag goes before letting go turns the page, px. */
    float commitPx();

    /** Takes the page in front, heading for {@code step}; false when it does not move now. */
    boolean begin(int step);

    void follow(float travelPx);

    /** Lands {@code step} (0: back), the finger having let go at {@code travelPx} at {@code velocityPx} px/s. */
    void end(int step, float travelPx, float velocityPx);

    /** Home comes in from Workspace 1 beside it: its last page, at once, before it shows. */
    void showLast();
}
