package com.termux.app.chrome.wallpaper;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import com.termux.ai.LayeredStore;
import com.termux.app.wall.WallCanvas;
import com.termux.app.wall.WallpaperClockPolicy;

import java.io.File;

/**
 * The active Layered photo's wallpaper clock as the wallpaper draws it: the saved choice, the ink
 * resolved for it, and the home view in the wallpaper frame's pixels, which places it
 * ({@link WallpaperClockPolicy}). Immutable; made on a worker by {@link #load}, read by the
 * wallpaper's own view and by glass's composer, each through {@link #boxesInto}, so both place the
 * clock from the same answer.
 */
public final class WallpaperClockScene {

    @NonNull public final LayeredStore.Clock clock;
    @ColorInt public final int ink;
    /** What the face stands on over the photo ({@link WallpaperClockPolicy#groundFor}), opaque. */
    @ColorInt public final int ground;
    /** The home view in the frame's pixels: left, top, right, bottom ({@link WallCanvas#LEFT} order). */
    @NonNull private final float[] mHome;
    public final int frameWidth;
    public final int frameHeight;

    public WallpaperClockScene(@NonNull LayeredStore.Clock clock, @ColorInt int ink,
                               @NonNull float[] homeInFrame, int frameWidth, int frameHeight) {
        this(clock, ink, WallpaperClockPolicy.groundFor(0, ink), homeInFrame, frameWidth,
            frameHeight);
    }

    public WallpaperClockScene(@NonNull LayeredStore.Clock clock, @ColorInt int ink,
                               @ColorInt int ground, @NonNull float[] homeInFrame, int frameWidth,
                               int frameHeight) {
        this.clock = clock;
        this.ink = ink | 0xFF000000;
        this.ground = ground | 0xFF000000;
        mHome = homeInFrame.clone();
        this.frameWidth = frameWidth;
        this.frameHeight = frameHeight;
    }

    /**
     * This scene with {@code next} as its clock, in the same place over the same photo: edit mode's
     * live preview of a clock change. The ink follows the new colour; one from the photo keeps the
     * ink measured for this scene.
     */
    @NonNull
    public WallpaperClockScene withClock(@NonNull LayeredStore.Clock next) {
        int ink = next.fromPhoto() ? this.ink : WallpaperClockArt.inkOf(next, 0);
        return new WallpaperClockScene(next, ink, ground, mHome, frameWidth, frameHeight);
    }

    /**
     * The clock's boxes ({@link WallpaperClockPolicy#boxesInto}) in a picture of the frame drawn
     * with its origin at ({@code originX}, {@code originY}) and scaled by {@code scaleX},
     * {@code scaleY}: the frame itself is (0, 0, 1, 1). Allocates nothing.
     */
    public void boxesInto(float originX, float originY, float scaleX, float scaleY,
                          @NonNull float[] out) {
        WallpaperClockPolicy.boxesInto(originX + mHome[WallCanvas.LEFT] * scaleX,
            originY + mHome[WallCanvas.TOP] * scaleY, originX + mHome[WallCanvas.RIGHT] * scaleX,
            originY + mHome[WallCanvas.BOTTOM] * scaleY, clock.size, clock.across, clock.height, clock.date, out);
    }

    /**
     * The home view the clock is placed in, in a picture of the frame drawn as {@link #boxesInto}
     * takes it, into {@code out} (left, top, right, bottom). Allocates nothing.
     */
    public void homeInto(float originX, float originY, float scaleX, float scaleY, @NonNull float[] out) {
        out[0] = originX + mHome[WallCanvas.LEFT] * scaleX;
        out[1] = originY + mHome[WallCanvas.TOP] * scaleY;
        out[2] = originX + mHome[WallCanvas.RIGHT] * scaleX;
        out[3] = originY + mHome[WallCanvas.BOTTOM] * scaleY;
    }

    /** The home view's height in the frame's pixels: what the clock's height share is taken of. */
    public float homeHeight() {
        return mHome[WallCanvas.BOTTOM] - mHome[WallCanvas.TOP];
    }

    /** True when this draws the same clock in the same place as {@code other}. */
    public boolean sameAs(@Nullable WallpaperClockScene other) {
        return other != null && clock.equals(other.clock) && ink == other.ink
            && ground == other.ground
            && frameWidth == other.frameWidth && frameHeight == other.frameHeight
            && java.util.Arrays.equals(mHome, other.mHome);
    }

    /**
     * The home view in the frame's pixels a placement describes: its own record of it, else the
     * whole frame.
     */
    @NonNull
    static float[] homeOf(@NonNull LayeredPhotoPictures.Placement placement) {
        int[] home = placement.homeInFrame;
        if (home != null && home[WallCanvas.RIGHT] > home[WallCanvas.LEFT]
            && home[WallCanvas.BOTTOM] > home[WallCanvas.TOP]) {
            return new float[] {home[0], home[1], home[2], home[3]};
        }
        return new float[] {0f, 0f, placement.frameWidth, placement.frameHeight};
    }

    /**
     * The clock the Layered photo in {@code dir} carries for the frame {@code placement} describes,
     * or null when it has none, it is off, or its choices cannot be read. The photo under its box
     * is measured here, once: its average gives the face's ground, and the ink of a clock coloured
     * from the photo with no saved measure. Never on the main thread.
     */
    @WorkerThread
    @Nullable
    public static WallpaperClockScene load(@NonNull File dir,
                                           @NonNull LayeredPhotoPictures.Placement placement) {
        return load(dir, placement, false);
    }

    /**
     * As {@link #load(File, LayeredPhotoPictures.Placement)}; with {@code evenOff} a clock saved
     * off still gets its scene (its place and ink), which edit mode's preview needs to turn it on.
     */
    @WorkerThread
    @Nullable
    public static WallpaperClockScene load(@NonNull File dir,
                                           @NonNull LayeredPhotoPictures.Placement placement,
                                           boolean evenOff) {
        LayeredStore.Choices choices = LayeredStore.readChoices(dir);
        if (choices == null || (!choices.clock.on && !evenOff)) return null;
        LayeredStore.Clock clock = choices.clock;
        float[] home = homeOf(placement);
        int[] under = measure(dir, placement, clock, home);
        int average = under[0];
        // Measured again on every load: a saved measure belongs to the place it was taken at, and
        // the clock may have moved or grown since. The saved one stands in when the photo is gone.
        int measured = clock.fromPhoto() ? under[1] : 0;
        int ink = WallpaperClockArt.inkOf(clock, measured);
        return new WallpaperClockScene(clock, ink, WallpaperClockPolicy.groundFor(average, ink),
            home, placement.frameWidth, placement.frameHeight);
    }

    /**
     * The height a new make's clock takes in the frame {@code placement} describes: where the
     * subject in {@code dir} hides it least ({@link WallpaperClockPolicy#leastHiddenHeight}).
     * {@code clock}'s own height when the subject or the photo cannot be read.
     */
    @WorkerThread
    public static float leastHiddenHeight(@NonNull File dir, @NonNull LayeredPhotoPictures.Placement placement,
                                          @NonNull LayeredStore.Clock clock) {
        File photo = LayeredStore.photoIn(dir);
        File subject = new File(dir, LayeredStore.SUBJECT_FILE);
        if (photo == null || !subject.isFile()) return clock.height;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(photo.getPath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return clock.height;
        float[] toFrame = new float[4];
        if (!LayeredPhotoPictures.photoToFrame(placement, bounds.outWidth, bounds.outHeight, toFrame)
            || toFrame[0] == 0f || toFrame[1] == 0f) {
            return clock.height;
        }
        BitmapFactory.Options maskBounds = new BitmapFactory.Options();
        maskBounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(subject.getPath(), maskBounds);
        if (maskBounds.outWidth <= 0 || maskBounds.outHeight <= 0) return clock.height;
        BitmapFactory.Options options = new BitmapFactory.Options();
        int sample = 1;
        while (Math.max(maskBounds.outWidth, maskBounds.outHeight) / (sample * 2) >= MEASURE_SIDE) sample *= 2;
        options.inSampleSize = sample;
        Bitmap mask;
        try {
            mask = BitmapFactory.decodeFile(subject.getPath(), options);
        } catch (OutOfMemoryError e) {
            return clock.height;
        }
        if (mask == null) return clock.height;
        try {
            // Frame pixels back through the framing to the photo's, then to the decoded mask's.
            float toMaskX = (float) mask.getWidth() / bounds.outWidth;
            float toMaskY = (float) mask.getHeight() / bounds.outHeight;
            float[] home = homeOf(placement);
            return WallpaperClockPolicy.leastHiddenHeight(home[0], home[1], home[2], home[3], clock.size,
                clock.date, clock.height, (x, y) -> {
                    int mx = (int) ((x - toFrame[2]) / toFrame[0] * toMaskX);
                    int my = (int) ((y - toFrame[3]) / toFrame[1] * toMaskY);
                    if (mx < 0 || my < 0 || mx >= mask.getWidth() || my >= mask.getHeight()) return false;
                    // A grey PNG decodes with r = g = b: the red channel is the mask.
                    return ((mask.getPixel(mx, my) >> 16) & 0xFF) >= 128;
                });
        } finally {
            mask.recycle();
        }
    }

    /** The longest side the photo is decoded at to be measured. */
    private static final int MEASURE_SIDE = 512;

    /**
     * The photo under the clock's box: its average colour and the ink {@link #sample} gives there,
     * both 0 when it cannot be read.
     */
    @WorkerThread
    @NonNull
    private static int[] measure(@NonNull File dir, @NonNull LayeredPhotoPictures.Placement placement,
                               @NonNull LayeredStore.Clock clock, @NonNull float[] home) {
        int[] none = new int[2];
        File photo = LayeredStore.photoIn(dir);
        if (photo == null) return none;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(photo.getPath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return none;
        float[] toFrame = new float[4];
        if (!LayeredPhotoPictures.photoToFrame(placement, bounds.outWidth, bounds.outHeight, toFrame)
            || toFrame[0] == 0f || toFrame[1] == 0f) {
            return none;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        int sample = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MEASURE_SIDE) sample *= 2;
        options.inSampleSize = sample;
        Bitmap decoded;
        try {
            decoded = BitmapFactory.decodeFile(photo.getPath(), options);
        } catch (OutOfMemoryError e) {
            return none;
        }
        if (decoded == null) return none;
        try {
            float[] boxes = new float[WallpaperClockPolicy.OUT_SIZE];
            WallpaperClockPolicy.boxesInto(home[0], home[1], home[2], home[3], clock.size, clock.across,
                clock.height, clock.date, boxes);
            // Frame pixels to the decoded photo's: back through the framing, then the sample.
            float toDecodedX = (float) decoded.getWidth() / bounds.outWidth;
            float toDecodedY = (float) decoded.getHeight() / bounds.outHeight;
            float[] points = new float[WallpaperClockPolicy.SAMPLE_COUNT * 2];
            WallpaperClockPolicy.samplePointsInto(
                (boxes[WallpaperClockPolicy.CLOCK_LEFT] - toFrame[2]) / toFrame[0] * toDecodedX,
                (boxes[WallpaperClockPolicy.CLOCK_TOP] - toFrame[3]) / toFrame[1] * toDecodedY,
                (boxes[WallpaperClockPolicy.CLOCK_RIGHT] - toFrame[2]) / toFrame[0] * toDecodedX,
                (boxes[WallpaperClockPolicy.CLOCK_BOTTOM] - toFrame[3]) / toFrame[1] * toDecodedY,
                points);
            int average = sampleAverage(decoded, points);
            return new int[] {average, average == 0 ? 0 : sample(decoded, points)};
        } finally {
            decoded.recycle();
        }
    }

    /**
     * The ink {@link WallpaperClockPolicy#inkFrom} gives for {@code bitmap}'s pixels at
     * {@code points} (x, y pairs in its pixels; those outside it are skipped). The making screen's
     * preview measures its photo the same way.
     */
    @VisibleForTesting
    public static int sample(@NonNull Bitmap bitmap, @NonNull float[] points) {
        int[] pixels = new int[points.length / 2];
        int count = pixelsAt(bitmap, points, pixels);
        return WallpaperClockPolicy.inkFrom(pixels, count);
    }

    /**
     * The average colour of {@code bitmap}'s pixels at {@code points} (as {@link #sample}), or 0
     * when none fall inside it: what the face's ground is toned from.
     */
    public static int sampleAverage(@NonNull Bitmap bitmap, @NonNull float[] points) {
        int[] pixels = new int[points.length / 2];
        int count = pixelsAt(bitmap, points, pixels);
        return WallpaperClockPolicy.averageOf(pixels, count);
    }

    /** {@code bitmap}'s pixels at {@code points} into {@code out}; how many fell inside it. */
    private static int pixelsAt(@NonNull Bitmap bitmap, @NonNull float[] points, @NonNull int[] out) {
        int count = 0;
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        for (int i = 0; i + 1 < points.length && count < out.length; i += 2) {
            int x = (int) points[i];
            int y = (int) points[i + 1];
            if (x < 0 || y < 0 || x >= width || y >= height) continue;
            out[count++] = bitmap.getPixel(x, y);
        }
        return count;
    }
}
