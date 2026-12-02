package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Build;
import android.view.View;

import com.termux.app.chrome.ChromeShade;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.GraphicsMode;

/** The search pick is a flat plate with no outline; the capsule has no focus ring. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AppDrawerPlateDrawTest {

    @After public void resetChrome() {
        ChromeShade.clear();
    }

    @Test public void beadIsOneFlatFillWithNoStroke() {
        AppDrawerGlassBeadDrawable bead = new AppDrawerGlassBeadDrawable(2f);
        bead.setInner(10, 10, 90, 70, 0f);
        Bitmap bitmap = Bitmap.createBitmap(100, 80, Bitmap.Config.ARGB_8888);
        bead.draw(new Canvas(bitmap));
        int centre = bitmap.getPixel(50, 40);
        assertTrue("the plate is visible", Color.alpha(centre) >= 0x26);
        // Edge pixels equal the middle: no lit edge, no shadow.
        assertEquals(centre, bitmap.getPixel(10, 10));
        assertEquals(centre, bitmap.getPixel(50, 10));
        assertEquals(centre, bitmap.getPixel(50, 69));
        assertEquals(centre, bitmap.getPixel(89, 40));
        assertEquals(0, Color.alpha(bitmap.getPixel(5, 40)));
    }

    @Test public void capsuleEdgeIsTheSameFocusedOrNot() {
        AppDrawerSearchPillView pill = new AppDrawerSearchPillView(
            RuntimeEnvironment.getApplication());
        pill.setCapsule(true, 0f, false);
        pill.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(56, View.MeasureSpec.EXACTLY));
        pill.layout(0, 0, 360, 56);
        Bitmap plain = Bitmap.createBitmap(360, 56, Bitmap.Config.ARGB_8888);
        pill.setFieldFocused(false);
        pill.draw(new Canvas(plain));
        Bitmap focused = Bitmap.createBitmap(360, 56, Bitmap.Config.ARGB_8888);
        pill.setFieldFocused(true);
        pill.draw(new Canvas(focused));
        for (int x = 0; x < 360; x++) {
            for (int y : new int[] {0, 1, 2, 53, 54, 55}) {
                assertEquals("(" + x + "," + y + ")", plain.getPixel(x, y), focused.getPixel(x, y));
            }
        }
    }
}
