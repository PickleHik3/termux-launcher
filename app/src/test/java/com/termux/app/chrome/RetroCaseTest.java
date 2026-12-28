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
                    reads(at + ", the tab in front", worn.ink, on(worn.frontTab(), worn.bed), 4.5);
                    assertNotEquals(at + ", the tab in front shows", worn.bed, on(worn.frontTab(), worn.bed));
                    reads(at + ", a reading", worn.displayInk, worn.display == 0 ? worn.bed : worn.display, 4.5);
                    reads(at + ", the search", worn.entry == 0 || !worn.light ? worn.ink : worn.enterInk,
                        worn.entry == 0 ? worn.bed : on(worn.entry, worn.bed), 4.5);
                }
            }
        }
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
