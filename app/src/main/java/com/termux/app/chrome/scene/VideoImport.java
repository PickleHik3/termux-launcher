package com.termux.app.chrome.scene;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Copies a picked video or GIF into {@code files/wallpaper/video/} (SAF grants do not survive
 * reliably) and describes it. One file at a time: a new import deletes the others. Call on a
 * worker thread.
 */
public final class VideoImport {

    static final String VIDEO_DIR = "video";
    /** Larger files are refused (spec decision 9). */
    static final long MAX_BYTES = 150L * 1000L * 1000L;
    private static final String TAG = "VideoImport";
    private static final String STAGED = "import.tmp";
    private static final String CONVERTED = "convert.tmp";
    private static final int MAX_NAME = 100;
    private static final java.util.concurrent.atomic.AtomicLong KEEP_SEQ = new java.util.concurrent.atomic.AtomicLong();

    private VideoImport() {}

    /** The outcome: {@link #name} (the value after {@code video:}) and {@link #hint} when ok, else {@link #error}. */
    public static final class Result {
        public final boolean ok;
        @Nullable public final String name;
        @Nullable public final String hint;
        @Nullable public final String error;

        private Result(boolean ok, @Nullable String name, @Nullable String hint, @Nullable String error) {
            this.ok = ok;
            this.name = name;
            this.hint = hint;
            this.error = error;
        }

        static Result success(@NonNull String name, @NonNull String hint) {
            return new Result(true, name, hint, null);
        }

        static Result failure(@NonNull String error) {
            return new Result(false, null, null, error);
        }
    }

    @NonNull
    public static File dir(@NonNull Context context) {
        return new File(new File(context.getFilesDir(), ShaderStore.WALLPAPER_DIR), VIDEO_DIR);
    }

    /** The stored file for {@code name}. */
    @NonNull
    public static File file(@NonNull Context context, @NonNull String name) {
        return new File(dir(context), name);
    }

    static final java.util.Set<File> ACTIVE_KEEPS =
        java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());

    /** Held by every step that moves files between the stored folder and the kept ones. */
    private static final Object KEEP_LOCK = new Object();

    /** Inside a kept folder once Done confirmed the visit: what the folder holds is not wanted, whatever happens next. */
    static final String COMMITTED_MARKER = ".committed";

    @NonNull
    private static File keptRoot(@NonNull File videoDir) {
        return new File(videoDir.getParentFile(), VIDEO_DIR + "-kept");
    }

    /**
     * A fresh folder to keep the stored video in while a replacement is only tried (edit mode's
     * Wallpaper card); not made yet. It counts as live until {@link #putBack} or {@link #dropKept}
     * ends it, so {@link #restoreStale} leaves it alone.
     */
    @NonNull
    public static File newKeep(@NonNull Context context) {
        File keep = new File(keptRoot(dir(context)), System.currentTimeMillis() + "-" + KEEP_SEQ.incrementAndGet());
        ACTIVE_KEEPS.add(keep);
        return keep;
    }

    /**
     * Moves the stored video's files into {@code keep}, so an import that follows leaves them
     * alone; true when every file moved (none stored is true). When one cannot move, the ones that
     * did go back and this is false: the stored video is as it was. Worker thread.
     */
    @WorkerThread
    public static boolean keepAside(@NonNull Context context, @NonNull File keep) {
        return keepAside(dir(context), keep);
    }

    @WorkerThread
    static boolean keepAside(@NonNull File dir, @NonNull File keep) {
        synchronized (KEEP_LOCK) {
            boolean all = keepAsideLocked(dir, keep);
            if (!all) dropKept(keep);
            return all;
        }
    }

    private static boolean keepAsideLocked(@NonNull File dir, @NonNull File keep) {
        File[] files = dir.listFiles();
        if (files == null || files.length == 0) return true;
        if (!keep.isDirectory() && !keep.mkdirs()) return false;
        List<File> moved = new ArrayList<>();
        boolean all = true;
        for (File f : files) {
            if (!f.isFile()) continue;
            File to = new File(keep, f.getName());
            if (f.renameTo(to)) {
                moved.add(to);
            } else {
                all = false;
                break;
            }
        }
        if (!all) {
            for (File to : moved) {
                //noinspection ResultOfMethodCallIgnored
                to.renameTo(new File(dir, to.getName()));
            }
        }
        return all;
    }

    /**
     * Puts the files {@link #keepAside} kept in {@code keep} back as the stored video, in place of
     * whatever is stored now, and drops the folder. A rename per file. Worker thread.
     */
    @WorkerThread
    public static void putBack(@NonNull Context context, @NonNull File keep) {
        putBack(dir(context), keep);
    }

    @WorkerThread
    static void putBack(@NonNull File dir, @NonNull File keep) {
        synchronized (KEEP_LOCK) {
            putBackLocked(dir, keep);
        }
    }

    private static void putBackLocked(@NonNull File dir, @NonNull File keep) {
        // A keep never made held nothing: nothing was stored then.
        File[] kept = keep.listFiles();
        if (kept == null) kept = new File[0];
        if (!dir.isDirectory() && !dir.mkdirs()) {
            dropKept(keep);
            return;
        }
        File[] now = dir.listFiles();
        if (now != null) {
            for (File f : now) {
                //noinspection ResultOfMethodCallIgnored
                if (f.isFile()) f.delete();
            }
        }
        for (File f : kept) {
            if (COMMITTED_MARKER.equals(f.getName())) continue;
            //noinspection ResultOfMethodCallIgnored
            f.renameTo(new File(dir, f.getName()));
        }
        dropKept(keep);
    }

    /** Deletes {@code keep} and what it holds: the kept video is not wanted any more. */
    public static void dropKept(@NonNull File keep) {
        synchronized (KEEP_LOCK) {
            ACTIVE_KEEPS.remove(keep);
            File[] kept = keep.listFiles();
            if (kept != null) {
                for (File f : kept) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
            }
            //noinspection ResultOfMethodCallIgnored
            keep.delete();
        }
    }

    /**
     * Done went through: marks each folder confirmed, so a start after a death before {@link
     * #dropKept} runs drops it instead of restoring it over the video the user confirmed. One
     * empty file per folder; callable on the main thread, before Done reports.
     */
    public static void markCommitted(@NonNull List<File> keeps) {
        synchronized (KEEP_LOCK) {
            for (File keep : keeps) {
                if (!keep.isDirectory()) continue;
                try {
                    //noinspection ResultOfMethodCallIgnored
                    new File(keep, COMMITTED_MARKER).createNewFile();
                } catch (java.io.IOException ignored) {
                    // Without the marker the folder is restored as before; the drop that follows is the other way out.
                }
            }
        }
    }

    /**
     * Folders left by a visit that never reached Done or Revert (the process died): the stored
     * video there is a preview nobody confirmed, so the oldest folder's video, the one the visit
     * opened with, goes back in its place and the others are dropped. Returns the name of a file
     * it restored, or null when nothing was left. Worker thread, before a visit keeps its own.
     */
    @Nullable
    @WorkerThread
    public static String restoreStale(@NonNull Context context) {
        return restoreStale(dir(context), ACTIVE_KEEPS);
    }

    @Nullable
    @WorkerThread
    static String restoreStale(@NonNull File dir, @NonNull java.util.Set<File> live) {
        synchronized (KEEP_LOCK) {
            return restoreStaleLocked(dir, live);
        }
    }

    @Nullable
    private static String restoreStaleLocked(@NonNull File dir, @NonNull java.util.Set<File> live) {
        File[] folders = keptRoot(dir).listFiles(File::isDirectory);
        if (folders == null || folders.length == 0) return null;
        List<File> stale = new ArrayList<>();
        List<File> confirmed = new ArrayList<>();
        for (File f : folders) {
            if (live.contains(f)) continue;
            if (new File(f, COMMITTED_MARKER).exists()) confirmed.add(f);
            else stale.add(f);
        }
        // A confirmed folder is what Done replaced: never restored.
        for (File f : confirmed) dropKept(f);
        if (stale.isEmpty()) return null;
        java.util.Collections.sort(stale, (x, y) -> {
            long[] a = keepOrder(x.getName());
            long[] b = keepOrder(y.getName());
            return a[0] != b[0] ? Long.compare(a[0], b[0]) : Long.compare(a[1], b[1]);
        });
        File oldest = stale.get(0);
        File[] held = oldest.listFiles(f -> f.isFile() && !COMMITTED_MARKER.equals(f.getName()));
        String name = held == null || held.length == 0 ? null : held[0].getName();
        if (name != null) putBack(dir, oldest);
        for (File f : stale) dropKept(f);
        return name;
    }

    @NonNull
    private static long[] keepOrder(@NonNull String folderName) {
        int dash = folderName.indexOf('-');
        try {
            return new long[] {Long.parseLong(folderName.substring(0, dash)),
                Long.parseLong(folderName.substring(dash + 1))};
        } catch (RuntimeException e) {
            return new long[] {Long.MAX_VALUE, Long.MAX_VALUE};
        }
    }

    /** True for a GIF, by file name. */
    public static boolean isGif(@Nullable String name) {
        return name != null && name.toLowerCase(Locale.ROOT).endsWith(".gif");
    }

    /**
     * A name that {@link WallpaperMotion#video} accepts, from the picked file's display name:
     * letters, digits, space, dot, dash and underscore kept, anything else an underscore, no leading
     * dot, at most 100 characters with the extension kept. A GIF mime gets {@code .gif} when the
     * name lacks it. Never empty.
     */
    @NonNull
    static String safeName(@Nullable String display, @Nullable String mime) {
        String base = display == null ? "" : display;
        int slash = Math.max(base.lastIndexOf('/'), base.lastIndexOf('\\'));
        if (slash >= 0) base = base.substring(slash + 1);
        StringBuilder sb = new StringBuilder(base.length());
        for (int i = 0; i < base.length(); i++) {
            char c = base.charAt(i);
            boolean ok = c < 128 && (Character.isLetterOrDigit(c) || c == ' ' || c == '.' || c == '-' || c == '_');
            sb.append(ok ? c : '_');
        }
        String name = sb.toString().trim();
        while (name.startsWith(".")) name = name.substring(1);
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0 && name.length() - dot <= 8) ext = name.substring(dot);
        if (name.length() > MAX_NAME) name = name.substring(0, MAX_NAME - ext.length()) + ext;
        if (name.isEmpty()) name = "video";
        if ("image/gif".equals(mime) && !isGif(name)) {
            name = (name.length() > MAX_NAME - 4 ? name.substring(0, MAX_NAME - 4) : name) + ".gif";
        } else if (!"image/gif".equals(mime) && !isGif(name) && ext.isEmpty()) {
            name = (name.length() > MAX_NAME - 4 ? name.substring(0, MAX_NAME - 4) : name) + ".mp4";
        }
        return WallpaperMotion.safeName(name) ? name : "video.mp4";
    }

    /** Copies {@code uri} in, replaces the previous file, and describes the new one. */
    @WorkerThread
    @NonNull
    public static Result importFile(@NonNull Context context, @NonNull Uri uri) {
        return importFile(context, uri, null);
    }

    /**
     * As above; an animated GIF is converted to an MP4 (a few seconds), reporting the fraction done
     * to {@code progress} on this thread. A conversion that fails keeps the GIF.
     */
    @WorkerThread
    @NonNull
    public static Result importFile(@NonNull Context context, @NonNull Uri uri,
                                    @Nullable GifToVideo.Progress progress) {
        Context app = context.getApplicationContext();
        String display = null;
        long declared = -1L;
        try (Cursor c = app.getContentResolver().query(uri, new String[] {OpenableColumns.DISPLAY_NAME,
            OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                if (!c.isNull(0)) display = c.getString(0);
                if (!c.isNull(1)) declared = c.getLong(1);
            }
        } catch (RuntimeException ignored) {
            // A file: Uri or a provider without the columns: the last path segment names it.
        }
        if (display == null) display = uri.getLastPathSegment();
        if (declared > MAX_BYTES) return Result.failure("That file is over 150 MB.");
        String mime = app.getContentResolver().getType(uri);
        File dir = dir(app);
        if (!dir.isDirectory() && !dir.mkdirs()) return Result.failure("Could not make the video folder.");
        File staged = new File(dir, STAGED);
        try (InputStream in = app.getContentResolver().openInputStream(uri)) {
            if (in == null) return Result.failure("Could not open that file.");
            long copied = copy(in, staged);
            if (copied < 0) {
                //noinspection ResultOfMethodCallIgnored
                staged.delete();
                return Result.failure("That file is over 150 MB.");
            }
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "could not copy " + uri, e);
            //noinspection ResultOfMethodCallIgnored
            staged.delete();
            return Result.failure("Could not read that file.");
        }
        boolean gif = "image/gif".equals(mime) || isGif(display) || sniffGif(staged);
        String name = safeName(display, gif ? "image/gif" : mime);
        VideoHint.GifInfo gifInfo = gif ? gifInfo(staged) : null;
        VideoHint.Fields fields = gif ? gifFields(gifInfo) : videoFields(staged, app);
        if (!gif && fields.width <= 0) {
            //noinspection ResultOfMethodCallIgnored
            staged.delete();
            return Result.failure("That file is not a video this phone can play.");
        }
        if (gif && fields.width <= 0) {
            //noinspection ResultOfMethodCallIgnored
            staged.delete();
            return Result.failure("That file is not a GIF.");
        }
        fields.sizeBytes = staged.length();
        boolean animated = gif && gifInfo != null && VideoHint.isAnimated(gifInfo.frames);
        float fps = gif ? gifFps(gifInfo) : fields.frameRate;
        fields.frameRate = fps;
        fields.versioned = animated;
        String hint = VideoHint.describe(fields);
        if (!VideoVariants.acquire(null)) {
            //noinspection ResultOfMethodCallIgnored
            staged.delete();
            return Result.failure("Could not keep that file.");
        }
        try {
            // The old import goes only now: a file that could not be read above leaves it alone.
            File[] old = dir.listFiles();
            if (old != null) {
                for (File f : old) {
                    //noinspection ResultOfMethodCallIgnored
                    if (!f.equals(staged)) f.delete();
                }
            }
            File original = new File(dir, VideoVariants.originalFileName(name, gif));
            if (!staged.renameTo(original)) {
                //noinspection ResultOfMethodCallIgnored
                staged.delete();
                return Result.failure("Could not keep that file.");
            }
            VideoVariants.Meta meta = new VideoVariants.Meta(name, fields.mime == null ? "" : fields.mime,
                fields.width, fields.height, fps, fields.durationMs, fields.sizeBytes, gif, animated,
                fields.hardware, hint);
            if (!meta.write(dir)) {
                VideoVariants.deleteAllLocked(app);
                return Result.failure("Could not keep that file.");
            }
            SharedPreferences prefs = VideoVariants.prefs(app);
            int rate = prefs == null ? SceneFramePolicy.DEFAULT_RATE_HZ : ShaderStore.readVideoRate(prefs);
            int clamped = VideoVariantRules.clampRate(fps, rate);
            if (prefs != null && clamped != rate) ShaderStore.writeVideoRate(prefs, clamped);
            // A video's original tier is a copy of the source, made at import whatever the chosen
            // rate, so the source can go once every lower rate has its encode.
            if (!gif && !VideoVariants.makeVariant(app, dir, meta, VideoVariantRules.originalRate(fps), null,
                    new AtomicBoolean())) {
                Log.w(TAG, "no original-tier copy for " + name + "; the source plays");
            }
            // A failed encode keeps the source: it plays at the chosen draw rate (a GIF on the CPU path).
            if ((!gif || animated) && VideoVariantRules.needsEncode(fps, gif, clamped)) {
                GifToVideo.Progress p = progress;
                if (!VideoVariants.makeVariant(app, dir, meta, clamped, p, new AtomicBoolean())) {
                    Log.w(TAG, "no " + clamped + " fps version of " + name + "; the source plays");
                }
            }
            VideoVariants.finishRound(app, dir, meta);
        } finally {
            VideoVariants.LOCK.unlock();
        }
        return Result.success(name, hint);
    }

    /** Bytes copied, or -1 when the stream is longer than {@link #MAX_BYTES}. */
    private static long copy(@NonNull InputStream in, @NonNull File to) throws IOException {
        byte[] buf = new byte[64 * 1024];
        long total = 0;
        try (OutputStream out = new FileOutputStream(to, false)) {
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_BYTES) return -1L;
                out.write(buf, 0, n);
            }
        }
        return total;
    }

    private static boolean sniffGif(@NonNull File file) {
        try (InputStream in = new FileInputStream(file)) {
            byte[] h = new byte[3];
            return in.read(h) == 3 && h[0] == 'G' && h[1] == 'I' && h[2] == 'F';
        } catch (IOException e) {
            return false;
        }
    }

    /** The stored GIF's name with {@code .mp4} in place of its extension. */
    @NonNull
    static String mp4Name(@NonNull String gifName) {
        String base = isGif(gifName) ? gifName.substring(0, gifName.length() - 4) : gifName;
        if (base.isEmpty()) base = "video";
        String name = base + ".mp4";
        return WallpaperMotion.safeName(name) ? name : "video.mp4";
    }

    static int screenLongSide(@NonNull Context context) {
        android.util.DisplayMetrics m = context.getResources().getDisplayMetrics();
        return Math.max(2, Math.max(m.widthPixels, m.heightPixels));
    }

    @Nullable
    private static VideoHint.GifInfo gifInfo(@NonNull File file) {
        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
            return VideoHint.GifInfo.read(in);
        } catch (IOException e) {
            Log.w(TAG, "could not read the GIF header", e);
            return null;
        }
    }

    /** A GIF's nominal frame rate: its frames over its length; 0 for a still. */
    static float gifFps(@Nullable VideoHint.GifInfo info) {
        if (info == null || !VideoHint.isAnimated(info.frames) || info.durationMs <= 0L) return 0f;
        return info.frames * 1000f / info.durationMs;
    }

    @NonNull
    private static VideoHint.Fields gifFields(@Nullable VideoHint.GifInfo info) {
        VideoHint.Fields f = new VideoHint.Fields();
        f.mime = "image/gif";
        f.frameRate = gifFps(info);
        if (info != null) {
            f.width = info.width;
            f.height = info.height;
            f.durationMs = info.durationMs;
        }
        return f;
    }

    @NonNull
    private static VideoHint.Fields videoFields(@NonNull File file, @NonNull Context context) {
        VideoHint.Fields f = new VideoHint.Fields();
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(file.getPath());
            f.mime = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE);
            // The retriever's own mime is the container's; the track's is what the decoder needs.
            String trackMime = trackMime(file);
            if (trackMime != null) f.mime = trackMime;
            int w = parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            int h = parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            int rotation = parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION));
            if (rotation == 90 || rotation == 270) {
                int t = w;
                w = h;
                h = t;
            }
            f.width = w;
            f.height = h;
            f.durationMs = parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            float fps = parseFloat(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE));
            if (fps <= 0f && f.durationMs > 0L) {
                long frames = parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT));
                if (frames > 0L) fps = frames * 1000f / f.durationMs;
            }
            float track = trackFrameRate(file);
            f.frameRate = track > 0f ? track : fps;
            if (f.mime != null) f.hardware = hardwareDecoder(f.mime);
        } catch (RuntimeException e) {
            Log.w(TAG, "could not read the video's details", e);
        } finally {
            try {
                r.release();
            } catch (IOException ignored) {
                // Nothing left to free.
            }
        }
        return f;
    }

    @Nullable
    private static String trackMime(@NonNull File file) {
        android.media.MediaExtractor ex = new android.media.MediaExtractor();
        try {
            ex.setDataSource(file.getPath());
            for (int i = 0; i < ex.getTrackCount(); i++) {
                String m = ex.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("video/")) return m;
            }
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "could not read the video track", e);
        } finally {
            ex.release();
        }
        return null;
    }

    /** The video track's declared frame rate, 0 when it names none. */
    private static float trackFrameRate(@NonNull File file) {
        android.media.MediaExtractor ex = new android.media.MediaExtractor();
        try {
            ex.setDataSource(file.getPath());
            for (int i = 0; i < ex.getTrackCount(); i++) {
                android.media.MediaFormat f = ex.getTrackFormat(i);
                String m = f.getString(android.media.MediaFormat.KEY_MIME);
                if (m == null || !m.startsWith("video/")) continue;
                if (!f.containsKey(android.media.MediaFormat.KEY_FRAME_RATE)) return 0f;
                try {
                    return f.getFloat(android.media.MediaFormat.KEY_FRAME_RATE);
                } catch (ClassCastException e) {
                    return f.getInteger(android.media.MediaFormat.KEY_FRAME_RATE);
                }
            }
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "could not read the frame rate", e);
        } finally {
            ex.release();
        }
        return 0f;
    }

    /** Whether a hardware decoder exists for {@code mime}; null when the codec list names none. */
    @Nullable
    static Boolean hardwareDecoder(@NonNull String mime) {
        List<String> names = new ArrayList<>();
        try {
            for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (info.isEncoder()) continue;
                for (String type : info.getSupportedTypes()) {
                    if (type.equalsIgnoreCase(mime)) {
                        names.add(info.getName());
                        break;
                    }
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "could not list the codecs", e);
        }
        return VideoHint.hardwareFor(names);
    }

    private static int parseInt(@Nullable String s) {
        return (int) parseLong(s);
    }

    private static long parseLong(@Nullable String s) {
        if (s == null) return 0L;
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private static float parseFloat(@Nullable String s) {
        if (s == null) return 0f;
        try {
            return Float.parseFloat(s.trim());
        } catch (NumberFormatException e) {
            return 0f;
        }
    }
}
