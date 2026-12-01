package com.termux.app.x11;

import androidx.annotation.Nullable;

import com.termux.app.tiling.WindowKind;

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
     * @param terlFrontKind     the kind of the window in front under Terl; null off Terl or
     *                          when the place in front has none
     */
    public static boolean inFront(boolean wallOnDisplayPage, @Nullable WindowKind terlFrontKind) {
        return wallOnDisplayPage || terlFrontKind == WindowKind.DISPLAY;
    }
}
