package com.termux.app.glass;

import androidx.annotation.NonNull;

/**
 * Which route a Live surface draws by when what is beneath it decides (live window residency,
 * section 0 rule 3, carried from the windows to the Dock and the keyboard; a widget's card, with
 * only the ground ever beneath it, follows the ground alone):
 * the parity route, the stored frame, while only a still ground is beneath it, so a still
 * wallpaper costs Live nothing where there is nothing else to show; its own route (the effect
 * route) as soon as other glass stands beneath it or the ground moves.
 *
 * <p>Looked at in full at rest, after {@link #QUIET_MS} with nothing laid out, registered or let
 * go; glass coming into a stored surface's reach turns it live at the next frame (ADR 0067,
 * decision 7). Never while the wall moves. Pure.</p>
 */
public final class GlassRoutePolicy {

    private GlassRoutePolicy() {}

    /**
     * How long the window stands with nothing laid out, registered or let go before what is
     * beneath the glass is looked at: a keyboard's reveal or a Float's drag lands first.
     */
    public static final long QUIET_MS = 400L;

    /**
     * The route of a surface whose owner gave it {@code own}: the parity route when the ground
     * stands still ({@code groundStill}) and only the ground is beneath it ({@code clearBeneath}),
     * else {@code own}.
     */
    @NonNull
    public static GlassRoute route(@NonNull GlassRoute own, boolean groundStill, boolean clearBeneath) {
        return groundStill && clearBeneath ? GlassRoute.PARITY : own;
    }

    /**
     * Whether a surface at {@code left} .. {@code bottom}, whose blur reads {@code marginPx} past
     * each edge, reads anything of a rect at {@code otherLeft} .. {@code otherBottom} on a window
     * {@code windowWidth} by {@code windowHeight} (all in that window's px). Only what is on the
     * window is read: glass beside it, on the place one screen over, is drawn nowhere. An empty
     * rect is read by nothing.
     */
    public static boolean reads(int left, int top, int right, int bottom, int marginPx,
                                int otherLeft, int otherTop, int otherRight, int otherBottom,
                                int windowWidth, int windowHeight) {
        if (right <= left || bottom <= top || otherRight <= otherLeft || otherBottom <= otherTop) {
            return false;
        }
        int m = Math.max(0, marginPx);
        int readLeft = Math.max(0, left - m);
        int readTop = Math.max(0, top - m);
        int readRight = Math.min(windowWidth, right + m);
        int readBottom = Math.min(windowHeight, bottom + m);
        return otherLeft < readRight && otherRight > readLeft
            && otherTop < readBottom && otherBottom > readTop;
    }
}
