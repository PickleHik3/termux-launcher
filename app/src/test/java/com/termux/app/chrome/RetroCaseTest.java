package com.termux.app.chrome;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import androidx.core.graphics.ColorUtils;

import com.termux.app.terminal.PaneRetroStyle;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The equipment a CRT puts the chrome in: which effects have one, and that it reads in every theme. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class RetroCaseTest {

    /** Raised panels a theme may give, dark and light. */
    private static final int[] PANELS = {0xFF101214, 0xFF1F2023, 0xFF2B2930, 0xFF3A3F45, 0xFFC9C5D0, 0xFFE6E0E9,
        0xFFFFFFFF};
    private static final int[] PRIMARIES = {0xFFD0BCFF, 0xFF6750A4, 0xFF9ECAFF, 0xFF00639B, 0xFF386A20, 0xFFB3261E,
        0xFFFFD54F, 0xFF000000};

    @Test
    public void onlyATelevisionHasACase() {
        for (PaneRetroStyle style : PaneRetroStyle.values()) {
            RetroCase worn = RetroCase.of(style, PANELS[0], PRIMARIES[0]);
            if (style.usesCrt()) assertNotNull(style.name(), worn);
            else assertNull(style.name(), worn);
        }
    }

    @Test
    public void whatIsPrintedOnItReadsInEveryTheme() {
        for (PaneRetroStyle style : PaneRetroStyle.values()) {
            if (!style.usesCrt()) continue;
            for (int panel : PANELS) {
                for (int primary : PRIMARIES) {
                    RetroCase worn = RetroCase.of(style, panel, primary);
                    String at = style + " on " + Integer.toHexString(panel) + " with " + Integer.toHexString(primary);
                    reads(at + ", the plastic", worn.ink, worn.bed, 4.5);
                    reads(at + ", a key", worn.ink, worn.key, 4.5);
                    reads(at + ", the well", worn.ink, worn.well, 4.5);
                    reads(at + ", a lit key", worn.litInk, worn.lit, 4.3);
                    reads(at + ", a display", worn.displayInk, worn.display, 4.5);
                }
            }
        }
    }

    private static void reads(String what, int ink, int ground, double least) {
        double contrast = ColorUtils.calculateContrast(ink, ground);
        assertTrue(what + ": " + contrast, contrast >= least);
    }
}
