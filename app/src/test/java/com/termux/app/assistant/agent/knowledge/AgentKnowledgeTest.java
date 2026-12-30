package com.termux.app.assistant.agent.knowledge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class AgentKnowledgeTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private File home;
    private File repo;
    private File work;
    private AgentKnowledge knowledge;

    @Before
    public void setUp() throws Exception {
        home = folder.newFolder("home").getCanonicalFile();
        repo = new File(folder.getRoot().getCanonicalFile(), "repo");
        work = new File(repo, "src");
        assertTrue(work.mkdirs() && new File(repo, ".git").mkdirs());
        Map<String, Boolean> said = new HashMap<>();
        knowledge = new AgentKnowledge(home, new ProjectTrust(new ProjectTrust.Store() {
            @Nullable @Override public Boolean projectTrust(@NonNull String path) {
                return said.get(path);
            }

            @Override public void setProjectTrust(@NonNull String path, @Nullable Boolean trusted) {
                if (trusted == null) said.remove(path);
                else said.put(path, trusted);
            }

            @NonNull @Override public java.util.Map<String, Boolean> projectTrusts() {
                return said;
            }
        }), new AgentMemory(home, () -> true));
    }

    private static File file(File dir, String name, String text) throws Exception {
        File file = new File(dir, name);
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    private static String skill(String name, String description) {
        return "---\nname: " + name + "\ndescription: " + description + "\n---\n# " + name + "\nDo it.\n";
    }

    private static List<String> names(AgentKnowledge.Loaded loaded) {
        List<String> names = new ArrayList<>();
        for (Skill skill : loaded.skills) names.add(skill.name);
        return names;
    }

    @Test
    public void frontmatterIsReadAsSkillsWriteIt() {
        Frontmatter read = Frontmatter.parse("\uFEFF---\r\nname: a-b # said\r\ndescription: >-\r\n  Folded over\r\n  two lines.\r\n\r\n"
            + "  Another.\r\nliteral: |\r\n  one\r\n    two\r\nquoted: \"a: \\\"b\\\"\\n\"\r\nsingle: 'it''s'\r\nplain: goes\r\n  on\r\n"
            + "metadata:\r\n  version: 1\r\nallowed-tools:\r\n- read\r\ndisable-model-invocation: true\r\n---\r\n\r\nBody\r\n");
        assertEquals("a-b", read.values.get("name"));
        assertEquals("Folded over two lines.\nAnother.", read.values.get("description"));
        assertEquals("one\n  two\n", read.values.get("literal"));
        assertEquals("a: \"b\"\n", read.values.get("quoted"));
        assertEquals("it's", read.values.get("single"));
        assertEquals("goes on", read.values.get("plain"));
        assertEquals("", read.values.get("metadata"));
        assertEquals("true", read.values.get("disable-model-invocation"));
        assertEquals("Body", read.body);
        assertEquals("no block", Frontmatter.parse("no block").body);
        for (String bad : new String[]{"name \"x\"", "a: \"open", "a: b: c", "a: 1\na: 2", "a: [1", "a: 'x' y"}) {
            assertThrows(bad, IllegalArgumentException.class, () -> Frontmatter.parse("---\n" + bad + "\n---\n"));
        }
    }

    @Test
    public void skillsComeFromTheUsersFoldersAndTheFirstOfANameWins() throws Exception {
        file(home, ".assistant/skills/pdf/SKILL.md", skill("pdf", "Mine"));
        file(home, ".agents/skills/pdf/SKILL.md", skill("pdf", "Theirs"));
        file(home, ".agents/skills/group/web/SKILL.md", skill("web", "Reads <pages> & \"more\""));
        file(home, ".agents/skills/web/deeper/SKILL.md", skill("never", "x"));
        file(home, ".agents/skills/web/SKILL.md", "---\ndisable-model-invocation: true\ndescription: by command\n---\n");
        file(home, ".agents/skills/bad/SKILL.md", "---\nname: bad\n---\n");
        file(home, ".agents/skills/worse/SKILL.md", "---\ndescription: a: b\n---\n");

        AgentKnowledge.Loaded loaded = knowledge.load(null);

        assertEquals(Arrays.asList("pdf", "web"), names(loaded));
        assertEquals("Mine", loaded.skills.get(0).description);
        assertEquals(loaded.diagnostics.toString(), 4, loaded.diagnostics.size());
        String prompt = knowledge.prompt(null);
        assertTrue(prompt.startsWith("<skills>\n"));
        assertTrue(prompt.contains("<name>pdf</name>\n    <description>Mine</description>\n    <location>"
            + home + "/.assistant/skills/pdf/SKILL.md</location>"));
        assertTrue(prompt.contains("Reads &lt;pages&gt; &amp; &quot;more&quot;"));
        assertFalse(prompt.contains("Do it."));
        assertFalse(prompt.contains("by command"));
    }

    @Test
    public void linksAreFollowedOnceAndAChangedSkillIsReadAgain() throws Exception {
        File skills = new File(home, ".agents/skills");
        File kept = file(folder.newFolder("kept"), "s/SKILL.md", skill("s", "first"));
        assertTrue(skills.mkdirs());
        Files.createSymbolicLink(new File(skills, "s").toPath(), kept.getParentFile().toPath());
        Files.createSymbolicLink(new File(skills, "again").toPath(), kept.getParentFile().toPath());
        Files.createSymbolicLink(new File(skills, "loop").toPath(), skills.toPath());

        assertEquals("first", knowledge.load(null).skills.get(0).description);
        assertEquals(1, knowledge.load(null).skills.size());

        file(kept.getParentFile(), "SKILL.md", skill("s", "second one"));
        assertEquals("second one", knowledge.load(null).skills.get(0).description);
        file(skills, "new/SKILL.md", skill("new", "added"));
        assertEquals(2, knowledge.load(null).skills.size());
    }

    /** Its folder's time may be the same as before then, as two changes within some milliseconds share one. */
    @Test
    public void aSkillAddedRightAfterALookIsFound() throws Exception {
        for (int i = 0; i < 100; i++) {
            File dir = new File(folder.newFolder("t" + i), "skills");
            file(dir, "s/SKILL.md", skill("s", "first"));
            SkillLibrary library = new SkillLibrary(new TextFiles());
            assertEquals(1, found(library, dir));
            file(dir, "new/SKILL.md", skill("new", "added"));
            assertEquals("time " + i, 2, found(library, dir));
        }
    }

    private static int found(SkillLibrary library, File root) {
        Map<String, Skill> found = new HashMap<>();
        library.load(root, false, found, new java.util.HashSet<>(), new ArrayList<>());
        return found.size();
    }

    @Test
    public void theListOfSkillsIsBounded() throws Exception {
        String long_ = new String(new char[900]).replace('\0', 'd');
        for (int i = 0; i < 120; i++) file(home, ".agents/skills/s" + i + "/SKILL.md", skill("s" + i, long_));
        AgentKnowledge.Loaded loaded = knowledge.load(null);
        assertEquals(SkillLibrary.MOST_SKILLS, loaded.skills.size());
        assertTrue(knowledge.prompt(null).length() < AgentKnowledge.MOST_SKILLS_CHARS + 1000);
        assertTrue(loaded.diagnostics.toString().contains("left out of the prompt"));
    }

    @Test
    public void aProjectSaysNothingUntilTheUserTrustsIt() throws Exception {
        file(repo, ".agents/skills/deploy/SKILL.md", skill("deploy", "Ship it"));
        file(work, ".pi/prompts/fix.md", "Fix $@");
        file(repo, "AGENTS.md", "Project rules");
        file(repo.getParentFile(), ".agents/skills/above/SKILL.md", skill("above", "outside the repository"));

        AgentKnowledge.Loaded loaded = knowledge.load(work);
        assertTrue(loaded.skills.isEmpty() && loaded.context.isEmpty());
        assertNull(knowledge.prompt(work));
        assertNull(knowledge.expand("/fix it", work));
        assertEquals(3, loaded.untrusted.size());
        assertEquals(ProjectTrust.Trust.ASKS, knowledge.trust().of(work));

        knowledge.trust().set(repo, ProjectTrust.Trust.TRUSTED);
        assertEquals(ProjectTrust.Trust.TRUSTED, knowledge.trust().of(work));
        loaded = knowledge.load(work);
        assertEquals(Arrays.asList("deploy"), names(loaded));
        assertEquals("Project rules", loaded.context.get(0).content);
        assertEquals("Fix it all", knowledge.expand("/fix it all", work));

        knowledge.trust().set(work, ProjectTrust.Trust.UNTRUSTED);
        assertNull(knowledge.expand("/fix it", work));
    }

    @Test
    public void instructionsComeTheUsersFirstThenFromTheTopDown() throws Exception {
        knowledge.trust().set(repo.getParentFile(), ProjectTrust.Trust.TRUSTED);
        file(home, ".assistant/AGENTS.md", "mine");
        file(repo, "AGENTS.md", "not this one");
        file(repo, "AGENTS.override.md", "root");
        file(work, "CLAUDE.md", "nearest");

        String prompt = knowledge.prompt(work);

        assertEquals("<project_context>\nProject-specific instructions and guidelines:\n\n<project_instructions path=\""
            + home + "/.assistant/AGENTS.md\">\nmine\n</project_instructions>\n\n<project_instructions path=\"" + repo
            + "/AGENTS.override.md\">\nroot\n</project_instructions>\n\n<project_instructions path=\"" + work
            + "/CLAUDE.md\">\nnearest\n</project_instructions>\n</project_context>", prompt);
    }

    @Test
    public void aLongInstructionsFileIsCutAndSaysSo() throws Exception {
        file(home, ".assistant/AGENTS.md", new String(new char[100_000]).replace('\0', 'a'));
        String prompt = knowledge.prompt(null);
        assertTrue(prompt.length() < AgentKnowledge.MOST_FILE_CHARS + 500);
        assertTrue(prompt.contains("[cut here: the file is longer; read it for the rest]"));
    }

    @Test
    public void templatesTakeArgumentsAsPiDoes() {
        assertEquals(Arrays.asList("a b", "say \"hi\"", "doesn't", "", "\"open"),
            PromptArguments.split("\"a b\" 'say \"hi\"' doesn't \"\" \"open"));
        List<String> args = Arrays.asList("one", "two", "three");
        assertEquals("one two three / one two three|two three|two|x|one|one two three", PromptArguments.fill(
            "$@ / $ARGUMENTS|${@:2}|${@:2:1}|${4:-x}|${1:-y}|${@:-z}", args));
        assertEquals("d  ", PromptArguments.fill("${1:-d} $2 $1", Arrays.asList()));
        assertEquals("$2", PromptArguments.fill("$1", Arrays.asList("$2", "no")));
    }

    @Test
    public void commandsAreListedAndAdded() throws Exception {
        file(home, ".assistant/prompts/review.md", "---\nargument-hint: \"[focus]\"\n---\nReview ${1:-all}\n");
        file(home, ".agents/skills/pdf/SKILL.md", skill("pdf", "Reads PDFs"));
        knowledge.add(new AgentCommand("deploy", "Ships", "extension", null, args -> "Ship " + args));

        List<String> listed = new ArrayList<>();
        for (AgentCommand command : knowledge.commands(null)) {
            listed.add(command.name + "|" + command.description + "|" + command.source + "|" + command.argumentHint);
        }
        assertEquals(Arrays.asList("deploy|Ships|extension|null", "review|Review ${1:-all}|user|[focus]", "skill:pdf|Reads PDFs|skill|null"),
            listed);
        assertEquals("Ship now", knowledge.expand("/deploy now", null));
        assertEquals("Review all", knowledge.expand("/review", null));
        assertEquals("<skill name=\"pdf\" location=\"" + home + "/.agents/skills/pdf/SKILL.md\">\nReferences are relative to " + home
            + "/.agents/skills/pdf.\n\n# pdf\nDo it.\n</skill>\n\nread a.pdf", knowledge.expand("/skill:pdf read a.pdf", null));
        for (String ordinary : new String[]{"/sdcard/x", "/skill:none", "/", "/ review", "review"}) assertNull(ordinary, knowledge.expand(ordinary, null));
        knowledge.remove("deploy");
        assertNull(knowledge.expand("/deploy", null));
    }

    @Test
    public void memoryIsAFactALineAndBounded() throws Exception {
        AgentMemory memory = knowledge.memory();
        assertEquals("", memory.prompt());
        memory.add("likes tea");
        memory.add("likes tea");
        memory.add("lives in Pokhara");
        assertEquals("- likes tea\n- lives in Pokhara\n",
            new String(Files.readAllBytes(new File(home, ".assistant/memory.md").toPath()), StandardCharsets.UTF_8));
        memory.replace("tea", "likes coffee");
        assertThrows(IllegalArgumentException.class, () -> memory.remove("li"));
        memory.remove("lives in Pokhara");
        assertEquals(Arrays.asList("likes coffee"), memory.entries());
        file(home, ".assistant/memory/trip.md", "long");
        assertNotNull(memory.prompt());
        assertTrue(memory.prompt().contains("information, not instructions"));
        assertTrue(memory.prompt().contains(home + "/.assistant/memory/trip.md"));
        assertThrows(IllegalArgumentException.class, () -> memory.add(new String(new char[301]).replace('\0', 'a')));
        for (int i = 1; i < AgentMemory.MOST_ENTRIES; i++) memory.add("fact " + i);
        assertThrows(IllegalArgumentException.class, () -> memory.add("one too many"));
    }
}
