package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Every door into Dock editing opens the Dock card on its Layout tab, through one method:
 * {@code TermuxActivity.openDockEditor}, which runs {@link EditModeController#openDockLayout}.
 * The doors are listed here; a new one is added to the list, and a deleted one stays deleted.
 */
public class DockDoorsTest {

    /** Each door: the file it is in, and the call that must be there. */
    private static final String[][] DOORS = {
        // Settings › Dock layout, and the setup wizard's last step: the intent the activity answers.
        {"app/fragments/settings/trmx/TrmxSettingRows.java", "SettingsEditorDoors.dockEditorIntent(context)"},
        {"app/setup/SetupWizardController.java", "SettingsEditorDoors.dockEditorIntent(context)"},
        // The "extra keys moved" card.
        {"app/TermuxActivity.java", "ExtraKeysMovedCard.showIfDue(this, mPreferences, this::openDockEditor)"},
        // The Home pill's Edit keys, the extrakeys.edit action and the intent above: one method,
        // which is the Dock editor.
        {"app/TermuxActivity.java", "void showExtraKeysRowEditor() {\n"
            + "        // The strip's keys are Dock buttons: every door lands here.\n"
            + "        openDockEditor();"},
        {"app/terminal/TerminalActionDispatcher.java", "case TOOL_EXTRA_KEYS_EDIT:\n"
            + "                    host.showExtraKeysRowEditor();"},
    };

    /** What a deleted door was called: none of these may come back. */
    private static final String[] DELETED = {
        "DockQuickMenuView", "openArrange(", "setArrangeOpener(", "openAddFor(", "openMenuAt(", "holdEmpty(",
        "ArrangeGround", "BoardLine", "dock_board_arrange",
    };

    @Test
    public void everyDoorIsStillThere() throws IOException {
        Path root = root();
        for (String[] door : DOORS) {
            String source = read(root.resolve(door[0]));
            assertTrue(door[0] + " opens the Dock editor with: " + door[1], source.contains(door[1]));
        }
    }

    @Test
    public void theDockLayoutIsOpenedByOneMethod() throws IOException {
        Path root = root();
        List<String> callers = new ArrayList<>();
        for (Path file : sources(root)) {
            String source = read(file);
            int at = -1;
            while ((at = source.indexOf(".openDockLayout(", at + 1)) >= 0) {
                callers.add(root.relativize(file).toString().replace('\\', '/'));
            }
        }
        assertEquals("only TermuxActivity.openDockEditor opens the Layout tab",
            Arrays.asList("app/TermuxActivity.java"), callers);
        String activity = read(root.resolve("app/TermuxActivity.java"));
        assertTrue(activity.contains("void openDockEditor() {\n        if (mControlBar == null) return;\n"
            + "        mEditMode.openDockLayout();"));
    }

    @Test
    public void noDeletedDoorComesBack() throws IOException {
        Path root = root();
        for (Path file : sources(root)) {
            String source = read(file);
            for (String name : DELETED) {
                assertFalse(root.relativize(file) + " mentions the deleted " + name, source.contains(name));
            }
        }
        for (String values : new String[] {"src/main/res/values", "app/src/main/res/values"}) {
            Path dir = Paths.get(values);
            if (!Files.isDirectory(dir)) continue;
            try (Stream<Path> files = Files.list(dir)) {
                for (Path file : files.collect(Collectors.toList())) {
                    assertFalse(file + " keeps Arrange's words", read(file).contains("dock_board_arrange"));
                }
            }
        }
    }

    private static List<Path> sources(Path root) throws IOException {
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(path -> path.toString().endsWith(".java")).collect(Collectors.toList());
        }
    }

    private static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }

    private static Path root() {
        for (String candidate : new String[] {"src/main/java/com/termux", "app/src/main/java/com/termux"}) {
            Path path = Paths.get(candidate);
            if (Files.isDirectory(path)) return path;
        }
        throw new AssertionError("app sources not found from " + Paths.get("").toAbsolutePath());
    }
}
