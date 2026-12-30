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
}
