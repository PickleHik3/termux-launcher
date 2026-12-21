package com.termux.app.chrome.wallpaper;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ComposeShader;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Picture;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.chrome.WallpaperBlurCache;
import com.termux.app.wall.LayeredGlassFrame;

/**
 * Draws a Layered photo's layers, parted as a {@link LayeredGlassFrame} key says, over the photo:
 * the picture glass's shared frame is re-cut from on a page where they part (ticket 473), and,
 * while a widget stands behind the subject, on every page at most once a minute (ADR 0064). The
 * same draws the wallpaper's own view makes ({@code WallpaperBackdropView#drawLayers}): the
 * background (the photo with the patch over the subject's place) at its offset, the widget's
 * picture at the background's, then the subject (the photo through the mask) at its own. With no
 * subject (an empty mask) the widget is drawn on top.
 *
 * <p>The composition is a drawing ({@link WallpaperBlurCache.FrameDrawing}), so the frame bake
 * draws it straight into its GPU pass at the size it blurs at: no full-size capture and no
 * software copy of the patch or the mask is made per cut. What does not change between cuts is
 * prepared once per wallpaper and frame: the subject's own pixels with the old background taken
 * out of their edge ({@link SubjectEdges#unmix}). A software canvas (below Android 12, or after a
 * GPU failure) still copies the patch and the mask as it draws.</p>
 */
public final class LayeredFrameComposer {

    /** The subject prepared for one wallpaper's pictures at one frame: its pixels, unmixed. */
    private static final class Prepared {
        @NonNull final LayeredPhotoPictures pictures;
        @NonNull final Rect frameRect;
        final int width;
        final int height;
        @NonNull final Rect bounds;
        @NonNull final Bitmap subject;

        Prepared(@NonNull LayeredPhotoPictures pictures, @NonNull Rect frameRect, int width,
                 int height, @NonNull Rect bounds, @NonNull Bitmap subject) {
            this.pictures = pictures;
            this.frameRect = new Rect(frameRect);
            this.width = width;
            this.height = height;
            this.bounds = new Rect(bounds);
            this.subject = subject;
        }

        boolean isFor(@NonNull LayeredPhotoPictures pictures, @NonNull Rect frameRect, int width,
                      int height) {
            return this.pictures == pictures && this.frameRect.equals(frameRect)
                && this.width == width && this.height == height && !subject.isRecycled();
        }
    }

    /** The one subject prepared; replaced for new pictures or a new frame, never recycled here. */
    @Nullable private Prepared mPrepared;
    /** Raised by each {@link #forget}: a subject prepared across one is not kept. */
    private int mForgets;

    /** Lets the prepared subject go (the pictures were let go); a drawing out keeps its own. */
    public synchronized void forget() {
        mPrepared = null;
        mForgets++;
    }

    @Nullable
    private synchronized Prepared held() {
        return mPrepared;
    }

    private synchronized int forgets() {
        return mForgets;
    }

    /** Keeps {@code made} unless a {@link #forget} came while it was being made. */
    private synchronized void keep(@NonNull Prepared made, int forgets) {
        if (mForgets == forgets) mPrepared = made;
    }

    /**
     * Worker thread. The layers parted as {@code key} says over {@code photo}, the photo's capture
     * of {@code frameRect} as a drawing; null when there is nothing to draw, or the pictures are
     * gone, made for another frame, or cannot be read, and glass keeps the frame it has.
     *
     * @param pictures the subject's pictures, or null when the mask is empty
     * @param behind    the widget behind the subject's picture, or null with nothing there
     * @param behindBox where it stands, in the photo's pixels
     */
    @WorkerThread
    @Nullable
    public WallpaperBlurCache.FrameDrawing drawing(@NonNull WallpaperBlurCache.FrameDrawing photo,
                                                    @NonNull Rect frameRect,
                                                    @Nullable LayeredPhotoPictures pictures,
                                                    @Nullable Picture behind,
                                                    @Nullable RectF behindBox, long key) {
        if (key == LayeredGlassFrame.FLAT) return null;
        if (behind != null && (behindBox == null || behindBox.isEmpty())) behind = null;
        if (pictures == null && behind == null) return null;
        int width = photo.width();
        int height = photo.height();
        Prepared prepared = null;
        if (pictures != null) {
            if (!pictures.fitsFrame(width, height)) return null;
            prepared = prepared(photo, frameRect, pictures, width, height);
            if (prepared == null) return null;
        }
        // The offsets are screen pixels; the photo is the frame rect at its own size.
        float scaleX = frameRect.width() > 0 ? (float) width / frameRect.width() : 1f;
        float scaleY = frameRect.height() > 0 ? (float) height / frameRect.height() : 1f;
        return new Drawing(photo, pictures, prepared, behind,
            behind == null ? null : new RectF(behindBox),
            LayeredGlassFrame.backgroundX(key) * scaleX, LayeredGlassFrame.backgroundY(key) * scaleY,
            LayeredGlassFrame.subjectX(key) * scaleX, LayeredGlassFrame.subjectY(key) * scaleY);
    }

    /**
     * Worker thread. {@link #drawing} drawn onto {@code frame}, a capture of {@code frameRect}, in
     * software: a new bitmap, or null when there is nothing to draw. For tests and callers with
     * only a bitmap; glass draws {@link #drawing} straight into its bake.
     */
    @WorkerThread
    @Nullable
    public static Bitmap compose(@NonNull Bitmap frame, @NonNull Rect frameRect,
                                 @Nullable LayeredPhotoPictures pictures,
                                 @Nullable Picture behind, @Nullable RectF behindBox, long key) {
        WallpaperBlurCache.FrameDrawing drawing = new LayeredFrameComposer().drawing(
            WallpaperBlurCache.FrameDrawing.of(frame), frameRect, pictures, behind, behindBox, key);
        return drawing == null ? null : WallpaperBlurCache.drawnInSoftware(drawing);
    }

    /** The subject prepared for {@code pictures} at this frame: made once, then reused. */
    @Nullable
    private Prepared prepared(@NonNull WallpaperBlurCache.FrameDrawing photo, @NonNull Rect frameRect,
                              @NonNull LayeredPhotoPictures pictures, int width, int height) {
        Prepared held = held();
        if (held != null && held.isFor(pictures, frameRect, width, height)) return held;
        int forgets = forgets();
        Rect bounds = new Rect(pictures.subjectBounds);
        if (!bounds.intersect(0, 0, width, height)) return null;
        Bitmap patch = null;
        Bitmap mask = null;
        Bitmap subject = null;
        boolean done = false;
        try {
            // Copied under the pictures' lock: the main thread recycles them under the same
            // lock when the wallpaper changes, so it never recycles one this is reading.
            synchronized (pictures) {
                if (!pictures.usable()) return null;
                patch = readable(pictures.patch);
                mask = readable(pictures.mask);
            }
            if (patch == null || mask == null) return null;
            // The subject's pixels, before the patch covers their place, with the old background
            // taken out of their edge (SubjectUnmix, as the live screen draws it).
            Bitmap pixels = Bitmap.createBitmap(bounds.width(), bounds.height(), Bitmap.Config.ARGB_8888);
            subject = pixels;
            Rect at = bounds;
            if (!photo.whileHeld(() -> {
                Canvas canvas = new Canvas(pixels);
                canvas.translate(-at.left, -at.top);
                photo.draw(canvas);
            })) {
                return null;
            }
            SubjectEdges.unmix(subject, bounds, patch, pictures.subjectBounds, mask, pictures.maskToFrame);
            Prepared made = new Prepared(pictures, frameRect, width, height, bounds, subject);
            keep(made, forgets);
            done = true;
            return made;
        } finally {
            if (patch != null && patch != pictures.patch) patch.recycle();
            if (mask != null && mask != pictures.mask) mask.recycle();
            if (!done && subject != null) subject.recycle();
        }
    }

    /** One rest's composition: drawn by the bake, at any scale, on a GPU or a software canvas. */
    private static final class Drawing implements WallpaperBlurCache.FrameDrawing {
        @NonNull private final WallpaperBlurCache.FrameDrawing mPhoto;
        @Nullable private final LayeredPhotoPictures mPictures;
        @Nullable private final Prepared mPrepared;
        @Nullable private final Picture mBehind;
        @Nullable private final RectF mBehindBox;
        private final float mBackgroundX;
        private final float mBackgroundY;
        private final float mSubjectX;
        private final float mSubjectY;

        Drawing(@NonNull WallpaperBlurCache.FrameDrawing photo, @Nullable LayeredPhotoPictures pictures,
                @Nullable Prepared prepared, @Nullable Picture behind, @Nullable RectF behindBox,
                float backgroundX, float backgroundY, float subjectX, float subjectY) {
            mPhoto = photo;
            mPictures = pictures;
            mPrepared = prepared;
            mBehind = behind;
            mBehindBox = behindBox;
            mBackgroundX = backgroundX;
            mBackgroundY = backgroundY;
            mSubjectX = subjectX;
            mSubjectY = subjectY;
        }

        @Override public int width() {
            return mPhoto.width();
        }

        @Override public int height() {
            return mPhoto.height();
        }

        @Override
        public boolean whileHeld(@NonNull Runnable body) {
            LayeredPhotoPictures pictures = mPictures;
            if (pictures == null) return mPhoto.whileHeld(body);
            // The pictures are recycled under their own lock when the wallpaper changes.
            synchronized (pictures) {
                if (!pictures.usable() || mPrepared == null || mPrepared.subject.isRecycled()) return false;
                return mPhoto.whileHeld(body);
            }
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            boolean hardware = canvas.isHardwareAccelerated();
            LayeredPhotoPictures pictures = mPictures;
            Bitmap patch = null;
            Bitmap mask = null;
            try {
                if (pictures != null) {
                    // A GPU canvas draws the pictures as they are; a software one cannot draw a
                    // HARDWARE bitmap, and copies them.
                    patch = hardware ? pictures.patch : readable(pictures.patch);
                    mask = hardware ? pictures.mask : readable(pictures.mask);
                    if (patch == null || mask == null) return;
                }
                Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
                int save = canvas.save();
                // The background, and the widget riding with it: the layer policy's offset at rest.
                canvas.translate(-mBackgroundX, mBackgroundY);
                mPhoto.draw(canvas);
                if (pictures != null) canvas.drawBitmap(patch, null, pictures.subjectBounds, paint);
                if (mBehind != null && mBehindBox != null
                        && (hardware || BehindLayer.softwareDrawable(mBehind))) {
                    drawBehind(canvas, mBehind, mBehindBox);
                }
                canvas.restoreToCount(save);

                Prepared prepared = mPrepared;
                if (pictures != null && prepared != null) {
                    Matrix subjectMatrix = new Matrix();
                    subjectMatrix.setTranslate(prepared.bounds.left, prepared.bounds.top);
                    BitmapShader subjectShader = new BitmapShader(prepared.subject,
                        Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                    subjectShader.setLocalMatrix(subjectMatrix);
                    BitmapShader maskShader = new BitmapShader(mask, Shader.TileMode.CLAMP,
                        Shader.TileMode.CLAMP);
                    maskShader.setLocalMatrix(pictures.maskToFrame);
                    Paint subjectPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
                    subjectPaint.setShader(new ComposeShader(subjectShader, maskShader,
                        PorterDuff.Mode.DST_IN));
                    save = canvas.save();
                    canvas.translate(-mSubjectX, mSubjectY);
                    canvas.drawRect(prepared.bounds, subjectPaint);
                    canvas.restoreToCount(save);
                }
            } finally {
                if (pictures != null) {
                    if (patch != null && patch != pictures.patch) patch.recycle();
                    if (mask != null && mask != pictures.mask) mask.recycle();
                }
            }
        }
    }

    private static void drawBehind(@NonNull Canvas canvas, @NonNull Picture behind, @NonNull RectF box) {
        try {
            canvas.drawPicture(behind, box);
        } catch (RuntimeException failed) {
            // A picture this canvas cannot draw: the frame goes without the widget.
        }
    }

    /**
     * A software copy of {@code bitmap} the caller owns: a software canvas cannot draw a HARDWARE
     * bitmap, and the pictures' own may be recycled once the lock is let go.
     */
    @Nullable
    private static Bitmap readable(@NonNull Bitmap bitmap) {
        if (bitmap.isRecycled()) return null;
        Bitmap.Config config = bitmap.getConfig() == Bitmap.Config.HARDWARE
            || bitmap.getConfig() == null ? Bitmap.Config.ARGB_8888 : bitmap.getConfig();
        return bitmap.copy(config, false);
    }
}
