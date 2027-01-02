package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * The guide index the build packs (bundleGuideIndex) against docs/en: every page is in it, and every
 * section with text says how a person would ask for it, in an "asked as" line under its heading:
 * {@code <!-- asked: how do I move the Dock | the Dock covers my apps -->}. The Assistant finds a
 * section by those words as much as by its own.
 */
public class GuideIndexCoverageTest {
    /** Generated pages: a hand-written line would be lost on the next regeneration. */
    private static final Set<String> GENERATED = new HashSet<>(Arrays.asList("Settings_Reference.md"));
    /** Fewer words than this and a section is only a heading over its subsections. */
    private static final int WORDS_WITH_TEXT = 8;
    private static final int LINES = 2;
    private static final int LONGEST_LINE = 90;

    private static File locate(String path) {
        for (String prefix : new String[] {"", "../", "app/"}) {
            File file = new File(prefix + path);
            if (file.exists()) return file;
        }
        throw new AssertionError(path + " not found from " + new File(".").getAbsolutePath()
            + "; it is built by :app:bundleGuideIndex");
    }

    private static GuideIndex index() throws Exception {
        File file = locate("build/generated/guides/assets/" + GuideIndex.ASSET);
        return GuideIndex.parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
    }

    @Test
    public void onDeviceSectionsGoWithLauncherQuestionsAndNotWithChat() throws Exception {
        AssistantHelpTurn help = new AssistantHelpTurn(index());
        for (String question : new String[] {"how do i add a widget to my home screen?",
                "how do I put a Ctrl+C button on the dock", "change the wallpaper"}) {
            org.junit.Assert.assertNotNull(question, help.excerpts(question, 4096));
        }
        for (String chat : new String[] {"thanks!", "how are you", "tell me a joke", "who are you", "lol",
                "explain what grep -r does", "how tall is mount everest", "write an email asking for a day off"}) {
            org.junit.Assert.assertNull(chat, help.excerpts(chat, 4096));
        }
    }

    /**
     * An on-device model answers from these few sections alone: the wrong ones make a wrong answer.
     * Asked with the room a phone's automatic window leaves, the small one of a phone with little
     * memory too.
     */
    @Test
    public void everydayQuestionsBringTheSectionThatAnswersThem() throws Exception {
        AssistantHelpTurn help = new AssistantHelpTurn(index());
        String[][] questions = {
            {"how do I split the terminal into two panes?", "Open and close panes"},
            {"how do I back up my settings?", "Backup & restore"},
            {"how do I turn off the AI page?", "Settings map > AI"},
            {"where did my hidden apps go?", "App drawer"},
            {"how do I float a pane?", "Floating panes"},
            {"what is tlstore?", "Tlstore"},
            {"how do I set this as my default launcher", "Make it your home app"},
            {"split the terminal", "Open and close panes"},
            {"hey how do I hide an app", "App drawer"},
        };
        for (int window : new int[] {4096, 2048}) for (String[] q : questions) {
            String excerpts = help.excerpts(q[0], AssistantHelpTurn.excerptBudget(window * 9 / 10));
            org.junit.Assert.assertNotNull(q[0], excerpts);
            assertTrue(q[0] + "\n" + excerpts, java.util.Arrays.stream(excerpts.split("\n\n"))
                .anyMatch(part -> part.split("\n")[0].endsWith(q[1])));
        }
    }

    @Test
    public void everyGuidePageIsInTheIndex() throws Exception {
        Set<String> pages = new TreeSet<>();
        for (File page : locate("docs/en").listFiles()) {
            if (page.isFile() && page.getName().endsWith(".md") && !page.getName().startsWith("_")) {
                pages.add(page.getName());
            }
        }
        Set<String> indexed = new TreeSet<>();
        for (GuideIndex.Section s : index().sections) indexed.add(s.page);
        assertEquals("the index is built from docs/en; rebuild with :app:bundleGuideIndex", pages, indexed);
    }

    /** Every edition's index has this page, and a section is read without the ones around it. */
    @Test
    public void whatIsTrueInTheTrmxEditionOnlySaysSo() throws Exception {
        int sections = 0;
        for (GuideIndex.Section s : index().sections) {
            if (!s.page.equals("Termux_Guides.md")) continue;
            sections++;
            assertTrue(s.label(), s.text.contains("Trmx edition"));
        }
        assertTrue("the page has its sections", sections > 3);
    }

    @Test
    public void everySectionWithTextSaysHowItIsAsked() throws Exception {
        List<String> missing = new ArrayList<>();
        for (GuideIndex.Section s : index().sections) {
            if (GENERATED.contains(s.page)) continue;
            if (s.text.trim().split("\\s+").length < WORDS_WITH_TEXT) continue;
            if (s.asked.size() < LINES) missing.add(s.page + "#" + s.anchor);
        }
        assertTrue("Under each of these headings, write at least " + LINES + " ways a person would ask "
            + "for it, as <!-- asked: one | two -->:\n  " + String.join("\n  ", missing), missing.isEmpty());
    }

    @Test
    public void anchorsAreGitHubsAndFencesAndFrontMatterAreNotSections() throws Exception {
        Set<String> anchors = new HashSet<>();
        for (GuideIndex.Section s : index().sections) {
            anchors.add(s.page + "#" + s.anchor);
            assertTrue(s.page + " indexed its front matter", !s.text.startsWith("page_ref:"));
            assertTrue(s.page + " read a fenced comment as a heading: " + s.label(),
                !s.label().endsWith("search the package set"));
        }
        assertTrue(anchors.contains("Linux_Environment.md#mesa_vk_wsi_debugsw"));
        assertTrue(anchors.contains("Shizuku.md#the-stats-card-shows----stale-or-no-processes"));
    }

    @Test
    public void askedLinesAreShortAndAnchorsAreOneAPage() throws Exception {
        List<String> wrong = new ArrayList<>();
        Set<String> anchors = new HashSet<>();
        for (GuideIndex.Section s : index().sections) {
            if (!anchors.add(s.page + "#" + s.anchor)) wrong.add("two sections at " + s.page + "#" + s.anchor);
            for (String line : s.asked) {
                if (line.length() > LONGEST_LINE) wrong.add(s.page + "#" + s.anchor + " asks too long: " + line);
            }
        }
        assertTrue(String.join("\n", wrong), wrong.isEmpty());
    }
}
