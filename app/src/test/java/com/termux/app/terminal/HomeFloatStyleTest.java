package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTerlLookStore;
import com.termux.app.look.TerlGlass;
import com.termux.app.look.TerlLookStore;
import com.termux.app.look.TerlLooks;
import com.termux.app.look.TerlSurface;

import org.junit.Test;

public class HomeFloatStyleTest {

    private static final class Base implements PaneSurfaceStyle {
        boolean glass;
        final ColorMatrix evenOut = new ColorMatrix();
        @Override public boolean isPaneGlassActive() { return glass; }
        @Nullable @Override public Bitmap paneGlassBlurFrame() { return null; }
        @NonNull @Override public Rect paneGlassBlurFrameRect() { return new Rect(); }
        @Nullable @Override public ColorFilter paneGlassFrostFilter() { return null; }
        @Override public int paneGlassTintColor() { return 0x11223344; }
        @Nullable @Override public Drawable paneGlassGrainLayer() { return null; }
        @Override public int paneGlassGrainStrength() { return 7; }
        @Override public float paneGlassCornerRadiusPx() { return 0f; }
        @Override public int paneGapDp() { return 0; }
        @Override public int paneCornerRadiusDp() { return 26; }
        @Override public boolean paneGlassCrossfade() { return true; }
        @Override public int paneGlassVeil(@NonNull Rect r, @NonNull Object key) { return 0x55; }
        @Nullable @Override public ColorMatrix paneGlassEvenOut(@NonNull Rect r, @NonNull Object key) {
            return evenOut;
        }
    }

    private static final class Source implements HomeFloatStyle.Source {
        TerlGlass.Worn windows;
        boolean wallpaper = true;
        int framesAsked;
        int corners = -1;
        @Override public int cornerDp() { return corners; }
        @Nullable @Override public TerlGlass.Worn windows() { return windows; }
        @Override public boolean wallpaperMode() { return wallpaper; }
        @Nullable @Override public Bitmap frame(int blurDp) { framesAsked++; return null; }
        @Override public boolean crossfade(int blurDp) { framesAsked++; return true; }
        @Override public int glassTint(@NonNull TerlGlass.Worn w) { return 0x7F000000; }
        @Override public int flatTint(@NonNull TerlGlass.Worn w) { return 0x3F000000; }
        @Nullable @Override public Drawable grainLayer(int percent) { return null; }
        @Override public int veil(@NonNull Rect rootRect, int tint, int opacityPercent) { return 0x99; }
        @Nullable @Override public ColorMatrix evenOut(@NonNull Rect rootRect) { return null; }
        int clearAskedAt = -1;
        @Nullable @Override public Bitmap clearFrame(int blurDp) { clearAskedAt = blurDp; return null; }
    }

    private final TerlLookStore store = new StoredTerlLookStore(new MemoryLookStore());

    private TerlGlass.Worn windows() {
        store.pick(TerlLooks.FROSTED, true);
        return TerlGlass.resolve(TerlSurface.WINDOWS, store);
    }

    @Test
    public void workspaceCornersApplyOnlyToTheFloat() {
        Base base = new Base();
        Source source = new Source();
        source.corners = 4;
        HomeFloatStyle style = new HomeFloatStyle(base, source);
        assertEquals("Terl off: the base's", 26, style.paneCornerRadiusDp());
        source.windows = windows();
        assertEquals("the float wears the windows' Corners", 4, style.paneCornerRadiusDp());
        source.corners = 0;
        assertEquals("0 is square, not unset", 0, style.paneCornerRadiusDp());
        assertEquals("Home's own style keeps its radius", 26, base.paneCornerRadiusDp());
    }

    @Test
    public void withTerlOffEveryAnswerIsTheBases() {
        Base base = new Base();
        HomeFloatStyle style = new HomeFloatStyle(base, new Source());
        assertFalse(style.isPaneGlassActive());
        base.glass = true;
        assertTrue(style.isPaneGlassActive());
        assertEquals(0x11223344, style.paneGlassTintColor());
        assertEquals(7, style.paneGlassGrainStrength());
        assertTrue(style.paneGlassCrossfade());
        assertNull(style.paneGlassBlurFrame());
        assertEquals(0x55, style.paneGlassVeil(new Rect(), new Object()));
        assertSame(base.evenOut, style.paneGlassEvenOut(new Rect(), new Object()));
    }

    @Test
    public void offTheWallpaperTheVeilAndEvenOutAreTheBasesEvenUnderTerl() {
        Base base = new Base();
        Source source = new Source();
        source.windows = windows();
        source.wallpaper = false;
        HomeFloatStyle style = new HomeFloatStyle(base, source);
        assertEquals(0x55, style.paneGlassVeil(new Rect(), new Object()));
        assertSame(base.evenOut, style.paneGlassEvenOut(new Rect(), new Object()));
        source.wallpaper = true;
        assertEquals(0x99, style.paneGlassVeil(new Rect(), new Object()));
        assertNull(style.paneGlassEvenOut(new Rect(), new Object()));
    }

    @Test
    public void underTerlOffTheWallpaperNoFrameIsAskedFor() {
        Source source = new Source();
        source.windows = windows();
        source.wallpaper = false;
        HomeFloatStyle style = new HomeFloatStyle(new Base(), source);
        assertNull(style.paneGlassBlurFrame());
        assertFalse(style.paneGlassCrossfade());
        assertEquals(0, source.framesAsked);
        source.wallpaper = true;
        style.paneGlassBlurFrame();
        assertTrue(style.paneGlassCrossfade());
        assertEquals(2, source.framesAsked);
    }

    @Test
    public void underTerlOnTheWallpaperAFloatWearsGlassWhateverTheTerminalDoes() {
        Base base = new Base();
        Source source = new Source();
        source.windows = windows();
        HomeFloatStyle style = new HomeFloatStyle(base, source);
        assertFalse(base.glass);
        // The pane's fill, rim and corners follow this answer, not the terminal's.
        assertTrue(PaneGlass.isActive(style));
        source.wallpaper = false;
        assertFalse(PaneGlass.isActive(style));
    }

    @Test
    public void atBlurZeroAFloatTakesAWindowsFlatGroundAndAboveItTheGlassMix() {
        Base base = new Base();
        Source source = new Source();
        HomeFloatStyle style = new HomeFloatStyle(base, source);
        store.pick(TerlLooks.SOLID, true);
        source.windows = TerlGlass.resolve(TerlSurface.WINDOWS, store);
        assertEquals(0, source.windows.blurDp);
        assertEquals(0x3F000000, style.paneGlassTintColor());
        assertEquals(0x99, style.paneGlassVeil(new Rect(), new Object()));
        store.pick(TerlLooks.FROSTED, true);
        source.windows = TerlGlass.resolve(TerlSurface.WINDOWS, store);
        assertTrue(source.windows.blurDp > 0);
        assertEquals(0x7F000000, style.paneGlassTintColor());
    }

    /** Under Terl a float's bent edge shows the clearer frame for the Windows Blur, not the terminal's. */
    @Test
    public void underTerlTheClearFrameIsAskedAtTheWindowsBlur() {
        Base base = new Base();
        Source source = new Source();
        HomeFloatStyle style = new HomeFloatStyle(base, source);
        style.paneGlassClearFrame();
        assertEquals("Terl off: the base answers, the source is not asked", -1, source.clearAskedAt);
        source.windows = windows();
        style.paneGlassClearFrame();
        assertEquals(HomeFloatGlass.blurDp(source.windows, 0), source.clearAskedAt);
        source.clearAskedAt = -1;
        source.wallpaper = false;
        assertNull("off the wallpaper no frame", style.paneGlassClearFrame());
        assertEquals("and none asked for", -1, source.clearAskedAt);
    }
}
