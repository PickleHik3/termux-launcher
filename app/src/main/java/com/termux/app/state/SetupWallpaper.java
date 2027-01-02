package com.termux.app.state;

import android.app.WallpaperManager;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.chrome.FramedPicture;
import com.termux.app.chrome.WallCanvasRecord;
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
import java.util.Collection;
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
 * leaves it the old one where Home alone was set; after it stands which of the launcher's pictures that is, where it is known.
 * {@code elsewhere} is one that cannot be read, and so not put back.
 *
 * <p>A PICTURE is its file's name among the kept ones, and with a plus before each: the part of it that the user chose
 * ({@link WallCanvasRecord}), and the whole photo Depth effects is made from with its own part, where that is another.
 */
final class SetupWallpaper {
    static final String HOME = "home", LOCK = "lock";
    private static final String NONE = "-";
    /** The lock screen shows Home's picture. */
    static final String SAME = "same";
    /** In {@link KeptFiles#note}: which picture Android's own file was made of, and which photo an original was. */
    private static final String MADE_OF = "made-of:", ORIGINAL = "original:";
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
        String held = picture == null ? null : framed(kept, picture);
        WallpaperMotion motion = ShaderStore.readMotion(prefs);
        String layered = LayeredPhotoWallpaper.activeId(prefs);
        if (held != null && !motion.moves()) held += original(app, kept, held);
        String home;
        if (motion.moves()) home = motion.kind.name().toLowerCase(java.util.Locale.ROOT) + ":" + (held == null ? NONE : held) + ":" + motion.format();
        else if (held == null) home = ELSEWHERE + ":" + NONE + ":" + ManagedWallpaper.currentSystemWallpaperId(app);
        else if (layered != null && !layered.isEmpty()) home = LAYERED + ":" + held + ":" + layered;
        else home = (slots.appOnly ? OWN : PHOTO) + ":" + held;
        entries.put(Setup.WALLPAPER + "/" + HOME, home);
        boolean shares = sharesHome(app, slots), copied = slots.lock.sameAsHome && !shares;
        File lockPicture = shares ? null : copied ? WallpaperSlots.ownLockPicture(app) : slots.lock.photoFile;
        String lock = lockPicture == null ? null : copied ? kept.keep(lockPicture) : framed(kept, lockPicture);
        if (copied && lockPicture != null) lockPicture.delete();
        if (shares && held != null) learn(app, kept, held);
        String of = copied && lock != null ? kept.noted(MADE_OF + lock) : null;
        entries.put(Setup.WALLPAPER + "/" + LOCK, shares ? SAME
            : (lock == null ? ELSEWHERE + ":" + NONE + ":" + ManagedWallpaper.currentLockWallpaperId(app) : PHOTO + ":" + lock)
                + (copied || slots.lockUnderAppOnly ? ":" + SAME : "") + (of == null ? "" : ":" + of));
        return entries;
    }

    /** {@code picture} and the part of it that is shown; null where it cannot be kept. */
    @Nullable
    private static String framed(@NonNull KeptFiles kept, @NonNull File picture) {
        String held = kept.keep(picture), part = held != null && FramedPicture.hasFraming(picture) ? kept.keep(WallCanvasRecord.fileFor(picture)) : null;
        return part == null ? held : held + "+" + part;
    }

    /** What comes after {@code held} for the photo it was made of; "" where that is the same one, or the picture another app's. */
    @NonNull
    private static String original(@NonNull Context app, @NonNull KeptFiles kept, @NonNull String held) {
        HomeWallpaper home = HomeWallpaper.of(app);
        if (home.isForeign()) return "";
        File whole = home.keptOriginal();
        String original = whole == null ? null : framed(kept, whole);
        if (original == null) original = NONE;
        else kept.note(ORIGINAL + original, home.keptIdentity());
        if (original.equals(held)) return "";
        return (held.contains("+") ? "+" : "+" + NONE + "+") + original;
    }

    /** Android's own file of {@code picture}, which both screens show: the lock screen keeps it when Home alone is set. */
    private static void learn(@NonNull Context app, @NonNull KeptFiles kept, @NonNull String picture) {
        String shown = ManagedWallpaper.currentSystemWallpaperId(app) + ":" + picture;
        if (shown.equals(learned)) return;
        File file = WallpaperSlots.systemHomePicture(app);
        String name = file == null ? null : KeptFiles.nameOf(file);
        if (name == null) return;
        kept.note(MADE_OF + name, picture);
        learned = shown;
    }

    /** What {@link #learn} looked at last: the file is large, and a look is taken around every step of a chat. */
    @Nullable private static volatile String learned;

    /** Whether the lock screen has a picture of its own in {@code lock} and is to show Home's all the same. */
    private static boolean isToShare(@NonNull String lock) {
        return (lock + ":").contains(":" + SAME + ":");
    }

    /** Whether the lock screen shows after {@code changes} what it showed before: Home alone was set, and it kept the picture that was on both. */
    static boolean lockKeptItsPicture(@NonNull Map<String, Setup.Change> changes) {
        Setup.Change lock = changes.get(Setup.WALLPAPER + "/" + LOCK), home = changes.get(Setup.WALLPAPER + "/" + HOME);
        if (lock == null || home == null || home.before == null || !SAME.equals(lock.before) || lock.after == null || !isToShare(lock.after)) return false;
        String[] shown = lock.after.split(":", 4);
        String was = home.before.split(":", 3)[1];
        return shown[1].equals(was) || shown[1].equals(NONE) || was.equals(NONE) || shown.length == 4 && shown[3].equals(was);
    }

    /**
     * Whether the way back over {@code changes} leaves the lock screen as it is: it showed Home's picture, and that one is
     * not what Home will show, as someone gave Home another since. {@code touched}: all that was changed, also what
     * {@code changes} leaves out because it was changed again.
     */
    static boolean lockStays(@NonNull Setup now, @NonNull Map<String, Setup.Change> changes, @NonNull Collection<String> touched) {
        Setup.Change lock = changes.get(Setup.WALLPAPER + "/" + LOCK), home = changes.get(Setup.WALLPAPER + "/" + HOME);
        if (lock == null || !SAME.equals(lock.before)) return false;
        String shows = now.entries.get(Setup.WALLPAPER + "/" + HOME);
        if (home != null) return shows != null && !shows.equals(home.before) && !shows.equals(home.after);
        // Where the lock screen alone was changed, it shows again whatever Home does.
        return touched.contains(Setup.WALLPAPER + "/" + HOME);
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
        if ((homeToo || home != null) && !home(app, kept, home, along, homeToo)) failed.add(HOME);
        boolean lockToo = along && home != null, done = true;
        if (lockToo && failed.contains(HOME)) {
            // It is to show Home's picture, and what Home has now is not that one.
            done = !written;
        } else if (lockToo && home.contains(":" + NONE)) {
            // Nobody knows which picture that was. Both screens still show it where none was set since.
            done = !written && now.home.photoFile == null;
        } else if (lockToo ? home.startsWith(LAYERED + ":") : written) {
            // One with Depth effects is set for Home alone.
            done = lock(app, kept, lockToo ? SAME : lock, failed.contains(HOME) || (home == null ? now.appOnly : home.startsWith(OWN + ":")));
        }
        if (!done) failed.add(LOCK);
        if (!homeToo) failed.remove(HOME);
        return failed;
    }

    /** {@code anew}: Home had another since; else it is only set once more for the lock screen, and the photo it was made of stays. */
    private static boolean home(@NonNull Context app, @NonNull KeptFiles kept, @Nullable String as, boolean lockToo, boolean anew) {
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
                String error = own ? WallpaperSlots.applyAppOnlyNow(app, picture, HomeWallpaper.SetKind.RETIRED_REAPPLY)
                    : WallpaperSlots.applyPhotoNow(app, picture, flags, true, lockToo ? TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME : null,
                        HomeWallpaper.SetKind.RETIRED_REAPPLY);
                if (error != null) return false;
            }
            if (anew) originalBack(app, kept, parts[1]);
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
            if (picture != null) FramedPicture.delete(picture);
        }
    }

    /** The photo that {@code held} was made of is there again for Depth effects: it names one, or is that itself. */
    private static void originalBack(@NonNull Context app, @NonNull KeptFiles kept, @NonNull String held) {
        String[] pieces = held.split("\\+", 3);
        String name = pieces.length < 3 ? held : pieces[2];
        File whole = picture(app, kept, name);
        if (whole == null || !HomeWallpaper.of(app).adopt(whole, kept.noted(ORIGINAL + name))) HomeWallpaper.of(app).clear();
        if (whole != null) FramedPicture.delete(whole);
    }

    /** {@code notHomes}: Home's picture is none for the lock screen: the launcher's alone, or not the one it is to be. */
    private static boolean lock(@NonNull Context app, @NonNull KeptFiles kept, @Nullable String as, boolean notHomes) {
        if (as == null) return false;
        if (as.startsWith(ELSEWHERE)) {
            // The nearest to it is what it was to be; whether it was that nobody can say.
            if (isToShare(as) && !notHomes) lock(app, kept, SAME, false);
            return false;
        }
        File picture = null;
        try {
            if (as.equals(SAME)) {
                File home = WallpaperSlots.homePhoto(app);
                return home != null && WallpaperSlots.applyPhotoNow(app, home, WallpaperManager.FLAG_LOCK, false,
                    TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME, HomeWallpaper.SetKind.RETIRED_REAPPLY) == null;
            }
            String[] parts = as.split(":", 4);
            picture = picture(app, kept, parts[1]);
            if (picture == null || WallpaperSlots.applyPhotoNow(app, picture, WallpaperManager.FLAG_LOCK, false,
                isToShare(as) ? TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME : TERMUX_APP.VALUE_WALLPAPER_LOCK_PHOTO, HomeWallpaper.SetKind.CHOSEN_PHOTO) != null) return false;
            if (parts.length == 4) {
                // Packed anew, and still of the same picture.
                File shown = WallpaperSlots.ownLockPicture(app);
                String name = shown == null ? null : KeptFiles.nameOf(shown);
                if (name != null) kept.note(MADE_OF + name, parts[3]);
                if (shown != null) shown.delete();
            }
            return true;
        } finally {
            if (picture != null) FramedPicture.delete(picture);
        }
    }

    /** A copy of {@code held} with a picture's name, and its part beside it: a kept file has none, and what sets it may move it. */
    @Nullable
    private static File picture(@NonNull Context app, @NonNull KeptFiles kept, @NonNull String held) {
        if (held.equals(NONE)) return null;
        String[] pieces = held.split("\\+");
        File copy = new File(app.getCacheDir(), "put-back-" + java.util.UUID.randomUUID() + ".png");
        try {
            kept.putBack(pieces[0], copy);
            if (pieces.length > 1 && !pieces[1].equals(NONE)) kept.putBack(pieces[1], WallCanvasRecord.fileFor(copy));
            return copy;
        } catch (java.io.IOException | RuntimeException e) {
            FramedPicture.delete(copy);
            return null;
        }
    }

    @NonNull
    private static SharedPreferences prefs(@NonNull Context app) {
        return app.getSharedPreferences(TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION, Context.MODE_PRIVATE);
    }
}
