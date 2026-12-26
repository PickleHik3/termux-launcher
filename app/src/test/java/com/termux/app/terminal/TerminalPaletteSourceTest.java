package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Which properties are allowed to reach the terminal palette.
 *
 * <p>{@code TerminalColorScheme.updateWith()} throws on the first key it does not recognise, and it
 * does so while iterating an unordered map — so one stray line does not get ignored, it leaves the
 * palette half applied and skips the session reset and background update behind it. That fired on
 * every single activity start once {@code contrast_level} was put in the same bag as the colours
 * (issue #11's third symptom), and a hand-written {@code colors.properties} can do the same.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TerminalPaletteSourceTest {

    /**
     * Wallpaper colours off with no {@code colors.properties}: the terminal goes to Termux's black,
     * and the exported files have to say so or the welcome prints its near-black logo on it.
     */
    @Test
    public void withoutASchemeTheExportDescribesTheDefaultColours() {
        Properties exported =
            TermuxTerminalSessionActivityClient.schemeExport(null, new Properties());

        assertEquals("#000000", exported.getProperty("terminal_background"));
        assertEquals("#FFFFFF", exported.getProperty("terminal_foreground"));
        assertTrue(com.termux.app.theme.SchemeTone.isDark(
            android.graphics.Color.parseColor(exported.getProperty("surface"))));
    }

    /** One key missing skips the whole template, and that tool keeps the wallpaper's colours. */
    @Test
    public void aSchemeExportCarriesEveryColourTheBundledTemplatesUse() throws Exception {
        Properties scheme = new Properties();
        scheme.setProperty("background", "#FDF6E3");
        Properties exported = TermuxTerminalSessionActivityClient.schemeExport(null, scheme);
        assertEquals("light", exported.getProperty("mode"));
        assertEquals("#000000", exported.getProperty("terminal_cursor"));

        Path root = Path.of("src/main/assets/theme-templates");
        if (!Files.exists(root)) root = Path.of("app").resolve(root);
        Pattern colour = Pattern.compile("\\bcolors\\.([a-z0-9_]+)\\.(?:default|dark|light)\\b");
        Set<String> missing = new TreeSet<>();
        int used = 0;
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : (Iterable<Path>) files.filter(Files::isRegularFile)::iterator) {
                Matcher names = colour.matcher(
                    new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
                while (names.find()) {
                    used++;
                    if (exported.getProperty(names.group(1)) == null)
                        missing.add(root.relativize(file) + ": " + names.group(1));
                }
            }
        }
        assertTrue(used > 0);
        assertEquals(new TreeSet<String>(), missing);
    }

    /**
     * The background day/night push (D2) starts from an exported role palette, not from a terminal
     * one: it has to strip the {@code terminal_} prefix and drop noctalia's aliases, or the first
     * {@code terminal_normal_black} throws out of {@code updateWith} and the sessions keep the
     * palette the wallpaper wore before the flip.
     */
    @Test
    public void theExportedPaletteYieldsTheTerminalColoursAlone() {
        Properties exported = new Properties();
        exported.setProperty("primary", "#4080C0");
        exported.setProperty("mode", "dark");
        exported.setProperty("contrast_level", "default");
        exported.setProperty("terminal_foreground", "#FFFFFF");
        exported.setProperty("terminal_background", "#000000");
        exported.setProperty("terminal_cursor", "#FF0000");
        exported.setProperty("terminal_color0", "#101010");
        exported.setProperty("terminal_color15", "#EEEEEE");
        exported.setProperty("terminal_normal_black", "#101010");
        exported.setProperty("terminal_bright_white", "#EEEEEE");
        exported.setProperty("terminal_selection_bg", "#222222");
        exported.setProperty("terminal_cursor_text", "#000000");

        Properties terminal = TermuxTerminalSessionActivityClient.terminalColorsOf(exported);

        assertEquals(5, terminal.size());
        assertEquals("#FFFFFF", terminal.getProperty("foreground"));
        assertEquals("#101010", terminal.getProperty("color0"));
        assertNull(terminal.getProperty("normal_black"));
        assertNull(terminal.getProperty("primary"));
        assertNull(terminal.getProperty("mode"));
        // The real consumer, which throws on anything it does not recognise.
        new com.termux.terminal.TerminalColorScheme().updateWith(terminal);
    }

    /** A palette with nothing terminal in it is not an empty palette to push, it is no push. */
    @Test
    public void anExportWithoutTerminalKeysYieldsNothing() {
        Properties exported = new Properties();
        exported.setProperty("primary", "#4080C0");
        assertTrue(TermuxTerminalSessionActivityClient.terminalColorsOf(exported).isEmpty());
    }

    @Test
    public void colourKeysSurvive() {
        Properties props = new Properties();
        props.setProperty("foreground", "#FFFFFF");
        props.setProperty("background", "#000000");
        props.setProperty("cursor", "#FF0000");
        props.setProperty("color0", "#101010");
        props.setProperty("color15", "#EEEEEE");

        Properties filtered = TermuxTerminalSessionActivityClient.colorKeysOnly(props);

        assertEquals(props.stringPropertyNames(), filtered.stringPropertyNames());
        assertEquals("#FF0000", filtered.getProperty("cursor"));
    }

    @Test
    public void everythingElseIsDropped() {
        Properties props = new Properties();
        props.setProperty("background", "#000000");
        props.setProperty("contrast_level", "harder");
        props.setProperty("colour3", "#123456");
        props.setProperty("color", "#123456");
        props.setProperty("colorX", "#123456");
        props.setProperty("", "#123456");

        Properties filtered = TermuxTerminalSessionActivityClient.colorKeysOnly(props);

        assertEquals(1, filtered.size());
        assertEquals("#000000", filtered.getProperty("background"));
        assertNull(filtered.getProperty("contrast_level"));
    }

    /** The whole point: what survives the filter must not throw on the way in. */
    @Test
    public void theFilteredPaletteIsAcceptedByTheColourScheme() {
        Properties props = new Properties();
        props.setProperty("background", "#000000");
        props.setProperty("foreground", "#FFFFFF");
        props.setProperty("contrast_level", "harder");
        props.setProperty("not a colour at all", "nonsense");
        props.setProperty("color4", "89b4fa");
        props.setProperty("color5", "#89b4fa # blue");
        props.setProperty("color300", "#89b4fa");
        props.setProperty("color6", "#89b4fa ");

        com.termux.terminal.TerminalColorScheme scheme = new com.termux.terminal.TerminalColorScheme();
        scheme.updateWith(TermuxTerminalSessionActivityClient.colorKeysOnly(props));
        assertEquals(0xff89b4fa, scheme.mDefaultColors[6]);
    }

    /** Double-digit indices are real: color10 through color15 are the bright half of the palette. */
    @Test
    public void multiDigitColourIndicesAreKept() {
        Properties props = new Properties();
        for (int i = 0; i < 16; i++) props.setProperty("color" + i, "#010101");

        assertEquals(16, TermuxTerminalSessionActivityClient.colorKeysOnly(props).size());
    }
}
