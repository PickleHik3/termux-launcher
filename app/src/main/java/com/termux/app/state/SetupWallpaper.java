package com.termux.app.state;

import android.app.WallpaperManager;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.chrome.scene.WallpaperMotion;
import com.termux.app.chrome.wallpaper.HomeWallpaper;
import com.termux.app.chrome.wallpaper.LayeredPhotoWallpaper;
import com.termux.app.chrome.ManagedWallpaper;
import com.termux.app.chrome.scene.ShaderStore;
import com.termux.app.chrome.wallpaper.WallpaperSlots;
import com.termux.launcherctl.DeviceControlRoutes;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.io.File;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The home and the lock screen's pictures in a {@link Setup}.
 *
 * <p>Home reads as {@code KIND:PICTURE:ID}: {@code photo} the phone has too, {@code own} one only the launcher shows,
 * {@code layered} one with Depth effects, {@code shader} or {@code video} with the picture beneath. Lock is {@code same},
 * or {@code photo:PICTURE}; with {@code :same} at the end it is a picture of its own although it is to be the same: Android
 * leaves it the old one where Home alone was set. {@code elsewhere} is one that cannot be read, and so not put back.
 */
final class SetupWallpaper {
    static final String HOME = "home", LOCK = "lock";
    private static final String NONE = "-";
    /** The lock screen shows Home's picture. */
    static final String SAME = "same";
    private static final String ELSEWHERE = "elsewhere", PHOTO = "photo", OWN = "own", LAYERED = "layered";

    private SetupWallpaper() {
    }

    @WorkerThread
    @NonNull
    static Map<String, String> read(@NonNull Context app, @NonNull KeptFiles kept) {
        Map<String, String> entries = new TreeMap<>();
        WallpaperSlots.State slots = WallpaperSlots.read(app);
        SharedPreferences prefs = prefs(app);
        File picture = slots.home.photoFile != null ? slots.home.photoFile : WallpaperSlots.systemHomePicture(app);
        String held = picture == null ? null : kept.keep(picture);
        WallpaperMotion motion = ShaderStore.readMotion(prefs);
        String layered = LayeredPhotoWallpaper.activeId(prefs);
        String home;
        if (motion.moves()) home = motion.kind.name().toLowerCase(java.util.Locale.ROOT) + ":" + (held == null ? NONE : held) + ":" + motion.format();
        else if (held == null) home = ELSEWHERE + ":" + NONE + ":" + ManagedWallpaper.currentSystemWallpaperId(app);
        else if (layered != null && !layered.isEmpty()) home = LAYERED + ":" + held + ":" + layered;
        else home = (slots.appOnly ? OWN : PHOTO) + ":" + held;
        entries.put(Setup.WALLPAPER + "/" + HOME, home);
        boolean shares = sharesHome(app, slots), copied = slots.lock.sameAsHome && !shares;
        File lockPicture = shares ? null : copied ? WallpaperSlots.ownLockPicture(app) : slots.lock.photoFile;
        String lock = lockPicture == null ? null : kept.keep(lockPicture);
        if (copied && lockPicture != null) lockPicture.delete();
        entries.put(Setup.WALLPAPER + "/" + LOCK, shares ? SAME
            : (lock == null ? ELSEWHERE + ":" + NONE + ":" + ManagedWallpaper.currentLockWallpaperId(app) : PHOTO + ":" + lock)
                + (copied || slots.lockUnderAppOnly ? ":" + SAME : ""));
        return entries;
    }

    /** Whether the lock screen shows after {@code changes} what it showed before: Home alone was set, and it kept the picture that was on both. */
    static boolean lockKeptItsPicture(@NonNull Map<String, Setup.Change> changes) {
        Setup.Change lock = changes.get(Setup.WALLPAPER + "/" + LOCK), home = changes.get(Setup.WALLPAPER + "/" + HOME);
        if (lock == null || home == null || home.before == null || !SAME.equals(lock.before) || lock.after == null || !lock.after.endsWith(":" + SAME)) return false;
        String shown = lock.after.split(":")[1], was = home.before.split(":", 3)[1];
        return shown.equals(was) || shown.equals(NONE) || was.equals(NONE);
    }

    private static boolean sharesHome(@NonNull Context app, @NonNull WallpaperSlots.State slots) {
        return slots.lock.sameAsHome && WallpaperSlots.lockSharesHome(app);
    }

    /** Sets what {@code pictures} name; the names of those that could not be. */
    @WorkerThread
    @NonNull
    static Set<String> write(@NonNull Context app, @NonNull KeptFiles kept, @NonNull Map<String, String> pictures) {
        Set<String> failed = new TreeSet<>();
        String home = pictures.get(HOME), lock = pictures.get(LOCK);
        boolean written = pictures.containsKey(LOCK);
        WallpaperSlots.State now = WallpaperSlots.read(app);
        boolean homeToo = pictures.containsKey(HOME);
        if (!homeToo && SAME.equals(lock)) {
            // A copy of Home's would stay when Home's changes: it is shared again only where both are set at once.
            String shown = read(app, kept).get(Setup.WALLPAPER + "/" + HOME);
            if (shown != null && !shown.startsWith(OWN) && !shown.startsWith(LAYERED) && !shown.contains(":" + NONE)) home = shown;
        }
        // A lock screen that shows Home's picture, and did all along, is not written, and its picture changes all the same.
        boolean along = written ? SAME.equals(lock) : sharesHome(app, now);
        if ((homeToo || home != null) && !home(app, kept, home, along)) failed.add(HOME);
        boolean lockToo = along && home != null, done = true;
        if (lockToo && failed.contains(HOME)) {
            // It is to show Home's picture, and what Home has now is not that one.
            done = !written;
        } else if (lockToo && home.contains(":" + NONE)) {
            // Nobody knows which picture that was. Both screens still show it where none was set since.
            done = !written && now.home.photoFile == null;
        } else if (lockToo ? home.startsWith(LAYERED + ":") : written) {
            // One with Depth effects is set for Home alone.
            done = lock(app, kept, lockToo ? SAME : lock, home == null ? now.appOnly : home.startsWith(OWN + ":"));
        }
        if (!done) failed.add(LOCK);
        if (!homeToo) failed.remove(HOME);
        return failed;
    }

    private static boolean home(@NonNull Context app, @NonNull KeptFiles kept, @Nullable String as, boolean lockToo) {
        String[] parts = as == null ? new String[0] : as.split(":", 3);
        if (parts.length < 2 || parts[0].equals(ELSEWHERE)) return false;
        boolean moves = parts[0].equals("shader") || parts[0].equals("video");
        File picture = picture(app, kept, parts[1]);
        if (picture == null && !moves) return false;
        boolean own = parts[0].equals(OWN);
        int flags = WallpaperManager.FLAG_SYSTEM | (lockToo ? WallpaperManager.FLAG_LOCK : 0);
        try {
            boolean layered = parts[0].equals(LAYERED) && parts.length == 3 && LayeredPhotoWallpaper.applyNow(app, parts[2]) == null;
            if (!layered && picture != null) {
                String error = own ? WallpaperSlots.applyAppOnlyNow(app, picture, HomeWallpaper.SetKind.CHOSEN_PHOTO)
                    : WallpaperSlots.applyPhotoNow(app, picture, flags, true, lockToo ? TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME : null,
                        HomeWallpaper.SetKind.CHOSEN_PHOTO);
                if (error != null) return false;
            }
            if (!moves) {
                DeviceControlRoutes.photoLanded(app, WallpaperManager.FLAG_SYSTEM);
                return true;
            }
            WallpaperMotion motion = WallpaperMotion.parse(parts.length < 3 ? "" : parts[2]);
            if (!motion.moves() || !ShaderStore.installed(app, motion)) return false;
            ShaderStore.apply(app, prefs(app), motion);
            DeviceControlRoutes.homeWallpaperLanded(app, WallpaperManager.FLAG_SYSTEM);
            return true;
        } finally {
            if (picture != null) picture.delete();
        }
    }

    /** {@code appOnly}: Home's picture is the launcher's alone, and no lock screen's. */
    private static boolean lock(@NonNull Context app, @NonNull KeptFiles kept, @Nullable String as, boolean appOnly) {
        if (as == null) return false;
        if (as.startsWith(ELSEWHERE)) {
            // The nearest to it is what it was to be; whether it was that nobody can say.
            if (as.endsWith(":" + SAME) && !appOnly) lock(app, kept, SAME, false);
            return false;
        }
        File picture = null;
        try {
            if (as.equals(SAME)) {
                File home = WallpaperSlots.homePhoto(app);
                return home != null && WallpaperSlots.applyPhotoNow(app, home, WallpaperManager.FLAG_LOCK, false,
                    TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME, HomeWallpaper.SetKind.RETIRED_REAPPLY) == null;
            }
            String[] parts = as.split(":", 3);
            picture = picture(app, kept, parts[1]);
            return picture != null && WallpaperSlots.applyPhotoNow(app, picture, WallpaperManager.FLAG_LOCK, false,
                parts.length == 3 ? TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME : TERMUX_APP.VALUE_WALLPAPER_LOCK_PHOTO, HomeWallpaper.SetKind.CHOSEN_PHOTO) == null;
        } finally {
            if (picture != null) picture.delete();
        }
    }

    /** A copy with a picture's name: a kept file has none, and what sets it may move it. */
    @Nullable
    private static File picture(@NonNull Context app, @NonNull KeptFiles kept, @NonNull String hash) {
        if (hash.equals(NONE)) return null;
        File copy = new File(app.getCacheDir(), "put-back-" + java.util.UUID.randomUUID() + ".png");
        try {
            kept.putBack(hash, copy);
            return copy;
        } catch (java.io.IOException | RuntimeException e) {
            return null;
        }
    }

    @NonNull
    private static SharedPreferences prefs(@NonNull Context app) {
        return app.getSharedPreferences(TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION, Context.MODE_PRIVATE);
    }
}
