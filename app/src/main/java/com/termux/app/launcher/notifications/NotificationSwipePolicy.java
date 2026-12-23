package com.termux.app.launcher.notifications;

import androidx.annotation.NonNull;

import com.termux.app.launcher.drawer.AppDrawerGestureArbiter;
import com.termux.app.launcher.drawer.AppDrawerGestureArbiter.Pull;
import com.termux.app.launcher.drawer.AppDrawerPullGeometry;
import com.termux.app.place.PlaceLayout.Edge;

/**
 * The quick-reply swipe on a pinned app that is carrying a notification, as arithmetic.
 *
 * <p>The gesture is one sentence: <em>a swipe towards the middle of the screen, starting on an icon
 * that wears a badge, opens that app's notification card</em>. Standing the pinned apps row on
 * another edge turns it — up off a bottom bar, down off a top one, inward off a column — the same
 * way {@link AppDrawerPullGeometry} turns the drawer's own pull.
 *
 * <p>Which is exactly the problem this policy exists for. On the bottom edge the two gestures point
 * opposite ways: the drawer is pulled <em>down</em>, off the dock, and the quick reply runs up, so
 * neither can ever be mistaken for the other and the reply commits the moment the finger clears the
 * slop — the behaviour every install already has in its thumbs, and it is kept byte for byte. On the
 * other three edges both gestures run the same way, and they share the axis in time instead:
 *
 * <ul>
 *   <li>the <b>DOWN decides</b> — only a finger that lands on a badged icon arms a quick reply, and
 *       the drawer owns the toward-centre axis everywhere else exactly as it does today;
 *   <li>a <b>short flick commits</b> it, on release, once the travel passes {@link #FLICK_DP} within
 *       the platform's long-press timeout;
 *   <li>a <b>long drag hands off</b>: past {@link #HANDOFF_TRAVEL_FRACTION} of the drawer's own
 *       travel the reply gives the stream up and the drawer takes over from where the finger is, so
 *       a badged icon can never be the one place on the row the drawer will not open from.
 * </ul>
 *
 * <p>Pure: no {@code View}, no {@code Context}, no touch objects, no clock — the caller passes the
 * two deltas, the slop, the span and the elapsed time it measured.
 */
public final class NotificationSwipePolicy {

    /** Travel along the swipe, as a multiple of touch slop, before it arms. Today's number. */
    public static final float SLOP_FACTOR = 1.8f;
    /** How far the swipe must dominate the axis it is not on. Today's number. */
    public static final float DOMINANCE = 1.15f;
    /** The short flick a contested edge commits on, in dp. */
    public static final float FLICK_DP = 24f;
    /** Past this share of the drawer's travel the reply stands down and the drawer takes over. */
    public static final float HANDOFF_TRAVEL_FRACTION = 0.45f;

    private NotificationSwipePolicy() {}

    /** The same question asked by a host that knows only the pull it was given, not the edge. */
    public static boolean handsOffAlongPull(@NonNull Pull pull, float dx, float dy,
                                            float travelSpanPx) {
        return AppDrawerGestureArbiter.travelAlongPull(pull, dx, dy)
            > Math.max(0f, travelSpanPx) * HANDOFF_TRAVEL_FRACTION;
    }

}
