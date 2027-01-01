package com.termux.app.chrome.wallpaper;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import com.termux.ai.LayeredLayers;
import com.termux.ai.LayeredMatte;
import com.termux.ai.LayeredStore;
import com.termux.app.wall.WallCanvas;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * What the wallpaper's own view needs to draw a Layered photo beyond the photo frame it already
 * has (ADR 0047 point 8): a patch of the filled background over the subject's bounds, and the
 * subject mask over the same bounds as an alpha-only picture. The filled background differs from
 * the photo only where the subject was, so nothing else is held, and memory follows the subject's
 * size. The subject itself is not held either: it is the photo frame drawn through the mask.
 *
 * <p>The made files cover the original photo ({@link LayeredStore}); they are mapped into the
 * wallpaper frame through the framing ({@link Placement}): the stored picture's rectangle in the
 * photo (its home view record) and the frame's part of the stored picture. So a Layered photo can
 * be framed again without being made again.</p>
 *
 * <p>Made on a worker by {@link #load}, held by {@link LayeredPhotoPictureStore}, which charges
 * {@link #heldBytes()} against its budget.</p>
 */
public final class LayeredPhotoPictures {

    /** Why {@link #load} made no pictures, or {@link #MADE} when it did. */
    public enum Status {
        /** The pictures are made. */
        MADE,
        /** The Layered photo's folder or one of its files is gone: there is no Layered photo. */
        MISSING,
        /** The layers do not register with the stored picture (another photo, a turned one). */
        UNREGISTERED,
        /** The mask holds no subject inside the frame: drawn plain. */
        NO_SUBJECT,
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
    /**
     * How far past the mask's bounds the patch reaches, in the background's pixels: as far as the
     * background can differ from the photo however it was filled ({@link LayeredLayers#patchGrowPx},
     * which counts one more for the mask's own scaling). The patch must hold every filled pixel,
     * or its edge would show.
     */
    @VisibleForTesting
    static int patchGrowPx(int backgroundWidth, int backgroundHeight) {
        return LayeredLayers.patchGrowPx(backgroundWidth, backgroundHeight);
    }

    @NonNull public final String id;
    /**
     * The filled background over {@link #subjectBounds}, in frame pixels, or smaller where that would not fit the
     * budget ({@link #patchScale}); HARDWARE when it could be. Drawn into those bounds whatever its size.
     */
    @NonNull public final Bitmap patch;
    /**
     * The subject's matte over the same bounds, {@code ALPHA_8}: the stored matte decoded about as
     * fine as the frame shows it, or for a photo whose layers predate the matte (until they are
     * brought up to date), the front at its own resolution.
     */
    @NonNull public final Bitmap mask;
    /** The mask's pixels to the frame's pixels. Read only; never changed after construction. */
    @NonNull public final Matrix maskToFrame;
    /** The patch's and the mask's rectangle in the frame's pixels; never empty. */
    @NonNull public final Rect subjectBounds;
    public final int frameWidth;
    public final int frameHeight;
    /**
     * The photo's pixels to the frame's, so a front edit mode has just cut can be drawn at once
     * ({@link #liveMatte}); null where it is not known (tests). Read only.
     */
    @Nullable public final Matrix photoToFrame;
    public final int photoWidth;
    public final int photoHeight;

    public LayeredPhotoPictures(@NonNull String id, @NonNull Bitmap patch, @NonNull Bitmap mask,
                                @NonNull Matrix maskToFrame, @NonNull Rect subjectBounds,
                                int frameWidth, int frameHeight) {
        this(id, patch, mask, maskToFrame, subjectBounds, frameWidth, frameHeight, null, 0, 0);
    }

    public LayeredPhotoPictures(@NonNull String id, @NonNull Bitmap patch, @NonNull Bitmap mask,
                                @NonNull Matrix maskToFrame, @NonNull Rect subjectBounds,
                                int frameWidth, int frameHeight, @Nullable Matrix photoToFrame,
                                int photoWidth, int photoHeight) {
        this.id = id;
        this.patch = patch;
        this.mask = mask;
        this.maskToFrame = maskToFrame;
        this.subjectBounds = subjectBounds;
        this.frameWidth = frameWidth;
        this.frameHeight = frameHeight;
        this.photoToFrame = photoToFrame;
        this.photoWidth = photoWidth;
        this.photoHeight = photoHeight;
    }

    /**
     * A front edit mode has just cut, ready to draw over these pictures' frame at once, before the
     * pictures for it are made: the subject is the frame through it, which at rest is exactly what
     * the made pictures will show, so a tap is seen at once. Its plate is still these
     * pictures', so off rest a part newly put in front shows the photo behind it until they land.
     * Null when the photo's place in the frame is not known or nothing is in front. Small: the
     * front's own crop, one byte a pixel. Main thread is fine.
     */
    @Nullable
    public LiveMatte liveMatte(@NonNull Front front) {
        Matrix toFrame = photoToFrame;
        if (toFrame == null || photoWidth <= 0 || photoHeight <= 0 || !front.whole()
            || front.cropWidth <= 0 || front.cropHeight <= 0) {
            return null;
        }
        Bitmap alpha = Bitmap.createBitmap(front.cropWidth, front.cropHeight, Bitmap.Config.ALPHA_8);
        int stride = alpha.getRowBytes();
        byte[] bytes = new byte[stride * front.cropHeight];
        for (int y = 0; y < front.cropHeight; y++) {
            System.arraycopy(front.plane, y * front.cropWidth, bytes, y * stride, front.cropWidth);
        }
        alpha.copyPixelsFromBuffer(ByteBuffer.wrap(bytes));
        Matrix matteToFrame = new Matrix();
        matteToFrame.setTranslate(front.left, front.top);
        matteToFrame.postScale((float) photoWidth / front.width, (float) photoHeight / front.height);
        matteToFrame.postConcat(toFrame);
        RectF mapped = new RectF(0, 0, front.cropWidth, front.cropHeight);
        matteToFrame.mapRect(mapped);
        Rect bounds = new Rect();
        mapped.roundOut(bounds);
        if (!bounds.intersect(0, 0, frameWidth, frameHeight)) {
            alpha.recycle();
            return null;
        }
        return new LiveMatte(alpha, matteToFrame, bounds);
    }

    /** {@link #liveMatte}'s answer: the front as alpha, where it lands in the frame, and its bounds there. */
    public static final class LiveMatte {
        /** {@code ALPHA_8}, the front's crop. */
        @NonNull public final Bitmap matte;
        /** The matte's pixels to the frame's. Read only. */
        @NonNull public final Matrix matteToFrame;
        /** Where the matte lands in the frame, held inside it; never empty. */
        @NonNull public final Rect frameBounds;

        LiveMatte(@NonNull Bitmap matte, @NonNull Matrix matteToFrame, @NonNull Rect frameBounds) {
            this.matte = matte;
            this.matteToFrame = matteToFrame;
            this.frameBounds = frameBounds;
        }

        /** The bytes it holds. */
        public long bytes() {
            return bytesOf(matte);
        }
    }

    /** The bytes the two pictures hold now, from the bitmaps themselves; 0 once recycled. */
    public long heldBytes() {
        return bytesOf(patch) + bytesOf(mask);
    }

    /** True while both pictures can still be drawn. */
    public boolean usable() {
        return !patch.isRecycled() && !mask.isRecycled();
    }

    /** True when these were made for a frame of this size. */
    public boolean fitsFrame(int width, int height) {
        return frameWidth == width && frameHeight == height;
    }

    /**
     * Lets go of both pictures' pixels. Only after no view draws them any more. Under this
     * object's lock, which glass's re-cut holds while it copies them on its worker
     * ({@link LayeredFrameComposer}).
     */
    public synchronized void recycle() {
        if (!patch.isRecycled()) patch.recycle();
        if (!mask.isRecycled()) mask.recycle();
    }

    static long bytesOf(@Nullable Bitmap bitmap) {
        return bitmap == null || bitmap.isRecycled() ? 0L : bitmap.getAllocationByteCount();
    }

    // ---- The framing ----------------------------------------------------------------------------

    /**
     * Where the wallpaper frame comes from: its size, the stored picture's size, the stored
     * picture's rectangle in the original photo (null when the photo itself was stored, as before
     * framing existed), and the frame's part of the stored picture.
     */
    public static final class Placement {
        public final int frameWidth;
        public final int frameHeight;
        public final int pictureWidth;
        public final int pictureHeight;
        public final int photoWidth;
        public final int photoHeight;
        @Nullable public final int[] source;
        @NonNull public final float[] frameSource;
        /**
         * The home view in the frame's pixels ({@link WallCanvas#LEFT} order): where the wallpaper
         * clock is placed. Null when not known: the whole frame stands in.
         */
        @Nullable public final int[] homeInFrame;

        public Placement(int frameWidth, int frameHeight, int pictureWidth, int pictureHeight,
                         int photoWidth, int photoHeight, @Nullable int[] source,
                         @NonNull float[] frameSource) {
            this(frameWidth, frameHeight, pictureWidth, pictureHeight, photoWidth, photoHeight,
                source, frameSource, null);
        }

        public Placement(int frameWidth, int frameHeight, int pictureWidth, int pictureHeight,
                         int photoWidth, int photoHeight, @Nullable int[] source,
                         @NonNull float[] frameSource, @Nullable int[] homeInFrame) {
            this.frameWidth = frameWidth;
            this.frameHeight = frameHeight;
            this.pictureWidth = pictureWidth;
            this.pictureHeight = pictureHeight;
            this.photoWidth = source == null ? 0 : photoWidth;
            this.photoHeight = source == null ? 0 : photoHeight;
            this.source = source == null ? null : source.clone();
            this.frameSource = frameSource.clone();
            this.homeInFrame = homeInFrame == null ? null : homeInFrame.clone();
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Placement)) return false;
            Placement that = (Placement) o;
            return frameWidth == that.frameWidth && frameHeight == that.frameHeight
                && pictureWidth == that.pictureWidth && pictureHeight == that.pictureHeight
                && photoWidth == that.photoWidth && photoHeight == that.photoHeight
                && Arrays.equals(source, that.source)
                && Arrays.equals(frameSource, that.frameSource)
                && Arrays.equals(homeInFrame, that.homeInFrame);
        }

        @Override
        public int hashCode() {
            return 31 * (31 * frameWidth + frameHeight) + Arrays.hashCode(frameSource);
        }
    }

    /**
     * Writes into {@code out} (scaleX, scaleY, translateX, translateY) how the photo's pixels land
     * in the frame's: photo to stored picture through the record's rectangle (or the whole photo
     * when there is none and the stored picture is the photo's shape), stored picture to frame
     * through the frame's part. False when the photo does not register with the stored picture.
     */
    public static boolean photoToFrame(@NonNull Placement placement, int photoWidth,
                                       int photoHeight, @NonNull float[] out) {
        if (photoWidth <= 0 || photoHeight <= 0 || placement.pictureWidth <= 0
            || placement.pictureHeight <= 0) {
            return false;
        }
        double sx, sy, tx, ty;
        int[] source = placement.source;
        if (source != null) {
            if (placement.photoWidth != photoWidth || placement.photoHeight != photoHeight) {
                return false;
            }
            double width = source[WallCanvas.RIGHT] - source[WallCanvas.LEFT];
            double height = source[WallCanvas.BOTTOM] - source[WallCanvas.TOP];
            if (width <= 0 || height <= 0) return false;
            sx = placement.pictureWidth / width;
            sy = placement.pictureHeight / height;
            tx = -source[WallCanvas.LEFT] * sx;
            ty = -source[WallCanvas.TOP] * sy;
        } else {
            if (!registers(photoWidth, photoHeight, placement.pictureWidth,
                placement.pictureHeight)) {
                return false;
            }
            sx = (double) placement.pictureWidth / photoWidth;
            sy = (double) placement.pictureHeight / photoHeight;
            tx = 0;
            ty = 0;
        }
        float[] part = placement.frameSource;
        double partWidth = part[WallCanvas.RIGHT] - part[WallCanvas.LEFT];
        double partHeight = part[WallCanvas.BOTTOM] - part[WallCanvas.TOP];
        if (partWidth <= 0 || partHeight <= 0) return false;
        double fx = placement.frameWidth / partWidth;
        double fy = placement.frameHeight / partHeight;
        out[0] = (float) (sx * fx);
        out[1] = (float) (sy * fy);
        out[2] = (float) ((tx - part[WallCanvas.LEFT]) * fx);
        out[3] = (float) ((ty - part[WallCanvas.TOP]) * fy);
        return true;
    }

    /**
     * The patch's rectangle: the mask's bounds widened by {@link #patchGrowPx} of the background
     * ({@code outMaskCrop}, in the mask's pixels, held inside the mask) and that rectangle in the
     * frame ({@code outFrame}, rounded out and held inside the frame; empty when it misses it).
     *
     * @param photoToFrame {@link #photoToFrame}'s answer
     */
    public static void patchBounds(@NonNull Rect maskBounds, int maskWidth, int maskHeight,
                                   int backgroundWidth, int photoWidth, int photoHeight,
                                   @NonNull float[] photoToFrame, int frameWidth,
                                   int frameHeight, @NonNull Rect outMaskCrop,
                                   @NonNull Rect outFrame) {
        // The background has the photo's shape, so its height follows from its width.
        int backgroundHeight = Math.round(backgroundWidth * (float) photoHeight / Math.max(1, photoWidth));
        int grow = (int) Math.ceil(patchGrowPx(backgroundWidth, backgroundHeight) * (double) maskWidth
            / Math.max(1, backgroundWidth));
        outMaskCrop.set(maskBounds);
        outMaskCrop.inset(-grow, -grow);
        if (maskBounds.isEmpty() || !outMaskCrop.intersect(0, 0, maskWidth, maskHeight)) {
            outMaskCrop.setEmpty();
            outFrame.setEmpty();
            return;
        }
        float toPhotoX = (float) photoWidth / maskWidth;
        float toPhotoY = (float) photoHeight / maskHeight;
        RectF mapped = new RectF(
            outMaskCrop.left * toPhotoX * photoToFrame[0] + photoToFrame[2],
            outMaskCrop.top * toPhotoY * photoToFrame[1] + photoToFrame[3],
            outMaskCrop.right * toPhotoX * photoToFrame[0] + photoToFrame[2],
            outMaskCrop.bottom * toPhotoY * photoToFrame[1] + photoToFrame[3]);
        mapped.roundOut(outFrame);
        if (!outFrame.intersect(0, 0, frameWidth, frameHeight)) outFrame.setEmpty();
    }

    /** True when a layer of this size is the photo's shape, within {@link #REGISTER_TOLERANCE}. */
    public static boolean registers(int photoWidth, int photoHeight, int layerWidth, int layerHeight) {
        if (photoWidth <= 0 || photoHeight <= 0 || layerWidth <= 0 || layerHeight <= 0) return false;
        float photo = (float) photoWidth / photoHeight;
        float layer = (float) layerWidth / layerHeight;
        return Math.abs(layer - photo) <= REGISTER_TOLERANCE * photo;
    }

    /** The bytes the patch (four a pixel) and the cropped mask (one) will hold. */
    public static long expectedBytes(int patchWidth, int patchHeight, int maskWidth,
                                     int maskHeight) {
        return 4L * Math.max(0, patchWidth) * Math.max(0, patchHeight)
            + (long) Math.max(0, maskWidth) * Math.max(0, maskHeight);
    }

    /** The smallest a patch is made, as a share of the frame's scale: softer than this it would show. */
    @VisibleForTesting
    static final float LEAST_PATCH_SCALE = 0.4f;

    /**
     * The scale, of the frame's, that a patch over a subject this large is made at so that it fits {@code budgetBytes}
     * with its mask: 1 where it fits as it is, 0 where even {@link #LEAST_PATCH_SCALE} does not. The patch is seen
     * only beside the subject's edge, where the layers part, so a large subject on a phone with little memory keeps
     * its layers with a softer patch instead of losing them.
     */
    @VisibleForTesting
    static float patchScale(int patchWidth, int patchHeight, int maskWidth, int maskHeight, long budgetBytes) {
        if (expectedBytes(patchWidth, patchHeight, maskWidth, maskHeight) <= budgetBytes) return 1f;
        double left = budgetBytes - expectedBytes(0, 0, maskWidth, maskHeight);
        if (left <= 0 || patchWidth <= 0 || patchHeight <= 0) return 0f;
        // A little under, for the whole pixels and rows both pictures are rounded up to.
        float scale = (float) Math.sqrt(0.97 * left / (4.0 * patchWidth * patchHeight));
        return scale < LEAST_PATCH_SCALE ? 0f : scale;
    }

    private static int patchPx(int framePx, float scale) {
        return Math.max(1, Math.round(framePx * scale));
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
     * Makes the pictures for the Layered photo in {@code dir} for the frame {@code placement}
     * describes. Decodes and draws; never on the main thread. The mask is read first (it is
     * small) so the patch's size is known, and refused against the budget, before the background
     * is decoded.
     */
    @WorkerThread
    @NonNull
    public static Load load(@NonNull String id, @NonNull File dir, @NonNull Placement placement,
                            long budgetBytes) {
        return load(id, dir, placement, budgetBytes, null);
    }

    /**
     * A front edit mode chose and has not written yet (a depth cut at another level, the taps):
     * a mask over the whole photo, {@code width x height}, 0..255 a pixel, of which only the part
     * at ({@link #left}, {@link #top}), {@link #cropWidth} x {@link #cropHeight}, is held
     * ({@link #plane}, row by row); the rest is zero. Immutable; the plane is not copied, so its
     * owner never writes to it again. {@link #of} keeps only where something is in front, within
     * {@link LayeredPhotoPictureStore#FRONT_BYTES}, so it can be held for a whole visit.
     */
    public static final class Front {
        @NonNull public final byte[] plane;
        public final int width;
        public final int height;
        public final int left;
        public final int top;
        public final int cropWidth;
        public final int cropHeight;

        /** A front held whole: {@code plane} is {@code width x height}. */
        public Front(@NonNull byte[] plane, int width, int height) {
            this(plane, width, height, 0, 0, width, height);
        }

        Front(@NonNull byte[] plane, int width, int height, int left, int top, int cropWidth,
              int cropHeight) {
            this.plane = plane;
            this.width = width;
            this.height = height;
            this.left = left;
            this.top = top;
            this.cropWidth = cropWidth;
            this.cropHeight = cropHeight;
        }

        /**
         * {@code plane} ({@code width x height}) kept only where it is not zero; one larger than
         * {@link LayeredPhotoPictureStore#FRONT_BYTES} is kept at a smaller size (each pixel the
         * largest of its block), which still registers with the photo. Copies; never the whole
         * plane unless all of it is in front and it fits.
         */
        @NonNull
        public static Front of(@NonNull byte[] plane, int width, int height) {
            return of(plane, width, height, LayeredPhotoPictureStore.FRONT_BYTES);
        }

        @VisibleForTesting
        @NonNull
        static Front of(@NonNull byte[] plane, int width, int height, long maxBytes) {
            Rect bounds = boundsOf(plane, width, height);
            int step = 1;
            while ((long) ceilDiv(bounds.width(), step) * ceilDiv(bounds.height(), step) > maxBytes) step++;
            byte[] source = plane;
            int w = width;
            int h = height;
            if (step > 1) {
                source = SubjectOutline.shrink(plane, width, height, step);
                w = ceilDiv(width, step);
                h = ceilDiv(height, step);
                bounds = boundsOf(source, w, h);
            }
            byte[] crop = new byte[bounds.width() * bounds.height()];
            for (int y = 0; y < bounds.height(); y++) {
                System.arraycopy(source, (bounds.top + y) * w + bounds.left, crop, y * bounds.width(),
                    bounds.width());
            }
            return new Front(crop, w, h, bounds.left, bounds.top, bounds.width(), bounds.height());
        }

        /**
         * A front whose only non-zero part is {@code plane}, {@code cropWidth x cropHeight} at
         * ({@code left}, {@code top}) of a {@code width x height} whole; the plane is kept, not copied.
         */
        @NonNull
        static Front region(@NonNull byte[] plane, int width, int height, int left, int top, int cropWidth,
                            int cropHeight) {
            return new Front(plane, width, height, left, top, cropWidth, cropHeight);
        }

        /** The bytes this front holds. */
        public long bytes() {
            return plane.length;
        }

        /** The whole mask, {@code width x height}. For tests. */
        @VisibleForTesting
        @NonNull
        public byte[] expanded() {
            byte[] out = new byte[width * height];
            for (int y = 0; y < cropHeight; y++) {
                System.arraycopy(plane, y * cropWidth, out, (top + y) * width + left, cropWidth);
            }
            return out;
        }

        boolean whole() {
            return width > 0 && height > 0 && left >= 0 && top >= 0 && cropWidth >= 0 && cropHeight >= 0
                && left + cropWidth <= width && top + cropHeight <= height
                && plane.length >= cropWidth * cropHeight;
        }

        /** Where {@code plane} is not zero; empty when nowhere. */
        @NonNull
        private static Rect boundsOf(@NonNull byte[] plane, int width, int height) {
            int left = width, top = height, right = 0, bottom = 0;
            for (int y = 0; y < height; y++) {
                int base = y * width;
                for (int x = 0; x < width; x++) {
                    if ((plane[base + x] & 0xFF) < SUBJECT_THRESHOLD) continue;
                    if (x < left) left = x;
                    if (x >= right) right = x + 1;
                    if (y < top) top = y;
                    if (y >= bottom) bottom = y + 1;
                }
            }
            return right > left && bottom > top ? new Rect(left, top, right, bottom) : new Rect();
        }

        private static int ceilDiv(int value, int by) {
            return (value + by - 1) / by;
        }
    }

    /**
     * {@link #load}, with {@code front} in place of the stored subject mask when given: the cut-out
     * subject is the frame through {@code front}, and the patch is the stored background plate
     * kept only where {@code front} is (widened as the fill widened its hole), so a part taken out
     * of the front shows the photo again and a part put in front covers the clock. Until Done
     * fills behind the new front, a part put in front that was not in front before has the photo
     * itself behind it, which only shows while the layers are off their rest.
     */
    @WorkerThread
    @NonNull
    public static Load load(@NonNull String id, @NonNull File dir, @NonNull Placement placement,
                            long budgetBytes, @Nullable Front front) {
        if (!dir.isDirectory() || !LayeredStore.isMade(dir)) return new Load(Status.MISSING, null);
        File photoFile = LayeredStore.photoIn(dir);
        if (photoFile == null) return new Load(Status.MISSING, null);
        if (front != null && !front.whole()) return new Load(Status.FAILED, null);
        // A photo made before the matte gets its layers made again here, once, on this worker.
        LayeredLayers.ensureCurrent(dir);
        File backgroundFile = new File(dir, LayeredStore.BACKGROUND_FILE);
        File matteFile = new File(dir, LayeredStore.MATTE_FILE);
        File maskFile = matteFile.isFile() && matteFile.length() > 0L ? matteFile
            : new File(dir, LayeredStore.SUBJECT_FILE);
        int[] photo = bounds(photoFile);
        int[] background = bounds(backgroundFile);
        int[] maskSize = front != null ? new int[] {front.width, front.height} : bounds(maskFile);
        if (photo[0] <= 0 || background[0] <= 0 || maskSize[0] <= 0
            || placement.frameWidth <= 0 || placement.frameHeight <= 0) {
            return new Load(Status.FAILED, null);
        }
        float[] m = new float[4];
        if (!registers(photo[0], photo[1], background[0], background[1])
            || !registers(photo[0], photo[1], maskSize[0], maskSize[1])
            || !photoToFrame(placement, photo[0], photo[1], m)) {
            return new Load(Status.UNREGISTERED, null);
        }
        Bitmap patch = null;
        Bitmap mask = null;
        try {
            Rect maskBounds = new Rect();
            Bitmap alpha;
            if (front != null) {
                Front refined = refined(front, photoFile, photo[0], photo[1], m[0]);
                alpha = alphaOf(refined != null ? refined : front, maskBounds);
            } else {
                // No finer than the frame shows it: a matte at the photo's size is sampled down.
                Bitmap grey = decode(maskFile, frameSample((float) photo[0] / maskSize[0] * m[0]));
                if (grey == null) return new Load(Status.FAILED, null);
                alpha = alphaOf(grey, maskBounds);
                grey.recycle();
            }
            int maskWidth = alpha.getWidth();
            int maskHeight = alpha.getHeight();
            Rect crop = new Rect();
            Rect subject = new Rect();
            patchBounds(maskBounds, maskWidth, maskHeight, background[0],
                photo[0], photo[1], m, placement.frameWidth, placement.frameHeight, crop, subject);
            if (subject.isEmpty()) {
                alpha.recycle();
                return new Load(Status.NO_SUBJECT, null);
            }
            float patchScale = patchScale(subject.width(), subject.height(), crop.width(), crop.height(),
                budgetBytes);
            if (patchScale == 0f) {
                alpha.recycle();
                return new Load(Status.OVER_BUDGET, null);
            }
            mask = Bitmap.createBitmap(alpha, crop.left, crop.top, crop.width(), crop.height());
            if (mask != alpha) alpha.recycle();
            Matrix maskToFrame = new Matrix();
            maskToFrame.setTranslate(crop.left, crop.top);
            maskToFrame.postScale((float) photo[0] / maskWidth * m[0],
                (float) photo[1] / maskHeight * m[1]);
            maskToFrame.postTranslate(m[2], m[3]);
            Keep keep = null;
            if (front != null || patchScale < 1f) {
                // The plate stays where the new front is, widened as the fill widened its hole. A smaller plate
                // too stays only there, behind the subject: around it the photo keeps its own sharpness.
                int stride = mask.getRowBytes();
                byte[] bytes = new byte[stride * mask.getHeight()];
                mask.copyPixelsToBuffer(ByteBuffer.wrap(bytes));
                Matrix keepToPatch = new Matrix(maskToFrame);
                keepToPatch.postTranslate(-subject.left, -subject.top);
                keepToPatch.postScale((float) patchPx(subject.width(), patchScale) / subject.width(),
                    (float) patchPx(subject.height(), patchScale) / subject.height());
                keep = new Keep(widen(bytes, mask.getWidth(), mask.getHeight(), stride,
                    growInMask(background[0], photo[0], photo[1], maskWidth)),
                    mask.getWidth(), mask.getHeight(), stride, keepToPatch);
            }
            patch = patch(backgroundFile, photo[0], photo[1], background[0], m, subject, patchScale, keep);
            if (patch == null) {
                mask.recycle();
                return new Load(Status.FAILED, null);
            }
            Matrix photoMatrix = new Matrix();
            photoMatrix.setScale(m[0], m[1]);
            photoMatrix.postTranslate(m[2], m[3]);
            LayeredPhotoPictures pictures = new LayeredPhotoPictures(id, patch, mask, maskToFrame,
                subject, placement.frameWidth, placement.frameHeight, photoMatrix, photo[0], photo[1]);
            if (pictures.heldBytes() > budgetBytes) {
                pictures.recycle();
                return new Load(Status.OVER_BUDGET, null);
            }
            return new Load(Status.MADE, pictures);
        } catch (RuntimeException | OutOfMemoryError failed) {
            if (patch != null) patch.recycle();
            if (mask != null) mask.recycle();
            return new Load(Status.FAILED, null);
        }
    }

    /**
     * The largest power of two a picture whose pixel is {@code toFrame} frame pixels across can be
     * decoded smaller by and still hold at least one pixel per frame pixel.
     */
    @VisibleForTesting
    static int frameSample(float toFrame) {
        int sample = 1;
        if (!(toFrame > 0f)) return sample;
        while (toFrame * sample * 2f <= 1f) sample *= 2;
        return sample;
    }

    /**
     * Edit mode's {@code front} refined against the photo ({@link LayeredMatte#refineRegion}), as
     * the stored matte is, over only the part of the photo it covers, decoded about as fine as the
     * frame shows it: a front chosen by taps draws the edge Done will save. Null
     * when the photo cannot be read for it (the front is then drawn as it is).
     */
    @Nullable
    @WorkerThread
    private static Front refined(@NonNull Front front, @NonNull File photoFile, int photoWidth, int photoHeight,
                                 float photoToFrame) {
        try {
            int sample = frameSample(photoToFrame);
            int w = Math.max(1, photoWidth / sample);
            int h = Math.max(1, photoHeight / sample);
            byte[] plane = front.expanded();
            int[] box = new int[4];
            if (!LayeredMatte.regionOf(plane, front.width, front.height, w, h, box)) return null;
            Rect region = new Rect(box[0] * sample, box[1] * sample, Math.min(photoWidth, box[2] * sample),
                Math.min(photoHeight, box[3] * sample));
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap decoded;
            @SuppressWarnings("deprecation") // The path form is the one Android 8 has.
            BitmapRegionDecoder decoder = BitmapRegionDecoder.newInstance(photoFile.getPath(), false);
            try {
                decoded = decoder.decodeRegion(region, options);
            } finally {
                decoder.recycle();
            }
            if (decoded == null) return null;
            int rw = Math.min(decoded.getWidth(), w - box[0]);
            int rh = Math.min(decoded.getHeight(), h - box[1]);
            int[] argb = new int[rw * rh];
            decoded.getPixels(argb, 0, rw, 0, 0, rw, rh);
            decoded.recycle();
            byte[] matte = LayeredMatte.refineRegion(argb, rw, rh, box[0], box[1], w, h, plane,
                front.width, front.height);
            return Front.region(matte, w, h, box[0], box[1], rw, rh);
        } catch (IOException | RuntimeException | OutOfMemoryError failed) {
            return null;
        }
    }

    /**
     * The filled background over {@code subject} (frame pixels), drawn at {@code scale} of the frame's
     * and moved to graphics memory when it can be. The background is decoded no larger than the frame
     * needs; only the patch is kept.
     */
    @Nullable
    private static Bitmap patch(@NonNull File file, int photoWidth, int photoHeight,
                                int backgroundWidth, @NonNull float[] photoToFrame,
                                @NonNull Rect subject, float scale, @Nullable Keep keep) {
        float toFrame = (float) photoWidth / Math.max(1, backgroundWidth) * photoToFrame[0];
        Bitmap decoded = decode(file, frameSample(toFrame * scale));
        if (decoded == null) return null;
        Bitmap patch = Bitmap.createBitmap(patchPx(subject.width(), scale), patchPx(subject.height(), scale),
            Bitmap.Config.ARGB_8888);
        Matrix matrix = new Matrix();
        matrix.setScale((float) photoWidth / decoded.getWidth() * photoToFrame[0],
            (float) photoHeight / decoded.getHeight() * photoToFrame[1]);
        matrix.postTranslate(photoToFrame[2] - subject.left, photoToFrame[3] - subject.top);
        matrix.postScale((float) patch.getWidth() / subject.width(), (float) patch.getHeight() / subject.height());
        Canvas canvas = new Canvas(patch);
        canvas.drawBitmap(decoded, matrix, new Paint(Paint.FILTER_BITMAP_FLAG));
        decoded.recycle();
        // Only where the new front is: elsewhere the photo under the patch shows.
        if (keep != null) keep.applyTo(patch);
        // A texture already: hwui would otherwise upload the software picture again behind
        // every draw of a slide (see HardwareFrame). The software one is let go, not kept beside it.
        Bitmap twin = null;
        try {
            twin = patch.copy(Bitmap.Config.HARDWARE, false);
        } catch (RuntimeException ignored) {
        }
        if (twin == null || twin.getConfig() != Bitmap.Config.HARDWARE) return patch;
        patch.recycle();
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

    /** {@code front} as an alpha-only picture; {@code outBounds} gets where it is not zero. */
    @NonNull
    @VisibleForTesting
    static Bitmap alphaOf(@NonNull Front front, @NonNull Rect outBounds) {
        int width = front.width;
        int height = front.height;
        Bitmap alpha = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8);
        int rowBytes = alpha.getRowBytes();
        byte[] bytes = new byte[rowBytes * height];
        int left = width, top = height, right = 0, bottom = 0;
        int cropWidth = front.cropWidth;
        for (int cy = 0; cy < front.cropHeight; cy++) {
            int y = front.top + cy;
            int from = cy * cropWidth;
            System.arraycopy(front.plane, from, bytes, y * rowBytes + front.left, cropWidth);
            for (int cx = 0; cx < cropWidth; cx++) {
                if ((front.plane[from + cx] & 0xFF) < SUBJECT_THRESHOLD) continue;
                int x = front.left + cx;
                if (x < left) left = x;
                if (x >= right) right = x + 1;
                if (y < top) top = y;
                if (y >= bottom) bottom = y + 1;
            }
        }
        alpha.copyPixelsFromBuffer(ByteBuffer.wrap(bytes));
        if (right > left && bottom > top) outBounds.set(left, top, right, bottom);
        else outBounds.setEmpty();
        return alpha;
    }

    /** How far the fill widened its hole, in a mask {@code maskWidth} wide (as {@link #patchBounds} reckons it). */
    private static int growInMask(int backgroundWidth, int photoWidth, int photoHeight, int maskWidth) {
        int backgroundHeight = Math.round(backgroundWidth * (float) photoHeight / Math.max(1, photoWidth));
        return (int) Math.ceil(patchGrowPx(backgroundWidth, backgroundHeight) * (double) maskWidth
            / Math.max(1, backgroundWidth));
    }

    /** Where an edited front keeps the plate: a mask ({@code stride} bytes a row) and how it lands on the patch. */
    private static final class Keep {
        @NonNull final byte[] alpha;
        final int width;
        final int height;
        final int stride;
        @NonNull final Matrix toPatch;

        Keep(@NonNull byte[] alpha, int width, int height, int stride, @NonNull Matrix toPatch) {
            this.alpha = alpha;
            this.width = width;
            this.height = height;
            this.stride = stride;
            this.toPatch = toPatch;
        }

        /** Multiplies {@code patch}'s alpha by the mask under each pixel (nearest), one row at a time. */
        void applyTo(@NonNull Bitmap patch) {
            Matrix back = new Matrix();
            if (!toPatch.invert(back)) return;
            float[] v = new float[9];
            back.getValues(v);
            int w = patch.getWidth();
            int h = patch.getHeight();
            int[] row = new int[w];
            for (int y = 0; y < h; y++) {
                patch.getPixels(row, 0, w, 0, y, w, 1);
                int my = (int) Math.floor((y + 0.5f) * v[Matrix.MSCALE_Y] + v[Matrix.MTRANS_Y]);
                for (int x = 0; x < w; x++) {
                    int mx = (int) Math.floor((x + 0.5f) * v[Matrix.MSCALE_X] + v[Matrix.MTRANS_X]);
                    int a = mx >= 0 && my >= 0 && mx < width && my < height ? alpha[my * stride + mx] & 0xFF : 0;
                    int c = row[x];
                    row[x] = (c & 0x00FFFFFF) | (((c >>> 24) * a / 255) << 24);
                }
                patch.setPixels(row, 0, w, 0, y, w, 1);
            }
        }
    }

    /**
     * {@code in} ({@code stride} bytes a row) with every pixel the largest value within
     * {@code radius} of it, rows then columns. Pure.
     */
    @NonNull
    @VisibleForTesting
    static byte[] widen(@NonNull byte[] in, int width, int height, int stride, int radius) {
        byte[] rows = new byte[in.length];
        for (int y = 0; y < height; y++) {
            int base = y * stride;
            for (int x = 0; x < width; x++) {
                int most = 0;
                int to = Math.min(width - 1, x + radius);
                for (int i = Math.max(0, x - radius); i <= to && most < 255; i++) {
                    most = Math.max(most, in[base + i] & 0xFF);
                }
                rows[base + x] = (byte) most;
            }
        }
        byte[] out = new byte[in.length];
        for (int y = 0; y < height; y++) {
            int to = Math.min(height - 1, y + radius);
            for (int x = 0; x < width; x++) {
                int most = 0;
                for (int j = Math.max(0, y - radius); j <= to && most < 255; j++) {
                    most = Math.max(most, rows[j * stride + x] & 0xFF);
                }
                out[y * stride + x] = (byte) most;
            }
        }
        return out;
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
