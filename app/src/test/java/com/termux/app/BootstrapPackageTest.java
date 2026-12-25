package com.termux.app;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class BootstrapPackageTest {

    private static final byte[] BASE = "abc".getBytes(StandardCharsets.UTF_8);
    private static final String BASE_SHA256 = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void onlyTheExpectedFileIsKept() throws Exception {
        File file = new File(folder.getRoot(), "bootstrap.zip");
        BootstrapPackage.save(new ByteArrayInputStream(BASE), file, BASE_SHA256);
        assertArrayEquals(BASE, Files.readAllBytes(file.toPath()));

        byte[] cutShort = "ab".getBytes(StandardCharsets.UTF_8);
        assertThrows(IOException.class,
            () -> BootstrapPackage.save(new ByteArrayInputStream(cutShort), file, BASE_SHA256));
        assertFalse(file.exists());
    }
}
