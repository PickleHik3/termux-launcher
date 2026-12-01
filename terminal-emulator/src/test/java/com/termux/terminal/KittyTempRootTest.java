package com.termux.terminal;

import junit.framework.TestCase;

import java.io.File;
import java.nio.file.Files;

/**
 * Where a program's {@code t=t} files are trusted: the app's whole files directory, so a shell
 * whose {@code $TMPDIR} is {@code ~/.tmp} still has its pictures taken (the Fast core refused them
 * and a browser's page stayed on its first, white frame).
 */
public class KittyTempRootTest extends TestCase {

    private File mApp;

    @Override
    protected void setUp() throws Exception {
        mApp = Files.createTempDirectory("app").toFile();
        assertTrue(new File(mApp, "cache").mkdir());
        assertTrue(new File(mApp, "files/usr/tmp").mkdirs());
        assertTrue(new File(mApp, "files/home/.tmp").mkdirs());
    }

    @Override
    protected void tearDown() {
        deleteTree(mApp);
    }

    public void testTheRootIsTheAppsFilesDirectoryBesideItsCache() throws Exception {
        String root = KittyGraphicsProtocol.protocolTempRoot(new File(mApp, "cache").getPath(), "/elsewhere");
        assertEquals(new File(mApp, "files").getCanonicalPath(), root);
    }

    public void testWithoutAFilesDirectoryTheRootIsTmpdir() throws Exception {
        File tmp = new File(mApp, "files/usr/tmp");
        String root = KittyGraphicsProtocol.protocolTempRoot("/nowhere/cache", tmp.getPath());
        assertEquals(tmp.getCanonicalPath(), root);
        assertNull(KittyGraphicsProtocol.protocolTempRoot("/nowhere/cache", "/nowhere/tmp"));
        assertNull(KittyGraphicsProtocol.protocolTempRoot(null, null));
    }

    public void testAFileInTheHomesTmpIsAProtocolTempFile() throws Exception {
        String root = KittyGraphicsProtocol.protocolTempRoot(new File(mApp, "cache").getPath(), null);
        String home = new File(mApp, "files/home/.tmp/tty-graphics-protocol-px-1-0-1.rgba").getCanonicalPath();
        String prefix = new File(mApp, "files/usr/tmp/tty-graphics-protocol-1.rgba").getCanonicalPath();
        assertTrue(KittyGraphicsProtocol.isProtocolTempFile(home, root));
        assertTrue(KittyGraphicsProtocol.isProtocolTempFile(prefix, root));
    }

    public void testAFileWithoutTheMarkerOrOutsideTheRootIsNot() throws Exception {
        String root = KittyGraphicsProtocol.protocolTempRoot(new File(mApp, "cache").getPath(), null);
        String unmarked = new File(mApp, "files/home/.tmp/picture.rgba").getCanonicalPath();
        assertFalse(KittyGraphicsProtocol.isProtocolTempFile(unmarked, root));
        assertFalse(KittyGraphicsProtocol.isProtocolTempFile("/sdcard/tty-graphics-protocol-1.rgba", root));
    }

    private static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        //noinspection ResultOfMissingReturnValue
        file.delete();
    }
}
