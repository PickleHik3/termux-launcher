package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.termux.ai.LayeredStore.Choices;
import com.termux.ai.LayeredStore.Front;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

/** Where a Layered photo's files live, what a folder holds and what removing it takes. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class LayeredStoreTest {
    private final Context context = ApplicationProvider.getApplicationContext();

    private File folder(String id, String... names) throws IOException {
        File dir = LayeredStore.dir(context, id);
        assertTrue(dir.isDirectory() || dir.mkdirs());
        for (String name : names) Files.write(new File(dir, name).toPath(), new byte[] {1, 2, 3});
        return dir;
    }

    @Test(expected = IllegalArgumentException.class)
    public void anUnsafeIdIsRefused() {
        LayeredStore.dir(context, "../x");
    }

    @Test
    public void everyMakeGetsANewSafeId() {
        String a = LayeredStore.newId();
        assertTrue(a.startsWith("l"));
        assertTrue(LayeredStore.safeName(a));
        // Ids made in different milliseconds differ; two in one millisecond may collide only by chance.
        boolean differ = false;
        for (int i = 0; i < 50 && !differ; i++) differ = !a.equals(LayeredStore.newId());
        assertTrue(differ);
    }

    @Test
    public void choicesRoundTripAndAFutureSchemaReadsAsNotMade() {
        Choices depthCut = new Choices(Front.DEPTH, "", 0.42f, false, true, 123L);
        Choices back = Choices.parse(depthCut.toJson());
        assertNotNull(back);
        assertEquals(Front.DEPTH, back.front);
        assertEquals(0.42f, back.level, 1e-6f);
        assertTrue(back.made);
        assertEquals(123L, back.createdAtMs);
        Choices subject = Choices.parse(new Choices(Front.SUBJECT, "ormbg", Float.NaN, true, false, 1L).toJson());
        assertEquals("ormbg", subject.model);
        assertTrue(Float.isNaN(subject.level));
        assertTrue(subject.empty);
        assertFalse(subject.made);
        assertFalse(back.hard);
        assertTrue(Choices.parse(new Choices(Front.SUBJECT, "ormbg", Float.NaN, false, true, 1L, true).toJson()).hard);
        assertFalse(Choices.parse("{\"version\":1,\"made\":true}").hard);
        assertNull(Choices.parse("{\"version\":2,\"made\":true}"));
        assertNull(Choices.parse("not json"));
        assertNull(Choices.parse(null));
    }

    @Test
    public void aFolderListsWhatItAlreadyHoldsSoAMakeCanResume() throws Exception {
        File dir = folder("lh1", "photo.jpg", "depth.png");
        assertEquals(Arrays.asList("depth.png"), LayeredStore.held(dir));
        Files.write(new File(dir, "subject.png").toPath(), new byte[0]);
        assertEquals(Arrays.asList("depth.png"), LayeredStore.held(dir));
        Files.write(new File(dir, "subject.png").toPath(), new byte[] {1});
        assertEquals(Arrays.asList("depth.png", "subject.png"), LayeredStore.held(dir));
        assertEquals("photo.jpg", LayeredStore.photoIn(dir).getName());
        assertFalse(LayeredStore.isMade(dir));
    }

    @Test
    public void aMadePhotoNeedsTheThreeLayersAndChoicesThatSaySo() throws Exception {
        File dir = folder("lm1", "photo.png", "depth.png", "subject.png", "background.png");
        LayeredStore.writeChoices(dir, new Choices(Front.SUBJECT, "u2net", Float.NaN, false, false, 5L));
        assertFalse(LayeredStore.isMade(dir));
        LayeredStore.writeChoices(dir, new Choices(Front.SUBJECT, "u2net", Float.NaN, false, true, 5L));
        assertTrue(LayeredStore.isMade(dir));
        assertTrue(new File(dir, "choices.json").isFile());
        assertFalse(new File(dir, "choices.json.tmp").exists());
        assertTrue(new File(dir, "background.png").delete());
        assertFalse(LayeredStore.isMade(dir));
    }

    @Test
    public void theListHoldsOnlyMadePhotosNewestFirstAndDeleteRemovesTheFolder() throws Exception {
        File old = folder("lo", "depth.png", "subject.png", "background.png");
        LayeredStore.writeChoices(old, new Choices(Front.DEPTH, "", 0.3f, false, true, 10L));
        File fresh = folder("lf", "depth.png", "subject.png", "background.png");
        LayeredStore.writeChoices(fresh, new Choices(Front.SUBJECT, "ormbg", Float.NaN, false, true, 20L));
        folder("lp", "photo.png", "depth.png");
        List<LayeredStore.Entry> list = LayeredStore.list(context);
        assertEquals(2, list.size());
        assertEquals("lf", list.get(0).id);
        assertEquals("lo", list.get(1).id);

        assertTrue(LayeredStore.delete(context, "lf"));
        assertFalse(fresh.exists());
        assertEquals(1, LayeredStore.list(context).size());
        assertTrue(LayeredStore.delete(context, "never-made"));
    }

    @Test
    public void unfinishedFoldersGoExceptTheOneBeingRetried() throws Exception {
        File made = folder("lmade", "depth.png", "subject.png", "background.png");
        LayeredStore.writeChoices(made, new Choices(Front.SUBJECT, "ormbg", Float.NaN, false, true, 1L));
        File failedA = folder("lfa", "photo.png");
        File failedB = folder("lfb", "photo.png", "depth.png");
        LayeredStore.deleteUnfinishedIn(LayeredStore.root(context), "lfb");
        assertTrue(made.isDirectory());
        assertFalse(failedA.exists());
        assertTrue(failedB.isDirectory());
        LayeredStore.deleteUnfinishedIn(LayeredStore.root(context), null);
        assertFalse(failedB.exists());
        assertTrue(made.isDirectory());
    }

    @Test
    public void theChoicesKeepOnlyThePhotosFrontAndAnOldFileStillShowsItsLook() throws Exception {
        // The look (clock, tilt, strength, lock) is the launcher's now: the choices never write it.
        String json = new Choices(Front.SUBJECT, "u2net", Float.NaN, false, true, 7L, true).toJson();
        for (String key : new String[] {"clock", "tilt", "parallax", "lock"}) {
            assertFalse(key, new org.json.JSONObject(json).has(key));
        }
        // A file from before still reads as choices, and its old look stays readable for the seed.
        File dir = folder("old1");
        String old = "{\"version\":1,\"front\":\"subject\",\"model\":\"ormbg\",\"made\":true,"
            + "\"createdAt\":5,\"hard\":true,\"tilt\":true,\"clock\":{\"on\":true,\"face\":\"slab\"}}";
        Files.write(new File(dir, LayeredStore.CHOICES_FILE).toPath(), old.getBytes(StandardCharsets.UTF_8));
        Choices read = LayeredStore.readChoices(dir);
        assertNotNull(read);
        assertEquals("ormbg", read.model);
        org.json.JSONObject raw = LayeredStore.readChoicesJson(dir);
        assertNotNull(raw);
        assertTrue(raw.getBoolean("tilt"));
        assertEquals("slab", raw.getJSONObject("clock").getString("face"));
        assertNull(LayeredStore.readChoicesJson(folder("none")));
    }

    /** A made Layered photo of {@code photo}'s bytes whose choices were last written at {@code at}. */
    private File madeOf(String id, byte[] photo, long at, boolean made) throws IOException {
        File dir = folder(id, "depth.png", "subject.png", "background.png");
        Files.write(new File(dir, "photo.img").toPath(), photo);
        LayeredStore.writeChoices(dir, new Choices(Front.SUBJECT, "ormbg", Float.NaN, false, made, 1L, true));
        assertTrue(new File(dir, LayeredStore.CHOICES_FILE).setLastModified(at));
        return dir;
    }

    @Test
    public void aPhotoFindsTheLayersMadeOfItsOwnBytes() throws IOException {
        byte[] gate = new byte[70_000];
        for (int i = 0; i < gate.length; i++) gate[i] = (byte) (i * 31);
        byte[] other = gate.clone();
        other[69_999] ^= 1;
        File root = LayeredStore.root(context);
        File photo = new File(context.getCacheDir(), "picked.png");
        Files.write(photo.toPath(), gate);
        assertNull("nothing made yet", LayeredStore.madeFromIn(root, photo, ""));

        madeOf("lold", gate, 10_000L, true);
        madeOf("lused", gate, 30_000L, true);
        madeOf("lleft", gate, 20_000L, true);
        madeOf("lother", other, 40_000L, true);
        madeOf("lshort", Arrays.copyOf(gate, 100), 50_000L, true);
        madeOf("lhalf", gate, 60_000L, false);
        File torn = madeOf("ltorn", gate, 70_000L, true);
        assertTrue(new File(torn, "background.png").delete());
        assertEquals("of these very bytes, the one whose choices were written last", "lused",
            LayeredStore.madeFromIn(root, photo, ""));
        assertEquals("the wallpaper now wins over a later one", "lold", LayeredStore.madeFromIn(root, photo, "lold"));
        assertEquals("a preferred one of another photo does not", "lused",
            LayeredStore.madeFromIn(root, photo, "lother"));

        Files.write(photo.toPath(), other);
        assertEquals("one byte apart is another photo", "lother", LayeredStore.madeFromIn(root, photo, ""));
        Files.write(photo.toPath(), new byte[0]);
        assertNull(LayeredStore.madeFromIn(root, photo, ""));
        assertNull(LayeredStore.madeFromIn(root, new File(context.getCacheDir(), "gone.png"), ""));
    }

    @Test
    public void pruningRemovesOnlyOldMadeOnesNobodyKeeps() throws IOException {
        File root = LayeredStore.root(context);
        File kept = madeOf("lkept", new byte[] {1}, 10_000L, true);
        File old = madeOf("lold", new byte[] {2}, 10_000L, true);
        File fresh = madeOf("lfresh", new byte[] {3}, 90_000L, true);
        File unfinished = madeOf("lhalf", new byte[] {4}, 10_000L, false);
        assertEquals(1, LayeredStore.pruneIn(root, new java.util.HashSet<>(Arrays.asList("lkept")), 50_000L));
        assertTrue(kept.isDirectory());
        assertFalse(old.exists());
        assertTrue("written since: it may still be set", fresh.isDirectory());
        assertTrue("a make that is not finished is not this one's to remove", unfinished.isDirectory());
        assertEquals(0, LayeredStore.pruneIn(new File(root, "nowhere"), new java.util.HashSet<String>(), 50_000L));
    }

    @Test
    public void edgesSurviveARoundTripAndAnOldFileHasNone() {
        Choices made = new Choices(Front.SUBJECT, "ormbg", Float.NaN, false, true, 1L, true)
            .withEdges(LayeredLayers.EDGES);
        assertEquals(LayeredLayers.EDGES, Choices.parse(made.toJson()).edges);
        assertEquals(0, Choices.parse("{\"version\":1,\"made\":true,\"front\":\"subject\"}").edges);
    }

    @Test
    public void aChangedFrontKeepsEveryOtherChoice() {
        Choices made = new Choices(Front.SUBJECT, "ormbg", Float.NaN, false, true, 1L, true,
            java.util.Collections.<LayeredTaps.Tap>emptyList(), LayeredLayers.EDGES);
        Choices cut = made.withFront(Front.DEPTH, 0.4f, false, java.util.Collections.<LayeredTaps.Tap>emptyList());
        assertEquals(Front.DEPTH, cut.front);
        assertEquals(0.4f, cut.level, 1e-6f);
        assertEquals("ormbg", cut.model);
        assertTrue(cut.made);
        assertEquals(1L, cut.createdAtMs);
        assertEquals(LayeredLayers.EDGES, cut.edges);
    }
}
