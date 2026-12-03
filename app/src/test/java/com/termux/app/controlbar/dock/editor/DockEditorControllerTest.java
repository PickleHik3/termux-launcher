package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.edit.DockEditSession;
import com.termux.app.controlbar.dock.edit.DockPickerCatalogue;
import com.termux.app.controlbar.dock.editor.DockEditorController.Card;
import com.termux.app.controlbar.dock.editor.DockEditorController.Say;
import com.termux.app.controlbar.dock.editor.DockEditorController.Slot;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Selection;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class DockEditorControllerTest {

    private static final String REFUSED = "refused";
    private static final String NOT_KEY = "\"%s\" is not a key.";

    /** The store: what the sink saved last. */
    private DockLayouts stored;
    private boolean refuseSaves;
    private final FakeStage stage = new FakeStage();
    private final FakeScreen screen = new FakeScreen();
    private DockLayoutKind front = DockLayoutKind.TERMINAL;
    private boolean typing;
    private String copied;
    private DockEditorController controller;

    @Before
    public void setUp() {
        DockLayout keys = DockLayout.of(Collections.singletonList(
            DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(
                DockItem.button(DockButton.of(DockAct.key("esc")), 0)))));
        DockLayouts shipped = DockLayoutDefaults.shipped(false, false, false);
        stored = DockLayouts.linked(shipped.of(DockLayoutKind.HOME), keys);
        DockLayouts start = stored;
        controller = new DockEditorController(new DockEditorController.Host() {
            @NonNull @Override public DockEditorStage stage() { return stage; }
            @NonNull @Override public DockLayouts layouts() { return start; }
            @NonNull @Override public DockLayouts shipped() { return shipped; }
            @NonNull @Override public DockEditSession.Sink sink() {
                return new DockEditSession.Sink() {
                    @Override public boolean save(@NonNull DockLayouts layouts) {
                        if (refuseSaves) return false;
                        stored = layouts;
                        return true;
                    }
                    @NonNull @Override public DockLayouts live() { return stored; }
                };
            }
            @NonNull @Override public List<String> launcherActions() { return Collections.emptyList(); }
            @NonNull @Override public DockLayoutKind frontKind() { return front; }
            @Override public boolean typing() { return typing; }
            @Override public void copyText(@NonNull String text) { copied = text; }
            @NonNull @Override public DockEditorController.Screen createScreen(@NonNull DockEditorController c) {
                screen.created++;
                return screen;
            }
        });
    }

    @Test
    public void opensOnTheLayoutAndKeyboardStateInFront() {
        typing = true;
        controller.open();
        assertTrue(controller.isOpen());
        assertEquals("show terminal typing 0", stage.last);
        assertNotNull(stage.listener);
        assertEquals(1, screen.created);
    }

    @Test
    public void choosingHomeOnAWorkspaceShowsHome() {
        controller.open();
        controller.chooseKind(DockLayoutKind.HOME);
        assertEquals("show home down 0", stage.last);
        controller.toggleTyping();
        assertEquals("show home typing 0", stage.last);
    }

    @Test
    public void closingAlwaysClearsTheStage() {
        controller.open();
        controller.close();
        assertEquals("clear", stage.last);
        assertNull(stage.listener);
        assertTrue(screen.disposed);
        // Closing again (the activity stopping after Done) still clears and changes nothing else.
        stage.last = null;
        controller.close();
        assertEquals("clear", stage.last);
    }

    @Test
    public void addingStoresTheButtonAndSelectsIt() {
        controller.open();
        DockPickerCatalogue.Entry tab = entry("key:tab");
        controller.picked(tab);
        assertEquals(2, stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).size());
        assertEquals(DockEdit.Spot.of(0, 0, 1), controller.selection().single());
        assertEquals(1, controller.changes());
        assertTrue(controller.canUndo());
    }

    @Test
    public void undoAndRevertGoBack() {
        controller.open();
        DockLayouts start = stored;
        controller.picked(entry("key:tab"));
        controller.picked(entry("key:left"));
        assertEquals(2, controller.changes());
        controller.undo();
        assertEquals(2, stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).size());
        controller.revert();
        assertEquals(start, stored);
        assertTrue(controller.selection().isEmpty());
    }

    @Test
    public void aRefusedStepSaysTheModelsWordsAndLeavesTheStoreAlone() {
        controller.open();
        DockLayouts before = stored;
        controller.stepCells(10);
        assertEquals(before, stored);
        assertFalse(screen.notices.isEmpty());
        assertEquals(DockEdit.setCells(before, DockLayoutKind.TERMINAL, 20).message(), screen.notices.get(0));
        refuseSaves = true;
        controller.picked(entry("key:tab"));
        assertEquals(before, stored);
        assertEquals("The Dock could not be saved. Nothing was changed.", screen.notices.get(1));
    }

    @Test
    public void backClosesTheSheetThenACardThenTheSelectionThenTheEditor() {
        controller.open();
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        controller.openSheet();
        controller.openCard(Card.GRID);
        assertTrue(controller.onBack());
        assertFalse(controller.sheetOpen());
        assertEquals(Card.GRID, controller.card());
        assertTrue(controller.onBack());
        assertNull(controller.card());
        assertFalse(controller.selection().isEmpty());
        assertTrue(controller.onBack());
        assertTrue(controller.selection().isEmpty());
        assertTrue(controller.isOpen());
        assertTrue(controller.onBack());
        assertFalse(controller.isOpen());
        assertEquals("clear", stage.last);
        assertFalse(controller.onBack());
    }

    @Test
    public void linkedLinuxAppsRefusesEditsAndUnlinkAllowsThem() {
        controller.open();
        controller.chooseKind(DockLayoutKind.LINUX_APPS);
        DockLayouts before = stored;
        controller.picked(entry("key:tab"));
        assertEquals(before, stored);
        assertTrue(screen.notices.get(0).startsWith("Linux apps follows Terminal."));
        controller.tapLink();
        assertFalse(stored.isLinked());
        controller.picked(entry("key:tab"));
        assertEquals(2, stored.of(DockLayoutKind.LINUX_APPS).itemsOf(0, 0).size());
        assertEquals(1, stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).size());
        // Linking again asks first.
        controller.tapLink();
        assertSame(Card.CONFIRM_LINK, controller.card());
        assertFalse(stored.isLinked());
        controller.confirmLink();
        assertTrue(stored.isLinked());
    }

    @Test
    public void removingSeveralIsOneStep() {
        controller.open();
        controller.picked(entry("key:tab"));
        controller.select(Selection.items(Arrays.asList(DockEdit.Spot.of(0, 0, 0), DockEdit.Spot.of(0, 0, 1))));
        int before = controller.changes();
        controller.removeSelected();
        assertEquals(0, stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).size());
        assertEquals(before + 1, controller.changes());
        assertTrue(controller.selection().isEmpty());
    }

    @Test
    public void groupsThenUngroups() {
        controller.open();
        controller.picked(entry("key:tab"));
        controller.select(Selection.items(Arrays.asList(DockEdit.Spot.of(0, 0, 0), DockEdit.Spot.of(0, 0, 1))));
        assertFalse(controller.selectionIsOnePill());
        controller.groupOrUngroup();
        assertTrue(stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).get(0).pill() > 0);
        assertTrue(controller.selectionIsOnePill());
        controller.groupOrUngroup();
        assertEquals(0, stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).get(0).pill());
    }

    @Test
    public void movesAndResizesThroughTheModel() {
        controller.open();
        DockEdit.Spot esc = DockEdit.Spot.of(0, 0, 0);
        controller.select(Selection.item(esc));
        assertTrue(controller.move(esc, new DockEditorGestures.Drop(0, 0, 4)));
        assertEquals(4, stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).get(0).first());
        assertEquals(DockEdit.Spot.of(0, 0, 4), controller.selection().single());
        assertTrue(controller.resize(DockEdit.Spot.of(0, 0, 4), new DockEditorGestures.Span(4, 3)));
        assertEquals(3, stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).get(0).width());
        assertFalse(controller.resize(DockEdit.Spot.of(0, 0, 4), new DockEditorGestures.Span(4, 30)));
        assertEquals(1, screen.notices.size());
    }

    @Test
    public void theSheetPicksAButtonsTapAndSwipeUp() {
        controller.open();
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        controller.openCard(Card.BUTTON);
        controller.pickFor(Slot.UP);
        assertTrue(controller.sheetOpen());
        controller.picked(entry("key:tab"));
        assertFalse(controller.sheetOpen());
        DockButton button = stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).get(0).button();
        assertEquals(DockAct.key("esc"), button.tap());
        assertEquals(DockAct.key("tab"), button.up());
        controller.clearUp();
        assertNull(stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).get(0).button().up());
        controller.setLabel(controller.selection().single(), "Escape");
        assertEquals("Escape", stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).get(0).button().label());
    }

    @Test
    public void aFormFromAPickingSheetFillsTheSlotAndComesBackToTheButtonCard() {
        controller.open();
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        controller.openCard(Card.BUTTON);
        controller.pickFor(Slot.TAP);
        controller.openCombination();
        assertSame(Card.COMBINATION, controller.card());
        assertFalse(controller.sheetOpen());
        assertTrue(controller.placeButton(DockEditorForms.combination("ctrl+c", null, stored, NOT_KEY).button));
        assertEquals(DockAct.key("ctrl+c"), stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).get(0).button().tap());
        assertSame(Card.BUTTON, controller.card());
        assertNull(controller.picking());
        // Back out of a form while picking: the Button card again, the pick over.
        controller.pickFor(Slot.UP);
        controller.openCard(Card.TEXT);
        assertTrue(controller.onBack());
        assertSame(Card.BUTTON, controller.card());
        assertNull(controller.picking());
    }

    @Test
    public void rowsStepAndRowMarks() {
        controller.open();
        controller.stepRows(1);
        assertEquals(2, stored.of(DockLayoutKind.TERMINAL).rows().size());
        assertEquals(DockRow.Show.KEYBOARD_DOWN, stored.of(DockLayoutKind.TERMINAL).rows().get(1).show());
        controller.select(Selection.row(1));
        controller.setShow(DockRow.Show.ALWAYS);
        controller.setEveryPage(true);
        assertTrue(stored.of(DockLayoutKind.TERMINAL).rows().get(1).everyPage());
        controller.stepRows(-1);
        assertEquals(1, stored.of(DockLayoutKind.TERMINAL).rows().size());
        controller.stepRows(-1);
        assertEquals(Collections.singletonList(Say.NO_EMPTY_ROW), screen.said);
    }

    @Test
    public void aLabelGoesToTheButtonItWasTypedFor() {
        controller.open();
        controller.picked(entry("key:tab"));
        DockEdit.Spot a = DockEdit.Spot.of(0, 0, 0);
        DockEdit.Spot b = DockEdit.Spot.of(0, 0, 1);
        controller.select(Selection.item(a));
        controller.openCard(Card.BUTTON);
        screen.onCloseCard = () -> controller.setLabel(a, "esc!");
        controller.select(Selection.item(b));
        assertEquals("esc!", controller.layout().itemsOf(0, 0).get(0).button().label());
        assertNull(controller.layout().itemsOf(0, 0).get(1).button().label());
        // A commit built for A does nothing once A is not the one thing selected.
        controller.setLabel(a, "late");
        assertEquals("esc!", controller.layout().itemsOf(0, 0).get(0).button().label());
    }

    @Test
    public void backClosesTheSheetBeforeTheCardBehindIt() {
        controller.open();
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        controller.openCard(Card.BUTTON);
        controller.pickFor(Slot.TAP);
        assertTrue(controller.sheetOpen());
        assertTrue(controller.onBack());
        assertFalse(controller.sheetOpen());
        assertEquals(Card.BUTTON, controller.card());
        assertTrue(controller.onBack());
        assertNull(controller.card());
    }

    /** Rows 0 (empty) and 1 (the Esc button), the Terminal layout. */
    private void emptyRowAboveButtons() {
        controller.open();
        controller.stepRows(1);
        assertTrue(controller.moveRow(1, 0));
        assertEquals(1, controller.layout().rows().get(1).pages().get(0).size());
    }

    @Test
    public void theSelectedRowFollowsItsRowWhenOneAboveIsRemoved() {
        emptyRowAboveButtons();
        controller.select(Selection.row(1));
        controller.stepRows(-1);
        assertEquals(1, controller.layout().rows().size());
        assertEquals(0, controller.selection().row);
    }

    @Test
    public void theSelectedButtonFollowsItsRowWhenOneAboveIsRemoved() {
        emptyRowAboveButtons();
        controller.select(Selection.item(DockEdit.Spot.of(1, 0, 0)));
        controller.stepRows(-1);
        assertEquals(DockEdit.Spot.of(0, 0, 0), controller.selection().single());
        assertNotNull(controller.selectedButton());
    }

    @Test
    public void movingARowKeepsTheSelectedButtonOnItsRow() {
        controller.open();
        controller.stepRows(1);
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        assertTrue(controller.moveRow(1, 0));
        assertEquals(DockEdit.Spot.of(1, 0, 0), controller.selection().single());
    }

    @Test
    public void formsAreJudgedByTheModel() {
        DockEditorForms.Answer ok = DockEditorForms.combination("Ctrl+B  d", "tmux", stored, NOT_KEY);
        assertTrue(ok.ok());
        assertEquals(DockAct.Kind.KEYS, ok.button.tap().kind());
        assertEquals("tmux", ok.button.label());
        assertEquals(DockAct.Kind.KEY, DockEditorForms.combination("ctrl+c", "", stored, NOT_KEY).button.tap().kind());
        DockEditorForms.Answer bad = DockEditorForms.combination("ctrl+nothing", null, stored, NOT_KEY);
        assertFalse(bad.ok());
        assertNotNull(bad.message);
        assertTrue(DockEditorForms.text("git status", true, "gs", REFUSED).ok());
        assertFalse(DockEditorForms.text("", false, null, REFUSED).ok());
    }

    @Test
    public void copyPutsTheLinesOnTheClipboard() {
        controller.open();
        controller.copyAsConf();
        assertNotNull(copied);
        assertTrue(copied.contains("bar.terminal"));
        assertEquals(Collections.singletonList(Say.COPIED), screen.said);
    }

    @NonNull
    private DockPickerCatalogue.Entry entry(@NonNull String id) {
        for (DockPickerCatalogue.Entry entry : controller.entries()) if (entry.id.equals(id)) return entry;
        throw new AssertionError("no entry " + id);
    }

    private static final class FakeStage implements DockEditorStage {
        String last;
        @Nullable Listener listener;

        @Override public void show(@NonNull DockLayoutKind kind, boolean typing, int page) {
            last = "show " + kind.id() + " " + (typing ? "typing" : "down") + " " + page;
        }
        @Override public void clear() { last = "clear"; }
        @NonNull @Override public Geometry geometry() { return Geometry.EMPTY; }
        @Override public void setListener(@Nullable Listener l) { listener = l; }
    }

    private static final class FakeScreen implements DockEditorController.Screen {
        int created;
        boolean disposed;
        final List<String> notices = new ArrayList<>();
        final List<Say> said = new ArrayList<>();

        @Override public void refresh() { }
        @Override public void notice(@NonNull String message) { notices.add(message); }
        @Override public void say(@NonNull Say what) { said.add(what); }
        @Override public void showCard(@NonNull Card card) { }
        /** What the card's field does when the card goes: a label committed on focus loss. */
        Runnable onCloseCard;
        @Override public void closeCard() { if (onCloseCard != null) onCloseCard.run(); }
        @Override public void showSheet() { }
        @Override public void closeSheet() { }
        @Override public void dispose() { disposed = true; }
    }
}
