package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.SystemClock;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.chrome.scene.ShaderSafety;
import com.termux.app.chrome.scene.ShaderStore;
import com.termux.app.chrome.scene.WallpaperMotion;
import com.termux.app.chrome.wallpaper.WallpaperCardRig.Page;
import com.termux.app.journal.EditJournal;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.nio.file.Files;
import java.util.Map;
import java.util.Random;

/**
 * A shader's Apply and Delete on edit mode's Wallpaper card, through a whole visit: Undo and Discard take them back,
 * Done keeps them, and any other way out loses neither a shader nor what was written in one. Waves plays when the card
 * opens. Any order of them among the other kinds of step is {@code WidgetAddReplaceUndoTest}'s.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, qualifiers = "w411dp-h891dp-xxhdpi", application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class VisitShadersTest {

    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private Activity mActivity;
    private EditJournal mJournal;
    private WallpaperCardRig mCard;
    private Map<String, String> mOpened;
    private String mWaves, mRain;

    @Before
    public void open() throws Exception {
        mActivity = Robolectric.buildActivity(Activity.class).setup().get();
        mJournal = new EditJournal();
        openCard();
        mWaves = mCard.saved("0waves");
        mRain = mCard.saved("0rain");
        assertNotNull(mOpened.get("shader 0waves"));
    }

    /** Waves has a photo and a made depth, each of one byte. */
    private void openCard() throws Exception {
        mCard = new WallpaperCardRig(mActivity, tmp.newFolder(), mJournal);
        ShaderStore.writeMeta(mActivity, "0waves", new ShaderStore.Meta("Waves", ShaderSafety.Quality.HALF, 30, "texture",
            ShaderStore.MADE_DEPTH_FILE));
        write("texture", 1);
        write(ShaderStore.MADE_DEPTH_FILE, 2);
        mCard.show(Page.SHADER);
        mOpened = mCard.state();
    }

    private void write(@NonNull String picture, int bytes) throws Exception {
        Files.write(new File(ShaderStore.shaderDir(mActivity, "0waves"), picture).toPath(), new byte[] {(byte) bytes});
    }

    private int read(@NonNull String picture) throws Exception {
        return Files.readAllBytes(new File(ShaderStore.shaderDir(mActivity, "0waves"), picture).toPath())[0];
    }

    @After
    public void close() throws Exception {
        mCard.close();
        File left = VisitShaders.root(mActivity);
        String[] copies = left.list();
        assertEquals("no copy of before outlives the visit", 0, copies == null ? 0 : copies.length);
    }

    private void apply(@NonNull String name, @NonNull String says) throws Exception {
        assertTrue(name, mCard.openEditor(name, says));
        mCard.press("Apply");
    }

    private void delete(@NonNull String name) throws Exception {
        assertTrue(name, mCard.openEditor(name, ""));
        mCard.press("Delete");
    }

    private void undo() throws Exception {
        assertTrue(mJournal.undo());
        mCard.settle();
    }

    private void discard() throws Exception {
        assertFalse(EditJournal.RevertResult.REFUSED.equals(mJournal.revert()));
        mCard.leave(false);
    }

    @Test
    public void undoTakesEachApplyBackAndDoneKeepsTheLast() throws Exception {
        apply("Waves", "one");
        String one = mCard.saved("0waves");
        assertNotEquals(mWaves, one);
        apply("Waves", "two");
        assertEquals("two steps", 2, mJournal.changes());
        undo();
        assertEquals(one, mCard.saved("0waves"));
        undo();
        assertEquals(mOpened, mCard.state());
        assertFalse("nothing is left to set", mJournal.canUndo());

        apply("Waves", "three");
        String three = mCard.saved("0waves");
        mCard.leave(true);
        assertEquals(three, mCard.saved("0waves"));
    }

    /** A picked photo lies over the saved one of its name before the Apply; Undo and an editor left without one bring that back. */
    @Test
    public void thePictureThatWasThereComesBack() throws Exception {
        assertTrue(mCard.openEditor("Waves", "one"));
        mCard.pick("0waves", 3);
        assertEquals("it took the name", 3, read("texture"));
        mCard.press("Apply");
        Map<String, String> one = mCard.state();
        assertTrue(mCard.openEditor("Waves", "two"));
        mCard.pick("0waves", 4);
        mCard.press("Apply");
        assertEquals(4, read("texture"));
        undo();
        assertEquals(one, mCard.state());
        undo();
        assertEquals(mOpened, mCard.state());

        assertTrue(mCard.openEditor("Waves", "three"));
        mCard.pick("0waves", 5);
        mCard.closeEditor();
        assertEquals(mOpened, mCard.state());
        assertTrue(mCard.openEditor("Waves", "four"));
        mCard.pick("0waves", 6);
        mCard.leave(true);
        assertEquals("Done with the editor open applies nothing", 1, read("texture"));
    }

    /** Send to AI saved the shader while its editor held a picked photo: closing that editor does not take it away. */
    @Test
    public void whatWasSavedFromElsewhereStays() throws Exception {
        assertTrue(mCard.openEditor("Waves", "one"));
        mCard.pick("0waves", 3);
        ShaderStore.writeSource(mActivity, "0waves", "from the notification");
        mCard.closeEditor();
        assertEquals("from the notification", mCard.saved("0waves"));
        assertEquals(3, read("texture"));
    }

    /** No room for a copy: what the visit found stays, and no Undo puts anything over it. */
    @Test
    public void aPutBackThatCannotCopyLosesNothing() throws Exception {
        apply("Waves", "one");
        apply("Waves", "two");
        File inTheWay = new File(ShaderStore.shaderDir(mActivity, "0waves"), ShaderStore.SOURCE_FILE + ".tmp");
        assertTrue(inTheWay.mkdir());
        mJournal.revertAsStep();
        mCard.settle();
        assertEquals(mWaves, mCard.saved("0waves"));
        while (mJournal.canUndo()) {
            undo();
            assertEquals(mWaves, mCard.saved("0waves"));
        }
        discard();
        assertEquals(mOpened, mCard.state());
    }

    /** The list on screen follows Revert, and an editor stays open unless it is its own shader that goes back. */
    @Test
    public void thePagesShowWhatIsSaved() throws Exception {
        delete("Rain");
        assertFalse(mCard.controls().containsKey(pencil("Rain")));
        mJournal.revertAsStep();
        mCard.settle();
        assertTrue("back on the list", mCard.controls().containsKey(pencil("Rain")));

        mCard.press("Rain");
        assertTrue(mCard.openEditor("Waves", "typed"));
        undo();
        assertNotNull("another shader's step", mCard.editing());
        assertTrue(mCard.editing().endsWith("typed"));
        mCard.press("Apply");
        assertTrue(mCard.openEditor("Waves", "more"));
        undo();
        assertNull("its own", mCard.editing());
    }

    @NonNull
    private String pencil(@NonNull String name) {
        return mActivity.getString(R.string.shader_edit_named, name);
    }

    /** Apply waits for the shader to be checked, and the page is left before: only Discard drops it. */
    @Test
    public void anApplyStillOnItsWayIsDroppedByDiscardAlone() throws Exception {
        applySlowly();
        discard();
        assertEquals(mOpened, mCard.state());
        for (boolean kept : new boolean[] {false, true}) {
            mCard.close();
            mJournal = new EditJournal();
            openCard();
            applySlowly();
            mCard.leave(kept);
            assertTrue(mCard.saved("0waves").endsWith("late"));
            assertEquals("with the photo picked for it", 7, read("texture"));
        }
    }

    private void applySlowly() throws Exception {
        assertTrue(mCard.openEditor("Waves", "late"));
        mCard.pick("0waves", 7);
        WallpaperLiveHost.IO.execute(() -> SystemClock.sleep(300));
        mCard.controls().get("Apply").performClick();
    }

    /** It plays, and was not the one that did: one step for both. */
    @Test
    public void anApplyThatAlsoChangesWhatPlaysIsOneStep() throws Exception {
        apply("Rain", "one");
        assertEquals(1, mJournal.changes());
        assertNotEquals(mOpened.get("plays"), mCard.state().get("plays"));
        undo();
        assertEquals(mOpened, mCard.state());
        assertEquals(mRain, mCard.saved("0rain"));
    }

    @Test
    public void aDeletedShaderLeavesAtOnceAndUndoBringsItBack() throws Exception {
        delete("Rain");
        assertNull("no question, and it is off the list", mCard.state().get("shader 0rain"));
        assertEquals("what plays stays", mOpened.get("plays"), mCard.state().get("plays"));
        assertFalse(mCard.openEditor("Rain", ""));
        undo();
        assertEquals(mOpened, mCard.state());
        assertTrue(mCard.openEditor("Rain", ""));
    }

    @Test
    public void theOneThatPlaysMakesRoomForThePhotoAndPlaysAgainWithUndo() throws Exception {
        delete("Waves");
        assertEquals(1, mJournal.changes());
        assertEquals("photo", mCard.state().get("plays"));
        undo();
        assertEquals(mOpened, mCard.state());
        assertEquals(mWaves, mCard.saved("0waves"));
    }

    @Test
    public void doneDeletesForGood() throws Exception {
        delete("Rain");
        assertNotNull("its files wait for Done", mCard.saved("0rain"));
        mCard.leave(true);
        assertNull(mCard.saved("0rain"));
        assertEquals(mWaves, mCard.saved("0waves"));
    }

    /** The one that plays goes as well, and the photo is the wallpaper. */
    @Test
    public void doneDeletesTheOneThatPlays() throws Exception {
        delete("Waves");
        mCard.leave(true);
        assertNull(mCard.saved("0waves"));
        assertEquals(WallpaperMotion.photo().toString(), mCard.state().get("plays"));
    }

    @Test
    public void discardPutsEveryShaderBack() throws Exception {
        apply("Waves", "one");
        delete("Waves");
        apply("Rain", "two");
        delete("Rain");
        discard();
        assertEquals(mOpened, mCard.state());
        assertEquals(mWaves, mCard.saved("0waves"));
        assertEquals(mRain, mCard.saved("0rain"));
    }

    /** The history holds 50 steps. */
    @Test
    public void discardPutsBackWhatTheHistoryNoLongerHolds() throws Exception {
        apply("Rain", "one");
        for (int i = 0; i < EditJournal.MAX_ENTRIES + 1; i++) {
            mCard.show(Page.VIDEO);
            mCard.press(i % 2 == 0 ? "60 fps" : "15 fps");
        }
        discard();
        assertEquals(mRain, mCard.saved("0rain"));
        assertEquals(mOpened.get("shader 0rain"), mCard.state().get("shader 0rain"));
    }

    @Test
    public void revertIsOneStepAndUndoBringsTheChangesBack() throws Exception {
        apply("Waves", "one");
        delete("Rain");
        Map<String, String> changed = mCard.state();
        assertEquals(EditJournal.RevertResult.DONE, mJournal.revertAsStep());
        mCard.settle();
        assertEquals(mOpened, mCard.state());
        undo();
        assertEquals(changed, mCard.state());
        assertEquals(EditJournal.RevertResult.DONE, mJournal.revertAsStep());
        mCard.settle();
        mCard.leave(true);
        assertEquals("kept as it was put back", mWaves, mCard.saved("0waves"));
        assertEquals(mRain, mCard.saved("0rain"));
    }

    /** Another app came in front: nobody said the shader should go, nor what was written in the other. */
    @Test
    public void aVisitThatIsCutShortLosesNothing() throws Exception {
        apply("Waves", "one");
        String one = mCard.saved("0waves");
        delete("Rain");
        mCard.leave(false);
        assertEquals(mRain, mCard.saved("0rain"));
        assertNotNull(mCard.state().get("shader 0rain"));
        assertEquals(one, mCard.saved("0waves"));
        assertEquals(mOpened.get("plays"), mCard.state().get("plays"));
    }

    @Test
    public void aRebuiltWindowTakesThemBackToo() throws Exception {
        apply("Waves", "one");
        delete("Rain");
        mJournal = new EditJournal();
        mCard = mCard.rebuilt(tmp.newFolder(), mJournal);
        assertNull(mCard.state().get("shader 0rain"));
        assertEquals("their steps came along", 2, mJournal.changes());
        undo();
        assertNotNull(mCard.state().get("shader 0rain"));
        undo();
        assertEquals(mWaves, mCard.saved("0waves"));
        assertEquals(mOpened, mCard.state());
    }

    /** A rebuilt window puts a tried wallpaper back, so the deleted one plays again: it is on the list with it, and Done keeps it. */
    @Test
    public void aRebuiltWindowBringsTheOneThatPlaysBack() throws Exception {
        delete("Waves");
        delete("Rain");
        mJournal = new EditJournal();
        mCard = mCard.rebuilt(tmp.newFolder(), mJournal);
        assertEquals(mOpened.get("plays"), mCard.state().get("plays"));
        assertNotNull(mCard.state().get("shader 0waves"));
        assertEquals("the other deletion", 1, mJournal.changes());
        mCard.leave(true);
        assertEquals(mWaves, mCard.saved("0waves"));
        assertNull(mCard.saved("0rain"));
    }

    /** Applies, deletions, other shaders, Undo, Revert and a rebuilt window in any order, then one of the ways out. */
    @Test
    public void anyOrderEndsAsItsWayOutSays() throws Exception {
        for (int seed = 0; seed < 25; seed++) {
            Random random = new Random(seed);
            StringBuilder told = new StringBuilder("seed " + seed);
            if (seed > 0) {
                mCard.close();
                mJournal = new EditJournal();
                openCard();
            }
            for (int step = 0; step < 12; step++) {
                String name = random.nextBoolean() ? "Waves" : "Rain";
                Map<String, String> before = mCard.state();
                int steps = mJournal.size();
                switch (random.nextInt(10)) {
                    case 0: case 1:
                        told.append(", apply ").append(name);
                        if (mCard.openEditor(name, "" + step)) mCard.press("Apply");
                        break;
                    case 2: case 3:
                        told.append(", delete ").append(name);
                        if (mCard.openEditor(name, "")) mCard.press("Delete");
                        break;
                    case 8: case 9:
                        told.append(", pick for Waves");
                        if (!mCard.openEditor("Waves", "" + step)) break;
                        mCard.pick("0waves", step + 10);
                        if (random.nextBoolean()) mCard.press("Apply");
                        else mCard.closeEditor();
                        break;
                    case 4:
                        told.append(", tap ").append(name);
                        mCard.show(Page.SHADER);
                        if (mCard.controls().containsKey(name)) mCard.press(name);
                        break;
                    case 5:
                        told.append(", undo");
                        if (mJournal.canUndo()) undo();
                        continue;
                    case 6:
                        told.append(", revert");
                        mJournal.revertAsStep();
                        mCard.settle();
                        assertEquals(told.toString(), mOpened, mCard.state());
                        break;
                    default:
                        told.append(", rebuilt");
                        mJournal = new EditJournal();
                        mCard = mCard.rebuilt(tmp.newFolder(), mJournal);
                        continue;
                }
                if (mJournal.size() == steps || random.nextInt(3) > 0) continue;
                Map<String, String> after = mCard.state();
                undo();
                assertEquals(told + ", undone from " + after, before, mCard.state());
            }
            Map<String, String> last = mCard.state();
            int way = random.nextInt(3);
            if (way == 0) {
                told.append(", Discard");
                discard();
                assertEquals(told.toString(), mOpened, mCard.state());
            } else {
                told.append(way == 1 ? ", Done" : ", cut short");
                mCard.leave(way == 1);
                assertEquals(told.toString(), (way == 1 ? last : mOpened).get("plays"), mCard.state().get("plays"));
                for (String id : new String[] {"0waves", "0rain"}) {
                    boolean listed = last.containsKey("shader " + id);
                    String stands = mCard.state().get("shader " + id);
                    if (listed) assertEquals(told + ": " + id, last.get("shader " + id), stands);
                    else assertEquals(told + ": " + id, way != 1, stands != null && ShaderStore.sourceFile(mActivity, id).isFile());
                }
            }
        }
    }
}
