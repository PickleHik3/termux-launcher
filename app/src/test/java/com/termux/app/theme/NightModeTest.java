package com.termux.app.theme;

import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;

import com.termux.shared.theme.NightMode;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * {@link NightMode} is the one answer to day or night. A flip of the phone reaches the application even when
 * {@code termux.properties} pins the app to one mode, and the activity, which pins its own, is not recreated by it: the
 * background palette export once followed the phone there and wrote the opposite palette for every shell to read.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class NightModeTest {

    @After
    public void restoreAppNightMode() {
        NightMode.setAppNightMode(NightMode.SYSTEM.getName());
    }

    @Test
    public void aPinnedNightModeOverridesTheSystemsFlip() {
        NightMode.setAppNightMode(NightMode.TRUE.getName());

        Configuration system = configuration(Configuration.UI_MODE_NIGHT_NO);
        Configuration effective = NightMode.worn(system);

        assertEquals(Configuration.UI_MODE_NIGHT_YES, nightMask(effective));
        // The configuration Android handed us is not ours to edit.
        assertEquals(Configuration.UI_MODE_NIGHT_NO, nightMask(system));
    }

    /** Black (decided 2026-11-28) is the night theme on true black: it pins night as Dark does. */
    @Test
    public void blackPinsNightAsDarkDoes() {
        NightMode.setAppNightMode(NightMode.BLACK.getName());

        Configuration effective =
            NightMode.worn(configuration(Configuration.UI_MODE_NIGHT_NO));

        assertEquals(Configuration.UI_MODE_NIGHT_YES, nightMask(effective));
        assertSame(NightMode.BLACK, NightMode.modeOf("black"));
        assertEquals(androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES, NightMode.BLACK.getMode());
        assertEquals("black", com.termux.shared.termux.settings.registry.SettingDeclarations.THEME_MODE
            .storedChoiceOrDefault("black"));
        org.junit.Assert.assertTrue(com.termux.shared.termux.settings.properties.TermuxPropertyConstants
            .MAP_NIGHT_MODE.containsKey("black"));
    }

    @Test
    public void aPinnedDayModeOverridesTheSystemsFlip() {
        NightMode.setAppNightMode(NightMode.FALSE.getName());

        Configuration effective =
            NightMode.worn(configuration(Configuration.UI_MODE_NIGHT_YES));

        assertEquals(Configuration.UI_MODE_NIGHT_NO, nightMask(effective));
    }

    /** The other bits of {@code uiMode} — desk, television, car — are not ours to touch. */
    @Test
    public void aPinnedModeKeepsTheRestOfTheUiMode() {
        NightMode.setAppNightMode(NightMode.TRUE.getName());

        Configuration system = configuration(Configuration.UI_MODE_NIGHT_NO);
        system.uiMode |= Configuration.UI_MODE_TYPE_DESK;

        Configuration effective = NightMode.worn(system);

        assertEquals(Configuration.UI_MODE_TYPE_DESK,
            effective.uiMode & Configuration.UI_MODE_TYPE_MASK);
        assertEquals(Configuration.UI_MODE_NIGHT_YES, nightMask(effective));
    }

    @Test
    public void followingTheSystemLeavesTheConfigurationAlone() {
        NightMode.setAppNightMode(NightMode.SYSTEM.getName());

        Configuration system = configuration(Configuration.UI_MODE_NIGHT_YES);

        assertSame(system, NightMode.worn(system));
    }

    @Test
    public void aWindowIsAskedForWhatItWearsAndTheApplicationForThePhone() {
        Context application = RuntimeEnvironment.getApplication();
        Configuration phone = application.getResources().getConfiguration();
        Context window = application.createConfigurationContext(NightMode.forced(phone, true));

        assertTrue(NightMode.isNight(window));
        assertTrue(NightMode.isNight(new android.view.View(window).getContext()));
        assertFalse("the phone is in day", NightMode.isNight(application));
        NightMode.setAppNightMode(NightMode.TRUE.getName());
        assertTrue(NightMode.isNight(NightMode.worn(phone)));
    }

    /**
     * Ten files read the night bits themselves until 31 December 2026, some from a window and some from the
     * application, which can disagree. Only {@link NightMode} does now.
     */
    @Test
    public void nothingElseReadsTheNightBits() throws IOException {
        List<String> found = new ArrayList<>();
        int read = 0;
        for (String module : new String[] {"app", "termux-shared", "terminal-view", "terminal-emulator", "inapp-keyboard"}) {
            Path root = Paths.get("..", module, "src/main/java");
            if (!Files.isDirectory(root)) root = Paths.get(module, "src/main/java");
            assertTrue("no sources of " + module, Files.isDirectory(root));
            try (Stream<Path> files = Files.walk(root)) {
                for (Path file : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".java"))::iterator) {
                    read++;
                    if (file.endsWith("com/termux/shared/theme/NightMode.java")) continue;
                    String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                    if (text.contains("UI_MODE_NIGHT") || text.contains("isNightModeActive(")) found.add(file.toString());
                }
            }
        }
        assertTrue("too few sources read: " + read, read > 1000);
        assertTrue("ask NightMode.isNight, NightMode.worn or NightMode.forced instead: " + found, found.isEmpty());
    }

    private static Configuration configuration(int nightMask) {
        Configuration configuration = new Configuration();
        configuration.uiMode = (configuration.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | nightMask;
        return configuration;
    }

    private static int nightMask(Configuration configuration) {
        return configuration.uiMode & Configuration.UI_MODE_NIGHT_MASK;
    }
}
