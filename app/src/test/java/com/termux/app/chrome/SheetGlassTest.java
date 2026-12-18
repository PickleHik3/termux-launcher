package com.termux.app.chrome;

import com.termux.shared.termux.settings.preferences.FrostStops;
import com.termux.shared.termux.settings.preferences.LookGrid;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * The sheets (drawer, folders, menus, command palette, notices) wear Global's glass with one
 * floor on opacity; the Home float wears Global's as it is (ADR 0031).
 */
public class SheetGlassTest {

    private static LookGrid global(int opacity) {
        LookGrid grid = new LookGrid(new LookGrid.MemoryStore());
        grid.write(LookGrid.Property.FROST, null, FrostStops.MIST);
        grid.write(LookGrid.Property.OPACITY, null, opacity);
        grid.write(LookGrid.Property.TINT, null, 15);
        return grid;
    }

    /** #498: Trmx's glass wears its Blur stop's grain, whatever grain Global's v1 slot keeps. */
    @Test
    public void trmxGlassCarriesItsBlurStopsGrain() {
        ElementGlass global = SheetGlass.global(global(70));
        for (int blur : new int[] {0, 5, 12, 25, 36}) {
            GlassStack.Spec spec = SheetGlass.trmxSpec(global, 24f, null, blur, 60, true);
            assertEquals(blur, spec.blurRadiusDp);
            assertEquals(com.termux.app.look.TrmxBlurStops.grainPercent(blur), spec.grainPercent);
        }
        assertEquals(0, SheetGlass.trmxSpec(global, 24f, null, 0, 60, true).grainPercent);
    }

    @Test
    public void theFloorIsOneProvisionalSixtyPercent() {
        assertEquals(60, SheetGlass.OPACITY_FLOOR_PERCENT);
    }

    @Test
    public void globalBelowTheFloor_aSheetIsAtTheFloor() {
        assertEquals(SheetGlass.OPACITY_FLOOR_PERCENT, SheetGlass.of(global(2)).opacityPercent);
        assertEquals(SheetGlass.OPACITY_FLOOR_PERCENT, SheetGlass.of(global(0)).opacityPercent);
        assertEquals(SheetGlass.OPACITY_FLOOR_PERCENT, SheetGlass.opacityPercent(10));
        assertEquals(0.6f, SheetGlass.of(global(2)).tintAlpha(), 1e-6f);
    }

    @Test
    public void globalAboveTheFloor_aSheetMatchesGlobalExactly() {
        for (int opacity : new int[] {60, 61, 85, 100}) {
            ElementGlass global = SheetGlass.global(global(opacity));
            ElementGlass sheet = SheetGlass.of(global(opacity));
            assertEquals(opacity, sheet.opacityPercent);
            assertEquals(global.blurDp, sheet.blurDp);
            assertEquals(global.grainPercent, sheet.grainPercent);
            assertEquals(global.tintPercent, sheet.tintPercent);
            assertEquals(global.cornersDp, sheet.cornersDp);
        }
    }

    @Test
    public void onlyOpacityHasAFloor() {
        ElementGlass global = SheetGlass.global(global(2));
        ElementGlass sheet = SheetGlass.of(global(2));
        assertEquals(global.blurDp, sheet.blurDp);
        assertEquals(global.grainPercent, sheet.grainPercent);
        assertEquals(global.tintPercent, sheet.tintPercent);
        assertEquals(global.cornersDp, sheet.cornersDp);
    }

    @Test
    public void theHomeFloatWearsGlobalAsItIs_belowTheFloorIncluded() {
        assertEquals(2, SheetGlass.global(global(2)).opacityPercent);
        assertEquals(0, SheetGlass.global(global(0)).opacityPercent);
        assertEquals(90, SheetGlass.global(global(90)).opacityPercent);
    }

    @Test
    public void aStoredSheetsCellIsNeverRead() {
        LookGrid grid = global(70);
        grid.write(LookGrid.Property.OPACITY, LookGrid.Element.SHEETS, 5);
        grid.write(LookGrid.Property.CORNERS, LookGrid.Element.SHEETS, 33);
        grid.write(LookGrid.Property.GRAIN, LookGrid.Element.SHEETS, 77);
        ElementGlass global = SheetGlass.global(grid);
        ElementGlass sheet = SheetGlass.of(grid);
        assertEquals(70, sheet.opacityPercent);
        assertEquals(global.cornersDp, sheet.cornersDp);
        assertEquals(global.grainPercent, sheet.grainPercent);
        assertSame(global, global.withOpacityFloor(70));
    }

    /** No production code reads the sheets' look from the grid or the surface slots. */
    @Test
    public void noSourceReadsTheSheetsStoredLook() throws IOException {
        Path root = Paths.get(System.getProperty("user.dir"));
        Path app = root.resolve("src/main/java");
        if (!Files.isDirectory(app)) app = root.resolve("app/src/main/java");
        try (Stream<Path> files = Files.walk(app)) {
            for (Path file : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".java"))::iterator) {
                String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                assertFalse(file + " reads the sheets' look cell", text.contains("Element.SHEETS"));
                assertFalse(file + " reads the SHEETS slot's values",
                    text.contains("SurfaceSlot.SHEETS, SurfaceProperty")
                        || text.contains("SurfaceSlot.SHEETS, TermuxAppSharedPreferences"));
            }
        }
    }

    /**
     * ADR 0031 section 2: a Trmx sheet wears the sheets' floor, as v1's do. It records what is
     * beneath it and blurs it (TrmxGlassWear), so the opaque floor of rounds 3 to 5 is gone.
     */
    @Test
    public void aTrmxSheetWearsTheSheetsFloorNotAnOpaqueOne() {
        assertEquals(SheetGlass.OPACITY_FLOOR_PERCENT, SheetGlass.trmxSheetOpacityPercent(15));
        assertEquals(SheetGlass.OPACITY_FLOOR_PERCENT, SheetGlass.trmxSheetOpacityPercent(0));
        assertEquals("the Look's own above the floor", 90, SheetGlass.trmxSheetOpacityPercent(90));
        assertTrue("a floor set in code, not opaque", SheetGlass.OPACITY_FLOOR_PERCENT < 100);
        assertTrue("so a Trmx sheet samples what is beneath it",
            SheetGlass.samplesBackdrop(12, SheetGlass.trmxSheetOpacityPercent(15)));
    }

    /** Live is asked whenever the tint lets anything through, at any Blur, as the widgets' glass. */
    @Test
    public void aGlassAsksForLiveAtAnyBlurUnlessItCovers() {
        assertTrue("Prism: no Blur, no Opacity", SheetGlass.asksLive(0));
        assertTrue(SheetGlass.asksLive(99));
        assertFalse("an opaque glass shows nothing beneath", SheetGlass.asksLive(100));
    }

    /**
     * With no Live picture granted, Prism's bar and keyboard glass (no Blur, no Opacity) stand on
     * the stored frame, which at 0 dp is the wallpaper itself: without it they drew only a rim.
     */
    @Test
    public void aGlassWithNoBlurStandsOnTheWallpaperItself() {
        assertTrue("Prism: no Blur, no Opacity", SheetGlass.samplesBackdrop(0, 0));
        assertTrue(SheetGlass.samplesBackdrop(0, 99));
        assertFalse("an opaque glass shows nothing beneath", SheetGlass.samplesBackdrop(0, 100));
        assertFalse(SheetGlass.samplesBackdrop(12, 100));
    }

    /**
     * Every surface wears the widget cards' glass at any Blur (the developer, 2026-12-13): the bar
     * asks Live by {@link SheetGlass#asksLive}, not the stored frame's test, and every Live
     * picture, a pane's included, is bent through the program.
     */
    @Test
    public void everyLiveGlassAsksAtAnyBlurAndBends() throws Exception {
        java.io.File file = new java.io.File("src/main/java/com/termux/app/TermuxActivity.java");
        if (!file.isFile()) file = new java.io.File("app/src/main/java/com/termux/app/TermuxActivity.java");
        String text = new String(java.nio.file.Files.readAllBytes(file.toPath()),
            java.nio.charset.StandardCharsets.UTF_8);
        java.io.File host = new java.io.File("src/main/java/com/termux/app/chrome/ChromeGlassHost.java");
        if (!host.isFile()) host = new java.io.File("app/src/main/java/com/termux/app/chrome/ChromeGlassHost.java");
        String chrome = new String(java.nio.file.Files.readAllBytes(host.toPath()),
            java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(chrome.contains("boolean samples = SheetGlass.asksLive(opacityPercent);"));
        assertTrue(text.contains("paneGlassSpec(radiusPx, blurDp, tintPercent, true), density, live, true);"));
        assertTrue(chrome.contains("return TrmxGlassWear.overLive(glass, spec, density, live, true);"));
    }
}
