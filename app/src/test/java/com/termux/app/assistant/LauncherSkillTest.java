package com.termux.app.assistant;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.LauncherSkill.State;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** When the launcher writes its skill, and when it keeps its hands off. */
public class LauncherSkillTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final Set<String> done = new HashSet<>();
    private File home, bin;

    @Before
    public void setUp() throws Exception {
        home = folder.newFolder("home");
        bin = folder.newFolder("bin");
    }

    private LauncherSkill skill(String build, String says) {
        return new LauncherSkill(home, bin, build, () -> {
            Map<String, byte[]> files = new TreeMap<>();
            files.put("SKILL.md", says.getBytes(StandardCharsets.UTF_8));
            files.put("references/launcherctl.md", "Commands".getBytes(StandardCharsets.UTF_8));
            return files;
        }, new LauncherSkill.Done() {
            @Override public boolean has(String what) { return done.contains(what); }
            @Override public void set(String what) { done.add(what); }
        });
    }

    private void program(File at) throws Exception {
        assertTrue(at.getParentFile().isDirectory() || at.getParentFile().mkdirs());
        assertTrue(at.createNewFile() && at.setExecutable(true));
    }

    private Path at(String path) {
        return new File(home, path).toPath();
    }

    private String says(String path) throws Exception {
        return new String(Files.readAllBytes(at(path)), StandardCharsets.UTF_8);
    }

    @Test
    public void itIsWrittenOnceAnAgentIsThereAndAgainAfterAnUpdate() throws Exception {
        LauncherSkill skill = skill("1", "One");
        assertFalse(skill.keep());
        assertFalse("nobody would read it", Files.exists(at(".agents")));

        program(new File(home, ".local/bin/codex"));
        assertTrue(skill.keep());
        assertEquals("One", says(".agents/skills/termux-launcher/SKILL.md"));
        assertEquals("Commands", says(".agents/skills/termux-launcher/references/launcherctl.md"));
        assertEquals(at(".assistant/guide"), Files.readSymbolicLink(at(".agents/skills/termux-launcher/docs")));
        assertEquals(State.KEPT, skill.state());

        FileTime before = FileTime.fromMillis(1_000L);
        Files.setLastModifiedTime(at(".agents/skills/termux-launcher/SKILL.md"), before);
        assertTrue(skill.keep());
        assertEquals("the same launcher writes nothing again", before, Files.getLastModifiedTime(at(".agents/skills/termux-launcher/SKILL.md")));

        assertTrue(skill("2", "Two").keep());
        assertEquals("Two", says(".agents/skills/termux-launcher/SKILL.md"));
    }

    @Test
    public void oneTheUserChangedIsLeftUntilTheyAskForTheLaunchersOwn() throws Exception {
        program(new File(bin, "opencode"));
        skill("1", "One").keep();
        Files.write(at(".agents/skills/termux-launcher/SKILL.md"), "Mine".getBytes(StandardCharsets.UTF_8));
        LauncherSkill next = skill("2", "Two");
        assertEquals(State.CHANGED, next.state());
        assertFalse(next.keep());
        assertEquals("Mine", says(".agents/skills/termux-launcher/SKILL.md"));
        assertTrue("its guide is still the launcher's to renew", next.leadsToGuide());

        next.putBack();
        assertEquals("Two", says(".agents/skills/termux-launcher/SKILL.md"));
        assertEquals(State.KEPT, next.state());
    }

    @Test
    public void aFileOfTheUsersInItCountsAsAChange() throws Exception {
        program(new File(bin, "pi"));
        skill("1", "One").keep();
        Files.write(at(".agents/skills/termux-launcher/notes.md"), "Mine".getBytes(StandardCharsets.UTF_8));
        assertFalse(skill("2", "Two").keep());
        assertEquals("Mine", says(".agents/skills/termux-launcher/notes.md"));
    }

    @Test
    public void oneTheUserDeletedStaysAway() throws Exception {
        program(new File(bin, "pi"));
        skill("1", "One").keep();
        for (String each : new String[] {"SKILL.md", "references/launcherctl.md", "references", "docs", ".written-by-launcher", ""}) {
            Files.delete(at(".agents/skills/termux-launcher/" + each));
        }
        LauncherSkill next = skill("2", "Two");
        assertEquals(State.GONE, next.state());
        assertFalse(next.keep());
        assertFalse(Files.exists(at(".agents/skills/termux-launcher")));
    }

    /** Its archive has no dates in it, so a file with one was written since. */
    @Test
    public void tlstoresSkillIsReplacedUnlessItWasChanged() throws Exception {
        program(new File(bin, "claude"));
        Path file = at(".agents/skills/termux-launcher/SKILL.md");
        Files.createDirectories(file.getParent());
        Files.write(file, "Packed".getBytes(StandardCharsets.UTF_8));
        assertEquals(State.CHANGED, skill("1", "One").state());
        assertFalse(skill("1", "One").keep());
        Files.setLastModifiedTime(file, FileTime.fromMillis(0L));
        assertTrue(skill("1", "One").keep());
        assertEquals("One", says(".agents/skills/termux-launcher/SKILL.md"));
    }

    /** A folder of skills that is kept elsewhere, as with dotfiles. */
    @Test
    public void aLinkOfTheUsersIsLeftAlone() throws Exception {
        program(new File(bin, "claude"));
        File mine = folder.newFolder("mine");
        Files.createDirectories(at(".agents/skills"));
        Files.createSymbolicLink(at(".agents/skills/termux-launcher"), mine.toPath());
        assertFalse(skill("1", "One").keep());
        assertEquals(0, mine.list().length);
        Files.write(new File(mine, "notes.md").toPath(), "Mine".getBytes(StandardCharsets.UTF_8));
        skill("1", "One").putBack();
        assertEquals("One", says(".agents/skills/termux-launcher/SKILL.md"));
        assertEquals("only the link goes", 1, mine.list().length);
    }

    /** The launcher can be ended at any moment, and what it left half done is not the user's doing. */
    @Test
    public void aWriteThatWasCutShortIsDoneAgain() throws Exception {
        program(new File(bin, "pi"));
        skill("1", "One").keep();
        Files.move(at(".agents/skills/termux-launcher"), at(".agents/skills/.termux-launcher.old"));
        Files.createDirectories(at(".agents/skills/.termux-launcher.new"));
        LauncherSkill next = skill("2", "Two");
        assertEquals(State.NONE, next.state());
        assertTrue(next.keep());
        assertEquals("Two", says(".agents/skills/termux-launcher/SKILL.md"));
        assertEquals(State.KEPT, next.state());
        assertArrayEquals(new String[] {"termux-launcher"}, new File(home, ".agents/skills").list());
    }

    @Test
    public void whatAnUpdateLeftBehindDoesNotBringADeletedSkillBack() throws Exception {
        program(new File(bin, "pi"));
        skill("1", "One").keep();
        Files.createDirectories(at(".agents/skills/.termux-launcher.old/references"));
        skill("1", "One").keep();
        assertArrayEquals(new String[] {"termux-launcher"}, new File(home, ".agents/skills").list());
        Files.move(at(".agents/skills/termux-launcher"), at("elsewhere"));
        assertEquals(State.GONE, skill("1", "One").state());
    }

    @Test
    public void aLinkThatTlstoreMadeIsNotMadeAgainEither() throws Exception {
        program(new File(bin, "claude"));
        Files.createDirectories(at(".claude/skills"));
        Files.createSymbolicLink(at(".claude/skills/termux-launcher"), at(".agents/skills/termux-launcher"));
        skill("1", "One").keep();
        Files.delete(at(".claude/skills/termux-launcher"));
        skill("1", "One").keep();
        assertFalse(Files.exists(at(".claude/skills/termux-launcher")));
    }

    @Test
    public void claudeCodeGetsALinkAndNothingOfItsOwnIsReplaced() throws Exception {
        program(new File(bin, "codex"));
        skill("1", "One").keep();
        assertFalse("without it there is no folder of its either", Files.exists(at(".claude")));
        program(new File(bin, "claude"));
        skill("1", "One").keep();
        assertEquals("One", says(".claude/skills/termux-launcher/SKILL.md"));

        Files.delete(at(".claude/skills/termux-launcher"));
        Files.createDirectories(at(".claude/skills/termux-launcher"));
        skill("2", "Two").keep();
        assertFalse(Files.isSymbolicLink(at(".claude/skills/termux-launcher")));

        Files.delete(at(".claude/skills/termux-launcher"));
        assertTrue(skill("2", "Two").keep());
        assertFalse("the user took it away", Files.exists(at(".claude/skills/termux-launcher")));
        skill("2", "Two").putBack();
        assertEquals("Two", says(".claude/skills/termux-launcher/SKILL.md"));
    }

    /** On Android a folder that is a link cannot be "created" again, as it can here. */
    @Test
    public void theOthersHaveTheSkillWhereClaudeCodeCannotBeGivenIt() throws Exception {
        program(new File(bin, "claude"));
        Files.createDirectories(at(".claude"));
        Files.write(at(".claude/skills"), "A file".getBytes(StandardCharsets.UTF_8));
        assertTrue(skill("1", "One").keep());
        skill("1", "One").putBack();
        assertEquals("A file", says(".claude/skills"));

        Files.delete(at(".claude/skills"));
        File mine = folder.newFolder("dotfiles");
        Files.createSymbolicLink(at(".claude/skills"), mine.toPath());
        assertTrue(skill("1", "One").keep());
        assertEquals("One", says(".claude/skills/termux-launcher/SKILL.md"));
    }

    @Test
    public void theGuideOutlivesTheSkillThatPointsToIt() throws Exception {
        program(new File(bin, "codex"));
        Files.createDirectories(at(".assistant/guide"));
        Files.write(at(".assistant/guide/Dock.md"), "Dock".getBytes(StandardCharsets.UTF_8));
        skill("1", "One").keep();
        assertEquals("Dock", says(".agents/skills/termux-launcher/docs/Dock.md"));
        skill("2", "Two").keep();
        assertEquals("Dock", says(".assistant/guide/Dock.md"));
    }

    /** On a new phone there is no ~/.local yet, and the first agent brings it. */
    @Test
    public void whileAFolderIsMissingTheOneItWillAppearInIsWatched() throws Exception {
        List<File> files = Arrays.asList(new File(home, ".local/bin/claude"), new File(home, ".local/bin/pi"), new File(home, ".agents/skills/x"), new File(bin, "pi"));
        Map<File, Set<String>> in = LauncherSkill.appearsIn(files);
        assertEquals(new HashSet<>(Arrays.asList(".local", ".agents")), in.get(home));
        assertEquals(Collections.singleton("pi"), in.get(bin));
        Files.createDirectories(at(".local/bin"));
        assertEquals(new HashSet<>(Arrays.asList("claude", "pi")), LauncherSkill.appearsIn(files).get(new File(home, ".local/bin")));
    }

    /** A page that was renamed would send every agent to a file that is not there. */
    @Test
    public void thePagesTheSkillNamesAreInTheGuideAndItsOwnFilesInTheSkill() throws Exception {
        File skill = new File("../resources/agent-skills/termux-launcher"), guide = new File("../docs/en");
        int named = 0;
        for (File file : skill.listFiles()) {
            String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            Matcher page = Pattern.compile("`docs/([A-Za-z0-9_]+\\.md)").matcher(text);
            for (; page.find(); named++) assertTrue(file.getName() + ": " + page.group(1), new File(guide, page.group(1)).isFile());
            Matcher own = Pattern.compile("(?:`|<skill dir>/)([a-z]+\\.(?:md|sh))").matcher(text);
            while (own.find()) assertTrue(file.getName() + ": " + own.group(1), new File(skill, own.group(1)).isFile());
        }
        assertTrue(named > 30);
    }
}
