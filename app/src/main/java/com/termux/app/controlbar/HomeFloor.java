package com.termux.app.controlbar;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.desktop.TilingDesktop;

/**
 * What a keyboard over Home brings up under Home's Floats and terminal widgets: the Dock, which rides on
 * it, or beside a Dock at the side the keyboard itself. The one reader of where that begins, on its way
 * and at rest; the desktop stands its Floats over it ({@link TilingDesktop#setHomeFloor}).
 */
public final class HomeFloor {

    /** The top of the keyboard over Home at rest, px down the window, as Home's last pass had it; NaN with none up. */
    private float mKeyboardTopPx = Float.NaN;

    /**
     * Home's pass placed the keyboard, its top at {@code keyboardTopOnScreenPx} (-1 with none up).
     * {@code root} is any view of the window.
     *
     * @return the top of what covers a terminal widget, on screen: the Dock on that keyboard covers as much
     */
    public int place(int keyboardTopOnScreenPx, @Nullable ControlBarLayout bar, @NonNull View root) {
        int[] at = new int[2];
        root.getLocationOnScreen(at);
        int windowTop = at[1];
        root.getLocationInWindow(at);
        windowTop -= at[1];
        mKeyboardTopPx = keyboardTopOnScreenPx < 0 ? Float.NaN : keyboardTopOnScreenPx - windowTop;
        if (keyboardTopOnScreenPx < 0 || bar == null || bar.isRail()) return keyboardTopOnScreenPx;
        return Math.min(keyboardTopOnScreenPx, bar.restTopInWindowPx() + windowTop);
    }

    /**
     * Tells {@code desktop} where it begins on this frame, or that there is nothing.
     *
     * @param home Home is in front
     * @param moving the launcher's keyboard while it is on its way up or down; null at rest
     */
    public void tell(@NonNull TilingDesktop desktop, @Nullable ControlBarLayout bar, boolean home, @Nullable View moving) {
        boolean up = home && !Float.isNaN(mKeyboardTopPx);
        if (home && bar != null && bar.ridingKeyboard()) {
            desktop.setHomeFloor(bar.standTopInWindowPx(), false);
        } else if (bar != null && !bar.isRail()) {
            desktop.setHomeFloor(up ? bar.restTopInWindowPx() : Float.NaN, true);
        } else if (home && moving != null && moving.getHeight() > 0) {
            int[] at = new int[2];
            moving.getLocationInWindow(at);
            desktop.setHomeFloor(at[1], false);
        } else {
            desktop.setHomeFloor(up ? mKeyboardTopPx : Float.NaN, true);
        }
    }
}
