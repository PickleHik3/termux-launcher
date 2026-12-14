package com.termux.app.wall;

/**
 * Whether Wallpaper tilt reads the phone's sensor now (ADR 0044): one pure rule, so every reason
 * the sensor is let go is stated and tested in one place. The class that owns the sensor only
 * applies the answer. Every condition must hold; with the switch off the sensor is never
 * registered, and a phone with no suitable sensor never is either.
 */
public final class WallpaperTiltRule {

    private WallpaperTiltRule() {}

    /**
     * @param switchOn        the Layered photo's tilt switch, saved with the wallpaper
     * @param homePageInFront the page in front is a Home page (not the Terminal or any other)
     * @param launcherInFront the launcher is resumed
     * @param screenOn        the screen is on
     * @param batterySaver    the system's battery saver is on
     * @param animationsOn    the system's animations are on (off, tilt moves nothing)
     * @param still           the phone has been still for {@link WallpaperTiltFilter#STILL_AFTER_MS}
     * @param sensorPresent   the phone has a suitable sensor
     */
    public static boolean shouldRegister(boolean switchOn, boolean homePageInFront,
                                         boolean launcherInFront, boolean screenOn,
                                         boolean batterySaver, boolean animationsOn,
                                         boolean still, boolean sensorPresent) {
        return switchOn && homePageInFront && launcherInFront && screenOn && !batterySaver
            && animationsOn && !still && sensorPresent;
    }
}
