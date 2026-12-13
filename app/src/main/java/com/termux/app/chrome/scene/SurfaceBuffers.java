package com.termux.app.chrome.scene;

import android.util.Log;
import android.view.Surface;

import androidx.annotation.NonNull;

/**
 * The size of a {@link Surface}'s buffers, set from the side that draws into it: buffers smaller
 * than the view, which the display scales up to it. {@link android.view.SurfaceHolder#setFixedSize}
 * does the same through the view, but there the buffers change size at once and the scale that
 * fits them only with the window's next frame; while the main thread is busy (a start, a return
 * to Home) the picture shows small in the view's corner. Here every buffer says itself that it
 * is to be scaled to the window, so no frame shows at the wrong scale and the main thread has no
 * part in it.
 *
 * <p>Used by the scene layer on its own thread ({@code SceneLayerView}). Where the library is
 * missing or the call is refused, {@link #setSize} answers false and the caller keeps buffers of
 * the view's size.</p>
 */
final class SurfaceBuffers {

    private static final String TAG = "SurfaceBuffers";
    private static final boolean LOADED = load();

    private SurfaceBuffers() {}

    private static boolean load() {
        try {
            System.loadLibrary("tl_surface");
            return true;
        } catch (UnsatisfiedLinkError | SecurityException e) {
            Log.w(TAG, "no native surface sizing: buffers stay the view's size", e);
            return false;
        }
    }

    /**
     * Buffers of {@code width} x {@code height} for {@code surface} from its next frame on, scaled
     * to the view by the display; 0 x 0 for the view's own size again. False when it could not be
     * set: the buffers are then as they were.
     */
    static boolean setSize(@NonNull Surface surface, int width, int height) {
        if (!LOADED || !surface.isValid()) return false;
        try {
            return nativeSetSize(surface, width, height) == 0;
        } catch (UnsatisfiedLinkError | RuntimeException e) {
            Log.w(TAG, "surface sizing failed", e);
            return false;
        }
    }

    private static native int nativeSetSize(Surface surface, int width, int height);
}
