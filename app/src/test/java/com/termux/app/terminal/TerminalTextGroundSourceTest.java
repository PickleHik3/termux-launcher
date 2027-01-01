package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Until 31 December 2026 two places told a terminal what its text stands on, a third kept the value over a restart,
 * and nothing measured it. One place tells it now, where a window puts on its ground, and one reads the wallpaper
 * for it. A plain test, so the contract checks before a merge run it.
 */
public class TerminalTextGroundSourceTest {

    @Test
    public void onlyAWindowPuttingOnItsGroundSaysWhatTheTextStandsOn() throws IOException {
        assertEquals("a terminal hears it from HostedFloatContainer#wearGround alone",
            Collections.singletonMap("TerminalPaneController.java", 1), callers(".setContrastBackdrop("));
    }

    @Test
    public void onlyWindowWallpaperReadsTheWallpaperForAWindow() throws IOException {
        for (String read : new String[] {".wholeWallpaper(", ".windowWallpaper(", ".windowTextWallpaper(", ".isAdaptive("}) {
            assertEquals("ask WindowWallpaper instead of " + read,
                Collections.singleton("WindowWallpaper.java"), callers(read).keySet());
        }
    }

    /** How often each file of the app says {@code call}. */
    private static Map<String, Integer> callers(String call) throws IOException {
        Path root = Paths.get("src/main/java");
        if (!Files.isDirectory(root.resolve("com/termux/app"))) root = Paths.get("app/src/main/java");
        assertTrue("no sources", Files.isDirectory(root));
        Map<String, Integer> found = new TreeMap<>();
        int read = 0;
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".java"))::iterator) {
                read++;
                String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                int count = 0;
                for (int at = text.indexOf(call); at >= 0; at = text.indexOf(call, at + 1)) count++;
                if (count > 0) found.put(file.getFileName().toString(), count);
            }
        }
        assertTrue("too few sources read: " + read, read > 1000);
        return found;
    }
}
