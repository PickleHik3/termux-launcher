package com.termux.app.chrome;

import androidx.annotation.NonNull;

/** The one rule that turns the facts about the wallpaper into a {@link WallpaperPicture}. */
public final class WallpaperPicturePolicy {

    private WallpaperPicturePolicy() {
    }

    /**
     * @param serviceRunning            a wallpaper service is running, as read by
     *                                  {@link WallpaperPictureReader}
     * @param launcherSetCurrentWallpaper the system wallpaper id equals the id the in-app picker
     *                                  stored when it set the picture; Android issues a new id
     *                                  whenever the picture or the service changes
     * @param stillFileExists           {@code WallpaperManager.getWallpaperFile(FLAG_SYSTEM)} is
     *                                  non-null; setting a live wallpaper clears that file
     */
    @NonNull
    public static WallpaperPicture resolve(boolean serviceRunning, boolean launcherSetCurrentWallpaper,
                                           boolean stillFileExists) {
        return resolve(serviceRunning, launcherSetCurrentWallpaper, stillFileExists, false);
    }

    /**
     * {@link #resolve(boolean, boolean, boolean)} with the launcher's app-only picture.
     *
     * @param appOnlyPictureOnDisk the picker set a picture for the launcher alone and its exact
     *                             copy is on disk: the launcher draws that copy itself, so it is
     *                             the picture on screen whatever Android runs behind it
     */
    @NonNull
    public static WallpaperPicture resolve(boolean serviceRunning, boolean launcherSetCurrentWallpaper,
                                           boolean stillFileExists, boolean appOnlyPictureOnDisk) {
        if (appOnlyPictureOnDisk || !serviceRunning || launcherSetCurrentWallpaper) {
            return WallpaperPicture.MATCHES_SCREEN;
        }
        return stillFileExists ? WallpaperPicture.BEST_EFFORT : WallpaperPicture.NO_STILL;
    }

    /**
     * Whether any surface may sample the wallpaper image: Show wallpaper is on and the picture is
     * one the glass can blur. With the switch off the answer is no for every surface, whatever
     * radius a detached slot still stores.
     */
    public static boolean sampleable(boolean wallpaperShown, @NonNull WallpaperPicture picture) {
        return wallpaperShown && picture.blurs();
    }

    /**
     * Whether a sheet may draw the wallpaper scene's published frame: Show wallpaper is on (as
     * for the still), the glass samples a backdrop at all, and a frame is out. The picture's kind
     * does not matter: a scene has no still to be blurred.
     */
    public static boolean sceneStands(boolean wallpaperShown, boolean samples, boolean sceneOut) {
        return wallpaperShown && samples && sceneOut;
    }
}
