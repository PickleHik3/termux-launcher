package com.termux.app.wall;

/**
 * Whether a Layered photo's entrance plays now (ticket #472), and when it runs. Pure: the host
 * (LayeredPhotoWallpaper) reads the answer and drives one animator on the entrance progress that
 * {@link LayeredPhotoLayers#answer} takes; at progress 1 the answer is the rest answer.
 *
 * <p>The entrance plays once per cold start and once per unlock, only while the launcher is in
 * front, never when the launcher merely comes forward from an app, and never late. Anything that
 * keeps it from playing leaves the resting state, which is what is drawn whenever it is not
 * running.
 */
public final class LayeredEntranceRule {
    /** What asked for an entrance. */
    public enum Trigger { NONE, COLD_START, UNLOCK }

    /**
     * The wait before the rise starts, so it begins as the launcher's first frame becomes visible
     * under the system's own unlock animation. TO BE SET FROM A MEASUREMENT ON PONG (how early
     * the launcher's first frame is seen during the OEM unlock animation; see
     * project-docs/device-checks.md); this value is a placeholder, not a finding.
     */
    public static final long START_DELAY_MS = 0L;

    /**
     * How long the rise and the parted layers take to come to rest. TO BE SET FROM THE SAME
     * MEASUREMENT ON PONG; a placeholder, not a finding.
     */
    public static final long DURATION_MS = 600L;

    /** How long after its trigger an entrance may still start: later than this it would be a late one. */
    public static final long MAX_LATE_MS = 2000L;

    /** Slack past the end after which the host ends the entrance whether or not the animator ticked. */
    public static final long BACKSTOP_SLACK_MS = 400L;

    private LayeredEntranceRule() {
    }

    /**
     * @param trigger       what asked for the entrance
     * @param inFront       the launcher is in front now (it was when an unlock arrived)
     * @param alreadyPlayed one has already played for this trigger
     * @param animationsOn  the system's animations are on
     * @param layersLoaded  a Layered photo with its layers loaded is drawn
     * @param ageMs         time since the trigger
     */
    public static boolean shouldPlay(Trigger trigger, boolean inFront, boolean alreadyPlayed,
                                     boolean animationsOn, boolean layersLoaded, long ageMs) {
        return trigger != Trigger.NONE && inFront && !alreadyPlayed && animationsOn
            && layersLoaded && ageMs >= 0L && ageMs <= MAX_LATE_MS;
    }

    /**
     * The entrance progress {@code elapsedMs} after the entrance began: 0 through the delay, then
     * rising linearly (the layer policy eases it) to exactly 1 at the end and after.
     */
    public static float progress(long elapsedMs) {
        if (elapsedMs <= START_DELAY_MS) return 0f;
        if (elapsedMs >= START_DELAY_MS + DURATION_MS) return 1f;
        return (float) (elapsedMs - START_DELAY_MS) / (float) DURATION_MS;
    }
}
