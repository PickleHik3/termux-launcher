package com.termux.app.place.layout;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Keeps stragglers out (spec §7, §8): after ADR 0020 no code outside the layout keys, the upgrade
 * and the document router names a flat layout key. Everything else asks PlaceLayoutStore.
 */
public class LayoutSourceRulesTest {

    private static final List<String> ALLOWED = Arrays.asList(
        "place/LayoutKeys.java", "place/PlaceLayoutUpgrade.java", "place/LayoutsMigration.java",
        "place/LayoutDocumentPrefs.java", "place/LayoutVariant.java",
        // Names registry ids "layout.<kind>.<field>" for launcherctl config; reads no stored key.
        "settings/LayoutSettingsAdapter.java");

    private static final Pattern RETIRED = Pattern.compile(
        "\"layout\\.|\"place\\.dress\\.|\"place\\.page_layout|LayoutVariant\\.page\\(");

    @Test
    public void noCodeOutsideTheStoreReadsTheRetiredLayoutShapes() throws IOException {
        Path root = source();
        List<String> offenders = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".java"))::iterator) {
                String relative = root.relativize(file).toString().replace('\\', '/');
                if (ALLOWED.contains(relative)) continue;
                String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                if (RETIRED.matcher(text).find()) offenders.add(relative);
            }
        }
        assertTrue("reads a retired layout shape: " + offenders, offenders.isEmpty());
    }

    private static Path source() {
        for (String candidate : new String[]{"src/main/java/com/termux/app",
            "app/src/main/java/com/termux/app"}) {
            Path path = Paths.get(candidate);
            if (Files.isDirectory(path)) return path;
        }
        throw new AssertionError("app sources not found from " + Paths.get("").toAbsolutePath());
    }
}
