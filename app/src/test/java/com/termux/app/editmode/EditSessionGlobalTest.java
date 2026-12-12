package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxLooks;
import com.termux.app.look.TrmxProperty;
import com.termux.app.look.TrmxSurface;

import org.junit.Test;

/** The Global card's history: a Look pick, Custom, Corners, Tint colour, text size and icon pack. */
public class EditSessionGlobalTest {

    private static final TrmxSurface KEYBOARD = TrmxSurface.KEYBOARD;
    private static final TrmxProperty OPACITY = TrmxProperty.OPACITY;
    private static final TrmxProperty BLUR = TrmxProperty.BLUR;

    /** The launcher's text size and icon pack, as the activity keeps them; clamped the same way. */
    private static final class FakeLauncher implements EditSession.Launcher {
        int textSize = 100;
        String iconPack = "";

        @Override public int textSizePercent() {
            return textSize;
        }

        @Override public void setTextSizePercent(int percent) {
            textSize = Math.max(80, Math.min(150, percent));
        }

        @NonNull @Override public String iconPack() {
            return iconPack;
        }

        @Override public void setIconPack(@NonNull String pack) {
            iconPack = pack;
        }
    }

    private final TrmxLookStore store = new StoredTrmxLookStore(new MemoryLookStore());
    private final FakeLauncher launcher = new FakeLauncher();

    private EditSession begin() {
        return EditSession.begin(store, launcher);
    }

    private static void drag(EditSession session, EditSession.Setting setting, int... values) {
        session.dragStarted(setting);
        for (int value : values) session.set(setting, value);
        session.dragEnded(setting);
    }

    // ---------------------------------------------------------------- Look pick

    @Test
    public void aPickWithNoOwnValuesWearsTheLookAsOneStep() {
        EditSession session = begin();
        String before = store.look();

        TrmxLookStore.Pick pick = session.pick(TrmxLooks.SOLID, false);

        assertTrue(pick.applied);
        assertEquals(TrmxLooks.SOLID, store.look());
        assertEquals("the Look, and its preset's Depth and Shine", 3, session.changeCount());
        session.undo();
        assertEquals(before, store.look());
        assertFalse(session.canUndo());
    }

    @Test
    public void aPickWithOwnValuesAsksFirstAndChangesNothing() {
        store.setOwn(KEYBOARD, OPACITY, 33);
        EditSession session = begin();
        String before = store.look();

        TrmxLookStore.Pick pick = session.pick(TrmxLooks.SOLID, false);

        assertFalse(pick.applied);
        assertEquals(1, pick.clears.size());
        assertEquals(before, store.look());
        assertTrue(store.holdsOwn(KEYBOARD, OPACITY));
        assertFalse(session.canUndo());
        assertEquals(0, session.changeCount());
    }

    @Test
    public void undoAfterAConfirmedPickRestoresTheOldLookAndEveryOwnValueItCleared() {
        store.pick(TrmxLooks.FROSTED, true);
        store.setOwn(KEYBOARD, OPACITY, 33);
        store.setOwn(TrmxSurface.WINDOWS, BLUR, 7);
        EditSession session = begin();

        TrmxLookStore.Pick pick = session.pick(TrmxLooks.SOLID, true);
        assertTrue(pick.applied);
        assertEquals(2, pick.clears.size());
        assertFalse(store.holdsOwn(KEYBOARD, OPACITY));
        assertEquals(TrmxLooks.SOLID, store.look());

        session.undo();

        assertEquals(TrmxLooks.FROSTED, store.look());
        assertEquals(33, store.value(KEYBOARD, OPACITY));
        assertEquals(7, store.value(TrmxSurface.WINDOWS, BLUR));
        assertFalse(session.canUndo());
        assertEquals(0, session.changeCount());
    }

    @Test
    public void picksAreAStepEach() {
        String before = store.look();
        EditSession session = begin();
        session.pick(TrmxLooks.SOLID, false);
        session.pick(TrmxLookStore.CUSTOM, false);

        session.undo();
        assertEquals(TrmxLooks.SOLID, store.look());
        session.undo();
        assertEquals(before, store.look());
    }

    @Test
    public void pickingTheLookAlreadyWornIsNoStep() {
        EditSession session = begin();
        session.pick(store.look(), false);
        assertFalse(session.canUndo());
    }

    @Test
    public void anUnknownLookIsNoStep() {
        EditSession session = begin();
        assertFalse(session.pick("no-such-look", true).applied);
        assertFalse(session.canUndo());
    }

    @Test
    public void undoAfterADragThenAPickGoesBackOneAtATime() {
        EditSession session = begin();
        session.set(KEYBOARD, BLUR, 12);
        session.pick(TrmxLooks.SOLID, true);

        session.undo();
        assertEquals(12, store.value(KEYBOARD, BLUR));
        assertTrue(store.holdsOwn(KEYBOARD, BLUR));
        session.undo();
        assertFalse(store.holdsOwn(KEYBOARD, BLUR));
    }

    @Test
    public void revertPutsTheLookAndTheClearedOwnValuesBack() {
        String before = store.look();
        store.setOwn(KEYBOARD, OPACITY, 40);
        EditSession session = begin();
        session.pick(TrmxLooks.PRISM, true);

        session.revert();

        assertEquals(before, store.look());
        assertEquals(40, store.value(KEYBOARD, OPACITY));
        assertEquals(0, session.changeCount());
        session.undo();
        assertEquals(TrmxLooks.PRISM, store.look());
        assertFalse(store.holdsOwn(KEYBOARD, OPACITY));
    }

    @Test
    public void aLookPickedFromOutsideAfterIsTheOutsidesAndUndoStillGivesOwnValuesBack() {
        store.setOwn(KEYBOARD, OPACITY, 40);
        EditSession session = begin();
        session.pick(TrmxLooks.SOLID, true);
        store.wear(TrmxLooks.CLEAR); // terl.conf

        session.undo();

        assertEquals(TrmxLooks.CLEAR, store.look());
        assertEquals(40, store.value(KEYBOARD, OPACITY));
        assertEquals(1, session.keptElsewhereCount());
    }

    // ---------------------------------------------------------------- Custom, Corners, Tint

    @Test
    public void aCustomDragIsOneStepAndLeavesTheLookAlone() {
        store.pick(TrmxLookStore.CUSTOM, true);
        EditSession session = begin();
        int before = store.customValue(OPACITY);

        drag(session, EditSession.Setting.custom(OPACITY), 20, 30, 44);

        assertEquals(44, store.customValue(OPACITY));
        assertEquals(44, store.global(OPACITY));
        assertEquals(TrmxLookStore.CUSTOM, store.look());
        assertEquals(1, session.changeCount());
        session.undo();
        assertEquals(before, store.customValue(OPACITY));
        assertFalse(session.canUndo());
    }

    @Test
    public void customKeepsItsValuesWhileOtherLooksAreTried() {
        EditSession session = begin();
        session.pick(TrmxLookStore.CUSTOM, false);
        drag(session, EditSession.Setting.custom(BLUR), 25);
        session.pick(TrmxLooks.SOLID, false);
        session.pick(TrmxLookStore.CUSTOM, false);
        assertEquals(25, store.global(BLUR));
    }

    /** #497: Custom's Tint is a drag of its own, one step, and Undo and Revert cover it. */
    @Test
    public void aCustomTintDragIsOneStepAndUndoAndRevertCoverIt() {
        store.pick(TrmxLookStore.CUSTOM, true);
        int before = store.customTint();
        EditSession session = begin();

        drag(session, EditSession.Setting.CUSTOM_TINT, 20, 35);

        assertEquals(35, store.customTint());
        assertEquals(35, store.tintAmountPercent());
        assertEquals(1, session.changeCount());
        session.undo();
        assertEquals(before, store.customTint());
        drag(session, EditSession.Setting.CUSTOM_TINT, 60);
        session.revert();
        assertEquals(before, store.customTint());
    }

    /** #497: Custom away and back through the card's picks brings all three back as they were left. */
    @Test
    public void customComesBackWholeThroughPicks() {
        EditSession session = begin();
        session.pick(TrmxLookStore.CUSTOM, false);
        drag(session, EditSession.Setting.custom(OPACITY), 34);
        drag(session, EditSession.Setting.custom(BLUR), 25);
        drag(session, EditSession.Setting.CUSTOM_TINT, 35);
        int blur = store.customValue(BLUR);
        for (String id : store.lookIds()) session.pick(id, true);
        session.pick(TrmxLookStore.CUSTOM, true);
        assertEquals(34, store.global(OPACITY));
        assertEquals(blur, store.global(BLUR));
        assertEquals(35, store.customTint());
        assertEquals(35, store.tintAmountPercent());
    }

    @Test
    public void aCornersDragIsOneStep() {
        int before = store.cornerRadiusDp();
        EditSession session = begin();
        drag(session, EditSession.Setting.CORNERS, 10, 12);
        assertEquals(12, store.cornerRadiusDp());
        session.undo();
        assertEquals(before, store.cornerRadiusDp());
    }

    @Test
    public void aTintIsOneStep() {
        EditSession session = begin();
        session.setTint(TrmxLookStore.TINT_TERTIARY);
        assertEquals(TrmxLookStore.TINT_TERTIARY, store.tint());
        assertEquals(1, session.changeCount());
        session.undo();
        assertEquals(TrmxLookStore.TINT_AUTO, store.tint());
    }

    /** A Look pick's Depth and Shine are part of its one step: Undo puts them back with the Look. */
    @Test
    public void undoAfterALookPickPutsDepthAndShineBack() {
        EditSession session = begin();
        int depth = store.depth();
        int shine = store.shine();
        session.pick(com.termux.app.look.TrmxLooks.PRISM, true);
        assertEquals(99, store.depth());
        assertEquals(100, store.shine());
        session.undo();
        assertEquals(depth, store.depth());
        assertEquals(shine, store.shine());
        assertFalse(session.canUndo());
    }

    @Test
    public void theTintAlreadyWornIsNoStep() {
        EditSession session = begin();
        session.setTint(store.tint());
        assertFalse(session.canUndo());
    }

    @Test
    public void aCornersWriteFromOutsideIsTheOutsides() {
        EditSession session = begin();
        drag(session, EditSession.Setting.CORNERS, 10);
        store.setCornerRadiusDp(30);
        assertEquals(1, session.keptElsewhereCount());
        session.undo();
        assertEquals(30, store.cornerRadiusDp());
    }

    // ---------------------------------------------------------------- outside the look store

    @Test
    public void aTextSizeDragIsOneStep() {
        EditSession session = begin();
        drag(session, EditSession.Setting.TEXT_SIZE, 105, 110, 120);
        assertEquals(120, launcher.textSize);
        assertEquals(1, session.changeCount());
        session.undo();
        assertEquals(100, launcher.textSize);
        assertFalse(session.canUndo());
    }

    @Test
    public void aTextSizeSetFromOutsideIsTheOutsides() {
        EditSession session = begin();
        drag(session, EditSession.Setting.TEXT_SIZE, 120);
        launcher.textSize = 90; // Settings, launcherctl
        assertEquals(0, session.changeCount());
        assertEquals(1, session.keptElsewhereCount());
        session.undo();
        assertEquals(90, launcher.textSize);
    }

    @Test
    public void anIconPackIsOneStep() {
        EditSession session = begin();
        session.setIconPack("org.example.pack");
        assertEquals("org.example.pack", launcher.iconPack);
        session.setIconPack("org.example.other");
        session.undo();
        assertEquals("org.example.pack", launcher.iconPack);
        session.undo();
        assertEquals("", launcher.iconPack);
    }

    @Test
    public void revertTakesBackEveryGlobalRow() {
        String look = store.look();
        int corners = store.cornerRadiusDp();
        EditSession session = begin();
        session.pick(TrmxLooks.SOLID, true);
        drag(session, EditSession.Setting.CORNERS, 4);
        session.setTint(TrmxLookStore.TINT_SECONDARY);
        drag(session, EditSession.Setting.TEXT_SIZE, 130);
        session.setIconPack("org.example.pack");
        assertEquals("Solid's Depth and Shine count with it", 7, session.changeCount());

        session.revert();

        assertEquals(look, store.look());
        assertEquals(corners, store.cornerRadiusDp());
        assertEquals(com.termux.shared.termux.settings.preferences.GlassMaterial.SHINE_DEFAULT, store.shine());
        assertEquals(TrmxLookStore.TINT_AUTO, store.tint());
        assertEquals(100, launcher.textSize);
        assertEquals("", launcher.iconPack);
        assertEquals(0, session.changeCount());
    }

    @Test
    public void withoutALauncherTextSizeAndIconPackAreLeftAlone() {
        EditSession session = EditSession.begin(store);
        drag(session, EditSession.Setting.TEXT_SIZE, 130);
        session.setIconPack("org.example.pack");
        assertFalse(session.canUndo());
    }

    /** Moving Opacity under a shipped Look makes Custom of that Look and wears it; Undo twice puts the Look back. */
    @Test
    public void movingOpacityUnderAShippedLookWearsCustomFromItsValues() {
        store.pick(com.termux.app.look.TrmxLooks.FROSTED, true);
        int blur = store.global(com.termux.app.look.TrmxProperty.BLUR);
        int opacity = store.global(com.termux.app.look.TrmxProperty.OPACITY);
        EditSession session = begin();
        EditSession.Setting row = EditSession.Setting.custom(com.termux.app.look.TrmxProperty.OPACITY);
        // A touch that leaves the number where it is switches nothing.
        session.set(row, opacity);
        assertEquals(com.termux.app.look.TrmxLooks.FROSTED, store.look());
        session.dragStarted(row);
        session.set(row, 30);
        session.set(row, 20);
        session.dragEnded(row);
        assertEquals(TrmxLookStore.CUSTOM, store.look());
        assertEquals(20, store.global(com.termux.app.look.TrmxProperty.OPACITY));
        assertEquals("Blur is the Look's", blur, store.global(com.termux.app.look.TrmxProperty.BLUR));
        session.undo();
        assertEquals("the drag is undone, Custom still as Frosted", opacity,
            store.global(com.termux.app.look.TrmxProperty.OPACITY));
        session.undo();
        assertEquals(com.termux.app.look.TrmxLooks.FROSTED, store.look());
    }
}
