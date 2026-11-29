package com.termux.app.launcher.widget.builtin;

import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Build;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * The Clock widget's view and the drawer it hosts (which the wallpaper clock draws through) paint
 * the same pixels for every face, so the two cannot drift.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class ClockFaceDrawerParityTest {

    private static final ZonedDateTime NOW =
        ZonedDateTime.of(2026, 11, 29, 21, 47, 13, 0, ZoneId.of("UTC"));

    @Test
    public void theViewAndTheDrawerPaintTheSamePixelsForEveryFace() {
        Context context = RuntimeEnvironment.getApplication();
        BuiltinWidgetStyle style = BuiltinWidgetStyle.resolve(context,
            BuiltinWidgetStyle.Numerals.SANS, false, null);
        int w = 420, h = 180;
        for (ClockFace face : ClockFace.values()) {
            for (boolean is24 : new boolean[] {true, false}) {
                ClockFaceView view = new ClockFaceView(context, style);
                view.setSpan(BuiltinWidgetSpan.TWO_BY_ONE);
                view.configure(face, false, false, is24, false, true, NOW);
                view.setTileHost(ClockTiles.Dress.OWN, -1f, 12f);
                view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
                view.layout(0, 0, w, h);
                Bitmap fromView = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                fromView.eraseColor(Color.TRANSPARENT);
                view.draw(new Canvas(fromView));

                ClockFaceDrawer drawer = new ClockFaceDrawer(context, style);
                drawer.setSpan(BuiltinWidgetSpan.TWO_BY_ONE);
                drawer.configure(face, false, false, is24, false, true, NOW);
                drawer.setTilesOwnGround(12f);
                drawer.sizeChanged(w, h);
                Bitmap fromDrawer = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                fromDrawer.eraseColor(Color.TRANSPARENT);
                drawer.draw(new Canvas(fromDrawer), w, h, 0L);

                String label = face + (is24 ? " 24h" : " 12h");
                assertTrue(label + " draws something", inked(fromDrawer));
                assertTrue(label + " the view and the drawer match", fromView.sameAs(fromDrawer));
            }
        }
    }

    private static boolean inked(Bitmap bitmap) {
        for (int y = 0; y < bitmap.getHeight(); y += 3) {
            for (int x = 0; x < bitmap.getWidth(); x += 3) {
                if (Color.alpha(bitmap.getPixel(x, y)) != 0) return true;
            }
        }
        return false;
    }
}
