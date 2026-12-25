package com.termux.app.controlbar;

/**
 * The AI page's foot riding the keyboard with the bar, the one owner of its two-phase number: the
 * room the page is laid out with ({@link #wallInsetPx}) and the cut drawn on each frame ({@link
 * #step}), over {@link PageKeyboardRide}'s arithmetic. It holds the one bit between them, whether
 * the room stands for a ride, so a ride writes the room twice (its start, its landing) and every
 * frame between only cuts. Pure: a caller feeds it numbers and applies the answer
 * ({@code AssistantRideAdapter}).
 */
public final class AssistantPageRide {

    private boolean riding;
    private boolean writeRoom;
    private int cutPx;

    /**
     * The room the page is laid out with above the wall's bottom: {@code restInsetPx} where it
     * stands under no row-form bar, else {@link PageKeyboardRide#laidOutInsetPx} for the ride last
     * stepped.
     */
    public int wallInsetPx(int restInsetPx, boolean standsOnRowBar, int rideFloorPx) {
        return standsOnRowBar
            ? PageKeyboardRide.laidOutInsetPx(restInsetPx, riding, rideFloorPx) : restInsetPx;
    }

    /**
     * Reads one frame. Afterwards {@link #writeRoom} says whether the ride started or landed (the
     * room is to be written again) and {@link #cutPx} how far above its laid-out bottom the page
     * ends, to be read against {@code laidOutInsetPx}, the inset the page is laid out at now (not
     * the one just written), so a room written this frame and laid out on the next draws no frame
     * off the bar.
     *
     * @param standsOnRowBar the page is in front on a row-form bar (false: uncut)
     * @param crossing a page crossing runs: never a ride. It writes no room either, so a page a ride
     *     left reaching past the wall's bottom is still cut to the bar until the crossing lands
     * @param barRides the bar is off its rest on the keyboard's travel
     * @param laidOutInsetPx the page's inset as last laid out ({@link PageKeyboardRide#NOT_LAID_OUT} before)
     * @param barTopAbovePx the bar outline's drawn top above the wall's bottom
     */
    public void step(boolean standsOnRowBar, boolean crossing, boolean barRides,
            int laidOutInsetPx, float barTopAbovePx) {
        boolean rides = standsOnRowBar && !crossing;
        boolean nowRiding = rides && barRides;
        writeRoom = nowRiding != riding;
        riding = nowRiding;
        cutPx = rides || standsOnRowBar && laidOutInsetPx < 0
            ? PageKeyboardRide.cutPx(laidOutInsetPx, barTopAbovePx) : 0;
    }

    /** Whether the last {@link #step} flipped the ride: the room stands for another now. */
    public boolean writeRoom() { return writeRoom; }

    /** The last {@link #step}'s cut, px. */
    public int cutPx() { return cutPx; }
}
