package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Color;
import android.os.Build;

import androidx.core.graphics.ColorUtils;

import com.termux.app.chrome.ChromeInk;
import com.termux.app.chrome.OnGlass;
import com.termux.app.chrome.PageEffect;
import com.termux.app.chrome.RetroCase;
import com.termux.app.terminal.PaneRetroStyle;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The Assistant page's ink, by the legibility contract (ADR 0014), for what is beneath it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class AssistantInkTest {

    /** A light theme's roles, roughly Material's baseline. */
    private static AssistantUi.Palette light() {
        AssistantUi.Palette p = new AssistantUi.Palette();
        p.surface = 0xFFFBF8FD;
        p.surfaceHigh = 0xFFEAE7EC;
        p.surfaceHighest = 0xFFE4E1E6;
        p.onSurface = 0xFF1B1B1F;
        p.onSurfaceVariant = 0xFF44474F;
        p.primary = 0xFF3E5F90;
        p.onPrimary = 0xFFFFFFFF;
        p.primaryContainer = 0xFFD6E3FF;
        p.onPrimaryContainer = 0xFF001B3E;
        p.secondaryContainer = 0xFFDAE2F9;
        p.onSecondaryContainer = 0xFF131C2B;
        p.outline = 0xFF74777F;
        p.outlineVariant = 0xFFC4C6CF;
        p.error = 0xFFBA1A1A;
        p.errorContainer = 0xFFFFDAD6;
        p.onErrorContainer = 0xFF410002;
        p.success = 0xFF2E7D32;
        return p;
    }

    /** The emulator's case: a light theme's glass, nearly clear, over a dark wallpaper. */
    private static final int DARK_WALLPAPER = 0xFF15171C;
    private static final int LIGHT_WALLPAPER = 0xFFECEFF3;
    /** The Global Look's 34% glass in the light theme's surfaceContainer. */
    private static final int LIGHT_GLASS = OnGlass.withAlpha(0xFFEFEDF1, 87);

    @Test
    public void paleInkPolarityPutsALightThemeOnTheDarkSide() {
        assertTrue(AssistantInk.darkSide(light(), ChromeInk.Polarity.PALE_INK));
        assertFalse(AssistantInk.darkSide(light(), ChromeInk.Polarity.DARK_INK));
        assertFalse(AssistantInk.darkSide(light(), null));
    }

    @Test
    public void aNightThemeIsAlwaysOnTheDarkSideAndKeptAsItIs() {
        AssistantUi.Palette night = AssistantInk.onSide(light(), true);
        assertTrue(AssistantInk.isNight(night));
        assertTrue(AssistantInk.darkSide(night, ChromeInk.Polarity.DARK_INK));
        assertSame(night, AssistantInk.onSide(night, true));
    }

    /** Seen on an emulator: the red question was clear glass with a clear button, in the ink of a page that made its own. */
    @Test
    public void whatAStepDoesHasItsColourInEveryInkOfThePage() {
        AssistantUi.Palette light = light();
        light.grounds(false);
        AssistantUi.Palette dark = AssistantInk.onSide(light, true);
        AssistantUi.Palette[] all = {light, dark, AssistantInk.onBar(light, 0xFF1B1B1F, 0xFF3E5F90), AssistantInk.onBar(dark, 0xFFFFFFFF, 0xFFA8C8FF)};
        for (int n = 0; n < all.length; n++) {
            AssistantUi.Palette p = all[n];
            for (int fill : new int[] {p.stepOwn, p.stepLose}) {
                assertTrue(n + " is solid", android.graphics.Color.alpha(fill) == 255);
                assertTrue(n + " is read", ColorUtils.calculateContrast(OnGlass.opaque(p.onSurface), fill) >= 4.5);
            }
            assertTrue(n + " own", ColorUtils.calculateContrast(p.stepOwnInk, p.stepOwn) >= 3);
            assertTrue(n + " lose", ColorUtils.calculateContrast(p.stepLoseInk, p.stepLose) >= 3);
            assertTrue(n + " button", ColorUtils.calculateContrast(p.onStepLose, p.stepLoseInk) >= 4.5);
        }
    }

    @Test
    public void aBubbleRoleEqualToTheSolidCardStepsApartFromIt() {
        AssistantUi.Palette p = light();
        int card = OnGlass.opaque(p.surfaceHigh);
        p.surfaceHighest = card;
        AssistantInk.apart(p, card);
        assertTrue(OnGlass.opaque(p.surfaceHigh) != card);
        assertTrue(OnGlass.opaque(p.surfaceHighest) != card);
        assertTrue(OnGlass.opaque(p.surfaceHighest) != OnGlass.opaque(p.surfaceHigh));
        AssistantUi.Palette apart = light();
        int before = apart.surfaceHigh;
        AssistantInk.apart(apart, 0xFF123456);
        assertEquals("a role that already differs is kept", before, apart.surfaceHigh);
    }

    @Test
    public void theLightSideKeepsTheThemesRoles() {
        AssistantUi.Palette theme = light();
        assertSame(theme, AssistantInk.onSide(theme, false));
    }

    @Test
    public void theDarkSideTurnsThePanesInkPaleAndKeepsEveryPairReadable() {
        AssistantUi.Palette dark = AssistantInk.onSide(light(), true);
        assertTrue(OnGlass.ratio(dark.onSurface, OnGlass.opaque(dark.surfaceHigh)) >= 4.5);
        assertTrue(OnGlass.ratio(dark.onPrimaryContainer, dark.primaryContainer) >= 4.5);
        assertTrue(OnGlass.ratio(dark.onSurface, dark.surfaceHighest) >= 4.5);
        assertEquals(light().success, dark.success);
    }

    @Test
    public void overADarkWallpaperTheDarkSidesInkReads() {
        AssistantUi.Palette dark = AssistantInk.onSide(light(), true);
        OnGlass.Resolution answer = AssistantInk.resolve(DARK_WALLPAPER, LIGHT_GLASS, dark,
            OnGlass.TARGET_BODY_TEXT, OnGlass.TARGET_LARGE_TEXT);
        assertTrue(OnGlass.ratio(dark.onSurfaceVariant, answer.surface)
            >= OnGlass.TARGET_BODY_TEXT - 0.01);
        assertTrue(OnGlass.ratio(dark.onSurface, answer.surface)
            >= OnGlass.TARGET_BODY_TEXT - 0.01);
    }

    @Test
    public void theThemesDarkInkOverADarkWallpaperIsHeldByAVeil() {
        // Were the light side worn there anyway, the veil, not the ink, makes it read.
        AssistantUi.Palette theme = light();
        OnGlass.Resolution answer = AssistantInk.resolve(DARK_WALLPAPER, LIGHT_GLASS, theme,
            OnGlass.TARGET_BODY_TEXT, OnGlass.TARGET_LARGE_TEXT);
        assertTrue(Color.alpha(answer.veil) > 0);
        assertTrue(OnGlass.ratio(theme.onSurfaceVariant, answer.surface)
            >= OnGlass.TARGET_BODY_TEXT - 0.01);
    }

    @Test
    public void overALightWallpaperTheLightSideNeedsLittleOrNoVeil() {
        AssistantUi.Palette theme = light();
        OnGlass.Resolution answer = AssistantInk.resolve(LIGHT_WALLPAPER, LIGHT_GLASS, theme,
            OnGlass.TARGET_BODY_TEXT, OnGlass.TARGET_LARGE_TEXT);
        assertTrue(OnGlass.ratio(theme.onSurfaceVariant, answer.surface)
            >= OnGlass.TARGET_BODY_TEXT - 0.01);
        assertTrue(Color.alpha(answer.veil) < 128);
    }

    @Test
    public void samePalettesCompareByValue() {
        assertTrue(AssistantInk.same(light(), light()));
        AssistantUi.Palette other = light();
        other.primary = 0xFF000000;
        assertFalse(AssistantInk.same(light(), other));
    }

    /** Under an effect the page is the screen: what it says and what it lights must read on it, in every colour of both themes. */
    @Test
    public void whatStandsOnAnEffectsScreenReads() {
        AssistantUi.Palette dark = AssistantInk.onSide(light(), true);
        for (PaneRetroStyle style : PaneRetroStyle.values()) {
            if (style == PaneRetroStyle.NONE) continue;
            for (RetroCase.Finish controls : RetroCase.Finish.values()) {
                if (controls.id == null) continue;
                RetroCase worn = RetroCase.of(style, controls, dark.primary);
                AssistantUi.Palette on = AssistantInk.onScreen(dark, new PageEffect(style, 1f, worn, null));
                String in = style + " in " + controls;
                // Daylight's glass under the veil an effect lays there, a light wallpaper behind both.
                int ground = ColorUtils.compositeColors(AssistantInk.screenVeil(0, 0xFF1F1F23),
                    OnGlass.opaque(OnGlass.composite(LIGHT_GLASS, LIGHT_WALLPAPER)));
                reads(in + ", words", on.onSurface, ground, 4.5);
                reads(in + ", quiet words", on.onSurfaceVariant, ground, 4.5);
                reads(in + ", what is lit", on.primary, ground, 3.0);
                reads(in + ", on what is lit", on.onPrimary, on.primary, 4.5);
                reads(in + ", on the light's other end", on.onPrimary, worn.litTo, 4.5);
                reads(in + ", a message of the user's", on.onPrimaryContainer, on.primaryContainer, 4.5);
                // The Chats list: the open or chosen chat's row, its title, its other words and its mark.
                reads(in + ", a filled row's title", on.onSurface, on.secondaryContainer, 4.5);
                reads(in + ", a filled row's words", on.onSecondaryContainer, on.secondaryContainer, 4.5);
                reads(in + ", a filled row's mark", on.primary, on.secondaryContainer, 3.0);
            }
        }
    }

    @Test
    public void withNoEffectTheScreenIsThePaletteItself() {
        AssistantUi.Palette dark = AssistantInk.onSide(light(), true);
        assertSame(dark, AssistantInk.onScreen(dark, PageEffect.NONE));
    }

    /** A tube of one colour shows nothing but that colour. */
    @Test
    public void aGreenTubeHasNoRedOfItsOwn() {
        float[] tint = PaneRetroStyle.CRT_GREEN.tint();
        int red = AssistantInk.phosphor(0xFFFF2020, tint, false);
        assertTrue(Integer.toHexString(red), Color.green(red) > Color.red(red));
        assertEquals("one that keeps its colours", 0xFFFF2020,
            AssistantInk.phosphor(0xFFFF2020, PaneRetroStyle.CRT.tint(), true));
    }

    private static void reads(String what, int ink, int ground, double least) {
        double is = ColorUtils.calculateContrast(OnGlass.opaque(ink), OnGlass.opaque(ground));
        assertTrue(what + " reads at " + is, is >= least);
    }

    /** The page's words on a window's ground, however clear: on the side that reads, each reaches its contrast where it stands. */
    @Test
    public void wordsReadOnAWindowsGround() {
        // White in a bubble on the middle greys comes to 4.2 at most.
        for (int grey : new int[] {34, 70, 110, 150, 200, 240}) {
            int face = Color.rgb(grey, grey, grey);
            boolean pale = grey < 117;
            AssistantUi.Palette p = AssistantInk.onSide(light(), pale);
            AssistantInk.reads(p, face, pale, 4.5d);
            int bubble = OnGlass.composite(p.bubble, face);
            String on = "on grey " + grey;
            reads(on + ", an answer", p.onSurface, bubble, 4.2);
            reads(on + ", beside it", p.onSurface, face, 4.2);
            reads(on + ", a small word", p.onSurfaceVariant, bubble, 4.2);
            reads(on + ", a small word beside it", p.onSurfaceVariant, face, 4.2);
            reads(on + ", a message of the user's", p.onPrimary, p.primary, 4.2);
        }
    }
}
