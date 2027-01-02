package com.termux.app.controlbar.dock.editor;

import com.termux.app.controlbar.dock.DockTestHomes;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.controlbar.DockPages;
import com.termux.app.controlbar.dock.DockLayoutStore;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.editmode.DockBoard;
import com.termux.app.editmode.EditSession;
import com.termux.app.journal.EditJournal;
import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.things.AddItem;
import com.termux.app.things.Selection;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingCard;
import com.termux.app.things.ThingIds;
import com.termux.app.things.ThingProvider;
import com.termux.app.window.WindowLayer;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import android.view.MotionEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The Dock's things driven as edit mode drives them, over a stand-in for the live Dock whose
 * geometry lands only when told (as {@code ControlBarView} posts it after a step's layout pass).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp")
public class DockThingsIntegrationTest {

    /** Where the stand-in lays the Dock out, px: the rows start right of the row handles. */
    private static final int LEFT = 80;
    private static final int TOP = 400;
    private static final int CELL = 40;
    /** One cell of the ten the stage draws, in units. */
    private static final int C = DockLayout.UNITS / 10;
    /** The line across, px: ten cells of {@link #CELL}. */
    private static final int WIDTH_PX = 10 * CELL;
    private static final int ROW = 48;

    private Activity activity;
    private FrameLayout root;
    private FrameLayout editorLayer;
    /** The journal of the visit {@link #openAsStored} began. */
    private EditJournal journal;
    private DockThings things;
    private final FakeStage stage = new FakeStage();
    private final FakeEditMode editMode = new FakeEditMode();
    private DockLayoutKind front = DockLayoutKind.TERMINAL;

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        root = new FrameLayout(activity);
        editorLayer = new FrameLayout(activity);
        editorLayer.setId(WindowLayer.EDITOR.hostId());
        root.addView(editorLayer);
        activity.setContentView(root);
        things = new DockThings(this::host, editMode);
    }

    @Nullable
    private LauncherDockEditorHost host() {
        LauncherDockEditorHost host = new LauncherDockEditorHost(activity, stage, () -> front, () -> false,
            () -> true, () -> false, () -> false, job -> false, () -> 0xFFFFFFFF);
        host.setSearchFocus(editor -> searchFocus.add(editor != null));
        return host;
    }

    /** What quick add's search told the keyboard owner, in order: true asks for it, false hands it back. */
    private final List<Boolean> searchFocus = new ArrayList<>();

    /** The window's layout pass, then whatever it posted. */
    private void layout() {
        root.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1000, 2000);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        root.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1000, 2000);
    }

    private void store(@NonNull DockLayouts layouts) {
        assertNull(DockLayoutStore.shared(activity).update(layouts));
    }

    /** Where unit edge {@code unit} stands on the stage, px. */
    private static int px(int unit) {
        return LEFT + (int) ((long) unit * WIDTH_PX / DockLayout.UNITS);
    }

    @NonNull
    private static DockLayout keys(@NonNull String... at) {
        List<DockItem> items = new ArrayList<>();
        for (int i = 0; i < at.length; i++) {
            if (at[i] != null) items.add(DockItem.button(DockButton.of(DockAct.key(at[i])), i * C, C));
        }
        return DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, false, items)));
    }

    /** Terminal: a, b at cells 0 and 1, c at cell 3; Linux apps follows Terminal. */
    private void open() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        store(DockLayouts.linked(shipped.of(DockLayoutKind.HOME), keys("a", "b", null, "c")));
        openAsStored();
    }

    private void openAsStored() {
        journal = new EditJournal();
        things.attach(journal);
        assertTrue(things.isOpen());
        stage.land();
    }

    @NonNull
    private DockEditorController controller() {
        DockEditorController controller = things.controller();
        assertNotNull(controller);
        return controller;
    }

    @NonNull
    private static String id(int row, int page, int first) {
        return DockThings.itemId(DockEdit.Spot.of(row, page, first * C));
    }

    @NonNull
    private Thing thing(@NonNull String id) {
        Thing thing = things.find(id);
        assertNotNull(id, thing);
        return thing;
    }

    /** The middle of cell {@code cell} of the first row, screen px. */
    private float cellX(int cell) {
        // The row's box starts at its first cell.
        Thing.Box row = thing(DockThings.rowId(0)).onScreen();
        return row.left + cell * CELL + CELL / 2f;
    }

    private float rowY() {
        Thing.Box row = thing(DockThings.rowId(0)).onScreen();
        return (row.top + row.bottom) / 2f;
    }

    @Nullable
    private DockItem at(@NonNull DockLayoutKind kind, int first) {
        return atUnit(kind, first * C);
    }

    private DockItem atUnit(@NonNull DockLayoutKind kind, int first) {
        for (DockItem item : DockLayoutStore.shared(activity).current().of(kind).itemsOf(0, 0)) {
            if (item.first() == first) return item;
        }
        return null;
    }

    // ------------------------------------------------------------------------------ Add and Replace

    @Test
    public void addAndReplaceFromEditMode() {
        open();
        AddItem tab = new AddItem(AddItem.KIND_DOCK, "key:tab", "Tab", DockButton.of(DockAct.key("tab")));
        assertTrue(things.canPlace(tab, null));
        String placed = things.place(tab, null);
        assertNotNull(placed);
        DockEdit.Spot spot = DockThings.spotOf(placed);
        assertNotNull(spot);
        assertEquals(DockButton.of(DockAct.key("tab")), atUnit(DockLayoutKind.TERMINAL, spot.first).button());
        stage.land();
        assertNotNull("the new key is a thing once the Dock lays it out", things.find(placed));

        // Replace keeps the row, the page and the width: b at cell 1 becomes Esc there.
        String b = id(0, 0, 1);
        AddItem esc = new AddItem(AddItem.KIND_DOCK, "key:esc", "Esc", DockButton.of(DockAct.key("esc")));
        assertTrue(things.canPlace(esc, b));
        assertEquals(b, things.place(esc, b));
        DockItem replaced = at(DockLayoutKind.TERMINAL, 1);
        assertNotNull(replaced);
        assertEquals(C, replaced.width(), 2);
        assertEquals(DockButton.of(DockAct.key("esc")), replaced.button());
        // A block wider than the key cannot keep its width; a thing that is not the Dock's is not replaced.
        AddItem clock = new AddItem(AddItem.KIND_DOCK, "block:clock", "Clock", DockBlock.CLOCK);
        assertFalse(things.canPlace(clock, b));
        assertFalse(things.canPlace(esc, "widget:7"));
        AddItem widget = new AddItem(AddItem.KIND_WIDGET, "clock", "Clock", null);
        assertFalse(things.canPlace(widget, null));
    }

    private static final AddItem TAB = new AddItem(AddItem.KIND_DOCK, "key:tab", "Tab",
        DockButton.of(DockAct.key("tab")));
    private static final AddItem ESC = new AddItem(AddItem.KIND_DOCK, "key:esc", "Esc",
        DockButton.of(DockAct.key("esc")));

    /** The one Add sheet as the activity makes it, over the editor layer, offering Tab and Esc. */
    @NonNull
    private com.termux.app.editmode.add.AddSheetController addSheet(
            @NonNull java.util.function.Supplier<List<ThingProvider>> providers,
            @NonNull java.util.function.Consumer<String> select) {
        return addSheet(providers, select, Arrays.asList(TAB, ESC));
    }

    /** The one Add sheet as the activity makes it, over the editor layer, offering {@code offered}. */
    @NonNull
    private com.termux.app.editmode.add.AddSheetController addSheet(
            @NonNull java.util.function.Supplier<List<ThingProvider>> providers,
            @NonNull java.util.function.Consumer<String> select, @NonNull List<AddItem> offered) {
        return new com.termux.app.editmode.add.AddSheetController(
            new com.termux.app.editmode.add.AddSheetController.Host() {
                @NonNull @Override public android.content.Context context() { return activity; }
                @Nullable @Override public ViewGroup layer() { return editorLayer; }
                @Nullable @Override public com.termux.app.surfaces.EditSurfaceLook.Glass glass() { return null; }
                @Nullable @Override public com.termux.app.launcher.widget.WidgetAddSource widgets() { return null; }
                @NonNull @Override public List<AddItem> dockItems() { return offered; }
                @NonNull @Override public List<AddItem> apps() { return Collections.emptyList(); }
                @Nullable @Override public android.graphics.drawable.Drawable iconOf(@NonNull AddItem item) { return null; }
                @NonNull @Override public List<ThingProvider> providers() { return providers.get(); }
                @Nullable @Override public ThingProvider providerOf(@Nullable String thingId) {
                    return thingId != null && thingId.startsWith(ThingIds.DOCK_ITEM_PREFIX) ? things : null;
                }
                @Override public void select(@NonNull String thingId) { select.accept(thingId); }
                @Override public void searchFocus(@Nullable View editor) { }
                @Override public void listenLook(@Nullable Runnable changed) { }
            });
    }

    /** The view in {@code root} that {@code says} describes, or null. */
    @Nullable
    private static View described(@NonNull View root, @NonNull String says) {
        if (says.contentEquals(String.valueOf(root.getContentDescription())) && root.isShown()) return root;
        if (!(root instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) root;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = described(group.getChildAt(i), says);
            if (found != null) return found;
        }
        return null;
    }

    @Nullable
    private static <T extends View> T first(@NonNull View root, @NonNull Class<T> type) {
        if (type.isInstance(root)) return type.cast(root);
        if (!(root instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) root;
        for (int i = 0; i < group.getChildCount(); i++) {
            T found = first(group.getChildAt(i), type);
            if (found != null) return found;
        }
        return null;
    }

    /** Tap and Swipe up are sub-pages of the card: a tile fills the slot; Back closes the page and keeps the button. */
    @Test
    public void swipeUpOnTheBoardIsASubPageAndBackClosesIt() {
        open();
        things.arrange(true, null);
        DockEdit.Spot b = DockEdit.Spot.of(0, 0, C);
        controller().select(DockEditorGestures.Selection.item(b));
        DockButton before = controller().itemAt(b).button();
        controller().pickFor(DockEditorController.Slot.UP);
        assertEquals(activity.getString(R.string.dock_editor_swipe_up), things.subPage());
        assertFalse("no block in a slot", things.tableOffers(tableItem("block:apps")));
        assertTrue(things.tableOffers(tableItem("action:pane.split")));
        things.tablePick(tableItem("key:esc"));
        assertNull(things.subPage());
        DockButton after = controller().itemAt(b).button();
        assertEquals(before.tap(), after.tap());
        assertEquals(DockAct.key("esc"), after.up());

        controller().pickFor(DockEditorController.Slot.TAP);
        assertEquals(activity.getString(R.string.dock_editor_tap), things.subPage());
        assertTrue(things.onBack());
        assertNull(things.subPage());
        assertNull(controller().picking());
        assertEquals(after, controller().itemAt(b).button());

        // Selecting something else lets go of a sub-page.
        controller().pickFor(DockEditorController.Slot.TAP);
        assertNotNull(things.subPage());
        controller().select(DockEditorGestures.Selection.item(DockEdit.Spot.of(0, 0, 0)));
        assertNull(things.subPage());
    }

    /** Home's top row is a row of its board: a status item moves onto it and a button is refused there. */
    @Test
    public void statusItemsAndButtonsMoveOntoTheTopRow() {
        // The shipped Home holds its status on top; start from one with its status in the Dock.
        store(DockLayouts.linked(com.termux.app.controlbar.dock.StatusItems.withTopRow(
            com.termux.app.controlbar.dock.DockTestHomes.home(true, false, false)),
            keys("a", "b", null, "c")));
        openAsStored();
        things.arrange(true, null);
        controller().chooseKind(DockLayoutKind.HOME);
        DockLayout home = controller().layout();
        int top = com.termux.app.controlbar.dock.StatusItems.topIndex(home);
        assertEquals("held last", home.rows().size() - 1, top);
        assertTrue(com.termux.app.controlbar.dock.StatusItems.top(home).isEmpty());
        DockEdit.Spot weather = DockEdit.Spot.of(0, 0, 9 * C);
        assertEquals(DockBlock.WEATHER, controller().itemAt(weather).block());
        assertTrue(controller().move(weather, new DockEditorGestures.Drop(top, 0, 9 * C)));
        List<DockItem> held = com.termux.app.controlbar.dock.StatusItems.top(controller().layout());
        assertEquals(1, held.size());
        assertEquals(DockBlock.WEATHER, held.get(0).block());
        // A button tapped in the table lands in the Dock, and moves up there as any item.
        AddItem esc = tableItem("key:esc");
        assertNotNull(esc);
        String placed = things.place(esc, null);
        assertNotNull(placed);
        DockEdit.Spot spot = DockThings.spotOf(placed);
        assertFalse(controller().layout().rows().get(spot.row).isTop());
        int topNow = com.termux.app.controlbar.dock.StatusItems.topIndex(controller().layout());
        assertTrue(controller().move(spot, new DockEditorGestures.Drop(topNow, 0, 0)));
        assertEquals(2, com.termux.app.controlbar.dock.StatusItems.top(controller().layout()).size());
        // A Workspace holds its own top row, last, over its panes.
        controller().chooseKind(DockLayoutKind.TERMINAL);
        DockLayout terminal = controller().layout();
        assertEquals(terminal.rows().size() - 1, com.termux.app.controlbar.dock.StatusItems.topIndex(terminal));
    }

    /** A tile tapped in the table: once the Dock has laid out its place it flashes there, and it is never selected. */
    @Test
    public void aTappedTileFlashesWhereItLandsAndIsNotSelected() {
        open();
        things.arrange(true, null);
        AddItem esc = tableItem("key:esc");
        assertNotNull(esc);
        String placed = things.place(esc, null);
        assertNotNull(placed);
        things.tablePlaced(placed);
        assertFalse("edit mode is not told of the model's selection", editMode.selection.contains(placed));
        stage.land();
        assertTrue("it flashes where it landed", things.overlay().flashing());
        assertEquals("nothing is selected", DockEditorGestures.Selection.NONE, controller().selection());
        assertFalse(editMode.selection.contains(placed));
        assertNotNull("and it is on the Dock", controller().itemAt(DockThings.spotOf(placed)));
    }

    /** The places show from the pick-up to the end of the carry, on the Dock or off it, and not after. */
    @Test
    public void thePlacesShowForAsLongAsSomethingIsHeld() {
        open();
        things.arrange(true, null);
        AddItem esc = tableItem("key:esc");
        assertNotNull(esc);
        things.carryBegan(esc);
        assertFalse("before the finger is over the Dock", things.overlay().gridRows().isEmpty());
        assertTrue(things.carryOver(esc, cellX(7), rowY()));
        things.carryLeft(esc);
        assertFalse("and back over the list", things.overlay().gridRows().isEmpty());
        things.carryEnded(esc);
        assertTrue(things.overlay().gridRows().isEmpty());
        assertFalse(controller().holding());
    }

    /** A tile carried from the table and dropped in the free run after c is placed as a tapped one: it flashes and is let go. */
    @Test
    public void aDroppedTileLeavesTheTableStanding() {
        open();
        things.arrange(true, null);
        AddItem esc = tableItem("key:esc");
        assertNotNull(esc);
        assertTrue("over the free run", things.carryOver(esc, cellX(7), rowY()));
        String placed = things.dropAt(esc, cellX(7), rowY());
        assertNotNull(placed);
        assertFalse("the sheet does not pick it", things.picksDropped());
        stage.land();
        assertEquals("nothing is selected", DockEditorGestures.Selection.NONE, controller().selection());
        assertFalse("the table stands", things.itemFormOpen());
        assertNotNull("and it is on the Dock", controller().itemAt(DockThings.spotOf(placed)));
    }

    /** The card's Left and Right group with the item beside it; the group's card opens a member, and Back returns to it. */
    @Test
    public void theCardGroupsWithTheItemBesideItAndTheGroupsCardOpensItsItems() {
        open();
        things.arrange(true, null);
        DockEdit.Spot a = DockEdit.Spot.of(0, 0, 0);
        DockEdit.Spot b = DockEdit.Spot.of(0, 0, C);
        controller().select(DockEditorGestures.Selection.item(b));
        assertFalse(controller().groupedWithBeside(b, true));
        controller().groupWithBeside(b, true, true);
        assertTrue(controller().groupedWithBeside(b, true));
        assertEquals("the item stays picked", b, controller().selection().single());

        controller().select(DockEditorGestures.Selection.group(a));
        assertEquals(java.util.Arrays.asList(a, b), controller().members(a));
        ThingCard card = things.itemCard();
        Thing group = things.find(DockThings.groupId(a));
        assertNotNull(group);
        View view = card.build(activity, group);
        editorLayer.addView(view);
        card.shown(group);
        TextView member = textNamed(view, "B");
        assertNotNull("its items are listed: " + texts(view), member);
        ((View) member.getParent()).performClick();
        assertEquals(b, controller().selection().single());
        assertTrue(things.onBack());
        assertEquals("Back on a member's card is the group's", a, controller().selection().group);
        assertTrue(things.onBack());
        assertTrue("and then the table", controller().selection().isEmpty());
    }

    /** A sub-page let go of by another selection does not come back with its item. */
    @Test
    public void aSubPageDoesNotReopenWhenItsItemIsSelectedAgain() {
        open();
        things.arrange(true, null);
        DockEdit.Spot a = DockEdit.Spot.of(0, 0, 0);
        DockEdit.Spot b = DockEdit.Spot.of(0, 0, C);
        controller().select(DockEditorGestures.Selection.item(b));
        controller().pickFor(DockEditorController.Slot.TAP);
        assertNotNull(things.subPage());
        controller().select(DockEditorGestures.Selection.item(a));
        assertNull(things.subPage());
        controller().select(DockEditorGestures.Selection.item(b));
        assertNull("it stays closed", things.subPage());
    }

    /** A number button offers the least number the layout does not hold yet. */
    @Test
    public void aNumberTileOffersTheNextFreeNumber() {
        open();
        AddItem first = tableItem("action:pane.go.1");
        assertNotNull(first);
        assertNotNull(things.place(first, null));
        assertNull("1 is taken", tableItem("action:pane.go.1"));
        assertNotNull("2 is next", tableItem("action:pane.go.2"));
    }

    @Nullable
    private AddItem tableItem(@NonNull String key) {
        List<AddItem> items = things.shelfItems(activity);
        if (items != null) for (AddItem item : items) if (item.key.equals(key)) return item;
        return null;
    }

    /** The board resizes by its corner alone, and a selected key's form opens from its strip and closes with Back. */
    @Test
    public void arrangeSelectionHasItsEdgesAndAStripThatOpensItsForm() {
        open();
        things.arrange(true, null);
        String b = id(0, 0, 1);
        editMode.select(b);
        stage.land();
        assertTrue("a new selection opens as its card", things.itemFormOpen());
        Thing.Box at = thing(b).onScreen();
        com.termux.app.things.Selection chosen = new com.termux.app.things.Selection();
        chosen.select(b);
        assertNotNull("a bar at the key's side", things.handleAt(at.right - 2f, (at.top + at.bottom) / 2f, chosen));
        assertTrue("Back closes the card", things.onBack());
        assertFalse(things.itemFormOpen());
        assertNull("and lets the key go: the table stands again", controller().selection().single());
    }

    /** A tile whose card picks where it goes is placed selected with its card open: the value is the next thing to choose. */
    @Test
    public void aTappedValuedTileIsPlacedWithItsCardOpen() {
        open();
        things.arrange(true, null);
        AddItem form = tableItem("action:keyboard.set_form:form=floating");
        assertNotNull(form);
        String placed = things.place(form, null);
        assertNotNull(placed);
        things.tablePlaced(placed);
        assertEquals(DockThings.spotOf(placed), controller().selection().single());
        assertTrue("its card is open", things.itemFormOpen());
    }

    /** Close on the picked item's card lets the item go: the table stands again and Back is not the Dock's. */
    @Test
    public void closeLetsThePickedItemGo() {
        open();
        things.arrange(true, null);
        editMode.select(id(0, 0, 1));
        stage.land();
        assertTrue(things.itemFormOpen());
        things.closeItemForTest();
        assertNull(controller().selection().single());
        assertFalse(things.itemFormOpen());
        assertFalse(things.holdsBack());
    }

    /** Tap once picks an item and its card opens at once; a second tap lets it go. */
    @Test
    public void aTapOpensTheItemsCardAndASecondLetsItGo() {
        open();
        things.arrange(true, null);
        DockEdit.Spot b = DockEdit.Spot.of(0, 0, C);
        DockEditorGestures.Target target = new DockEditorGestures.Target(DockEditorGestures.Kind.ITEM, 0, 0,
            new DockEditorStage.Item(b, new DockEditorStage.Box(0, 0, 10, 10), 1));
        controller().tap(target);
        assertEquals(b, controller().selection().single());
        assertTrue("its card opened", things.itemFormOpen());
        controller().tap(target);
        assertTrue("nothing is picked", controller().selection().isEmpty());
        assertFalse("the table stands again", things.itemFormOpen());
    }

    /** A steady layout is arranged keyboard-down, whichever way the editor came to it. */
    @Test
    public void aSteadyLayoutIsAlwaysArrangedKeyboardDown() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        store(DockLayouts.linked(shipped.of(DockLayoutKind.HOME), keys("a", "b").withSteady(true)));
        front = DockLayoutKind.HOME;
        openAsStored();
        things.arrange(true, null);
        things.showTyping(true);
        assertTrue("Home follows the keyboard", things.typingShown());
        controller().chooseKind(DockLayoutKind.TERMINAL);
        assertFalse("Terminal is steady: keyboard-down", things.typingShown());

        // Undo puts steady back while the keyboard-up rows are shown.
        controller().setSteady(false);
        assertFalse(controller().layout().steady());
        things.showTyping(true);
        assertTrue(things.typingShown());
        controller().undo();
        assertTrue(controller().layout().steady());
        assertFalse("steady again: keyboard-down", things.typingShown());
    }

    /** Leaving Arrange puts back the keyboard state asked for before it, and a steady layout still stands keyboard-down. */
    @Test
    public void leavingArrangeKeepsASteadyLayoutKeyboardDown() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        store(DockLayouts.linked(shipped.of(DockLayoutKind.HOME), keys("a", "b").withSteady(true)));
        front = DockLayoutKind.HOME;
        openAsStored();
        things.arrange(true, null);
        things.showTyping(true);
        assertTrue(things.typingShown());
        controller().chooseKind(DockLayoutKind.TERMINAL);
        assertFalse(things.typingShown());
        things.arrange(false, null);
        assertFalse("Terminal is steady: still keyboard-down", things.typingShown());
        assertFalse("the keyboard state asked for before Arrange", controller().typingWanted());
        controller().chooseKind(DockLayoutKind.HOME);
        things.arrange(true, null);
        assertFalse("the next Arrange opens keyboard-down", things.typingShown());
    }

    /** A steady layout visited and left: Home shows the keyboard state asked for again. */
    @Test
    public void aSteadyLayoutLeftBehindGivesTheAskedStateBack() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        store(DockLayouts.linked(shipped.of(DockLayoutKind.HOME), keys("a", "b").withSteady(true)));
        front = DockLayoutKind.HOME;
        openAsStored();
        things.arrange(true, null);
        things.showTyping(true);
        controller().chooseKind(DockLayoutKind.TERMINAL);
        assertFalse(things.typingShown());
        controller().chooseKind(DockLayoutKind.HOME);
        assertTrue("Home follows the keyboard: keyboard-up again", things.typingShown());
    }

    /** Type text is on the table and opens the Text card. */
    @Test
    public void typeTextOpensTheTextCard() {
        open();
        things.arrange(true, null);
        AddItem text = tableItem("form:text");
        assertNotNull("Type text is on the table", text);
        assertEquals(activity.getString(R.string.dock_shelf_text), text.label);
        assertNull("a form places nothing by itself", things.place(text, null));
        assertEquals(DockEditorController.Card.TEXT, controller().card());
    }

    /**
     * The Text card's fields get the system keyboard through the same hand-off as quick add's
     * search (it lets the window take the keyboard); moving from Text to Label keeps it, and it
     * goes back once no field holds the focus. Pong 12-12: the fields focused, no keyboard came.
     */
    @Test
    public void textCardFieldsTakeTheKeyboardThroughTheHandOff() {
        open();
        things.arrange(true, null);
        things.place(tableItem("form:text"), null);
        assertEquals(DockEditorController.Card.TEXT, controller().card());
        FrameLayout holder = new FrameLayout(activity);
        editorLayer.addView(holder);
        DockEditorCards.build(DockEditorController.Card.TEXT, holder, controller(), host());
        layout();
        List<android.widget.EditText> fields = new ArrayList<>();
        collectFields(holder, fields);
        assertTrue("the Text card holds Text and Label", fields.size() >= 2);
        searchFocus.clear();
        fields.get(0).requestFocus();
        layout();
        assertEquals(Collections.singletonList(true), searchFocus);
        fields.get(1).requestFocus();
        layout();
        assertEquals("moving to Label keeps the keyboard", java.util.Arrays.asList(true, true), searchFocus);
        root.setFocusableInTouchMode(true);
        root.requestFocus();
        layout();
        assertEquals("no field focused: the keyboard goes back", Boolean.FALSE,
            searchFocus.get(searchFocus.size() - 1));
    }

    private static void collectFields(@NonNull View view, @NonNull List<android.widget.EditText> out) {
        if (view instanceof android.widget.EditText && view.isShown()) out.add((android.widget.EditText) view);
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collectFields(group.getChildAt(i), out);
        }
    }

    /** With nothing aimed, a shelf tap adds at the first free cell of the board, not in the selected item's row. */
    @Test
    public void arrangeShelfWithoutAimUsesFirstFreeCell() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        DockLayout two = DockLayout.of(java.util.Arrays.asList(
            DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(
                DockItem.button(DockButton.of(DockAct.key("a")), 0, C))),
            DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(
                DockItem.button(DockButton.of(DockAct.key("x")), 0, C)))));
        store(DockLayouts.linked(shipped.of(DockLayoutKind.HOME), two));
        openAsStored();
        things.arrange(true, null);
        controller().select(DockEditorGestures.Selection.item(DockEdit.Spot.of(1, 0, 0)));
        AddItem tab = new AddItem(AddItem.KIND_DOCK, "key:tab", "Tab", DockButton.of(DockAct.key("tab")));
        assertNotNull(things.place(tab, null));
        List<DockItem> first = DockLayoutStore.shared(activity).current().of(DockLayoutKind.TERMINAL).rows().get(0).itemsOf(0);
        assertEquals("the earlier row's free cell took it", 2, first.size());
        assertEquals(1, DockLayoutStore.shared(activity).current().of(DockLayoutKind.TERMINAL).rows().get(1).itemsOf(0).size());
    }

    // ------------------------------------------------------------------------------ the board's gestures

    @Test
    public void aCarriedKeyDroppedOnTheBinIsRemovedAsOneStep() {
        open();
        String b = id(0, 0, 1);
        editMode.select(b);
        int steps = journal.size();
        assertTrue(things.beginMove(thing(b), cellX(1), rowY()));
        assertTrue(things.overlay().carrying());
        DockEditorStage.Box bin = things.overlay().binBox();
        assertNotNull("a bin appears while carrying", bin);
        things.move(bin.centerX(), bin.centerY());
        assertTrue(things.overlay().overBin());
        things.endMove(false);
        assertNull(at(DockLayoutKind.TERMINAL, 1));
        assertNotNull(at(DockLayoutKind.TERMINAL, 0));
        assertEquals("one step", steps + 1, journal.size());
        assertFalse(things.overlay().carrying());
        assertTrue(journal.undo());
        assertNotNull(at(DockLayoutKind.TERMINAL, 1));
    }

    @Test
    public void aDragOnAGroupedButtonLiftsItUntilATapSelectedTheGroup() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        DockLayouts grouped = DockEdit.group(DockLayouts.linked(shipped.of(DockLayoutKind.HOME), keys("a", "b", null, "c")),
            DockLayoutKind.TERMINAL, DockEdit.Spot.of(0, 0, 0), DockEdit.Spot.of(0, 0, C)).layouts();
        store(grouped);
        openAsStored();
        things.arrange(true, null);
        stage.land();
        // The drag picks up the button, though a tap there answers for the group.
        Thing group = things.hitTest(cellX(1), rowY());
        assertNotNull(DockThings.groupOf(group.id));
        assertTrue(things.beginMove(group, cellX(1), rowY()));
        things.move(cellX(5), rowY());
        things.endMove(false);
        assertEquals(DockButton.of(DockAct.key("b")), at(DockLayoutKind.TERMINAL, 5).button());
        assertEquals(DockButton.of(DockAct.key("a")), at(DockLayoutKind.TERMINAL, 0).button());

        store(grouped);
        controller().undo();
        store(grouped);
        stage.land();
        group = things.hitTest(cellX(1), rowY());
        editMode.select(group.id);
        // The board draws the Dock smaller than it is; a carry's points are the Dock's own all the same.
        things.overlay().setBoardTransform(0.8f, 0f, 0f, 0f, 0f);
        assertTrue(things.beginMove(group, cellX(1), rowY()));
        things.move(cellX(6), rowY());
        things.endMove(false);
        assertEquals(DockButton.of(DockAct.key("a")), at(DockLayoutKind.TERMINAL, 5).button());
        assertEquals(DockButton.of(DockAct.key("b")), at(DockLayoutKind.TERMINAL, 6).button());
    }

    @Test
    public void theBinIsDecidedWhereTheFingerLiftedNotWhereItLastMoved() {
        open();
        String b = id(0, 0, 1);
        editMode.select(b);
        assertTrue(things.beginMove(thing(b), cellX(1), rowY()));
        DockEditorStage.Box bin = things.overlay().binBox();
        assertNotNull(bin);
        things.move(bin.centerX(), bin.centerY());
        assertTrue(things.overlay().overBin());
        // Lifted just outside the bin, with no move in between: nothing is removed.
        things.releasedAt(bin.centerX(), bin.top - 3f);
        things.endMove(false);
        assertNotNull(at(DockLayoutKind.TERMINAL, 1));

        editMode.select(b);
        assertTrue(things.beginMove(thing(b), cellX(1), rowY()));
        things.move(cellX(1), 20f);
        assertFalse(things.overlay().overBin());
        // Lifted just inside the bin after a move that was elsewhere: removed.
        things.releasedAt(bin.centerX(), bin.centerY());
        things.endMove(false);
        assertNull(at(DockLayoutKind.TERMINAL, 1));
    }

    @Test
    public void aPressAndReleaseInTheCornerBoxChangesNothingAndAddsNoStep() {
        open();
        String b = id(0, 0, 1);
        editMode.select(b);
        Thing.Box key = thing(b).onScreen();
        ThingProvider.Handle corner = things.handleAt(key.right - 2f, key.bottom - 2f, editMode.selection);
        assertNotNull(corner);
        int steps = journal.size();
        assertTrue(things.beginSize(corner, key.right - 2f, key.bottom - 2f));
        things.endSize(false);
        assertEquals("no step", steps, journal.size());
        assertEquals(C, at(DockLayoutKind.TERMINAL, 1).width(), 2);
    }

    @Test
    public void aResizeCanceledKeepsTheSavedSizeAndOneOverTheNextKeyStopsAtIt() {
        open();
        String b = id(0, 0, 1);
        editMode.select(b);
        Thing.Box key = thing(b).onScreen();
        ThingProvider.Handle corner = things.handleAt(key.right - 2f, key.bottom - 2f, editMode.selection);
        assertNotNull(corner);
        assertTrue(things.beginSize(corner, key.right - 2f, key.bottom - 2f));
        things.size(key.left + 2 * CELL + 1f, key.bottom - 2f);
        things.endSize(true);
        assertEquals(C, at(DockLayoutKind.TERMINAL, 1).width(), 2);
        // Over the key beyond the empty cell: the edge stops at that key, it does not go over it.
        assertTrue(things.beginSize(corner, key.right - 2f, key.bottom - 2f));
        things.size(key.left + 3 * CELL + 1f, key.bottom - 2f);
        things.endSize(false);
        assertEquals(2 * C, at(DockLayoutKind.TERMINAL, 1).width(), 2);
    }

    @Test
    public void aCarriedKeyLetGoOffTheDockGoesBackAndIsNotRemoved() {
        open();
        DockLayouts before = DockLayoutStore.shared(activity).current();
        String b = id(0, 0, 1);
        editMode.select(b);
        assertTrue(things.beginMove(thing(b), cellX(1), rowY()));
        things.move(cellX(1), 20f);
        assertFalse(things.overlay().overBin());
        things.endMove(false);
        assertEquals(before, DockLayoutStore.shared(activity).current());
        assertNotNull(at(DockLayoutKind.TERMINAL, 1));
    }

    @Test
    public void theCornerHandleOfTheSelectedKeyWidensItAsOneStep() {
        open();
        String b = id(0, 0, 1);
        editMode.select(b);
        Thing.Box key = thing(b).onScreen();
        ThingProvider.Handle corner = things.handleAt(key.right - 2f, key.bottom - 2f, editMode.selection);
        assertNotNull(corner);
        assertEquals(b, corner.thingId);
        assertEquals("corner", corner.handle);
        int steps = journal.size();
        assertTrue(things.beginSize(corner, key.right - 2f, key.bottom - 2f));
        // To the boundary after cell 2: cells 1 and 2.
        things.size(key.left + 2 * CELL + 1f, key.bottom - 2f);
        things.endSize(false);
        DockItem widened = at(DockLayoutKind.TERMINAL, 1);
        assertNotNull(widened);
        assertEquals(2 * C, widened.width(), 2);
        assertEquals(1, widened.height());
        assertEquals("one step", steps + 1, journal.size());
    }

    /** The board stands every item on a plate, its reserved area; a selected one wears its ring instead. */
    @Test
    public void theBoardOutlinesEachItemsReservedArea() {
        open();
        things.arrange(true, null);
        stage.land();
        DockEditorOverlay overlay = things.overlay();
        // a, b and c: three items, three outlines, each round the cells the item takes.
        assertEquals(3, overlay.boardOutlines().size());
        DockEditorStage.Item item = controller().geometry().item(DockEdit.Spot.of(0, 0, C));
        assertNotNull(item);
        boolean around = false;
        for (android.graphics.RectF outline : overlay.boardOutlines()) {
            // Inside b's cells, a little in from them so no two dashed lines touch.
            around |= outline.left >= item.bounds.left && outline.right <= item.bounds.right
                && outline.width() > (item.bounds.right - item.bounds.left) * 0.8f;
        }
        assertTrue("b's cells are outlined", around);
        editMode.select(id(0, 0, 1));
        assertEquals("the selected one wears its ring instead", 2, overlay.boardOutlines().size());
        assertEquals(1, overlay.rings().size());
    }

    @Test
    public void aSelectedItemsRingTakesTheShapeTheDockNamesForIt() {
        open();
        String b = id(0, 0, 1);
        editMode.select(b);
        DockEditorOverlay overlay = things.overlay();
        assertEquals(1, overlay.rings().size());
        android.graphics.RectF ring = overlay.rings().get(0);
        DockEditorStage.Item item = controller().geometry().item(DockEdit.Spot.of(0, 0, C));
        assertNotNull(item);
        // This stand-in names no drawn shape: the ring is the cells' rect, its corner no more than half.
        assertEquals(new android.graphics.RectF(item.drawn.left, item.drawn.top, item.drawn.right, item.drawn.bottom), ring);
        assertTrue(overlay.ringRadius(0) <= ring.height() / 2f + 0.01f);
    }

    // ------------------------------------------------------------------------------ selection after a step

    @Test
    public void moveToEmptyCellKeepsSelection() {
        open();
        String b = id(0, 0, 1);
        editMode.select(b);
        assertTrue(things.beginMove(thing(b), cellX(1), rowY()));
        things.move(cellX(2), rowY());
        things.endMove(false);
        assertNotNull("b moved to cell 2", at(DockLayoutKind.TERMINAL, 2));
        // The Dock has not laid the step out yet: the selection waits instead of clearing.
        assertEquals(Collections.singletonList(b), editMode.selection.ids());
        stage.land();
        assertEquals(Collections.singletonList(id(0, 0, 2)), editMode.selection.ids());
        assertEquals(DockEdit.Spot.of(0, 0, 2 * C), controller().selection().single());
    }

    @Test
    public void leftResizeKeepsSelection() {
        open();
        String c = id(0, 0, 3);
        editMode.select(c);
        ThingProvider.Handle left = new ThingProvider.Handle(c, "left");
        assertTrue(things.beginSize(left, cellX(3) - CELL / 2f, rowY()));
        // To the boundary before cell 2.
        things.size(cellX(2) - CELL / 2f, rowY());
        things.endSize(false);
        DockItem grown = at(DockLayoutKind.TERMINAL, 2);
        assertNotNull(grown);
        assertEquals(2 * C, grown.width(), 2);
        assertEquals(Collections.singletonList(c), editMode.selection.ids());
        stage.land();
        assertEquals(Collections.singletonList(id(0, 0, 2)), editMode.selection.ids());
    }

    // ------------------------------------------------------------------------------ the layout in front

    @Test
    public void unlinkOnLinuxEditsLinuxLayout() {
        front = DockLayoutKind.LINUX_APPS;
        open();
        // Linked, Linux apps in front edits Terminal's layout.
        assertEquals(DockLayoutKind.TERMINAL, controller().kind());
        controller().tapLink();
        assertFalse(controller().linked());
        assertEquals(DockLayoutKind.LINUX_APPS, controller().kind());
        // Linking again goes back to the layout Linux apps follows.
        controller().tapLink();
        assertTrue(controller().linked());
        assertEquals(DockLayoutKind.TERMINAL, controller().kind());
    }

    /** The head's Display edits Display's layout with a terminal in front, and only there shows the link (12-14). */
    @Test
    public void choosingDisplayEditsItsLayoutWhateverIsInFront() {
        front = DockLayoutKind.TERMINAL;
        open();
        controller().tapLink();
        assertFalse("unlinked, Display has a layout of its own", controller().linked());
        assertEquals(DockBoard.LAYOUT_TERMINAL, things.workspaceLayout());
        assertEquals("no link on Terminal's layout", DockBoard.LINK_NONE, things.linkState());

        things.chooseWorkspaceLayout(DockBoard.LAYOUT_DISPLAY);
        assertEquals(DockLayoutKind.LINUX_APPS, controller().kind());
        assertEquals(DockBoard.LAYOUT_DISPLAY, things.workspaceLayout());
        assertEquals(DockBoard.LINK_OFF, things.linkState());

        // A page swipe keeps the choice in a Workspace; Home wears its own.
        front = DockLayoutKind.HOME;
        stage.frontChanged();
        assertEquals(DockLayoutKind.HOME, controller().kind());
        front = DockLayoutKind.TERMINAL;
        stage.frontChanged();
        assertEquals(DockLayoutKind.LINUX_APPS, controller().kind());

        things.chooseWorkspaceLayout(DockBoard.LAYOUT_TERMINAL);
        assertEquals(DockLayoutKind.TERMINAL, controller().kind());
    }

    /** Off the board (Appearance, another thing) the head's choice goes: the Dock is the page in front's again. */
    @Test
    public void leavingTheBoardForgetsTheHeadsChoice() {
        front = DockLayoutKind.TERMINAL;
        open();
        controller().tapLink();
        things.arrange(true, null);
        things.chooseWorkspaceLayout(DockBoard.LAYOUT_DISPLAY);
        assertEquals(DockLayoutKind.LINUX_APPS, controller().kind());

        things.arrange(false, null);

        assertEquals(DockLayoutKind.TERMINAL, controller().kind());
        assertEquals(DockBoard.LAYOUT_TERMINAL, things.workspaceLayout());
    }

    @Test
    public void frontChangeCancelsDragAndActionPick() {
        open();
        DockLayouts before = DockLayoutStore.shared(activity).current();
        String b = id(0, 0, 1);
        editMode.select(b);
        assertTrue(things.beginMove(thing(b), cellX(1), rowY()));
        things.move(cellX(2), rowY());
        // A page swipe brings Home in front mid-drag: the drag ends where it began.
        front = DockLayoutKind.HOME;
        stage.frontChanged();
        assertEquals(DockLayoutKind.HOME, controller().kind());
        things.move(cellX(2), rowY());
        things.endMove(false);
        assertEquals(before, DockLayoutStore.shared(activity).current());

        // An act being picked for Terminal's key is let go when Terminal goes.
        front = DockLayoutKind.TERMINAL;
        stage.frontChanged();
        stage.land();
        editMode.select(b);
        controller().pickFor(DockEditorController.Slot.TAP);
        assertEquals(DockEditorController.Slot.TAP, controller().picking());
        front = DockLayoutKind.HOME;
        stage.frontChanged();
        assertNull(controller().picking());
        assertFalse(controller().sheetOpen());
        assertEquals(before, DockLayoutStore.shared(activity).current());
    }

    // ------------------------------------------------------------------------------ pages

    @Test
    public void aSidewaysSwipeTurnsTheDocksPagesAndAKeyStillMoves() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        List<List<DockItem>> pages = Arrays.asList(
            Arrays.asList(DockItem.button(DockButton.of(DockAct.key("a")), 0, C),
                DockItem.button(DockButton.of(DockAct.key("b")), C, C)),
            Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("x")), 0, C)));
        DockLayout turning = DockLayout.of(Collections.singletonList(new DockRow(pages, DockRow.Show.ALWAYS, false)));
        store(DockLayouts.linked(shipped.of(DockLayoutKind.HOME), turning));
        openAsStored();
        assertEquals(2, controller().pageCount());
        Thing a = thing(id(0, 0, 0));
        // Up or down is a move, not a page.
        assertFalse(things.beginSwipe(a, cellX(0), rowY(), cellX(0) + 2, rowY() - 30));
        // Sideways, the finger going left: the next page comes in front; nothing is selected or moved.
        assertTrue(things.beginSwipe(a, cellX(0), rowY(), cellX(0) - 20, rowY()));
        things.swipe(cellX(0) - 120, rowY());
        things.endSwipe(false);
        assertEquals(1, controller().page());
        assertTrue(controller().selection().isEmpty());
        assertEquals(com.termux.app.controlbar.dock.StatusItems.withTopRow(turning), DockLayoutStore.shared(activity).current().of(DockLayoutKind.TERMINAL));
        stage.land();
        // A canceled swipe turns nothing.
        Thing x = thing(id(0, 1, 0));
        assertTrue(things.beginSwipe(x, cellX(0), rowY(), cellX(0) + 20, rowY()));
        things.endSwipe(true);
        assertEquals(1, controller().page());
        // A drag on the selected key still moves it.
        editMode.select(x.id);
        assertTrue(things.beginMove(x, cellX(0), rowY()));
        things.move(cellX(2), rowY());
        things.endMove(false);
        assertNotNull(DockLayoutStore.shared(activity).current().of(DockLayoutKind.TERMINAL).rows().get(0));
        assertEquals(2 * DockEditorGestures.CELL_UNITS, DockLayoutStore.shared(activity).current()
            .of(DockLayoutKind.TERMINAL).rows().get(0).itemsOf(1).get(0).first());
    }

    @Test
    public void swipeOnShortTurningRowTurnsWholeDock() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        DockRow longer = new DockRow(Arrays.asList(
            Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("a")), 0, C)),
            Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("x")), 0, C))),
            DockRow.Show.ALWAYS, false);
        DockRow shorter = DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("s")), 0, C)));
        DockLayout layout = DockLayout.of(Arrays.asList(longer, shorter));
        store(DockLayouts.linked(shipped.of(DockLayoutKind.HOME), layout));
        openAsStored();
        assertEquals(2, controller().pageCount());
        Thing s = thing(id(1, 0, 0));
        float y = (s.onScreen().top + s.onScreen().bottom) / 2f;
        assertTrue("the shorter row turns with the others", things.beginSwipe(s, cellX(0), y, cellX(0) - 20, y));
        things.swipe(cellX(0) - 120, y);
        things.endSwipe(false);
        assertEquals(1, controller().page());
        assertTrue("nothing selected", controller().selection().isEmpty());
        assertEquals("nothing moved", com.termux.app.controlbar.dock.StatusItems.withTopRow(layout), DockLayoutStore.shared(activity).current().of(DockLayoutKind.TERMINAL));
    }

    // ------------------------------------------------------------------------------ cards

    /** The view in {@code root} whose text is {@code words}, or null. */
    @Nullable
    private static TextView labelled(@NonNull View root, @NonNull String words) {
        if (root instanceof TextView && words.contentEquals(((TextView) root).getText())) return (TextView) root;
        if (!(root instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) root;
        for (int i = 0; i < group.getChildCount(); i++) {
            TextView found = labelled(group.getChildAt(i), words);
            if (found != null) return found;
        }
        return null;
    }

    @Nullable
    private static View describedBy(View view, String description) {
        if (description.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription())) return view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = describedBy(group.getChildAt(i), description);
            if (found != null) return found;
        }
        return null;
    }

    // ------------------------------------------------------------------------------ the overlay and the sheet

    @Test
    public void theRingOfAnItemInTheLastCellStaysInsideTheCard() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        int cells = 10;
        String[] at = new String[cells];
        at[cells - 1] = "z";
        store(DockLayouts.linked(shipped.of(DockLayoutKind.HOME), keys(at)));
        openAsStored();
        editMode.select(id(0, 0, cells - 1));
        layout();
        DockEditorOverlay overlay = things.overlay();
        assertNotNull(overlay);
        List<android.graphics.RectF> rings = overlay.rings();
        assertEquals(1, rings.size());
        DockEditorStage.Box card = controller().geometry().card;
        assertTrue("ring " + rings.get(0), rings.get(0).right <= card.right);
        assertTrue(rings.get(0).left >= card.left);
    }

    /** The overlay with the editor open on {@code layout}; the centre of the first free cell of row 0. */
    private float[] overlayWithFreeCell(@NonNull DockLayout layout) {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        store(DockLayouts.linked(shipped.of(DockLayoutKind.HOME), layout));
        openAsStored();
        layout();
        assertNotNull(things.overlay());
        things.overlay().update();
        DockEditorStage.Row row = controller().geometry().rows.get(0);
        for (int c = 0; c < 10; c++) {
            if (row.itemAt(0, c * C + C / 2) != null) continue;
            return new float[] {row.xOf(c * C + C / 2), (row.bounds.top + row.bounds.bottom) / 2f};
        }
        throw new AssertionError("the test row has a free cell");
    }

    /** A press at ({@code x}, {@code y}) on the overlay, a move {@code dx} to the side, and the finger up. */
    private void swipeOverlay(float x, float y, float dx) {
        DockEditorOverlay overlay = things.overlay();
        long t = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        overlay.dispatchTouchEvent(down);
        android.view.MotionEvent move = android.view.MotionEvent.obtain(t, t + 20, android.view.MotionEvent.ACTION_MOVE, x + dx / 2, y, 0);
        overlay.dispatchTouchEvent(move);
        android.view.MotionEvent more = android.view.MotionEvent.obtain(t, t + 40, android.view.MotionEvent.ACTION_MOVE, x + dx, y, 0);
        overlay.dispatchTouchEvent(more);
        android.view.MotionEvent up = android.view.MotionEvent.obtain(t, t + 60, android.view.MotionEvent.ACTION_UP, x + dx, y, 0);
        overlay.dispatchTouchEvent(up);
        down.recycle();
        move.recycle();
        more.recycle();
        up.recycle();
    }

    @Test
    public void aSwipeThatStartsOnAnEmptyCellTurnsThePagesOfItsRow() {
        List<List<DockItem>> pages = Arrays.asList(
            Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("a")), 0, C)),
            Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("x")), 0, C)));
        DockLayout turning = DockLayout.of(Collections.singletonList(new DockRow(pages, DockRow.Show.ALWAYS, false)));
        float[] at = overlayWithFreeCell(turning);
        assertEquals(2, controller().pageCount());
        assertEquals(0, controller().page());
        swipeOverlay(at[0], at[1], -300);
        assertEquals("the finger going left brings the next page", 1, controller().page());
        assertTrue("nothing selected", controller().selection().isEmpty());
        assertEquals("nothing moved", com.termux.app.controlbar.dock.StatusItems.withTopRow(turning), DockLayoutStore.shared(activity).current().of(DockLayoutKind.TERMINAL));
    }

    @Test
    public void aSwipeFromAnEmptyCellOnARowWithOnePageDoesNothing() {
        float[] at = overlayWithFreeCell(keys("a", "b"));
        DockLayout before = DockLayoutStore.shared(activity).current().of(DockLayoutKind.TERMINAL);
        swipeOverlay(at[0], at[1], -300);
        assertEquals(0, controller().page());
        assertTrue(controller().selection().isEmpty());
        assertEquals(before, DockLayoutStore.shared(activity).current().of(DockLayoutKind.TERMINAL));
    }

    @Test
    public void aPressOnAnEmptyCellThatDoesNotTravelTurnsNoPage() {
        List<List<DockItem>> pages = Arrays.asList(
            Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("a")), 0, C)),
            Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("x")), 0, C)));
        float[] at = overlayWithFreeCell(DockLayout.of(Collections.singletonList(
            new DockRow(pages, DockRow.Show.ALWAYS, false))));
        swipeOverlay(at[0], at[1], 1);
        assertEquals(0, controller().page());
    }

    @Test
    public void thePageLineNamesThePages() {
        open();
        layout();
        DockEditorOverlay overlay = things.overlay();
        assertNotNull(overlay);
        assertEquals(1, controller().pageCount());
        assertTrue(overlay.pageLineShown());
        assertNull("one page: nothing to name", overlay.getContentDescription());
        editMode.select(DockThings.rowId(0));
        controller().addPageToRow();
        stage.land();
        layout();
        assertEquals(2, controller().pageCount());
        assertTrue(String.valueOf(overlay.getContentDescription()).contains("2"));
    }

    /** A clock two rows tall offers its faces in its card; a pick is one step of the visit. One row tall offers none. */
    @Test
    public void aTallClockPicksItsFaceInItsCard() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        DockRow tall = new DockRow(Collections.singletonList(Collections.singletonList(
            DockItem.block(DockBlock.CLOCK, 0, 2 * C).withHeight(2))), DockRow.Show.ALWAYS, false, 2);
        store(DockLayouts.linked(shipped.of(DockLayoutKind.HOME), DockLayout.of(Collections.singletonList(tall))));
        openAsStored();
        String clock = id(0, 0, 0);
        editMode.select(clock);
        ThingCard card = things.itemCard();
        View view = card.build(activity, thing(clock));
        editorLayer.addView(view);
        card.shown(thing(clock));
        layout();
        TextView analog = textNamed(view, activity.getString(com.termux.R.string.bw_clock_face_analog));
        assertNotNull("the Face row offers Analog: " + texts(view), analog);
        TextView slab = textNamed(view, activity.getString(com.termux.R.string.termux_top_pane_clock_style_slab));
        assertNotNull(slab);
        assertTrue("the stored face is the chosen chip", slab.isSelected());
        analog.performClick();
        assertEquals("analog", editMode.keyed.clockFace);
        editorLayer.removeView(view);
        editMode.session.undo();
        assertEquals("slab", editMode.keyed.clockFace);
    }

    /** The navigation button's card picks Arrows or Line, and shows the one picked. */
    @Test
    public void theNavigationButtonPicksItsLookInItsCard() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        DockRow row = DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(DockItem.button(
            DockButton.of(DockAct.action("navigation")), 0, 2 * C)));
        store(DockLayouts.linked(shipped.of(DockLayoutKind.HOME), DockLayout.of(Collections.singletonList(row))));
        openAsStored();
        String navigation = id(0, 0, 0);
        editMode.select(navigation);
        ThingCard card = things.itemCard();
        View view = card.build(activity, thing(navigation));
        editorLayer.addView(view);
        card.shown(thing(navigation));
        layout();
        String line = activity.getString(com.termux.R.string.dock_navigation_line);
        assertNotNull("the Look row offers Line: " + texts(view), textNamed(view, line));
        assertFalse(textNamed(view, line).isSelected());
        textNamed(view, line).performClick();
        assertEquals("line", editMode.keyed.navigationLook);
        card.refresh();
        assertTrue("the picked look is the chosen chip", textNamed(view, line).isSelected());
    }

    /** A clock one row tall shows the time, so its card has no Face row. */
    @Test
    public void aOneRowClockOffersNoFace() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        String clock = id(0, 0, 0);
        DockRow one = DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(DockBlock.CLOCK, 0, 2 * C)));
        store(DockLayouts.linked(shipped.of(DockLayoutKind.HOME), DockLayout.of(Collections.singletonList(one))));
        openAsStored();
        editMode.select(clock);
        ThingCard flatCard = things.itemCard();
        View flat = flatCard.build(activity, thing(clock));
        editorLayer.addView(flat);
        flatCard.shown(thing(clock));
        layout();
        assertNotNull("the card is built: " + texts(flat),
            textNamed(flat, activity.getString(com.termux.R.string.dock_card_this_row)));
        assertNull("one row tall wears no face", textNamed(flat, activity.getString(com.termux.R.string.bw_clock_face_analog)));
    }

    @NonNull
    private static String texts(@NonNull View view) {
        if (view instanceof TextView) return ((TextView) view).getText() + "|";
        StringBuilder out = new StringBuilder();
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) out.append(texts(group.getChildAt(i)));
        }
        return out.toString();
    }

    @Nullable
    private static TextView textNamed(@NonNull View view, @NonNull String text) {
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText())) return (TextView) view;
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = textNamed(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }

    @Test
    public void aLabelShowsOnTheDockAsItIsTypedAndIsOneStepForUndo() {
        open();
        String a = id(0, 0, 0);
        editMode.select(a);
        ThingCard card = things.itemCard();
        View view = card.build(activity, thing(a));
        editorLayer.addView(view);
        card.shown(thing(a));
        layout();
        android.widget.EditText field = first(view, android.widget.EditText.class);
        assertNotNull("label field", field);
        field.setFocusableInTouchMode(true);
        field.requestFocus();
        field.setText("a");
        assertEquals("a", at(DockLayoutKind.TERMINAL, 0).button().label());
        field.setText("a\uF120");
        layout();
        assertEquals("a\uF120", at(DockLayoutKind.TERMINAL, 0).button().label());
        assertTrue("the card was not built again under the field", field.isAttachedToWindow() && field.hasFocus());
        assertEquals("one step", 1, journal.size());
        assertTrue(journal.undo());
        assertNull(at(DockLayoutKind.TERMINAL, 0).button().label());
    }

    // ------------------------------------------------------------------------------ the overlay's layer

    @Test
    public void missingEditorLayerDoesNotMountOverlay() {
        FrameLayout bare = new FrameLayout(activity);
        activity.setContentView(bare);
        open();
        DockEditorOverlay overlay = things.overlay();
        assertNotNull(overlay);
        assertNull("no editor layer: the overlay is not put anywhere else", overlay.getParent());
    }

    // ------------------------------------------------------------------------------ stand-ins

    /** Edit mode's host as the activity's is, over the test's editor layer. */
    private final class EditHost implements com.termux.app.editmode.EditModeController.Host {
        private final com.termux.app.look.TrmxLookStore looks = new StoredTrmxLookStore(new MemoryLookStore());
        @NonNull @Override public android.content.Context context() { return activity; }
        @Nullable @Override public ViewGroup editorLayer() { return editorLayer; }
        @NonNull @Override public com.termux.app.look.TrmxLookStore looks() { return looks; }
        @Nullable @Override public View keyboardView() { return null; }
        @Override public boolean isKeyboardShown() { return false; }
        @Override public boolean showKeyboard() { return false; }
        @Override public void hideKeyboard() { }
        @Nullable @Override public EditSession.Launcher launcher() { return null; }
        @NonNull @Override public List<com.termux.app.launcher.data.IconPackChoices.Entry> iconPacks() {
            return Collections.emptyList();
        }
        @Override public void warmIconPack(@NonNull String pack) { }
        @Nullable @Override public EditSession.Wallpaper wallpaper() { return null; }
        @Nullable @Override public EditSession.Home home() { return null; }
        @Nullable @Override public com.termux.app.editmode.LegibilityMeter.Reading legibility() { return null; }
        @Override public void onLeft() { }
    }

    private static final class Bar implements EditSession.Bar {
        String place = "dock";
        @NonNull @Override public String statusPlace() { return place; }
        @Override public void setStatusPlace(@NonNull String value) { place = value; }
        @Override public boolean reading() { return true; }
        @Override public void setReading(boolean on) { }
        @NonNull @Override public String railSide() { return RAIL_RIGHT; }
        @Override public void setRailSide(@NonNull String side) { }
        @NonNull @Override public String tools(@NonNull String place) { return ""; }
        @Override public void setTools(@NonNull String place, @NonNull String tools) { }
    }

    /** The Dock's form, as the chrome's style keeps it. */
    private static final class Keyed implements EditSession.Keyed {
        String form = EditSession.Keyed.DOCK_DOCKED;
        String clockFace = "slab";
        String navigationLook = "arrows";
        @Nullable @Override public Object get(@NonNull String key) {
            return DOCK_FORM.equals(key) ? form : DOCK_CLOCK_FACE.equals(key) ? clockFace
                : DOCK_NAVIGATION_LOOK.equals(key) ? navigationLook : null;
        }
        @Override public void set(@NonNull String key, @NonNull Object value) {
            if (DOCK_FORM.equals(key)) form = (String) value;
            if (DOCK_CLOCK_FACE.equals(key)) clockFace = (String) value;
            if (DOCK_NAVIGATION_LOOK.equals(key)) navigationLook = (String) value;
        }
    }

    /** Edit mode's selection as the controller keeps it: ids no provider knows are left out. */
    private final class FakeEditMode implements DockThings.EditMode {
        final Selection selection = new Selection();
        final Bar bar = new Bar();
        final Keyed keyed = new Keyed();
        /** Edit mode's own session: a reading or the form is one step of it. */
        final EditSession session = EditSession.begin(new StoredTrmxLookStore(new MemoryLookStore()),
            null, null, null, bar, keyed);
        @Nullable @Override public String clockFace() { return (String) keyed.get(EditSession.Keyed.DOCK_CLOCK_FACE); }
        @Override public void setClockFace(@NonNull String face) {
            session.setKeyedChoice(EditSession.Keyed.DOCK_CLOCK_FACE, face);
        }
        @Nullable @Override public String navigationLook() {
            return (String) keyed.get(EditSession.Keyed.DOCK_NAVIGATION_LOOK);
        }
        @Override public void setNavigationLook(@NonNull String look) {
            session.setKeyedChoice(EditSession.Keyed.DOCK_NAVIGATION_LOOK, look);
        }
        int tab;
        @Override public void openEditDock() { tab = 1; }

        void select(@NonNull String id) {
            assertNotNull(id, things.find(id));
            selection.select(id);
            things.selectionChanged(selection);
        }

        @Override public void selectThings(@NonNull List<String> ids) {
            List<String> known = new ArrayList<>();
            for (String id : ids) if (things.find(id) != null) known.add(id);
            if (known.equals(selection.ids())) return;
            selection.clear();
            for (String id : known) selection.add(id);
            things.selectionChanged(selection);
        }

    }

    /** The live Dock: it stands in what was asked, and its geometry lands when {@link #land} says. */
    private final class FakeStage implements DockEditorStage {
        @Nullable private Listener mListener;
        @Nullable private Runnable mFront;
        @NonNull private Geometry mGeometry = Geometry.EMPTY;
        @NonNull private DockLayoutKind mKind = DockLayoutKind.HOME;
        private boolean mTyping;
        private int mPage;
        /** Lines a key's cells span when drawn as a pill one cell tall in the middle of them; 0 for none. */
        private int mTallLines;
        /** The top bar stands apart above the Dock, {@link #GAP} px over it, as Edit Dock shows it. */
        private boolean mTopApart;
        /** The row whose items the Dock draws in another row; -1 for none. */
        private int mElsewhereRow = -1;
        private static final int GAP = 60;

        @Override public void show(@NonNull DockLayoutKind kind, boolean typing, int page) {
            mKind = kind;
            mTyping = typing;
            mPage = page;
        }

        @Override public void clear() {
            mGeometry = Geometry.EMPTY;
        }

        @NonNull @Override public Geometry geometry() {
            return mGeometry;
        }

        @Override public void setListener(@Nullable Listener listener) {
            mListener = listener;
        }

        @Override public void setFrontListener(@Nullable Runnable listener) {
            mFront = listener;
        }

        void frontChanged() {
            if (mFront != null) mFront.run();
        }

        /** The place for a new row on the edge at {@code y}: a few px of it, so a row's middle stays the row's. */
        private NewRow newRow(int before, int y) {
            return new NewRow(before, new Box(LEFT, y - 5, LEFT + WIDTH_PX, y + 5));
        }

        /** The Dock's layout pass for what is asked and stored now, then the editor is told. */
        void land() {
            DockLayout layout = things.controller() == null ? DockLayoutStore.shared(activity).current().of(mKind)
                : things.controller().layouts().of(mKind);
            List<Row> rows = new ArrayList<>();
            int top = TOP;
            List<DockRow> all = layout.rows();
            // On the board the top bar stands apart above the Dock, with nothing in it here.
            for (int index = 0; mTopApart && index < all.size(); index++) {
                if (all.get(index).isTop()) {
                    rows.add(new Row(index, new Box(LEFT, TOP - GAP - ROW, LEFT + WIDTH_PX, TOP - GAP), 0, 1, new ArrayList<>()));
                }
            }
            for (int index = 0; index < all.size(); index++) {
                DockRow row = all.get(index);
                if (!row.shows(mTyping) || (mTopApart && row.isTop())) continue;
                int page = DockPages.rowPage(row, mPage);
                List<Item> items = new ArrayList<>();
                for (DockItem item : row.itemsOf(page)) {
                    Box span = new Box(px(item.first()), top, px(item.end()),
                        top + ROW * Math.max(1, mTallLines));
                    Box drawn = mTallLines < 2 ? span : new Box(span.left, span.top + (span.height() - ROW) / 2,
                        span.right, span.top + (span.height() + ROW) / 2);
                    items.add(new Item(DockEdit.Spot.of(index, page, item.first()), span, item.width(), 1, drawn, -1f, DockLayout.LEAST_WIDTH,
                        index == mElsewhereRow));
                }
                rows.add(new Row(index, new Box(LEFT, top, LEFT + WIDTH_PX, top + ROW), page,
                    row.pageCount(), items));
                top += ROW;
            }
            // The page line's room, on the board under the last place for a new row.
            int foot = top + 28 + (mTopApart ? 5 : 0);
            Box dock = new Box(0, TOP, LEFT + WIDTH_PX, foot);
            List<NewRow> places = new ArrayList<>();
            for (Row row : rows) {
                if (!mTopApart || row.bounds.top < TOP) continue;
                if (places.isEmpty()) places.add(newRow(row.index, row.bounds.top));
                places.add(newRow(row.index + 1, row.bounds.bottom));
            }
            mGeometry = new Geometry(mTopApart ? new Box(0, TOP - GAP - ROW, LEFT + WIDTH_PX, foot) : dock, dock,
                rows, places);
            if (mListener != null) mListener.onGeometryChanged();
        }
    }

    // ------------------------------------------------------------------------------ the board's review fixes

    /** Terminal: a, b, _, c over a row of four free cells, so a key may reach one line down. */
    private void openTwoRows() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        List<DockItem> top = new ArrayList<>();
        top.add(DockItem.button(DockButton.of(DockAct.key("a")), 0, C));
        top.add(DockItem.button(DockButton.of(DockAct.key("b")), C, C));
        top.add(DockItem.button(DockButton.of(DockAct.key("c")), 3 * C, C));
        DockLayout layout = DockLayout.of(java.util.Arrays.asList(
            DockRow.of(DockRow.Show.ALWAYS, false, top),
            DockRow.of(DockRow.Show.ALWAYS, false, new ArrayList<>())));
        store(DockLayouts.linked(shipped.of(DockLayoutKind.HOME), layout));
        openAsStored();
    }

    /** Terminal on Edit Dock: a, b over a row of z alone, the top bar empty above them. */
    /** A second Apps the Dock draws in the other row would stand blank: its plate says what it is. */
    @Test
    public void aCopyDrawnInAnotherRowWearsItsName() {
        stage.mElsewhereRow = 1;
        openOnTheBoard(new TopBin(), DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(DockBlock.PINNED_APPS, 0, 5 * C))));
        List<DockEditorOverlay.StandIn> names = things.overlay().standIns();
        assertEquals(1, names.size());
        assertEquals(DockEditorCards.blockName(activity, DockBlock.PINNED_APPS), names.get(0).name);
    }

    private DockLayoutKind openOnTheBoard(@NonNull com.termux.app.editmode.DockBoard.Bin bin) {
        return openOnTheBoard(bin, DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(
            DockItem.button(DockButton.of(DockAct.key("z")), 0, C))));
    }

    private DockLayoutKind openOnTheBoard(@NonNull com.termux.app.editmode.DockBoard.Bin bin, @NonNull DockRow second) {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        DockLayout layout = DockLayout.of(Arrays.asList(
            DockRow.of(DockRow.Show.ALWAYS, false, Arrays.asList(
                DockItem.button(DockButton.of(DockAct.key("a")), 0, C),
                DockItem.button(DockButton.of(DockAct.key("b")), C, C))),
            second,
            DockRow.of(DockRow.Show.TOP, false, new ArrayList<>())));
        store(DockLayouts.linked(shipped.of(DockLayoutKind.HOME), layout));
        stage.mTopApart = true;
        openAsStored();
        things.arrange(true, bin);
        return DockLayoutKind.TERMINAL;
    }

    /** The keys of Terminal's rows, top bar last, as they are stored. */
    private String stored() {
        StringBuilder out = new StringBuilder();
        for (DockRow row : DockLayoutStore.shared(activity).current().of(DockLayoutKind.TERMINAL).rows()) {
            out.append('[');
            for (DockItem item : row.itemsOf(0)) out.append(item.button().tap().value());
            out.append(']');
        }
        return out.toString();
    }

    /** The bin across the top of the window, down to {@code bottom}; what the Dock told it. */
    private static final class TopBin implements com.termux.app.editmode.DockBoard.Bin {
        final List<Boolean> carries = new ArrayList<>();
        @Override public void onCarry(boolean carrying) { carries.add(carrying); }
        @Nullable @Override public android.graphics.RectF binRect() { return new android.graphics.RectF(0f, 0f, 1000f, 250f); }
        @Override public void onBinHover(boolean over) { }
    }

    @Test
    public void aKeyLetGoOverTheDockGetsARowAndTheRowItLeftEmptyGoesInOneStep() {
        openOnTheBoard(new TopBin());
        int steps = journal.size();
        assertTrue(things.beginMove(thing(id(1, 0, 0)), cellX(0), rowY() + ROW));
        things.move(cellX(0), TOP - FakeStage.GAP / 2f);
        assertEquals("the place over the first row lights", 0, things.overlay().newRowAim());
        things.endMove(false);
        assertEquals("[z][ab][]", stored());
        assertEquals("one step", steps + 1, journal.size());
        assertEquals("the light goes with the carry", -1, things.overlay().newRowAim());
        assertTrue("a drag picks nothing", controller().selection().isEmpty());
    }

    /** With a key picked, a tap on a place between the rows gives it a row there; Undo is one step. */
    @Test
    public void aTapBetweenTheRowsMovesWhatIsPicked() {
        openOnTheBoard(new TopBin());
        DockEditorOverlay overlay = things.overlay();
        assertEquals(3, overlay.newRowPlaces().size());
        tapNewRow(overlay, 1);
        assertEquals("nothing picked: it only says so", "[ab][z][]", stored());
        editMode.select(id(0, 0, 0));
        int steps = journal.size();
        tapNewRow(overlay, 2);
        assertEquals("[b][z][a][]", stored());
        assertEquals("one step", steps + 1, journal.size());
        assertEquals("it stays picked", DockEdit.Spot.of(2, 0, 0), controller().selection().single());
        assertTrue(journal.undo());
        assertEquals("[ab][z][]", stored());
    }

    /** With pages to turn, a tap on the last place makes a row there; it does not turn the page. */
    @Test
    public void aTapUnderTheLastRowOfADockWithPagesMakesARow() {
        openOnTheBoard(new TopBin(), DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(
            DockItem.button(DockButton.of(DockAct.key("z")), 0, C)))
            .withPage(1, Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("y")), 0, C))));
        editMode.select(id(0, 0, 0));
        // Where the first page's dot stands across, on the card's middle.
        tapNewRow(things.overlay(), 2, stage.geometry().card.centerX() - 5f);
        assertEquals("[b][z][a][]", stored());
        assertEquals(0, controller().page());
    }

    /** A finger down and up on the place that makes row {@code before}. */
    private void tapNewRow(DockEditorOverlay overlay, int before) {
        tapNewRow(overlay, before, LEFT + WIDTH_PX / 2f);
    }

    private void tapNewRow(DockEditorOverlay overlay, int before, float x) {
        for (DockEditorStage.NewRow place : overlay.newRowPlaces()) {
            if (place.before != before) continue;
            for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
                MotionEvent event = MotionEvent.obtain(0, 0, action, x, place.bounds.centerY(), 0);
                assertTrue(overlay.onTouchEvent(event));
                event.recycle();
            }
            stage.land();
            return;
        }
        fail("no place for row " + before);
    }

    @Test
    public void aGroupLetGoOnTheBinIsRemovedWholeAndUndoBringsItBack() {
        TopBin bin = new TopBin();
        openOnTheBoard(bin);
        controller().groupWithBeside(DockEdit.Spot.of(0, 0, 0), false, true);
        stage.land();
        String group = DockThings.groupId(DockEdit.Spot.of(0, 0, 0, 0));
        editMode.select(group);
        assertTrue(things.beginMove(thing(group), cellX(0), rowY()));
        things.move(cellX(0), 100f);
        things.endMove(false);
        assertEquals("the group and the row it left empty", "[z][]", stored());
        assertEquals("the bin came and went", Arrays.asList(true, false), bin.carries);
        things.lastUndoForTest().run();
        assertEquals("[ab][z][]", stored());
    }

    /** A tall key drawn as a pill in the middle of its cells: its drawn edges resize, at any board scale. */
    @Test
    public void arrangeTallKeyResizesFromItsDrawnEdges() {
        openTwoRows();
        things.arrange(true, null);
        stage.mTallLines = 4;
        String b = id(0, 0, 1);
        editMode.select(b);
        stage.land();
        DockEditorStage.Item item = things.controller().geometry().item(DockEdit.Spot.of(0, 0, C));
        assertNotNull(item);
        assertTrue("the pill sits well inside its cells", item.bounds.bottom - item.drawn.bottom > 60);
        int[] at = new int[2];
        things.overlay().getLocationOnScreen(at);
        for (float scale : new float[] {1f, 0.6f}) {
            float pivotX = at[0] + item.bounds.left;
            float pivotY = at[1] + item.bounds.top;
            things.drawBoard(scale, pivotX, pivotY, 0f, 0f);
            // The drawn pill's corner in the desktop's own px: the touch owner maps a press back
            // through the board's transform before it asks, so the answer is the same at any scale.
            float x = at[0] + item.drawn.right - 2f;
            float y = at[1] + item.drawn.top + 2f;
            ThingProvider.Handle side = things.handleAt(x, (at[1] + item.drawn.centerY()), editMode.selection);
            assertNotNull("the drawn side resizes at scale " + scale, side);
            assertEquals("right", side.handle);
            ThingProvider.Handle over = things.handleAt(at[0] + item.drawn.centerX(), y, editMode.selection);
            assertNotNull("the drawn top edge resizes at scale " + scale, over);
            assertEquals("top", over.handle);
            assertNull("the body is there to drag", things.handleAt(at[0] + item.drawn.centerX(),
                at[1] + item.drawn.centerY(), editMode.selection));
        }
    }

    /** The Dock cannot draw the carried item: a block, a plain key and an app each stand as their face in the ink, on nothing. */
    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void arrangeCarryUsesItemFaceWhenCaptureFails() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        DockLayout layout = DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, false, Arrays.asList(
            DockItem.block(DockBlock.PINNED_APPS, 0, 3 * C),
            DockItem.button(DockButton.of(DockAct.key("a")), 3 * C, C),
            DockItem.button(DockButton.of(DockAct.app("com.example.none")), 4 * C, C)))));
        store(DockLayouts.linked(shipped.of(DockLayoutKind.HOME), layout));
        openAsStored();
        List<int[]> faces = new ArrayList<>();
        int ink = DockEditorLook.ink(activity);
        things.arrange(true, new com.termux.app.editmode.DockBoard.Bin() {
            @Override public void onCarry(boolean carrying) { }
            @Nullable @Override public android.graphics.RectF binRect() { return new android.graphics.RectF(0f, 0f, 1000f, 120f); }
            @Override public void onBinHover(boolean over) { }
            @Override public void onGhostPicture(@Nullable android.graphics.Bitmap picture) {
                if (picture == null) return;
                // [opaque pixels, opaque pixels not in the ink, the corner's alpha]
                int inked = 0;
                int off = 0;
                for (int y = 0; y < picture.getHeight(); y++) {
                    for (int x = 0; x < picture.getWidth(); x++) {
                        int p = picture.getPixel(x, y);
                        if (android.graphics.Color.alpha(p) < 200) continue;
                        inked++;
                        if ((p & 0xFFFFFF) != (ink & 0xFFFFFF)) off++;
                    }
                }
                faces.add(new int[] {inked, off, android.graphics.Color.alpha(picture.getPixel(0, 0))});
            }
        });
        for (int first : new int[] {0, 3, 4}) {
            String id = id(0, 0, first);
            editMode.select(id);
            assertTrue(things.beginMove(thing(id), cellX(first), rowY()));
            things.endMove(true);
        }
        assertEquals("a picture for each", 3, faces.size());
        for (int[] face : faces) {
            assertTrue("something is drawn", face[0] > 0);
            assertEquals("all of it in the ink", 0, face[1]);
            assertEquals("nothing behind it", 0, face[2]);
        }
    }

    @Test
    public void horizontalCornerDragKeepsHeight() {
        openTwoRows();
        String b = id(0, 0, 1);
        editMode.select(b);
        Thing.Box key = thing(b).onScreen();
        // Pressed low in the corner's box, under the key: only the finger's travel sizes it.
        float downY = key.bottom + 15f;
        ThingProvider.Handle corner = things.handleAt(key.right - 2f, downY, editMode.selection);
        assertNotNull(corner);
        assertTrue(things.beginSize(corner, key.right - 2f, downY));
        things.size(key.left + 2 * CELL + 1f, downY);
        things.endSize(false);
        DockItem widened = at(DockLayoutKind.TERMINAL, 1);
        assertNotNull(widened);
        assertEquals(2 * C, widened.width(), 2);
        assertEquals("a sideways drag keeps the height", 1, widened.height());
    }

    @Test
    public void cornerResizeSettlesAtFingerUp() {
        open();
        DockLayouts before = DockLayoutStore.shared(activity).current();
        String b = id(0, 0, 1);
        editMode.select(b);
        Thing.Box key = thing(b).onScreen();
        ThingProvider.Handle corner = things.handleAt(key.right - 2f, key.bottom - 2f, editMode.selection);
        assertNotNull(corner);
        int steps = journal.size();
        assertTrue(things.beginSize(corner, key.right - 2f, key.bottom - 2f));
        things.size(key.left + 2 * CELL + 1f, key.bottom - 2f);
        // The finger lifts back where it started (TouchDispatch forwards the release point).
        things.size(key.right - 2f, key.bottom - 2f);
        things.endSize(false);
        assertEquals("the layout is as it was", before, DockLayoutStore.shared(activity).current());
        assertEquals("no step", steps, journal.size());
    }

    @Test
    public void removalNoticeDoesNotOfferDeadUndoAfterDone() {
        open();
        String b = id(0, 0, 1);
        editMode.select(b);
        controller().removeSelected();
        assertNull(at(DockLayoutKind.TERMINAL, 1));
        Runnable undo = things.lastUndoForTest();
        assertNotNull("the notice offers Undo", undo);
        // Done: the visit ends while the notice still stands; its action still puts the key back.
        things.attach(null);
        assertFalse(things.isOpen());
        undo.run();
        assertNotNull("Undo still restores the item", at(DockLayoutKind.TERMINAL, 1));
    }

    @Test
    public void selectedItemExposesResizeAction() {
        open();
        String b = id(0, 0, 1);
        editMode.select(b);
        DockEditorOverlay overlay = things.overlay();
        assertNotNull(overlay);
        android.view.accessibility.AccessibilityNodeInfo info = overlay.createAccessibilityNodeInfo();
        android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction wider = null;
        for (android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction action : info.getActionList()) {
            if (action.getId() == com.termux.R.id.dock_editor_action_wider) wider = action;
        }
        assertNotNull("a named Wider action", wider);
        assertEquals(activity.getString(com.termux.R.string.dock_editor_wider), String.valueOf(wider.getLabel()));
        assertTrue(overlay.performAccessibilityAction(com.termux.R.id.dock_editor_action_wider, null));
        assertEquals("one step wider", C + DockLayout.LEAST_WIDTH, at(DockLayoutKind.TERMINAL, 1).width(), 2);
    }

    @Test
    public void aRefusalIsSaidAtTheFingerWhileCarryingAndGoesWithTheCarry() {
        open();
        DockEditorOverlay overlay = things.overlay();
        String b = id(0, 0, 1);
        editMode.select(b);
        assertTrue(things.beginMove(thing(b), cellX(1), rowY()));
        overlay.sayWhileCarrying("No room here");
        assertEquals("No room here", overlay.said());
        overlay.sayWhileCarrying(null);
        assertNull("a valid drop takes the words away", overlay.said());
        overlay.sayWhileCarrying("No room here");
        things.endMove(true);
        assertNull("the carry's words do not outlive it", overlay.said());
    }

    @Test
    public void aHostedCarrySaysItsRefusalToTheHostNotOnTheStageCoveredOverlay() {
        open();
        List<String> words = new ArrayList<>();
        things.arrange(true, new com.termux.app.editmode.DockBoard.Bin() {
            @Override public void onCarry(boolean carrying) { }
            @Nullable @Override public android.graphics.RectF binRect() { return new android.graphics.RectF(0f, 0f, 1000f, 120f); }
            @Override public void onBinHover(boolean over) { }
            @Override public void onWords(@Nullable String said) { words.add(said); }
        });
        String b = id(0, 0, 1);
        editMode.select(b);
        assertTrue(things.beginMove(thing(b), cellX(1), rowY()));
        // A refusal while carrying goes to the host, not to this view's covered pill.
        things.overlay().sayWhileCarrying("No room here");
        assertEquals("No room here", words.get(words.size() - 1));
        assertNull("the overlay's own pill is not the one drawn", things.overlay().said());
        // A real hover over a free cell takes the words away.
        things.move(cellX(2), rowY());
        assertNull("a valid cell takes them away", words.get(words.size() - 1));
        things.endMove(true);
    }

    @Test
    public void leavingArrangeReleasesFormHolder() {
        open();
        things.arrange(true, null);
        com.termux.app.things.ThingCard card = things.formCard();
        assertNotNull(card);
        card.build(activity, thing(id(0, 0, 1)));
        assertNotNull("the form's holder stands while it is shown", things.formHolder());
        things.attach(null);
        assertNull("the visit's end lets the holder go", things.formHolder());
    }

    @Test
    public void translatedBoardControlsRespondAtDrawnPositions() {
        open();
        things.arrange(true, null);
        DockEditorOverlay overlay = things.overlay();
        assertNotNull(overlay);
        int[] at = new int[2];
        overlay.getLocationOnScreen(at);
        // The shell stands the board 300 px lower than the overlay's own place.
        things.drawBoard(1f, 0f, 0f, 0f, 300f);
        float x = cellX(2) - at[0];
        float y = rowY() - at[1];
        // Cell 2 is free: where it is drawn, the overlay takes the press; where it was, nothing is there.
        assertTrue("a press on the free cell as drawn", dispatch(overlay, x, y + 300f));
        assertFalse("not where it stood before the transform", dispatch(overlay, x, y));
    }

    /**
     * Arrange: with an item selected (as after the shelf added one), a tap on a free cell of the
     * board as drawn aims the shelf there; the shelf's next tile lands at that cell, not the first
     * free one.
     */
    /** A tap on free room picks the row it is in; with something picked it only lets go. */
    @Test
    public void aTapOnFreeRoomPicksItsRowAndTheNextLetsGo() {
        open();
        things.arrange(true, null);
        DockEditorOverlay overlay = things.overlay();
        assertNotNull(overlay);
        things.drawBoard(1f, 0f, 0f, 0f, 300f);
        overlay.update();
        int[] at = new int[2];
        overlay.getLocationOnScreen(at);
        tap(overlay, cellX(6) - at[0], rowY() - at[1] + 300f);
        assertEquals(0, controller().selection().row);
        tap(overlay, cellX(6) - at[0], rowY() - at[1] + 300f);
        assertTrue(controller().selection().isEmpty());
    }

    /**
     * The landing outline is green where the item fits and red where it does not (the design's
     * words): the fits role of the edit surfaces and the theme's error, not the accent.
     */
    @Test
    public void theLandingOutlineIsTheFitsColourWhereItFitsAndErrorWhereNot() {
        open();
        things.arrange(true, null);
        DockEditorOverlay overlay = things.overlay();
        assertNotNull(overlay);
        int fits = com.termux.app.surfaces.EditSurfaceLook.fits(activity);
        int error = com.google.android.material.color.MaterialColors.getColor(activity,
            androidx.appcompat.R.attr.colorError, 0xFFB3261E);
        assertNotEquals("fits is not the accent", com.termux.app.material.M3.primary(activity), fits);
        assertEquals("where it fits", fits, overlay.landingColor(true));
        assertEquals("where it does not", error, overlay.landingColor(false));
    }


    /** A hold on a free cell lifts its row; the finger carries it to the next row's place (the developer, 2026-12-12). */
    @Test
    public void aHoldOnAFreeCellLiftsItsRowToAnotherRowsPlace() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        DockRow upper = DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("a")), 0, C)));
        DockRow lower = DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("z")), 0, C)));
        store(DockLayouts.linked(shipped.of(DockLayoutKind.HOME), DockLayout.of(Arrays.asList(upper, lower))));
        openAsStored();
        things.arrange(true, null);
        DockEditorOverlay overlay = things.overlay();
        assertNotNull(overlay);
        things.drawBoard(1f, 0f, 0f, 0f, 300f);
        overlay.update();
        int[] at = new int[2];
        overlay.getLocationOnScreen(at);
        Thing.Box from = thing(DockThings.rowId(0)).onScreen();
        Thing.Box to = thing(DockThings.rowId(1)).onScreen();
        float x = cellX(6) - at[0];
        float y = (from.top + from.bottom) / 2f - at[1] + 300f;
        float toY = (to.top + to.bottom) / 2f - at[1] + 300f;
        long t = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        overlay.dispatchTouchEvent(down);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50L, java.util.concurrent.TimeUnit.MILLISECONDS);
        android.view.MotionEvent move = android.view.MotionEvent.obtain(t, t + 700, android.view.MotionEvent.ACTION_MOVE, x, toY, 0);
        overlay.dispatchTouchEvent(move);
        android.view.MotionEvent up = android.view.MotionEvent.obtain(t, t + 720, android.view.MotionEvent.ACTION_UP, x, toY, 0);
        overlay.dispatchTouchEvent(up);
        down.recycle();
        move.recycle();
        up.recycle();
        stage.land();
        DockLayout after = DockLayoutStore.shared(activity).current().of(DockLayoutKind.TERMINAL);
        assertEquals("z", after.rows().get(0).itemsOf(0).get(0).button().tap().value());
        assertEquals("a", after.rows().get(1).itemsOf(0).get(0).button().tap().value());
    }

    /**
     * A grouped item answers for its group: a tap takes the group, whose card opens its items one
     * by one and has Ungroup (the plate goes, the items stay). The developer, 2026-12-12,
     * after a plate nudged off its items could be neither moved nor removed.
     */
    @Test
    public void aTapOnAGroupedItemTakesTheGroupWhoseCardOpensItsItemsAndUngroupKeepsThem() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        DockLayouts plain = DockLayouts.linked(shipped.of(DockLayoutKind.HOME), keys("a", "b", null, "c"));
        DockEdit.Result grouped = DockEdit.group(plain, DockLayoutKind.TERMINAL,
            DockEdit.Spot.of(0, 0, 0), DockEdit.Spot.of(0, 0, C));
        assertTrue(grouped.isOk());
        store(grouped.layouts());
        openAsStored();
        things.arrange(true, null);
        String group = DockThings.groupId(DockEdit.Spot.of(0, 0, 0, 0));

        Thing hit = things.hitTest(cellX(1), rowY());
        assertNotNull(hit);
        assertEquals("a grouped item answers for its group", group, hit.id);
        Thing loose = things.hitTest(cellX(3), rowY());
        assertNotNull(loose);
        assertEquals("an item outside every group answers for itself", id(0, 0, 3), loose.id);

        // An item opened from the group's card opens the group.
        controller().select(DockEditorGestures.Selection.item(DockEdit.Spot.of(0, 0, 0)));
        assertEquals(DockEditorGestures.Selection.item(DockEdit.Spot.of(0, 0, 0, 0)), controller().selection());
        Thing inside = things.hitTest(cellX(1), rowY());
        assertNotNull(inside);
        assertEquals("opened, its items answer one by one", id(0, 0, 1), inside.id);
        // Moving one of them keeps the group open: the plate follows it.
        controller().select(DockEditorGestures.Selection.item(DockEdit.Spot.of(0, 0, C)));
        assertTrue(controller().answersAlone(DockEdit.Spot.of(0, 0, C)));
        // Selecting something outside it closes it.
        controller().select(DockEditorGestures.Selection.item(DockEdit.Spot.of(0, 0, 3 * C)));
        Thing closed = things.hitTest(cellX(1), rowY());
        assertNotNull(closed);
        assertEquals(group, closed.id);

        // An undo while a group is open closes it: its items answer for the group again.
        // An item opened from the group's card opens the group.
        controller().select(DockEditorGestures.Selection.item(DockEdit.Spot.of(0, 0, 0)));
        // a nudged past b takes the plate along, and the group stays open on its new place.
        assertTrue(controller().move(DockEdit.Spot.of(0, 0, 0), new DockEditorGestures.Drop(0, 0, 2 * C, 0)));
        assertTrue("open still, the plate moved with a", controller().answersAlone(DockEdit.Spot.of(0, 0, 2 * C)));
        controller().undo();
        assertFalse("undone, the group is closed", controller().answersAlone(DockEdit.Spot.of(0, 0, C)));

        // Another layout and back again, nothing edited: the group closed with its layout.
        // An item opened from the group's card opens the group.
        controller().select(DockEditorGestures.Selection.item(DockEdit.Spot.of(0, 0, 0)));
        assertTrue(controller().answersAlone(DockEdit.Spot.of(0, 0, C)));
        controller().chooseKind(DockLayoutKind.HOME);
        controller().chooseKind(DockLayoutKind.TERMINAL);
        assertFalse("back on its layout, the group is closed", controller().answersAlone(DockEdit.Spot.of(0, 0, C)));

        controller().select(DockEditorGestures.Selection.group(DockEdit.Spot.of(0, 0, 0)));
        controller().ungroup();
        stage.land();
        DockRow row = DockLayoutStore.shared(activity).current().of(DockLayoutKind.TERMINAL).rows().get(0);
        assertTrue("the plate is gone", row.trim(0).groups().isEmpty());
        assertEquals("its items stay", 3, row.itemsOf(0).size());
    }

    private static void tap(@NonNull View view, float x, float y) {
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        view.dispatchTouchEvent(down);
        down.recycle();
        android.view.MotionEvent up = android.view.MotionEvent.obtain(now, now + 50, android.view.MotionEvent.ACTION_UP, x, y, 0);
        view.dispatchTouchEvent(up);
        up.recycle();
    }

    private static boolean dispatch(@NonNull View view, float x, float y) {
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        boolean took = view.dispatchTouchEvent(down);
        down.recycle();
        android.view.MotionEvent cancel = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_CANCEL, x, y, 0);
        view.dispatchTouchEvent(cancel);
        cancel.recycle();
        return took;
    }

    @Test
    public void theOverlayJoinsTheEditorLayerUnderEditModesViews() {
        open();
        DockEditorOverlay overlay = things.overlay();
        assertNotNull(overlay);
        assertEquals(editorLayer, overlay.getParent());
        assertEquals(0, editorLayer.indexOfChild(overlay));
    }
}
