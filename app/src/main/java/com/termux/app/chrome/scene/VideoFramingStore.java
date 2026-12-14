package com.termux.app.chrome.scene;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.chrome.WallCanvasRecord;
import com.termux.app.wall.WallVideo;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Where a video wallpaper's framing lives (ADR 0047). The framing step frames a still frame of the
 * video ({@link #writeFrame}) and writes the framed part, the home view with its reach at the
 * screen's scale, as {@link #pending} with its home view record beside it; the picture is the still
 * glass and the lock screen use, and its record says which part of the frame it was cut from, so the
 * live layer shows the same window ({@link WallVideo}). Importing the video adopts the pending
 * framing ({@link #adoptPending}) or, when there is none, drops the old one. The active framing
 * sits in the video's own folder ({@link VideoImport#dir}), so a video edit mode's card only tries
 * brings its framing along and the stored video keeps its own until Done; a video stored before
 * folders keeps it here.
 *
 * <p>A video set before the framing existed has no active framing: every reader here answers null
 * and the video keeps the centre cover it always had.</p>
 */
public final class VideoFramingStore {

    private static final String DIR = "wallpaper/video-framing";

    private VideoFramingStore() {}

    /** The video's framing as the live layer and the still read it. */
    public static final class Active {
        /** The framed still, with its record beside it. */
        @NonNull public final File picture;
        @NonNull public final WallCanvasRecord record;
        /** The home view as fractions of the video's frame, top-left origin. */
        @NonNull public final float[] home;

        Active(@NonNull File picture, @NonNull WallCanvasRecord record, @NonNull float[] home) {
            this.picture = picture;
            this.record = record;
            this.home = home;
        }

        /** A change of framing is a change of layer. */
        @NonNull
        public String key() {
            return Integer.toHexString(record.hashCode());
        }
    }

    @NonNull
    private static File dir(@NonNull Context context) {
        File dir = new File(context.getFilesDir(), DIR);
        if (!dir.isDirectory()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    /** The still frame handed to the framing step. */
    @NonNull
    public static File frameFile(@NonNull Context context) {
        return new File(dir(context), "frame.jpg");
    }

    /** Where the framing step writes the framed still (its record goes beside it). */
    @NonNull
    public static File pending(@NonNull Context context) {
        return new File(dir(context), "pending.png");
    }

    /** The framing's file name in a video's folder. */
    static final String ACTIVE_FILE = "framing.png";

    /** The framing of the video that plays now. */
    @NonNull
    static File active(@NonNull Context context) {
        File video = VideoImport.dir(context);
        File own = new File(video, ACTIVE_FILE);
        // A folder's video has its framing there, whatever is on disk: no stat on this path.
        if (!video.equals(VideoImport.root(context))) return own;
        if (own.isFile()) return own;
        // A video stored before folders keeps its framing beside the step's files.
        return new File(dir(context), "active.png");
    }

    /**
     * Writes a still frame of the picked video or GIF for the framing step.
     *
     * @return false when no frame could be read or written; the video is then set without framing
     */
    @WorkerThread
    public static boolean writeFrame(@NonNull Context context, @NonNull Uri uri, boolean gif) {
        Bitmap frame = VideoStill.frameOf(context, uri, gif);
        if (frame == null) return false;
        File file = frameFile(context);
        try (FileOutputStream out = new FileOutputStream(file, false)) {
            return frame.compress(Bitmap.CompressFormat.JPEG, 95, out);
        } catch (IOException | RuntimeException e) {
            return false;
        } finally {
            frame.recycle();
        }
    }

    /** Forgets the pending framing and the frame shown to the step. */
    public static void discardPending(@NonNull Context context) {
        delete(pending(context));
        delete(frameFile(context));
    }

    /**
     * The framing the step just wrote becomes the video's; with none pending (the step ended on the
     * fit it opened on, or was skipped) the old framing goes, so a new video never inherits one.
     */
    @WorkerThread
    public static void adoptPending(@NonNull Context context) {
        adoptInto(context, active(context));
    }

    /** The same, for the video in {@code videoDir} (a staged try of edit mode's card). */
    @WorkerThread
    public static void adoptPending(@NonNull Context context, @NonNull File videoDir) {
        adoptInto(context, new File(videoDir, ACTIVE_FILE));
    }

    private static void adoptInto(@NonNull Context context, @NonNull File active) {
        File pending = pending(context);
        boolean framed = pending.isFile() && WallCanvasRecord.fileFor(pending).isFile();
        delete(active);
        if (framed && pending.renameTo(active)) {
            WallCanvasRecord.carry(pending, active);
        } else {
            delete(active);
        }
        delete(pending);
        delete(frameFile(context));
    }

    /** Drops the video's framing. */
    public static void clear(@NonNull Context context) {
        delete(active(context));
        delete(pending(context));
        delete(frameFile(context));
    }

    /** The video's framing, or null for a video with none (set before the framing existed). */
    @Nullable
    public static Active read(@NonNull Context context) {
        File picture = active(context);
        if (!picture.isFile()) return null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(picture.getPath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        WallCanvasRecord record = WallCanvasRecord.read(picture, bounds.outWidth, bounds.outHeight);
        if (record == null) return null;
        float[] home = new float[4];
        if (!WallVideo.homeFractionsInto(record.pictureWidth, record.pictureHeight, record.home,
            record.photoWidth, record.photoHeight, record.source, home)) {
            return null;
        }
        return new Active(picture, record, home);
    }

    /**
     * Gives {@code still} (the picture put on Home and Lock) the framing's record, or removes a
     * stale one: the still then has its home view, and the system takes that part of it. The still
     * must be the framed picture ({@link #stillBitmap}).
     */
    public static void carryRecord(@NonNull Context context, boolean framed, @NonNull File still) {
        if (framed) {
            WallCanvasRecord.carry(active(context), still);
        } else {
            //noinspection ResultOfMethodCallIgnored
            WallCanvasRecord.fileFor(still).delete();
        }
    }

    /** The framed still as a mutable software bitmap, or null when there is none or it cannot be read. */
    @WorkerThread
    @Nullable
    public static Bitmap stillBitmap(@NonNull Context context) {
        File picture = active(context);
        if (!picture.isFile()) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inMutable = true;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        try {
            return BitmapFactory.decodeFile(picture.getPath(), options);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    private static void delete(@NonNull File file) {
        //noinspection ResultOfMethodCallIgnored
        file.delete();
        //noinspection ResultOfMethodCallIgnored
        WallCanvasRecord.fileFor(file).delete();
    }
}
