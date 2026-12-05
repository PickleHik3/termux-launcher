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

/** Every switch an edit card builds is tinted by {@code EditSurfaceLook.tintSwitch}. */
public class EditSwitchTintTest {

    @Test
    public void everyEditCardSwitchIsTinted() throws IOException {
        for (String dir : new String[] {"editmode", "controlbar/dock/editor"}) {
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
                if (source.contains("new android.widget.Switch(") || source.contains("new Switch(")
                    || source.contains("new SwitchCompat(") || source.contains("new MaterialSwitch(")) {
                    assertTrue(file + " builds a switch without tintSwitch",
                        source.contains("EditSurfaceLook.tintSwitch("));
                }
            }
        }
    }
}
