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

    /**
     * The card's left edge beside a rail whose held cell spans {@code cellLeft}..{@code cellRight}:
     * on the rail's inner side (left of a rail on the right half, right of one on the left half),
     * {@code gap} clear of it and of the host's sides.
     */
    static int railLeft(int cellLeft, int cellRight, int width, int hostWidth, int gap) {
        boolean railOnRight = (cellLeft + cellRight) / 2 > hostWidth / 2;
        return railOnRight ? Math.max(gap, cellLeft - gap - width)
            : Math.min(Math.max(gap, hostWidth - width - gap), cellRight + gap);
    }

    /**
     * The card's top beside a rail, from the host's inner top: level with the held cell where the
     * card fits below it, else slid up to end {@code gap} above the inner bottom; never above
     * {@code gap} (the card scrolls when the room is shorter than it).
     */
    static int railTop(int cellTop, int cardHeight, int innerHeight, int gap) {
        return Math.max(gap, Math.min(cellTop, innerHeight - gap - cardHeight));
    }

    /**
     * Whether the card shows its name line: it does unless the card with it is taller than the
     * {@code room} it has and dropping it makes the card shorter (the card scrolls when it is
     * still taller than the room).
     */
    static boolean showsName(int heightWithName, int heightWithoutName, int room) {
        return heightWithName <= room || heightWithoutName >= heightWithName;
    }
}
