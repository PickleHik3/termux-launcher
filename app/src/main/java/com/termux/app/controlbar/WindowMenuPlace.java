package com.termux.app.controlbar;

/** Where the window menu's card stands across its host, pure: centred under what opened it, kept on screen. */
final class WindowMenuPlace {

    private WindowMenuPlace() {}

    /**
     * The card's left edge for a card {@code width} wide centred on {@code centre}, at least
     * {@code gap} from either side of a host {@code hostWidth} wide (the start side wins when the
     * card is wider than the room).
     */
    static int left(int centre, int width, int hostWidth, int gap) {
        return Math.max(gap, Math.min(hostWidth - width - gap, centre - width / 2));
    }
}
