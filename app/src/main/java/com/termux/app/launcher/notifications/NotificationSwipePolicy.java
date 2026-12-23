package com.termux.app.launcher.notifications;

import androidx.annotation.NonNull;

import com.termux.app.launcher.drawer.AppDrawerGestureArbiter;
import com.termux.app.launcher.drawer.AppDrawerGestureArbiter.Pull;

/**
 * When a pull that began on an icon with a badge becomes the drawer's. Pure: the caller passes the
 * two deltas and the span it measured.
 */
public final class NotificationSwipePolicy {

    /** Past this share of the drawer's travel the drawer takes the pull over. */
    public static final float HANDOFF_TRAVEL_FRACTION = 0.45f;

    private NotificationSwipePolicy() {}

    /** Whether the finger has gone far enough along {@code pull} for the drawer to take it. */
    public static boolean handsOffAlongPull(@NonNull Pull pull, float dx, float dy,
                                            float travelSpanPx) {
        return AppDrawerGestureArbiter.travelAlongPull(pull, dx, dy)
            > Math.max(0f, travelSpanPx) * HANDOFF_TRAVEL_FRACTION;
    }

}
