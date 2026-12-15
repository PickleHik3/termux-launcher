package com.termux.app.window;

import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where the pane layer's motion overlay (the cursor trail and the pane ghosts) stands: straight
 * above the Workspaces in their host, the pages layer. The overlay is full size in the host with no
 * layout rules, never a copy of the desktop's own: the desktop's rules follow the control bar's
 * form and move with it (a rail in landscape, full screen), while the overlay only has to cover
 * every place a pane can be. It draws nothing but a trail clipped to its pane, so being larger
 * than the Workspaces costs nothing; the dock, the keyboard and every layer above stand over it by
 * child order alone.
 */
public final class MotionOverlayPlacement {
    private MotionOverlayPlacement() {}

    /**
     * Stands {@code overlay} straight above {@code desktop} in {@code host}, full size.
     * Idempotent: an overlay already standing there is not moved or laid out again. False when
     * {@code desktop} is not a child of {@code host} (the Workspaces are not installed).
     */
    public static boolean place(@Nullable ViewGroup host, @Nullable View desktop,
                                @NonNull View overlay) {
        if (host == null || desktop == null || desktop.getParent() != host) return false;
        if (WindowLayers.standsAbove(host, desktop, overlay)) return true;
        return WindowLayers.standAbove(host, desktop, overlay, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }
}
