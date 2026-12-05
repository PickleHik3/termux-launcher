package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;

import com.termux.app.wall.WallCanvas;

/**
 * A point on the wallpaper frame as a place in the Layered photo (0..1 across it), the way the
 * making screen's preview hands its taps over ({@link LayeredPhotoPreviewView}): the frame is cut
 * from the stored picture ({@link LayeredPhotoPictures.Placement#frameSource}), the stored picture
 * from the photo ({@link LayeredPhotoPictures.Placement#source}). Pure.
 */
public final class DepthTapMap {

    private DepthTapMap() {}

    /**
     * The photo place under the frame pixel ({@code frameX}, {@code frameY}) into {@code out}
     * (x, y in 0..1); false when the placement does not name its photo or the point is off it.
     */
    public static boolean toPhoto(@NonNull LayeredPhotoPictures.Placement p, float frameX, float frameY,
                                  @NonNull float[] out) {
        int[] source = p.source;
        float[] part = p.frameSource;
        if (source == null || p.photoWidth <= 0 || p.photoHeight <= 0 || p.frameWidth <= 0
            || p.frameHeight <= 0 || p.pictureWidth <= 0 || p.pictureHeight <= 0) {
            return false;
        }
        float pictureX = part[WallCanvas.LEFT]
            + frameX / p.frameWidth * (part[WallCanvas.RIGHT] - part[WallCanvas.LEFT]);
        float pictureY = part[WallCanvas.TOP]
            + frameY / p.frameHeight * (part[WallCanvas.BOTTOM] - part[WallCanvas.TOP]);
        float photoX = source[WallCanvas.LEFT]
            + pictureX / p.pictureWidth * (source[WallCanvas.RIGHT] - source[WallCanvas.LEFT]);
        float photoY = source[WallCanvas.TOP]
            + pictureY / p.pictureHeight * (source[WallCanvas.BOTTOM] - source[WallCanvas.TOP]);
        float x = photoX / p.photoWidth;
        float y = photoY / p.photoHeight;
        if (x < 0f || y < 0f || x > 1f || y > 1f) return false;
        out[0] = x;
        out[1] = y;
        return true;
    }

    /**
     * The inverse of {@link #toPhoto} for a picture laid over the whole photo ({@code bitmapWidth} x
     * {@code bitmapHeight} pixels, as a mask the size of the photo's preview is): the matrix that
     * draws it in the wallpaper frame's pixels. False when the placement does not name its photo.
     */
    public static boolean outlineMatrix(@NonNull LayeredPhotoPictures.Placement p, int bitmapWidth,
                                        int bitmapHeight, @NonNull android.graphics.Matrix out) {
        int[] source = p.source;
        float[] part = p.frameSource;
        if (source == null || bitmapWidth <= 0 || bitmapHeight <= 0 || p.photoWidth <= 0
            || p.photoHeight <= 0 || p.frameWidth <= 0 || p.frameHeight <= 0 || p.pictureWidth <= 0
            || p.pictureHeight <= 0) {
            return false;
        }
        float partWidth = part[WallCanvas.RIGHT] - part[WallCanvas.LEFT];
        float partHeight = part[WallCanvas.BOTTOM] - part[WallCanvas.TOP];
        float sourceWidth = source[WallCanvas.RIGHT] - source[WallCanvas.LEFT];
        float sourceHeight = source[WallCanvas.BOTTOM] - source[WallCanvas.TOP];
        if (partWidth <= 0f || partHeight <= 0f || sourceWidth <= 0f || sourceHeight <= 0f) return false;
        // bitmap -> photo -> picture -> frame, each a scale and a shift.
        float photoPerBitmapX = (float) p.photoWidth / bitmapWidth;
        float photoPerBitmapY = (float) p.photoHeight / bitmapHeight;
        float picturePerPhotoX = p.pictureWidth / sourceWidth;
        float picturePerPhotoY = p.pictureHeight / sourceHeight;
        float framePerPictureX = p.frameWidth / partWidth;
        float framePerPictureY = p.frameHeight / partHeight;
        float sx = photoPerBitmapX * picturePerPhotoX * framePerPictureX;
        float sy = photoPerBitmapY * picturePerPhotoY * framePerPictureY;
        float tx = (-source[WallCanvas.LEFT] * picturePerPhotoX - part[WallCanvas.LEFT]) * framePerPictureX;
        float ty = (-source[WallCanvas.TOP] * picturePerPhotoY - part[WallCanvas.TOP]) * framePerPictureY;
        out.setScale(sx, sy);
        out.postTranslate(tx, ty);
        return true;
    }
}
