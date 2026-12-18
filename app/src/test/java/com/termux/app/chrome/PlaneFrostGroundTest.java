package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import com.termux.R;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * A plane's or sheet's stored frost (the drawer, the command palette, the terminal sheet, the
 * sheets off the dock) is the raw wallpaper: the page's ground is laid over it, so the plane darkens with the Wallpaper tint like
 * the page around it (Live blur off; pong 2026-12-16).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PlaneFrostGroundTest {

    private static final int TINT = 0x66000000;

    private ChromeRenderer chrome;
    private FrameLayout root;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        root = new FrameLayout(activity);
        activity.setContentView(root);
        FakeChromeSurfaces surfaces = new FakeChromeSurfaces(activity);
        surfaces.views.put(R.id.activity_termux_root_view, root);
        chrome = new ChromeRenderer(surfaces, null);
        GroundStripView strip = new GroundStripView(activity);
        strip.setId(R.id.ground_strip);
        root.addView(strip, new FrameLayout.LayoutParams(100, 200));
        strip.setGrounds(new int[] {TINT}, 1, 0);
        strip.setPosition(0, 100f, 0f);
    }

    private ImageView frost() {
        ImageView frost = new ImageView(root.getContext());
        frost.setVisibility(View.GONE);
        root.addView(frost, new FrameLayout.LayoutParams(100, 200));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        return frost;
    }

    /** The alpha the frost's overlay lays at its middle, its own picture left out. */
    private static int overlayAlphaAt(ImageView frost) {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals("laid out", 100, frost.getWidth());
        frost.setImageDrawable(null);
        Bitmap drawn = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
        frost.draw(new Canvas(drawn));
        return drawn.getPixel(50, 100) >>> 24;
    }

    @Test
    public void theDrawersFrostWearsTheGround() {
        ImageView frost = frost();
        assertTrue(chrome.frost().applyAppDrawer(frost));
        assertEquals(TINT >>> 24, overlayAlphaAt(frost));
        // Dressed again, it keeps the one ground: the tint is not laid twice.
        assertTrue(chrome.frost().applyAppDrawer(frost));
        assertEquals(TINT >>> 24, overlayAlphaAt(frost));
    }

    @Test
    public void thePalettesFrostWearsTheGround() {
        ImageView frost = frost();
        assertTrue(chrome.frost().applyCommandPalette(frost));
        assertEquals(TINT >>> 24, overlayAlphaAt(frost));
    }

    @Test
    public void thePalettesTrmxFrostWearsTheGround() {
        ImageView frost = frost();
        assertTrue(chrome.frost().applyCommandPalette(frost, 12));
        assertEquals(TINT >>> 24, overlayAlphaAt(frost));
    }

    @Test
    public void theTerminalSheetsFrostWearsTheGround() {
        ImageView frost = frost();
        assertTrue(chrome.frost().applyTerminalSheet(frost));
        assertEquals(TINT >>> 24, overlayAlphaAt(frost));
    }

    @Test
    public void theOffDockPlanksFrostWearsTheGround() {
        ImageView frost = frost();
        assertTrue(chrome.frost().applyOffDockSheet(frost,
            SurfaceDirtyLedger.FrostRect.OFF_DOCK_PLANK, 20f));
        assertEquals(TINT >>> 24, overlayAlphaAt(frost));
    }
}
