package com.termux.ai;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.LayeredTaps.Tap;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tap-to-choose's front: combining the automatic subject with the tapped objects, deciding add or
 * remove, the taps saved in the choices, and Apply making the front again from the kept automatic
 * mask without any model.
 */
public class LayeredTapsTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    private static final byte ON = (byte) 255;

    /** A 4 x 1 plane with the given pixels set. */
    private static byte[] row(int... on) {
        byte[] plane = new byte[4];
        for (int i : on) plane[i] = ON;
        return plane;
    }

    @Test
    public void anAddedObjectJoinsTheFrontAndARemovedOneLeavesIt() {
        byte[] auto = row(0, 1);
        byte[] front = LayeredTaps.combine(auto, 4, 1,
            Arrays.asList(new Tap(1, 0.9f, 0.5f, true), new Tap(2, 0.1f, 0.5f, false)),
            Arrays.asList(row(3), row(0)));
        assertArrayEquals(row(1, 3), front);
        assertArrayEquals("the automatic mask is never changed", row(0, 1), auto);
    }

    @Test
    public void aLaterRemoveBeatsAnEarlierAddOnTheSamePixelsAndTheOrderMatters() {
        byte[] auto = row();
        List<byte[]> objects = Arrays.asList(row(1, 2), row(2));
        byte[] addThenRemove = LayeredTaps.combine(auto, 4, 1,
            Arrays.asList(new Tap(1, 0.5f, 0.5f, true), new Tap(2, 0.6f, 0.5f, false)), objects);
        assertArrayEquals(row(1), addThenRemove);
        byte[] removeThenAdd = LayeredTaps.combine(auto, 4, 1,
            Arrays.asList(new Tap(2, 0.6f, 0.5f, false), new Tap(1, 0.5f, 0.5f, true)),
            Arrays.asList(row(2), row(1, 2)));
        assertArrayEquals(row(1, 2), removeThenAdd);
    }

    @Test
    public void noTapsIsTheAutomaticSubjectAndAMissingObjectChangesNothing() {
        byte[] auto = row(2);
        assertArrayEquals(auto, LayeredTaps.combine(auto, 4, 1, Collections.<Tap>emptyList(),
            Collections.<byte[]>emptyList()));
        assertArrayEquals(auto, LayeredTaps.combine(auto, 4, 1,
            Collections.singletonList(new Tap(1, 0f, 0f, false)), Collections.<byte[]>singletonList(null)));
    }

    @Test
    public void aSoftObjectEdgeAddsAndRemovesByItsStrength() {
        byte[] auto = {(byte) 200, 0, 0, 0};
        byte[] soft = {(byte) 100, (byte) 100, 0, 0};
        byte[] added = LayeredTaps.combine(auto, 4, 1, Collections.singletonList(new Tap(1, 0f, 0f, true)),
            Collections.singletonList(soft));
        assertEquals(200, added[0] & 0xFF);
        assertEquals(100, added[1] & 0xFF);
        byte[] removed = LayeredTaps.combine(auto, 4, 1, Collections.singletonList(new Tap(1, 0f, 0f, false)),
            Collections.singletonList(soft));
        assertEquals(155, removed[0] & 0xFF);
    }

    @Test
    public void aTapInsideTheFrontRemovesAndOutsideAdds() {
        byte[] front = row(1);
        assertTrue(LayeredTaps.inFront(front, 4, 1, 0.3f, 0.5f));
        assertFalse(LayeredTaps.inFront(front, 4, 1, 0.9f, 0.5f));
        assertFalse(LayeredTaps.inFront(front, 4, 1, -1f, 0.5f));
    }

    @Test
    public void tapsAreSavedInTheChoicesAndAnOldFileReadsAsNone() {
        LayeredStore.Choices choices = new LayeredStore.Choices(LayeredStore.Front.SUBJECT, "ormbg", Float.NaN,
            false, true, 7L, true, LayeredStore.Clock.NEW_MAKE);
        assertTrue(choices.taps.isEmpty());
        assertFalse(choices.toJson().contains("taps"));
        List<Tap> taps = Arrays.asList(new Tap(1, 0.25f, 0.75f, true), new Tap(3, 0.5f, 0.5f, false));
        LayeredStore.Choices withTaps = choices.withTaps(taps, false);
        LayeredStore.Choices back = LayeredStore.Choices.parse(withTaps.toJson());
        assertNotNull(back);
        assertEquals(taps, back.taps);
        assertEquals("the clock is kept", LayeredStore.Clock.NEW_MAKE, back.clock);
        assertEquals("a clock change keeps the taps", taps, back.withClock(LayeredStore.Clock.OFF).taps);
        assertEquals(taps, back.madeNow().taps);
        String old = "{\"version\":1,\"front\":\"subject\",\"model\":\"ormbg\",\"empty\":false,\"made\":true,"
            + "\"createdAt\":5,\"hard\":true}";
        LayeredStore.Choices oldChoices = LayeredStore.Choices.parse(old);
        assertNotNull(oldChoices);
        assertTrue(oldChoices.taps.isEmpty());
    }

    @Test
    public void malformedSavedTapsAreSkipped() {
        String text = "[{\"id\":1,\"x\":0.1,\"y\":0.2,\"add\":false},{\"x\":0.5},{\"id\":-4,\"x\":0,\"y\":0},7]";
        List<Tap> taps = LayeredTaps.fromText(text);
        assertEquals(Collections.singletonList(new Tap(1, 0.1f, 0.2f, false)), taps);
        assertEquals(taps, LayeredTaps.fromText(LayeredTaps.toText(taps)));
        assertTrue(LayeredTaps.fromText("not json").isEmpty());
        assertEquals(2, LayeredTaps.nextId(taps));
        assertEquals(12, LayeredTaps.idOfFile("tap-12.png"));
        assertEquals(0, LayeredTaps.idOfFile("subject.png"));
    }

    // ---- Apply ---------------------------------------------------------------------------------

    /** Planes by file name; a written plane is readable back, the fill records what it was handed. */
    private static final class PlaneIo implements LayeredTapping.Io {
        final Map<String, LayeredImages.Gray> planes = new HashMap<>();
        @Nullable File filledWith;
        int fills;

        void put(@NonNull File file, @NonNull byte[] pixels, int w, int h) throws IOException {
            // A part file is renamed over its target, so it is filed under the target's name.
            planes.put(file.getName().replace(".part", ""), new LayeredImages.Gray(pixels, w, h));
            Files.write(file.toPath(), new byte[] {1});
        }

        @NonNull
        @Override
        public LayeredImages.Gray readGray(@NonNull File file) throws IOException {
            LayeredImages.Gray gray = planes.get(file.getName());
            if (gray == null) throw new IOException("no plane " + file.getName());
            return gray;
        }

        @Override
        public void writeGray(@NonNull File file, @NonNull byte[] pixels, int w, int h) throws IOException {
            put(file, pixels, w, h);
        }

        @Override
        public boolean fill(@NonNull File photo, @Nullable File mask, @NonNull File out, @NonNull File matteOut) {
            fills++;
            filledWith = mask;
            try {
                if (mask != null) Files.write(matteOut.toPath(), "matte".getBytes("UTF-8"));
                Files.write(out.toPath(), "filled".getBytes("UTF-8"));
            } catch (IOException e) {
                return false;
            }
            return true;
        }
    }

    private File madeDir(PlaneIo io) throws IOException {
        File dir = temp.newFolder("l1");
        Files.write(new File(dir, "photo.jpg").toPath(), new byte[] {1});
        Files.write(new File(dir, LayeredStore.DEPTH_FILE).toPath(), new byte[] {1});
        Files.write(new File(dir, LayeredStore.BACKGROUND_FILE).toPath(), new byte[] {1});
        io.put(new File(dir, LayeredStore.SUBJECT_FILE), row(0, 1), 4, 1);
        LayeredStore.writeChoices(dir, new LayeredStore.Choices(LayeredStore.Front.SUBJECT, "ormbg", Float.NaN,
            false, true, 7L, true, LayeredStore.Clock.NEW_MAKE));
        return dir;
    }

    @Test
    public void applyKeepsTheAutomaticMaskAndMakesTheFrontAgainFromTheTaps() throws IOException {
        PlaneIo io = new PlaneIo();
        File dir = madeDir(io);
        io.put(new File(dir, LayeredTaps.fileName(1)), row(2, 3), 4, 1);
        io.put(new File(dir, LayeredTaps.fileName(2)), row(0), 4, 1);
        io.put(new File(dir, LayeredTaps.fileName(5)), new byte[] {ON, ON}, 2, 1);
        List<Tap> taps = Arrays.asList(new Tap(1, 0.9f, 0.5f, true), new Tap(2, 0.1f, 0.5f, false));
        assertTrue(LayeredTapping.commitIn(dir, taps, io));
        assertArrayEquals("kept as made", row(0, 1), io.planes.get(LayeredStore.SUBJECT_AUTO_FILE).pixels);
        assertArrayEquals(row(1, 2, 3), io.planes.get(LayeredStore.SUBJECT_FILE).pixels);
        assertNotNull("the background is filled behind the new front", io.filledWith);
        LayeredStore.Choices saved = LayeredStore.readChoices(dir);
        assertNotNull(saved);
        assertEquals(taps, saved.taps);
        assertTrue(saved.made);
        assertEquals(LayeredStore.Clock.NEW_MAKE, saved.clock);
        assertFalse("an object no tap names is dropped", new File(dir, LayeredTaps.fileName(5)).exists());
        assertTrue(new File(dir, LayeredTaps.fileName(1)).exists());

        // Reset: back to the automatic subject, from the kept mask.
        assertTrue(LayeredTapping.commitIn(dir, Collections.<Tap>emptyList(), io));
        assertArrayEquals(row(0, 1), io.planes.get(LayeredStore.SUBJECT_FILE).pixels);
        assertTrue(LayeredStore.readChoices(dir).taps.isEmpty());
        assertFalse(new File(dir, LayeredTaps.fileName(1)).exists());
    }

    @Test
    public void applyWithTheSavedTapsDoesNothingAndAFrontRemovedWhollyIsEmpty() throws IOException {
        PlaneIo io = new PlaneIo();
        File dir = madeDir(io);
        assertTrue(LayeredTapping.commitIn(dir, Collections.<Tap>emptyList(), io));
        assertEquals(0, io.fills);
        assertFalse(new File(dir, LayeredStore.SUBJECT_AUTO_FILE).exists());
        io.put(new File(dir, LayeredTaps.fileName(1)), row(0, 1, 2, 3), 4, 1);
        assertTrue(LayeredTapping.commitIn(dir, Collections.singletonList(new Tap(1, 0f, 0f, false)), io));
        assertTrue(LayeredStore.readChoices(dir).empty);
        assertNull("an empty front fills nothing: the background is the photo", io.filledWith);
    }

    /** A depth map nearer to the right: cut at a half, its right half is in front. */
    private static final byte[] NEAR_RIGHT = {0, 0, ON, ON};

    @Test
    public void aDepthCutPhotoTakesTapsOverItsCut() throws IOException {
        PlaneIo io = new PlaneIo();
        File dir = madeDir(io);
        io.put(new File(dir, LayeredStore.DEPTH_FILE), NEAR_RIGHT, 4, 1);
        io.put(new File(dir, LayeredStore.SUBJECT_FILE), row(2, 3), 4, 1);
        LayeredStore.writeChoices(dir, new LayeredStore.Choices(LayeredStore.Front.DEPTH, "", 0.5f, false, true, 7L,
            true));
        io.put(new File(dir, LayeredTaps.fileName(1)), row(0), 4, 1);
        List<Tap> taps = Collections.singletonList(new Tap(1, 0f, 0f, true));
        assertTrue(LayeredTapping.commitIn(dir, taps, io));
        assertArrayEquals("the cut with the tapped object added", row(0, 2, 3),
            io.planes.get(LayeredStore.SUBJECT_FILE).pixels);
        LayeredStore.Choices saved = LayeredStore.readChoices(dir);
        assertEquals(LayeredStore.Front.DEPTH, saved.front);
        assertEquals(0.5f, saved.level, 0f);
        assertEquals(taps, saved.taps);
        assertFalse("no subject was found: none is kept", io.planes.containsKey(LayeredStore.SUBJECT_AUTO_FILE));
        assertFalse("and there is none to go back to", LayeredTapping.commitIn(dir, Float.NaN, taps, io));
    }

    @Test
    public void anOlderCutWithNoSavedLevelTakesTapsAtTheMapsOwnCut() throws IOException {
        PlaneIo io = new PlaneIo();
        File dir = madeDir(io);
        io.put(new File(dir, LayeredStore.DEPTH_FILE), NEAR_RIGHT, 4, 1);
        io.put(new File(dir, LayeredStore.SUBJECT_FILE), row(2, 3), 4, 1);
        LayeredStore.writeChoices(dir, new LayeredStore.Choices(LayeredStore.Front.DEPTH, "", Float.NaN, false, true,
            7L, true));
        io.put(new File(dir, LayeredTaps.fileName(1)), row(0), 4, 1);
        assertTrue(LayeredTapping.commitIn(dir, Collections.singletonList(new Tap(1, 0f, 0f, true)), io));
        assertArrayEquals(row(0, 2, 3), io.planes.get(LayeredStore.SUBJECT_FILE).pixels);
        assertEquals(LayeredRecut.defaultLevel(NEAR_RIGHT), LayeredStore.readChoices(dir).level, 0f);
    }

    @Test
    public void theSliderCutsASubjectPhotoAndTheSubjectFoundComesBack() throws IOException {
        PlaneIo io = new PlaneIo();
        File dir = madeDir(io);
        io.put(new File(dir, LayeredStore.DEPTH_FILE), NEAR_RIGHT, 4, 1);
        assertTrue(LayeredTapping.commitIn(dir, 0.5f, null, io));
        assertArrayEquals("the depth cut is the front", row(2, 3), io.planes.get(LayeredStore.SUBJECT_FILE).pixels);
        assertArrayEquals("the subject found is kept beside it", row(0, 1),
            io.planes.get(LayeredStore.SUBJECT_AUTO_FILE).pixels);
        LayeredStore.Choices cut = LayeredStore.readChoices(dir);
        assertEquals(LayeredStore.Front.DEPTH, cut.front);
        assertEquals(0.5f, cut.level, 0f);
        assertEquals("the model that found the subject is still named", "ormbg", cut.model);
        assertTrue(cut.foundSubject());
        int fills = io.fills;
        assertTrue("the same level again writes nothing", LayeredTapping.commitIn(dir, 0.5f, null, io));
        assertEquals(fills, io.fills);

        // The reset arrow: the subject found is the front again.
        assertTrue(LayeredTapping.commitIn(dir, Float.NaN, Collections.<Tap>emptyList(), io));
        assertArrayEquals(row(0, 1), io.planes.get(LayeredStore.SUBJECT_FILE).pixels);
        LayeredStore.Choices back = LayeredStore.readChoices(dir);
        assertEquals(LayeredStore.Front.SUBJECT, back.front);
        assertTrue(Float.isNaN(back.level));
    }

    @Test
    public void aTapOnWhatAnEarlierTapChangedTakesThatTapBack() {
        byte[] base = row(1);
        List<Tap> taps = Arrays.asList(new Tap(1, 0.9f, 0f, true), new Tap(2, 0.3f, 0f, false));
        // Tap 1 put pixels 2 and 3 in front; tap 2 took pixel 1 (the base's) out.
        List<byte[]> objects = Arrays.asList(row(2, 3), row(1));
        assertEquals("on what tap 1 added", 0, LayeredTaps.undoneBy(base, 4, 1, taps, objects, 0.6f, 0f));
        assertEquals("on what tap 2 removed", 1, LayeredTaps.undoneBy(base, 4, 1, taps, objects, 0.3f, 0f));
        assertEquals("on a place no tap touched", -1, LayeredTaps.undoneBy(base, 4, 1, taps, objects, 0.1f, 0f));
        // An add over what the base already has in front is not why it is in front: a tap there is its own.
        List<Tap> over = Collections.singletonList(new Tap(1, 0.3f, 0f, true));
        assertEquals(-1, LayeredTaps.undoneBy(base, 4, 1, over, Collections.singletonList(row(1, 2)), 0.3f, 0f));
        assertEquals(0, LayeredTaps.undoneBy(base, 4, 1, over, Collections.singletonList(row(1, 2)), 0.6f, 0f));
        // The latest tap that decides the place is the one taken back.
        List<Tap> twice = Arrays.asList(new Tap(1, 0.9f, 0f, true), new Tap(2, 0.9f, 0f, false),
            new Tap(3, 0.9f, 0f, true));
        List<byte[]> same = Arrays.asList(row(3), row(3), row(3));
        assertEquals(2, LayeredTaps.undoneBy(base, 4, 1, twice, same, 0.9f, 0f));
    }

    @Test
    public void aDecoderObjectIsFittedToTheMasksSize() {
        byte[] fitted = LayeredTaps.fit(new byte[] {0, ON}, 2, 1, 4, 1);
        assertEquals(4, fitted.length);
        assertEquals(0, fitted[0] & 0xFF);
        assertEquals(255, fitted[3] & 0xFF);
        byte[] same = row(1);
        assertTrue(same == LayeredTaps.fit(same, 4, 1, 4, 1));
    }

    @Test
    public void undoneTapsLeaveNoObjects() throws IOException {
        File dir = temp.newFolder("d");
        for (String name : new String[] {"tap-1.png", "tap-2.png", "subject.png", "tap-x.png"}) {
            Files.write(new File(dir, name).toPath(), new byte[] {1});
        }
        LayeredTapping.dropUnused(dir, new ArrayList<>(Collections.singletonList(new Tap(2, 0f, 0f, true))));
        assertFalse(new File(dir, "tap-1.png").exists());
        assertTrue(new File(dir, "tap-2.png").exists());
        assertTrue(new File(dir, "subject.png").exists());
    }
}
