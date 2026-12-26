package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Package commands typed in the terminal wait for the launcher's install, unless the user says otherwise. */
public class AptLockWaitTest {

    @Rule public final TemporaryFolder prefix = new TemporaryFolder();

    @Test public void aptGetsItsWaitOnceAndAnEditedOneStays() throws Exception {
        AptLockWait.write(prefix.getRoot());
        assertFalse("no apt here, nothing written", new File(prefix.getRoot(), "etc").exists());

        File file = new File(prefix.getRoot(), AptLockWait.FILE);
        assertTrue(file.getParentFile().mkdirs());
        AptLockWait.write(prefix.getRoot());
        assertTrue(text(file).contains("DPkg::Lock::Timeout \"600\";"));

        Files.write(file.toPath(), "mine".getBytes(StandardCharsets.UTF_8));
        AptLockWait.write(prefix.getRoot());
        assertEquals("mine", text(file));
    }

    private static String text(File file) throws Exception {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }
}
