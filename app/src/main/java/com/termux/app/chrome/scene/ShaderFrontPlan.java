package com.termux.app.chrome.scene;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.wall.WallCanvas;
import com.termux.app.wall.WallVideo;

/**
 * Where the front of a Layered photo sits over its shader: the part of the photo a shader that
 * draws the photo at the home view shows, which is {@code tlPhotoHome}'s rectangle. Pure.
 */
final class ShaderFrontPlan {

    private ShaderFrontPlan() {}

    /**
     * Writes into {@code out} (left, top, right, bottom, {@link WallCanvas} order) the home view in
     * the photo's pixels: {@code fractions} of the photo (a framing record's home view), or with
     * none the centre cover of the photo for a {@code targetWidth x targetHeight} screen. The
     * same rectangle {@code tlPhotoHome} is made from, so the front registers with a shader that
     * draws the photo there. Allocates nothing.
     */
    static void homeInPhotoInto(@Nullable float[] fractions, int photoWidth, int photoHeight,
                                int targetWidth, int targetHeight, @NonNull float[] out) {
        if (fractions != null) {
            System.arraycopy(fractions, 0, out, 0, 4);
        } else {
            out[WallCanvas.LEFT] = 0f;
            out[WallCanvas.TOP] = 0f;
            out[WallCanvas.RIGHT] = 1f;
            out[WallCanvas.BOTTOM] = 1f;
            WallVideo.coverWithin(out, photoWidth, photoHeight, targetWidth, targetHeight);
        }
        out[WallCanvas.LEFT] *= photoWidth;
        out[WallCanvas.RIGHT] *= photoWidth;
        out[WallCanvas.TOP] *= photoHeight;
        out[WallCanvas.BOTTOM] *= photoHeight;
    }
}
