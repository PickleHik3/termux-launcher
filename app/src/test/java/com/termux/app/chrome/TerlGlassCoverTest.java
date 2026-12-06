package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** A floored sheet's interior never depends on what lies beneath it (edit cards over widgets). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TerlGlassCoverTest {

    private static final int SURFACE = 0xFF202428;

    private static int centre(Drawable d, int underlay) {
        Bitmap b = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(underlay);
        d.setBounds(0, 0, 20, 20);
        d.draw(c);
        return b.getPixel(10, 10);
    }

    /** The sheet's material: a 94% tint, as {@code TerlGlass.coverOpacityPercent} floors it. */
    private static Drawable material(Drawable frame) {
        Drawable tint = new ColorDrawable(Color.argb(240, 40, 44, 50));
        return new LayerDrawable(frame == null ? new Drawable[] {tint} : new Drawable[] {frame, tint});
    }

    @Test
    public void coverPixelsDoNotDependOnUnderlyingWidget() {
        Bitmap clear = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
        clear.eraseColor(Color.TRANSPARENT);
        Drawable[] glasses = {
            OpaqueBacking.under(SURFACE, material(new BitmapDrawable(clear))),
            OpaqueBacking.under(SURFACE, material(null)),
        };
        for (Drawable glass : glasses) {
            assertEquals(centre(glass, Color.BLACK), centre(glass, Color.WHITE));
        }
    }

    @Test
    public void anOpaqueFrameStaysTheTintsGround() {
        Bitmap wall = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
        wall.eraseColor(0xFFC03030);
        assertEquals(centre(material(new BitmapDrawable(wall)), Color.BLACK),
            centre(OpaqueBacking.under(SURFACE, material(new BitmapDrawable(wall))), Color.BLACK));
    }
}
