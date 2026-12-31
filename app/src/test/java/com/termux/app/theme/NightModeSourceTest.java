package com.termux.app.theme;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Ten files read the night bits of a configuration themselves until 31 December 2026, some from a window and some from
 * the application, which can disagree. Only {@code NightMode} does now. A plain test, so the contract checks before a
 * merge run it.
 */
public class NightModeSourceTest {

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
}
