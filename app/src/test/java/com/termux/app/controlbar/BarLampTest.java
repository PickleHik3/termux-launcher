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

/** Under a CRT the Dock's accent turns into its lamps' colour with the slide, never at its end. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class BarLampTest {

    private static final int THEME = 0xFF80CBC4;

    @Test
    public void theAccentTurnsWithTheSlideFromHomeToAWorkspace() {
        RetroCase crt = RetroCase.of(PaneRetroStyle.CRT, 0xFF202224, THEME);
        RetroCaseSkin skin = new RetroCaseSkin(1f);
        BarDrawKit kit = new BarDrawKit(1f);
        kit.setSkin(skin);
        kit.ownAccent = THEME;
        skin.setCase(crt);

        assertAccent(kit, skin, 0f, THEME);
        assertAccent(kit, skin, 0.5f, ColorUtils.blendARGB(THEME, crt.lit, 0.5f));
        assertAccent(kit, skin, 1f, crt.lit);

        skin.setCase(null);
        assertAccent(kit, skin, 1f, THEME);
    }

    private static void assertAccent(BarDrawKit kit, RetroCaseSkin skin, float share, int expected) {
        skin.setShare(share);
        kit.followLamp();
        assertEquals("at " + share, Integer.toHexString(expected), Integer.toHexString(kit.accent));
    }
}
