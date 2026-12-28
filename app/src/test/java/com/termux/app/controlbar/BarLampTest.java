package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Application;

import androidx.core.graphics.ColorUtils;

import com.termux.app.chrome.RetroCase;
import com.termux.app.chrome.RetroCaseSkin;
import com.termux.app.terminal.PaneRetroStyle;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Under a CRT the Dock's ink and accent turn into its case's print and lamp with the slide, never at its end. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class BarLampTest {

    /** What a light theme over a dark wallpaper gives the glass: pale, unreadable on light plastic. */
    private static final int GLASS_INK = 0xFFF4F4F4;
    private static final int THEME = 0xFF80CBC4;

    @Test
    public void theInksTurnWithTheSlideFromHomeToAWorkspace() {
        RetroCase light = RetroCase.of(PaneRetroStyle.CRT, RetroCase.Finish.STONE, THEME);
        RetroCaseSkin skin = new RetroCaseSkin(1f);
        BarDrawKit kit = new BarDrawKit(1f);
        kit.setSkin(skin);
        kit.ownInk = GLASS_INK;
        kit.ownAccent = THEME;
        skin.setCase(light);

        assertInks(kit, skin, 0f, GLASS_INK, THEME);
        assertInks(kit, skin, 0.5f, ColorUtils.blendARGB(GLASS_INK, light.ink, 0.5f),
            ColorUtils.blendARGB(THEME, light.lit, 0.5f));
        assertInks(kit, skin, 1f, light.ink, light.lit);

        skin.setCase(null);
        assertInks(kit, skin, 1f, GLASS_INK, THEME);
    }

    private static void assertInks(BarDrawKit kit, RetroCaseSkin skin, float share, int ink, int accent) {
        skin.setShare(share);
        kit.followCase();
        assertEquals("ink at " + share, Integer.toHexString(ink), Integer.toHexString(kit.ink));
        assertEquals("accent at " + share, Integer.toHexString(accent), Integer.toHexString(kit.accent));
    }
}
