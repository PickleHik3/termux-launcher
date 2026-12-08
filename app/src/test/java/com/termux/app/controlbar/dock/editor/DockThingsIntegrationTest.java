package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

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
import com.termux.app.controlbar.BarReadingSwitches;
import com.termux.app.controlbar.DockPages;
import com.termux.app.controlbar.ReadingKind;
import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockLayoutStore;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.editmode.EditSession;
import com.termux.app.journal.EditJournal;
import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTerlLookStore;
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
    private static final int ROW = 48;

    private Activity activity;
    private FrameLayout root;
    private FrameLayout editorLayer;
    /** The journal of the visit {@link #openAsStored} began. */
    private EditJournal journal;
    /** The anchors that wear (and have not let go) the picking sheet's glass. */
    private final java.util.Set<View> worn = new java.util.HashSet<>();
    private final com.termux.app.surfaces.EditSurfaceLook.Glass glass =
        new com.termux.app.surfaces.EditSurfaceLook.Glass() {
            @Nullable @Override public android.graphics.drawable.Drawable glass(float radiusPx, @NonNull View anchor) {
                worn.add(anchor);
                return null;
            }
            @Override public void release(@NonNull View anchor) { worn.remove(anchor); }
        };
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
            () -> { }, () -> true, () -> false, () -> false, job -> false, () -> 0xFFFFFFFF, glass);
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

    @NonNull
    private static DockLayout keys(@NonNull String... at) {
        List<DockItem> items = new ArrayList<>();
        for (int i = 0; i < at.length; i++) {
            if (at[i] != null) items.add(DockItem.button(DockButton.of(DockAct.key(at[i])), i));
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
        return DockThings.itemId(DockEdit.Spot.of(row, page, first));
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
        assertEquals(DockButton.of(DockAct.key("tab")), at(DockLayoutKind.TERMINAL, spot.first).button());
        stage.land();
        assertNotNull("the new key is a thing once the Dock lays it out", things.find(placed));

        // Replace keeps the row, the page and the width: b at cell 1 becomes Esc there.
        String b = id(0, 0, 1);
        AddItem esc = new AddItem(AddItem.KIND_DOCK, "key:esc", "Esc", DockButton.of(DockAct.key("esc")));
        assertTrue(things.canPlace(esc, b));
        assertEquals(b, things.place(esc, b));
        DockItem replaced = at(DockLayoutKind.TERMINAL, 1);
        assertNotNull(replaced);
        assertEquals(1, replaced.width());
        assertEquals(DockButton.of(DockAct.key("esc")), replaced.button());
        // A block wider than the key cannot keep its width; a thing that is not the Dock's is not replaced.
        AddItem readings = new AddItem(AddItem.KIND_DOCK, "block:readings", "Readings", DockBlock.READINGS);
        assertFalse(things.canPlace(readings, b));
        assertFalse(things.canPlace(esc, "widget:7"));
        AddItem widget = new AddItem(AddItem.KIND_WIDGET, "clock", "Clock", null);
        assertFalse(things.canPlace(widget, null));
    }

    /** Terminal: a at cell 0, b two cells wide at cell 1, c at cell 4. */
    private void storeWideB() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        DockLayout layout = DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, false,
            Arrays.asList(DockItem.button(DockButton.of(DockAct.key("a")), 0),
                DockItem.button(DockButton.of(DockAct.key("b")), 1, 2, DockItem.NO_PILL),
                DockItem.button(DockButton.of(DockAct.key("c")), 4)))));
        store(DockLayouts.linked(shipped.of(DockLayoutKind.HOME), layout));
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

    @NonNull
    private View tapTarget(@NonNull String says) {
        layout();
        View view = described(editorLayer, says);
        // Quick add keeps keys behind Extra keys and the forms behind Custom: turn to them.
        int[] doors = {R.string.dock_quick_extra_keys, R.string.dock_quick_custom};
        for (int i = 0; i < doors.length && view == null; i++) {
            View door = described(editorLayer, activity.getString(doors[i]));
            if (door == null) continue;
            door.performClick();
            layout();
            view = described(editorLayer, says);
            View back = view == null ? described(editorLayer, activity.getString(R.string.dock_quick_back)) : null;
            if (back != null) {
                back.performClick();
                layout();
            }
        }
        assertNotNull("nothing on screen says " + says, view);
        return view;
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

    @Test
    public void addAndReplaceDockFromBarButtons() {
        front = DockLayoutKind.TERMINAL;
        storeWideB();
        com.termux.app.editmode.EditModeController[] mode = new com.termux.app.editmode.EditModeController[1];
        things = new DockThings(this::host, new DockThings.EditMode() {
            @Override public void selectThings(@NonNull List<String> ids) { mode[0].selectThings(ids); }
            @Override public void openAddReplacing(@NonNull String id) { mode[0].openAddReplacing(id); }
        });
        mode[0] = new com.termux.app.editmode.EditModeController(new EditHost());
        com.termux.app.editmode.EditModeController edit = mode[0];
        edit.registerProvider(things);
        edit.registerCard(DockThings.KIND_ITEM, things.itemCard());
        edit.registerCard(DockThings.KIND_ROW, things.rowCard());
        edit.setAddSheet(addSheet(edit::providers, edit::select));
        edit.open(null);
        layout();
        assertTrue(things.isOpen());
        stage.land();

        // Add with a Dock row selected: the sheet opens on the Dock's entries; a tap adds one, one step.
        edit.select(DockThings.rowId(0));
        layout();
        com.termux.app.editmode.WidgetEditBar bar = first(editorLayer, com.termux.app.editmode.WidgetEditBar.class);
        assertNotNull(bar);
        bar.addChip().performClick();
        tapTarget("Tab").performClick();
        DockItem added = at(DockLayoutKind.TERMINAL, 3);
        assertNotNull("Tab went into the first free cell", added);
        assertEquals(DockButton.of(DockAct.key("tab")), added.button());
        stage.land();
        layout();
        assertTrue(bar.canUndo());
        bar.undoButton().performClick();
        assertNull("one Undo takes it off", at(DockLayoutKind.TERMINAL, 3));
        stage.land();

        // The replace glyph on b's card: the sheet in replace mode; Esc keeps b's row, cell and width.
        edit.select(id(0, 0, 1));
        tapTarget(activity.getString(R.string.dock_things_replace)).performClick();
        tapTarget("Esc").performClick();
        DockItem replaced = at(DockLayoutKind.TERMINAL, 1);
        assertNotNull(replaced);
        assertEquals(DockButton.of(DockAct.key("esc")), replaced.button());
        assertEquals("b's width", 2, replaced.width());
        assertNotNull("c kept its place", at(DockLayoutKind.TERMINAL, 4));
        stage.land();
        layout();
        bar.undoButton().performClick();
        assertEquals("one Undo puts b back", DockButton.of(DockAct.key("b")), at(DockLayoutKind.TERMINAL, 1).button());
        edit.leave();
    }

    /** The Dock's Add entry {@code id} for {@code kind}, as the one Add sheet offers it. */
    @Nullable
    private AddItem dockEntry(@NonNull List<AddItem> items, @NonNull String id) {
        for (AddItem item : items) if (item.key.equals(id)) return item;
        return null;
    }

    @Test
    public void customTextFromEmptyCellKeepsItsAim() {
        // Terminal: a band of two lines, a tall a at cell 0 crossing them and b on line 1.
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        DockRow band = new DockRow(Collections.singletonList(Arrays.asList(
            DockItem.button(DockButton.of(DockAct.key("a")), 0).withHeight(2),
            DockItem.button(DockButton.of(DockAct.key("b")), 1))), DockRow.Show.ALWAYS, false, 2);
        store(DockLayouts.linked(shipped.of(DockLayoutKind.HOME), DockLayout.of(Collections.singletonList(band))));
        openAsStored();
        List<AddItem> offered = DockAddEntries.items(activity, DockLayoutKind.TERMINAL, null);
        AddItem text = dockEntry(offered, com.termux.app.controlbar.dock.edit.DockPickerCatalogue.FORM_TEXT);
        assertNotNull(text);
        com.termux.app.editmode.add.AddSheetController sheet = addSheet(
            () -> Collections.singletonList(things), id -> { }, offered);
        controller().setAddOpener(() -> sheet.open(thing(DockThings.rowId(0)), null));

        // The tap on the empty second-line cell 3, then Text: the sheet steps aside for the form.
        DockEdit.Spot aimed = DockEdit.Spot.of(0, 0, 3, 1);
        controller().openAddAt(aimed);
        assertTrue(sheet.isOpen());
        tapTarget(text.label).performClick();
        assertFalse("the sheet is out of the form's way", sheet.isOpen());
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(DockEditorController.Card.TEXT, controller().card());
        assertEquals("the form keeps the aim", aimed, controller().addAim());
        // The form's button lands on the tapped cell.
        assertTrue(controller().placeButton(DockButton.of(DockAct.key("tab"))));
        DockItem landed = DockLayoutStore.shared(activity).current().of(DockLayoutKind.TERMINAL).rows().get(0)
            .itemAt(0, 1, 3);
        assertNotNull("on the second line, cell 3", landed);
        assertEquals(DockButton.of(DockAct.key("tab")), landed.button());
        assertNull(controller().addAim());

        // Put away without placing: Back closes the form and its aim goes with it.
        controller().openAddAt(DockEdit.Spot.of(0, 0, 5, 1));
        tapTarget(text.label).performClick();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(DockEditorController.Card.TEXT, controller().card());
        assertTrue(things.onBack());
        assertNull("cancelling the form clears the aim", controller().addAim());
    }

    @Test
    public void formFromEditModesOwnAddSheetStepsTheSheetAside() {
        open();
        List<AddItem> offered = DockAddEntries.items(activity, DockLayoutKind.TERMINAL, null);
        AddItem macro = dockEntry(offered, com.termux.app.controlbar.dock.edit.DockPickerCatalogue.FORM_MACRO);
        assertNotNull(macro);
        com.termux.app.editmode.add.AddSheetController sheet = addSheet(
            () -> Collections.singletonList(things), id -> { }, offered);
        // Edit mode's own Add: no cell was aimed through the controller.
        sheet.open(thing(DockThings.rowId(0)), null);
        assertTrue(sheet.isOpen());
        tapTarget(macro.label).performClick();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertFalse("the sheet is out of the form's way", sheet.isOpen());
        assertEquals(DockEditorController.Card.COMBINATION, controller().card());
        assertTrue(controller().placeButton(DockButton.of(DockAct.key("tab"))));
        boolean landed = false;
        for (DockItem item : DockLayoutStore.shared(activity).current().of(DockLayoutKind.TERMINAL).itemsOf(0, 0)) {
            if (DockButton.of(DockAct.key("tab")).equals(item.button())) landed = true;
        }
        assertTrue("the form's button landed", landed);
    }

    /** The row of quick add's menu that reads {@code words}. */
    @NonNull
    private android.widget.TextView menuRow(@NonNull String words) {
        DockQuickMenuView menu = things.menu();
        assertNotNull(menu);
        android.widget.TextView[] found = new android.widget.TextView[1];
        collectRow(menu, words, found);
        assertNotNull("no menu row reads " + words, found[0]);
        return found[0];
    }

    private static void collectRow(@NonNull View view, @NonNull String words, @NonNull android.widget.TextView[] found) {
        if (view instanceof android.widget.TextView && words.contentEquals(((android.widget.TextView) view).getText())) {
            found[0] = (android.widget.TextView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collectRow(group.getChildAt(i), words, found);
        }
    }

    @Test
    public void quickMenuPickFromExtraKeysIsSelected() {
        open();
        layout();
        editMode.select(DockThings.rowId(0));
        layout();
        // The hold on the empty cell 2 of row 0 opens the menu; Esc is behind Extra keys.
        controller().openMenuAt(DockEdit.Spot.of(0, 0, 2, 0), 300f, 300f);
        assertNotNull(things.menu());
        menuRow(activity.getString(R.string.dock_quick_extra_keys)).performClick();
        layout();
        // Extra keys is a table of caps now: the face reads Esc, its cap takes the tap.
        View cap = menuRow("Esc");
        while (!cap.isClickable()) cap = (View) cap.getParent();
        cap.performClick();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        DockItem placed = at(DockLayoutKind.TERMINAL, 2);
        assertNotNull("Esc landed in the held cell", placed);
        assertEquals(DockButton.of(DockAct.key("esc")), placed.button());
        stage.land();
        assertEquals("what landed is selected", Collections.singletonList(id(0, 0, 2)), editMode.selection.ids());
        assertEquals(DockEdit.Spot.of(0, 0, 2), controller().selection().single());
    }

    /** Opens quick add's menu on Extra keys, the search field in hand. */
    @NonNull
    private android.widget.EditText openKeysSearch() {
        controller().openMenuAt(null, 300f, 1900f);
        layout();
        menuRow(activity.getString(R.string.dock_quick_extra_keys)).performClick();
        layout();
        return things.menu().searchField();
    }

    @Test
    public void quickSearchYieldsAndRestoresEmbeddedKeyboard() {
        open();
        layout();
        // Back hands it back.
        android.widget.EditText search = openKeysSearch();
        search.performClick();
        assertEquals(Collections.singletonList(true), searchFocus);
        search.performClick();
        assertEquals("a second tap does not ask twice", 1, searchFocus.size());
        menuRow(activity.getString(R.string.dock_quick_back)).performClick();
        assertEquals(Arrays.asList(true, false), searchFocus);
        // A pick hands it back.
        search = openKeysSearch();
        search.performClick();
        search.setText("pgup");
        layout();
        View cap = things.menu().table().getChildAt(1);
        while (!cap.isClickable()) cap = (View) cap.getParent();
        cap.performClick();
        assertEquals(Arrays.asList(true, false, true, false), searchFocus);
        // An outside tap hands it back.
        controller().endAdd();
        search = openKeysSearch();
        search.performClick();
        assertTrue(things.menu().dismiss());
        assertEquals(Arrays.asList(true, false, true, false, true, false), searchFocus);
    }

    @Test
    public void dismissUntouchedQuickMenuKeepsExistingIme() {
        open();
        layout();
        openKeysSearch();
        assertTrue(things.menu().dismiss());
        controller().openMenuAt(null, 300f, 300f);
        layout();
        menuRow(activity.getString(R.string.dock_quick_extra_keys)).performClick();
        menuRow(activity.getString(R.string.dock_quick_back)).performClick();
        assertTrue(things.menu().dismiss());
        assertTrue("an untouched search never asked for the keyboard, and gives nothing back", searchFocus.isEmpty());
    }

    @Test
    public void quickKeysClearsImeWithoutHostResize() {
        open();
        layout();
        openKeysSearch();
        DockQuickMenuView menu = things.menu();
        View card = menu.getChildAt(0);
        int hostWidth = editorLayer.getWidth();
        int hostHeight = editorLayer.getHeight();
        int anchoredBottom = card.getTop() + card.getHeight();
        int ime = 1400;
        things.onImeMoved(ime);
        layout();
        int[] atWindow = new int[2];
        editorLayer.getLocationInWindow(atWindow);
        int overlap = com.termux.app.editmode.EditModePlacement.imeOverlapPx(true, ime,
            editorLayer.getRootView().getHeight(), atWindow[1] + hostHeight);
        assertTrue("the keyboard covers where the card stood", anchoredBottom > hostHeight - overlap);
        assertTrue("the card stands above the keyboard", card.getTop() + card.getHeight() <= hostHeight - overlap);
        assertEquals(hostWidth, editorLayer.getWidth());
        assertEquals(hostHeight, editorLayer.getHeight());
        things.onImeMoved(0);
        layout();
        assertEquals("back at its anchor", anchoredBottom, card.getTop() + card.getHeight());
        assertEquals(hostHeight, editorLayer.getHeight());
    }

    @Test
    public void inheritedImeDoesNotMoveQuickMenu() {
        open();
        layout();
        openKeysSearch();
        View card = things.menu().getChildAt(0);
        int bottom = card.getTop() + card.getHeight();
        int top = card.getTop();
        things.onImeMoved(com.termux.app.editmode.EditModePlacement.ownedImeBottomPx(false, 1400));
        layout();
        assertEquals("an unowned keyboard leaves the card", bottom, card.getTop() + card.getHeight());
        assertEquals(top, card.getTop());
        things.onImeMoved(com.termux.app.editmode.EditModePlacement.ownedImeBottomPx(true, 1400));
        layout();
        assertTrue("the same inset, owned, lifts it", card.getTop() + card.getHeight() < bottom);
    }

    @Test
    public void imeBackRestoresKeyboardAndAllowsSearchAgain() {
        open();
        layout();
        android.widget.EditText search = openKeysSearch();
        search.performClick();
        things.onImeMoved(1400);
        layout();
        assertEquals(Collections.singletonList(true), searchFocus);
        // Android took Back for the keyboard: focus unchanged, the inset goes.
        things.onImeMoved(0);
        layout();
        assertEquals("the embedded keyboard is given back", Arrays.asList(true, false), searchFocus);
        search.performClick();
        assertEquals("the next activation asks again", Arrays.asList(true, false, true), searchFocus);
    }

    @Test
    public void quickMenuStandsInFrontOfTheEditorsOverlayAndCards() {
        open();
        layout();
        controller().openMenuAt(null, 300f, 300f);
        DockQuickMenuView menu = things.menu();
        assertNotNull(menu);
        assertEquals("in the editor layer's own host", editorLayer, menu.getParent());
        int menuAt = editorLayer.indexOfChild(menu);
        for (int i = 0; i < editorLayer.getChildCount(); i++) {
            if (editorLayer.getChildAt(i) != menu) assertTrue("drawn after child " + i, menuAt > i);
        }
    }

    @Test
    public void formClosedQuietlyEndsItsAdd() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        DockRow band = new DockRow(Collections.singletonList(Arrays.asList(
            DockItem.button(DockButton.of(DockAct.key("a")), 0),
            DockItem.button(DockButton.of(DockAct.key("b")), 1))), DockRow.Show.ALWAYS, false, 1);
        store(DockLayouts.linked(shipped.of(DockLayoutKind.HOME), DockLayout.of(Collections.singletonList(band))));
        openAsStored();
        List<AddItem> offered = DockAddEntries.items(activity, DockLayoutKind.TERMINAL, null);
        AddItem text = dockEntry(offered, com.termux.app.controlbar.dock.edit.DockPickerCatalogue.FORM_TEXT);
        assertNotNull(text);
        com.termux.app.editmode.add.AddSheetController sheet = addSheet(
            () -> Collections.singletonList(things), id -> { }, offered);
        controller().setAddOpener(() -> sheet.open(thing(DockThings.rowId(0)), null));

        controller().openAddAt(DockEdit.Spot.of(0, 0, 4, 0));
        tapTarget(text.label).performClick();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertTrue(controller().addInForm());
        // The sheet opens over the form: the form is put away quietly, and its Add ends with it.
        controller().openSheet();
        assertFalse(controller().addInForm());
        assertNull("no old cell is left to reuse", controller().addAim());
    }

    @Test
    public void addCatalogueFollowsStagedLayout() {
        // Terminal in front, Terminal edited: no Home status entries.
        open();
        assertFalse(hasBlock(things.addItems(activity), DockBlock.MARKS));
        assertFalse(hasBlock(things.addItems(activity), DockBlock.READINGS));
        assertFalse(hasBlock(things.addItems(activity), DockBlock.STATUS));
        // Home edited while Terminal stays in front: Home's catalogue, Status as one item (placed, so not offered).
        controller().chooseKind(DockLayoutKind.HOME);
        assertEquals(DockLayoutKind.TERMINAL, front);
        assertFalse(hasBlock(things.addItems(activity), DockBlock.MARKS));
        assertFalse(hasBlock(things.addItems(activity), DockBlock.STATUS));
        things.attach(null);
        // Home in front, Terminal edited: Terminal's catalogue again, though Home is in front.
        front = DockLayoutKind.HOME;
        openAsStored();
        assertEquals(DockLayoutKind.HOME, controller().kind());
        // The shipped Home row already holds its one Status, and the pieces are never offered apart.
        assertFalse(hasBlock(things.addItems(activity), DockBlock.MARKS));
        assertFalse(hasBlock(things.addItems(activity), DockBlock.STATUS));
        controller().chooseKind(DockLayoutKind.TERMINAL);
        assertEquals(DockLayoutKind.HOME, front);
        assertFalse(hasBlock(things.addItems(activity), DockBlock.MARKS));
        assertFalse(hasBlock(things.addItems(activity), DockBlock.READINGS));
    }

    /** Arrange's shelf: every kind the layout can hold stands as its own tile, the doors last; App opens its form. */
    @Test
    public void arrangeShelfOffersAllKindsForEachLayout() {
        open();
        for (DockLayoutKind kind : new DockLayoutKind[] {DockLayoutKind.TERMINAL, DockLayoutKind.HOME}) {
            controller().chooseKind(kind);
            List<AddItem> items = things.shelfItems(activity);
            assertNotNull(items);
            List<String> top = new java.util.ArrayList<>();
            for (AddItem item : items) if (com.termux.app.editmode.add.DockShelf.GROUP.equals(item.group)) top.add(item.key);
            String where = kind.name() + " shelf " + top;
            assertTrue(where, top.contains("block:apps"));
            assertTrue(where, top.contains(kind == DockLayoutKind.HOME ? "block:status" : "block:chip"));
            for (com.termux.app.controlbar.ControlBarTool tool : new com.termux.app.controlbar.ControlBarTool[] {
                com.termux.app.controlbar.ControlBarTool.NAVIGATION, com.termux.app.controlbar.ControlBarTool.NEW_TERMINAL,
                com.termux.app.controlbar.ControlBarTool.MOUSE_MODE, com.termux.app.controlbar.ControlBarTool.DRAWER,
                com.termux.app.controlbar.ControlBarTool.SEARCH}) {
                assertTrue(where + " " + tool, top.contains("action:" + com.termux.app.controlbar.ControlBarToolOrder.id(tool)));
            }
            assertEquals(where, java.util.Arrays.asList(com.termux.app.controlbar.dock.edit.DockPickerCatalogue.PAGE_KEYS, com.termux.app.controlbar.dock.edit.DockPickerCatalogue.FORM_MACRO,
                com.termux.app.controlbar.dock.edit.DockPickerCatalogue.FORM_APP, com.termux.app.controlbar.dock.edit.DockPickerCatalogue.PAGE_CUSTOM), top.subList(top.size() - 4, top.size()));
            for (AddItem item : items) {
                if (!com.termux.app.editmode.add.DockShelf.GROUP.equals(item.group)) continue;
                if (!item.key.startsWith("action:")) assertFalse(item.label, item.label.contains("›") || item.label.contains("…"));
                assertTrue(item.label, things.canPlace(item, null));
            }
        }
    }

    /** The board resizes by its corner alone, and a selected key's form opens from its strip and closes with Back. */
    @Test
    public void arrangeSelectionHasACornerAndAStripThatOpensItsForm() {
        open();
        things.arrange(true, null);
        String b = id(0, 0, 1);
        editMode.select(b);
        stage.land();
        assertFalse("a new selection is the strip", things.itemFormOpen());
        Thing.Box at = thing(b).onScreen();
        com.termux.app.things.Selection chosen = new com.termux.app.things.Selection();
        chosen.select(b);
        assertNull("no bar at the key's side", things.handleAt(at.right - 2f, (at.top + at.bottom) / 2f, chosen));
        assertNotNull("the corner", things.handleAt(at.right - 2f, at.bottom - 2f, chosen));
        things.toggleItemFormForTest();
        assertTrue(things.itemFormOpen());
        assertTrue("Back closes the form first", things.onBack());
        assertFalse(things.itemFormOpen());
        assertEquals("the key is still selected", DockEdit.Spot.of(0, 0, 1), controller().selection().single());
    }

    /** With nothing aimed, a shelf tap adds at the first free cell of the board, not in the selected item's row. */
    @Test
    public void arrangeShelfWithoutAimUsesFirstFreeCell() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        DockLayout two = DockLayout.of(java.util.Arrays.asList(
            DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(
                DockItem.button(DockButton.of(DockAct.key("a")), 0))),
            DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(
                DockItem.button(DockButton.of(DockAct.key("x")), 0)))));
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

    /** The shelf's refresh key follows which blocks stand, not only how many cells are used. */
    @Test
    public void standingKeyFollowsPlacedBlocks() {
        open();
        controller().chooseKind(DockLayoutKind.HOME);
        int home = things.standingKey();
        assertNotEquals("Home's shipped Dock holds blocks", 0, home);
        controller().chooseKind(DockLayoutKind.TERMINAL);
        assertNotEquals("another layout, another key", home, things.standingKey());
    }

    private static boolean hasBlock(@Nullable List<AddItem> items, @NonNull DockBlock block) {
        assertNotNull(items);
        for (AddItem item : items) {
            if (item.payload instanceof com.termux.app.controlbar.dock.edit.DockPickerCatalogue.Entry
                && ((com.termux.app.controlbar.dock.edit.DockPickerCatalogue.Entry) item.payload).block == block) {
                return true;
            }
        }
        return false;
    }

    @Test
    public void holdDockEntryDropsAtDockLanding() {
        open();
        List<String> selected = new ArrayList<>();
        com.termux.app.editmode.add.AddSheetController sheet = addSheet(
            () -> Collections.singletonList(things), selected::add);
        sheet.open(thing(DockThings.rowId(0)), null);
        // Cell 2 is free in "a b _ c": the entry is carried there from the sheet's row.
        View row = tapTarget("Tab");
        int[] at = new int[2];
        row.getLocationOnScreen(at);
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now,
            android.view.MotionEvent.ACTION_DOWN, at[0] + 5, at[1] + 5, 0);
        row.dispatchTouchEvent(down);
        down.recycle();
        assertTrue(row.performLongClick());
        View sheetView = (View) row.getParent();
        while (!(sheetView instanceof com.termux.app.launcher.widget.WidgetPickerSheetView)) {
            sheetView = (View) sheetView.getParent();
        }
        send(sheetView, android.view.MotionEvent.ACTION_MOVE, cellX(2), rowY());
        assertNotNull("the overlay shows where it lands", things.overlay());
        send(sheetView, android.view.MotionEvent.ACTION_UP, cellX(2), rowY());
        DockItem landed = at(DockLayoutKind.TERMINAL, 2);
        assertNotNull("dropped where the indicator showed", landed);
        assertEquals(DockButton.of(DockAct.key("tab")), landed.button());
        assertEquals(Collections.singletonList(id(0, 0, 2)), selected);
        assertEquals("one step", 1, journal.size());
        assertTrue(journal.undo());
        assertNull(at(DockLayoutKind.TERMINAL, 2));
    }

    @Test
    public void holdDockEntryReleasedInsideAfterMoveOutside() {
        open();
        List<String> selected = new ArrayList<>();
        com.termux.app.editmode.add.AddSheetController sheet = addSheet(
            () -> Collections.singletonList(things), selected::add);
        sheet.open(thing(DockThings.rowId(0)), null);
        // Cell 2 is free in "a b _ c": the entry is carried there from the sheet's row.
        View row = tapTarget("Tab");
        int[] at = new int[2];
        row.getLocationOnScreen(at);
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now,
            android.view.MotionEvent.ACTION_DOWN, at[0] + 5, at[1] + 5, 0);
        row.dispatchTouchEvent(down);
        down.recycle();
        assertTrue(row.performLongClick());
        View sheetView = (View) row.getParent();
        while (!(sheetView instanceof com.termux.app.launcher.widget.WidgetPickerSheetView)) {
            sheetView = (View) sheetView.getParent();
        }
        send(sheetView, android.view.MotionEvent.ACTION_MOVE, cellX(2), rowY());
        // The last move is away from the Dock; the finger lifts over a free cell.
        send(sheetView, android.view.MotionEvent.ACTION_MOVE, cellX(2), -2000f);
        send(sheetView, android.view.MotionEvent.ACTION_UP, cellX(2), rowY());
        DockItem landed = at(DockLayoutKind.TERMINAL, 2);
        assertNotNull("dropped where the finger lifted", landed);
        assertEquals(DockButton.of(DockAct.key("tab")), landed.button());
        assertEquals(Collections.singletonList(id(0, 0, 2)), selected);
        assertEquals("one step", 1, journal.size());
        assertTrue(journal.undo());
        assertNull(at(DockLayoutKind.TERMINAL, 2));
    }

    private static void send(@NonNull View view, int action, float x, float y) {
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent event = android.view.MotionEvent.obtain(now, now, action, x, y, 0);
        view.dispatchTouchEvent(event);
        event.recycle();
    }

    // ------------------------------------------------------------------------------ the board's gestures

    @Test
    public void theDocksKeysAreCarriedOnHoldAndRowsAreNot() {
        open();
        assertTrue(things.carriesOnHold(thing(id(0, 0, 1))));
        assertFalse(things.carriesOnHold(thing(DockThings.rowId(0))));
    }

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
        assertEquals(1, at(DockLayoutKind.TERMINAL, 1).width());
    }

    @Test
    public void theSizeTagReturnsToTheSavedSizeWhenAResizeIsCanceledOrRefused() {
        open();
        String b = id(0, 0, 1);
        editMode.select(b);
        Thing.Box key = thing(b).onScreen();
        ThingProvider.Handle corner = things.handleAt(key.right - 2f, key.bottom - 2f, editMode.selection);
        assertNotNull(corner);
        assertTrue(things.beginSize(corner, key.right - 2f, key.bottom - 2f));
        things.size(key.left + 2 * CELL + 1f, key.bottom - 2f);
        assertEquals("2 × 1", things.overlay().sizeTag());
        things.endSize(true);
        assertEquals(1, at(DockLayoutKind.TERMINAL, 1).width());
        assertEquals("1 × 1", things.overlay().sizeTag());
        // Over the key in the cell beyond the empty one: refused.
        assertTrue(things.beginSize(corner, key.right - 2f, key.bottom - 2f));
        things.size(key.left + 3 * CELL + 1f, key.bottom - 2f);
        assertEquals("3 × 1", things.overlay().sizeTag());
        things.endSize(false);
        assertEquals(1, at(DockLayoutKind.TERMINAL, 1).width());
        assertEquals("1 × 1", things.overlay().sizeTag());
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
        assertEquals(2, widened.width());
        assertEquals(1, widened.height());
        assertEquals("one step", steps + 1, journal.size());
    }

    @Test
    public void theSizeTagReadsColumnsThenRows() {
        open();
        String b = id(0, 0, 1);
        editMode.select(b);
        assertEquals("1 × 1", things.overlay().sizeTag());
    }

    @Test
    public void aSelectedItemsRingTakesTheShapeTheDockNamesForIt() {
        open();
        String b = id(0, 0, 1);
        editMode.select(b);
        DockEditorOverlay overlay = things.overlay();
        assertEquals(1, overlay.rings().size());
        android.graphics.RectF ring = overlay.rings().get(0);
        DockEditorStage.Item item = controller().geometry().item(DockEdit.Spot.of(0, 0, 1));
        assertNotNull(item);
        // This stand-in names no drawn shape: the ring is the cells' rect, its corner no more than half.
        assertEquals(new android.graphics.RectF(item.drawn.left, item.drawn.top, item.drawn.right, item.drawn.bottom), ring);
        assertTrue(overlay.ringRadius(0) <= ring.height() / 2f + 0.01f);
    }

    @Test
    public void theSizeTagStaysInTheBoardsDrawnPartAndGoesBelowWhenTheTopHasNoRoom() {
        open();
        things.arrange(true, null);
        String b = id(0, 0, 1);
        editMode.select(b);
        DockEditorOverlay overlay = things.overlay();
        assertNotNull(overlay.sizeTag());
        int[] at = new int[2];
        overlay.getLocationOnScreen(at);
        Thing.Box item = thing(b).onScreen();
        float itemTop = item.top - at[1];
        // The shell's hole starts a little above the item: the stage covers everything over it.
        layout();
        things.boardVisible(0f, item.top - 6f, 1000f, 2000f);
        assertTrue("the tag does not stand over the covered top: " + overlay.tagRect(),
            overlay.tagRect().top >= item.top - 6f - at[1]);
        assertTrue("it goes below the item instead: " + overlay.tagRect() + " item " + itemTop + " bounds " + overlay.tagBounds(),
            overlay.tagRect().top >= itemTop);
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
        assertEquals(DockEdit.Spot.of(0, 0, 2), controller().selection().single());
    }

    @Test
    public void leftResizeKeepsSelection() {
        open();
        String c = id(0, 0, 3);
        editMode.select(c);
        ThingProvider.Handle left = new ThingProvider.Handle(c, "left");
        assertTrue(things.beginSize(left, cellX(3) - CELL / 2f, rowY()));
        things.size(cellX(2), rowY());
        things.endSize(false);
        DockItem grown = at(DockLayoutKind.TERMINAL, 2);
        assertNotNull(grown);
        assertEquals(2, grown.width());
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
        controller().confirmLink();
        assertTrue(controller().linked());
        assertEquals(DockLayoutKind.TERMINAL, controller().kind());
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
            Arrays.asList(DockItem.button(DockButton.of(DockAct.key("a")), 0),
                DockItem.button(DockButton.of(DockAct.key("b")), 1)),
            Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("x")), 0)));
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
        assertEquals(turning, DockLayoutStore.shared(activity).current().of(DockLayoutKind.TERMINAL));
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
        assertEquals(2, DockLayoutStore.shared(activity).current().of(DockLayoutKind.TERMINAL)
            .rows().get(0).itemsOf(1).get(0).first());
    }

    @Test
    public void swipeOnShortTurningRowTurnsWholeDock() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        DockRow longer = new DockRow(Arrays.asList(
            Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("a")), 0)),
            Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("x")), 0))),
            DockRow.Show.ALWAYS, false);
        DockRow shorter = DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("s")), 0)));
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
        assertEquals("nothing moved", layout, DockLayoutStore.shared(activity).current().of(DockLayoutKind.TERMINAL));
    }

    @Test
    public void aDockWithOnePageDoesNotTurn() {
        open();
        assertFalse(things.beginSwipe(thing(id(0, 0, 0)), cellX(0), rowY(), cellX(0) - 40, rowY()));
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

    @Test
    public void reservedStatusCellsStayOccupiedWithoutOutlines() {
        front = DockLayoutKind.HOME;
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        DockLayout home = DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, false,
            Arrays.asList(DockItem.button(DockButton.of(DockAct.key("a")), 0),
                DockItem.block(DockBlock.READINGS, 2, 2)))));
        store(shipped.with(DockLayoutKind.HOME, home));
        openAsStored();
        // The activity wires the row's place to the controller; the test's host has none.
        controller().setStatusPlaceSource(() -> editMode.bar.place);
        layout();
        DockEditorOverlay overlay = things.overlay();
        assertNotNull(overlay);
        overlay.update();
        assertEquals("status in the Dock: both items outlined", 2, overlay.cellRects().size());
        int dots = overlay.dotCount();
        editMode.setStatusPlace("top");
        stage.land();
        layout();
        overlay.update();
        assertEquals("status on top: only the key is outlined", 1, overlay.cellRects().size());
        assertEquals("the reserved cells stay occupied: no free-cell dots", dots, overlay.dotCount());
        editMode.setStatusPlace("hidden");
        stage.land();
        layout();
        overlay.update();
        assertEquals(1, overlay.cellRects().size());
        editMode.setStatusPlace("dock");
        stage.land();
        layout();
        overlay.update();
        assertEquals("back in the Dock: outlines return", 2, overlay.cellRects().size());
    }

    @Test
    public void readingsCardChangesVisibleIndicators() {
        front = DockLayoutKind.HOME;
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        DockLayout home = DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, false,
            Arrays.asList(DockItem.button(DockButton.of(DockAct.key("a")), 0),
                DockItem.block(DockBlock.READINGS, 2, 2)))));
        store(shipped.with(DockLayoutKind.HOME, home));
        openAsStored();
        String readings = id(0, 0, 2);
        editMode.select(readings);
        ThingCard card = things.itemCard();
        View view = card.build(activity, thing(readings));
        card.shown(thing(readings));
        String memory = activity.getString(R.string.edit_mode_reading_memory);
        TextView chip = labelled(view, memory);
        assertNotNull("the Readings block's card offers each reading", chip);
        assertTrue(chip.isSelected());

        chip.performClick();
        assertFalse(BarReadingSwitches.listed(editMode.bar.shown, ReadingKind.RAM));
        assertTrue(BarReadingSwitches.listed(editMode.bar.shown, ReadingKind.CPU));
        card.refresh();
        assertFalse(labelled(view, memory).isSelected());

        // Undo is edit mode's: the reading comes back and the card shows it on again.
        editMode.session.undo();
        assertTrue(BarReadingSwitches.listed(editMode.bar.shown, ReadingKind.RAM));
        card.refresh();
        assertTrue(labelled(view, memory).isSelected());
        // A plain key's card has no readings.
        editMode.select(id(0, 0, 0));
        assertNull(labelled(view, memory));
    }

    @Test
    public void formOnTheDockCardPicksDockedOrFloating() {
        open();
        ThingCard section = things.dockSection();
        Thing dock = new Thing(ThingIds.DOCK, "dock", null, "Dock", () -> null);
        View view = section.build(activity, dock);
        section.shown(dock);
        String floating = activity.getString(R.string.appearance_form_floating);
        String docked = activity.getString(R.string.appearance_form_docked);
        assertNotNull(labelled(view, activity.getString(R.string.dock_things_form)));
        assertTrue(labelled(view, docked).isSelected());
        labelled(view, floating).performClick();
        assertEquals(EditSession.Keyed.DOCK_FLOATING, editMode.keyed.form);
        section.refresh();
        assertTrue(labelled(view, floating).isSelected());
        editMode.session.undo();
        assertEquals(EditSession.Keyed.DOCK_DOCKED, editMode.keyed.form);
        section.refresh();
        assertTrue(labelled(view, docked).isSelected());
    }

    /** The Status card's Position is where status stands: the Dock card has no Status row, and no keyboard glyph. */
    @Test
    public void theDockCardHasNoStatusRowAndNoKeyboardGlyph() {
        open();
        ThingCard section = things.dockSection();
        Thing dock = new Thing(ThingIds.DOCK, "dock", null, "Dock", () -> null);
        View view = section.build(activity, dock);
        section.shown(dock);
        assertNull(labelled(view, activity.getString(R.string.edit_mode_status)));
        assertNull(labelled(view, activity.getString(R.string.edit_mode_status_top)));
        assertNull(describedBy(view, activity.getString(R.string.dock_editor_show_typing)));
        assertNull(describedBy(view, activity.getString(R.string.dock_editor_show_down)));
        assertNotNull("the Add glyph stays", describedBy(view, activity.getString(R.string.dock_things_add)));
    }

    /**
     * The Dock card's head carries the grid glyph right after +, and it opens Arrange: the same
     * opener as the Layout tab's "Arrange items" row (the design: "Dock › the grid button beside +").
     */
    @Test
    public void theDockCardsHeadHasTheGridGlyphBesideAddThatOpensArrange() {
        open();
        int[] opened = {0};
        things.setArrangeOpener(() -> opened[0]++);
        ThingCard section = things.dockSection();
        Thing dock = new Thing(ThingIds.DOCK, "dock", null, "Dock", () -> null);
        View view = section.build(activity, dock);
        section.shown(dock);
        View add = describedBy(view, activity.getString(R.string.dock_things_add));
        View grid = describedBy(view, activity.getString(R.string.dock_board_arrange));
        assertNotNull("the head has a grid glyph", grid);
        assertTrue("the grid is a glyph", grid instanceof android.widget.ImageButton);
        ViewGroup line = (ViewGroup) add.getParent();
        assertSame("beside +", line, grid.getParent());
        assertEquals("+ then the grid, at the end", line.indexOfChild(add) + 1, line.indexOfChild(grid));
        assertEquals(line.getChildCount() - 1, line.indexOfChild(grid));
        grid.performClick();
        assertEquals(1, opened[0]);
    }

    /** Appearance (Opacity and Blur, Form, Reflection) and Layout (the grid, Reset, Copy) are the card's two tabs. */
    @Test
    public void theDockCardHasAppearanceAndLayoutTabs() {
        open();
        ThingCard section = things.dockSection();
        Thing dock = new Thing(ThingIds.DOCK, "dock", null, "Dock", () -> null);
        View view = section.build(activity, dock);
        section.shown(dock);
        TextView appearance = labelled(view, activity.getString(R.string.edit_mode_tab_appearance));
        TextView layout = labelled(view, activity.getString(R.string.edit_mode_tab_layout));
        assertNotNull(appearance);
        assertNotNull(layout);
        assertTrue("Appearance stands first", appearance.isSelected());
        assertTrue("Form is on Appearance", shownUnder(labelled(view, activity.getString(R.string.dock_things_form))));
        assertFalse("the grid is on the Layout tab", shownUnder(labelled(view,
            activity.getString(R.string.dock_editor_cells_across))));
        layout.performClick();
        assertTrue(layout.isSelected());
        assertEquals("the tab is edit mode's, kept for a rebuild", 1, editMode.tab);
        assertTrue("Cells across shows on Layout", shownUnder(labelled(view,
            activity.getString(R.string.dock_editor_cells_across))));
        assertFalse("Form leaves with Appearance", shownUnder(labelled(view,
            activity.getString(R.string.dock_things_form))));
    }

    /** Every setting of the Dock card's panels stands under a hairline of its own: Form and each Layout row. */
    @Test
    public void dockTabsSeparateEverySetting() {
        open();
        ThingCard section = things.dockSection();
        Thing dock = new Thing(ThingIds.DOCK, "dock", null, "Dock", () -> null);
        View view = section.build(activity, dock);
        section.shown(dock);
        TextView form = labelled(view, activity.getString(R.string.dock_things_form));
        assertNotNull(form);
        assertTrue("Form is a row of the panel, ruled from the one above",
            com.termux.app.surfaces.EditSurfaceLook.hasRule(form));
        ViewGroup layout = (ViewGroup) labelled(view,
            activity.getString(R.string.dock_editor_cells_across)).getParent().getParent();
        assertTrue("the Layout tab is one panel", com.termux.app.surfaces.EditSurfaceLook.isPanel(layout));
        int rows = 0;
        for (int i = 0; i < layout.getChildCount(); i++) {
            View row = layout.getChildAt(i);
            if (!(row instanceof android.widget.LinearLayout)
                || ((android.widget.LinearLayout) row).getOrientation() != android.widget.LinearLayout.HORIZONTAL) continue;
            rows++;
            assertTrue("Layout row " + i + " is separated", com.termux.app.surfaces.EditSurfaceLook.hasRule(row));
        }
        assertTrue("the grid's rows and the actions", rows >= 4);
    }

    private static boolean shownUnder(@Nullable View view) {
        if (view == null) return false;
        for (View at = view; at != null; ) {
            if (at.getVisibility() != View.VISIBLE) return false;
            at = at.getParent() instanceof View ? (View) at.getParent() : null;
        }
        return true;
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
        int cells = shipped.of(DockLayoutKind.TERMINAL).cells();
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
        for (int c = 0; c < row.cells.size(); c++) {
            if (row.itemAt(controller().page(), c) != null) continue;
            return new float[] {row.cells.get(c).centerX(), row.cells.get(c).centerY()};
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
            Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("a")), 0)),
            Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("x")), 0)));
        DockLayout turning = DockLayout.of(Collections.singletonList(new DockRow(pages, DockRow.Show.ALWAYS, false)));
        float[] at = overlayWithFreeCell(turning);
        assertEquals(2, controller().pageCount());
        assertEquals(0, controller().page());
        swipeOverlay(at[0], at[1], -300);
        assertEquals("the finger going left brings the next page", 1, controller().page());
        assertTrue("nothing selected", controller().selection().isEmpty());
        assertEquals("nothing moved", turning, DockLayoutStore.shared(activity).current().of(DockLayoutKind.TERMINAL));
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
            Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("a")), 0)),
            Collections.singletonList(DockItem.button(DockButton.of(DockAct.key("x")), 0)));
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

    @Test
    public void thePickingSheetSearchesAndWearsItsGlassOnlyWhileOpen() {
        open();
        String a = id(0, 0, 0);
        editMode.select(a);
        controller().pickFor(DockEditorController.Slot.TAP);
        layout();
        DockEditorSheet sheet = things.sheet();
        assertNotNull(sheet);
        assertEquals("in the editor layer", editorLayer, sheet.getParent());
        assertTrue("open, it wears the glass", worn.contains(sheet.card()));
        // A search that matches only an id still shows its chip.
        sheet.search().setText("mod:ctrl");
        layout();
        assertNotNull(first(sheet, com.google.android.material.chip.Chip.class));
        sheet.closeImmediate();
        assertFalse("closed, it lets go", worn.contains(sheet.card()));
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

    @Test
    public void theOverlayJoinsTheEditorLayerUnderEditModesViews() {
        open();
        DockEditorOverlay overlay = things.overlay();
        assertNotNull(overlay);
        assertEquals(editorLayer, overlay.getParent());
        assertEquals(0, editorLayer.indexOfChild(overlay));
    }

    // ------------------------------------------------------------------------------ stand-ins

    /** Edit mode's host as the activity's is, over the test's editor layer. */
    private final class EditHost implements com.termux.app.editmode.EditModeController.Host {
        private final com.termux.app.look.TerlLookStore looks = new StoredTerlLookStore(new MemoryLookStore());
        @NonNull @Override public android.content.Context context() { return activity; }
        @Nullable @Override public ViewGroup editorLayer() { return editorLayer; }
        @NonNull @Override public com.termux.app.look.TerlLookStore looks() { return looks; }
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
        @Override public void onWallpaperTap(@Nullable Runnable tap) { }
        @Nullable @Override public com.termux.app.editmode.LegibilityMeter.Reading legibility() { return null; }
        @Override public void onLeft() { }
    }

    /** The readings switched on, as the bar keeps them. */
    private static final class Bar implements EditSession.Bar {
        String shown = "cpu,ram,battery,weather,media";
        String place = "dock";
        @NonNull @Override public String statusPlace() { return place; }
        @Override public void setStatusPlace(@NonNull String value) { place = value; }
        @NonNull @Override public String readings() { return shown; }
        @Override public void setReadings(@NonNull String value) { shown = value; }
        @Override public boolean reading() { return true; }
        @Override public void setReading(boolean on) { }
        @NonNull @Override public String railSide() { return RAIL_RIGHT; }
        @Override public void setRailSide(@NonNull String side) { }
        @NonNull @Override public List<String> toolOptions(@NonNull String place) { return Collections.emptyList(); }
        @NonNull @Override public String tools(@NonNull String place) { return ""; }
        @Override public void setTools(@NonNull String place, @NonNull String tools) { }
    }

    /** The Dock's form, as the chrome's style keeps it. */
    private static final class Keyed implements EditSession.Keyed {
        String form = EditSession.Keyed.DOCK_DOCKED;
        @Nullable @Override public Object get(@NonNull String key) {
            return DOCK_FORM.equals(key) ? form : null;
        }
        @Override public void set(@NonNull String key, @NonNull Object value) {
            if (DOCK_FORM.equals(key)) form = (String) value;
        }
    }

    /** Edit mode's selection as the controller keeps it: ids no provider knows are left out. */
    private final class FakeEditMode implements DockThings.EditMode {
        final Selection selection = new Selection();
        final List<String> replacing = new ArrayList<>();
        final Bar bar = new Bar();
        final Keyed keyed = new Keyed();
        /** Edit mode's own session: a reading or the form is one step of it. */
        final EditSession session = EditSession.begin(new StoredTerlLookStore(new MemoryLookStore()),
            null, null, null, bar, keyed);

        @Nullable @Override public String readings() { return bar.readings(); }
        @Override public void setReadings(@NonNull String shown) { session.setBarReadings(shown); }
        @Nullable @Override public String statusPlace() { return bar.place; }
        @Override public void setStatusPlace(@NonNull String place) { session.setBarStatusPlace(place); }
        @Nullable @Override public String form() { return (String) keyed.get(EditSession.Keyed.DOCK_FORM); }
        @Override public void setForm(@NonNull String form) { session.setKeyedChoice(EditSession.Keyed.DOCK_FORM, form); }
        int tab;
        @Override public int dockTab() { return tab; }
        @Override public void setDockTab(int to) { tab = to; }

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

        @Override public void openAddReplacing(@NonNull String id) {
            replacing.add(id);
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

        /** The Dock's layout pass for what is asked and stored now, then the editor is told. */
        void land() {
            DockLayout layout = things.controller() == null ? DockLayoutStore.shared(activity).current().of(mKind)
                : things.controller().layouts().of(mKind);
            List<Row> rows = new ArrayList<>();
            int top = TOP;
            List<DockRow> all = layout.rows();
            for (int index = 0; index < all.size(); index++) {
                DockRow row = all.get(index);
                if (!row.shows(mTyping)) continue;
                int page = DockPages.rowPage(row, mPage);
                List<Box> cells = new ArrayList<>();
                for (int c = 0; c < layout.cells(); c++) {
                    cells.add(new Box(LEFT + c * CELL, top, LEFT + (c + 1) * CELL, top + ROW));
                }
                List<Item> items = new ArrayList<>();
                for (DockItem item : row.itemsOf(page)) {
                    Box span = new Box(LEFT + item.first() * CELL, top, LEFT + item.end() * CELL,
                        top + ROW * Math.max(1, mTallLines));
                    Box drawn = mTallLines < 2 ? span : new Box(span.left, span.top + (span.height() - ROW) / 2,
                        span.right, span.top + (span.height() + ROW) / 2);
                    items.add(new Item(DockEdit.Spot.of(index, page, item.first()), span, item.width(), 1, drawn, -1f));
                }
                rows.add(new Row(index, new Box(LEFT, top, LEFT + layout.cells() * CELL, top + ROW), page,
                    row.pageCount(), cells, items));
                top += ROW;
            }
            mGeometry = new Geometry(new Box(0, TOP, LEFT + layout.cells() * CELL, top + 28), rows);
            if (mListener != null) mListener.onGeometryChanged();
        }
    }

    // ------------------------------------------------------------------------------ the board's review fixes

    /** Terminal: a, b, _, c over a row of four free cells, so a key may reach one line down. */
    private void openTwoRows() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        List<DockItem> top = new ArrayList<>();
        top.add(DockItem.button(DockButton.of(DockAct.key("a")), 0));
        top.add(DockItem.button(DockButton.of(DockAct.key("b")), 1));
        top.add(DockItem.button(DockButton.of(DockAct.key("c")), 3));
        DockLayout layout = DockLayout.of(java.util.Arrays.asList(
            DockRow.of(DockRow.Show.ALWAYS, false, top),
            DockRow.of(DockRow.Show.ALWAYS, false, new ArrayList<>())));
        store(DockLayouts.linked(shipped.of(DockLayoutKind.HOME), layout));
        openAsStored();
    }

    /** A tall key drawn as a pill in the middle of its cells: a press on the drawn bracket resizes, at any board scale. */
    @Test
    public void arrangeTallKeyResizesFromVisibleBracket() {
        openTwoRows();
        things.arrange(true, null);
        stage.mTallLines = 4;
        String b = id(0, 0, 1);
        editMode.select(b);
        stage.land();
        DockEditorStage.Item item = things.controller().geometry().item(DockEdit.Spot.of(0, 0, 1));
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
            float y = at[1] + item.drawn.bottom - 2f;
            ThingProvider.Handle corner = things.handleAt(x, y, editMode.selection);
            assertNotNull("the drawn bracket resizes at scale " + scale, corner);
            assertEquals("corner", corner.handle);
        }
    }

    /** The Dock cannot draw the carried item: a block, a plain key and an app each stand as their face in the ink, on nothing. */
    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void arrangeCarryUsesItemFaceWhenCaptureFails() {
        DockLayouts shipped = DockLayoutStore.shared(activity).current();
        DockLayout layout = DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, false, Arrays.asList(
            DockItem.block(DockBlock.PINNED_APPS, 0, 3),
            DockItem.button(DockButton.of(DockAct.key("a")), 3),
            DockItem.button(DockButton.of(DockAct.app("com.example.none")), 4)))));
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
        assertEquals(2, widened.width());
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
        assertEquals(2, at(DockLayoutKind.TERMINAL, 1).width());
    }

    @Test
    public void carryReplacesBarWithBin() {
        open();
        List<String> heard = new ArrayList<>();
        android.graphics.RectF barRect = new android.graphics.RectF(0f, 0f, 1000f, 120f);
        things.arrange(true, new com.termux.app.editmode.DockBoard.Bin() {
            @Override public void onCarry(boolean carrying) { heard.add(carrying ? "bin" : "controls"); }
            @Nullable @Override public android.graphics.RectF binRect() { return new android.graphics.RectF(barRect); }
            @Override public void onBinHover(boolean over) { heard.add(over ? "over" : "off"); }
        });
        assertTrue(things.overlay().board());
        String b = id(0, 0, 1);
        // Carried and let go on the Dock: the controls come back.
        editMode.select(b);
        assertTrue(things.beginMove(thing(b), cellX(1), rowY()));
        things.endMove(true);
        assertEquals("[bin, controls]", heard.toString());
        heard.clear();
        // Carried onto the bar's bin: removed, and the controls come back.
        editMode.select(b);
        assertTrue(things.beginMove(thing(b), cellX(1), rowY()));
        DockEditorStage.Box bin = things.overlay().binBox();
        assertNotNull(bin);
        things.move(500f, 60f);
        assertTrue(things.overlay().overBin());
        things.endMove(false);
        assertNull("the bar's bin accepted the drop", at(DockLayoutKind.TERMINAL, 1));
        assertEquals("[bin, over, controls]", heard.toString());
        things.arrange(false, null);
        assertFalse(things.overlay().board());
        assertEquals(0f, things.overlay().getAlpha(), 0f);
    }

    @Test
    public void aCarriedKeyIsHandedToTheHostWhileItIsCarried() {
        open();
        List<android.graphics.RectF> ghosts = new ArrayList<>();
        things.arrange(true, new com.termux.app.editmode.DockBoard.Bin() {
            @Override public void onCarry(boolean carrying) { }
            @Nullable @Override public android.graphics.RectF binRect() { return new android.graphics.RectF(0f, 0f, 1000f, 120f); }
            @Override public void onBinHover(boolean over) { }
            @Override public void onGhost(@Nullable android.graphics.RectF screen, @NonNull String label, boolean refused) {
                ghosts.add(screen == null ? null : new android.graphics.RectF(screen));
            }
        });
        String b = id(0, 0, 1);
        editMode.select(b);
        assertTrue(things.beginMove(thing(b), cellX(1), rowY()));
        things.move(cellX(2), rowY());
        assertFalse(ghosts.isEmpty());
        assertNotNull("the ghost is told to the host while carrying", ghosts.get(ghosts.size() - 1));
        things.endMove(true);
        assertNull("let go: none", ghosts.get(ghosts.size() - 1));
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
    @Test
    public void aTappedFreeCellOnTheBoardIsWhereTheShelfsNextTileLands() {
        open();
        things.arrange(true, null);
        DockEditorOverlay overlay = things.overlay();
        assertNotNull(overlay);
        things.drawBoard(1f, 0f, 0f, 0f, 300f);
        editMode.select(id(0, 0, 0));
        overlay.update();
        int[] at = new int[2];
        overlay.getLocationOnScreen(at);
        // Cell 6 is free; the first free cell is 2.
        tap(overlay, cellX(6) - at[0], rowY() - at[1] + 300f);
        android.graphics.RectF mark = overlay.aimMark();
        assertNotNull("the tapped cell wears the drop outline", mark);
        assertEquals("on the tapped cell", cellX(6) - at[0], mark.centerX(), 1f);
        // Arrange ending lets the mark go; tapping again brings it back.
        things.arrange(false, null);
        assertNull("no mark once Arrange ends", controller().addAim());
        things.arrange(true, null);
        things.drawBoard(1f, 0f, 0f, 0f, 300f);
        tap(overlay, cellX(6) - at[0], rowY() - at[1] + 300f);
        AddItem tab = new AddItem(AddItem.KIND_DOCK, "key:tab", "Tab", DockButton.of(DockAct.key("tab")));
        String placed = things.place(tab, null);
        assertEquals("the tile lands at the tapped cell", id(0, 0, 6), placed);
        assertNull("the mark goes once the tile landed", overlay.aimMark());
        // Selecting something else drops an aim.
        tap(overlay, cellX(8) - at[0], rowY() - at[1] + 300f);
        assertNotNull(overlay.aimMark());
        editMode.select(id(0, 0, 0));
        assertNull("a selection drops the mark", overlay.aimMark());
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

    /**
     * Arrange: the board has no row numbers. A tap on a free cell aims the shelf there and selects
     * that cell's row, so the strip shows the row's settings; the aim stays for the next tile.
     */
    @Test
    public void aFreeCellTapOnTheBoardSelectsItsRowAndKeepsTheAim() {
        open();
        things.arrange(true, null);
        DockEditorOverlay overlay = things.overlay();
        assertNotNull(overlay);
        things.drawBoard(1f, 0f, 0f, 0f, 300f);
        overlay.update();
        int[] at = new int[2];
        overlay.getLocationOnScreen(at);
        // Cell 6 of row 0 is free.
        tap(overlay, cellX(6) - at[0], rowY() - at[1] + 300f);
        assertEquals("the tapped cell's row is selected", 0, controller().selection().row);
        assertNotNull("the aim stays", controller().addAim());
        assertEquals(6, controller().addAim().first);
        Thing item = things.hitTest(cellX(0) - CELL / 2f + 2f, rowY());
        assertNotNull("the left edge of cell 0 is the item's", item);
        assertEquals(id(0, 0, 0), item.id);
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
}
