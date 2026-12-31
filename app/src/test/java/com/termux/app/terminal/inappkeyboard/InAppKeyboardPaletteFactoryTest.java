package com.termux.app.terminal.inappkeyboard;

import android.app.Application;
import android.content.Context;
import android.graphics.Color;

import androidx.core.graphics.ColorUtils;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import juloo.keyboard2.Theme;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class InAppKeyboardPaletteFactoryTest {

    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication().getApplicationContext();
    }

    @Test
    public void paletteWordsReachTheContrastTheyAreHeldTo() {
        // A grey on a dark ground: past the keycaps' 4.5, the user's higher Contrast still holds.
        int ink = InAppKeyboardPaletteFactory.ensureContrast(0xFF9A9A9A, 0xFF404040, 7d);

        assertTrue(ColorUtils.calculateContrast(ink, 0xFF404040) >= 7d);
    }

    @Test
    public void allStoredVariantsBuildPalettesWithReadableLabels() {
        for (String variant : new String[] {"system", "light", "dark"}) {
            Theme.Palette palette = InAppKeyboardPaletteFactory.create(context, variant);

            assertNotNull(variant, palette);
            assertTrue(variant + " primary label contrast",
                ColorUtils.calculateContrast(palette.labelColor, palette.keyBackground) >= 4.5d);
            assertTrue(variant + " sub-label contrast",
                ColorUtils.calculateContrast(palette.subLabelColor, palette.keyBackground) >= 4.5d);
            assertTrue(variant + " action label contrast",
                ColorUtils.calculateContrast(palette.actionLabelColor,
                    palette.actionKeyBackground) >= 4.5d);
            assertTrue(variant + " action sub-label contrast",
                ColorUtils.calculateContrast(palette.actionSubLabelColor,
                    palette.actionKeyBackground) >= 4.5d);
            assertTrue(variant + " activated label contrast",
                ColorUtils.calculateContrast(palette.activatedLabelColor,
                    palette.activatedKeyBackground) >= 4.5d);
            // Pressed (non-selected) labels deliberately sit back — an RGB blend halfway
            // toward the activated chip — so the resolved direction dominates. They must be
            // strictly dimmer than the activated label but still legible.
            double activatedContrast = ColorUtils.calculateContrast(
                palette.activatedLabelColor, palette.activatedKeyBackground);
            double pressedContrast = ColorUtils.calculateContrast(
                palette.pressedLabelColor, palette.activatedKeyBackground);
            assertTrue(variant + " pressed label sits back", pressedContrast < activatedContrast);
            assertTrue(variant + " pressed label still legible", pressedContrast >= 1.5d);
            assertTrue(variant + " locked label contrast",
                ColorUtils.calculateContrast(palette.lockedModifierColor,
                    palette.activatedKeyBackground) >= 4.5d);
            assertTrue(variant + " borders are disabled", !palette.borderEnabled);
            assertTrue(variant + " corner radius is Material-medium sized",
                palette.borderRadius >= 8f * context.getResources().getDisplayMetrics().density);
            assertTrue(variant + " function label contrast",
                ColorUtils.calculateContrast(palette.functionLabelColor,
                    palette.functionKeyBackground) >= 4.5d);
        }
    }

    @Test
    public void functionKeysReadOneToneBelowLetterKeysAndActionIsPrimary() {
        for (String variant : new String[] {"system", "light", "dark"}) {
            Theme.Palette palette = InAppKeyboardPaletteFactory.create(context, variant);

            assertNotEquals(variant + " function bg differs from letter key bg",
                palette.keyBackground, palette.functionKeyBackground);
            assertNotEquals(variant + " function bg differs from keyboard tray",
                palette.keyboardBackground, palette.functionKeyBackground);
            // The space bar shares the letter keys' tone rather than the action role's.
            assertEquals(variant + " space bar matches letter key tone",
                palette.keyBackground, palette.spaceBarBackground);
        }
    }

    @Test
    public void glassVariantsAreTransparentWithReadableComposedLabels() {
        int base = InAppKeyboardPaletteFactory.resolveDockGlassBaseColor(context);
        for (String variant : new String[] {"system", "light", "dark"}) {
            Theme.Palette palette = InAppKeyboardPaletteFactory.createGlass(context, variant);

            assertEquals(variant, Color.TRANSPARENT, palette.keyboardBackground);
            assertTrue(variant + " keys are translucent chips",
                Color.alpha(palette.keyBackground) < 255);
            assertTrue(variant + " action keys are translucent chips",
                Color.alpha(palette.actionKeyBackground) < 255);
            assertTrue(variant + " keycap shading gradient enabled",
                palette.keyGradientTopOverlay != 0 && palette.keyGradientBottomOverlay != 0);

            int keyOnBase = ColorUtils.compositeColors(palette.keyBackground, base);
            int actionOnBase = ColorUtils.compositeColors(palette.actionKeyBackground, base);
            int activatedOnBase =
                ColorUtils.compositeColors(palette.activatedKeyBackground, base);
            assertTrue(variant + " label contrast over composed key",
                ColorUtils.calculateContrast(palette.labelColor, keyOnBase) >= 4.5d);
            assertTrue(variant + " sub-label contrast over composed key",
                ColorUtils.calculateContrast(palette.subLabelColor, keyOnBase) >= 4.5d);
            assertTrue(variant + " action label contrast over composed action key",
                ColorUtils.calculateContrast(palette.actionLabelColor, actionOnBase) >= 4.5d);
            assertTrue(variant + " activated label contrast over composed activated key",
                ColorUtils.calculateContrast(palette.activatedLabelColor, activatedOnBase)
                    >= 4.5d);
        }
    }

    @Test
    public void legacyDockThemeMapsToGlassSystem() {
        // The legacy "dock" stored value maps onto glass system.
        Theme.Palette legacy = InAppKeyboardPaletteFactory.create(context, "dock");
        assertEquals(Color.TRANSPARENT, legacy.keyboardBackground);
    }

    @Test
    @Config(sdk = 28, application = Application.class, qualifiers = "night")
    public void glassSystemThemeUsesDarkChipsInNightMode() {
        Theme.Palette palette = InAppKeyboardPaletteFactory.createGlass(context, "system");
        int base = InAppKeyboardPaletteFactory.resolveDockGlassBaseColor(context);
        int keyOnBase = ColorUtils.compositeColors(palette.keyBackground, base);

        assertTrue("night glass chips must read dark, not milky white",
            ColorUtils.calculateLuminance(keyOnBase) < 0.25d);
        assertTrue("night labels are light",
            ColorUtils.calculateLuminance(palette.labelColor) > 0.5d);
    }

    @Test
    public void actionKeyIsAFilledMaterialButtonDistinctFromLetterLabels() {
        // The enter/action key is now a filled primary chip with an onPrimary label — no
        // longer the plain label shared by every other key, which is what function keys use.
        for (String variant : new String[] {"system", "light", "dark"}) {
            Theme.Palette palette = InAppKeyboardPaletteFactory.create(context, variant);
            assertNotEquals(variant + " action bg differs from letter key bg",
                palette.keyBackground, palette.actionKeyBackground);
            assertNotEquals(variant + " action label differs from the plain label",
                palette.labelColor, palette.actionLabelColor);
            assertEquals(variant + " action label matches its sub-label",
                palette.actionLabelColor, palette.actionSubLabelColor);
        }
        assertNull(InAppKeyboardPaletteFactory.create(context, "dark").indicatorColors);
    }

    @Test
    public void sourceSignatureChangesWhenAnyInputColorChanges() {
        int original = InAppKeyboardPaletteFactory.sourceRoleSignature(
            0xFF000001, 0xFF000002, 0xFF000003, 0xFF000004);
        int changed = InAppKeyboardPaletteFactory.sourceRoleSignature(
            0xFF000001, 0xFF000002, 0xFF000103, 0xFF000004);

        assertNotEquals(original, changed);
        assertEquals(InAppKeyboardPaletteFactory.signature(context),
            InAppKeyboardPaletteFactory.signature(context));
    }

    @Test
    public void aSchemeLookLeavesTheGlassPaletteAsItWas() {
        for (String variant : new String[] {"system", "light", "dark"}) {
            Theme.Palette before = InAppKeyboardPaletteFactory.createGlass(context, variant);
            Theme.Palette after = InAppKeyboardPaletteFactory.createGlass(context, variant,
                com.termux.app.chrome.GlassLook.SCHEME);

            assertEquals(variant, before.keyBackground, after.keyBackground);
            assertEquals(variant, before.functionKeyBackground, after.functionKeyBackground);
            assertEquals(variant, before.labelColor, after.labelColor);
        }
    }

    @Test
    @Config(sdk = 28, qualifiers = "night", application = Application.class)
    public void anObsidianLookDerivesChipsAndLegendsFromTheCapsuleColour() {
        com.termux.app.chrome.GlassLook mist = new com.termux.app.chrome.GlassLook(true, true);
        int obsidian = mist.flatTint(0xFF000000 | com.termux.app.chrome.GlassLook.OBSIDIAN_DARK);

        Theme.Palette palette = InAppKeyboardPaletteFactory.createGlass(context, "system", mist);

        // The chip is the capsule's own colour moved toward its ink, at the glass alpha: its hue
        // is the obsidian navy's (blue leads), never the theme's neutral.
        int chip = palette.keyBackground;
        assertTrue("blue leads red in a navy chip",
            Color.blue(chip) > Color.red(chip));
        assertTrue("chip is lifted off the capsule",
            ColorUtils.calculateLuminance(chip | 0xFF000000)
                > ColorUtils.calculateLuminance(obsidian));
        int chipOnCapsule = ColorUtils.compositeColors(chip, obsidian | 0xFF000000);
        assertTrue(ColorUtils.calculateContrast(palette.labelColor, chipOnCapsule) >= 4.5d);
        assertTrue(ColorUtils.calculateContrast(palette.functionLabelColor,
            ColorUtils.compositeColors(palette.functionKeyBackground, obsidian | 0xFF000000))
            >= 4.5d);
    }

    /** A higher Contrast writes the keys' names stronger and leaves the keys themselves as they are; Softer changes nothing. */
    @Test
    @Config(sdk = 28, qualifiers = "night", application = Application.class)
    public void aHigherContrastMovesTheLegendsAndNeverTheKeys() {
        for (int face : new int[] {0xFF101010, 0xFF585858, 0xFFB8B8B8}) {
            Theme.Palette plain = at(com.termux.app.chrome.LegibilityLevel.DEFAULT, face);
            Theme.Palette harder = at(com.termux.app.chrome.LegibilityLevel.HARDER, face);
            Theme.Palette softer = at(com.termux.app.chrome.LegibilityLevel.SOFTER, face);
            assertEquals(plain.keyBackground, harder.keyBackground);
            assertEquals(plain.functionKeyBackground, harder.functionKeyBackground);
            assertEquals(plain.functionLabelColor, softer.functionLabelColor);
            assertEquals(plain.subLabelColor, softer.subLabelColor);
        }
        int dark = 0xFF101010;
        assertTrue("Ctrl reads better on a dark face, where it had room to", drawn(
            at(com.termux.app.chrome.LegibilityLevel.HARDER, dark), dark) >= 7d
            && drawn(at(com.termux.app.chrome.LegibilityLevel.DEFAULT, dark), dark) < 7d);
    }

    /** What Ctrl, as the keyboard draws it, has on its key. */
    private static double drawn(Theme.Palette keys, int face) {
        return ColorUtils.calculateContrast(InAppKeyboardPaletteFactory.secondaryOf(keys.functionLabelColor),
            ColorUtils.compositeColors(keys.functionKeyBackground, face));
    }

    private Theme.Palette at(com.termux.app.chrome.LegibilityLevel level, int face) {
        return InAppKeyboardPaletteFactory.createGlass(InAppKeyboardPaletteFactory.glassInputs(context, "system",
            com.termux.app.chrome.GlassLook.SCHEME, new int[] {face}, -1, InAppKeyboardPaletteFactory.TONE_ANY,
            InAppKeyboardPaletteFactory.textContrast(level)));
    }
}
