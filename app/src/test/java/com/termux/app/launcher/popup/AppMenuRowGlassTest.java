package com.termux.app.launcher.popup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
public class AppMenuRowGlassTest {
    @Test
    public void joinCornersGoSquareOnGlass() {
        assertEquals(0f, AppMenuRowDrawable.glassRadius(8f, 9f), 0f);
        assertEquals(0f, AppMenuRowDrawable.glassRadius(0f, 9f), 0f);
    }

    @Test
    public void outerCornersAndPillKeepTheirRadius() {
        assertEquals(36f, AppMenuRowDrawable.glassRadius(36f, 9f), 0f);
        assertEquals(60f, AppMenuRowDrawable.glassRadius(60f, 9f), 0f);
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void theClearRowUnderACaptionStaysClearAsTheShadesGoFaint() {
        assertEquals("not a grey block", Color.WHITE, drawnOnWhite(Color.TRANSPARENT));
        assertNotEquals("a shaded row still shows", Color.WHITE, drawnOnWhite(Color.BLACK));
    }

    private static int drawnOnWhite(int shade) {
        AppMenuRowDrawable row = new AppMenuRowDrawable(shade, 0, 0f, 0f);
        row.setBounds(0, 0, 20, 20);
        row.setAlpha(80);
        Bitmap drawn = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888);
        drawn.eraseColor(Color.WHITE);
        row.draw(new Canvas(drawn));
        return drawn.getPixel(10, 10);
    }
}
