package com.termux.app.wayland;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The frame that holds and rounds a Linux window's page from outside it (a Trmx tile's window
 * frame), as promote at rest needs it ({@link LinuxLayers}). The controller finds it among the
 * page's ancestors. Main thread only; every query is a field read.
 */
public interface LinuxLayerFrame {

    /** The tile stands in a Float, which clips its corners to its own outline and whose name strip owns its top corners. */
    String CORNERS_FLOAT = "corners: in a Float";
    /** No picture of the wall and no wall colour: what is behind the corners cannot be painted. */
    String CORNERS_NO_WALL = "corners: nothing to paint the wall with";

    /** The radius the frame rounds its corners with, in its own pixels; 0 for square. */
    float layerCornerRadiusPx();

    /** Nothing moves, sinks, fades or resizes the frame, its strip or its desktop now. */
    boolean layerAtRest();

    /**
     * Why the frame cannot paint its corners over a layer ({@link #CORNERS_FLOAT}
     * and the like), or null when it can.
     */
    @Nullable String layerCornerMaskRefusal();

    /**
     * Puts {@code mask} over everything the frame draws and stops clipping to the outline while it
     * stands (the layer below takes no outline; the mask paints the wall into the corners
     * instead): the rest of the frame keeps to its rounded rect itself. Null takes it away and
     * clips again. Lays out on a change, so never called from a draw.
     */
    void setLayerCornerMask(@Nullable View mask);

    /** The frame's view, for coordinates. */
    @NonNull View layerFrameView();
}
