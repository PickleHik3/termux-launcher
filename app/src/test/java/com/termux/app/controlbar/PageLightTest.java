package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.theme.SchemeTone;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The page in front reads as a light on either glass, whatever the scheme's accent. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class PageLightTest {

    @Test
    public void everyAccentIsLitAndStandsOffItsGlass() {
        // A near-black green, a blue, a red and their pale night forms, on the Dock's light and dark glass.
        for (int accent : new int[] {0xFF00302A, 0xFF345CA8, 0xFF8C1D18}) {
            int light = PageLight.of(accent, false);
            assertTrue(Integer.toHexString(light), SchemeTone.contrastRatio(light, 0xFFDCE3E0) >= 3d);
            assertTrue("vivid", SchemeTone.chroma(light) > SchemeTone.chroma(0xFF00302A) + 5d);
        }
        for (int accent : new int[] {0xFFB8C7FF, 0xFFA0D0C8, 0xFFF2B8B5}) {
            int light = PageLight.of(accent, true);
            assertTrue(Integer.toHexString(light), SchemeTone.contrastRatio(light, 0xFF2A2F2E) >= 3d);
        }
    }

    @Test
    public void aLitToolReadsOnEitherGlassAndKeepsAnAccentThatDoes() {
        int darkGlass = 0xFF0E3440;
        int lightGlass = 0xFFDCE3E0;
        for (int accent : new int[] {0xFF00302A, 0xFF345CA8, 0xFFA0D0C8, 0xFFB8C7FF}) {
            int onDark = PageLight.legible(accent, true);
            int onLight = PageLight.legible(accent, false);
            assertTrue(Integer.toHexString(onDark), SchemeTone.contrastRatio(onDark, darkGlass) >= 3d);
            assertTrue(Integer.toHexString(onLight), SchemeTone.contrastRatio(onLight, lightGlass) >= 3d);
        }
        assertEquals(0xFFA0D0C8, PageLight.legible(0xFFA0D0C8, true));
        assertEquals(0xFF00302A, PageLight.legible(0xFF00302A, false));
    }

    @Test
    public void aGreySchemeKeepsAGreyLight() {
        assertTrue(SchemeTone.chroma(PageLight.of(0xFF5E5E5E, false)) < 8d);
    }
}
