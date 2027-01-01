package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Color;
import android.graphics.Rect;

import androidx.annotation.NonNull;

import com.termux.app.chrome.SheetLook;
import com.termux.app.glass.GlassService;
import com.termux.app.glass.WindowSpot;
import com.termux.app.look.TrmxGlass;
import com.termux.app.look.Wearer;
import com.termux.app.window.FramePipeline;
import com.termux.view.ContrastFloor;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The Assistant's page wears the ground a terminal's window wears ({@link WindowGround}). */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class WindowGroundTest {

    private static final int DARK = 0xFF101418, PALE = 0xFFE3E2E6;
    private static final WindowSpot SPOT = new WindowSpot(new Rect(0, 0, 1080, 1800), WindowSpot.ASSISTANT, 0);
    private final TrmxGlass.Worn windows = SheetLook.trmxLook(null).wear(Wearer.TILED_WINDOW);

    /** What a window over {@code wallpaper} answers, the floor lifting all the way in the dark theme. */
    private static GlassService over(int wallpaper, boolean heldPale) {
        return over(wallpaper, heldPale, -1);
    }

    /** The same through windows that are nearly clear. */
    private static GlassService clearOver(int wallpaper) {
        return over(wallpaper, false, 20);
    }

    private static GlassService over(int wallpaper, boolean heldPale, int fixedAlpha) {
        GlassService glass = new GlassService(new FramePipeline());
        glass.setInkEngine(new GlassService.InkEngine() {
            @Override public int ink(@NonNull Rect rect, float opacity, int tintRgb, boolean overGround, int themeInk) { return themeInk; }
            @Override public int face(@NonNull Rect rect, float opacity, int tintRgb) { return 0; }
            @Override public int paneGroundAlpha(@NonNull WindowSpot spot, int lookAlpha, int ground, int foreground) {
                return fixedAlpha >= 0 ? fixedAlpha : PaneInkFloor.groundAlpha(heldPale, lookAlpha, wallpaper, ground, foreground);
            }
            @Override public int behindPane(@NonNull WindowSpot spot, int foreground) { return wallpaper; }
            @Override public int generation() { return 0; }
        });
        return glass;
    }

    private WindowGround at(GlassService glass, int background, int foreground, int surface, int onSurface) {
        return WindowGround.at(SPOT, glass, new PaneGroundTint(() -> null, (hue, amount, on) -> on), windows, 4.5d, false, background, foreground,
            surface, onSurface);
    }

    /** Nearly clear windows in the light theme over a dark wallpaper: a terminal's text turns pale there, and the page's side with it. */
    @Test
    public void onAClearWindowTheWallpaperPicksTheSide() {
        assertTrue(at(clearOver(0xFF1A1C22), 0xFFFDF6E3, 0xFF073642, 0xFFF8F9FF, 0xFF191C20).pale);
        assertFalse(at(clearOver(0xFFE8E4DA), 0xFFFDF6E3, 0xFF073642, 0xFFF8F9FF, 0xFF191C20).pale);
        assertFalse("a dark scheme's, where its pale text would not read", at(clearOver(0xFFF3EEE6), DARK, PALE, 0xFFF8F9FF, 0xFF191C20).pale);
    }

    @Test
    public void itIsTheTerminalsBackgroundAtTheWindowsOpacity() {
        WindowGround ground = at(over(0xFF202020, true), DARK, PALE, DARK, PALE);
        assertEquals(PaneLook.glassAlpha(windows.opacityPercent), Color.alpha(ground.colour));
        assertEquals(DARK & 0xFFFFFF, ground.colour & 0xFFFFFF);
        assertEquals(ContrastFloor.composite(ground.colour, 0xFF202020), ground.face);
        assertTrue(ground.pale);
    }

    @Test
    public void aBrightWallpaperThickensItAsItDoesAWindow() {
        int look = PaneLook.glassAlpha(windows.opacityPercent);
        WindowGround ground = at(over(0xFFF3EEE6, true), DARK, PALE, DARK, PALE);
        assertEquals(PaneInkFloor.groundAlpha(true, look, 0xFFF3EEE6, DARK, PALE), Color.alpha(ground.colour));
        assertTrue(Color.alpha(ground.colour) > look);
        assertTrue(ContrastFloor.contrast(PALE, ground.face) >= 4.4d);
    }

    @Test
    public void withNoWallpaperItIsWhole() {
        WindowGround ground = at(over(Color.TRANSPARENT, true), DARK, PALE, DARK, PALE);
        assertEquals(DARK, ground.colour);
        assertEquals(DARK, ground.face);
    }

    /** A light terminal scheme: dark words in the light theme; in the dark one the page keeps the theme's own colours. */
    @Test
    public void aLightSchemeIsFollowedInTheLightThemeOnly() {
        WindowGround light = at(over(0xFF808080, false), 0xFFFDF6E3, 0xFF073642, 0xFFF8F9FF, 0xFF191C20);
        assertFalse(light.pale);
        assertEquals(0xFDF6E3, light.colour & 0xFFFFFF);
        WindowGround dark = at(over(0xFF808080, false), 0xFFFDF6E3, 0xFF073642, DARK, PALE);
        assertTrue(dark.pale);
        assertEquals(DARK & 0xFFFFFF, dark.colour & 0xFFFFFF);
    }
}
