package com.termux.app.editmode;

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
 * The edit-mode surfaces have one set of names (#482, 2026-12-01): Global, Workspace and Dock on
 * every chip, card title, outline label, spoken label and search entry. The words they replace —
 * All glass, Bar, Control bar and the Windows card — never come back in a string a user reads.
 * Identifiers keep their older names (`Card.WINDOWS`, `TrmxSurface.CONTROL_BAR`, the
 * {@code edit_mode_*} keys); this reads the resource text, not the Java.
 */
public class EditModeNamesTest {

    /** The wording that must not reappear, with the name that replaced it for the failure message. */
    private static final String[][] GONE = {
        {"All glass", "Global"},
        {"Control bar", "Dock"},
        {"<string name=\"edit_mode_card_windows\">Windows</string>", "Workspace"},
        {"<string name=\"edit_mode_bar_chip\">Bar</string>", "Dock"},
    };

    @Test
    public void theSurfacesAreNamedGlobalWorkspaceAndDock() throws IOException {
        List<String> found = new ArrayList<>();
        for (Path root : roots()) {
            try (Stream<Path> files = Files.walk(root)) {
                files.filter(path -> path.toString().endsWith(".xml")).forEach(path -> {
                    String text;
                    try {
                        text = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
                    } catch (IOException e) {
                        throw new AssertionError(e);
                    }
                    for (String[] gone : GONE)
                        if (text.contains(gone[0])) found.add(root.relativize(path) + ": " + gone[0]);
                });
            }
        }
        assertTrue("the old surface names are back; the words are Global, Workspace and Dock:\n"
            + String.join("\n", found), found.isEmpty());
    }

    /** The string resources the edit mode and the bar read their words from. */
    private static List<Path> roots() {
        List<Path> out = new ArrayList<>();
        for (String candidate : new String[] {"src/main/res/values", "app/src/main/res/values"}) {
            for (String file : new String[] {"strings_edit_mode.xml", "strings.xml",
                "strings_editor_chips.xml"}) {
                Path path = Paths.get(candidate, file);
                if (Files.isRegularFile(path)) out.add(path);
            }
        }
        if (out.isEmpty())
            throw new AssertionError("edit-mode strings not found from " + Paths.get("").toAbsolutePath());
        return out;
    }
}