package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class AssistantGuideFilesTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private static GuideIndex.Section section(String page, List<String> path, String text) {
        return new GuideIndex.Section(page, page.replace(".md", ""), path, "", List.of(), text);
    }

    private static String text(File file) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void eachPageIsAFileWithItsHeadingsAndIsWrittenAgainOnlyForAnotherGuide() throws Exception {
        File dir = new File(folder.getRoot(), "guide");
        GuideIndex guide = GuideIndex.of(List.of(
            section("Dock.md", List.of("Dock"), "The dock holds apps."),
            section("Dock.md", List.of("Dock", "Items", "Sizes"), "Small or large."),
            section("Keyboard.md", List.of("Keyboard"), "Keys.")));

        assertTrue(AssistantGuideFiles.write(guide, dir, "build 1"));
        assertEquals("# Dock\n\nThe dock holds apps.\n\n### Sizes\n\nSmall or large.\n\n", text(new File(dir, "Dock.md")));
        assertEquals("# Keyboard\n\nKeys.\n\n", text(new File(dir, "Keyboard.md")));

        // The same guide: what lies there is left as it is.
        java.nio.file.Files.write(new File(dir, "Dock.md").toPath(), "mine".getBytes(StandardCharsets.UTF_8));
        assertTrue(AssistantGuideFiles.write(guide, dir, "build 1"));
        assertEquals("mine", text(new File(dir, "Dock.md")));

        // Another: its pages, and none of the one before that it no longer has.
        GuideIndex next = GuideIndex.of(List.of(section("Dock.md", List.of("Dock"), "New.")));
        assertTrue(AssistantGuideFiles.write(next, dir, "build 2"));
        assertEquals("# Dock\n\nNew.\n\n", text(new File(dir, "Dock.md")));
        assertFalse(new File(dir, "Keyboard.md").exists());
    }
}
