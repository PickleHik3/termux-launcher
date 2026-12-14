package com.termux.app.chrome;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.io.File;
import java.util.concurrent.Executor;

/**
 * The managed wallpaper file, decoded once and kept at the size it is drawn at.
 *
 * <p>The blur cache asked for the wallpaper region afresh on every miss, and each time the whole
 * file was decoded on the main thread - a 15 MB PNG of 2102x4696 took seconds a go, and with a
 * few radii cycling through the cache the launcher stopped answering input. Here the file is read
 * on a background thread, scaled to just cover the frame it is drawn into, and held; a miss while
 * the read is in flight gets nothing and a call once it lands. The file's path, size and mtime
 * are the identity: a new wallpaper reads again.
 */
public final class ManagedWallpaperSource {

    /** Told, on the caller's thread, when a read that a caller waited on has landed. */
    public interface Listener {
        void onManagedWallpaperReady();
    }

    /** Runs a callback on the thread the source is used from. */
    public interface MainThread {
        void post(@NonNull Runnable runnable);
    }

    @NonNull private final Executor mExecutor;
    @NonNull private final MainThread mMainThread;

    @Nullable private Bitmap mBitmap;
    @Nullable private String mPath;
    private long mLastModified = -1L;
    private long mLength = -1L;
    private int mCoverWidth, mCoverHeight;
    /** The identity being read right now, or null when nothing is in flight. */
    @Nullable private String mReadingKey;
    /** The identity of the last read that yielded no bitmap, so a broken file is not reread each miss. */
    @Nullable private String mFailedKey;
    /** The identity, part included, of {@link #mBitmap}. */
    @Nullable private String mHeldKey;

    public ManagedWallpaperSource(@NonNull Executor executor, @NonNull MainThread mainThread) {
        mExecutor = executor;
        mMainThread = mainThread;
    }

    /**
     * The decoded wallpaper scaled to cover {@code coverWidth}x{@code coverHeight}, or null while
     * it is being read - the listener is called when it is - or when the file cannot be decoded.
     */
    @Nullable
    public Bitmap obtain(@NonNull File file, int coverWidth, int coverHeight, @NonNull Listener listener) {
        return obtain(file, null, coverWidth, coverHeight, listener);
    }

    /**
     * {@link #obtain(File, int, int, Listener)} for the part {@code source} of the picture (its
     * pixels, {@code WallCanvas} order), the wallpaper frame's part of a picture with a home view
     * record; null is the whole picture, as for a wallpaper with none.
     */
    @Nullable
    public Bitmap obtain(@NonNull File file, @Nullable float[] source, int coverWidth,
                         int coverHeight, @NonNull Listener listener) {
        coverWidth = Math.max(1, coverWidth);
        coverHeight = Math.max(1, coverHeight);
        String path = file.getAbsolutePath();
        long lastModified = file.lastModified();
        long length = file.length();
        final Rect region = source == null ? null : new Rect(Math.round(source[0]),
            Math.round(source[1]), Math.round(source[2]), Math.round(source[3]));
        String key = identity(path, lastModified, length, coverWidth, coverHeight)
            + (region == null ? "" : "|" + region.toShortString());
        if (mBitmap != null && !mBitmap.isRecycled() && key.equals(mHeldKey)) {
            return mBitmap;
        }
        if (key.equals(mFailedKey)) return null;
        if (key.equals(mReadingKey)) return null;
        mReadingKey = key;
        final int width = coverWidth, height = coverHeight;
        mExecutor.execute(() -> {
            Bitmap decoded = decodeCover(file, region, width, height);
            mMainThread.post(() -> {
                if (!key.equals(mReadingKey)) {
                    // Superseded by a newer read; this result is nobody's.
                    if (decoded != null) decoded.recycle();
                    return;
                }
                mReadingKey = null;
                if (decoded == null) {
                    mFailedKey = key;
                    return;
                }
                clear();
                mBitmap = decoded;
                mPath = path;
                mLastModified = lastModified;
                mLength = length;
                mCoverWidth = width;
                mCoverHeight = height;
                mHeldKey = key;
                listener.onManagedWallpaperReady();
            });
        });
        return null;
    }

    /** True while a read is in flight: the caller should draw nothing rather than fall back. */
    public boolean isReading() {
        return mReadingKey != null;
    }

    /** The identity of the file whose pixel size {@link #mSizeWidth} and {@link #mSizeHeight} hold. */
    @Nullable private String mSizeKey;
    private int mSizeWidth, mSizeHeight;

    /**
     * The stored picture's pixel size, read from the file's header on the calling thread and
     * remembered per file identity, so it costs one header read per wallpaper rather than one
     * per ask. It decides how wide the frame the picture is decoded into has to be — a picture
     * cropped one and a half screens wide pans, one cropped a screen wide does not — which has to
     * be known before {@link #obtain} can be asked for that frame. Returns false, and 0s, when the
     * file cannot be read.
     */
    public boolean readSize(@NonNull File file, @NonNull int[] outWidthHeight) {
        String key = identity(file.getAbsolutePath(), file.lastModified(), file.length(), 0, 0);
        if (!key.equals(mSizeKey)) {
            mSizeKey = key;
            mSizeWidth = 0;
            mSizeHeight = 0;
            if (file.isFile()) {
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
                if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                    mSizeWidth = bounds.outWidth;
                    mSizeHeight = bounds.outHeight;
                }
            }
        }
        outWidthHeight[0] = mSizeWidth;
        outWidthHeight[1] = mSizeHeight;
        return mSizeWidth > 0 && mSizeHeight > 0;
    }

    /**
     * Bitmaps lent out to a reader off the main thread (the blur worker drawing the wallpaper into
     * a capture), with how many loans each has out. A lent bitmap is not recycled under its reader:
     * {@link #clear} leaves it to the last {@link #release}.
     */
    @NonNull private final java.util.IdentityHashMap<Bitmap, Integer> mLoans =
        new java.util.IdentityHashMap<>();

    /** Main thread: lends {@code bitmap} (one {@link #obtain} returned) to a reader on another thread. */
    public void lend(@NonNull Bitmap bitmap) {
        Integer loans = mLoans.get(bitmap);
        mLoans.put(bitmap, loans == null ? 1 : loans + 1);
    }

    /** Main thread: the reader is done; a bitmap cleared meanwhile is recycled with the last loan. */
    public void release(@NonNull Bitmap bitmap) {
        Integer loans = mLoans.get(bitmap);
        if (loans == null) return;
        if (loans > 1) {
            mLoans.put(bitmap, loans - 1);
            return;
        }
        mLoans.remove(bitmap);
        if (bitmap != mBitmap && !bitmap.isRecycled()) bitmap.recycle();
    }

    /** Drops the held bitmap; the next call reads again. */
    public void clear() {
        if (mBitmap != null && !mBitmap.isRecycled() && !mLoans.containsKey(mBitmap))
            mBitmap.recycle();
        mBitmap = null;
        mPath = null;
        mHeldKey = null;
    }

    /**
     * Decodes {@code file} at the smallest power-of-two subsampling that still covers
     * {@code coverWidth}x{@code coverHeight}, then scales it to exactly cover them - the size the
     * shader draws it at, so nothing bigger is ever kept.
     */
    @Nullable
    @VisibleForTesting
    static Bitmap decodeCover(@NonNull File file, int coverWidth, int coverHeight) {
        return decodeCover(file, null, coverWidth, coverHeight);
    }

    /**
     * {@link #decodeCover(File, int, int)} for the part {@code region} of the picture, held inside
     * it; null is the whole picture.
     */
    @Nullable
    @VisibleForTesting
    static Bitmap decodeCover(@NonNull File file, @Nullable Rect region, int coverWidth,
                              int coverHeight) {
        if (!file.isFile()) return null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        Rect part = null;
        if (region != null) {
            part = new Rect(region);
            if (!part.intersect(0, 0, bounds.outWidth, bounds.outHeight)) return null;
            if (part.width() == bounds.outWidth && part.height() == bounds.outHeight) part = null;
        }
        int partWidth = part == null ? bounds.outWidth : part.width();
        int partHeight = part == null ? bounds.outHeight : part.height();
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sampleSize(partWidth, partHeight, coverWidth, coverHeight);
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap decoded;
        try {
            decoded = BitmapFactory.decodeFile(file.getAbsolutePath(), options);
            if (decoded != null && part != null) {
                // The part, in the subsampled picture's pixels.
                float sx = (float) decoded.getWidth() / bounds.outWidth;
                float sy = (float) decoded.getHeight() / bounds.outHeight;
                int left = Math.max(0, Math.round(part.left * sx));
                int top = Math.max(0, Math.round(part.top * sy));
                int width = Math.max(1, Math.min(decoded.getWidth() - left,
                    Math.round(part.width() * sx)));
                int height = Math.max(1, Math.min(decoded.getHeight() - top,
                    Math.round(part.height() * sy)));
                Bitmap cut = Bitmap.createBitmap(decoded, left, top, width, height);
                if (cut != decoded) decoded.recycle();
                decoded = cut;
            }
        } catch (OutOfMemoryError | IllegalArgumentException e) {
            return null;
        }
        if (decoded == null) return null;
        float scale = Math.max((float) coverWidth / decoded.getWidth(),
            (float) coverHeight / decoded.getHeight());
        if (scale >= 1f) return decoded;
        int width = Math.max(1, Math.round(decoded.getWidth() * scale));
        int height = Math.max(1, Math.round(decoded.getHeight() * scale));
        Bitmap scaled = Bitmap.createScaledBitmap(decoded, width, height, true);
        if (scaled != decoded) decoded.recycle();
        return scaled;
    }

    /** The largest power of two that leaves the subsampled image still covering the frame. */
    @VisibleForTesting
    static int sampleSize(int sourceWidth, int sourceHeight, int coverWidth, int coverHeight) {
        int sample = 1;
        while (sourceWidth / (sample * 2) >= coverWidth && sourceHeight / (sample * 2) >= coverHeight) {
            sample *= 2;
        }
        return sample;
    }

    @NonNull
    private static String identity(@Nullable String path, long lastModified, long length,
                                   int coverWidth, int coverHeight) {
        return path + "|" + lastModified + "|" + length + "|" + coverWidth + "x" + coverHeight;
    }
}
