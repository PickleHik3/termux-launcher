package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * A Look that wears no blur (Prism) still dresses the drawer in glass: the card, the search field
 * and the section switch show the wallpaper itself with the Look's light, as the dock does, and
 * never drop to the solid fallback (pong, 2026-12-17).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DrawerClearGlassTest {

    private FakeChromeSurfaces surfaces;
    private ChromeRenderer chrome;
    private FrameLayout root;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        root = new FrameLayout(activity);
        activity.setContentView(root);
        surfaces = new FakeChromeSurfaces(activity);
        surfaces.views.put(R.id.activity_termux_root_view, root);
        // Prism: the drawer's sheet look wears 0 dp of blur.
        surfaces.dockBlurRadiusDp = 0;
        chrome = new ChromeRenderer(surfaces, null);
    }

    @Test
    public void theDrawerCardWearsGlassUnderALookWithNoBlur() {
        ImageView frost = new ImageView(root.getContext());
        frost.setVisibility(View.GONE);
        root.addView(frost, new FrameLayout.LayoutParams(100, 200));
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertTrue(chrome.frost().applyAppDrawer(frost));
        assertEquals(View.VISIBLE, frost.getVisibility());
    }

    @Test
    public void theSearchFieldAndSwitchWearGlassUnderALookWithNoBlur() {
        DrawerCardGlassStyle style = cardStyle(true);
        style.setWanted(true);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertNotNull("a glass frame, not the solid fallback", style.paneGlassBlurFrame());
        assertTrue(style.isPaneGlassActive());
    }

    /**
     * A radius of 0 also means the wallpaper is the ROM's default picture nobody chose: there the
     * drawer keeps its plain tint and never shows that picture sharp.
     */
    @Test
    public void theDrawerCardWearsNoGlassOverAWallpaperItMayNotRead() {
        surfaces.wallpaperSampleable = false;
        ImageView frost = new ImageView(root.getContext());
        root.addView(frost, new FrameLayout.LayoutParams(100, 200));
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertFalse(chrome.frost().applyAppDrawer(frost));
    }

    @Test
    public void theSearchFieldAndSwitchWearNoGlassOverAWallpaperTheyMayNotRead() {
        DrawerCardGlassStyle style = cardStyle(false);
        style.setWanted(true);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertNull(style.paneGlassBlurFrame());
        assertFalse(style.isPaneGlassActive());
    }

    private DrawerCardGlassStyle cardStyle(boolean sampleable) {
        return new DrawerCardGlassStyle(root.getContext(), chrome,
            new DrawerCardGlassStyle.Host() {
                @Nullable @Override public TermuxAppSharedPreferences preferences() { return null; }
                @Override public View wallpaperFrame() { return root; }
                @Override public boolean wallpaperPassthrough() { return true; }
                @Override public int cardBlurDp() { return 0; }
                @Override public boolean wallpaperSampleable() { return sampleable; }
                @Override public int glassBaseColor() { return 0xFF202020; }
                @Nullable @Override public GlassRefraction.Look refraction() { return null; }
                @Nullable @Override public WallpaperParallax parallax() { return null; }
            });
    }
}
