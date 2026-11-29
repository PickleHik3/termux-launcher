package com.termux.app.chrome.wallpaper;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import com.termux.ai.LayeredStore;

import java.io.File;
import java.nio.ByteBuffer;

/**
 * What the wallpaper's own view needs to draw a Layered photo beyond the photo frame it already
 * has: the filled background, registered pixel for pixel with the radius-0 wallpaper frame, and
 * the subject mask as an alpha-only picture with the matrix that lays it over that frame. The
 * subject itself is not held: it is the photo frame drawn through the mask.
 *
 * <p>Made on a worker by {@link #load}, held by {@link LayeredPhotoPictureStore}, which charges
 * {@link #heldBytes()} against its budget. The frame is the managed picture cover-scaled into the
 * capture rect and centred ({@code TermuxActivity.drawManagedWallpaperBackdrop}, at zoom 1 while
 * the launcher draws the wallpaper itself); {@link #coverMatrix} is that same mapping for a
 * layer of another size over the same photo, so the layers line up with the frame exactly.</p>
 */
public final class LayeredPhotoPictures {

    /** Why {@link #load} made no pictures, or {@link #MADE} when it did. */
    public enum Status {
        /** The pictures are made. */
        MADE,
        /** The Layered photo's folder or one of its files is gone: there is no Layered photo. */
        MISSING,
        /** The layers are not the photo's shape (another photo, a turned one): drawn plain. */
        UNREGISTERED,
        /** The layers would not fit the budget: drawn plain. */
        OVER_BUDGET,
        /** A decode or an allocation failed: drawn plain. */
        FAILED
    }

    /** A layer whose shape is this far (as a share) from the photo's is another picture. */
    @VisibleForTesting
    static final float REGISTER_TOLERANCE = 0.02f;
    /** A mask value at or above this counts as the subject when its bounds are found. */
    private static final int SUBJECT_THRESHOLD = 1;

    @NonNull public final String id;
    /** The filled background, the frame's size; {@code HARDWARE} when the copy could be made. */
    @NonNull public final Bitmap background;
    /** The subject mask, {@code ALPHA_8}, at its own (capped) size. */
    @NonNull public final Bitmap mask;
    /** The mask's pixels to the frame's pixels. Read only; never changed after construction. */
    @NonNull public final Matrix maskToFrame;
    /** Where the subject is, in the frame's pixels; empty when the mask holds nothing. */
    @NonNull public final Rect subjectBounds;
    public final int frameWidth;
    public final int frameHeight;

    public LayeredPhotoPictures(@NonNull String id, @NonNull Bitmap background, @NonNull Bitmap mask,
                                @NonNull Matrix maskToFrame, @NonNull Rect subjectBounds,
                                int frameWidth, int frameHeight) {
        this.id = id;
        this.background = background;
        this.mask = mask;
        this.maskToFrame = maskToFrame;
        this.subjectBounds = subjectBounds;
        this.frameWidth = frameWidth;
        this.frameHeight = frameHeight;
    }

    /** The bytes the two pictures hold now, from the bitmaps themselves; 0 once recycled. */
    public long heldBytes() {
        return bytesOf(background) + bytesOf(mask);
    }

    /** True while both pictures can still be drawn. */
    public boolean usable() {
        return !background.isRecycled() && !mask.isRecycled();
    }

    /** True when these were made for a frame of this size. */
    public boolean fitsFrame(int width, int height) {
        return frameWidth == width && frameHeight == height;
    }

    /** Lets go of both pictures' pixels. Only after no view draws them any more. */
    public void recycle() {
        if (!background.isRecycled()) background.recycle();
        if (!mask.isRecycled()) mask.recycle();
    }

    static long bytesOf(@Nullable Bitmap bitmap) {
        return bitmap == null || bitmap.isRecycled() ? 0L : bitmap.getAllocationByteCount();
    }

    // ---- Registration, pure ------------------------------------------------------------------

    /**
     * Writes into {@code out} (scaleX, scaleY, translateX, translateY): how a layer
     * {@code layerWidth} x {@code layerHeight} that covers the whole photo is drawn into the frame.
     * The photo is cover-scaled into the frame and centred, as the frame was made; the layer's
     * own axes are scaled onto the photo's extent, so a layer stored smaller lands on the same
     * pixels.
     */
    public static void coverMatrix(int photoWidth, int photoHeight, int layerWidth, int layerHeight,
                                   int frameWidth, int frameHeight, @NonNull float[] out) {
        float pw = Math.max(1, photoWidth);
        float ph = Math.max(1, photoHeight);
        float fw = Math.max(1, frameWidth);
        float fh = Math.max(1, frameHeight);
        float scale = Math.max(fw / pw, fh / ph);
        out[0] = scale * pw / Math.max(1, layerWidth);
        out[1] = scale * ph / Math.max(1, layerHeight);
        out[2] = (fw - pw * scale) / 2f;
        out[3] = (fh - ph * scale) / 2f;
    }

    /** True when a layer of this size is the photo's shape, within {@link #REGISTER_TOLERANCE}. */
    public static boolean registers(int photoWidth, int photoHeight, int layerWidth, int layerHeight) {
        if (photoWidth <= 0 || photoHeight <= 0 || layerWidth <= 0 || layerHeight <= 0) return false;
        float photo = (float) photoWidth / photoHeight;
        float layer = (float) layerWidth / layerHeight;
        return Math.abs(layer - photo) <= REGISTER_TOLERANCE * photo;
    }

    /**
     * The bytes the pictures will hold for a frame of this size and a mask of this size, before
     * anything is decoded: the background as a full ARGB frame, the mask one byte a pixel.
     */
    public static long expectedBytes(int frameWidth, int frameHeight, int maskWidth, int maskHeight) {
        return 4L * Math.max(0, frameWidth) * Math.max(0, frameHeight)
            + (long) Math.max(0, maskWidth) * Math.max(0, maskHeight);
    }

    /**
     * Whether pictures can be made at all, from sizes alone: {@code null} when they can, else the
     * reason they are not. A size of 0 or less is a file that could not be read.
     */
    @Nullable
    public static Status judge(int photoWidth, int photoHeight, int backgroundWidth,
                               int backgroundHeight, int maskWidth, int maskHeight,
                               int frameWidth, int frameHeight, long budgetBytes) {
        if (frameWidth <= 0 || frameHeight <= 0 || photoWidth <= 0 || photoHeight <= 0) {
            return Status.FAILED;
        }
        if (backgroundWidth <= 0 || backgroundHeight <= 0 || maskWidth <= 0 || maskHeight <= 0) {
            return Status.FAILED;
        }
        if (!registers(photoWidth, photoHeight, backgroundWidth, backgroundHeight)
            || !registers(photoWidth, photoHeight, maskWidth, maskHeight)) {
            return Status.UNREGISTERED;
        }
        if (expectedBytes(frameWidth, frameHeight, maskWidth, maskHeight) > budgetBytes) {
            return Status.OVER_BUDGET;
        }
        return null;
    }

    // ---- Loading, on a worker ------------------------------------------------------------------

    /** {@link #load}'s answer: the pictures when {@link Status#MADE}, else null. */
    public static final class Load {
        @NonNull public final Status status;
        @Nullable public final LayeredPhotoPictures pictures;

        Load(@NonNull Status status, @Nullable LayeredPhotoPictures pictures) {
            this.status = status;
            this.pictures = pictures;
        }
    }

    /**
     * Makes the pictures for the Layered photo in {@code dir}, for a frame {@code frameWidth} x
     * {@code frameHeight} cut from a photo {@code photoWidth} x {@code photoHeight} (the managed
     * picture's size). Decodes and draws; never on the main thread.
     */
    @WorkerThread
    @NonNull
    public static Load load(@NonNull String id, @NonNull File dir, int frameWidth, int frameHeight,
                            int photoWidth, int photoHeight, long budgetBytes) {
        if (!dir.isDirectory() || !LayeredStore.isMade(dir)) return new Load(Status.MISSING, null);
        File backgroundFile = new File(dir, LayeredStore.BACKGROUND_FILE);
        File maskFile = new File(dir, LayeredStore.SUBJECT_FILE);
        int[] background = bounds(backgroundFile);
        int[] maskSize = bounds(maskFile);
        Status refused = judge(photoWidth, photoHeight, background[0], background[1],
            maskSize[0], maskSize[1], frameWidth, frameHeight, budgetBytes);
        if (refused != null) return new Load(refused, null);
        Bitmap backgroundFrame = null;
        Bitmap mask = null;
        try {
            backgroundFrame = backgroundFrame(backgroundFile, background[0], background[1],
                photoWidth, photoHeight, frameWidth, frameHeight);
            if (backgroundFrame == null) return new Load(Status.FAILED, null);
            Bitmap grey = decode(maskFile, 1);
            if (grey == null) {
                backgroundFrame.recycle();
                return new Load(Status.FAILED, null);
            }
            Rect maskBounds = new Rect();
            mask = alphaOf(grey, maskBounds);
            grey.recycle();
            float[] m = new float[4];
            coverMatrix(photoWidth, photoHeight, mask.getWidth(), mask.getHeight(), frameWidth,
                frameHeight, m);
            Matrix maskToFrame = new Matrix();
            maskToFrame.setScale(m[0], m[1]);
            maskToFrame.postTranslate(m[2], m[3]);
            Rect subject = new Rect();
            if (!maskBounds.isEmpty()) {
                RectF mapped = new RectF(maskBounds);
                maskToFrame.mapRect(mapped);
                mapped.roundOut(subject);
                if (!subject.intersect(0, 0, frameWidth, frameHeight)) subject.setEmpty();
            }
            LayeredPhotoPictures pictures = new LayeredPhotoPictures(id, backgroundFrame, mask,
                maskToFrame, subject, frameWidth, frameHeight);
            if (pictures.heldBytes() > budgetBytes) {
                pictures.recycle();
                return new Load(Status.OVER_BUDGET, null);
            }
            return new Load(Status.MADE, pictures);
        } catch (RuntimeException | OutOfMemoryError failed) {
            if (backgroundFrame != null) backgroundFrame.recycle();
            if (mask != null) mask.recycle();
            return new Load(Status.FAILED, null);
        }
    }

    /** The background cover-drawn into a frame-sized picture, moved to graphics memory when it can be. */
    @Nullable
    private static Bitmap backgroundFrame(@NonNull File file, int width, int height, int photoWidth,
                                          int photoHeight, int frameWidth, int frameHeight) {
        float[] m = new float[4];
        coverMatrix(photoWidth, photoHeight, width, height, frameWidth, frameHeight, m);
        // Decode no larger than the frame needs: halve while the layer would still be shrunk.
        int sample = 1;
        while (m[0] * sample * 2f <= 1f && m[1] * sample * 2f <= 1f) sample *= 2;
        Bitmap decoded = decode(file, sample);
        if (decoded == null) return null;
        coverMatrix(photoWidth, photoHeight, decoded.getWidth(), decoded.getHeight(), frameWidth,
            frameHeight, m);
        Bitmap frame = Bitmap.createBitmap(frameWidth, frameHeight, Bitmap.Config.ARGB_8888);
        Matrix matrix = new Matrix();
        matrix.setScale(m[0], m[1]);
        matrix.postTranslate(m[2], m[3]);
        new Canvas(frame).drawBitmap(decoded, matrix, new Paint(Paint.FILTER_BITMAP_FLAG));
        decoded.recycle();
        // A texture already: hwui would otherwise upload the software picture again behind
        // every draw of a slide (see HardwareFrame). The software one is let go, not kept beside it.
        Bitmap twin = null;
        try {
            twin = frame.copy(Bitmap.Config.HARDWARE, false);
        } catch (RuntimeException ignored) {
        }
        if (twin == null || twin.getConfig() != Bitmap.Config.HARDWARE) return frame;
        frame.recycle();
        return twin;
    }

    /**
     * The grey mask as an alpha-only picture; {@code outBounds} gets where it is not zero. The
     * grey value is read from the red channel (a grey PNG decodes with r = g = b).
     */
    @NonNull
    @VisibleForTesting
    static Bitmap alphaOf(@NonNull Bitmap grey, @NonNull Rect outBounds) {
        int width = grey.getWidth();
        int height = grey.getHeight();
        Bitmap alpha = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8);
        int rowBytes = alpha.getRowBytes();
        byte[] bytes = new byte[rowBytes * height];
        int[] row = new int[width];
        int left = width, top = height, right = 0, bottom = 0;
        for (int y = 0; y < height; y++) {
            grey.getPixels(row, 0, width, 0, y, width, 1);
            int base = y * rowBytes;
            for (int x = 0; x < width; x++) {
                int value = (row[x] >> 16) & 0xff;
                bytes[base + x] = (byte) value;
                if (value >= SUBJECT_THRESHOLD) {
                    if (x < left) left = x;
                    if (x >= right) right = x + 1;
                    if (y < top) top = y;
                    if (y >= bottom) bottom = y + 1;
                }
            }
        }
        alpha.copyPixelsFromBuffer(ByteBuffer.wrap(bytes));
        if (right > left && bottom > top) outBounds.set(left, top, right, bottom);
        else outBounds.setEmpty();
        return alpha;
    }

    /** {width, height} of an image file, or {0, 0} when it cannot be read. */
    @NonNull
    private static int[] bounds(@NonNull File file) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), options);
        return new int[] {Math.max(0, options.outWidth), Math.max(0, options.outHeight)};
    }

    @Nullable
    private static Bitmap decode(@NonNull File file, int sample) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = Math.max(1, sample);
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeFile(file.getPath(), options);
    }
}
