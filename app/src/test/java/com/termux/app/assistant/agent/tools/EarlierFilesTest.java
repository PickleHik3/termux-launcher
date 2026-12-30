package com.termux.app.assistant.agent.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;

public class EarlierFilesTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private EarlierFiles files;
    private File file;

    @Before
    public void setUp() throws Exception {
        files = new EarlierFiles(new File(folder.getRoot(), "earlier"));
        file = new File(folder.getRoot(), "a.txt");
        write("one");
    }

    private void write(String text) throws Exception {
        java.nio.file.Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private String text() throws Exception {
        return new String(java.nio.file.Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void aFileGoesBackAndForthWithNothingLost() throws Exception {
        String name = files.keep(7, file);
        assertNotNull(name);
        write("two");
        assertEquals(EarlierFiles.Outcome.BACK, files.swap(7, name, file, EarlierFiles.mark(file)));
        assertEquals("one", text());
        assertEquals(EarlierFiles.Outcome.BACK, files.swap(7, name, file, EarlierFiles.mark(file)));
        assertEquals("two", text());
        String left = EarlierFiles.mark(file);
        write("mine");
        assertEquals("the user is told", EarlierFiles.Outcome.BACK_OVER_NEWER, files.swap(7, name, file, left));
        assertEquals("one", text());
        files.swap(7, name, file, EarlierFiles.mark(file));
        assertEquals("and has theirs back", "mine", text());
    }

    @Test
    public void aProgramStaysOne() throws Exception {
        assertTrue(file.setExecutable(true));
        String name = files.keep(7, file);
        write("two");
        files.swap(7, name, file, "");
        assertTrue(file.canExecute());
        assertEquals("one", text());
    }

    @Test
    public void whatCannotBeKeptIsNotWrittenOver() throws Exception {
        String name = files.keep(7, file);
        write("x".repeat(EarlierFiles.MOST_BYTES + 1));
        assertNull("too large to keep", files.keep(7, file));
        assertEquals(EarlierFiles.Outcome.FAILED, files.swap(7, name, file, ""));
        assertEquals(EarlierFiles.MOST_BYTES + 1, file.length());
        assertTrue(file.delete());
        assertEquals("one that is gone stays gone", EarlierFiles.Outcome.FAILED, files.swap(7, name, file, ""));
        assertFalse(file.exists());
        write("two");
        files.forget(7, name);
        assertEquals("nothing is kept any more", EarlierFiles.Outcome.FAILED, files.swap(7, name, file, ""));
        assertEquals("two", text());
        assertNull(files.keep(7, new File(folder.getRoot(), "none")));
        assertNull(files.keep(7, folder.getRoot()));
    }

    @Test
    public void aChatKeepsItsNewest() {
        for (int i = 0; i < EarlierFiles.MOST_FILES + 5; i++) assertNotNull(files.keep(7, file));
        assertEquals(EarlierFiles.MOST_FILES, files.folder(7).list().length);
        files.keep(8, file);
        assertEquals("each chat its own", 1, files.folder(8).list().length);
    }

    @Test
    public void whatTheUserWroteSinceIsAmongTheNewest() throws Exception {
        for (int i = 0; i < EarlierFiles.MOST_FILES; i++) files.keep(7, file);
        String[] names = files.folder(7).list();
        java.util.Arrays.sort(names);
        String first = names[0];
        for (File kept : files.folder(7).listFiles()) assertTrue(kept.setLastModified(1_000_000L));
        write("mine");
        files.swap(7, first, file, "");
        assertEquals("one", text());
        files.keep(7, file);
        assertEquals(EarlierFiles.Outcome.BACK, files.swap(7, first, file, EarlierFiles.mark(file)));
        assertEquals("mine", text());
    }

    @Test
    public void whatStoodThereIsKeptBeforeItIsWrittenOver() throws Exception {
        File away = folder.newFolder("away");
        File there = new File(away, "b.txt");
        java.nio.file.Files.write(there.toPath(), "one".getBytes(StandardCharsets.UTF_8));
        String name = files.keep(7, there);
        java.nio.file.Files.write(there.toPath(), "mine".getBytes(StandardCharsets.UTF_8));
        // No room there, no leave to write: the file stays, and what is kept is what it was.
        assertTrue(away.setWritable(false));
        try {
            assertEquals(EarlierFiles.Outcome.FAILED, files.swap(7, name, there, ""));
        } finally {
            assertTrue(away.setWritable(true));
        }
        assertEquals("mine", new String(java.nio.file.Files.readAllBytes(there.toPath()), StandardCharsets.UTF_8));
        assertEquals(1, files.folder(7).list().length);
        // The process ended between the two: the file is back, and what stood there waits beside the copy.
        java.nio.file.Files.write(new File(files.folder(7), name + ".next").toPath(), "mine".getBytes(StandardCharsets.UTF_8));
        java.nio.file.Files.write(there.toPath(), "one".getBytes(StandardCharsets.UTF_8));
        assertEquals(EarlierFiles.Outcome.BACK, files.swap(7, name, there, ""));
        assertEquals("one", new String(java.nio.file.Files.readAllBytes(there.toPath()), StandardCharsets.UTF_8));
        files.swap(7, name, there, "");
        assertEquals("mine", new String(java.nio.file.Files.readAllBytes(there.toPath()), StandardCharsets.UTF_8));
    }
}
