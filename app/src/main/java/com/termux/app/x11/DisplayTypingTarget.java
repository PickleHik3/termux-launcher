package com.termux.app.x11;

/**
 * The one answer to "is a Display the typing target in front". The wall answers it with its
 * Display page; Terl has no such page, so there it is the kind of the window in front on the
 * tiling desktop. The keyboard's route, its room band, the in-app keyboard's typing claim and the
 * focus hand-back all read this, so over Terl's Display window the keyboard behaves as it does
 * over the wall's Display page.
 */
public final class DisplayTypingTarget {

    private DisplayTypingTarget() {}

    /**
     * @param wallOnDisplayPage the wall rests on (or has committed to) its Display page
     * @param terlFrontIsDisplay the window in front on Terl's desktop is a Display; false off Terl
     */
    public static boolean inFront(boolean wallOnDisplayPage, boolean terlFrontIsDisplay) {
        return wallOnDisplayPage || terlFrontIsDisplay;
    }
}
