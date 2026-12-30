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

/** The folders the Add card offers, and a chat's name as a file. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantAddCardTest {
    @Rule public final TemporaryFolder disk = new TemporaryFolder();
    private File home;
    private AssistantAddCard card;

    @Before
    public void setUp() throws Exception {
        home = disk.newFolder("home");
        card = new AssistantAddCard(null, home, null);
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

    @Test
    public void goingThroughFoldersShowsNoHiddenOneAndNoFile() throws Exception {
        folder(".cache");
        folder("Zoo");
        folder("apple");
        assertTrue(new File(home, "notes.txt").createNewFile());
        List<String> names = new ArrayList<>();
        for (File each : AssistantAddCard.foldersIn(home)) names.add(each.getName());
        assertEquals(Arrays.asList("apple", "Zoo"), names);
        assertTrue(AssistantAddCard.foldersIn(new File(home, "gone")).isEmpty());
    }

    @Test
    public void aPathIsWrittenAsAPromptWritesIt() {
        assertEquals("~", AssistantAddCard.shown(home.getPath(), home));
        assertEquals("~/a/b", AssistantAddCard.shown(home.getPath() + "/a/b", home));
        assertEquals(home.getPath() + "work", AssistantAddCard.shown(home.getPath() + "work", home));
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
