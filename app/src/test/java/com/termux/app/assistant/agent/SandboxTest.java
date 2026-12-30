package com.termux.app.assistant.agent;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.HashSet;

/** Which file on the phone a path in the sandbox is. */
public class SandboxTest {
    @Rule public final TemporaryFolder disk = new TemporaryFolder();
    private File home, root, chat, project, skills;
    private Sandbox sandbox;
    private ToolContext context;

    @Before
    public void setUp() throws Exception {
        home = disk.newFolder("home").getCanonicalFile();
        root = folder(".assistant/sandbox/root");
        chat = folder(".assistant/chats/5");
        project = folder("site");
        skills = folder(".agents/skills");
        folder(".assistant/sandbox/root/etc");
        folder(".ssh");
        sandbox = new Sandbox(root, Collections.singletonList(chat), project, Collections.singletonList(skills), () -> null);
        context = new ToolContext(5, 1, chat, folder(".assistant/output/5"), home, () -> false, text -> { }, new HashSet<>()).within(sandbox);
    }

    private File folder(String path) {
        File made = new File(home, path);
        assertTrue(made.isDirectory() || made.mkdirs());
        return made;
    }

    private static void link(File at, String to) throws Exception {
        Files.createSymbolicLink(at.toPath(), Paths.get(to));
    }

    private File inside(String path) {
        return new File(root, path);
    }

    @Test
    public void aPathIsTheSandboxsOwnButForWhatIsShared() {
        assertEquals(inside("etc/hosts"), context.resolve("/etc/hosts"));
        assertEquals(inside("root/a"), context.resolve("~/a"));
        assertEquals(inside("root"), context.resolve("~"));
        assertEquals(new File(chat, "a.txt"), context.resolve("a.txt"));
        assertEquals(new File(chat, "a.txt"), context.resolve(chat + "/x/../a.txt"));
        assertEquals(new File(project, "index.html"), context.resolve(project + "/index.html"));
        assertEquals(new File(skills, "s/SKILL.md"), context.resolve(skills + "/s/SKILL.md"));
    }

    @Test
    public void theRestOfHomeIsNotThere() {
        assertEquals(inside(home + "/.ssh/id"), context.resolve(home + "/.ssh/id"));
        assertEquals(inside(home + "/.ssh"), context.resolve("../../../.ssh"));
        assertEquals("a name that only begins alike", inside(project + "2"), context.resolve(project + "2"));
        assertEquals("above the root is the root", root, context.resolve("/../../.."));
    }

    /** A program in there can make any link it likes; a file tool must not follow it out. */
    @Test
    public void aLinkLeadsWhereItLeadsInThere() throws Exception {
        link(new File(chat, "keys"), home + "/.ssh");
        link(new File(chat, "up"), "../../../.ssh");
        link(inside("etc/out"), "/../../../../" + home + "/.ssh");
        link(inside("etc/conf"), "/etc/real");
        link(inside("work"), chat.getPath());
        assertEquals(inside(home + "/.ssh/id"), context.resolve("keys/id"));
        assertEquals(inside(home + "/.ssh/id"), context.resolve("up/id"));
        assertEquals(inside(home + "/.ssh/id"), context.resolve("/etc/out/id"));
        assertEquals(inside("etc/real/a"), context.resolve("/etc/conf/a"));
        assertEquals(new File(chat, "a"), context.resolve("/work/a"));
    }

    /** The user keeps a skill where they work on it, and links it: the prompt lists it under the link's path. */
    @Test
    public void aSkillThatIsALinkIsReadWhereItLeads() throws Exception {
        File kept = folder("dev/foo");
        Files.write(new File(kept, "SKILL.md").toPath(), "Do it so".getBytes());
        link(new File(skills, "foo"), kept.getPath());
        File found = context.resolve(skills + "/foo/SKILL.md");
        assertEquals(new File(skills, "foo/SKILL.md"), found);
        assertTrue(found.isFile());
        assertTrue(context.isReadOnly(skills + "/foo/SKILL.md"));
        assertEquals("and not under its own path", inside(kept + "/SKILL.md"), context.resolve(kept + "/SKILL.md"));
    }

    @Test
    public void linksThatGoRoundLeadNowhere() throws Exception {
        link(inside("a"), "b");
        link(inside("b"), "a");
        File found = context.resolve("/a/x");
        assertFalse(found.exists());
        assertTrue(found.getPath().startsWith(root + "/"));
    }

    /** What proot makes of a hard link names the file by its path outside. */
    @Test
    public void aHardLinkOfProotsIsFollowed() throws Exception {
        link(inside("etc/hard"), root + "/etc/.l2s.one");
        assertEquals(inside("etc/.l2s.one"), context.resolve("/etc/hard"));
    }

    @Test
    public void whatIsInstalledThereIsTheChatsToDeleteAndAProjectIsNot() {
        assertTrue(context.inOwnDir(context.resolve("/etc")));
        assertTrue(context.inOwnDir(context.resolve("a.txt")));
        assertFalse(context.inOwnDir(context.resolve(project + "/index.html")));
        assertFalse(context.inOwnDir(project));
        // With what is shared under it.
        assertFalse(context.inOwnDir(context.resolve("/")));
        assertFalse(context.inOwnDir(context.resolve(home.getParent())));
    }

    /** Another terminal of the user's is written to there as a file is. */
    @Test
    public void thePhonesDevicesAreNotTheChats() {
        for (String path : new String[] {"/dev/pts/3", "/dev", "/proc/1/oom_adj"}) {
            assertFalse(path, context.inOwnDir(context.resolve(path)));
            assertTrue(path, context.exists(context.resolve(path)));
        }
        for (String path : new String[] {"/dev/null", "/dev/shm/a", "/device/a"}) assertTrue(path, context.inOwnDir(context.resolve(path)));
    }

    @Test
    public void aProjectThatLiesInTheSandboxIsStillTheUsers() {
        File in = folder(".assistant/sandbox/root/root/app");
        context = context.within(new Sandbox(root, Collections.singletonList(chat), in, Collections.emptyList(), () -> null));
        for (String path : new String[] {"/root", "/root/app", "/root/app/a", in.getPath()}) assertFalse(path, context.inOwnDir(context.resolve(path)));
        assertTrue(context.holdsProject(context.resolve("/root")));
        assertTrue(context.inOwnDir(context.resolve("/root/b")));
    }

    @Test
    public void whileNothingRunsThereItsFilesAreNotReachedEither() {
        context = context.within(new Sandbox(root, Collections.singletonList(chat), project, Collections.singletonList(skills), () -> "off"));
        assertEquals("off", context.problemAt("/root/a"));
        assertEquals("off", context.problemAt("../../../.ssh/id"));
        for (String path : new String[] {"", "a.txt", project + "/a", skills + "/s/SKILL.md"}) assertNull(path, context.problemAt(path));
    }

    @Test
    public void skillsAreForReadingAlone() {
        assertTrue(context.isReadOnly(skills + "/s/SKILL.md"));
        assertFalse(context.isReadOnly("a.txt"));
        assertFalse(context.isReadOnly("/etc/hosts"));
    }

    @Test
    public void theModelIsToldThePathItsCommandsKnow() {
        assertEquals("/etc/hosts", context.nameOf(context.resolve("/etc/hosts")));
        assertEquals("/", context.nameOf(context.resolve("/")));
        assertEquals("/root/a", context.nameOf(context.resolve("~/a")));
        for (String same : new String[] {project + "/index.html", chat + "/a.txt", skills + "/s/SKILL.md", home + "/.ssh/id"})
            assertEquals(same, context.nameOf(context.resolve(same)));
    }
}
