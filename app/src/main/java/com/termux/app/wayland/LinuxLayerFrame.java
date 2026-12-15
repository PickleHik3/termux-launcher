package com.termux.app.wayland;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The frame that holds and rounds a Linux window's page from outside it (a Trmx tile's window
 * frame), as promote at rest needs it ({@link LinuxLayerSwap}). The controller finds it among the
 * page's ancestors. Main thread only; every query is a field read.
 */
public interface LinuxLayerFrame {

    /** The tile's frame cannot paint its corners: it wears a tab bar or the navigation rim over them. */
    String CORNERS_FRAME = "corners: the frame draws over them";
    /** The tile stands in a Float, whose name strip owns its top corners. */
    String CORNERS_FLOAT = "corners: in a Float";
    /** No picture of the wall and no wall colour: what is behind the corners cannot be painted. */
    String CORNERS_NO_WALL = "corners: nothing to paint the wall with";

    /** The radius the frame rounds its corners with, in its own pixels; 0 for square. */
    float layerCornerRadiusPx();

    /** Nothing moves, sinks, fades or resizes the frame, its strip or its desktop now. */
    boolean layerAtRest();

    /**
     * Why the frame cannot paint its corners over a layer ({@link #CORNERS_FRAME}
     * and the like), or null when it can.
     */
    @Nullable String layerCornerMaskRefusal();

    /**
     * Puts {@code mask} over the frame's content, after it and under the frame's own rim, and
     * stops clipping to the outline while it stands (the layer below takes no outline; the mask
     * paints the wall into the corners instead); null takes it away and clips again. Lays out on
     * a change, so never called from a draw.
     */
    void setLayerCornerMask(@Nullable View mask);

    /** The frame's view, for coordinates. */
    @NonNull View layerFrameView();
}
