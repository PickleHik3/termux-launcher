package com.termux.app.editmode;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Build;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.editmode.EditModeController.Card;
import com.termux.app.place.BottomInsetFrameLayout;
import com.termux.app.testing.ReportRenders;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Locale;

/**
 * A picture report of the whole edit-mode screen (bar, miniature, strip, sheet) for a person or a
 * builder to look at without a device: every card on every tab at rest, each card once with the
 * sheet raised, and the same in landscape and in the dark. Run it with
 * {@code gradle-slot :app:testDebugUnitTest --tests '*EditModeScreenRenderTest' -Preports.renders};
 * the PNGs land in {@code app/build/reports/edit-mode/}.
 *
 * <p>The desktop under the miniature is a stand-in (a gradient with a status row and a Dock bar),
 * and glass, blur and motion do not render here: this shows layout, text and what each card
 * holds, not the final look. Arrange ({@code *-arrange.png}) stands the Dock editor over a stand-in
 * Dock drawn where its stage says the cells are: the board, the meter, the strip and the shelf.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class EditModeScreenRenderTest extends SweepBase {

    @Before public void onlyWhenAsked() {
        ReportRenders.assumeRequested();
    }

    /** The sweep's rig with a shell under the editor's layer, so the miniature has a desktop to draw. */
    private class ShotRig extends Rig implements EditModeController.MiniatureHost {
        final FrameLayout root;
        final BottomInsetFrameLayout shell;
        boolean palette;

        ShotRig(int front) {
            super(front);
            root = new FrameLayout(activity);
            shell = new BottomInsetFrameLayout(activity);
            shell.addView(new Desktop(activity), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            root.addView(shell, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            ((ViewGroup) layer.getParent()).removeView(layer);
            root.addView(layer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            activity.setContentView(root);
        }

        @Nullable @Override public BottomInsetFrameLayout shell() { return shell; }
        @Override public boolean paletteShown() { return palette; }
        @Override public void showPalette(boolean show) { palette = show; }
        @Override public void previewKeyboard(boolean shown) { }
        @Override public void holdDesktop(boolean hold) { }

        /** Lays the whole window out at the configured size, twice around the looper as a device settles. */
        void settle() {
            DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
            for (int i = 0; i < 3; i++) {
                root.measure(View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY));
                root.layout(0, 0, metrics.widthPixels, metrics.heightPixels);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
            }
        }

        @NonNull Bitmap shot() {
            settle();
            Bitmap out = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
            root.draw(new Canvas(out));
            return out;
        }
    }

    /** A wallpaper-like ground with a status row and a Dock bar, so the miniature's scale shows. */
    private static final class Desktop extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        /** Arrange's stand-in: the Dock drawn where its stage lays the cells out, an item a raised cap. */
        @Nullable DockStage stage;

        Desktop(@NonNull Context context) {
            super(context);
        }

        @Override protected void onDraw(@NonNull Canvas canvas) {
            float density = getResources().getDisplayMetrics().density;
            int w = getWidth();
            int h = getHeight();
            mPaint.setShader(new LinearGradient(0, 0, w, h, 0xFF1D3B6E, 0xFF8A3E6B, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, mPaint);
            mPaint.setShader(null);
            mPaint.setColor(0x66FFFFFF);
            canvas.drawRect(0, 0, w, 24 * density, mPaint);
            DockStage dock = stage;
            if (dock == null) {
                canvas.drawRoundRect(12 * density, h - 76 * density, w - 12 * density, h - 12 * density,
                    26 * density, 26 * density, mPaint);
                return;
            }
            canvas.drawRoundRect(dock.card, 26 * density, 26 * density, mPaint);
            mPaint.setColor(0x55FFFFFF);
            for (com.termux.app.controlbar.dock.editor.DockEditorStage.Row row : dock.geometry().rows) {
                for (com.termux.app.controlbar.dock.editor.DockEditorStage.Item item : row.items) {
                    canvas.drawRoundRect(item.bounds.left + 3 * density, item.bounds.top + 4 * density,
                        item.bounds.right - 3 * density, item.bounds.bottom - 4 * density, 12 * density,
                        12 * density, mPaint);
                }
            }
        }
    }

    /** The Dock's stand-in for Arrange: two rows of cells at the bottom of the window, where the Desktop draws the Dock. */
    private static final class DockStage implements com.termux.app.controlbar.dock.editor.DockEditorStage {
        @Nullable private Listener mListener;
        @NonNull private Geometry mGeometry = Geometry.EMPTY;
        @Nullable com.termux.app.controlbar.dock.editor.DockThings things;
        boolean typing;
        final android.graphics.RectF card = new android.graphics.RectF();

        @Override public void show(@NonNull com.termux.app.controlbar.dock.DockLayoutKind kind, boolean typing, int page) {
            this.typing = typing;
        }
        @Override public void clear() { mGeometry = Geometry.EMPTY; }
        @NonNull @Override public Geometry geometry() { return mGeometry; }
        @Override public void setListener(@Nullable Listener listener) { mListener = listener; }
        @Override public void setFrontListener(@Nullable Runnable listener) { }

        /** Lays the layout being edited out over {@link #card} (the window's px), a row per line. */
        void land(@NonNull android.app.Activity activity) {
            // The stored layout: the shot edits nothing.
            com.termux.app.controlbar.dock.DockLayout layout = com.termux.app.controlbar.dock.DockLayoutStore
                .shared(activity).current().of(com.termux.app.controlbar.dock.DockLayoutKind.HOME);
            java.util.List<com.termux.app.controlbar.dock.DockRow> all = layout.rows();
            java.util.List<Row> rows = new java.util.ArrayList<>();
            float density = activity.getResources().getDisplayMetrics().density;
            int pad = Math.round(8 * density);
            int cells = layout.cells();
            int width = Math.round(card.width()) - 2 * pad;
            int lineHeight = Math.round(48 * density);
            int top = Math.round(card.top) + pad;
            int left = Math.round(card.left) + pad;
            for (int index = 0; index < all.size(); index++) {
                com.termux.app.controlbar.dock.DockRow row = all.get(index);
                if (!row.shows(typing)) continue;
                java.util.List<Box> boxes = new java.util.ArrayList<>();
                for (int c = 0; c < cells; c++) {
                    boxes.add(new Box(left + c * width / cells, top, left + (c + 1) * width / cells, top + lineHeight));
                }
                java.util.List<Item> items = new java.util.ArrayList<>();
                for (com.termux.app.controlbar.dock.DockItem item : row.itemsOf(0)) {
                    items.add(new Item(com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(index, 0, item.first()),
                        new Box(left + item.first() * width / cells, top, left + item.end() * width / cells,
                            top + lineHeight), item.width()));
                }
                rows.add(new Row(index, new Box(left, top, left + width, top + lineHeight), 0, row.pageCount(),
                    boxes, items));
                top += lineHeight;
            }
            mGeometry = new Geometry(new Box(Math.round(card.left), Math.round(card.top), Math.round(card.right),
                top + pad), rows);
            card.bottom = top + pad;
            if (mListener != null) mListener.onGeometryChanged();
        }
    }

    /** The shot rig with the Dock editor and a real shelf wired in as the activity wires them. */
    private final class ArrangeRig extends ShotRig {
        final DockStage stage = new DockStage();
        final com.termux.app.controlbar.dock.editor.DockThings things;

        ArrangeRig() {
            this(com.termux.app.controlbar.dock.DockLayouts.linked(sample(), sample()));
        }

        ArrangeRig(@NonNull com.termux.app.controlbar.dock.DockLayouts layouts) {
            super(0);
            // The wallpaper frame the panel's backing shows: a visible sky, so the render shows the fill.
            frame.eraseColor(0xFF2F5B7A);
            // The Dock editor's overlay stands in the editor layer, under edit mode's own views.
            layer.setId(com.termux.app.window.WindowLayer.EDITOR.hostId());
            float density = activity.getResources().getDisplayMetrics().density;
            DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
            stage.card.set(12 * density, metrics.heightPixels - 172 * density, metrics.widthPixels - 12 * density,
                metrics.heightPixels - 12 * density);
            com.termux.app.controlbar.dock.DockLayoutStore store =
                com.termux.app.controlbar.dock.DockLayoutStore.shared(activity);
            store.resetAll();
            String refused = store.update(layouts);
            org.junit.Assert.assertNull("the layout is taken", refused);
            things = new com.termux.app.controlbar.dock.editor.DockThings(
                () -> new com.termux.app.controlbar.dock.editor.LauncherDockEditorHost(activity, stage,
                    () -> com.termux.app.controlbar.dock.DockLayoutKind.HOME, () -> false, () -> { }, () -> true,
                    () -> false, () -> false, job -> false, () -> 0xFFFFFFFF),
                new com.termux.app.controlbar.dock.editor.DockThings.EditMode() {
                    @Override public void selectThings(@NonNull java.util.List<String> ids) { controller.selectThings(ids); }
                    @Nullable @Override public String form() { return controller.keyedChoice(EditSession.Keyed.DOCK_FORM); }
                    @Override public void setForm(@NonNull String form) {
                        controller.setKeyedChoice(EditSession.Keyed.DOCK_FORM, form);
                    }
                    @Nullable @Override public View lookRows() { return controller.dockLookRows(); }
                });
            stage.things = things;
            controller.registerProvider(things);
            controller.registerCard(com.termux.app.controlbar.dock.editor.DockThings.KIND_ITEM, things.itemCard());
            controller.registerCard(com.termux.app.controlbar.dock.editor.DockThings.KIND_ROW, things.rowCard());
            controller.setDockSection(things.dockSection());
            controller.setAddSheet(new com.termux.app.editmode.add.AddSheetController(shelfHost()));
            ((Desktop) ((ViewGroup) shell).getChildAt(0)).stage = stage;
        }

        @NonNull
        private com.termux.app.editmode.add.AddSheetController.Host shelfHost() {
            return new com.termux.app.editmode.add.AddSheetController.Host() {
                @NonNull @Override public Context context() { return activity; }
                @Nullable @Override public ViewGroup layer() { return layer; }
                @Nullable @Override public com.termux.app.surfaces.EditSurfaceLook.Glass glass() { return null; }
                @Nullable @Override public com.termux.app.launcher.widget.WidgetAddSource widgets() { return null; }
                @NonNull @Override public java.util.List<com.termux.app.things.AddItem> dockItems() {
                    java.util.List<com.termux.app.things.AddItem> items = things.addItems(activity);
                    return items == null ? java.util.Collections.emptyList() : items;
                }
                @NonNull @Override public java.util.List<com.termux.app.things.AddItem> apps() {
                    return java.util.Collections.emptyList();
                }
                @Nullable @Override public android.graphics.drawable.Drawable iconOf(
                        @NonNull com.termux.app.things.AddItem item) {
                    if (!(item.payload instanceof com.termux.app.controlbar.dock.edit.DockPickerCatalogue.Entry)) return null;
                    com.termux.app.controlbar.dock.DockButton button =
                        ((com.termux.app.controlbar.dock.edit.DockPickerCatalogue.Entry) item.payload).button;
                    if (button == null || button.tap().kind() != com.termux.app.controlbar.dock.DockAct.Kind.ACTION) return null;
                    return com.termux.app.controlbar.ControlBar.toolGlyph(activity, button.tap());
                }
                @NonNull @Override public java.util.List<com.termux.app.things.ThingProvider> providers() {
                    return java.util.Collections.singletonList(things);
                }
                @Nullable @Override public com.termux.app.things.ThingProvider providerOf(@Nullable String thingId) {
                    return things;
                }
                @Override public void select(@NonNull String thingId) { controller.select(thingId); }
                @Override public void searchFocus(@Nullable View editor) { }
                @Override public void listenLook(@Nullable Runnable changed) { }
            };
        }

        /** Opens Arrange and lets the Dock's stand-in lay out under it. */
        void arrange() {
            controller.openDockLayout();
            for (int i = 0; i < 3; i++) {
                stage.land(activity);
                settle();
            }
        }
    }

    /** A Dock like a phone's: Home and the readings, the drawer, pinned apps and search, a free row below. */
    @NonNull
    private static com.termux.app.controlbar.dock.DockLayout sample() {
        return com.termux.app.controlbar.dock.DockLayout.of(java.util.Arrays.asList(
            com.termux.app.controlbar.dock.DockRow.of(com.termux.app.controlbar.dock.DockRow.Show.ALWAYS, false,
                java.util.Arrays.asList(
                    com.termux.app.controlbar.dock.DockItem.block(com.termux.app.controlbar.dock.DockBlock.CPU, 4, 4))),
            com.termux.app.controlbar.dock.DockRow.of(com.termux.app.controlbar.dock.DockRow.Show.ALWAYS, false,
                java.util.Arrays.asList(
                    com.termux.app.controlbar.dock.DockItem.button(com.termux.app.controlbar.dock.DockButton.of(
                        com.termux.app.controlbar.dock.DockAct.action("drawer")), 0),
                    com.termux.app.controlbar.dock.DockItem.block(com.termux.app.controlbar.dock.DockBlock.PINNED_APPS, 1, 5),
                    com.termux.app.controlbar.dock.DockItem.button(com.termux.app.controlbar.dock.DockButton.of(
                        com.termux.app.controlbar.dock.DockAct.action("search")), 7))),
            com.termux.app.controlbar.dock.DockRow.of(com.termux.app.controlbar.dock.DockRow.Show.ALWAYS, false,
                java.util.Collections.<com.termux.app.controlbar.dock.DockItem>emptyList())));
    }

    /** Arrange at rest, with nothing selected: the board, the meter, the hint and the shelf. */
    private void shootArrange(@NonNull String prefix) throws IOException {
        ArrangeRig rig = new ArrangeRig();
        rig.arrange();
        assertTrue("Arrange stands", rig.controller.isArranging());
        Bitmap shot = rig.shot();
        write(prefix + "-arrange", shot);
        // The Grid row's summary is never cut, whatever the width and font scale.
        android.widget.TextView grid = rig.controller.gridSummary();
        assertNotNull(grid);
        assertNotNull(grid.getLayout());
        org.junit.Assert.assertEquals("the summary is not ellipsized", 0, grid.getLayout().getEllipsisCount(0));
        // The row unfolds on a tap anywhere along it, the chevron included.
        ((View) grid.getParent()).performClick();
        rig.settle();
        write(prefix + "-arrange-grid", rig.shot());
        rig.controller.leave();
    }

    /** Arrange with the key (or block) at row 1, cell {@code first} selected: ring, strip, the shelf below. */
    private ArrangeRig selected(int first) {
        ArrangeRig rig = new ArrangeRig();
        rig.arrange();
        rig.controller.select(com.termux.app.controlbar.dock.editor.DockThings.itemId(
            com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(1, 0, first)));
        for (int i = 0; i < 3; i++) {
            rig.stage.land(rig.activity);
            rig.settle();
        }
        return rig;
    }

    private void shootSelected(@NonNull String name, int first, boolean form) throws IOException {
        ArrangeRig rig = selected(first);
        if (form) {
            rig.things.toggleItemFormForTest();
            rig.settle();
        }
        write(name, rig.shot());
        rig.controller.leave();
    }

    @Test public void arrangeSelectedKey() throws IOException {
        shootSelected("portrait-arrange-key", 7, false);
    }

    @Config(qualifiers = "w411dp-h891dp-night-xhdpi")
    @Test public void arrangeSelectedKeyDark() throws IOException {
        shootSelected("dark-arrange-key", 7, false);
    }

    @Test public void arrangeSelectedBlock() throws IOException {
        shootSelected("portrait-arrange-block", 1, false);
    }

    @Test public void arrangeSelectedForm() throws IOException {
        shootSelected("portrait-arrange-form", 7, true);
    }

    @Config(qualifiers = "w411dp-h891dp-xhdpi", fontScale = 1.3f)
    @Test public void arrangeSelectedKeyLargeText() throws IOException {
        shootSelected("large-text-arrange-key", 7, false);
    }

    @Config(qualifiers = "w891dp-h411dp-land-xhdpi")
    @Test public void arrangeSelectedKeyLandscape() throws IOException {
        shootSelected("landscape-arrange-key", 7, false);
    }

    /** A long custom label cuts the name, never the size, at large text. */
    @Config(qualifiers = "w411dp-h891dp-xhdpi", fontScale = 1.3f)
    @Test public void arrangeLongLabelKeepsSizeAtLargeText() throws IOException {
        com.termux.app.controlbar.dock.DockButton longButton = com.termux.app.controlbar.dock.DockButton.of(
            com.termux.app.controlbar.dock.DockAct.text("ls", true))
            .withLabel("A very long custom label that cannot possibly fit on the one line").withName("long-label");
        com.termux.app.controlbar.dock.DockLayout layout = com.termux.app.controlbar.dock.DockLayout.of(
            java.util.Arrays.asList(
                com.termux.app.controlbar.dock.DockRow.of(com.termux.app.controlbar.dock.DockRow.Show.ALWAYS, false,
                    java.util.Arrays.asList(com.termux.app.controlbar.dock.DockItem.button(
                        longButton, 7)))));
        ArrangeRig rig = new ArrangeRig(com.termux.app.controlbar.dock.DockLayouts.linked(layout, layout).withButton(longButton));
        rig.arrange();
        rig.controller.select(com.termux.app.controlbar.dock.editor.DockThings.itemId(
            com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(0, 0, 7)));
        for (int i = 0; i < 3; i++) {
            rig.stage.land(rig.activity);
            rig.settle();
        }
        android.widget.TextView size = textShowing(rig.root, "1 × 1");
        assertNotNull("the size has a view of its own", size);
        android.widget.TextView name = textShowing(rig.root, "A very long custom label that cannot possibly fit on the one line");
        assertNotNull("the strip's name", name);
        assertNotNull(name.getLayout());
        assertTrue("only the name is cut", name.getLayout().getEllipsisCount(0) > 0);
        assertNotNull(size.getLayout());
        org.junit.Assert.assertEquals("the size is never cut", 0, size.getLayout().getEllipsisCount(0));
        int[] at = new int[2];
        int[] rootAt = new int[2];
        size.getLocationOnScreen(at);
        rig.root.getLocationOnScreen(rootAt);
        assertTrue("the size stands in view", at[0] + size.getWidth() <= rootAt[0] + rig.root.getWidth());
        write("large-text-arrange-long-label", rig.shot());
        rig.controller.leave();
    }

    @Nullable
    private static android.widget.TextView textShowing(@NonNull View root, @NonNull String words) {
        if (root instanceof android.widget.TextView && words.contentEquals(((android.widget.TextView) root).getText())) return (android.widget.TextView) root;
        if (!(root instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) root;
        for (int i = 0; i < group.getChildCount(); i++) {
            android.widget.TextView found = textShowing(group.getChildAt(i), words);
            if (found != null) return found;
        }
        return null;
    }

    /** Terminal's layout shows the link too: every glyph of the head, Help last, stands whole inside it. */
    @Test @org.robolectric.annotation.Config(qualifiers = "w411dp-h914dp-420dpi")
    public void arrangeHeadFitsOnTerminalWithTheLink() {
        ArrangeRig rig = new ArrangeRig();
        rig.arrange();
        View homeHelp = rig.controller.helpButton();
        assertNotNull(homeHelp);
        int homeSwitch = ((ViewGroup) homeHelp.getParent()).getChildAt(0).getWidth();
        com.termux.app.controlbar.dock.editor.ArrangeTestHooks.chooseKind(rig.things,
            com.termux.app.controlbar.dock.DockLayoutKind.TERMINAL);
        for (int i = 0; i < 3; i++) {
            rig.stage.land(rig.activity);
            rig.settle();
        }
        View help = rig.controller.helpButton();
        assertNotNull(help);
        ViewGroup head = (ViewGroup) help.getParent();
        int shown = 0;
        for (int i = 0; i < head.getChildCount(); i++) {
            View child = head.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            shown++;
            assertTrue("child " + i + " ends inside the head: " + child.getRight() + " > " + head.getWidth(),
                child.getRight() <= head.getWidth() - head.getPaddingRight());
            // A glyph squeezed by the row is drawn cut off: each keeps its touch width.
            if (child instanceof EditGlyphButton) {
                float density = child.getResources().getDisplayMetrics().density;
                assertTrue("glyph " + i + " keeps its touch width: " + child.getWidth(),
                    child.getWidth() >= Math.round(40 * density));
            }
        }
        assertTrue("the switch, Group, Divider, the link, the keyboard and Help: " + shown, shown >= 6);
        org.junit.Assert.assertEquals("the switch keeps its width on Home and Terminal", homeSwitch,
            head.getChildAt(0).getWidth());
        rig.controller.leave();
    }

    /** The Layout page's Appearance chip leaves the board for the Dock card's Appearance tab. */
    @Test public void arrangeAppearanceChipLeavesTheBoard() {
        ArrangeRig rig = new ArrangeRig();
        rig.arrange();
        assertTrue(rig.controller.isArranging());
        EditCardTabs tabs = rig.controller.layoutTabs();
        assertNotNull(tabs);
        ((ViewGroup) tabs.row()).getChildAt(0).performClick();
        rig.settle();
        org.junit.Assert.assertFalse("Appearance leaves the board", rig.controller.isArranging());
        org.junit.Assert.assertEquals(0, rig.controller.dockTab());
        rig.controller.leave();
    }

    /** The row a free-cell tap aimed at goes: the aim clears, Arrange and its shelf stay. */
    @Test public void arrangeRemovingAimedRowKeepsShelf() {
        ArrangeRig rig = new ArrangeRig();
        rig.arrange();
        com.termux.app.controlbar.dock.editor.ArrangeTestHooks.aimAt(rig.things, 2, 0);
        rig.settle();
        assertNotNull("the tap aimed", com.termux.app.controlbar.dock.editor.ArrangeTestHooks.aim(rig.things));
        int rows = com.termux.app.controlbar.dock.DockLayoutStore.shared(rig.activity).current()
            .of(com.termux.app.controlbar.dock.DockLayoutKind.HOME).rows().size();
        com.termux.app.controlbar.dock.editor.ArrangeTestHooks.removeSelected(rig.things);
        org.junit.Assert.assertEquals("the aimed row went", rows - 1,
            com.termux.app.controlbar.dock.DockLayoutStore.shared(rig.activity).current()
                .of(com.termux.app.controlbar.dock.DockLayoutKind.HOME).rows().size());
        for (int i = 0; i < 3; i++) {
            rig.stage.land(rig.activity);
            rig.settle();
        }
        org.junit.Assert.assertNull("the aim went with its row", com.termux.app.controlbar.dock.editor.ArrangeTestHooks.aim(rig.things));
        assertTrue("Arrange stays open", rig.controller.isArranging());
        rig.controller.leave();
    }

    /** A key carried above the finger: its own picture, nothing behind it. */
    @Test public void arrangeCarry() throws IOException {
        ArrangeRig rig = selected(7);
        com.termux.app.things.Thing thing = rig.things.find(com.termux.app.controlbar.dock.editor.DockThings.itemId(
            com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(1, 0, 7)));
        assertNotNull(thing);
        com.termux.app.things.Thing.Box at = thing.onScreen();
        float x = (at.left + at.right) / 2f;
        float y = (at.top + at.bottom) / 2f;
        assertTrue("the carry begins", rig.things.beginMove(thing, x, y));
        rig.things.move(x - 120f, y + 60f);
        rig.settle();
        View ghost = rig.controller.ghostView();
        assertNotNull("the carried item stands above the board", ghost);
        assertTrue("nothing behind it", ghost.getBackground() == null
            || ghost.getBackground() instanceof android.graphics.drawable.BitmapDrawable);
        write("portrait-arrange-carry", rig.shot());
        rig.things.endMove(true);
        rig.controller.leave();
    }

    private static java.util.List<View> steppers(@NonNull ViewGroup group) {
        java.util.List<View> out = new java.util.ArrayList<>();
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof ViewGroup) out.addAll(steppers((ViewGroup) child));
            else if (child.getContentDescription() != null) out.add(child);
        }
        return out;
    }

    private static void write(@NonNull String name, @NonNull Bitmap bitmap) throws IOException {
        File dir = new File("build/reports/edit-mode");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    /** Every card on every tab at rest, and each card once raised, under {@code prefix}. */
    private void shootAll(@NonNull String prefix) throws IOException {
        for (Card card : Card.values()) {
            // Home's cards on Home, the rest on a Workspace, as a person meets them.
            int front = card == Card.HOME || card == Card.WALLPAPER ? 0 : 1;
            ShotRig rig = new ShotRig(front);
            rig.controller.open(card);
            rig.settle();
            assertNotNull("the miniature stands", rig.controller.pose());
            String name = prefix + "-" + card.name().toLowerCase(Locale.ROOT);
            EditCardTabs tabs = rig.controller.tabsOf(card);
            int count = tabs == null ? 1 : tabs.count();
            for (int tab = 0; tab < count; tab++) {
                if (tabs != null) tabs.select(tab);
                write(name + "-tab" + (tab + 1), rig.shot());
            }
            // Each tab's whole content, past the sheet's fold: every row of the card in one picture.
            for (int tab = 0; tab < count; tab++) {
                if (tabs != null) tabs.select(tab);
                View cardView = rig.controller.openCardForTest();
                View content = cardView instanceof ViewGroup && ((ViewGroup) cardView).getChildCount() > 0
                    && cardView instanceof android.widget.ScrollView ? ((ViewGroup) cardView).getChildAt(0) : cardView;
                if (content != null && content.getWidth() > 0) {
                    content.measure(View.MeasureSpec.makeMeasureSpec(content.getWidth(), View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                    content.layout(0, 0, content.getMeasuredWidth(), content.getMeasuredHeight());
                    Bitmap full = Bitmap.createBitmap(content.getMeasuredWidth(),
                        Math.max(1, content.getMeasuredHeight()), Bitmap.Config.ARGB_8888);
                    android.graphics.Canvas canvas = new android.graphics.Canvas(full);
                    canvas.drawColor(com.termux.app.surfaces.EditSurfaceLook.sheetColour(rig.activity));
                    content.draw(canvas);
                    write(name + "-full" + (tab + 1), full);
                }
            }
            if (tabs != null) tabs.select(0);
            rig.controller.setSheetRaised(true);
            write(name + "-raised", rig.shot());
            rig.controller.leave();
        }
    }

    @Test public void portrait() throws IOException {
        shootAll("portrait");
    }

    @Config(qualifiers = "w411dp-h891dp-night-xhdpi")
    @Test public void portraitDark() throws IOException {
        shootAll("dark");
    }

    @Config(qualifiers = "w891dp-h411dp-land-xhdpi")
    @Test public void landscape() throws IOException {
        shootAll("landscape");
    }

    @Config(qualifiers = "w411dp-h891dp-xhdpi", fontScale = 1.3f)
    @Test public void largeText() throws IOException {
        shootAll("large-text");
    }

    @Test public void arrangePortrait() throws IOException {
        shootArrange("portrait");
    }

    @Config(qualifiers = "w411dp-h891dp-night-xhdpi")
    @Test public void arrangePortraitDark() throws IOException {
        shootArrange("dark");
    }

    @Config(qualifiers = "w891dp-h411dp-land-xhdpi")
    @Test public void arrangeLandscape() throws IOException {
        ArrangeRig rig = new ArrangeRig();
        rig.arrange();
        rig.shot();
        MiniatureStage stage = (MiniatureStage) rig.controller.stageView();
        MiniatureGeometry.Pose pose = rig.controller.pose();
        assertNotNull(pose);
        float y = (pose.top + pose.bottom) / 2f;
        assertTrue("the panel's left edge is wallpaper, not bare", stage.backingAt(pose.left + 3f, y));
        rig.controller.leave();
        shootArrange("landscape");
    }

    /** No wallpaper frame cached yet: the panel's edges still hold the stage's ground, never the window. */
    @Config(qualifiers = "w891dp-h411dp-land-xhdpi")
    @Test public void arrangeLandscapeColdFrame() throws IOException {
        ArrangeRig rig = new ArrangeRig();
        rig.frame = null;
        rig.arrange();
        write("landscape-arrange-cold", rig.shot());
        MiniatureStage stage = (MiniatureStage) rig.controller.stageView();
        MiniatureGeometry.Pose pose = rig.controller.pose();
        assertNotNull(pose);
        float y = (pose.top + pose.bottom) / 2f;
        assertTrue("the panel's left edge is filled", stage.backingAt(pose.left + 3f, y));
        assertTrue("with the ground, not a wallpaper", !stage.backedByWallpaper());
        rig.controller.leave();
    }

    @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.3f)
    @Test public void arrangeLargeTextNarrow() throws IOException {
        shootArrange("large-text-narrow");
    }

    @Config(qualifiers = "w411dp-h891dp-xhdpi", fontScale = 1.3f)
    @Test public void arrangeLargeText() throws IOException {
        shootArrange("large-text");
    }
}
