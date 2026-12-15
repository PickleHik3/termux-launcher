package com.termux.app.terminal.inappkeyboard;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Whether a show or hide the launcher keyboard is asked for now may start the keyboard's one move
 * (#490), or is the landing of a travel already drawn and happens at once. Pure; the activity's
 * mover asks {@link #mayStartMove} before it takes an ask.
 *
 * <p>The keyboard's travel (a move, the pill under the finger, the wall's swipe off a pane's
 * bottom border) draws the keyboard all the way, then lands as a show or hide. That landing goes
 * through the keyboard's own show and hide, which ask the mover again; a hide still finds the
 * keyboard visible there, so without this it would start a second move from the keyboard-up end:
 * the keyboard jumping back up and falling twice. Everything inside a travel's begin or landing is
 * at once; a later ask from anywhere moves again.</p>
 */
public final class KeyboardMoveLanding {

    /** A travel's landing: the show or hide the travel drew. */
    public interface Lands {
        /** A move asked for with {@code reason} (#490) lands as that show or hide. */
        void landAs(boolean open, @NonNull Enum<?> reason);

        /** A swipe lands as the keyboard key's show or hide ({@code applyBorderKeyboardSwipe}). */
        void landSwipe(boolean open, boolean fromOpen);
    }

    private boolean mInside;

    /** Whether an ask now may start a move: false inside a travel's begin or landing. */
    public boolean mayStartMove() {
        return !mInside;
    }

    /** Enters a travel's begin or landing; hand the answer back to {@link #exit}. */
    public boolean enter() {
        boolean was = mInside;
        mInside = true;
        return was;
    }

    public void exit(boolean was) {
        mInside = was;
    }

    /**
     * Lands a travel up ({@code open}) or down: as the move's own show or hide when it was asked
     * with a {@code reason}, else as the swipe's, at once either way.
     */
    public void land(boolean open, boolean fromOpen, @Nullable Enum<?> reason, @NonNull Lands lands) {
        boolean was = enter();
        try {
            if (reason != null) lands.landAs(open, reason);
            else lands.landSwipe(open, fromOpen);
        } finally {
            exit(was);
        }
    }
}
