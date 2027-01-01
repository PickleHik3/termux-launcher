package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The folders the folder card offers, and a chat's name as a file. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantFolderCardTest {
    @Rule public final TemporaryFolder disk = new TemporaryFolder();
    private File home;
    private AssistantFolderCard card;

    @Before
    public void setUp() throws Exception {
        home = disk.newFolder("home");
        card = new AssistantFolderCard(null, home, null);
    }

    private String folder(String name) {
        File made = new File(home, name);
        assertTrue(made.isDirectory() || made.mkdirs());
        return made.getPath();
    }

    @Test
    public void theFolderInUseIsFirstThenTheLastUsedThenWhereTheTerminalsAre() {
        String a = folder("a"), b = folder("b"), c = folder("c"), d = folder("d"), e = folder("e"), f = folder("f");
        assertEquals(Arrays.asList(d, a, b, e, c), card.likely(d, Arrays.asList(a, b, c, f), Arrays.asList(e, a)));
    }

    @Test
    public void homeTheRootAndWhatIsGoneAreNoProjects() {
        String a = folder("a");
        assertEquals(Collections.singletonList(a),
            card.likely(null, Collections.singletonList(home.getPath() + "/gone"), Arrays.asList(home.getPath(), "/", a)));
        assertEquals("deleting the sandbox would delete it", Collections.singletonList(a),
            card.likely(null, Collections.emptyList(), Arrays.asList(folder(".assistant/sandbox/root/root/app"), a)));
    }

    private static List<String> names(List<AssistantFolderCard.Row> rows) {
        List<String> out = new ArrayList<>();
        for (AssistantFolderCard.Row row : rows) out.add((row.chosen ? "*" : "") + row.name + (row.opens ? " >" : ""));
        return out;
    }

    /** Each is written as its path, the chat's own too, and home's say what is in them. */
    @Test
    public void theChatsOwnFolderIsFirstThenThoseUsedAndHomesLast() {
        String own = home.getPath() + "/.assistant/chats/42", site = folder("projects/site");
        folder("downloads");
        List<File> homes = FolderFinder.foldersIn(home);
        assertEquals(Arrays.asList("*~/.assistant/chats/42", "~/projects/site", "", "~/downloads >", "~/projects >"),
            names(card.rows(own, null, Collections.singletonList(site), homes)));
        assertEquals("it stands once", Arrays.asList("~/.assistant/chats/42", "*~/downloads", "", "~/projects >"),
            names(card.rows(own, home.getPath() + "/downloads", Collections.singletonList(home.getPath() + "/downloads"), homes)));
    }

    @Test
    public void aSearchFindsFoldersByNameAndMarksWhatWasTyped() {
        folder("projects/site/src");
        folder("projects/website");
        folder("music/site-recordings");
        folder("old/Site");
        folder("projects/app/node_modules/site-of-a-package");
        folder(".cache/site");
        FolderFinder finder = new FolderFinder(home);
        finder.walk(() -> true);
        List<AssistantFolderCard.Row> found = card.found(finder.find("site", 9), "site", home.getPath() + "/projects/site");
        assertEquals("those of that name first, then those that begin so",
            Arrays.asList("~/old/Site", "*~/projects/site", "~/music/site-recordings", "~/projects/website"), names(found));
        AssistantFolderCard.Row last = found.get(3);
        assertEquals("site", last.name.substring(last.from, last.to));
        assertEquals("a / looks in the paths", Arrays.asList("~/projects/site/src"), names(card.found(finder.find("site/s", 9), "site/s", null)));
        assertEquals(1, finder.find("site", 1).size());
        assertTrue(finder.find("nowhere", 9).isEmpty());
    }

    @Test
    public void aLinkBackIsGoneThroughOnceAndALookThatIsOverEnds() throws Exception {
        folder("a/b");
        java.nio.file.Files.createSymbolicLink(new File(home, "a/b/up").toPath(), home.toPath());
        FolderFinder finder = new FolderFinder(home);
        finder.walk(() -> true);
        assertEquals(1, finder.find("b", 99).size());
        FolderFinder over = new FolderFinder(home);
        over.walk(() -> false);
        assertTrue(over.find("a", 9).isEmpty());
    }

    @Test
    public void goingThroughFoldersShowsNoHiddenOneAndNoFile() throws Exception {
        folder(".cache");
        folder("Zoo");
        folder("apple");
        assertTrue(new File(home, "notes.txt").createNewFile());
        List<String> names = new ArrayList<>();
        for (File each : FolderFinder.foldersIn(home)) names.add(each.getName());
        assertEquals(Arrays.asList("apple", "Zoo"), names);
        assertTrue(FolderFinder.foldersIn(new File(home, "gone")).isEmpty());
    }

    @Test
    public void aPathIsWrittenAsAPromptWritesIt() {
        assertEquals("~", AssistantFolderCard.shown(home.getPath(), home));
        assertEquals("~/a/b", AssistantFolderCard.shown(home.getPath() + "/a/b", home));
        assertEquals(home.getPath() + "work", AssistantFolderCard.shown(home.getPath() + "work", home));
    }

    @Test
    public void aChatsNameIsOneEveryFileSystemTakes() {
        assertEquals("Fix a b c.md", AssistantChatActions.fileName("Fix a/b: c?", "Chat"));
        assertEquals("hidden.md", AssistantChatActions.fileName("..hidden", "Chat"));
        assertEquals("Chat.md", AssistantChatActions.fileName(" /// ", "Chat"));
        String faces = String.join("", Collections.nCopies(80, "\uD83D\uDE00"));
        String name = AssistantChatActions.fileName(faces, "Chat");
        assertEquals("cut between two, never in one", 60 * 2 + 3, name.length());
    }
}
