package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;

/** The files of the user's a chat has copies of. */
public class AttachedCopiesTest {
    @Rule public final TemporaryFolder disk = new TemporaryFolder();
    private File chats;
    private AttachedCopies copies;

    @Before
    public void setUp() throws IOException {
        chats = disk.newFolder("chats");
        copies = new AttachedCopies(chat -> new File(chats, String.valueOf(chat)), new File(disk.getRoot(), "notes"));
    }

    private File picked(String folder, String name, String text) throws IOException {
        File file = new File(new File(disk.getRoot(), folder), name);
        assertTrue(file.getParentFile().isDirectory() || file.getParentFile().mkdirs());
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void aFileLiesInItsChatsFolderUnderItsOwnNameAndTakesNoOthersPlace() throws IOException {
        File one = copies.copy(7, picked("a", "report.pdf", "one")), two = copies.copy(7, picked("b", "report.pdf", "two"));
        assertEquals(new File(chats, "7/attached/report.pdf"), one);
        assertEquals(new File(chats, "7/attached/report (2).pdf"), two);
        assertEquals("one", read(one));
        assertEquals("two", read(two));
        assertEquals("sent again it is not copied again", one, copies.copy(7, one));
        assertEquals(new HashSet<>(Arrays.asList(one, two)), copies.unchanged(7));
    }

    @Test
    public void withTheChatTheCopiesGoAndWhatWasMadeOfThemStays() throws IOException {
        File same = copies.copy(7, picked("a", "same.txt", "one")), changed = copies.copy(7, picked("a", "changed.txt", "one"));
        File other = copies.copy(8, picked("a", "other.txt", "one"));
        Files.write(changed.toPath(), "one and more".getBytes(StandardCharsets.UTF_8));
        File made = picked("chats/7/attached", "made.txt", "made there");
        assertEquals(Collections.singleton(same), copies.unchanged(7));
        copies.chatDeleted(7);
        assertFalse(same.exists());
        assertTrue(changed.isFile() && made.isFile() && other.isFile());
        copies.chatDeleted(8);
        assertFalse("an empty folder goes too", other.getParentFile().exists());
    }

    @Test
    public void aNameIsNeverAPathNorTooLong() {
        assertEquals(".._etc_passwd", AttachedCopies.nameOf("../etc/passwd"));
        assertEquals("file", AttachedCopies.nameOf(".."));
        assertEquals("file", AttachedCopies.nameOf(" "));
        assertEquals("a_b.txt", AttachedCopies.nameOf("a\nb.txt"));
        String longName = String.join("", Collections.nCopies(150, "\u0645")) + ".pdf";
        String kept = AttachedCopies.nameOf(longName);
        assertTrue(kept.endsWith("\u0645.pdf"));
        assertTrue(kept.getBytes(StandardCharsets.UTF_8).length <= 200);
    }
}
