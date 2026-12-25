package com.termux.app.tiling.desktop;

/** What a pane holds when a card stands in the middle of it, as the Display's does while none runs. */
public interface CentredCard {

    /** Draws the card this far off the middle it was laid out at, px: the pane is shown at another size than it has. */
    void setCardOffset(float dx, float dy);
}
