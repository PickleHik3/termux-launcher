package com.termux.app.controlbar.dock.editor;

import android.app.Application;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.DockPages;
import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutExport;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockLayoutStore;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.editmode.EditModeController;
import com.termux.app.editmode.EditSession;
import com.termux.app.editmode.SweepBase;
import com.termux.app.editmode.WidgetEditBar;
import com.termux.app.things.ThingIds;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The control sweep over the Dock's cards with the Dock editor wired in as the activity wires it: the
 * Dock card's own section (Cells across, Row height, Form, link and keyboard glyphs, Reset), a
 * button's card (Tap, Swipe up, Label), a row's card, a block's card. Dock layouts are part of the
 * state map; the Dock stands in front on Home, or on a Workspace page (Terminal, Linux apps).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w360dp-h740dp")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class DockCardsSweepTest extends SweepBase {

    /** One cell of the shipped ten-cell grid, in units. */
    private static final int C = com.termux.app.controlbar.dock.DockLayout.UNITS / 10;

    private static final int CELL = 40;
    /** The line across, px: the stage draws ten cells of {@link #CELL}. */
    private static final int WIDTH_PX = 10 * CELL;
    private static final int ROW = 48;
    private static final int LEFT = 80;
    private static final int TOP = 400;

    /** The Dock's stand-in: the layout of the rig's front page; its geometry lands when {@link #land} says. */
    private final class Stage implements DockEditorStage {
        @Nullable private Listener mListener;
        @NonNull private Geometry mGeometry = Geometry.EMPTY;
        @NonNull private DockLayoutKind mKind = DockLayoutKind.HOME;
        private boolean mTyping;
        private int mPage;
        private DockThings things;

        @Override public void show(@NonNull DockLayoutKind kind, boolean typing, int page) {
            mKind = kind;
            mTyping = typing;
            mPage = page;
        }
        @Override public void clear() { mGeometry = Geometry.EMPTY; }
        @NonNull @Override public Geometry geometry() { return mGeometry; }
        @Override public void setListener(@Nullable Listener listener) { mListener = listener; }
        @Nullable private Runnable mFrontListener;
        @Override public void setFrontListener(@Nullable Runnable listener) { mFrontListener = listener; }

        /** The page in front changed (a swipe): edit mode edits the Dock of the new one. */
        void frontChanged() {
            if (mFrontListener != null) mFrontListener.run();
        }

        void land(@NonNull android.app.Activity activity) {
            DockEditorController controller = things.controller();
            DockLayout layout = controller == null ? DockLayoutStore.shared(activity).current().of(mKind)
                : controller.layouts().of(mKind);
            List<Row> rows = new ArrayList<>();
            int top = TOP;
            List<DockRow> all = layout.rows();
            for (int index = 0; index < all.size(); index++) {
                DockRow row = all.get(index);
                if (!row.shows(mTyping)) continue;
                int page = DockPages.rowPage(row, mPage);
                List<Item> items = new ArrayList<>();
                for (DockItem item : row.itemsOf(page)) {
                    items.add(new Item(DockEdit.Spot.of(index, page, item.first()),
                        new Box(px(item.first()), top, px(item.end()), top + ROW), item.width()));
                }
                rows.add(new Row(index, new Box(LEFT, top, LEFT + WIDTH_PX, top + ROW), page,
                    row.pageCount(), items));
                top += ROW;
            }
            mGeometry = new Geometry(new Box(0, TOP, LEFT + WIDTH_PX, top + 28), rows);
            if (mListener != null) mListener.onGeometryChanged();
        }
    }

    /** A rig with the Dock editor registered; Home shows the Home layout, Workspace 1 Terminal, 2 Linux apps. */
    private final class DockRig extends Rig {
        final Stage stage = new Stage();
        DockThings things;
        DockLayoutKind kind;

        DockRig(int front) {
            super(front);
            this.front = front;
            kind = front == 0 ? DockLayoutKind.HOME : front == 1 ? DockLayoutKind.TERMINAL : DockLayoutKind.LINUX_APPS;
            DockLayoutStore.shared(activity).resetAll();
            store(testLayout());
            wire();
        }

        /** The Dock's provider, made and registered as the activity does for each window. */
        private void wire() {
            things = new DockThings(() -> new LauncherDockEditorHost(activity, stage, () -> kind, () -> false,
                () -> true, () -> false, () -> false, job -> false, () -> 0xFFFFFFFF),
                new DockThings.EditMode() {
                    @Override public void selectThings(@NonNull List<String> ids) { controller.selectThings(ids); }
                    @Nullable @Override public android.view.View lookRows() { return controller.dockLookRows(); }
                });
            stage.things = things;
            controller.registerProvider(things);
            controller.registerCard(DockThings.KIND_ITEM, things.itemCard());
            controller.registerCard(DockThings.KIND_ROW, things.rowCard());
            controller.setDockSection(things.dockSection());
            controller.setAddSheet((selected, replacing) -> opened.add("addSheet replacing=" + replacing));
        }

        @Override protected void rebuilt() {
            wire();
        }

        /** Swipes to place {@code to} (0 Home, 1 Terminal, 2 Linux apps) while edit mode stays open. */
        void goTo(int to) {
            front = to;
            kind = to == 0 ? DockLayoutKind.HOME : to == 1 ? DockLayoutKind.TERMINAL : DockLayoutKind.LINUX_APPS;
            stage.frontChanged();
            idle();
            stage.land(activity);
            idle();
        }

        /** Stores {@code layout} for every page before the Dock editor opens. */
        void store(@NonNull DockLayout layout) {
            DockLayoutStore.shared(activity).update(DockLayouts.linked(layout, layout));
        }

        @Override public void open(@NonNull String token) {
            controller.openOn(token.startsWith("item-") ? null : token.equals("dock-card") ? ThingIds.DOCK : token);
            idle();
            stage.land(activity);
            if (token.startsWith("item-")) {
                String id = idFor(token);
                if (id == null) throw new AssertionError("no " + token + " in " + kind);
                controller.select(id);
                idle();
                stage.land(activity);
            }
            idle();
        }

        @Nullable
        private String idFor(@NonNull String token) {
            DockLayout layout = DockLayoutStore.shared(activity).current().of(kind);
            if (token.equals("item-row")) return DockThings.rowId(0);
            List<DockRow> rows = layout.rows();
            for (int r = 0; r < rows.size(); r++) {
                for (DockItem item : rows.get(r).itemsOf(0)) {
                    boolean wantBlock = token.equals("item-block");
                    if (item.isBlock() == wantBlock && (!wantBlock || r == 1)) return DockThings.itemId(DockEdit.Spot.of(r, 0, item.first()));
                }
            }
            return null;
        }

        @Override protected void extraSnapshot(@NonNull Map<String, String> m) {
            DockEditorController editor = things.controller();
            com.termux.app.controlbar.dock.DockLayouts layouts = editor == null
                ? DockLayoutStore.shared(activity).current() : editor.layouts();
            for (DockLayoutKind each : DockLayoutKind.values()) {
                m.put("dock.layout." + each, DockLayoutExport.lines(layouts, each));
            }
            android.content.ClipboardManager clipboard = (android.content.ClipboardManager)
                activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            android.content.ClipData clip = clipboard == null ? null : clipboard.getPrimaryClip();
            // Every button definition the store holds, the spare ones too: a stray one is a stored change.
            m.put("dock.buttons", String.valueOf(DockLayoutStore.shared(activity).current().buttons()));
            m.put("ui.clipboard", clip == null || clip.getItemCount() == 0 ? "-" : String.valueOf(clip.getItemAt(0).getText()));
            m.put("ui.dock.card", editor == null ? "-" : String.valueOf(editor.card()));
            m.put("ui.dock.notices", String.valueOf(things.noticesSaid()));
            m.put("ui.dock.sheet", editor == null ? "-" : String.valueOf(editor.sheetOpen()));
            m.put("ui.dock.picking", editor == null ? "-" : String.valueOf(editor.picking()));
            m.put("ui.dock.typing", editor == null ? "-" : String.valueOf(editor.typing()));
            m.put("ui.dock.selection", editor == null ? "-" : String.valueOf(editor.selection().single()));
        }
    }

    /** Terminal and Home alike: a, b at cells 0 and 1, free cell 2, c at cell 3, and a Readings block row below. */
    static DockLayout testLayout() {
        return DockLayout.of(java.util.Arrays.asList(
            DockRow.of(DockRow.Show.ALWAYS, false, java.util.Arrays.asList(
                DockItem.button(DockButton.of(DockAct.key("a")), 0, C),
                DockItem.button(DockButton.of(DockAct.key("b")), C, C),
                DockItem.button(DockButton.of(DockAct.key("c")), 3 * C, C))),
            DockRow.of(DockRow.Show.ALWAYS, false, java.util.Arrays.asList(
                DockItem.block(com.termux.app.controlbar.dock.DockBlock.CPU, 0, 2 * C),
                DockItem.button(DockButton.of(DockAct.key("d")), 4 * C, C)))));
    }

    @Override protected Rig newRig(int front) {
        return new DockRig(front);
    }

    @Test public void dockCardOnHome() { card("Dock (Home page)", "dock-card", 0); }

    @Test public void dockCardOnTerminalPage() { card("WS: Dock (Terminal page)", "dock-card", 1); }

    @Test public void dockCardOnLinuxAppsPage() { card("WS: Dock (Linux apps page)", "dock-card", 2); }

    @Test public void dockButtonCard() { card("WS: Dock button card", "item-button", 1); }

    @Test public void dockRowCard() { card("WS: Dock row card", "item-row", 1); }

    @Test public void dockBlockCard() { card("WS: Dock block card", "item-block", 1); }

    @Test public void dockButtonCardOnHome() { card("Dock button card (Home page)", "item-button", 0); }

    /**
     * The head reads Home | Terminal | Display: with a terminal in front a tap on Display edits
     * Display's own layout (Linux apps, either Display) and shows its link; Terminal goes back (12-14).
     */
    @Test public void theHeadsDisplayEditsDisplaysLayoutWithATerminalInFront() {
        DockRig rig = new DockRig(1);
        rig.controller.openDockLayout();
        rig.idle();
        rig.stage.land(rig.activity);
        rig.idle();
        DockEditorController editor = rig.things.controller();
        org.junit.Assert.assertNotNull(editor);
        editor.tapLink();
        rig.idle();
        org.junit.Assert.assertFalse("split, Display wears a layout of its own", editor.linked());
        org.junit.Assert.assertEquals(DockLayoutKind.TERMINAL, editor.kind());
        org.junit.Assert.assertNull("no keyboard button in the head",
            withText(rig.layer, rig.activity.getString(com.termux.R.string.edit_mode_preview_keyboard)));

        android.view.ViewGroup head = switchRow(rig.layer, rig.activity.getString(com.termux.R.string.dock_board_home),
            rig.activity.getString(com.termux.R.string.dock_board_terminal),
            rig.activity.getString(com.termux.R.string.dock_board_display));
        org.junit.Assert.assertNotNull("the head reads Home | Terminal | Display", head);
        head.getChildAt(2).performClick();
        rig.idle();
        org.junit.Assert.assertEquals(DockLayoutKind.LINUX_APPS, editor.kind());
        org.junit.Assert.assertEquals(com.termux.app.editmode.DockBoard.LINK_OFF, rig.things.linkState());

        head.getChildAt(1).performClick();
        rig.idle();
        org.junit.Assert.assertEquals(DockLayoutKind.TERMINAL, editor.kind());
        org.junit.Assert.assertEquals(com.termux.app.editmode.DockBoard.LINK_NONE, rig.things.linkState());
        rig.controller.leave();
    }

    // ------------------------------------------------------------------------------ gestures on the live Dock

    private void gesture(@NonNull String section, @NonNull String name, @NonNull String result, boolean ok) {
        TABLE.add(new String[] {section, name, "gesture", result, "-", "-", ok ? "ok" : "RED"});
        if (!ok) {
            String line = section + " / " + name + ": " + result;
            RED.add(line);
            collector.addError(new AssertionError(line));
        }
    }

    private interface Scenario {
        void run(DockRig rig) throws Exception;
    }

    private void scenario(@NonNull String section, @NonNull String name, int front, @NonNull Scenario scenario) {
        DockRig rig = (DockRig) newRig(front);
        try {
            rig.open("dock-card");
            scenario.run(rig);
        } catch (Throwable e) {
            gesture(section, name, "NOT HOSTED here: " + e, false);
        }
    }

    @Nullable
    private static DockItem itemAt(@NonNull DockRig rig, int row, int first) {
        for (DockItem item : rig.things.controller().layout().rows().get(row).itemsOf(0)) {
            if (item.first() == first) return item;
        }
        return null;
    }

    /** Where unit edge {@code unit} stands, px. */
    private static int px(int unit) {
        return LEFT + (int) ((long) unit * WIDTH_PX / DockLayout.UNITS);
    }

    private static float cx(@NonNull DockEditorStage.Box box) { return box.centerX(); }

    @NonNull
    private static DockEditorStage.Box cell(@NonNull DockRig rig, int row, int cell) {
        DockEditorStage.Row stageRow = rig.stage.geometry().row(row);
        int unit = DockLayout.UNITS / 10;
        return new DockEditorStage.Box(Math.round(stageRow.xOf(cell * unit)), stageRow.bounds.top,
            Math.round(stageRow.xOf((cell + 1) * unit)), stageRow.bounds.bottom);
    }

    private static void sendTo(@NonNull android.view.View view, int action, float x, float y) {
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent event = android.view.MotionEvent.obtain(now, now, action, x, y, 0);
        view.dispatchTouchEvent(event);
        event.recycle();
    }

    @Test public void gestureSelectMoveResize() {
        String section = "WS: Dock gestures (Terminal page)";
        scenario(section, "select a key (tap)", 1, rig -> {
            DockEditorStage.Box box = cell(rig, 0, 1);
            com.termux.app.things.Thing hit = rig.things.hitTest(cx(box), box.centerY());
            boolean ok = hit != null && hit.id.equals(DockThings.itemId(DockEdit.Spot.of(0, 0, C)));
            if (ok) {
                rig.controller.select(hit.id);
                rig.idle();
            }
            gesture(section, "select a key (tap)", "hit " + (hit == null ? null : hit.id) + ", selected "
                + rig.controller.selectedThing(), ok && hit.id.equals(rig.controller.selectedThing()));
        });
        scenario(section, "move a key to a free cell (drag)", 1, rig -> {
            Map<String, String> s0 = rig.snapshot();
            DockEditorStage.Box from = cell(rig, 0, 1);
            DockEditorStage.Box to = cell(rig, 0, 2);
            com.termux.app.things.Thing thing = rig.things.hitTest(cx(from), from.centerY());
            if (thing == null) throw new AssertionError("no thing at b");
            if (!rig.things.beginMove(thing, cx(from), from.centerY())) throw new AssertionError("beginMove refused");
            rig.things.move(cx(to), to.centerY());
            rig.things.endMove(false);
            rig.stage.land(rig.activity);
            rig.idle();
            DockItem moved = itemAt(rig, 0, 2 * C);
            boolean ok = moved != null && itemAt(rig, 0, C) == null
                && moved.button().equals(DockButton.of(DockAct.key("b")));
            Map<String, String> s1 = rig.snapshot();
            int undos = undoTo(rig, s0);
            gesture(section, "move a key to a free cell (drag)", "b now at cell 2: " + ok + " ("
                + describe(diff(s0, s1)).substring(0, Math.min(120, describe(diff(s0, s1)).length()))
                + "); Undo restored in " + undos, ok && undos >= 0);
        });
        scenario(section, "grow a key by its corner (drag)", 1, rig -> {
            Map<String, String> s0 = rig.snapshot();
            rig.controller.select(DockThings.itemId(DockEdit.Spot.of(0, 0, 3 * C)));
            rig.idle();
            rig.stage.land(rig.activity);
            DockEditorStage.Box c = cell(rig, 0, 3);
            DockEditorStage.Box next = cell(rig, 0, 4);
            // The board resizes by its bottom corner alone.
            float x = c.right - 2;
            float y = c.bottom - 2;
            com.termux.app.things.ThingProvider.Handle handle = rig.things.handleAt(x, y, rig.controller.selection());
            if (handle == null) throw new AssertionError("no handle at the key's corner");
            if (!rig.things.beginSize(handle, x, y)) throw new AssertionError("beginSize refused");
            rig.things.size(c.right + 4, y);
            rig.things.size(next.centerX(), y);
            rig.things.size(next.centerX() + 2, y);
            rig.things.endSize(false);
            rig.stage.land(rig.activity);
            DockItem grown = itemAt(rig, 0, 3 * C);
            boolean ok = grown != null && grown.width() > C;
            int undos = undoTo(rig, s0);
            gesture(section, "grow a key by its corner (drag)", "c width " + (grown == null ? null : grown.width())
                + "; Undo restored in " + undos, ok && undos >= 0);
        });
        scenario(section, "move a row by its handle (drag)", 1, rig -> {
            Map<String, String> s0 = rig.snapshot();
            DockEditorStage.Row row0 = rig.stage.geometry().row(0);
            float x = row0.bounds.left - 10;
            com.termux.app.things.Thing hit = rig.things.hitTest(x, row0.bounds.centerY());
            if (hit == null || !hit.id.equals(DockThings.rowId(0))) {
                throw new AssertionError("no row handle thing at " + x + ": " + (hit == null ? null : hit.id));
            }
            if (!rig.things.beginMove(hit, x, row0.bounds.centerY())) throw new AssertionError("beginMove refused");
            rig.things.move(x, row0.bounds.centerY() + ROW + 8);
            rig.things.endMove(false);
            rig.stage.land(rig.activity);
            boolean ok = rig.things.controller().layout().rows().get(1).itemsOf(0).get(0).button() != null
                && itemAt(rig, 1, 0) != null && !itemAt(rig, 1, 0).isBlock();
            int undos = undoTo(rig, s0);
            gesture(section, "move a row by its handle (drag)", "row 0 now second: " + ok + "; Undo restored in "
                + undos, ok && undos >= 0);
        });
        scenario(section, "add a page to a row, turn to it (controller)", 1, rig -> {
            Map<String, String> s0 = rig.snapshot();
            rig.controller.select(DockThings.rowId(0));
            rig.idle();
            int before = rig.things.controller().pageCount();
            rig.things.controller().addPageToRow();
            int mid = rig.things.controller().pageCount();
            rig.things.controller().turnTo(1);
            int page = rig.things.controller().page();
            int undos = undoTo(rig, s0);
            gesture(section, "add a page to a row, turn to it (controller)", "pages " + before + " -> " + mid
                + ", page now " + page + "; Undo restored in " + undos, mid == before + 1 && page == 1 && undos >= 0);
        });
        scenario(section, "link glyph and keyboard glyph (controller)", 1, rig -> {
            boolean typing = rig.things.controller().typing();
            rig.things.controller().toggleTyping();
            boolean flipped = rig.things.controller().typing() != typing;
            gesture(section, "keyboard glyph (toggle typing preview)", "typing " + typing + " -> "
                + rig.things.controller().typing(), flipped);
        });
    }

    // ------------------------------------------------------------------------------ Revert and the label

    /** Drags the key at cell 1 of row 0 to the free cell 2. */
    private static void dragKey(@NonNull DockRig rig) {
        DockEditorStage.Box from = cell(rig, 0, 1);
        DockEditorStage.Box to = cell(rig, 0, 2);
        com.termux.app.things.Thing thing = rig.things.hitTest(cx(from), from.centerY());
        if (thing == null) throw new AssertionError("no thing at b");
        if (!rig.things.beginMove(thing, cx(from), from.centerY())) throw new AssertionError("beginMove refused");
        rig.things.move(cx(to), to.centerY());
        rig.things.endMove(false);
        rig.stage.land(rig.activity);
        rig.idle();
    }

    /** The card's Label field, or null when no card holds one. */
    @Nullable
    private static android.widget.EditText labelField(@NonNull android.view.View view) {
        if (view instanceof android.widget.EditText && view.isAttachedToWindow() && view.isShown()) return (android.widget.EditText) view;
        if (!(view instanceof android.view.ViewGroup)) return null;
        android.view.ViewGroup group = (android.view.ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            android.widget.EditText found = labelField(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    /** Selects the key at cell 0 of row 0 and makes its tap Tab, as the Tap chooser does. */
    private static void keyToTab(@NonNull DockRig rig) {
        DockEdit.Spot spot = DockEdit.Spot.of(0, 0, 0);
        rig.controller.select(DockThings.itemId(spot));
        rig.idle();
        rig.stage.land(rig.activity);
        if (!rig.things.controller().replace(spot, DockButton.of(DockAct.key("tab")), null)) {
            throw new AssertionError("replace refused");
        }
        rig.idle();
        rig.stage.land(rig.activity);
        rig.idle();
    }

    /** Types {@code text} into the card's Label field one character at a time, as the keyboard does. */
    @NonNull
    private static android.widget.EditText typeLabel(@NonNull DockRig rig, @NonNull String text) {
        // In Arrange the selected key is a strip until a tap on it opens its form.
        if (rig.things.arranging() && !rig.things.itemFormOpen()) {
            rig.things.toggleItemFormForTest();
            rig.idle();
        }
        android.widget.EditText field = labelField(rig.layer);
        if (field == null) throw new AssertionError("no Label field on the key's card");
        field.requestFocus();
        for (int i = 0; i < text.length(); i++) {
            field.getText().append(text.charAt(i));
            rig.idle();
        }
        return field;
    }

    /** A new row, a drag, a key's tap and label: the edits of the developer's visit. */
    private static void dockEdits(@NonNull DockRig rig) {
        rig.things.controller().addRow();
        rig.idle();
        rig.stage.land(rig.activity);
        dragKey(rig);
        keyToTab(rig);
        typeLabel(rig, "Jump");
        rig.idle();
    }

    /** Every edit of a visit on one page, then Revert: the Dock is back as the visit found it. */
    @Test public void revertOnePage() {
        String section = "Dock: Revert";
        String name = "New row, drag, Tap, Label, then Revert";
        scenario(section, name, 0, rig -> {
            Map<String, String> s0 = rig.snapshot();
            dockEdits(rig);
            Map<String, String[]> left = revertTo(rig, s0);
            gesture(section, name, left.isEmpty() ? "restored" : "NOT restored: " + describe(left), left.isEmpty());
        });
    }

    /** The developer's visit: Dock edits on Home, then Workspace 1 in front and more there, then Revert. */
    @Test public void revertAcrossPageChange() {
        String section = "Dock: Revert";
        String name = "Home edits, swipe to Workspace 1, Terminal edits, then Revert";
        scenario(section, name, 0, rig -> {
            Map<String, String> s0 = rig.snapshot();
            dockEdits(rig);
            rig.goTo(1);
            if (rig.things.controller().kind() != DockLayoutKind.TERMINAL) {
                throw new AssertionError("the Dock editor did not follow the page in front: "
                    + rig.things.controller().kind());
            }
            rig.things.controller().tapLink();
            rig.idle();
            rig.things.controller().addRow();
            rig.idle();
            Map<String, String[]> left = revertTo(rig, s0);
            gesture(section, name, left.isEmpty() ? "restored" : "NOT restored: " + describe(left), left.isEmpty());
        });
    }

    /**
     * The Label typed a letter at a time is one step: no definition is left for each prefix, Undo
     * takes the label and then the tap back, the card shows what Undo restored, and the field's late
     * commit (the card going away) does not put the label back.
     */
    @Test public void labelTypedThenUndo() {
        String section = "Dock: Label";
        scenario(section, "Tap to Tab, Label typed, two Undos", 1, rig -> {
            Map<String, String> s0 = rig.snapshot();
            keyToTab(rig);
            android.widget.EditText field = typeLabel(rig, "Jump");
            java.util.Set<String> names = DockLayoutStore.shared(rig.activity).current().buttons().keySet();
            boolean oneName = names.size() == 1 && names.contains("jump");
            gesture(section, "Label typed a letter at a time leaves one definition", "buttons " + names, oneName);
            WidgetEditBar bar = stripOf(rig);
            for (int i = 0; i < 2 && bar != null; i++) {
                rig.idle();
                bar.undoButton().performClick();
                rig.idle();
            }
            Map<String, String[]> left = diff(s0, rig.snapshot());
            gesture(section, "two Undos restore the key", left.isEmpty() ? "restored" : "NOT restored: "
                + describe(left), left.isEmpty());
            android.widget.EditText shown = labelField(rig.layer);
            String text = shown == null ? null : shown.getText().toString();
            gesture(section, "the card shows the restored label", "field "
                + (shown == null ? "gone" : "'" + text + "'"), shown == null || text.isEmpty());
            // The card the label was typed on goes (Done, or a rebuild): its field loses focus and commits.
            android.view.View.OnFocusChangeListener late = field.getOnFocusChangeListener();
            if (late != null) late.onFocusChange(field, false);
            rig.idle();
            Map<String, String[]> after = diff(s0, rig.snapshot());
            gesture(section, "the typed card's late commit after Undo changes nothing", after.isEmpty() ? "nothing"
                : describe(after), after.isEmpty());
        });
    }

    /**
     * A setting the shipped layouts follow changes mid-visit (a tool or the Drawer, from another
     * card): the layouts not stored are derived again. Revert still puts the Dock edited in this
     * visit back as the visit found it; the derived change stays, as a setting changed from outside does.
     */
    @Test public void revertAfterShippedLayoutsFollowASetting() {
        String section = "Dock: Revert";
        String name = "Home edits, a followed setting changes, then Revert";
        DockRig rig = new DockRig(0);
        try {
            // Only Home is the user's own: Terminal and Linux apps follow the settings, as on a phone.
            DockLayoutStore store = DockLayoutStore.shared(rig.activity);
            DockLayouts shipped = store.shipped();
            store.update(new DockLayouts(testLayout(), shipped.of(DockLayoutKind.TERMINAL), shipped.ownLinuxApps(),
                shipped.buttons()));
            rig.open("dock-card");
            Map<String, String> s0 = rig.snapshot();
            dockEdits(rig);
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences =
                com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(rig.activity, false);
            if (preferences == null) throw new AssertionError("no preferences");
            DockLayout terminalBefore = store.current().of(DockLayoutKind.TERMINAL);
            // Status moves from the top into the Dock: a Workspace's derived layout gains its status row.
            preferences.setTrmxBarStatusPlace(com.termux.app.controlbar.StatusPlacement.DOCK,
                com.termux.app.controlbar.StatusPlacement.TOP);
            rig.idle();
            if (store.current().of(DockLayoutKind.TERMINAL).equals(terminalBefore)) {
                throw new AssertionError("the status place setting did not derive Terminal's layout again");
            }
            // The next Dock step meets the store changed under it.
            rig.things.controller().addRow();
            rig.idle();
            Map<String, String[]> left = revertTo(rig, s0);
            left.keySet().removeIf(key -> !key.equals("dock.layout.HOME") && !key.equals("dock.buttons"));
            gesture(section, name, left.isEmpty() ? "restored" : "NOT restored: " + describe(left), left.isEmpty());
        } catch (Throwable e) {
            gesture(section, name, "NOT HOSTED here: " + e, false);
        }
    }

    /**
     * A visit's Dock edits, a look and the Theme, then the window is rebuilt (the theme change
     * recreates it): Undo, one press per change, and Revert still reach everything back to how the
     * visit found it, the Dock included (round 3: the counter dropped to 2 and the Dock was lost).
     */
    @Test public void undoAndRevertReachAcrossARebuild() {
        String section = "Dock: rebuild";
        for (boolean revert : new boolean[] {false, true}) {
            String name = "Dock edits, a look, Theme Dark, rebuild, then " + (revert ? "Revert" : "Undo each");
            scenario(section, name, 0, rig -> {
                Map<String, String> s0 = rig.snapshot();
                dockEdits(rig);
                rig.controller.setKeyedChoice(EditSession.Keyed.TITLE_BAR, "bottom");
                rig.idle();
                themeChip(rig, "Dark").performClick();
                rig.idle();
                if (!"true".equals(rig.snapshot().get("wallpaper.theme"))) throw new AssertionError("Dark not worn");
                // The new row, the drag, the Tap, the Label, the look, the Theme.
                int steps = 6;
                rig.rebuild();
                rig.stage.land(rig.activity);
                rig.idle();
                WidgetEditBar bar = stripOf(rig);
                if (bar == null) throw new AssertionError("no strip after the rebuild");
                if (revert) {
                    Map<String, String[]> left = revertTo(rig, s0);
                    gesture(section, name, left.isEmpty() ? "restored" : "NOT restored: " + describe(left),
                        left.isEmpty());
                    // One Revert ends the visit's history: nothing counted, nothing to Undo.
                    gesture(section, "Revert after the rebuild leaves the counter at 0",
                        "badge '" + bar.doneBadge() + "', undo " + bar.canUndo(),
                        bar.doneBadge().length() == 0 && !bar.canUndo());
                    return;
                }
                int clicks = 0;
                Map<String, String> before = rig.snapshot();
                bar.undoButton().performClick();
                rig.idle();
                clicks++;
                Map<String, String[]> first = diff(before, rig.snapshot());
                gesture(section, "the first Undo after the rebuild takes the Theme back, alone", describe(first),
                    first.size() == 1 && first.containsKey("wallpaper.theme"));
                while (clicks < 20 && !diff(s0, rig.snapshot()).isEmpty() && bar.canUndo()) {
                    bar.undoButton().performClick();
                    rig.idle();
                    clicks++;
                }
                Map<String, String[]> left = diff(s0, rig.snapshot());
                gesture(section, name, (left.isEmpty() ? "restored" : "NOT restored: " + describe(left))
                    + " in " + clicks + " Undos", left.isEmpty() && clicks == steps);
            });
        }
    }

    /** The Theme chip named {@code label}, on the Global card's Colour tab (built with the card, its tab hidden). */
    @NonNull
    private static android.view.View themeChip(@NonNull DockRig rig, @NonNull String label) {
        android.view.View chip = withText(rig.layer, label);
        if (chip == null) throw new AssertionError("no Theme chip " + label);
        return chip;
    }

    /** The row whose children read {@code labels} in order, exactly; null when there is none. */
    @Nullable
    private static android.view.ViewGroup switchRow(@NonNull android.view.View view, @NonNull String... labels) {
        if (!(view instanceof android.view.ViewGroup)) return null;
        android.view.ViewGroup group = (android.view.ViewGroup) view;
        if (group.getChildCount() == labels.length) {
            boolean all = true;
            for (int i = 0; i < labels.length && all; i++) {
                android.view.View child = group.getChildAt(i);
                all = child instanceof android.widget.TextView
                    && labels[i].contentEquals(((android.widget.TextView) child).getText());
            }
            if (all) return group;
        }
        for (int i = 0; i < group.getChildCount(); i++) {
            android.view.ViewGroup found = switchRow(group.getChildAt(i), labels);
            if (found != null) return found;
        }
        return null;
    }

    @Nullable
    private static android.view.View withText(@NonNull android.view.View view, @NonNull String text) {
        if (view instanceof android.widget.TextView
            && text.contentEquals(((android.widget.TextView) view).getText())) return view;
        if (!(view instanceof android.view.ViewGroup)) return null;
        android.view.ViewGroup group = (android.view.ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            android.view.View found = withText(group.getChildAt(i), text);
            if (found != null) return found;
        }
        return null;
    }
}
