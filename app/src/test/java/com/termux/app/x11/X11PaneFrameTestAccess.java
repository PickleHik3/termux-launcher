package com.termux.app.x11;

import androidx.annotation.NonNull;

/** The frame's package-private reads, for tests in other packages. */
public final class X11PaneFrameTestAccess {

    private X11PaneFrameTestAccess() { }

    /** The visibility the frame hands its display view ({@link X11PaneFrame#displaySurfaceVisibility}). */
    public static int displaySurfaceVisibility(@NonNull X11PaneFrame frame) {
        return frame.displaySurfaceVisibility();
    }
}
