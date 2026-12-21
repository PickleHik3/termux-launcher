package com.termux.app.chrome.wallpaper;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.ai.LayeredStore;

import com.termux.app.wall.BehindBox;
import com.termux.app.wall.WallCanvas;

import java.io.File;

/**
 * The widget behind the subject as the wallpaper places it (ADR 0064): the saved widget and the
 * home view in the wallpaper frame's pixels. Immutable; read by the wallpaper's own view and by
 * glass's composer, each through {@link #boxInto}, so both place the widget from one answer.
 */
public final class BehindScene {

    @NonNull public final BehindWidget widget;
    /** The home view in the frame's pixels: left, top, right, bottom ({@link WallCanvas#LEFT} order). */
    @NonNull private final float[] mHome;
    public final int frameWidth;
    public final int frameHeight;

    public BehindScene(@NonNull BehindWidget widget, @NonNull float[] homeInFrame, int frameWidth,
                       int frameHeight) {
        this.widget = widget;
        mHome = homeInFrame.clone();
        this.frameWidth = frameWidth;
        this.frameHeight = frameHeight;
    }

    /** {@code widget} over the frame {@code placement} describes. */
    @NonNull
    public static BehindScene of(@NonNull BehindWidget widget, @NonNull LayeredPhotoPictures.Placement placement) {
        return new BehindScene(widget, homeOf(placement), placement.frameWidth, placement.frameHeight);
    }

    /** This scene with {@code next} standing in the same home view: edit mode's live preview. */
    @NonNull
    public BehindScene withWidget(@NonNull BehindWidget next) {
        return new BehindScene(next, mHome, frameWidth, frameHeight);
    }

    /**
     * The widget's box ({@link BehindBox#boxInto}) in a picture of the frame drawn with its origin at
     * ({@code originX}, {@code originY}) and scaled by {@code scaleX}, {@code scaleY}: the frame
     * itself is (0, 0, 1, 1). Allocates nothing.
     */
    public void boxInto(float originX, float originY, float scaleX, float scaleY, @NonNull float[] out) {
        BehindBox.boxInto(originX + mHome[WallCanvas.LEFT] * scaleX, originY + mHome[WallCanvas.TOP] * scaleY,
            originX + mHome[WallCanvas.RIGHT] * scaleX, originY + mHome[WallCanvas.BOTTOM] * scaleY,
            widget.across, widget.height, widget.width, widget.shape, out);
    }

    /** The home view in a picture of the frame drawn as {@link #boxInto} takes it, into {@code out}. */
    public void homeInto(float originX, float originY, float scaleX, float scaleY, @NonNull float[] out) {
        out[0] = originX + mHome[WallCanvas.LEFT] * scaleX;
        out[1] = originY + mHome[WallCanvas.TOP] * scaleY;
        out[2] = originX + mHome[WallCanvas.RIGHT] * scaleX;
        out[3] = originY + mHome[WallCanvas.BOTTOM] * scaleY;
    }

    /** The widget's box size in the frame's pixels, into {@code out} (width, height), rounded. */
    public void sizeInto(@NonNull int[] out) {
        float[] box = new float[BehindBox.BOX_SIZE];
        boxInto(0f, 0f, 1f, 1f, box);
        out[0] = Math.max(1, Math.round(box[BehindBox.RIGHT] - box[BehindBox.LEFT]));
        out[1] = Math.max(1, Math.round(box[BehindBox.BOTTOM] - box[BehindBox.TOP]));
    }

    /** True when this places the same widget the same way as {@code other}. */
    public boolean sameAs(@Nullable BehindScene other) {
        return other != null && widget.equals(other.widget) && frameWidth == other.frameWidth
            && frameHeight == other.frameHeight && java.util.Arrays.equals(mHome, other.mHome);
    }

    /** The longest side the subject's mask is decoded at to be measured. */
    private static final int MEASURE_SIDE = 512;

    /**
     * The height {@code widget} takes in the frame {@code placement} describes when it is new to the
     * Layered photo in {@code dir}: where the subject hides it least
     * ({@link BehindBox#leastHiddenHeight}). Its own height when the subject or the photo cannot be
     * read. Never on the main thread.
     */
    @WorkerThread
    public static float leastHiddenHeight(@NonNull File dir, @NonNull LayeredPhotoPictures.Placement placement,
                                          @NonNull BehindWidget widget) {
        File photo = LayeredStore.photoIn(dir);
        File subject = new File(dir, LayeredStore.SUBJECT_FILE);
        if (photo == null || !subject.isFile()) return widget.height;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(photo.getPath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return widget.height;
        float[] toFrame = new float[4];
        if (!LayeredPhotoPictures.photoToFrame(placement, bounds.outWidth, bounds.outHeight, toFrame)
            || toFrame[0] == 0f || toFrame[1] == 0f) {
            return widget.height;
        }
        BitmapFactory.Options maskBounds = new BitmapFactory.Options();
        maskBounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(subject.getPath(), maskBounds);
        if (maskBounds.outWidth <= 0 || maskBounds.outHeight <= 0) return widget.height;
        BitmapFactory.Options options = new BitmapFactory.Options();
        int sample = 1;
        while (Math.max(maskBounds.outWidth, maskBounds.outHeight) / (sample * 2) >= MEASURE_SIDE) sample *= 2;
        options.inSampleSize = sample;
        Bitmap mask;
        try {
            mask = BitmapFactory.decodeFile(subject.getPath(), options);
        } catch (OutOfMemoryError e) {
            return widget.height;
        }
        if (mask == null) return widget.height;
        try {
            // Frame pixels back through the framing to the photo's, then to the decoded mask's.
            float toMaskX = (float) mask.getWidth() / bounds.outWidth;
            float toMaskY = (float) mask.getHeight() / bounds.outHeight;
            float[] home = homeOf(placement);
            return BehindBox.leastHiddenHeight(home[0], home[1], home[2], home[3], widget.across,
                widget.width, widget.shape, widget.height, (x, y) -> {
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

    /** The home view in the frame's pixels a placement describes: its own record of it, else the whole frame. */
    @NonNull
    static float[] homeOf(@NonNull LayeredPhotoPictures.Placement placement) {
        int[] home = placement.homeInFrame;
        if (home != null && home[WallCanvas.RIGHT] > home[WallCanvas.LEFT]
            && home[WallCanvas.BOTTOM] > home[WallCanvas.TOP]) {
            return new float[] {home[0], home[1], home[2], home[3]};
        }
        return new float[] {0f, 0f, placement.frameWidth, placement.frameHeight};
    }
}
