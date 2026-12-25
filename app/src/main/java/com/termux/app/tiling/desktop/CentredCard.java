package com.termux.app.tiling.desktop;

/** What a pane holds when a card stands in the middle of it, as the Display's does while none runs. */
public interface CentredCard {

    /**
     * Draws the card ({@code dx}, {@code dy}) px off the middle it was laid out at: the pane is shown at another size
     * than it has. With what the pane itself is moved by it stands ({@code movedX}, {@code movedY}) px from there on
     * screen, where its glass shows the wallpaper.
     */
    void setCardOffset(float dx, float dy, float movedX, float movedY);
}
