package com.termux.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.nio.file.Files;

/** Linking {@code ~/storage} empties it first, so allowing files in Settings leaves one that holds anything alone. */
@RunWith(RobolectricTestRunner.class)
public class TermuxInstallerStorageLinksTest {

    @Rule public TemporaryFolder home = new TemporaryFolder();

    @Test public void onlyAMissingOrEmptyFolderIsLinkedAnew() throws Exception {
        File storage = new File(home.getRoot(), "storage");
        assertTrue(TermuxInstaller.holdsNothing(storage));
        assertTrue(storage.mkdir());
        assertTrue(TermuxInstaller.holdsNothing(storage));
        assertTrue(new File(storage, "notes.txt").createNewFile());
        assertFalse(TermuxInstaller.holdsNothing(storage));
    }

    @Test public void aFolderThatIsItselfALinkIsLeftAlone() throws Exception {
        File elsewhere = home.newFolder("elsewhere");
        File storage = new File(home.getRoot(), "storage");
        Files.createSymbolicLink(storage.toPath(), elsewhere.toPath());
        assertFalse(TermuxInstaller.holdsNothing(storage));
    }
}
