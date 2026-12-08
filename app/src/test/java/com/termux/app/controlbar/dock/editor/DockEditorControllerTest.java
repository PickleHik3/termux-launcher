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
import com.termux.app.controlbar.dock.DockExtraKeysSource;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLimits;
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
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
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
    /** The extra keys the user wrote (null: none), what was last answered, and every remember call. */
    private DockExtraKeysSource.Pages extra;
    private String answered;
    private final List<String> remembered = new ArrayList<>();
    /** Whether the old strip's switch is on, whether the Dock is a rail, and the answer held back until told. */
    private boolean oldStrip;
    private boolean rail;
    private boolean holdAnswer;
    private java.util.function.Consumer<DockExtraKeysSource.Pages> held;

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
            @NonNull @Override public DockLayouts layouts() { return stored; }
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
            @Override public void readExtraKeys(@NonNull java.util.function.Consumer<DockExtraKeysSource.Pages> answer) {
                if (holdAnswer) held = answer; else answer.accept(extra);
            }
            @Override public boolean oldStripShown() { return oldStrip; }
            @Override public boolean dockIsRail() { return rail; }
            @Nullable @Override public String extraKeysAnswered() { return answered; }
            @Override public void rememberExtraKeys(@Nullable String fingerprint) {
                answered = fingerprint;
                remembered.add(fingerprint);
            }
            @NonNull @Override public DockEditorImportNotice.Phrases importPhrases() {
                return new DockEditorImportNotice.Phrases() {
                    @NonNull @Override public String added(int count) { return "added " + count; }
                    @NonNull @Override public String leftOut(@NonNull String keys) { return "left out " + keys; }
                    @NonNull @Override public String noRoom() { return "no room"; }
                    @NonNull @Override public String nothing() { return "nothing"; }
                };
            }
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

    /** A grid step that takes the aimed cell away drops the aim; an aim that still stands is kept. */
    @Test
    public void gridStepClearsAnAimThatNoLongerExists() {
        controller.open();
        int cells = stored.of(DockLayoutKind.TERMINAL).cells();
        controller.aimAt(emptyCell(0, 1));
        assertNotNull(controller.addAim());
        controller.stepCells(-1);
        assertEquals(cells - 1, stored.of(DockLayoutKind.TERMINAL).cells());
        assertNotNull("an aim on a cell that stays survives", controller.addAim());
        controller.aimAt(emptyCell(0, cells - 2));
        controller.stepCells(-1);
        assertEquals(cells - 2, stored.of(DockLayoutKind.TERMINAL).cells());
        assertNull("the aimed cell went with the column", controller.addAim());
    }

    /** A row that stops showing, or goes, takes the shelf's aim with it: the next pick lands in a visible row. */
    @Test
    public void hidingOrRemovingTheAimedRowClearsTheAim() {
        controller.open();
        controller.stepRows(1);
        controller.aimAt(emptyCell(1, 0));
        assertNotNull(controller.addAim());
        // Typing is off: a row that shows only while typing is not on the board in front.
        controller.setShow(DockRow.Show.TYPING);
        assertNull("the aimed row no longer shows", controller.addAim());
        controller.setShow(DockRow.Show.ALWAYS);
        controller.aimAt(emptyCell(1, 0));
        assertNotNull(controller.addAim());
        controller.stepRows(-1);
        assertNull("the aimed row is gone", controller.addAim());
    }

    /** A row turned to every page shows its first page: an aim on its page 2 goes, and the next add lands in view. */
    @Test
    public void arrangeAimClearsWhenRowStartsShowingFirstPage() {
        DockRow wide = row(DockRow.Show.ALWAYS, false, key("esc", 0)).withPage(1, Collections.singletonList(key("tab", 0)));
        storeTerminal(wide);
        controller.open();
        controller.turnTo(1);
        controller.aimAt(emptyCell(0, 1));
        assertEquals("the aim is on page 2", 1, controller.addAim().page);
        controller.setEveryPage(true);
        assertNull("the row shows page 1 now, the aim on the hidden page goes", controller.addAim());
    }

    /** Add page turns the row to its new page: an aim on the page left behind goes with it. */
    @Test
    public void addPageClearsShelfAim() {
        DockRow wide = row(DockRow.Show.ALWAYS, false, key("esc", 0)).withPage(1, Collections.singletonList(key("tab", 0)));
        storeTerminal(wide);
        controller.open();
        controller.aimAt(emptyCell(0, 1));
        assertEquals("the aim is on page 1", 0, controller.addAim().page);
        controller.addPageToRow();
        assertNull("the row shows its new page, the aim on the page behind goes", controller.addAim());
    }

    private static DockEditorGestures.Target emptyCell(int row, int cell) {
        return new DockEditorGestures.Target(DockEditorGestures.Kind.EMPTY_CELL, row, cell, null, 0);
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
    public void aRemovalOffersUndoThatTakesBackThatOneStep() {
        controller.open();
        controller.picked(entry("key:tab"));
        controller.select(Selection.items(Arrays.asList(DockEdit.Spot.of(0, 0, 0), DockEdit.Spot.of(0, 0, 1))));
        controller.removeSelected();
        assertEquals(1, screen.removals.size());
        assertEquals(2, screen.removals.get(0).size());
        assertEquals(0, stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).size());
        screen.undos.get(0).run();
        assertEquals(2, stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).size());
    }

    @Test
    public void removingARowOffersTheSameUndoAsRemovingItems() {
        controller.open();
        controller.picked(entry("key:tab"));
        controller.addRow();
        int rows = stored.of(DockLayoutKind.TERMINAL).rows().size();
        assertTrue(rows >= 2);
        controller.select(Selection.row(0));
        controller.removeSelected();
        assertEquals(rows - 1, stored.of(DockLayoutKind.TERMINAL).rows().size());
        assertEquals("the removal is offered", 1, screen.removals.size());
        screen.undos.get(0).run();
        assertEquals(rows, stored.of(DockLayoutKind.TERMINAL).rows().size());
    }

    @Test
    public void removingAnEmptyRowOffersUndo() {
        controller.open();
        controller.picked(entry("key:tab"));
        controller.addRow();
        DockLayouts before = stored;
        int rows = before.of(DockLayoutKind.TERMINAL).rows().size();
        assertTrue(rows >= 2);
        // The row the addRow made is empty.
        controller.select(Selection.row(rows - 1));
        controller.removeSelected();
        assertEquals(rows - 1, stored.of(DockLayoutKind.TERMINAL).rows().size());
        assertEquals("an empty row's removal is offered too", 1, screen.removals.size());
        screen.undos.get(0).run();
        assertEquals("Undo restores the exact layout", before, stored);
    }

    @Test
    public void anUndoOfferGoesStaleOnceAnotherStepFollowed() {
        controller.open();
        controller.picked(entry("key:tab"));
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        controller.removeSelected();
        int after = stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).size();
        controller.picked(entry("key:esc"));
        int latest = stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).size();
        assertTrue(latest > after);
        screen.undos.get(0).run();
        assertEquals("the offer undoes only its own step", latest,
            stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).size());
    }

    @Test
    public void anOfferIsBoundToItsStepNotToTheHistoryDepth() {
        controller.open();
        controller.picked(entry("key:tab"));
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        controller.removeSelected();
        controller.undo();
        controller.picked(entry("key:esc"));
        DockLayouts replaced = stored;
        screen.undos.get(0).run();
        assertEquals("the replacement edit stays", replaced, stored);
    }

    @Test
    public void aCornerDragToTwoByOneIsJudgedOnItsFinalFootprint() {
        storeTerminalBand(key("esc", 0).withHeight(2), key("tab", 1).withLine(1));
        controller.open();
        DockLayouts before = stored;
        DockEdit.Spot spot = DockEdit.Spot.at(0, 0, stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).get(0));
        DockEditorGestures.Size size = new DockEditorGestures.Size(0, 2, 1);
        assertTrue("the final footprint is clear", controller.trialSize(spot, size).isOk());
        int steps = controller.changes();
        assertTrue(controller.resize(spot, size));
        assertEquals("one step", steps + 1, controller.changes());
        DockItem esc = terminalItem(0, 0, "esc");
        assertEquals(2, esc.width());
        assertEquals(1, esc.height());
        // The band split once nothing crossed its second line: the neighbour is intact, a row below.
        assertNotNull("the neighbour is intact", terminalItem(1, 0, "tab"));
        controller.undo();
        assertEquals(before, stored);
    }

    @Test
    public void aCarriedItemDroppedOnTheBinIsRemovedAsOneStepWithItsOffer() {
        controller.open();
        controller.picked(entry("key:tab"));
        controller.select(Selection.NONE);
        int before = controller.changes();
        int items = stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).size();
        controller.removeCarried(DockEdit.Spot.of(0, 0, 0));
        assertEquals(items - 1, stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).size());
        assertEquals(before + 1, controller.changes());
        assertEquals(1, screen.removals.size());
    }

    @Test
    public void aCarriedItemInASelectionTakesTheWholeSelection() {
        controller.open();
        controller.picked(entry("key:tab"));
        controller.select(Selection.items(Arrays.asList(DockEdit.Spot.of(0, 0, 0), DockEdit.Spot.of(0, 0, 1))));
        int before = controller.changes();
        controller.removeCarried(DockEdit.Spot.of(0, 0, 1));
        assertEquals(0, stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).size());
        assertEquals(before + 1, controller.changes());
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
    public void aSelectionBuiltByATapAndALongPressGroups() {
        controller.open();
        controller.picked(entry("key:tab"));
        DockEditorStage.Item tab = new DockEditorStage.Item(DockEdit.Spot.of(0, 0, 1),
            new DockEditorStage.Box(60, 0, 100, 40), 1);
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        controller.longPress(new DockEditorGestures.Target(DockEditorGestures.Kind.ITEM, 0, 1, tab));
        assertEquals(2, controller.selection().items.size());
        controller.groupOrUngroup();
        assertTrue(controller.selectionIsOnePill());
        // A tap on one of them then moves the selection to it alone.
        controller.tap(new DockEditorGestures.Target(DockEditorGestures.Kind.ITEM, 0, 1, tab));
        assertEquals(Selection.item(DockEdit.Spot.of(0, 0, 1)), controller.selection());
    }

    @Test
    public void groupIsOfferedOnlyWhereItWorksAndAfterwardsTheSelectionIsThePill() {
        controller.open();
        controller.picked(entry("key:tab"));
        controller.picked(entry("key:left"));
        assertTrue(controller.layout().itemsOf(0, 0).size() >= 3);
        DockEdit.Spot first = DockEdit.Spot.of(0, 0, 0);
        DockEdit.Spot second = DockEdit.Spot.of(0, 0, 1);
        DockEdit.Spot third = DockEdit.Spot.of(0, 0, 2);
        controller.select(Selection.items(java.util.Arrays.asList(first, third)));
        assertFalse("not next to each other", controller.canGroupSelection());
        controller.select(Selection.items(java.util.Arrays.asList(first, second)));
        assertTrue(controller.canGroupSelection());
        controller.groupOrUngroup();
        assertTrue(controller.selectionIsOnePill());
        assertFalse(controller.canGroupSelection());
        // Joining a pill whole: the selection grows to the whole new pill.
        controller.select(Selection.items(java.util.Arrays.asList(second, third)));
        assertTrue(controller.canGroupSelection());
        controller.groupOrUngroup();
        assertEquals(3, controller.selection().items.size());
        assertTrue(controller.selectionIsOnePill());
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
        // Both keyboard states have room: the new row shows always (spec "Rows × columns").
        assertEquals(DockRow.Show.ALWAYS, stored.of(DockLayoutKind.TERMINAL).rows().get(1).show());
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
    public void addRowGoesBelowTheLastRowShowingAndSelectsIt() {
        controller.open();
        controller.addRow();
        List<DockRow> rows = stored.of(DockLayoutKind.TERMINAL).rows();
        assertEquals(2, rows.size());
        assertEquals(DockRow.Show.KEYBOARD_DOWN, rows.get(1).show());
        assertEquals(1, controller.selection().row);
        assertEquals(1, controller.changes());
    }

    @Test
    public void addRowGoesBelowTheSelectedRowAndTheSelectionStaysOnTheNewOne() {
        controller.open();
        controller.addRow();
        controller.select(Selection.row(0));
        controller.addRow();
        assertEquals(3, stored.of(DockLayoutKind.TERMINAL).rows().size());
        // The new row is the one at index 1, between the old rows 0 and 1.
        assertEquals(1, controller.selection().row);
        assertEquals(DockRow.Show.ALWAYS, stored.of(DockLayoutKind.TERMINAL).rows().get(0).show());
    }

    @Test
    public void addRowWhileTypingAddsATypingRow() {
        typing = true;
        controller.open();
        controller.addRow();
        List<DockRow> rows = stored.of(DockLayoutKind.TERMINAL).rows();
        assertEquals(DockRow.Show.TYPING, rows.get(rows.size() - 1).show());
    }

    @Test
    public void addRowPastTheLimitIsRefusedInTheModelsWordsAndChangesNothing() {
        controller.open();
        for (int i = 0; i < DockLimits.MAX_ROWS_KEYBOARD_DOWN - 1; i++) controller.addRow();
        assertEquals(DockLimits.MAX_ROWS_KEYBOARD_DOWN, stored.of(DockLayoutKind.TERMINAL).rows().size());
        DockLayouts full = stored;
        int changes = controller.changes();
        int notices = screen.notices.size();
        controller.addRow();
        assertEquals(full, stored);
        assertEquals(changes, controller.changes());
        assertEquals(notices + 1, screen.notices.size());
    }

    @Test
    public void addPageToRowNeedsASelectedRowThatTurns() {
        controller.open();
        controller.addPageToRow();
        assertEquals(Collections.singletonList(Say.NO_ROW_FOR_PAGE), screen.said);
        controller.addRow();
        controller.addPageToRow();
        assertEquals(2, stored.of(DockLayoutKind.TERMINAL).rows().get(1).pageCount());
        assertEquals(1, controller.page());
    }

    @Test
    public void cellsAndRowHeightSetInOneStepEachAndASameValueIsNoStep() {
        controller.open();
        int cells = controller.layout().cells();
        controller.setCells(cells);
        assertEquals(0, controller.changes());
        controller.setCells(cells + 1);
        assertEquals(cells + 1, stored.of(DockLayoutKind.TERMINAL).cells());
        controller.setRowHeight(DockLayout.MAX_ROW_HEIGHT_DP);
        assertEquals(DockLayout.MAX_ROW_HEIGHT_DP, stored.of(DockLayoutKind.TERMINAL).rowHeightDp());
        assertEquals(2, controller.changes());
    }

    /** A number button's form steps its number, 1 to the greatest, keeping its swipe up and label; Undo takes a step back. */
    @Test
    public void aNumberButtonsFormStepsItsNumber() {
        controller.open();
        assertTrue(controller.placeButton(DockButton.of(DockAct.action("pane.go.2")).withLabel("two")));
        DockEdit.Spot spot = controller.selection().single();
        assertNotNull(spot);
        assertEquals(2, controller.selectedNumber());
        controller.setNumber(3);
        DockButton stepped = controller.itemAt(spot).button();
        assertEquals("pane.go.3", stepped.tap().value());
        assertEquals("two", stepped.label());
        controller.setNumber(0);
        controller.setNumber(com.termux.app.controlbar.dock.DockCatalogue.MAX_NUMBER + 1);
        assertEquals("out of range changes nothing", 3, controller.selectedNumber());
        controller.undo();
        assertEquals("pane.go.2", controller.itemAt(spot).button().tap().value());
        // Any other button has no number.
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        assertEquals(-1, controller.selectedNumber());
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
    public void onlyAnEmptyBottomRowIsRemovedAndTheSelectedRowFollows() {
        // Rows × columns (spec "Rows × columns and tall items"): Rows takes only an empty bottom row.
        emptyRowAboveButtons();
        controller.select(Selection.row(1));
        assertFalse(controller.canStepRows(-1));
        controller.stepRows(-1);
        assertEquals(2, controller.layout().rows().size());
        assertEquals(1, controller.selection().row);
        controller.stepRows(1);
        assertTrue(controller.canStepRows(-1));
        controller.stepRows(-1);
        assertEquals(2, controller.layout().rows().size());
        assertEquals(1, controller.selection().row);
    }

    @Test
    public void theSelectedButtonStaysWhenAFilledBottomRowIsKept() {
        emptyRowAboveButtons();
        controller.select(Selection.item(DockEdit.Spot.of(1, 0, 0)));
        controller.stepRows(-1);
        assertEquals(DockEdit.Spot.of(1, 0, 0), controller.selection().single());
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
    private static DockExtraKeysSource.Pages keys(String page1, String page2) {
        java.util.Map<String, String> lines = new java.util.HashMap<>();
        lines.put("extra-keys", page1);
        if (page2 != null) lines.put("extra-keys2", page2);
        return DockExtraKeysSource.read(lines::get);
    }

    // ------------------------------------------------------------------------------ extra keys

    @Test
    public void theExtraKeysCardShowsWhenTheUserWroteKeysAndHidesWithNone() {
        extra = keys("[[ESC,TAB]]", null);
        controller.open();
        assertTrue(controller.extraKeysCardShown());
        controller.close();
        extra = null;
        controller.open();
        assertFalse(controller.extraKeysCardShown());
    }

    @Test
    public void withNothingWrittenTheCardOffersTheShippedKeysOnlyWhenTheOldStripWasOn() {
        oldStrip = true;
        controller.open();
        assertTrue(controller.extraKeysCardShown());
        controller.addExtraKeys();
        assertEquals(1, controller.changes());
        assertTrue(stored.of(DockLayoutKind.TERMINAL).rows().size() > 1);
        controller.close();
        oldStrip = false;
        answered = null;
        controller.open();
        assertFalse(controller.extraKeysCardShown());
    }

    @Test
    public void aLateAnswerAfterTheEditorClosedIsDropped() {
        extra = keys("[[ESC,TAB]]", null);
        holdAnswer = true;
        controller.open();
        assertFalse(controller.extraKeysCardShown());
        controller.close();
        held.accept(extra);
        assertFalse(controller.extraKeysCardShown());
        // Opened again, the first opening's answer is still dropped; the second one's is taken.
        java.util.function.Consumer<DockExtraKeysSource.Pages> first = held;
        controller.open();
        first.accept(extra);
        assertFalse(controller.extraKeysCardShown());
        held.accept(extra);
        assertTrue(controller.extraKeysCardShown());
    }

    @Test
    public void resettingTheLayoutOffersTheExtraKeysAgain() {
        extra = keys("[[ESC,TAB]]", null);
        controller.open();
        controller.dismissExtraKeys();
        assertFalse(controller.extraKeysCardShown());
        assertNotNull(answered);
        controller.askReset();
        controller.confirmReset();
        assertNull(answered);
        assertTrue(controller.extraKeysCardShown());
    }

    @Test
    public void resettingAnotherLayoutLeavesTheExtraKeysAnswered() {
        extra = keys("[[ESC,TAB]]", null);
        controller.open();
        controller.addExtraKeys();
        assertFalse(controller.extraKeysCardShown());
        assertNotNull(answered);
        // The keys went into the Terminal layout: Home going back to the shipped layout leaves
        // them on the Dock, so the card stays answered and cannot add them twice.
        controller.chooseKind(DockLayoutKind.HOME);
        controller.askReset();
        controller.confirmReset();
        assertNotNull(answered);
        assertFalse(controller.extraKeysCardShown());
    }

    @Test
    public void onARailNoGestureChangesTheDock() {
        controller.open();
        controller.openCard(Card.GRID);
        controller.confirmReset();
        int changes = controller.changes();
        com.termux.app.controlbar.dock.DockLayouts held = controller.layouts();
        rail = true;
        stage.listener.onGeometryChanged();
        controller.select(Selection.row(0));
        assertTrue(controller.selection().isEmpty());
        controller.undo();
        controller.revert();
        controller.confirmReset();
        assertEquals(changes, controller.changes());
        assertEquals(held, controller.layouts());
    }

    @Test
    public void onARailTheEditorArrangesNothingAndTurningBackFindsItAsItWas() {
        extra = keys("[[ESC,TAB]]", null);
        controller.open();
        controller.select(Selection.row(0));
        assertFalse(controller.railed());
        rail = true;
        stage.listener.onGeometryChanged();
        assertTrue(controller.railed());
        assertTrue(controller.selection().isEmpty());
        assertFalse(controller.extraKeysCardShown());
        controller.openSheet();
        assertFalse(controller.sheetOpen());
        controller.openCard(Card.GRID);
        assertNull(controller.card());
        rail = false;
        stage.listener.onGeometryChanged();
        assertFalse(controller.railed());
        assertTrue(controller.isOpen());
        assertTrue(controller.extraKeysCardShown());
        assertEquals(DockLayoutKind.TERMINAL, controller.kind());
    }

    @Test
    public void theExtraKeysCardWaitsWhileASheetOrACardIsOpen() {
        extra = keys("[[ESC,TAB]]", null);
        controller.open();
        controller.openSheet();
        assertFalse(controller.extraKeysCardShown());
        controller.closeSheet();
        assertTrue(controller.extraKeysCardShown());
        controller.openCard(Card.GRID);
        assertFalse(controller.extraKeysCardShown());
        controller.closeCard();
        assertTrue(controller.extraKeysCardShown());
    }

    @Test
    public void addingTheExtraKeysIsOneStepOnTheTerminalLayoutWithTheKeyboardDown() {
        extra = keys("[[ESC,TAB],[CTRL,ALT]]", null);
        front = DockLayoutKind.HOME;
        typing = true;
        controller.open();
        controller.addExtraKeys();
        assertEquals(DockLayoutKind.TERMINAL, controller.kind());
        assertFalse(controller.typing());
        assertEquals("show terminal down 0", stage.last);
        // The shipped row's one key stays; the old rows came after it.
        assertEquals(3, stored.of(DockLayoutKind.TERMINAL).rows().size());
        assertEquals(1, controller.changes());
        assertEquals("added 4", screen.notices.get(screen.notices.size() - 1));
        assertFalse(controller.extraKeysCardShown());
        assertEquals(DockExtraKeysFingerprint.of(extra), answered);
        // Undo takes the step back as one.
        controller.undo();
        assertEquals(1, stored.of(DockLayoutKind.TERMINAL).rows().size());
    }

    @Test
    public void leftOutKeysAreSaidWithTheNotice() {
        extra = keys("[[ESC,'tool:nothing.here']]", null);
        controller.open();
        controller.addExtraKeys();
        String notice = screen.notices.get(screen.notices.size() - 1);
        assertTrue(notice, notice.startsWith("added 1"));
        assertTrue(notice, notice.contains("left out"));
    }

    @Test
    public void closingTheCardHidesItAndRemembersTheLines() {
        extra = keys("[[ESC,TAB]]", null);
        controller.open();
        controller.dismissExtraKeys();
        assertFalse(controller.extraKeysCardShown());
        assertEquals(DockExtraKeysFingerprint.of(extra), answered);
        assertEquals(0, controller.changes());
        // Opened again with the same lines: still hidden.
        controller.close();
        controller.open();
        assertFalse(controller.extraKeysCardShown());
    }

    @Test
    public void changedLinesShowTheCardAgain() {
        extra = keys("[[ESC,TAB]]", null);
        controller.open();
        controller.dismissExtraKeys();
        controller.close();
        extra = keys("[[ESC,TAB,F1]]", null);
        controller.open();
        assertTrue(controller.extraKeysCardShown());
    }

    @Test
    public void undoAfterAddingBringsTheCardBackAndForgetsTheAnswer() {
        extra = keys("[[ESC,TAB]]", null);
        controller.open();
        controller.addExtraKeys();
        assertFalse(controller.extraKeysCardShown());
        controller.undo();
        assertTrue(controller.extraKeysCardShown());
        assertNull(answered);
        // And it can be added again.
        controller.addExtraKeys();
        assertEquals(2, stored.of(DockLayoutKind.TERMINAL).rows().size());
    }

    @Test
    public void undoAfterHistoryEvictionKeepsImportAnswered() {
        extra = keys("[[ESC,TAB]]", null);
        controller.open();
        // The import is the history's last step when it is full: a size-based mark reads it as step 50.
        for (int i = 0; i < DockEditSession.MAX_UNDO_STEPS - 1; i++) controller.stepRowHeight(i % 2 == 0 ? 1 : -1);
        controller.addExtraKeys();
        String fingerprint = answered;
        assertEquals(DockEditSession.MAX_UNDO_STEPS, controller.changes());
        // One more edit evicts the oldest step; Undo of just that edit leaves the keys on the Dock.
        controller.stepRowHeight(1);
        controller.undo();
        assertEquals(2, stored.of(DockLayoutKind.TERMINAL).rows().size());
        assertFalse(controller.extraKeysCardShown());
        assertEquals(fingerprint, answered);
    }

    @Test
    public void aRefusedImportChangesNothingAndSaysWhy() {
        controller.open();
        controller.chooseKind(DockLayoutKind.TERMINAL);
        for (int i = 0; i < 3; i++) controller.stepRows(1);
        DockLayouts full = stored;
        int changes = controller.changes();
        extra = keys("[[ESC,TAB]]", null);
        controller.close();
        controller.open();
        controller.addExtraKeys();
        assertEquals(full, stored);
        assertEquals(0, controller.changes());
        assertEquals("no room", screen.notices.get(screen.notices.size() - 1));
        assertTrue(controller.extraKeysCardShown());
        assertTrue(remembered.isEmpty());
        assertTrue(changes > 0);
    }

    // ------------------------------------------------------------------------------ hold to place

    private DockEditorStage.Geometry oneRowGeometry() {
        return new DockEditorStage.Geometry(new DockEditorStage.Box(0, 100, 440, 220),
            Collections.singletonList(DockEditorGesturesTest.row(0, 110, 160)));
    }

    @Test
    public void aHeldButtonIsAddedAtTheCellItIsLiftedOverAsOneStep() {
        controller.open();
        stage.geometry = oneRowGeometry();
        controller.openSheet();
        assertTrue(controller.beginHold(DockButton.of(DockAct.key("tab")), null));
        DockEditorController.Placement over = controller.holdAt(280, 130);
        assertEquals("Drop{0/0/6}", over.drop.toString());
        assertTrue(over.valid);
        assertTrue(controller.holdRelease(280, 130));
        assertFalse(controller.sheetOpen());
        List<DockItem> items = stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0);
        assertEquals(2, items.size());
        assertEquals(6, items.get(1).first());
        assertEquals(1, controller.changes());
        assertEquals(DockEdit.Spot.of(0, 0, 6), controller.selection().single());
    }

    @Test
    public void liftingOutsideTheDockCancelsAndKeepsTheSheet() {
        controller.open();
        stage.geometry = oneRowGeometry();
        controller.openSheet();
        assertTrue(controller.beginHold(DockButton.of(DockAct.key("tab")), null));
        assertNull(controller.holdAt(200, 20));
        DockLayouts before = stored;
        assertFalse(controller.holdRelease(200, 20));
        assertEquals(before, stored);
        assertTrue(controller.sheetOpen());
        assertFalse(controller.holding());
    }

    @Test
    public void aRefusedDropSaysWhyAndKeepsTheSheet() {
        controller.open();
        stage.geometry = oneRowGeometry();
        controller.openSheet();
        assertTrue(controller.beginHold(DockButton.of(DockAct.key("tab")), null));
        refuseSaves = true;
        DockLayouts before = stored;
        assertFalse(controller.holdRelease(280, 130));
        assertEquals(before, stored);
        assertEquals("The Dock could not be saved. Nothing was changed.", screen.notices.get(screen.notices.size() - 1));
        assertTrue(controller.sheetOpen());
    }

    @Test
    public void nothingIsHeldWhileThePickerPicksAnAct() {
        controller.open();
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        controller.pickFor(Slot.UP);
        assertFalse(controller.beginHold(DockButton.of(DockAct.key("tab")), null));
    }

    // ------------------------------------------------------------------------------ emulator-look fixes

    private static DockItem key(String name, int first) {
        return DockItem.button(DockButton.of(DockAct.key(name)), first);
    }

    private static DockRow row(DockRow.Show show, boolean every, DockItem... items) {
        return DockRow.of(show, every, Arrays.asList(items));
    }

    private void storeTerminal(DockRow... rows) {
        DockLayouts shipped = DockLayoutDefaults.shipped(false, false, false);
        stored = DockLayouts.linked(shipped.of(DockLayoutKind.HOME), DockLayout.of(Arrays.asList(rows)));
    }

    @Test
    public void doneCountsOnlyWhatDiffersAfterRevertAndUndoTakesItBack() {
        controller.open();
        controller.picked(entry("key:tab"));
        controller.picked(entry("key:left"));
        assertEquals(2, controller.badge());
        assertTrue(controller.canRevert());
        controller.revert();
        assertEquals(0, controller.badge());
        assertFalse(controller.canRevert());
        assertTrue(controller.canUndo());
        controller.undo();
        assertEquals(2, controller.badge());
        assertTrue(controller.canRevert());
    }

    @Test
    public void tapAddNeverWritesToAnotherPage() {
        DockRow wide = row(DockRow.Show.ALWAYS, false, key("esc", 0)).withPage(1, Collections.singletonList(key("tab", 0)));
        storeTerminal(wide, row(DockRow.Show.ALWAYS, false, key("up", 0)));
        controller.open();
        controller.turnTo(1);
        controller.select(Selection.row(1));
        controller.picked(entry("key:left"));
        DockLayout layout = stored.of(DockLayoutKind.TERMINAL);
        // The short row got the page in front made, and the item is on it, nowhere else.
        assertEquals(2, layout.rows().get(1).pageCount());
        assertEquals(1, layout.rows().get(1).pages().get(0).size());
        assertEquals(1, layout.rows().get(1).pages().get(1).size());
        assertEquals(1, layout.rows().get(0).pages().get(0).size());
        assertEquals(1, controller.changes());
    }

    @Test
    public void pageControlsExcludeHiddenAndBlockRows() {
        DockRow hidden = row(DockRow.Show.TYPING, false, key("esc", 0))
            .withPage(1, Collections.singletonList(key("tab", 0))).withPage(2, Collections.singletonList(key("up", 0)));
        DockRow block = DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(com.termux.app.controlbar.dock.DockBlock.MARKS, 0, 2)))
            .withPage(1, Collections.<DockItem>emptyList());
        DockRow plain = row(DockRow.Show.ALWAYS, false, key("left", 0));
        storeTerminal(hidden, block, plain);
        controller.open();
        assertEquals(1, controller.pageCount());
        assertEquals(2, controller.turningRow());
        controller.toggleTyping();
        assertEquals(3, controller.pageCount());
        assertEquals(0, controller.turningRow());
    }

    @Test
    public void replacementFormCannotRetargetAfterSelectionChanges() {
        controller.open();
        controller.picked(entry("key:tab"));
        DockEdit.Spot a = DockEdit.Spot.of(0, 0, 0);
        DockEdit.Spot b = DockEdit.Spot.of(0, 0, 1);
        controller.select(Selection.item(a));
        controller.openCard(Card.BUTTON);
        controller.pickFor(Slot.TAP);
        controller.openCard(Card.TEXT);
        DockLayouts before = stored;
        controller.select(Selection.item(b));
        // The form is gone with the pick: nothing it could still submit reaches button b.
        assertNull(controller.card());
        assertNull(controller.picking());
        assertEquals(before, stored);
        assertEquals(DockAct.key("tab"), controller.layout().itemsOf(0, 0).get(1).button().tap());
    }

    @Test
    public void turningPageCancelsReplacement() {
        DockRow wide = row(DockRow.Show.ALWAYS, false, key("esc", 0), key("tab", 1))
            .withPage(1, Collections.singletonList(key("up", 0)));
        storeTerminal(wide);
        controller.open();
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        controller.openCard(Card.BUTTON);
        controller.pickFor(Slot.TAP);
        controller.openCard(Card.TEXT);
        DockLayouts before = stored;
        controller.turnTo(1);
        assertNull(controller.card());
        assertNull(controller.picking());
        assertEquals(before, stored);
    }

    @Test
    public void addBlockOnLaterPageCannotSaveInvisibleBlock() {
        DockRow wide = row(DockRow.Show.ALWAYS, false, key("esc", 0)).withPage(1, Collections.singletonList(key("tab", 0)));
        storeTerminal(wide, row(DockRow.Show.ALWAYS, false, key("up", 0)));
        controller.open();
        controller.turnTo(1);
        controller.select(Selection.row(1));
        DockLayouts before = stored;
        // A Workspace's Dock is no longer offered marks (the status row is Home's): the same add path.
        controller.placeBlock(com.termux.app.controlbar.dock.DockBlock.MARKS);
        assertEquals(before, stored);
        assertEquals(DockEdit.BLOCK_FIRST_PAGE, screen.notices.get(screen.notices.size() - 1));
    }

    @Test
    public void toggleTypingResolvesPageBeforeAdding() {
        DockRow down = row(DockRow.Show.KEYBOARD_DOWN, false, key("esc", 0))
            .withPage(1, Collections.singletonList(key("tab", 0))).withPage(2, Collections.singletonList(key("up", 0)));
        DockRow always = row(DockRow.Show.ALWAYS, false, key("left", 0)).withPage(1, Collections.singletonList(key("right", 0)));
        storeTerminal(down, always);
        controller.open();
        controller.turnTo(2);
        assertEquals(2, controller.page());
        controller.toggleTyping();
        // A page the new state lacks falls back to the first, as the bar's own policy does.
        assertEquals(0, controller.page());
        assertEquals("show terminal typing 0", stage.last);
        controller.picked(entry("key:tab"));
        DockLayout layout = stored.of(DockLayoutKind.TERMINAL);
        assertEquals(2, layout.rows().get(1).pageCount());
        assertEquals(2, layout.rows().get(1).pages().get(0).size());
        assertEquals(1, layout.rows().get(1).pages().get(1).size());
    }

    private DockEditorStage.Geometry laterPageGeometry() {
        java.util.List<DockEditorStage.Box> cells0 = new java.util.ArrayList<>();
        java.util.List<DockEditorStage.Box> cells1 = new java.util.ArrayList<>();
        for (int i = 0; i < 10; i++) {
            cells0.add(new DockEditorStage.Box(20 + i * 40, 110, 20 + (i + 1) * 40, 160));
            cells1.add(new DockEditorStage.Box(20 + i * 40, 170, 20 + (i + 1) * 40, 210));
        }
        DockEditorStage.Row r0 = new DockEditorStage.Row(0, new DockEditorStage.Box(20, 110, 420, 160), 1, 2, cells0,
            Collections.<DockEditorStage.Item>emptyList());
        DockEditorStage.Row r1 = new DockEditorStage.Row(1, new DockEditorStage.Box(20, 170, 420, 210), 1, 2, cells1,
            Collections.<DockEditorStage.Item>emptyList());
        return new DockEditorStage.Geometry(new DockEditorStage.Box(0, 100, 440, 220), java.util.Arrays.asList(r0, r1));
    }

    @Test
    public void movingRowDuringReplacementCancelsPick() {
        storeTerminal(row(DockRow.Show.ALWAYS, false, key("esc", 0)), row(DockRow.Show.ALWAYS, false, key("up", 0)));
        controller.open();
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        controller.openCard(Card.BUTTON);
        controller.pickFor(Slot.TAP);
        controller.openCard(Card.TEXT);
        assertTrue(controller.moveRow(0, 1));
        assertNull(controller.card());
        assertNull(controller.picking());
        DockLayout layout = stored.of(DockLayoutKind.TERMINAL);
        assertEquals(DockAct.key("up"), layout.itemsOf(0, 0).get(0).button().tap());
        assertEquals(DockAct.key("esc"), layout.itemsOf(1, 0).get(0).button().tap());
        controller.placeButton(DockButton.of(DockAct.key("tab")));
        layout = stored.of(DockLayoutKind.TERMINAL);
        assertEquals(DockAct.key("up"), layout.itemsOf(0, 0).get(0).button().tap());
        assertEquals(DockAct.key("esc"), layout.itemsOf(1, 0).get(0).button().tap());
    }

    @Test
    public void heldBlockCannotBeDroppedOnLaterPage() {
        DockRow wide = row(DockRow.Show.ALWAYS, false, key("esc", 0)).withPage(1, Collections.singletonList(key("tab", 0)));
        storeTerminal(wide, wide);
        controller.open();
        stage.geometry = laterPageGeometry();
        controller.openSheet();
        assertTrue(controller.beginHold(null, com.termux.app.controlbar.dock.DockBlock.MARKS));
        DockEditorController.Placement over = controller.holdAt(100, 130);
        assertFalse(over.valid);
        DockLayouts before = stored;
        assertFalse(controller.holdRelease(100, 130));
        assertEquals(before, stored);
        assertTrue(controller.sheetOpen());
        assertEquals(DockEdit.BLOCK_FIRST_PAGE, screen.notices.get(screen.notices.size() - 1));
    }

    @Test
    public void heldButtonExtendsShorterTurningRow() {
        DockRow wide = row(DockRow.Show.ALWAYS, false, key("esc", 0)).withPage(1, Collections.singletonList(key("tab", 0)));
        storeTerminal(wide, row(DockRow.Show.ALWAYS, false, key("up", 0)));
        controller.open();
        stage.geometry = laterPageGeometry();
        controller.openSheet();
        assertTrue(controller.beginHold(DockButton.of(DockAct.key("left")), null));
        assertTrue(controller.holdAt(120, 190).valid);
        assertTrue(controller.holdRelease(120, 190));
        DockRow shorter = stored.of(DockLayoutKind.TERMINAL).rows().get(1);
        assertEquals(2, shorter.pageCount());
        assertEquals(2, shorter.pages().get(1).get(0).first());
        assertEquals(1, controller.changes());
        controller.undo();
        assertEquals(1, stored.of(DockLayoutKind.TERMINAL).rows().get(1).pageCount());
    }

    private void startReplacement() {
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        controller.openCard(Card.BUTTON);
        controller.pickFor(Slot.TAP);
        controller.openCard(Card.TEXT);
    }

    @Test
    public void externalChangeCancelsReplacement() {
        storeTerminal(row(DockRow.Show.ALWAYS, false, key("esc", 0)), row(DockRow.Show.ALWAYS, false, key("up", 0)));
        controller.open();
        startReplacement();
        storeTerminal(row(DockRow.Show.ALWAYS, false, key("left", 0)), row(DockRow.Show.ALWAYS, false, key("up", 0)));
        assertFalse(controller.placeButton(DockButton.of(DockAct.key("tab"))));
        assertNull(controller.picking());
        assertNull(controller.card());
        DockLayouts after = stored;
        controller.placeButton(DockButton.of(DockAct.key("right")));
        assertEquals(DockAct.key("left"), stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).get(0).button().tap());
        assertEquals(after.of(DockLayoutKind.TERMINAL).rows().get(0).pageCount(),
            stored.of(DockLayoutKind.TERMINAL).rows().get(0).pageCount());
    }

    @Test
    public void undoAndRevertCancelReplacement() {
        storeTerminal(row(DockRow.Show.ALWAYS, false, key("esc", 0)));
        controller.open();
        controller.picked(entry("key:tab"));
        startReplacement();
        controller.undo();
        assertNull(controller.picking());
        assertNull(controller.card());
        controller.picked(entry("key:tab"));
        startReplacement();
        controller.revert();
        assertNull(controller.picking());
        assertNull(controller.card());
    }

    @Test
    public void closeAfterExternalPageRemovalClearsStage() {
        DockRow wide = row(DockRow.Show.ALWAYS, false, key("esc", 0)).withPage(1, Collections.singletonList(key("tab", 0)));
        storeTerminal(wide);
        controller.open();
        controller.turnTo(1);
        DockEdit.Spot spot = DockEdit.Spot.of(0, 1, 0);
        controller.select(Selection.item(spot));
        controller.openCard(Card.BUTTON);
        screen.onCloseCard = () -> {
            storeTerminal(row(DockRow.Show.ALWAYS, false, key("esc", 0)));
            controller.setLabel(spot, "x");
        };
        controller.close();
        assertEquals("clear", stage.last);
    }

    @Test
    public void movingExistingBlockToLaterPageIsRefused() {
        DockRow wide = row(DockRow.Show.ALWAYS, false, key("esc", 0)).withPage(1, Collections.singletonList(key("tab", 0)));
        DockRow block = DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(com.termux.app.controlbar.dock.DockBlock.MARKS, 0, 2)));
        storeTerminal(wide, block);
        controller.open();
        DockLayouts before = stored;
        assertFalse(controller.move(DockEdit.Spot.of(1, 0, 0), new DockEditorGestures.Drop(0, 1, 5)));
        assertEquals(before, stored);
        assertEquals(DockEdit.BLOCK_FIRST_PAGE, screen.notices.get(screen.notices.size() - 1));
    }

    @Test
    public void aHiddenBlockAlreadyThereDoesNotLetAnotherHide() {
        DockRow wide = row(DockRow.Show.ALWAYS, false, key("esc", 0)).withPage(1, Collections.singletonList(key("tab", 0)));
        DockRow block = DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(com.termux.app.controlbar.dock.DockBlock.MARKS, 0, 2)));
        DockRow hidden = row(DockRow.Show.ALWAYS, false, key("esc", 0))
            .withPage(1, Collections.singletonList(DockItem.block(com.termux.app.controlbar.dock.DockBlock.MARKS, 0, 2)));
        storeTerminal(wide, block, hidden);
        controller.open();
        DockLayouts before = stored;
        assertFalse(controller.move(DockEdit.Spot.of(1, 0, 0), new DockEditorGestures.Drop(0, 1, 5)));
        assertEquals(before, stored);
        assertEquals(DockEdit.BLOCK_FIRST_PAGE, screen.notices.get(screen.notices.size() - 1));
    }

    private void storeBlockAndButtonRow() {
        DockRow row = DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(com.termux.app.controlbar.dock.DockBlock.MARKS, 0, 2)))
            .withPage(1, Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("esc")), 0, 2, DockItem.NO_PILL)));
        storeTerminal(row);
    }

    @Test
    public void swappingLaterPageButtonWithBlockIsRefused() {
        storeBlockAndButtonRow();
        controller.open();
        DockLayouts before = stored;
        assertFalse(controller.move(DockEdit.Spot.of(0, 1, 0), new DockEditorGestures.Drop(0, 0, 0)));
        assertEquals(before, stored);
        assertEquals(DockEdit.BLOCK_FIRST_PAGE, screen.notices.get(screen.notices.size() - 1));
    }

    @Test
    public void blockMovePreviewMatchesDrop() {
        storeBlockAndButtonRow();
        controller.open();
        DockEdit.Spot block = DockEdit.Spot.of(0, 0, 0);
        DockEdit.Result preview = DockEdit.move(controller.layouts(), controller.kind(), block, 0, 1, 5);
        assertFalse(preview.isOk());
        assertFalse(controller.move(block, new DockEditorGestures.Drop(0, 1, 5)));
        assertEquals(preview.message(), screen.notices.get(screen.notices.size() - 1));
    }

    @Test
    public void refusedBlockMoveReloadsExternalChange() {
        storeBlockAndButtonRow();
        controller.open();
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        storeTerminal(row(DockRow.Show.ALWAYS, false, key("left", 0)));
        DockLayouts external = stored;
        assertFalse(controller.move(DockEdit.Spot.of(0, 0, 0), new DockEditorGestures.Drop(0, 1, 5)));
        assertEquals(external, stored);
        assertEquals(external.of(DockLayoutKind.TERMINAL), controller.layout());
        assertTrue(controller.selection().isEmpty());
    }

    @Test
    public void addNeverTargetsAHiddenRow() {
        // No row shows while typing: the add is refused with words.
        typing = true;
        storeTerminal(row(DockRow.Show.KEYBOARD_DOWN, false, key("esc", 0)));
        DockLayouts before = stored;
        controller.open();
        controller.picked(entry("key:tab"));
        assertEquals(Collections.singletonList(Say.NO_ROW_SHOWS), screen.said);
        assertEquals(before, stored);
        controller.close();
        // The selected row shows only in the other state: the add lands in the row that shows here.
        typing = false;
        storeTerminal(row(DockRow.Show.KEYBOARD_DOWN, false, key("esc", 0)), row(DockRow.Show.TYPING, false));
        controller.open();
        controller.select(Selection.row(1));
        controller.picked(entry("key:tab"));
        DockLayout layout = stored.of(DockLayoutKind.TERMINAL);
        assertEquals(2, layout.itemsOf(0, 0).size());
        assertEquals(0, layout.itemsOf(1, 0).size());
    }

    @Test
    public void aLabelStillBeingTypedIsCommittedWhenTheEditorCloses() {
        controller.open();
        DockEdit.Spot a = DockEdit.Spot.of(0, 0, 0);
        controller.select(Selection.item(a));
        controller.openCard(Card.BUTTON);
        screen.onCloseCard = () -> controller.setLabel(a, "typed");
        controller.close();
        assertEquals("typed", stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).get(0).button().label());
    }

    private DockPickerCatalogue.Entry entry(@NonNull String id) {
        for (DockPickerCatalogue.Entry entry : controller.entries()) if (entry.id.equals(id)) return entry;
        throw new AssertionError("no entry " + id);
    }

    // ------------------------------------------------------------------------------ bands of lines (review r1)

    /** Terminal: one band of two lines holding {@code items} on page 1. */
    private void storeTerminalBand(DockItem... items) {
        storeTerminal(new DockRow(Collections.singletonList(Arrays.asList(items)), DockRow.Show.ALWAYS, false)
            .withLines(2));
    }

    private DockItem terminalItem(int row, int page, String key) {
        for (DockItem item : stored.of(DockLayoutKind.TERMINAL).itemsOf(row, page)) {
            if (!item.isBlock() && item.button().tap().equals(DockAct.key(key))) return item;
        }
        return null;
    }

    @Test
    public void groupingTwoSecondLineButtonsKeepsThemSelectedUnderTheNewPill() {
        storeTerminalBand(key("esc", 5), key("up", 0).withLine(1), key("down", 1).withLine(1));
        controller.open();
        controller.select(Selection.items(Arrays.asList(DockEdit.Spot.of(0, 0, 0, 1), DockEdit.Spot.of(0, 0, 1, 1))));
        controller.groupOrUngroup();
        DockItem up = terminalItem(0, 0, "up");
        DockItem down = terminalItem(0, 0, "down");
        assertTrue(up.pill() > 0);
        assertEquals(up.pill(), down.pill());
        assertEquals(Arrays.asList(DockEdit.Spot.of(0, 0, 0, 1), DockEdit.Spot.of(0, 0, 1, 1)),
            controller.selection().items);
        assertTrue(controller.selectionIsOnePill());
    }

    @Test
    public void removingATallItemAndALowerLineButtonIsOneRemoveOfExactlyThose() {
        storeTerminalBand(key("esc", 0), key("tab", 5).withHeight(2), key("up", 2).withLine(1), key("down", 0).withLine(1));
        controller.open();
        controller.select(Selection.items(Arrays.asList(DockEdit.Spot.of(0, 0, 5, 0), DockEdit.Spot.of(0, 0, 2, 1))));
        int before = controller.changes();
        controller.removeSelected();
        assertEquals(before + 1, controller.changes());
        DockLayout terminal = stored.of(DockLayoutKind.TERMINAL);
        List<DockItem> left = new ArrayList<>();
        for (int r = 0; r < terminal.rows().size(); r++) left.addAll(terminal.itemsOf(r, 0));
        assertEquals(2, left.size());
        assertNull(terminalItem(0, 0, "tab"));
        assertNull(terminalItem(0, 0, "up"));
        // The band split once nothing crossed its lines: esc above, down below, each where it was.
        assertEquals(2, terminal.rows().size());
        assertNotNull(terminalItem(0, 0, "esc"));
        assertNotNull(terminalItem(1, 0, "down"));
    }

    @Test
    public void anAppendedRowShowsAlwaysAndThePinnedAppsCanGrowIntoIt() {
        front = DockLayoutKind.HOME;
        controller.open();
        DockLayout home = controller.layout();
        int rows = home.rows().size();
        DockEdit.Spot apps = null;
        for (int r = 0; r < rows; r++) {
            for (DockItem item : home.itemsOf(r, 0)) {
                if (item.block() == com.termux.app.controlbar.dock.DockBlock.PINNED_APPS) apps = DockEdit.Spot.at(r, 0, item);
            }
        }
        assertNotNull(apps);
        assertEquals("the apps row is the bottom row", rows - 1, apps.row);
        controller.stepRows(1);
        assertEquals(rows + 1, stored.of(DockLayoutKind.HOME).rows().size());
        assertEquals(DockRow.Show.ALWAYS, stored.of(DockLayoutKind.HOME).rows().get(rows).show());
        assertTrue(controller.canSetHeight(apps, 2));
        assertTrue(controller.setHeight(apps, 2));
        assertEquals(2, controller.itemAt(apps).height());
    }

    @Test
    public void pinnedAppsTallerSaysWhyWhenTheRowUnderShowsDifferently() {
        front = DockLayoutKind.HOME;
        controller.open();
        DockLayout home = controller.layout();
        int rows = home.rows().size();
        DockEdit.Spot apps = null;
        for (int r = 0; r < rows; r++) {
            for (DockItem item : home.itemsOf(r, 0)) {
                if (item.block() == com.termux.app.controlbar.dock.DockBlock.PINNED_APPS) apps = DockEdit.Spot.at(r, 0, item);
            }
        }
        assertNotNull(apps);
        controller.stepRows(1);
        controller.select(Selection.row(rows));
        controller.setShow(DockRow.Show.KEYBOARD_DOWN);
        assertFalse(controller.canSetHeight(apps, 2));
        int said = screen.notices.size();
        assertFalse(controller.setHeight(apps, 2));
        assertEquals(DockEdit.ROWS_SHOW_APART, screen.notices.get(said));
        assertEquals(1, controller.itemAt(apps).height());
    }

    @Test
    public void aRefusedAimedPickKeepsTheAimForTheNextPick() {
        storeTerminalBand(key("esc", 0), key("tab", 3));
        controller.open();
        controller.aimAt(new DockEditorGestures.Target(DockEditorGestures.Kind.EMPTY_CELL, 0, 2, null, 0));
        // The Marks need more cells than cell 2 has before tab: refused, the aim stays.
        assertFalse(controller.placeBlock(com.termux.app.controlbar.dock.DockBlock.MARKS));
        assertTrue(controller.placeButton(DockButton.of(DockAct.key("up"))));
        assertEquals(2, terminalItem(0, 0, "up").first());
        assertEquals(0, terminalItem(0, 0, "up").line());
    }

    @Test
    public void closingAnAimedSheetDropsItsAim() {
        storeTerminalBand(key("esc", 0));
        controller.open();
        controller.aimAt(new DockEditorGestures.Target(DockEditorGestures.Kind.EMPTY_CELL, 0, 6, null, 1));
        controller.endAdd();
        assertTrue(controller.placeButton(DockButton.of(DockAct.key("up"))));
        DockItem up = terminalItem(0, 0, "up");
        assertEquals("first free cell, not the old aim", 1, up.first());
        assertEquals(0, up.line());
    }

    @Test
    public void addingAtACellOnAShorterRowsMissingPageMakesThePageInOneStep() {
        List<List<DockItem>> three = Arrays.asList(Collections.singletonList(key("a", 0)),
            Collections.singletonList(key("b", 0)), Collections.singletonList(key("c", 0)));
        List<List<DockItem>> two = Arrays.asList(Collections.singletonList(key("x", 0)),
            Collections.singletonList(key("y", 0)));
        storeTerminal(new DockRow(three, DockRow.Show.ALWAYS, false), new DockRow(two, DockRow.Show.ALWAYS, false));
        controller.open();
        controller.turnTo(2);
        int before = controller.changes();
        controller.aimAt(new DockEditorGestures.Target(DockEditorGestures.Kind.EMPTY_CELL, 1, 4, null, 0));
        assertTrue(controller.placeButton(DockButton.of(DockAct.key("tab"))));
        assertEquals(before + 1, controller.changes());
        DockRow row = stored.of(DockLayoutKind.TERMINAL).rows().get(1);
        assertEquals(3, row.pages().size());
        assertEquals(4, terminalItem(1, 2, "tab").first());
    }

    @Test
    public void aStraightDropOntoAnotherLineOfTheSameColumnIsSaved() {
        storeTerminalBand(key("esc", 3));
        controller.open();
        assertTrue(controller.move(DockEdit.Spot.of(0, 0, 3, 0), new DockEditorGestures.Drop(0, 0, 3, 1)));
        DockItem esc = terminalItem(0, 0, "esc");
        assertEquals(3, esc.first());
        assertEquals(1, esc.line());
    }

    @Test
    public void aCarriedButtonLandsOnTheLowerLineUnderAnOccupiedCell() {
        storeTerminalBand(key("esc", 4));
        controller.open();
        List<DockEditorStage.Box> cells = new ArrayList<>();
        for (int i = 0; i < 10; i++) cells.add(new DockEditorStage.Box(20 + i * 40, 110, 20 + (i + 1) * 40, 190));
        stage.geometry = new DockEditorStage.Geometry(new DockEditorStage.Box(0, 100, 440, 220),
            Collections.singletonList(new DockEditorStage.Row(0, new DockEditorStage.Box(20, 110, 420, 190), 0, 1,
                cells, Collections.<DockEditorStage.Item>emptyList(), 2)));
        controller.openSheet();
        assertTrue(controller.beginHold(DockButton.of(DockAct.key("tab")), null));
        // Cell 4, the lower half of the band: line 2.
        assertTrue(controller.holdRelease(200, 170));
        DockItem tab = terminalItem(0, 0, "tab");
        assertEquals(4, tab.first());
        assertEquals(1, tab.line());
        DockItem esc = terminalItem(0, 0, "esc");
        assertEquals(4, esc.first());
        assertEquals(0, esc.line());
        assertEquals(2, stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).size());
    }

    private static final class FakeStage implements DockEditorStage {
        String last;
        @Nullable Listener listener;
        Geometry geometry = Geometry.EMPTY;

        @Override public void show(@NonNull DockLayoutKind kind, boolean typing, int page) {
            last = "show " + kind.id() + " " + (typing ? "typing" : "down") + " " + page;
        }
        @Override public void clear() { last = "clear"; }
        @NonNull @Override public Geometry geometry() { return geometry; }
        @Override public void setListener(@Nullable Listener l) { listener = l; }
    }

    // ------------------------------------------------------------------------------ edit mode's Dock things

    @Test
    public void replaceKeepsThePlaceAndWidth() {
        storeTerminal(row(DockRow.Show.ALWAYS, false,
            DockItem.button(DockButton.of(DockAct.key("esc")), 2, 2, DockItem.NO_PILL)));
        controller.open();
        assertTrue(controller.replace(DockEdit.Spot.of(0, 0, 2), DockButton.of(DockAct.key("tab")), null));
        DockItem placed = stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).get(0);
        assertEquals(2, placed.first());
        assertEquals(2, placed.width());
        assertEquals(DockAct.key("tab"), placed.button().tap());
        assertEquals(DockEdit.Spot.of(0, 0, 2), controller.selection().single());
    }

    @Test
    public void replacingAButtonWithABlockGivesTheBlockItsPlace() {
        storeTerminal(row(DockRow.Show.ALWAYS, false, key("esc", 0),
            DockItem.button(DockButton.of(DockAct.key("tab")), 3, 3, DockItem.NO_PILL)));
        controller.open();
        assertTrue(controller.replace(DockEdit.Spot.of(0, 0, 3), null, com.termux.app.controlbar.dock.DockBlock.MARKS));
        DockItem placed = null;
        for (DockItem item : stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0)) if (item.isBlock()) placed = item;
        assertEquals(3, placed.first());
        assertEquals(3, placed.width());
    }

    @Test
    public void reservedStatusCellsAreNeitherMovedNorDroppedOn() {
        front = DockLayoutKind.HOME;
        stored = DockLayouts.linked(DockLayout.of(Arrays.asList(
            DockLayoutDefaults.statusRow(DockLayout.DEFAULT_CELLS), row(DockRow.Show.ALWAYS, false, key("esc", 0)))),
            stored.of(DockLayoutKind.TERMINAL));
        controller.setStatusPlaceSource(() -> com.termux.app.controlbar.StatusPlacement.TOP);
        controller.open();
        DockLayout home = stored.of(DockLayoutKind.HOME);
        DockEdit.Spot status = null;
        for (int r = 0; r < home.rows().size() && status == null; r++) {
            for (DockItem item : home.itemsOf(r, 0)) {
                if (item.isBlock() && item.block().isStatus()) {
                    status = DockEdit.Spot.of(r, 0, item.first());
                    break;
                }
            }
        }
        assertTrue(controller.isReserved(status));
        DockLayouts before = stored;
        assertFalse(controller.move(status, new DockEditorGestures.Drop(status.row, 0, home.cells() - 1)));
        assertEquals(before, stored);
        assertEquals(DockRefusals.STATUS_CELL, screen.notices.get(screen.notices.size() - 1));
        controller.setStatusPlaceSource(() -> com.termux.app.controlbar.StatusPlacement.DOCK);
        assertFalse(controller.isReserved(status));
    }

    @Test
    public void moveBelowReservedStatusIsAllowed() {
        front = DockLayoutKind.HOME;
        // The status row as a band of two lines: its blocks on line 1, line 2 free under them.
        DockRow status = DockLayoutDefaults.statusRow(DockLayout.DEFAULT_CELLS).withLines(2);
        stored = DockLayouts.linked(DockLayout.of(Arrays.asList(status,
            row(DockRow.Show.KEYBOARD_DOWN, true, key("esc", 0)))), stored.of(DockLayoutKind.TERMINAL));
        controller.setStatusPlaceSource(() -> com.termux.app.controlbar.StatusPlacement.TOP);
        controller.open();
        DockEdit.Spot esc = DockEdit.Spot.of(1, 0, 0);
        // Onto the reserved chip's own cell: refused.
        DockLayouts before = stored;
        assertFalse(controller.move(esc, new DockEditorGestures.Drop(0, 0, 0, 0)));
        assertEquals(before, stored);
        assertEquals(DockRefusals.STATUS_CELL, screen.notices.get(screen.notices.size() - 1));
        // The free cell under it shares no cell with it: the drop is saved.
        assertTrue(controller.move(esc, new DockEditorGestures.Drop(0, 0, 0, 1)));
        DockLayout home = stored.of(DockLayoutKind.HOME);
        assertEquals(DockButton.of(DockAct.key("esc")), home.rows().get(0).itemAt(0, 1, 0).button());
        assertTrue(home.rows().get(0).itemAt(0, 0, 0).isBlock());
    }

    @Test
    public void replaceBlockOnSplitLowerLineKeepsItsCell() {
        // A saved band of two lines nothing crosses: esc on line 1, the Marks under it on line 2.
        DockItem esc = DockItem.button(DockButton.of(DockAct.key("esc")), 2, 2, DockItem.NO_PILL);
        DockItem marks = DockItem.block(com.termux.app.controlbar.dock.DockBlock.MARKS, 2, 2).withLine(1);
        storeTerminalBand(esc, marks);
        controller.open();
        assertTrue(controller.replace(DockEdit.Spot.of(0, 0, 2, 1), DockButton.of(DockAct.key("tab")), null));
        DockLayout terminal = stored.of(DockLayoutKind.TERMINAL);
        // The new button stands on the old block's line and cells; the band and esc are as they were.
        assertEquals(1, terminal.rows().size());
        assertEquals(2, terminal.rows().get(0).lines());
        assertEquals(esc, terminal.rows().get(0).itemAt(0, 0, 2));
        DockItem tab = terminal.rows().get(0).itemAt(0, 1, 2);
        assertEquals(DockAct.key("tab"), tab.button().tap());
        assertEquals(2, tab.first());
        assertEquals(2, tab.width());
        assertEquals(1, tab.line());
        assertEquals(DockEdit.Spot.of(0, 0, 2, 1), controller.selection().single());
    }

    @Test
    public void rowsPlusMakesRoomForTallAppsWithAz() {
        front = DockLayoutKind.HOME;
        DockLayouts shipped = DockLayoutDefaults.shipped(false, false, true);
        stored = DockLayouts.linked(shipped.of(DockLayoutKind.HOME), stored.of(DockLayoutKind.TERMINAL));
        controller.open();
        DockLayout home = controller.layout();
        int rows = home.rows().size();
        assertTrue("the A-Z strip is the bottom row", home.rows().get(rows - 1).isAzStrip());
        DockEdit.Spot apps = null;
        for (int r = 0; r < rows; r++) {
            for (DockItem item : home.itemsOf(r, 0)) {
                if (item.block() == com.termux.app.controlbar.dock.DockBlock.PINNED_APPS) apps = DockEdit.Spot.at(r, 0, item);
            }
        }
        assertNotNull(apps);
        assertEquals(rows - 2, apps.row);
        controller.stepRows(1);
        List<DockRow> after = stored.of(DockLayoutKind.HOME).rows();
        assertEquals(rows + 1, after.size());
        assertTrue("the new line goes under the Pinned apps", after.get(apps.row + 1).isEmpty());
        assertTrue("and above the A-Z strip", after.get(rows).isAzStrip());
        assertTrue(controller.canSetHeight(apps, 2));
        assertTrue(controller.setHeight(apps, 2));
        assertEquals(2, controller.itemAt(apps).height());
        assertTrue(stored.of(DockLayoutKind.HOME).rows().get(rows - 1).isAzStrip());
    }

    @Test
    public void thingIdsNameSpotsAndRows() {
        DockEdit.Spot spot = DockEdit.Spot.of(1, 2, 3);
        DockEdit.Spot next = DockEdit.Spot.of(1, 2, 5);
        assertEquals(spot, DockThings.spotOf(DockThings.itemId(spot)));
        assertEquals(4, DockThings.rowOf(DockThings.rowId(4)));
        assertNull(DockThings.spotOf(DockThings.rowId(4)));
        assertEquals(-1, DockThings.rowOf(DockThings.itemId(spot)));
        assertNull(DockThings.spotOf("dock"));
        com.termux.app.things.Selection things = new com.termux.app.things.Selection();
        things.select(DockThings.itemId(spot));
        things.add("widget:7");
        things.add(DockThings.itemId(next));
        DockEditorGestures.Selection mine = DockThings.selectionOf(things);
        assertEquals(Arrays.asList(spot, next), mine.items);
        assertEquals(Arrays.asList(DockThings.itemId(spot), DockThings.itemId(next)), DockThings.idsOf(mine));
        things.add(DockThings.rowId(0));
        assertEquals(0, DockThings.selectionOf(things).row);
    }

    private static final class FakeScreen implements DockEditorController.Screen {
        int created;
        boolean disposed;
        final List<String> notices = new ArrayList<>();
        final List<Say> said = new ArrayList<>();

        @Override public void refresh() { }
        @Override public void notice(@NonNull String message) { notices.add(message); }
        @Override public void say(@NonNull Say what) { said.add(what); }
        /** The removals offered, and the Undo each carries. */
        final List<List<com.termux.app.controlbar.dock.DockItem>> removals = new ArrayList<>();
        final List<Runnable> undos = new ArrayList<>();
        @Override public void removed(@NonNull List<com.termux.app.controlbar.dock.DockItem> items,
                                      @NonNull Runnable undo) {
            removals.add(items);
            undos.add(undo);
        }
        @Override public void showCard(@NonNull Card card) { }
        /** What the card's field does when the card goes: a label committed on focus loss. */
        Runnable onCloseCard;
        @Override public void closeCard() { if (onCloseCard != null) onCloseCard.run(); }
        @Override public void showSheet() { }
        @Override public void closeSheet() { }
        @Override public void dispose() { disposed = true; }
    }
}
