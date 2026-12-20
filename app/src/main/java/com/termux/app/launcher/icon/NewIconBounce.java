package com.termux.app.launcher.icon;

/**
 * How a newly placed icon arrives, on the dock and on Home alike: it grows from nothing into its
 * place and overshoots a little before it settles, as Android's own launcher brings in a new icon.
 */
public final class NewIconBounce {

    /** How long the icon takes to grow in. */
    public static final long GROW_MS = 450L;
    /** The overshoot's tension: how far past its size the icon swells before it settles. */
    public static final float TENSION = 1.3f;

    private NewIconBounce() { }
}
