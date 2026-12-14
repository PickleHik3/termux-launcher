package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Matrix;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.HardwareRenderer;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.hardware.HardwareBuffer;
import android.media.Image;
import android.media.ImageReader;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * The Starfield pane look drawn by the device: over the Starfield wallpaper the wallpaper's own
 * near star, blurred into the frame the slab samples, does not show inside the pane once the slab
 * draws that frame through {@link StarlessFrame}, while the pane's near glint rides with the pane
 * (spec decision 8).
 */
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 33)
public class StarfieldEffectInstrumentationTest {

    private static final int W = 360;
    private static final int H = 640;
    private static final float SKY = 0.04f;
    private static final float STAR_X = 180f;
    private static final float STAR_Y = 320f;

    /** The glass as the pane samples it: the night sky, with or without a blurred wallpaper star. */
    private static Bitmap glass(boolean star) {
        Bitmap bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Color.rgb(SKY, SKY, SKY * 1.5f));
        if (star) {
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setShader(new RadialGradient(STAR_X, STAR_Y, 12f, 0x80FFFFFF, 0x00FFFFFF,
                Shader.TileMode.CLAMP));
            canvas.drawCircle(STAR_X, STAR_Y, 12f, paint);
        }
        return bitmap;
    }

    /** {@code glass} drawn through the pane look at window x {@code paneX}, read back. */
    private static Bitmap draw(Bitmap glass, float paneX, boolean oneSky) {
        StarfieldSky.Place place = new StarfieldSky.Place().set(paneX, 0f, 1f, 1f, W * 2f, H,
            0.5f, 0f, oneSky);
        RenderEffect effect = new StarfieldEffect().effectFor(place);
        assertNotNull("the program builds", effect);
        ImageReader reader = ImageReader.newInstance(W, H, PixelFormat.RGBA_8888, 1,
            HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE | HardwareBuffer.USAGE_GPU_COLOR_OUTPUT);
        RenderNode node = new RenderNode("glass");
        node.setPosition(0, 0, W, H);
        RecordingCanvas canvas = node.beginRecording();
        if (oneSky) {
            // As the slab draws its frame plain under the one sky: through the starless program.
            Paint starless = new StarlessFrame().paint(
                new BitmapShader(glass, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP),
                glass.getWidth(), glass.getHeight(), new Matrix(),
                StarfieldSky.ringInFrame(H, H, H), StarfieldSky.smoothInFrame(H, H), new Paint());
            assertNotNull("the starless program builds", starless);
            canvas.drawRect(0f, 0f, W, H, starless);
        } else {
            canvas.drawBitmap(glass, 0f, 0f, null);
        }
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

    /** The brightest pixel of {@code b}, as {x, y}. */
    private static int[] brightest(Bitmap b) {
        int[] at = new int[2];
        int best = -1;
        for (int y = 0; y < b.getHeight(); y++) {
            for (int x = 0; x < b.getWidth(); x++) {
                int l = luma(b.getPixel(x, y));
                if (l > best) {
                    best = l;
                    at[0] = x;
                    at[1] = y;
                }
            }
        }
        return at;
    }

    @Test
    public void oneSkyReplacesWallpaperNearLayer() {
        Bitmap withStar = draw(glass(true), 0f, true);
        Bitmap without = draw(glass(false), 0f, true);
        int x = Math.round(STAR_X);
        int y = Math.round(STAR_Y);
        // The raw blob is half white at its centre; inside the pane only a grain's worth is left.
        assertTrue("the wallpaper's near star is taken off the glass: "
                + luma(withStar.getPixel(x, y)) + " vs " + luma(without.getPixel(x, y)),
            Math.abs(luma(withStar.getPixel(x, y)) - luma(without.getPixel(x, y))) <= 12);

        // The pane moved 40 px: its own near glint, the brightest, keeps its place in the pane.
        int[] before = brightest(without);
        int[] after = brightest(draw(glass(false), 40f, true));
        assertEquals("the glint rides with the pane (x)", before[0], after[0]);
        assertEquals("the glint rides with the pane (y)", before[1], after[1]);
    }
}
