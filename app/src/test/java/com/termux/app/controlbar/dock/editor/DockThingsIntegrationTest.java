package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.DockPages;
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
import com.termux.app.journal.EditJournal;
import com.termux.app.things.AddItem;
import com.termux.app.things.Selection;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingProvider;
import com.termux.app.window.WindowLayer;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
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
    private FrameLayout editorLayer;
    private DockThings things;
    private final FakeStage stage = new FakeStage();
    private final FakeEditMode editMode = new FakeEditMode();
    private DockLayoutKind front = DockLayoutKind.TERMINAL;

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        FrameLayout root = new FrameLayout(activity);
        editorLayer = new FrameLayout(activity);
        editorLayer.setId(WindowLayer.EDITOR.hostId());
        root.addView(editorLayer);
        activity.setContentView(root);
        things = new DockThings(this::host, editMode);
    }

    @Nullable
    private LauncherDockEditorHost host() {
        return new LauncherDockEditorHost(activity, stage, () -> front, () -> false, () -> { }, () -> true,
            () -> false, () -> false, job -> false, () -> 0xFFFFFFFF, null);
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
        things.attach(new EditJournal());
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

    /** Edit mode's selection as the controller keeps it: ids no provider knows are left out. */
    private final class FakeEditMode implements DockThings.EditMode {
        final Selection selection = new Selection();
        final List<String> replacing = new ArrayList<>();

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
                    items.add(new Item(DockEdit.Spot.of(index, page, item.first()),
                        new Box(LEFT + item.first() * CELL, top, LEFT + item.end() * CELL, top + ROW), item.width()));
                }
                rows.add(new Row(index, new Box(LEFT, top, LEFT + layout.cells() * CELL, top + ROW), page,
                    row.pageCount(), cells, items));
                top += ROW;
            }
            mGeometry = new Geometry(new Box(0, TOP, LEFT + layout.cells() * CELL, top + 28), rows);
            if (mListener != null) mListener.onGeometryChanged();
        }
    }
}
