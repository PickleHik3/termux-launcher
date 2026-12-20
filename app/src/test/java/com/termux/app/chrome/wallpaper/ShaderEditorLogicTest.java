package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.chrome.scene.ShaderErrors;
import com.termux.app.chrome.scene.ShaderSafety;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ShaderEditorLogicTest {

    private static ShaderErrors.Error error(int line, String message) {
        return new ShaderErrors.Error(line, message);
    }

    @Test
    public void errorText_isEmptyWithNoErrors() {
        assertEquals("", ShaderEditorLogic.errorText(null));
        assertEquals("", ShaderEditorLogic.errorText(Collections.emptyList()));
    }

    @Test
    public void errorText_namesTheLineAndTheMessage() {
        assertEquals("Line 12: 'x' : undeclared identifier",
            ShaderEditorLogic.errorText(Collections.singletonList(error(12, "'x' : undeclared identifier"))));
    }

    @Test
    public void errorText_aMessageWithoutALineIsShownAlone() {
        assertEquals("Out of graphics memory.",
            ShaderEditorLogic.errorText(Collections.singletonList(error(-1, "Out of graphics memory."))));
    }

    @Test
    public void errorText_showsAtMostThreeErrors_oneAline() {
        List<ShaderErrors.Error> five = new ArrayList<>(Arrays.asList(
            error(1, "a"), error(2, "b"), error(3, "c"), error(4, "d"), error(5, "e")));
        assertEquals("Line 1: a\nLine 2: b\nLine 3: c", ShaderEditorLogic.errorText(five));
    }

    @Test
    public void apply_errorsStay_aPassSavesAndApplies() {
        assertEquals(ShaderEditorLogic.Decision.STAY,
            ShaderEditorLogic.applyDecision(Collections.singletonList(error(3, "bad"))));
        assertEquals(ShaderEditorLogic.Decision.STAY, ShaderEditorLogic.applyDecision(null));
        assertEquals(ShaderEditorLogic.Decision.SAVE_AND_APPLY,
            ShaderEditorLogic.applyDecision(Collections.emptyList()));
    }

    @Test
    public void nameOrDefault_trimsCutsAndFallsBack() {
        assertEquals("Plasma", ShaderEditorLogic.nameOrDefault("  Plasma ", "Shader"));
        assertEquals("Shader", ShaderEditorLogic.nameOrDefault("   ", "Shader"));
        assertEquals("Shader", ShaderEditorLogic.nameOrDefault(null, "Shader"));
        StringBuilder long80 = new StringBuilder();
        for (int i = 0; i < 80; i++) long80.append('a');
        assertEquals(ShaderEditorLogic.MAX_NAME, ShaderEditorLogic.nameOrDefault(long80.toString(), "Shader").length());
    }

    @Test
    public void tooHeavyLine_showsOnlyForTheHeavyReason() {
        assertTrue(ShaderEditorLogic.showsTooHeavy(ShaderSafety.REASON_TOO_HEAVY));
        assertFalse(ShaderEditorLogic.showsTooHeavy(null));
        assertFalse(ShaderEditorLogic.showsTooHeavy("battery_saver"));
    }

    @Test
    public void anExampleAlwaysSavesACopy() {
        assertTrue(ShaderEditorLogic.savesAsCopy(true, true));
        assertTrue(ShaderEditorLogic.savesAsCopy(true, false));
        assertTrue(ShaderEditorLogic.savesAsCopy(false, true));
        assertFalse("a saved shader updates in place", ShaderEditorLogic.savesAsCopy(false, false));
    }

    @Test
    public void uniqueName_keepsAFreeNameAndNumbersATakenOne() {
        assertEquals("Plasma", ShaderEditorLogic.uniqueName("Plasma", Arrays.asList("Aurora")));
        assertEquals("Plasma 2", ShaderEditorLogic.uniqueName("Plasma", Arrays.asList("plasma")));
        assertEquals("Plasma 3",
            ShaderEditorLogic.uniqueName("Plasma", Arrays.asList("Plasma", "Plasma 2")));
    }

    @Test
    public void uniqueName_staysWithinTheNameLimit() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < ShaderEditorLogic.MAX_NAME; i++) b.append('a');
        String full = b.toString();
        String got = ShaderEditorLogic.uniqueName(full, Arrays.asList(full));
        assertTrue(got.length() <= ShaderEditorLogic.MAX_NAME);
        assertTrue(got.endsWith(" 2"));
    }

    @Test
    public void listOrder_isUserShadersThenTheExamplesHeadingAndExamples() {
        List<ShaderEditorLogic.Slot> s = ShaderEditorLogic.listOrder(2, 3);
        assertEquals(6, s.size());
        assertEquals(ShaderEditorLogic.Slot.USER, s.get(0).kind);
        assertEquals(1, s.get(1).index);
        assertEquals(ShaderEditorLogic.Slot.EXAMPLES_HEADING, s.get(2).kind);
        assertEquals(ShaderEditorLogic.Slot.EXAMPLE, s.get(3).kind);
        assertEquals(2, s.get(5).index);
    }

    @Test
    public void listOrder_hasNoHeadingWithoutExamples() {
        assertEquals(2, ShaderEditorLogic.listOrder(2, 0).size());
        assertEquals(0, ShaderEditorLogic.listOrder(0, 0).size());
        assertEquals(ShaderEditorLogic.Slot.EXAMPLES_HEADING, ShaderEditorLogic.listOrder(0, 1).get(0).kind);
    }

    private static ShaderEditorPage.Draft withImages(String tex, String depth) {
        return new ShaderEditorPage.Draft("id", "Aurora", "a", ShaderSafety.Quality.HALF, 30, tex, null, depth,
            null, false, false, false, com.termux.app.chrome.scene.ShaderKnobs.DEFAULT);
    }

    private static final com.termux.app.chrome.scene.ShaderStore.Meta SAVED_IMAGES =
        new com.termux.app.chrome.scene.ShaderStore.Meta("Aurora", ShaderSafety.Quality.HALF, 30, "p.jpg", "d.png");

    @Test
    public void canApply_unchangedImagesAreOff() {
        assertFalse(ShaderEditorLogic.canApply(withImages("p.jpg", "d.png"), "a", SAVED_IMAGES, true));
    }

    @Test
    public void canApply_changingOrRemovingThePhotoOrTheDepthTurnsItOn() {
        assertTrue(ShaderEditorLogic.canApply(withImages("q.jpg", "d.png"), "a", SAVED_IMAGES, true));
        assertTrue(ShaderEditorLogic.canApply(withImages(null, "d.png"), "a", SAVED_IMAGES, true));
        assertTrue(ShaderEditorLogic.canApply(withImages("p.jpg", "e.png"), "a", SAVED_IMAGES, true));
        assertTrue(ShaderEditorLogic.canApply(withImages("p.jpg", null), "a", SAVED_IMAGES, true));
        assertTrue(ShaderEditorLogic.canApply(
            withImages("p.jpg", com.termux.app.chrome.scene.ShaderStore.MADE_DEPTH_FILE), "a", SAVED_IMAGES, true));
    }

    @Test
    public void flippingKeepMovingIsAnEditApplyCanSave() {
        ShaderEditorPage.Draft resting = withImages("p.jpg", "d.png");
        ShaderEditorPage.Draft moving = new ShaderEditorPage.Draft("id", "Aurora", "a", ShaderSafety.Quality.HALF, 30,
            "p.jpg", null, "d.png", null, false, false, true, com.termux.app.chrome.scene.ShaderKnobs.DEFAULT);
        assertTrue(ShaderEditorLogic.canApply(moving, "a", SAVED_IMAGES, true));
        assertTrue(ShaderEditorLogic.edited(resting, moving));
    }

    @Test
    public void aNameOnlyInACommentShowsNoRow() {
        ShaderEditorLogic.KnobRows rows = ShaderEditorLogic.knobRows(
            "// one ring at a time, brighter with tlIntensity\n/* tlColor0 */\nvoid main() { gl_FragColor = vec4(1.0); }", 30);
        assertFalse(rows.speed);
        assertFalse(rows.intensity);
        assertFalse(rows.colors);
    }

    @Test
    public void movingAKnobIsAnEditApplyCanSave() {
        ShaderEditorPage.Draft resting = withImages("p.jpg", "d.png");
        ShaderEditorPage.Draft faster = new ShaderEditorPage.Draft("id", "Aurora", "a", ShaderSafety.Quality.HALF, 30,
            "p.jpg", null, "d.png", null, false, false, false, com.termux.app.chrome.scene.ShaderKnobs.DEFAULT.withSpeed(1.5f));
        assertTrue(ShaderEditorLogic.canApply(faster, "a", SAVED_IMAGES, true));
        assertTrue(ShaderEditorLogic.edited(resting, faster));
    }

    @Test
    public void canApply_applyRulesAreUnchangedForNotInUse() {
        assertTrue(ShaderEditorLogic.canApply(withImages("p.jpg", "d.png"), "a", SAVED_IMAGES, false));
    }

    @Test
    public void aPhotoChangeClearsAMadeDepthAndKeepsAPickedOne() {
        assertEquals(null,
            ShaderEditorLogic.depthAfterPhotoChange(com.termux.app.chrome.scene.ShaderStore.MADE_DEPTH_FILE));
        assertEquals("d.png", ShaderEditorLogic.depthAfterPhotoChange("d.png"));
        assertEquals(null, ShaderEditorLogic.depthAfterPhotoChange(null));
    }

    @Test
    public void onlyAnUnsavedFileIsDroppedAtOnce() {
        assertEquals("made-depth.png", ShaderEditorLogic.unsavedFileToDrop("made-depth.png", null));
        assertEquals(null, ShaderEditorLogic.unsavedFileToDrop("made-depth.png", "made-depth.png"));
        assertEquals(null, ShaderEditorLogic.unsavedFileToDrop(null, "d.png"));
    }

    private static ShaderEditorPage.Draft draft(String src, String name, ShaderSafety.Quality q, int hz,
                                                String tex, boolean isNew, boolean isExample) {
        return new ShaderEditorPage.Draft("id", name, src, q, hz, tex, tex, null, null, isNew, isExample, false, com.termux.app.chrome.scene.ShaderKnobs.DEFAULT);
    }


    private static final com.termux.app.chrome.scene.ShaderStore.Meta SAVED =
        new com.termux.app.chrome.scene.ShaderStore.Meta("Aurora", ShaderSafety.Quality.HALF, 30, null, null);

    @Test
    public void canApply_newAndExampleAlways() {
        assertTrue(ShaderEditorLogic.canApply(
            draft("", "Shader", ShaderSafety.Quality.HALF, 30, null, true, false), null, null, true));
        assertTrue(ShaderEditorLogic.canApply(
            draft("a", "Aurora", ShaderSafety.Quality.HALF, 30, null, true, true), null, null, true));
    }

    @Test
    public void canApply_savedNotInUseAlways() {
        assertTrue(ShaderEditorLogic.canApply(
            draft("a", "Aurora", ShaderSafety.Quality.HALF, 30, null, false, false), "a", SAVED, false));
    }

    @Test
    public void canApply_savedInUseUnchangedIsOff() {
        assertFalse(ShaderEditorLogic.canApply(
            draft("a", "Aurora", ShaderSafety.Quality.HALF, 30, null, false, false), "a", SAVED, true));
    }

    @Test
    public void canApply_savedInUseAnyChangeTurnsItOn() {
        assertTrue(ShaderEditorLogic.canApply(
            draft("b", "Aurora", ShaderSafety.Quality.HALF, 30, null, false, false), "a", SAVED, true));
        assertTrue(ShaderEditorLogic.canApply(
            draft("a", "Other", ShaderSafety.Quality.HALF, 30, null, false, false), "a", SAVED, true));
        assertTrue(ShaderEditorLogic.canApply(
            draft("a", "Aurora", ShaderSafety.Quality.FULL, 30, null, false, false), "a", SAVED, true));
        assertTrue(ShaderEditorLogic.canApply(
            draft("a", "Aurora", ShaderSafety.Quality.HALF, 60, null, false, false), "a", SAVED, true));
        assertTrue(ShaderEditorLogic.canApply(
            draft("a", "Aurora", ShaderSafety.Quality.HALF, 30, "t.png", false, false), "a", SAVED, true));
    }
}
