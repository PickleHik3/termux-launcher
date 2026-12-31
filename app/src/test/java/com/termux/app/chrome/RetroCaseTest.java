package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import androidx.core.graphics.ColorUtils;

import com.termux.app.terminal.PaneRetroStyle;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** What each screen effect makes the chrome of: that every effect has a case, and that what is printed on it reads. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class RetroCaseTest {

    private static final int[] PRIMARIES = {0xFFD0BCFF, 0xFF6750A4, 0xFF9ECAFF, 0xFF00639B, 0xFF386A20, 0xFFB3261E,
        0xFFFFD54F, 0xFF000000};
    private static final RetroCase.Finish[] CONTROLS = {RetroCase.Finish.GRAPHITE, RetroCase.Finish.INK,
        RetroCase.Finish.STONE};

    @Test
    public void onlyACrtTakesTheControlStyle() {
        for (RetroCase.Finish controls : CONTROLS) {
            assertNull(RetroCase.of(PaneRetroStyle.NONE, controls, 0));
            assertEquals(RetroCase.Finish.TFT, RetroCase.of(PaneRetroStyle.TFT, controls, 0).finish);
            assertEquals(RetroCase.Finish.STARFIELD, RetroCase.of(PaneRetroStyle.STARFIELD, controls, 0).finish);
            for (PaneRetroStyle style : PaneRetroStyle.values())
                if (style.usesCrt()) assertEquals(style.name(), controls, RetroCase.of(style, controls, 0).finish);
        }
    }

    /** The panes are the screens the style goes with: they look the same under each. */
    @Test
    public void theControlStyleLeavesThePanesCabinetsAsTheyAre() {
        RetroCase graphite = RetroCase.of(PaneRetroStyle.CRT_GREEN, RetroCase.Finish.GRAPHITE, 0);
        for (RetroCase.Finish controls : CONTROLS)
            assertEquals(controls.name(), graphite, RetroCase.of(PaneRetroStyle.CRT_GREEN, controls, 0).frame);
        assertNull("glass", RetroCase.of(PaneRetroStyle.TFT, RetroCase.Finish.INK, 0).frame);
    }

    @Test
    public void whatIsPrintedOnItReadsInEveryStyleAndColour() {
        for (PaneRetroStyle style : PaneRetroStyle.values()) {
            if (style == PaneRetroStyle.NONE) continue;
            for (RetroCase.Finish controls : CONTROLS) {
                for (int primary : PRIMARIES) {
                    RetroCase worn = RetroCase.of(style, controls, primary);
                    String at = style + " in " + worn.finish + " with " + Integer.toHexString(primary);
                    int cap = on(faded(worn.key, worn.keySolid), worn.bed);
                    int function = on(faded(worn.functionKey, worn.keySolid), worn.bed);
                    reads(at + ", the slab", worn.ink, worn.bed, 4.5);
                    reads(at + ", quiet print on the slab", worn.dim, worn.bed, 3.5);
                    reads(at + ", a letter key", worn.letter, cap, 4.5);
                    reads(at + ", a corner of one", worn.dim, cap, 4.5);
                    reads(at + ", a key that types no letter", worn.functionInk, function, 4.5);
                    reads(at + ", Enter", worn.enterInk, worn.enter, 4.5);
                    reads(at + ", Enter's far end", worn.enterInk, worn.finish == RetroCase.Finish.STARFIELD
                        ? worn.litTo : worn.enter, 4.5);
                    reads(at + ", a tool", worn.toolInk, worn.tool == 0 ? worn.bed : worn.tool, 4.5);
                    reads(at + ", a tool that is on", worn.toolLitInk, litTool(worn), 4.3);
                    reads(at + ", the workspace in front", worn.markInk, on(worn.mark, worn.bed), 4.5);
                    reads(at + ", the tab in front", worn.frontTabInk(), on(worn.frontTab(), worn.bed), 4.5);
                    assertNotEquals(at + ", the tab in front shows", worn.bed, on(worn.frontTab(), worn.bed));
                    reads(at + ", a reading", worn.displayInk, worn.display == 0 ? worn.bed : worn.display, 4.5);
                    reads(at + ", the search", worn.entry == 0 || !worn.light ? worn.ink : worn.enterInk,
                        worn.entry == 0 ? worn.bed : on(worn.entry, worn.bed), 4.5);
                }
            }
        }
    }

    private static final int DARK_BLUE = 0xFF0C2747;
    private static final int[] GROUNDS = {0xFF000000, DARK_BLUE, 0xFF633823, 0xFF6B6B6B, 0xFF808080, 0xFFB98A60, 0xFFE8BEAB,
        0xFFFFFFFF};

    /** Whatever shows through it, print on the slab reads: as asked, printed the other way, or held more solid. */
    @Test
    public void whatIsPrintedOnAThinSlabReadsOverEveryGround() {
        for (RetroCase worn : everyFinish()) {
            for (int dock : GROUNDS) {
                for (int top : GROUNDS) {
                    for (int asked = 0; asked < 100; asked += 15) {
                        RetroCase.Through let = worn.through(asked, 4.5, dock, top);
                        String at = worn.finish + " at " + asked + " over " + Integer.toHexString(dock) + ", "
                            + Integer.toHexString(top);
                        assertTrue(at + " is never thinner than asked", let.percent >= asked);
                        for (int ground : new int[] {dock, top}) {
                            int slab = on(faded(let.worn.bed, RetroCase.slab(let.percent)), ground);
                            reads(at, let.worn.ink, slab, 4.4);
                        }
                    }
                }
            }
        }
    }

    /** Pale print needs no help over a dark wallpaper: the slab is as see-through as it is asked to be. */
    @Test
    public void overADarkWallpaperEveryStyleIsAsSeeThroughAsAsked() {
        for (RetroCase worn : everyFinish())
            for (int asked : new int[] {0, 30, 60, 100})
                assertEquals(worn.finish + " at " + asked, asked, worn.through(asked, 4.5, DARK_BLUE, DARK_BLUE).percent);
    }

    @Test
    public void stoneTurnsItsPrintPaleOverADarkWallpaperAndOnlyThere() {
        RetroCase stone = RetroCase.of(PaneRetroStyle.CRT_GREEN, RetroCase.Finish.STONE, 0);
        assertEquals("whole, it is the one picked", stone, stone.through(100, 4.5, DARK_BLUE).worn);
        assertEquals("over a pale one its dark print reads", stone, stone.through(0, 4.5, 0xFFE8BEAB).worn);
        assertEquals("nothing read", stone, stone.through(0, 4.5, 0).worn);

        RetroCase pale = stone.through(30, 4.5, DARK_BLUE).worn;
        assertNotEquals("another case, so what is printed is chosen again", stone, pale);
        assertTrue("pale", ColorUtils.calculateLuminance(pale.ink) > 0.8);
        assertEquals("its keys are what they were", stone.letter, pale.letter);
        assertEquals("the tab in front is such a key", stone.letter, pale.frontTabInk());
        assertEquals("and the panes' cabinets", stone.frame, pale.frame);
    }

    /** One of each: the colour a CRT is lit in is no part of its slab but in Ink, which prints in it. */
    private static RetroCase[] everyFinish() {
        return new RetroCase[] {RetroCase.of(PaneRetroStyle.CRT_GREEN, RetroCase.Finish.GRAPHITE, 0),
            RetroCase.of(PaneRetroStyle.CRT, RetroCase.Finish.INK, 0),
            RetroCase.of(PaneRetroStyle.CRT_GREEN, RetroCase.Finish.INK, 0),
            RetroCase.of(PaneRetroStyle.CRT_GREEN, RetroCase.Finish.STONE, 0),
            RetroCase.of(PaneRetroStyle.TFT, RetroCase.Finish.GRAPHITE, 0),
            RetroCase.of(PaneRetroStyle.STARFIELD, RetroCase.Finish.GRAPHITE, 0)};
    }

    /** What a tool that is on has under its picture ({@link RetroCaseSkin#drawPiece}). */
    private static int litTool(RetroCase worn) {
        if (worn.finish == RetroCase.Finish.GRAPHITE) return worn.display;
        return worn.finish == RetroCase.Finish.INK ? worn.bed : worn.lit;
    }

    /** On pale plastic a pale lamp all but vanishes, and the pane in use could not be told. */
    @Test
    public void aLampOnPalePlasticStandsInARimThatShows() {
        for (int primary : PRIMARIES) {
            RetroCase worn = RetroCase.of(PaneRetroStyle.CRT_MATERIAL, RetroCase.Finish.STONE, primary);
            reads("the rim on the plastic", worn.litRim, worn.bed, 3);
            reads("the rim round the lamp", worn.litRim, worn.lit, 3);
        }
    }

    private static int faded(int colour, float solid) {
        return ColorUtils.setAlphaComponent(colour, Math.round(255f * solid));
    }

    private static int on(int colour, int ground) {
        return ColorUtils.compositeColors(colour, ground);
    }

    private static void reads(String what, int ink, int ground, double least) {
        double contrast = ColorUtils.calculateContrast(ink, ground);
        assertTrue(what + ": " + contrast, contrast >= least);
    }
}
