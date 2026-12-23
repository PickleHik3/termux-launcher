package com.termux.app.terminal;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.HardwareRenderer;
import android.graphics.PixelFormat;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.hardware.HardwareBuffer;
import android.media.Image;
import android.media.ImageReader;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;

import org.junit.Test;
import org.junit.runner.RunWith;

/** The Starfield drawn by the device: the pane's near glint rides with the pane (spec decision 8). */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 33)
public class StarfieldEffectInstrumentationTest {

    private static final int W = 360;
    private static final int H = 640;
    /** An empty pane at window x {@code paneX} over the Starfield wallpaper, read back. */
    private static Bitmap draw(float paneX) {
        StarfieldSky.Place place = new StarfieldSky.Place().set(paneX, 0f, 1f, 1f, W * 2f, H,
            0.5f, 0f, true);
        RenderEffect effect = new StarfieldEffect().effectFor(place,
            new RetroUniforms().place(W, H, paneX, 0f, 1f, 1f, 2f, 5f, 0f));
        assertNotNull("the program builds", effect);
        ImageReader reader = ImageReader.newInstance(W, H, PixelFormat.RGBA_8888, 1,
            HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE | HardwareBuffer.USAGE_GPU_COLOR_OUTPUT);
        RenderNode node = new RenderNode("glass");
        node.setPosition(0, 0, W, H);
        RecordingCanvas canvas = node.beginRecording();
        canvas.drawColor(Color.TRANSPARENT);
        node.endRecording();
        node.setRenderEffect(effect);
        HardwareRenderer renderer = new HardwareRenderer();
        try {
            renderer.setSurface(reader.getSurface());
            renderer.setContentRoot(node);
            renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw();
            try (Image image = reader.acquireNextImage()) {
                Bitmap hardware = Bitmap.wrapHardwareBuffer(image.getHardwareBuffer(), null);
                assertNotNull(hardware);
                return hardware.copy(Bitmap.Config.ARGB_8888, false);
            }
        } finally {
            renderer.destroy();
            reader.close();
        }
    }

    private static int luma(int argb) {
        return (Color.red(argb) + Color.green(argb) + Color.blue(argb)) / 3;
    }

    /**
     * The pane moved 40 px over the wallpaper: its near stars keep their places in the pane, while
     * the far and middle ones stay the wallpaper's and slide past it.
     */
    @Test
    public void theNearStarsRideWithThePane() {
        Bitmap before = draw(0f);
        Bitmap after = draw(40f);
        int kept = 0;
        int moved = 0;
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int a = luma(before.getPixel(x, y));
                int b = luma(after.getPixel(x, y));
                kept = Math.max(kept, Math.min(a, b));
                moved = Math.max(moved, Math.abs(a - b));
            }
        }
        assertTrue("a near star at the same place in both: " + kept, kept > 100);
        assertTrue("the layers behind it slid: " + moved, moved > 60);
    }
}
