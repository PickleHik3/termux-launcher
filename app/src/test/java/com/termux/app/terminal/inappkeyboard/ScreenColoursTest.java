package com.termux.app.terminal.inappkeyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Color;

import androidx.core.graphics.ColorUtils;

import com.google.android.material.color.utilities.Hct;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import juloo.keyboard2.Theme;

/** The keyboard's colours, read from a small picture of the window it types into. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@android.annotation.SuppressLint("RestrictedApi")
public class ScreenColoursTest {

    private static final int W = 32;
    private static final int H = 64;
    private static final int TEAL = 0xFF013A4C;
    private static final int FOLDER_BLUE = 0xFF3B7DD8;
    private static final int GREY_ICON = 0xFF9A9A9A;

    @Test
    public void aDesktopGivesItsOwnColourAndEnterItsMostVividOne() {
        int[] picture = filled(TEAL);
        block(picture, 2, 4, 4, 4, FOLDER_BLUE);
        block(picture, 2, 12, 6, 6, GREY_ICON);

        ScreenColours colours = ScreenColours.of(W, H, picture);

        assertFalse(colours.light);
        assertHue("the bed carries the desktop on", TEAL, colours.bed, 12);
        assertHue("Enter is the folders' blue", FOLDER_BLUE, colours.accent, 20);
    }

    @Test
    public void aTooltipOverAGradientChangesNothingAnotherWindowDoes() {
        // The Xfce wallpaper: teal going from dark to bright, no shade of it much ahead of the next.
        int[] desktop = new int[W * H];
        for (int i = 0; i < desktop.length; i++) {
            int step = (i % W) * 60 / W;
            desktop[i] = Color.rgb(0, 40 + step, 58 + step);
        }
        block(desktop, 2, 4, 4, 4, FOLDER_BLUE);
        ScreenColours worn = ScreenColours.of(W, H, desktop);

        int[] hovered = desktop.clone();
        block(hovered, 0, 44, 14, 10, 0xFF05080A);
        block(hovered, 20, 50, 3, 3, 0xFF00B0F0);
        assertSame(worn, ScreenColours.of(W, H, hovered, worn));

        int[] page = filled(Color.WHITE);
        assertTrue("a page over the desktop is what it is", ScreenColours.of(W, H, page, worn).light);
    }

    @Test
    public void aWindowThatFinishesLoadingGivesEnterItsVividColour() {
        int[] loading = filled(Color.WHITE);
        block(loading, 2, 4, 3, 3, 0xFF335A80);
        ScreenColours worn = ScreenColours.of(W, H, loading);

        int[] loaded = loading.clone();
        block(loaded, 0, 20, 14, 4, 0xFF3584E4);
        ScreenColours now = ScreenColours.of(W, H, loaded, worn);

        assertEquals("as one seen for the first time", ScreenColours.of(W, H, loaded).accent, now.accent);
        assertEquals("the same page", worn.bed, now.bed);
    }

    @Test
    public void aStrayPixelIsNoAccent() {
        int[] picture = filled(0xFF202020);
        picture[W * 10 + 10] = 0xFFFF0000;

        int accent = ScreenColours.of(W, H, picture).accent;

        assertTrue("a grey window's Enter stays quiet", Hct.fromInt(accent).getChroma() < 20);
    }

    @Test
    public void aWhitePageGivesALightKeyboardUnlessTheThemeIsDark() {
        ScreenColours page = ScreenColours.of(W, H, filled(Color.WHITE));

        assertTrue(page.light);
        assertTrue(page.in("system").light);
        assertFalse("Dark was chosen", page.in("dark").light);
        assertTrue("a dark window under Light", ScreenColours.of(W, H, filled(TEAL)).in("light").light);
    }

    @Test
    public void aPictureWithNothingInItGivesNoColours() {
        assertNull(ScreenColours.of(W, H, new int[W * H]));
        assertNull(ScreenColours.of(0, 0, new int[0]));
    }

    @Test
    public void everyLegendReadsOnItsKeyWhateverTheWindow() {
        int[] fills = {Color.BLACK, Color.WHITE, 0xFF808080, TEAL, 0xFFFF0000, 0xFFFFE000, 0xFF00C853, 0xFF6200EA};
        for (int fill : fills) {
            for (int vivid : new int[] {fill, FOLDER_BLUE, 0xFFFFB300}) {
                for (int opacity : new int[] {-1, 20, 100}) {
                    int[] picture = filled(fill);
                    block(picture, 0, 0, 8, 8, vivid);
                    ScreenColours colours = ScreenColours.of(W, H, picture);
                    Theme.Palette keys = InAppKeyboardPaletteFactory.createGlass(colours.inputs(opacity, 2f,
                        InAppKeyboardPaletteFactory.TEXT_CONTRAST));
                    String which = Integer.toHexString(fill) + "/" + Integer.toHexString(vivid) + "@" + opacity;
                    reads(which + " letter", keys.labelColor, cap(keys.keyBackground, opacity, colours.bed), 4.5);
                    reads(which + " Enter", keys.actionLabelColor,
                        cap(keys.actionKeyBackground, opacity, colours.bed), 4.5);
                    reads(which + " Ctrl", keys.functionLabelColor,
                        cap(keys.functionKeyBackground, opacity, colours.bed), 4.5);
                    reads(which + " handle", colours.ink, colours.bed, 4.5);
                }
            }
        }
    }

    /** A cap as drawn: the user's key opacity over the bed, or the palette's own. */
    private static int cap(int background, int opacity, int bed) {
        int drawn = opacity < 0 ? background
            : ColorUtils.setAlphaComponent(background, Math.round(255 * opacity / 100f));
        return ColorUtils.compositeColors(drawn, bed);
    }

    private static void reads(String what, int ink, int on, double least) {
        double contrast = ColorUtils.calculateContrast(ColorUtils.compositeColors(ink, on), on);
        assertTrue(what + " reads at " + contrast, contrast >= least - 0.05);
    }

    private static void assertHue(String what, int expected, int actual, double slack) {
        double apart = Math.abs(Hct.fromInt(expected).getHue() - Hct.fromInt(actual).getHue());
        assertEquals(what, 0, Math.min(apart, 360 - apart), slack);
    }

    private static int[] filled(int colour) {
        int[] picture = new int[W * H];
        java.util.Arrays.fill(picture, colour);
        return picture;
    }

    private static void block(int[] picture, int left, int top, int width, int height, int colour) {
        for (int y = top; y < top + height; y++) {
            for (int x = left; x < left + width; x++) picture[y * W + x] = colour;
        }
    }
}
