package com.termux.app.controlbar;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.desktop.TilingDesktop;

/**
 * What a keyboard over Home brings up under Home's Floats and terminal widgets: the Dock, which rides on
 * it, or beside a Dock at the side the keyboard itself. The one reader of where that is drawn, on its way
 * and at rest; the desktop stands its Floats over it ({@link TilingDesktop#setHomeFloor}).
 */
public final class HomeFloor {

    private HomeFloor() {}

    /**
     * Tells {@code desktop} where that begins on this frame, or that there is nothing.
     *
     * @param up a keyboard is up at Home's rest, the launcher's or the phone's
     * @param moving the launcher's is on its way up or down
     * @param phoneTopPx the phone's keyboard's top, px down the screen, which the launcher's window fills
     * @param launcher the launcher's keyboard's view while that is the one up or on its way; null for the phone's
     */
    public static void tell(@NonNull TilingDesktop desktop, @Nullable ControlBarLayout bar, boolean up,
                            boolean moving, int phoneTopPx, @Nullable View launcher) {
        if (bar == null || bar.isRail()) {
            desktop.setHomeFloor(up || moving ? keyboardTopInWindowPx(launcher, phoneTopPx) : Float.NaN, !moving);
        } else if (bar.ridingKeyboard()) {
            desktop.setHomeFloor(bar.standTopInWindowPx(), false);
        } else {
            desktop.setHomeFloor(up ? bar.restTopInWindowPx() : Float.NaN, true);
        }
    }

    /**
     * The top of what covers a terminal widget, on screen, with a keyboard up whose own top is
     * {@code keyboardTopOnScreenPx} (-1 with none): the Dock on it covers as much. {@code root} is any view of
     * the window.
     */
    public static int widgetsFloorPx(int keyboardTopOnScreenPx, @Nullable ControlBarLayout bar, @NonNull View root) {
        if (keyboardTopOnScreenPx < 0 || bar == null || bar.isRail()) return keyboardTopOnScreenPx;
        int[] at = new int[2];
        root.getLocationOnScreen(at);
        int onScreen = at[1];
        root.getLocationInWindow(at);
        return Math.min(keyboardTopOnScreenPx, bar.restTopInWindowPx() + onScreen - at[1]);
    }

    private static float keyboardTopInWindowPx(@Nullable View launcher, int phoneTopPx) {
        if (launcher == null) return phoneTopPx;
        if (launcher.getHeight() <= 0) return Float.NaN;
        int[] at = new int[2];
        launcher.getLocationInWindow(at);
        return at[1];
    }
}
