package com.termux.app.chrome;

import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.net.Uri;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.wallpaper.LayeredPhotoWallpaper;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * The file and system half of setting the launcher's "managed" wallpaper: hand the picture to
 * Android, keep the launcher's exact-picture copy and the stored wallpaper id in step. Runs off
 * the main thread and touches no view, so the picker page's Apply and {@code POST /v1/wallpaper}
 * (both through {@code WallpaperSlots.applyPhotoNow}, and the generated backgrounds through
 * {@code GeneratedWallpaperApplier}) share it and a wallpaper set any way is the same wallpaper to
 * the glass. A picture for the launcher alone ({@link #applyAppOnly}) keeps only the copy, and any
 * Home set to the phone ends it.
 */
public final class ManagedWallpaper {

    private static final String LOG_TAG = "ManagedWallpaper";

    /** Home screen, lock screen or both, as {@link WallpaperManager} flags. */
    public static final int FLAGS_HOME = WallpaperManager.FLAG_SYSTEM;
    public static final int FLAGS_LOCK = WallpaperManager.FLAG_LOCK;
    public static final int FLAGS_BOTH = WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK;

    private ManagedWallpaper() {
    }

    /** {@code home}, {@code lock} or {@code both} to its flags; 0 for anything else. */
    public static int flagsForTarget(@Nullable String target) {
        if (target == null) return 0;
        switch (target.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "home": return FLAGS_HOME;
            case "lock": return FLAGS_LOCK;
            case "both": return FLAGS_BOTH;
            default: return 0;
        }
    }

    /** The name {@link #flagsForTarget} takes for {@code flags}. */
    @NonNull
    public static String targetName(int flags) {
        boolean home = (flags & WallpaperManager.FLAG_SYSTEM) != 0;
        boolean lock = (flags & WallpaperManager.FLAG_LOCK) != 0;
        return home && lock ? "both" : lock ? "lock" : "home";
    }

    /** The screen's real size, portrait way round (width, height), from any Context. */
    @NonNull
    public static int[] portraitSize(@NonNull Context context) {
        DisplayMetrics metrics = new DisplayMetrics();
        WindowManager windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        if (windowManager != null) windowManager.getDefaultDisplay().getRealMetrics(metrics);
        int width = Math.max(1, metrics.widthPixels);
        int height = Math.max(1, metrics.heightPixels);
        return new int[] {Math.min(width, height), Math.max(width, height)};
    }

    /**
     * The file and system half of a wallpaper pick; runs off the main thread, touches no view.
     * {@code preferences} may be null, in which case the stored home id is not updated. The lock
     * id is stored after a set that touched the lock screen, and after a Home-only set while the
     * lock screen was still ours, so a lock wallpaper set by another app is told apart from ours
     * and stays told apart until a Lock choice is applied.
     *
     * @param kind what the picture is on Home: Android then gets the part Home page 1 shows ({@link HomeViewPolicy}).
     *             Null for one that is the lock screen's alone, which gets it as it was framed
     */
    public static boolean apply(@NonNull Context context, @NonNull WallpaperManager wallpaperManager,
                                @NonNull Uri source, int wallpaperFlags, int portraitWidth,
                                int portraitHeight, @Nullable TermuxAppSharedPreferences preferences,
                                @Nullable HomeViewPolicy.Kind kind) {
        return apply(context, wallpaperManager, source, wallpaperFlags, portraitWidth, portraitHeight, preferences,
            kind, true);
    }

    /**
     * As {@link #apply}, for a photo on the phone's Home while the launcher goes on wearing one of
     * its own: the launcher's copies, its mark and its colours stay as they are.
     */
    public static boolean applyBehind(@NonNull Context context, @NonNull WallpaperManager wallpaperManager,
                                      @NonNull Uri source, int wallpaperFlags, int portraitWidth,
                                      int portraitHeight, @Nullable TermuxAppSharedPreferences preferences) {
        return apply(context, wallpaperManager, source, wallpaperFlags, portraitWidth, portraitHeight, preferences,
            HomeViewPolicy.Kind.PLAIN_PHOTO, false);
    }

    private static boolean apply(@NonNull Context context, @NonNull WallpaperManager wallpaperManager,
                                 @NonNull Uri source, int wallpaperFlags, int portraitWidth,
                                 int portraitHeight, @Nullable TermuxAppSharedPreferences preferences,
                                 @Nullable HomeViewPolicy.Kind kind, boolean onLauncherToo) {
        Rect fullImage = fullImageBounds(context, source);
        TermuxAppSharedPreferences lockPrefs = preferences != null ? preferences
            : TermuxAppSharedPreferences.build(context, false);
        Rect centre = systemPart(fullImage, recordOf(source, fullImage), kind, kind != null && HomeViewPolicy.moves(context),
            portraitWidth, portraitHeight);
        boolean lockWasOurs = lockPrefs == null
            || lockIdUnchanged(lockPrefs.getManagedWallpaperLockId(), currentLockWallpaperId(context));
        try {
            if (!setCentre(context, wallpaperManager, source, fullImage, centre, wallpaperFlags)) {
                return false;
            }
            if (onLauncherToo && (wallpaperFlags & WallpaperManager.FLAG_SYSTEM) != 0) {
                // The exported and exact copies are the home screen's picture; a lock-only set
                // (the Lock slot) leaves them alone. A Layered photo ends before its picture is
                // replaced; applying one records its id again once this returns.
                if (lockPrefs != null) LayeredPhotoWallpaper.forget(lockPrefs.getSharedPreferences());
                exportCopyToBackgroundDirectory(context, source);
                promoteTempFile(context);
                int wallpaperId = currentSystemWallpaperId(context);
                if (preferences != null) {
                    // The exact copy is the phone's picture again: no longer the launcher's alone.
                    preferences.setWallpaperAppOnly(false);
                    preferences.setManagedWallpaperSystemId(wallpaperId);
                }
            }
            if ((wallpaperFlags & WallpaperManager.FLAG_LOCK) != 0 || lockWasOurs) {
                recordLockId(context, lockPrefs);
            }
            return true;
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to apply managed wallpaper", e);
            return false;
        }
    }

    /**
     * The launcher's own picture only: {@code source} (a picture {@link #stageSource} staged)
     * becomes the exact copy and the exported copy, exactly as a Home set makes them, and is
     * marked app-only. Android's home and lock wallpapers are not touched. The picture's Material
     * seed is stored before the mark, so a reader that sees it finds the copy (and the seed)
     * already there, and the stored system id is cleared, since the exact copy is no longer the
     * phone's picture. Blocking; call it off the main thread.
     *
     * @return false when the staged picture could not become the exact copy
     */
    public static boolean applyAppOnly(@NonNull Context context, @NonNull Uri source,
                                       @NonNull TermuxAppSharedPreferences preferences) {
        try {
            if (fullImageBounds(context, source) == null) return false;
            LayeredPhotoWallpaper.forget(preferences.getSharedPreferences());
            exportCopyToBackgroundDirectory(context, source);
            promoteTempFile(context);
            if (tempFile(context).isFile()
                || !WallpaperPictureReader.managedWallpaperExactFile(context).isFile()) {
                Logger.logError(LOG_TAG, "The app-only picture did not become the exact copy");
                return false;
            }
            // The picture's Material seed, taken here on the worker from a small decode so no
            // activity creation ever decodes it; before the mark, so a theme that sees the mark
            // finds the seed beside it.
            com.termux.app.theme.AppOnlyWallpaperColors.takeAndStoreSeed(context, preferences);
            markAppOnly(preferences);
            return true;
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to keep the app-only wallpaper", e);
            return false;
        }
    }

    /**
     * The exact copy is the launcher's own from here on: the mark first, then the phone's id goes. A
     * redraw between the two in the other order found the picture to be neither's, and asked the
     * phone for its wallpaper, with the card that offers to allow it (2026-12-31).
     */
    private static void markAppOnly(@NonNull TermuxAppSharedPreferences preferences) {
        preferences.setWallpaperAppOnly(true);
        preferences.setManagedWallpaperSystemId(TERMUX_APP.DEFAULT_VALUE_MANAGED_WALLPAPER_SYSTEM_ID);
    }

    /**
     * A picture tried on the launcher's own screen before it is set ({@code PendingWallpaper}):
     * the staged {@code source} becomes the exact copy and is marked app-only, as {@link
     * #applyAppOnly} does, but nothing else moves: no exported background copy, no end to a Layered
     * photo, and the Android wallpaper is not touched. The caller keeps what it must put back.
     * Blocking; call it off the main thread.
     *
     * @return false when the staged picture could not become the exact copy
     */
    public static boolean previewInApp(@NonNull Context context, @NonNull Uri source,
                                       @NonNull TermuxAppSharedPreferences preferences) {
        try {
            if (fullImageBounds(context, source) == null) return false;
            promoteTempFile(context, previewTempFile(context));
            if (previewTempFile(context).isFile()
                || !WallpaperPictureReader.managedWallpaperExactFile(context).isFile()) {
                Logger.logError(LOG_TAG, "The previewed picture did not become the exact copy");
                return false;
            }
            com.termux.app.theme.AppOnlyWallpaperColors.takeAndStoreSeed(context, preferences);
            markAppOnly(preferences);
            return true;
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to preview the wallpaper in the launcher", e);
            return false;
        }
    }

    /**
     * Puts the home screen's picture (the launcher's exact copy) on the lock screen as well, for
     * a Lock slot that is Same as Home while Home holds a photo. Blocking; call it off the main
     * thread. False when there is no exact copy or Android refused it.
     */
    public static boolean copyHomePictureToLock(@NonNull Context context) {
        File exact = WallpaperPictureReader.managedWallpaperExactFile(context);
        if (!exact.isFile()) {
            Logger.logInfo(LOG_TAG, "No managed home picture to copy to the lock screen");
            return false;
        }
        Uri staged = stageSource(context, exact);
        if (staged == null) return false;
        int[] portrait = portraitSize(context);
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
        // As Home shows it, so unlocking does not shift it.
        return apply(context, WallpaperManager.getInstance(context), staged, FLAGS_LOCK, portrait[0], portrait[1],
            null, prefs == null ? HomeViewPolicy.Kind.PLAIN_PHOTO : HomeViewPolicy.kindOf(prefs.getSharedPreferences()));
    }

    /**
     * Copies a picture into the pending file the picker's framing step writes, so {@link #apply} can
     * promote it to the launcher's exact copy exactly as it does after a pick.
     *
     * @return the pending file's URI, or null when the copy failed
     */
    @Nullable
    public static Uri stageSource(@NonNull Context context, @NonNull File source) {
        return stageSource(source, tempFile(context));
    }

    /** {@link #stageSource(Context, File)} into {@code pending}: previews stage into their own file. */
    @Nullable
    public static Uri stageSource(@NonNull File source, @NonNull File pending) {
        try {
            // The picture's home view record goes with it, or the pending one is cleared.
            FramedPicture.copy(source, pending);
            return Uri.fromFile(pending);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to stage the wallpaper picture", e);
            return null;
        }
    }

    /** The picture's pixel bounds, or null when it is not a readable image. */
    @Nullable
    public static Rect fullImageBounds(@NonNull Context context, @NonNull Uri uri) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream inputStream = openInputStream(context, uri)) {
            if (inputStream == null) {
                return null;
            }
            BitmapFactory.decodeStream(inputStream, null, options);
            if (options.outWidth <= 0 || options.outHeight <= 0) {
                return null;
            }
            return new Rect(0, 0, options.outWidth, options.outHeight);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to read wallpaper crop bounds", e);
            return null;
        }
    }

    /**
     * The screen-sized centre of the picked picture, in its own pixels: as tall as the picture,
     * and as wide as the portrait screen is at that height. The whole picture when it is not
     * wider than that — a picker that could not resize, or an unreadable header.
     */
    @Nullable
    public static Rect systemCentre(@Nullable Rect fullImage, int portraitWidth, int portraitHeight) {
        return systemPart(fullImage, null, portraitWidth, portraitHeight);
    }

    /**
     * The part of the picture the system gets for the home and lock screens
     * ({@link com.termux.app.wall.WallCanvas#systemPartInto}): the record's home view, or the
     * centre ({@link #systemCentre}) for a picture with no record.
     */
    @Nullable
    public static Rect systemPart(@Nullable Rect fullImage, @Nullable WallCanvasRecord record,
                                  int portraitWidth, int portraitHeight) {
        if (fullImage == null) return null;
        if (record == null && (portraitWidth <= 0 || portraitHeight <= 0)) return fullImage;
        int[] part = new int[4];
        com.termux.app.wall.WallCanvas.systemPartInto(fullImage.width(), fullImage.height(),
            record == null ? null : record.home, portraitWidth, portraitHeight, part);
        Rect out = new Rect(part[0], part[1], part[2], part[3]);
        return out.equals(fullImage) ? fullImage : out;
    }

    /**
     * {@link #systemPart(Rect, WallCanvasRecord, int, int)} for a picture that becomes Home's: the part Home page 1
     * shows of it, larger where it {@code moves} ({@link HomeViewPolicy#shown}), so unlocking does not shift it.
     */
    @Nullable
    static Rect systemPart(@Nullable Rect fullImage, @Nullable WallCanvasRecord record, @Nullable HomeViewPolicy.Kind kind,
                           boolean moves, int portraitWidth, int portraitHeight) {
        return systemPart(fullImage, fullImage == null || kind == null ? record : HomeViewPolicy.shown(kind, moves, record,
            fullImage.width(), fullImage.height(), portraitWidth, portraitHeight), portraitWidth, portraitHeight);
    }

    /** The record beside a staged picture, when the source is a file that has one that fits. */
    @Nullable
    static WallCanvasRecord recordOf(@NonNull Uri source, @Nullable Rect fullImage) {
        if (fullImage == null || !"file".equals(source.getScheme()) || source.getPath() == null) {
            return null;
        }
        return WallCanvasRecord.read(new File(source.getPath()), fullImage.width(),
            fullImage.height());
    }

    /**
     * Hands the system the screen-sized centre of the wide picture — cut here, so Android never
     * sees the wide image and cannot choose to fit it its own way — and falls back to streaming
     * the picture with the centre as its crop hint when the region cannot be decoded. A picture
     * that is not wider than the screen streams whole, exactly as before.
     */
    private static boolean setCentre(@NonNull Context context, @NonNull WallpaperManager wallpaperManager,
                                     @NonNull Uri source, @Nullable Rect fullImage,
                                     @Nullable Rect centre, int wallpaperFlags) {
        if (centre == null || centre.equals(fullImage)) {
            return setStream(context, wallpaperManager, source, fullImage, wallpaperFlags);
        }
        Bitmap region = null;
        try (InputStream inputStream = openInputStream(context, source)) {
            if (inputStream != null) {
                android.graphics.BitmapRegionDecoder decoder =
                    android.graphics.BitmapRegionDecoder.newInstance(inputStream, false);
                if (decoder != null) {
                    BitmapFactory.Options options = new BitmapFactory.Options();
                    options.inPreferredConfig = Bitmap.Config.ARGB_8888;
                    region = decoder.decodeRegion(centre, options);
                    decoder.recycle();
                }
            }
            if (region != null) {
                wallpaperManager.setBitmap(region, null, true, wallpaperFlags);
                return true;
            }
        } catch (Exception | OutOfMemoryError e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to apply the managed wallpaper's centre; streaming with a crop hint", e);
        } finally {
            if (region != null) region.recycle();
        }
        return setStream(context, wallpaperManager, source, centre, wallpaperFlags);
    }

    private static boolean setStream(@NonNull Context context, @NonNull WallpaperManager wallpaperManager,
                                     @NonNull Uri source, @Nullable Rect visibleCropHint,
                                     int wallpaperFlags) {
        if (visibleCropHint != null) {
            try (InputStream inputStream = openInputStream(context, source)) {
                if (inputStream == null) {
                    return false;
                }
                wallpaperManager.setStream(inputStream, visibleCropHint, true, wallpaperFlags);
                return true;
            } catch (Exception e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Failed to apply managed wallpaper with crop hint; retrying without hint", e);
            }
        }

        try (InputStream inputStream = openInputStream(context, source)) {
            if (inputStream == null) {
                return false;
            }
            wallpaperManager.setStream(inputStream, null, true, wallpaperFlags);
            return true;
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to apply managed wallpaper without crop hint", e);
            return false;
        }
    }

    private static void exportCopyToBackgroundDirectory(@NonNull Context context, @NonNull Uri source) {
        File backgroundDir = TermuxConstants.TERMUX_BACKGROUND_DIR;
        if (!backgroundDir.exists() && !backgroundDir.mkdirs()) {
            Logger.logError(LOG_TAG, "Failed to create termux background directory at: " + backgroundDir.getAbsolutePath());
            return;
        }

        File destination = TermuxConstants.TERMUX_BACKGROUND_IMAGE_FILE;
        try (InputStream inputStream = openInputStream(context, source);
             FileOutputStream outputStream = new FileOutputStream(destination, false)) {
            if (inputStream == null) {
                Logger.logError(LOG_TAG, "Failed to export wallpaper copy: could not open source stream");
                return;
            }
            byte[] buffer = new byte[8192];
            int read;
            while ((read = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, read);
            }
            outputStream.flush();
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to export wallpaper copy to " + destination.getAbsolutePath(), e);
        }
    }

    @Nullable
    private static InputStream openInputStream(@NonNull Context context, @NonNull Uri uri) {
        try {
            if ("file".equals(uri.getScheme())) {
                return new FileInputStream(new File(uri.getPath()));
            }
            return context.getContentResolver().openInputStream(uri);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to open wallpaper stream", e);
            return null;
        }
    }

    /**
     * Where the picker's framing step writes the picture, and where every set stages its picture
     * before {@link #apply}. A framed photo is moved out at once ({@code WallpaperSlots.adoptFramedPhoto})
     * so a later set cannot overwrite a photo still waiting for Apply.
     */
    @NonNull
    public static File tempFile(@NonNull Context context) {
        File directory = new File(context.getFilesDir(), "managed-wallpaper");
        if (!directory.exists()) {
            directory.mkdirs();
        }
        return new File(directory, "system-wallpaper-pending.png");
    }

    /** Where a preview stages its picture: never the file a set stages into. */
    @NonNull
    public static File previewTempFile(@NonNull Context context) {
        return new File(tempFile(context).getParentFile(), "system-wallpaper-preview.png");
    }

    private static void promoteTempFile(@NonNull Context context) {
        promoteTempFile(context, tempFile(context));
    }

    private static void promoteTempFile(@NonNull Context context, @NonNull File tempFile) {
        if (!tempFile.isFile()) {
            return;
        }
        File exactFile = WallpaperPictureReader.managedWallpaperExactFile(context);
        // Renamed over the exact copy, never deleted first: a rename that fails leaves the copy. The
        // stored picture's record is replaced with it: the pending one, or none.
        if (!FramedPicture.move(tempFile, exactFile)) {
            Logger.logError(LOG_TAG, "Failed to promote managed wallpaper temp file");
        }
    }

    /**
     * Whether the lock screen is still the one the launcher last recorded (or none was recorded
     * yet): only then may a Home-only set move the baseline, which a shared lock id can follow.
     */
    static boolean lockIdUnchanged(int storedId, int currentId) {
        return storedId == 0 || currentId == 0 || storedId == currentId;
    }

    /** Stores what the system reports for the lock screen now, as the baseline for {@link #currentLockWallpaperId}. */
    private static void recordLockId(@NonNull Context context, @Nullable TermuxAppSharedPreferences preferences) {
        TermuxAppSharedPreferences target = preferences != null ? preferences
            : TermuxAppSharedPreferences.build(context, false);
        int id = currentLockWallpaperId(context);
        if (target != null && id != 0) target.setManagedWallpaperLockId(id);
    }

    /** The system's lock wallpaper id (whatever Android uses for a lock that shares Home's picture); 0 when unreadable. */
    public static int currentLockWallpaperId(@NonNull Context context) {
        try {
            return WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_LOCK);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to resolve current lock wallpaper id", e);
            return 0;
        }
    }

    public static int currentSystemWallpaperId(@NonNull Context context) {
        try {
            return WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_SYSTEM);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to resolve current system wallpaper id", e);
            return -1;
        }
    }
}
