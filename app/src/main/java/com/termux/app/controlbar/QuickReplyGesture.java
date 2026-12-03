package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Set;

/**
 * The quick reply's gestures, pure. A finger that slides up from a pinned app icon showing a
 * notification dot ({@link #startsOn}; nowhere else on the bar) opens the card once it has
 * travelled {@link #OPEN_DP} upward, mostly up. On the card, a swipe of at least {@link #SWIPE_DP}
 * that is mostly sideways moves to the next (leftward) or previous (rightward) conversation, and
 * one mostly downward closes the card.
 */
public final class QuickReplyGesture {

    /** The least upward travel on the bar that opens the card, in dp. */
    public static final float OPEN_DP = 28f;
    /** The least travel of a swipe on the card, in dp. */
    public static final float SWIPE_DP = 48f;

    /** What a finger lifted from the card did. */
    public enum Swipe {
        /** Not a swipe: a tap or too short. */
        NONE,
        /** Leftward: the next (older) conversation. */
        NEXT,
        /** Rightward: the previous (newer) conversation. */
        PREVIOUS,
        /** Downward: close the card. */
        CLOSE
    }

    private QuickReplyGesture() {
    }

    /**
     * Whether a press that began on {@code downPackage} (null off the pinned icons) is on an icon
     * showing a notification dot: the only place a slide up opens the card from.
     */
    public static boolean startsOn(@Nullable String downPackage, @NonNull Set<String> dotted) {
        return downPackage != null && dotted.contains(downPackage);
    }

    /** Whether a slide up on the bar of ({@code dx}, {@code dy}) px from the press opens the card. */
    public static boolean opens(float dx, float dy, float density) {
        return -dy >= OPEN_DP * density && -dy > Math.abs(dx);
    }

    /** What a finger on the card that travelled ({@code dx}, {@code dy}) px was. */
    @NonNull
    public static Swipe swipe(float dx, float dy, float density) {
        float least = SWIPE_DP * density;
        float ax = Math.abs(dx);
        if (ax >= least && ax > Math.abs(dy)) return dx < 0 ? Swipe.NEXT : Swipe.PREVIOUS;
        if (dy >= least && dy > ax) return Swipe.CLOSE;
        return Swipe.NONE;
    }

    /** Whether a finger that travelled ({@code dx}, {@code dy}) px is past the slop and so a swipe, not a tap. */
    public static boolean moved(float dx, float dy, float slopPx) {
        return Math.hypot(dx, dy) > slopPx;
    }
}
