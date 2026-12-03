package com.termux.app.chrome;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wall.WallCanvas;
import com.termux.shared.logger.Logger;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * A managed wallpaper's home view record (ADR 0047): where the home view is inside the stored
 * picture, and, for a picture cut from a photo (a Layered photo), where the stored picture came
 * from in that photo, so its layers register through the framing rather than by pixel-equal files.
 *
 * <p>It lives beside its picture as {@code <picture name>.canvas}, a few lines of text, and moves
 * with it: staging a picture stages its record, promoting the pending picture to the exact copy
 * promotes the record or removes the old one ({@link ManagedWallpaper}). A record whose picture
 * size does not match the picture beside it is read as none. A wallpaper with no record keeps the
 * pan and the system copy it always had.</p>
 *
 * <pre>
 * wallcanvas 1
 * picture W H
 * home L T R B
 * photo W H        (optional)
 * source L T R B   (optional, in the photo's pixels)
 * </pre>
 */
public final class WallCanvasRecord {

    private static final String LOG_TAG = "WallCanvasRecord";
    private static final String HEADER = "wallcanvas 1";
    /** A record is a few lines; anything larger is not one. */
    private static final long MAX_BYTES = 1024;
    public static final String SUFFIX = ".canvas";

    public final int pictureWidth;
    public final int pictureHeight;
    /** The home view in the stored picture's pixels. */
    @NonNull public final int[] home;
    /** The photo the stored picture was cut from, or 0 when it was not cut from one. */
    public final int photoWidth;
    public final int photoHeight;
    /** The stored picture's rectangle in that photo's pixels, or null. */
    @Nullable public final int[] source;

    public WallCanvasRecord(int pictureWidth, int pictureHeight, @NonNull int[] home,
                            int photoWidth, int photoHeight, @Nullable int[] source) {
        this.pictureWidth = pictureWidth;
        this.pictureHeight = pictureHeight;
        this.home = home.clone();
        boolean hasSource = source != null && photoWidth > 0 && photoHeight > 0;
        this.photoWidth = hasSource ? photoWidth : 0;
        this.photoHeight = hasSource ? photoHeight : 0;
        this.source = hasSource ? source.clone() : null;
    }

    /** True when the record can describe a picture of this size. */
    public boolean fits(int width, int height) {
        return width == pictureWidth && height == pictureHeight && width > 0 && height > 0
            && home[WallCanvas.LEFT] >= 0 && home[WallCanvas.TOP] >= 0
            && home[WallCanvas.RIGHT] <= width && home[WallCanvas.BOTTOM] <= height
            && home[WallCanvas.RIGHT] > home[WallCanvas.LEFT]
            && home[WallCanvas.BOTTOM] > home[WallCanvas.TOP];
    }

    @NonNull
    public String format() {
        StringBuilder out = new StringBuilder(HEADER).append('\n');
        out.append("picture ").append(pictureWidth).append(' ').append(pictureHeight).append('\n');
        out.append("home");
        for (int v : home) out.append(' ').append(v);
        out.append('\n');
        if (source != null) {
            out.append("photo ").append(photoWidth).append(' ').append(photoHeight).append('\n');
            out.append("source");
            for (int v : source) out.append(' ').append(v);
            out.append('\n');
        }
        return out.toString();
    }

    /** The record in {@code text}, or null when it is not one. */
    @Nullable
    public static WallCanvasRecord parse(@Nullable String text) {
        if (text == null) return null;
        String[] lines = text.split("\n");
        if (lines.length < 3 || !HEADER.equals(lines[0].trim())) return null;
        int[] picture = null, home = null, photo = null, source = null;
        for (int i = 1; i < lines.length; i++) {
            String[] parts = lines[i].trim().split(" +");
            if (parts.length == 0) continue;
            int[] numbers = numbers(parts);
            if (numbers == null) return null;
            switch (parts[0]) {
                case "picture": picture = numbers.length == 2 ? numbers : null; break;
                case "home": home = numbers.length == 4 ? numbers : null; break;
                case "photo": photo = numbers.length == 2 ? numbers : null; break;
                case "source": source = numbers.length == 4 ? numbers : null; break;
                default: break;
            }
        }
        if (picture == null || home == null) return null;
        WallCanvasRecord record = new WallCanvasRecord(picture[0], picture[1], home,
            photo == null ? 0 : photo[0], photo == null ? 0 : photo[1],
            photo == null ? null : source);
        return record.fits(picture[0], picture[1]) ? record : null;
    }

    @Nullable
    private static int[] numbers(@NonNull String[] parts) {
        int[] out = new int[parts.length - 1];
        try {
            for (int i = 1; i < parts.length; i++) out[i - 1] = Integer.parseInt(parts[i]);
        } catch (NumberFormatException e) {
            return null;
        }
        return out;
    }

    // ---- Files --------------------------------------------------------------------------------

    /** Where {@code picture}'s record lives. */
    @NonNull
    public static File fileFor(@NonNull File picture) {
        return new File(picture.getParentFile(), picture.getName() + SUFFIX);
    }

    /**
     * {@code picture}'s record when it has one that fits a picture {@code width} x {@code height},
     * else null. Any thread; a few hundred bytes read.
     */
    @Nullable
    public static WallCanvasRecord read(@NonNull File picture, int width, int height) {
        File file = fileFor(picture);
        if (!file.isFile() || file.length() > MAX_BYTES) return null;
        byte[] bytes = new byte[(int) file.length()];
        try (InputStream in = new FileInputStream(file)) {
            int at = 0;
            while (at < bytes.length) {
                int read = in.read(bytes, at, bytes.length - at);
                if (read < 0) break;
                at += read;
            }
        } catch (IOException e) {
            return null;
        }
        WallCanvasRecord record = parse(new String(bytes, StandardCharsets.UTF_8));
        return record != null && record.fits(width, height) ? record : null;
    }

    /** Beside the record while it is written. */
    @NonNull
    static File tempFor(@NonNull File picture) {
        return new File(picture.getParentFile(), picture.getName() + SUFFIX + ".tmp");
    }

    /**
     * Writes the record beside {@code picture}, atomically (a temporary file renamed over it), so a
     * write that fails leaves the previous record readable; false when it could not be written.
     */
    public static boolean write(@NonNull File picture, @NonNull WallCanvasRecord record) {
        File temp = tempFor(picture);
        try {
            try (FileOutputStream out = new FileOutputStream(temp, false)) {
                out.write(record.format().getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            if (!temp.renameTo(fileFor(picture))) throw new IOException("rename failed");
            return true;
        } catch (IOException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to write the home view record", e);
            if (temp.isFile() && !temp.delete()) {
                Logger.logError(LOG_TAG, "Failed to remove a half-written home view record");
            }
            return false;
        }
    }

    /**
     * Replaces {@code previous} (what the picture's record was when the change was worked out; null
     * for none) with {@code next}, but only while the record on disk still is {@code previous}: a
     * picture replaced meanwhile keeps its own. Off the main thread; false when nothing was written.
     */
    public static boolean writeIfCurrent(@NonNull File picture, @Nullable WallCanvasRecord previous,
                                         @NonNull WallCanvasRecord next) {
        WallCanvasRecord current = read(picture, next.pictureWidth, next.pictureHeight);
        if (current == null ? previous != null : !current.equals(previous)) return false;
        return write(picture, next);
    }

    /**
     * The home view record a plain photo is shown with under Terl: re-fitted to the standard reach
     * below ({@link WallCanvas#refitVerticalReachInto}), the part its first page showed standing in
     * for a missing record. {@code record} itself (the same instance, null included) when Terl is
     * off (a crop is left alone there, ADR 0047) or the framing already has the room.
     */
    @Nullable
    public static WallCanvasRecord refitted(@Nullable WallCanvasRecord record, int width,
                                            int height, int screenShortPx, int screenLongPx,
                                            boolean terlOn, @NonNull float[] scratch) {
        if (!terlOn || width <= 0 || height <= 0) return record;
        int[] home = new int[4];
        if (record != null) {
            System.arraycopy(record.home, 0, home, 0, 4);
        } else {
            WallCanvas.legacyHomeInto(width, height, screenShortPx, screenLongPx, scratch, home);
        }
        int[] fitted = new int[4];
        if (!WallCanvas.refitVerticalReachInto(width, height, home, fitted)) return record;
        WallCanvasRecord next = record == null
            ? new WallCanvasRecord(width, height, fitted, 0, 0, null)
            : new WallCanvasRecord(record.pictureWidth, record.pictureHeight, fitted,
                record.photoWidth, record.photoHeight, record.source);
        return next.fits(width, height) ? next : record;
    }

    /**
     * Makes {@code to}'s record a copy of {@code from}'s, or removes it when {@code from} has none:
     * a picture moved or copied takes its record with it, and never a stale one.
     */
    public static void carry(@NonNull File from, @NonNull File to) {
        File source = fileFor(from);
        File target = fileFor(to);
        if (!source.isFile()) {
            if (target.exists() && !target.delete()) {
                Logger.logError(LOG_TAG, "Failed to remove a stale home view record");
            }
            return;
        }
        try (InputStream in = new FileInputStream(source);
             FileOutputStream out = new FileOutputStream(target, false)) {
            byte[] buffer = new byte[(int) Math.min(MAX_BYTES, Math.max(1, source.length()))];
            int read;
            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
        } catch (IOException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to carry the home view record", e);
            target.delete();
        }
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof WallCanvasRecord)) return false;
        WallCanvasRecord that = (WallCanvasRecord) o;
        return pictureWidth == that.pictureWidth && pictureHeight == that.pictureHeight
            && Arrays.equals(home, that.home) && photoWidth == that.photoWidth
            && photoHeight == that.photoHeight && Arrays.equals(source, that.source);
    }

    @Override
    public int hashCode() {
        return 31 * Arrays.hashCode(home) + Arrays.hashCode(source) + pictureWidth;
    }
}
