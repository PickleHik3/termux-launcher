package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.ExifInterface;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.chrome.WallCanvasRecord;
import com.termux.app.wall.WallCanvas;
import com.termux.app.wall.WallFraming;
import com.termux.shared.logger.Logger;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * The framing step's file work, all on a worker: the picked photo copied into the launcher's
 * files (so a restart mid-framing still has it), its size and turn read, a preview decoded under a
 * pixel budget, and on Apply the framed part cut from the photo at the screen's scale and written
 * with its home view record. The full-size photo is never held: the preview is sampled, and Apply
 * decodes only the framed region, sampled down to what the output needs.
 */
final class WallpaperFramingPictures {

    private static final String LOG_TAG = "WallpaperFraming";

    /** The preview holds at most this many screens' worth of pixels. */
    static final int PREVIEW_SCREENS = 2;

    private WallpaperFramingPictures() {}

    /** The photo's stored size and how far it is turned to stand upright. */
    static final class Facts {
        final int rawWidth;
        final int rawHeight;
        /** Clockwise degrees: 0, 90, 180 or 270. */
        final int rotation;

        Facts(int rawWidth, int rawHeight, int rotation) {
            this.rawWidth = rawWidth;
            this.rawHeight = rawHeight;
            this.rotation = rotation;
        }

        int uprightWidth() {
            return rotation == 90 || rotation == 270 ? rawHeight : rawWidth;
        }

        int uprightHeight() {
            return rotation == 90 || rotation == 270 ? rawWidth : rawHeight;
        }
    }

    /** Where the photo being framed is kept until the step ends. */
    @NonNull
    static File sourceCopy(@NonNull Context context) {
        File dir = new File(context.getFilesDir(), "managed-wallpaper");
        if (!dir.isDirectory()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return new File(dir, "framing-source");
    }

    /** Copies the picked photo to {@code target}; false when it could not be read. */
    @WorkerThread
    static boolean copy(@NonNull Context context, @NonNull Uri source, @NonNull File target) {
        try (InputStream in = context.getContentResolver().openInputStream(source);
             OutputStream out = new FileOutputStream(target, false)) {
            if (in == null) return false;
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            return true;
        } catch (IOException | RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Copying the photo to frame failed", e);
            //noinspection ResultOfMethodCallIgnored
            target.delete();
            return false;
        }
    }

    /** The photo's size and turn, or null when it is not a readable image. */
    @WorkerThread
    @Nullable
    static Facts facts(@NonNull File photo) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(photo.getAbsolutePath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        int rotation = 0;
        try {
            int orientation = new ExifInterface(photo.getAbsolutePath()).getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            if (orientation == ExifInterface.ORIENTATION_ROTATE_90) rotation = 90;
            else if (orientation == ExifInterface.ORIENTATION_ROTATE_180) rotation = 180;
            else if (orientation == ExifInterface.ORIENTATION_ROTATE_270) rotation = 270;
        } catch (IOException | RuntimeException e) {
            // No readable orientation: the photo stands as stored.
        }
        return new Facts(bounds.outWidth, bounds.outHeight, rotation);
    }

    /** The preview sample for a photo shown on a {@code screenWidth x screenHeight} screen. */
    static int previewSample(@NonNull Facts facts, int screenWidth, int screenHeight) {
        return WallFraming.sampleSize(facts.rawWidth, facts.rawHeight,
            (long) PREVIEW_SCREENS * Math.max(1, screenWidth) * Math.max(1, screenHeight));
    }

    /** The photo decoded at {@code sample}, as stored (not turned), or null. */
    @WorkerThread
    @Nullable
    static Bitmap decodePreview(@NonNull File photo, int sample) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = Math.max(1, sample);
        try {
            return BitmapFactory.decodeFile(photo.getAbsolutePath(), options);
        } catch (OutOfMemoryError e) {
            Logger.logError(LOG_TAG, "Decoding the photo to frame ran out of memory");
            return null;
        }
    }

    /**
     * Cuts {@code framing}'s part of the photo at the screen's scale and writes it to {@code
     * output} as a PNG with its home view record beside it. The record names the photo the part
     * came from and where, so the stored picture can be told apart from the photo.
     *
     * @return true when both were written
     */
    @WorkerThread
    static boolean render(@NonNull File photo, @NonNull Facts facts, @NonNull WallFraming framing,
                          @NonNull File output) {
        int[] size = new int[2];
        int[] home = new int[4];
        float[] source = new float[4];
        float[] raw = new float[4];
        framing.storedSizeInto(size);
        framing.storedHomeInto(home);
        framing.sourceInto(source);
        WallFraming.uprightToRawInto(source, facts.rawWidth, facts.rawHeight, facts.rotation, raw);
        Rect rawRect = new Rect(
            Math.max(0, (int) Math.floor(raw[WallCanvas.LEFT])),
            Math.max(0, (int) Math.floor(raw[WallCanvas.TOP])),
            Math.min(facts.rawWidth, (int) Math.ceil(raw[WallCanvas.RIGHT])),
            Math.min(facts.rawHeight, (int) Math.ceil(raw[WallCanvas.BOTTOM])));
        if (rawRect.width() <= 0 || rawRect.height() <= 0) return false;
        // Photo pixels per output pixel is the framing's unit; sample no finer than it needs.
        int sample = 1;
        while (sample * 2 <= framing.unit()) sample *= 2;
        Bitmap region = null;
        Bitmap out = null;
        File staged = new File(output.getParentFile(), output.getName() + ".part");
        try {
            BitmapRegionDecoder decoder = BitmapRegionDecoder.newInstance(photo.getAbsolutePath(), false);
            try {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = sample;
                region = decoder.decodeRegion(rawRect, options);
            } finally {
                decoder.recycle();
            }
            if (region == null) return false;
            out = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
            Matrix m = new Matrix();
            m.setScale((float) rawRect.width() / region.getWidth(),
                (float) rawRect.height() / region.getHeight());
            m.postTranslate(rawRect.left, rawRect.top);
            m.postConcat(rawToUpright(facts));
            m.postTranslate(-source[WallCanvas.LEFT], -source[WallCanvas.TOP]);
            m.postScale(1f / framing.unit(), 1f / framing.unit());
            new Canvas(out).drawBitmap(region, m, new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
            region.recycle();
            region = null;
            try (OutputStream stream = new FileOutputStream(staged, false)) {
                if (!out.compress(Bitmap.CompressFormat.PNG, 100, stream)) return false;
            }
            if (!staged.renameTo(output)) return false;
            int[] sourceInt = {
                clamp(Math.round(source[WallCanvas.LEFT]), framing.photoWidth()),
                clamp(Math.round(source[WallCanvas.TOP]), framing.photoHeight()),
                clamp(Math.round(source[WallCanvas.RIGHT]), framing.photoWidth()),
                clamp(Math.round(source[WallCanvas.BOTTOM]), framing.photoHeight())};
            return WallCanvasRecord.write(output, new WallCanvasRecord(size[0], size[1], home,
                framing.photoWidth(), framing.photoHeight(), sourceInt, framing.roomChosen()));
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            Logger.logError(LOG_TAG, "Writing the framed photo failed: " + e);
            return false;
        } finally {
            if (region != null) region.recycle();
            if (out != null) out.recycle();
            //noinspection ResultOfMethodCallIgnored
            staged.delete();
        }
    }

    /** The longest side a turned photo is rewritten upright at; the make reads at most 2048. */
    static final int WHOLE_MAX_SIDE = 3072;

    /**
     * Writes the whole photo to {@code output}, upright, with a record beside it naming the framed
     * home view in its pixels (a Layered photo: {@link WallpaperFramingActivity.Request#keepWhole}).
     * A photo that stands as stored is copied byte for byte; a turned one is decoded at most
     * {@link #WHOLE_MAX_SIDE} on its longer side, turned and written as a JPEG, so the make and the
     * framing read the same pixels.
     *
     * @return true when both were written
     */
    @WorkerThread
    static boolean renderWhole(@NonNull File photo, @NonNull Facts facts, @NonNull WallFraming framing,
                               @NonNull File output) {
        float[] home = new float[4];
        framing.homeRectInto(home);
        File staged = new File(output.getParentFile(), output.getName() + ".part");
        Bitmap decoded = null;
        Bitmap upright = null;
        try {
            int width;
            int height;
            if (facts.rotation == 0) {
                java.nio.file.Files.copy(photo.toPath(), staged.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                width = facts.rawWidth;
                height = facts.rawHeight;
            } else {
                int sample = 1;
                while (Math.max(facts.rawWidth, facts.rawHeight) / (sample * 2) >= WHOLE_MAX_SIDE) sample *= 2;
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = sample;
                decoded = BitmapFactory.decodeFile(photo.getAbsolutePath(), options);
                if (decoded == null) return false;
                Facts small = new Facts(decoded.getWidth(), decoded.getHeight(), facts.rotation);
                width = small.uprightWidth();
                height = small.uprightHeight();
                upright = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                new Canvas(upright).drawBitmap(decoded, rawToUpright(small), new Paint(Paint.FILTER_BITMAP_FLAG));
                decoded.recycle();
                decoded = null;
                try (OutputStream stream = new FileOutputStream(staged, false)) {
                    if (!upright.compress(Bitmap.CompressFormat.JPEG, 95, stream)) return false;
                }
            }
            if (!staged.renameTo(output)) return false;
            float scale = (float) width / Math.max(1, facts.uprightWidth());
            int[] homeInt = {
                clamp(Math.round(home[WallCanvas.LEFT] * scale), width),
                clamp(Math.round(home[WallCanvas.TOP] * scale), height),
                clamp(Math.round(home[WallCanvas.RIGHT] * scale), width),
                clamp(Math.round(home[WallCanvas.BOTTOM] * scale), height)};
            return WallCanvasRecord.write(output, new WallCanvasRecord(width, height, homeInt,
                width, height, new int[] {0, 0, width, height}, framing.roomChosen()));
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            Logger.logError(LOG_TAG, "Writing the whole photo failed: " + e);
            return false;
        } finally {
            if (decoded != null) decoded.recycle();
            if (upright != null) upright.recycle();
            //noinspection ResultOfMethodCallIgnored
            staged.delete();
        }
    }

    /** The stored photo's pixels to the upright photo's. */
    @NonNull
    static Matrix rawToUpright(@NonNull Facts facts) {
        Matrix m = new Matrix();
        switch (facts.rotation) {
            case 90:
                m.postRotate(90f);
                m.postTranslate(facts.rawHeight, 0f);
                break;
            case 180:
                m.postRotate(180f);
                m.postTranslate(facts.rawWidth, facts.rawHeight);
                break;
            case 270:
                m.postRotate(270f);
                m.postTranslate(0f, facts.rawWidth);
                break;
            default:
                break;
        }
        return m;
    }

    private static int clamp(int value, int high) {
        return Math.max(0, Math.min(high, value));
    }
}
