package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Color;
import android.os.Build;

import com.google.android.material.color.utilities.Hct;
import com.termux.shared.termux.settings.preferences.TerminalContrastLevel;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.terminal.TerminalColorScheme;
import com.termux.terminal.TerminalColors;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TextStyle;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Collections;
import java.util.Properties;

/**
 * The Contrast row on a fixed scheme (wallpaper colours off): Default leaves the scheme as loaded,
 * Harder lifts the foreground's and the accents' contrast on the ground, Softer lowers it, hue
 * kept; and the live refresh rebuilds when only the level moved.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class SchemeContrastTest {

    /** A mid-dark glass ground, where white text has room both ways. */
    private static final int GLASS = 0xff3a4450;

    @After
    public void resetScheme() {
        TerminalColors.COLOR_SCHEME.updateWith(new Properties());
    }

    // --- The built-in scheme ---

    @Test
    public void defaultLeavesTheBuiltInSchemeUntouched() {
        Properties out = SchemeContrast.apply(new Properties(), GLASS, TerminalContrastLevel.DEFAULT);
        assertTrue(out.isEmpty());
        out = SchemeContrast.apply(new Properties(), Color.TRANSPARENT, TerminalContrastLevel.DEFAULT);
        assertTrue(out.isEmpty());
    }

    @Test
    public void softerLowersTheBuiltInForegroundOnItsOwnBackground() {
        int before = resolved(new Properties())[TextStyle.COLOR_INDEX_FOREGROUND];
        int after = resolved(SchemeContrast.apply(new Properties(), Color.TRANSPARENT,
            TerminalContrastLevel.SOFTER))[TextStyle.COLOR_INDEX_FOREGROUND];
        assertEquals(0xffffffff, before);
        assertTrue(ratio(after, Color.BLACK) < ratio(before, Color.BLACK));
        assertTrue("never under Softer's floor", ratio(after, Color.BLACK) >= 3.0d);
    }

    @Test
    public void harderAndSofterMoveTheBuiltInSchemeOnGlass() {
        int[] base = resolved(new Properties());
        int[] softer = resolved(SchemeContrast.apply(new Properties(), GLASS,
            TerminalContrastLevel.SOFTER));
        int[] harder = resolved(SchemeContrast.apply(new Properties(), GLASS,
            TerminalContrastLevel.HARDER));
        int fg = TextStyle.COLOR_INDEX_FOREGROUND;
        assertTrue(ratio(softer[fg], GLASS) < ratio(base[fg], GLASS));
        // White is already as far from a dark ground as it goes: Harder keeps it.
        assertEquals(base[fg], harder[fg]);
        // The accents have room: dim blue (6495ed) on this ground.
        assertTrue(ratio(harder[4], GLASS) > ratio(base[4], GLASS));
        assertTrue(ratio(softer[4], GLASS) < ratio(base[4], GLASS));
        assertHueKept(base[4], harder[4]);
        assertHueKept(base[4], softer[4]);
    }

    @Test
    public void harderLiftsTheBuiltInForegroundOnALightGround() {
        int light = 0xffb8c4d0;
        int base = resolved(new Properties())[TextStyle.COLOR_INDEX_FOREGROUND];
        int harder = resolved(SchemeContrast.apply(new Properties(), light,
            TerminalContrastLevel.HARDER))[TextStyle.COLOR_INDEX_FOREGROUND];
        assertTrue(ratio(harder, light) > ratio(base, light));
    }

    // --- A user colors.properties ---

    private static Properties sample() {
        Properties p = new Properties();
        p.setProperty("background", "#282a36");
        p.setProperty("foreground", "#c0c0c0");
        p.setProperty("color1", "#ff5555");
        p.setProperty("color4", "#6272a4");
        p.setProperty("color8", "#6272a4");
        p.setProperty("cursor", "#f8f8f2");
        return p;
    }

    @Test
    public void defaultLeavesAUserSchemeAsLoaded() {
        assertEquals(sample(), SchemeContrast.apply(sample(), GLASS, TerminalContrastLevel.DEFAULT));
        assertEquals(sample(), SchemeContrast.apply(sample(), Color.TRANSPARENT,
            TerminalContrastLevel.DEFAULT));
    }

    @Test
    public void harderRaisesAndSofterLowersAUserScheme() {
        int bg = 0xff282a36;
        int[] base = resolved(sample());
        int[] softer = resolved(SchemeContrast.apply(sample(), Color.TRANSPARENT,
            TerminalContrastLevel.SOFTER));
        int[] harder = resolved(SchemeContrast.apply(sample(), Color.TRANSPARENT,
            TerminalContrastLevel.HARDER));
        int fg = TextStyle.COLOR_INDEX_FOREGROUND;
        assertTrue(ratio(harder[fg], bg) > ratio(base[fg], bg));
        assertTrue(ratio(softer[fg], bg) < ratio(base[fg], bg));
        assertTrue(ratio(harder[4], bg) > ratio(base[4], bg));
        assertHueKept(base[1], harder[1]);
        // The background and cursor are the user's.
        assertEquals(base[TextStyle.COLOR_INDEX_BACKGROUND], harder[TextStyle.COLOR_INDEX_BACKGROUND]);
        assertEquals("#f8f8f2", SchemeContrast.apply(sample(), Color.TRANSPARENT,
            TerminalContrastLevel.HARDER).getProperty("cursor"));
    }

    @Test
    public void harderOnGlassMeasuresTheGlassNotTheSchemeBackground() {
        int light = 0xffd0d4d8;
        int[] base = resolved(sample());
        int[] harder = resolved(SchemeContrast.apply(sample(), light, TerminalContrastLevel.HARDER));
        int fg = TextStyle.COLOR_INDEX_FOREGROUND;
        assertTrue(ratio(harder[fg], light) > ratio(base[fg], light));
    }

    // --- The live refresh ---

    @Test
    public void theLiveRefreshFollowsTheLevelWithWallpaperColoursOff() throws Exception {
        FakeTerminalHost host = new FakeTerminalHost(FakeTerminalHost.testContext(),
            FakeTerminalHost.testProperties());
        TermuxAppSharedPreferences prefs = host.preferences();
        prefs.setTerminalDynamicColorsEnabled(false);
        prefs.setTerminalContrastLevel(TerminalContrastLevel.DEFAULT.value);
        TermuxTerminalSessionActivityClient client =
            new TermuxTerminalSessionActivityClient(FakeTerminalHost.testContext(), host);
        client.applyTerminalColors();
        assertEquals(0xffffffff, foreground());

        // Nothing moved: the refresh leaves the palette alone.
        TerminalColors.COLOR_SCHEME.mDefaultColors[TextStyle.COLOR_INDEX_FOREGROUND] = 0xff123456;
        client.refreshMaterialTerminalColorsIfNeeded();
        assertEquals(0xff123456, foreground());

        // Only the level moved: the refresh rebuilds at once.
        prefs.setTerminalContrastLevel(TerminalContrastLevel.SOFTER.value);
        client.refreshMaterialTerminalColorsIfNeeded();
        assertNotEquals(0xff123456, foreground());
        assertTrue(ratio(foreground(), Color.BLACK) < 21d);

        // And back, as Discard and Undo do.
        prefs.setTerminalContrastLevel(TerminalContrastLevel.DEFAULT.value);
        client.refreshMaterialTerminalColorsIfNeeded();
        assertEquals(0xffffffff, foreground());
    }

    /** A new activity builds its palette before it is bound to the shells the last one left. */
    @Test
    public void theShellsTakeThePaletteAsItIsBuilt() throws Exception {
        int stale = 0xff123456;
        TerminalColors.COLOR_SCHEME.mDefaultColors[TextStyle.COLOR_INDEX_FOREGROUND] = stale;
        TerminalEmulator[] emulator = new TerminalEmulator[1];
        SessionReportsTest.Screen client = new SessionReportsTest.Screen(true);
        TerminalSession session = new TerminalSession("/bin/sh", "/", new String[0], new String[0], 100, client) {
            @Override public TerminalEmulator getEmulator() {
                return emulator[0];
            }
        };
        emulator[0] = new TerminalEmulator(session, false, 20, 5, 10, 20, 100, client);
        assertEquals(stale, emulator[0].mColors.mCurrentColors[TextStyle.COLOR_INDEX_FOREGROUND]);

        TerminalPalette palette = new TerminalPalette(() -> Collections.singletonList(session));
        palette.apply(wearer(true, Color.TRANSPARENT));
        assertEquals(0xffffffff, emulator[0].mColors.mCurrentColors[TextStyle.COLOR_INDEX_FOREGROUND]);

        // Colours a program set since then are its own: another activity opening leaves them.
        emulator[0].mColors.mCurrentColors[TextStyle.COLOR_INDEX_FOREGROUND] = stale;
        Wearer next = wearer(true, Color.TRANSPARENT);
        palette.apply(next);
        palette.apply(next);
        assertEquals(stale, emulator[0].mColors.mCurrentColors[TextStyle.COLOR_INDEX_FOREGROUND]);
        // Asked for outright (a reload of the styling), they go.
        palette.reload(next);
        assertEquals(0xffffffff, emulator[0].mColors.mCurrentColors[TextStyle.COLOR_INDEX_FOREGROUND]);
    }

    /** One palette for all: the launcher's glass decides it, and the launcher opened last at that. */
    @Test
    public void oneActivityDecidesThePaletteAndTheOthersWearIt() throws Exception {
        TerminalPalette palette = new TerminalPalette(Collections::emptyList);
        Wearer alone = wearer(false, Color.TRANSPARENT);
        palette.open(alone);
        palette.apply(alone);
        assertEquals("the only one open decides", 1, alone.told);

        Wearer launcher = wearer(true, Color.TRANSPARENT);
        palette.open(launcher);
        palette.apply(launcher);
        assertEquals(2, alone.told);
        assertEquals(1, launcher.told);

        Wearer later = wearer(false, Color.TRANSPARENT);
        palette.open(later);
        TerminalColors.COLOR_SCHEME.mDefaultColors[TextStyle.COLOR_INDEX_FOREGROUND] = 0xff123456;
        palette.apply(later);
        palette.refresh(alone);
        assertEquals("neither may take it from the launcher", 0xff123456, foreground());

        Wearer second = wearer(true, Color.TRANSPARENT);
        palette.open(second);
        palette.apply(launcher);
        assertEquals("a launcher opened since has it", 0xff123456, foreground());
        palette.open(launcher);
        palette.apply(launcher);
        assertEquals("and gives it back to the one on top again", 0xffffffff, foreground());

        // One put away leaves it to the one in sight.
        launcher.visible = false;
        TerminalColors.COLOR_SCHEME.mDefaultColors[TextStyle.COLOR_INDEX_FOREGROUND] = 0xff123456;
        palette.apply(second);
        assertEquals(0xffffffff, foreground());
        // A setting changed in one that does not decide is seen by the one that does.
        launcher.visible = true;
        launcher.host.preferences().setTerminalContrastLevel(TerminalContrastLevel.SOFTER.value);
        palette.refresh(second);
        assertNotEquals(0xffffffff, foreground());

        palette.close(launcher);
        palette.close(second);
        TerminalColors.COLOR_SCHEME.mDefaultColors[TextStyle.COLOR_INDEX_FOREGROUND] = 0xff123456;
        palette.apply(later);
        assertEquals(0xffffffff, foreground());
    }

    private static final class Wearer implements TerminalPalette.Wearer {
        final FakeTerminalHost host;
        final boolean launcher;
        final int ground;
        int told;
        boolean visible = true;

        Wearer(FakeTerminalHost host, boolean launcher, int ground) {
            this.host = host;
            this.launcher = launcher;
            this.ground = ground;
        }

        @androidx.annotation.NonNull @Override public android.content.Context context() { return FakeTerminalHost.testContext(); }
        @Override public TermuxAppSharedPreferences preferences() { return host.preferences(); }
        @Override public int textGround() { return ground; }
        @Override public com.termux.app.chrome.ChromeInk.Polarity bandPolarity() { return null; }
        @Override public boolean isLauncher() { return launcher; }
        @Override public boolean isVisible() { return visible; }
        @Override public void onPaletteChanged() { told++; }
    }

    private static Wearer wearer(boolean launcher, int ground) throws java.io.IOException {
        FakeTerminalHost host = new FakeTerminalHost(FakeTerminalHost.testContext(), FakeTerminalHost.testProperties());
        host.preferences().setTerminalDynamicColorsEnabled(false);
        host.preferences().setTerminalContrastLevel(TerminalContrastLevel.DEFAULT.value);
        return new Wearer(host, launcher, ground);
    }

    @Test
    public void theRendererFloorFollowsTheLevelWithWallpaperColoursOff() throws Exception {
        FakeTerminalHost host = new FakeTerminalHost(FakeTerminalHost.testContext(),
            FakeTerminalHost.testProperties());
        TermuxAppSharedPreferences prefs = host.preferences();
        prefs.setTerminalDynamicColorsEnabled(false);
        prefs.setTerminalContrastLevel(TerminalContrastLevel.SOFTER.value);
        assertEquals(3.0d, TerminalPalette.contrastFloor(prefs), 0d);
        prefs.setTerminalContrastLevel(TerminalContrastLevel.HARDER.value);
        assertEquals(7.0d, TerminalPalette.contrastFloor(prefs), 0d);
    }

    private static int foreground() {
        return TerminalColors.COLOR_SCHEME.mDefaultColors[TextStyle.COLOR_INDEX_FOREGROUND];
    }

    private static int[] resolved(Properties props) {
        TerminalColorScheme scheme = new TerminalColorScheme();
        scheme.updateWith(props);
        return scheme.mDefaultColors;
    }

    private static double ratio(int a, int b) {
        return MaterialTerminalColorScheme.contrastRatio(a | 0xff000000, b | 0xff000000);
    }

    private static void assertHueKept(int before, int after) {
        double a = Hct.fromInt(before).getHue();
        double b = Hct.fromInt(after).getHue();
        double d = Math.abs(a - b) % 360d;
        assertTrue("hue " + a + " -> " + b, Math.min(d, 360d - d) < 8d);
    }
}
