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
}
