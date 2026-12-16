package com.termux.app.editmode;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Every switch an edit card builds is a Material 3 switch, made by {@code EditSurfaceLook.newSwitch} (or tinted by {@code tintSwitch}). */
public class EditSwitchTintTest {

    @Test
    public void everyEditCardSwitchIsTinted() throws IOException {
        for (String dir : new String[] {"editmode", "controlbar/dock/editor", "chrome/wallpaper"}) {
            Path root = null;
            for (String base : new String[] {"src/main", "app/src/main"}) {
                Path candidate = Paths.get(base, "java/com/termux/app", dir);
                if (Files.isDirectory(candidate)) root = candidate;
            }
            assertTrue(dir, root != null);
            List<Path> files;
            try (Stream<Path> walk = Files.walk(root)) {
                files = walk.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList());
            }
            for (Path file : files) {
                String source = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                int built = count(source, "new android.widget.Switch(") + count(source, "new Switch(")
                    + count(source, "new SwitchCompat(") + count(source, "new MaterialSwitch(");
                // Material 3 switches only: the platform's older switch draws a small thumb on a thin track.
                assertTrue(file + " builds the platform's switch", count(source, "new android.widget.Switch(")
                    + count(source, "new Switch(") + count(source, "new SwitchCompat(") == 0);
                int tinted = count(source, "EditSurfaceLook.tintSwitch(") + count(source, "EditSurfaceLook.newSwitch(");
                assertTrue(file + " builds " + built + " switches but tints " + tinted, tinted >= built);
            }
        }
    }

    private static int count(String source, String needle) {
        int n = 0;
        for (int i = source.indexOf(needle); i >= 0; i = source.indexOf(needle, i + needle.length())) n++;
        return n;
    }
}
