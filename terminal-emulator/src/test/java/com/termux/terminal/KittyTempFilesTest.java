package com.termux.terminal;

import junit.framework.TestCase;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.Executor;

/** A picture file handed over leaves its path at once, and its data is deleted on another thread. */
public class KittyTempFilesTest extends TestCase {

    private final Queue<Runnable> mWork = new ArrayDeque<>();
    private Executor mOwnDeleter;
    private File mDir;

    @Override
    protected void setUp() throws Exception {
        mOwnDeleter = KittyTempFiles.deleter;
        KittyTempFiles.deleter = mWork::add;
        mDir = Files.createTempDirectory("kitty-temp-files").toFile();
    }

    @Override
    protected void tearDown() {
        KittyTempFiles.deleter = mOwnDeleter;
        runWork();
        for (File left : mDir.listFiles()) assertTrue(left.delete());
        assertTrue(mDir.delete());
    }

    private void runWork() {
        for (Runnable work; (work = mWork.poll()) != null; ) work.run();
    }

    private File write(String name, int... bytes) throws Exception {
        byte[] data = new byte[bytes.length];
        for (int i = 0; i < data.length; i++) data[i] = (byte) bytes[i];
        return Files.write(new File(mDir, name).toPath(), data).toFile();
    }

    public void testTheFileLeavesItsPathAtOnceAndItsDataLater() throws Exception {
        File file = write("tty-graphics-protocol-1", 1, 2, 3);
        assertTrue(KittyTempFiles.delete(file));
        assertFalse(file.exists());
        assertEquals(1, mDir.list().length);
        runWork();
        assertEquals(0, mDir.list().length);
    }

    /** A program that writes every picture to one path loses none of them to a late delete. */
    public void testTheNextPictureAtTheSamePathStays() throws Exception {
        File file = write("tty-graphics-protocol-1", 1);
        assertTrue(KittyTempFiles.delete(file));
        write("tty-graphics-protocol-1", 2);
        assertTrue(KittyTempFiles.delete(file));
        write("tty-graphics-protocol-1", 3);
        runWork();
        assertEquals(1, mDir.list().length);
        assertEquals(3, Files.readAllBytes(file.toPath())[0]);
    }

    /** A name with no room for more is deleted on the spot. */
    public void testAFileThatCannotBeRenamedIsDeletedAtOnce() throws Exception {
        StringBuilder name = new StringBuilder("tty-graphics-protocol-");
        while (name.length() < 255) name.append('x');
        File file = write(name.toString(), 1);
        assertTrue(KittyTempFiles.delete(file));
        assertTrue(mWork.isEmpty());
        assertEquals(0, mDir.list().length);
    }

    /** Named instead of a picture, a program's folder keeps its place and what is in it. */
    public void testAFolderStaysWhereItIs() throws Exception {
        File file = write("tty-graphics-protocol-1", 1);
        assertFalse(KittyTempFiles.delete(mDir));
        assertFalse("left to the library, which cannot delete it either",
            KittyTempFiles.delete(mDir.getPath().getBytes(StandardCharsets.UTF_8)));
        assertTrue(file.exists());
        assertTrue(mWork.isEmpty());
    }

    public void testAMissingFileIsNotDeleted() {
        assertFalse(KittyTempFiles.delete(new File(mDir, "tty-graphics-protocol-none")));
        assertTrue(mWork.isEmpty());
    }

    public void testThePathComesAsBytesFromTheLibrary() throws Exception {
        File file = write("tty-graphics-protocol-\u0635\u0648\u0631\u0629", 1);
        assertTrue(KittyTempFiles.delete(file.getPath().getBytes(StandardCharsets.UTF_8)));
        assertFalse(file.exists());
        assertEquals(1, mWork.size());
    }
}
