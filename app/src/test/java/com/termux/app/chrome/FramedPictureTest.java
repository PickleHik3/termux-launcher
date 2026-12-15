package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.Application;
import android.os.Build;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

/** A picture and its home view record travel, move and go as one, and never leave a stale record. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class FramedPictureTest {

    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    private static WallCanvasRecord record(int left) {
        return new WallCanvasRecord(1800, 2472, new int[] {left, 36, left + 1080, 2436}, 0, 0, null);
    }

    private File framed(String name, String bytes, WallCanvasRecord record) throws IOException {
        File picture = temporary.newFile(name);
        Files.write(picture.toPath(), bytes.getBytes(StandardCharsets.UTF_8));
        if (record != null) assertTrue(WallCanvasRecord.write(picture, record));
        return picture;
    }

    private static String text(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private static WallCanvasRecord recordOf(File picture) {
        return WallCanvasRecord.read(picture, 1800, 2472);
    }

    private void assertNoLeftovers() {
        String[] names = temporary.getRoot().list();
        for (String name : names) {
            assertFalse("a staged file was left: " + name,
                name.endsWith(".part") || name.endsWith(".old"));
        }
    }

    @Test
    public void aCopyCarriesThePictureAndItsRecord() throws IOException {
        File from = framed("from.png", "A", record(54));
        File to = temporary.newFile("to.png");
        FramedPicture.copy(from, to);
        assertEquals("A", text(to));
        assertEquals(record(54), recordOf(to));
        assertTrue("the source is untouched", from.isFile() && recordOf(from) != null);
        assertNoLeftovers();
    }

    @Test
    public void aCopyOfABarePictureClearsTheTargetsStaleRecord() throws IOException {
        File from = framed("bare.png", "B", null);
        File to = framed("to.png", "old", record(54));
        FramedPicture.copy(from, to);
        assertEquals("B", text(to));
        assertFalse(WallCanvasRecord.fileFor(to).exists());
        assertNoLeftovers();
    }

    @Test
    public void aCopyOntoAFreshNameWorksAndOntoItselfChangesNothing() throws IOException {
        File from = framed("from.png", "A", record(54));
        File fresh = new File(temporary.getRoot(), "fresh.png");
        FramedPicture.copy(from, fresh);
        assertEquals(record(54), recordOf(fresh));
        FramedPicture.copy(from, from);
        assertEquals("A", text(from));
        assertEquals(record(54), recordOf(from));
    }

    @Test
    public void aCopyThatFailsLeavesTheTargetWhole() throws IOException {
        File to = framed("to.png", "kept", record(54));
        try {
            FramedPicture.copy(new File(temporary.getRoot(), "missing.png"), to);
            fail("a missing picture cannot be copied");
        } catch (IOException expected) {
            // the target and its record stay as they were
        }
        assertEquals("kept", text(to));
        assertEquals(record(54), recordOf(to));
        assertNoLeftovers();
    }

    @Test
    public void aMoveTakesTheRecordAndLeavesNothingBehind() throws IOException {
        File from = framed("from.png", "A", record(54));
        File to = framed("to.png", "old", record(0));
        assertTrue(FramedPicture.move(from, to));
        assertEquals("A", text(to));
        assertEquals(record(54), recordOf(to));
        assertFalse(from.exists());
        assertFalse(WallCanvasRecord.fileFor(from).exists());
        assertNoLeftovers();
    }

    @Test
    public void aMoveOfABarePictureClearsTheTargetsStaleRecord() throws IOException {
        File from = framed("bare.png", "B", null);
        File to = framed("to.png", "old", record(54));
        assertTrue(FramedPicture.move(from, to));
        assertEquals("B", text(to));
        assertFalse(WallCanvasRecord.fileFor(to).exists());
        assertNoLeftovers();
    }

    @Test
    public void aMoveThatFailsLeavesTheTargetWhole() throws IOException {
        File to = framed("to.png", "kept", record(54));
        assertFalse(FramedPicture.move(new File(temporary.getRoot(), "missing.png"), to));
        assertEquals("kept", text(to));
        assertEquals(record(54), recordOf(to));
        assertNoLeftovers();
    }

    @Test
    public void aDeleteRemovesBoth() throws IOException {
        File picture = framed("p.png", "A", record(54));
        FramedPicture.delete(picture);
        assertFalse(picture.exists());
        assertFalse(WallCanvasRecord.fileFor(picture).exists());
        FramedPicture.delete(picture);
    }

    @Test
    public void carryingTheFramingAloneFollowsTheSameRule() throws IOException {
        File from = framed("from.png", "A", record(54));
        File to = framed("to.png", "B", record(0));
        FramedPicture.carryFraming(from, to);
        assertEquals("B", text(to));
        assertEquals(record(54), recordOf(to));
        File bare = framed("bare.png", "C", null);
        FramedPicture.carryFraming(bare, to);
        assertFalse(WallCanvasRecord.fileFor(to).exists());
        assertEquals("B", text(to));
        assertNoLeftovers();
    }

    @Test
    public void filesNameThePictureAndItsRecord() throws IOException {
        File picture = temporary.newFile("p.png");
        assertEquals(Arrays.asList(picture, WallCanvasRecord.fileFor(picture)),
            Arrays.asList(FramedPicture.files(picture)));
    }
}
