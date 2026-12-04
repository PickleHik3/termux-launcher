package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.RectF;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockExtraKeysSource;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.edit.DockEditSession;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Selection;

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

/** The editor's real views at 411 dp: the context row's pill, what takes a touch, the ring in the card. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp")
public class DockEditorViewTest {

    private static final int W = 411;
    private static final int H = 891;

    private Activity activity;
    private DockLayouts stored;
    private DockEditorStage.Geometry geometry = DockEditorStage.Geometry.EMPTY;
    private DockEditorController controller;
    private DockEditorView view;

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        List<DockItem> items = new ArrayList<>();
        for (int i = 0; i < 6; i++) items.add(DockItem.button(DockButton.of(DockAct.key("esc")), i));
        DockLayout keys = DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, false, items)));
        DockLayouts shipped = DockLayoutDefaults.shipped(false, false, false);
        stored = DockLayouts.linked(shipped.of(DockLayoutKind.HOME), keys);
    }

    /** Whether the launcher owns the system keyboard's insets (its Hold was taken and the keyboard showed). */
    private boolean imeOwned = true;

    /** The anchors that wear (and have not let go) the sheets' glass; the glass itself is solid. */
    private final java.util.Set<View> worn = new java.util.HashSet<>();
    private final com.termux.app.surfaces.EditSurfaceLook.Glass glass =
        new com.termux.app.surfaces.EditSurfaceLook.Glass() {
            @Nullable @Override public android.graphics.drawable.Drawable glass(float radiusPx, @NonNull View anchor) {
                worn.add(anchor);
                return null;
            }
            @Override public void release(@NonNull View anchor) { worn.remove(anchor); }
        };

    private void open() {
        controller = new DockEditorController(new DockEditorController.Host() {
            @NonNull @Override public DockEditorStage stage() {
                return new DockEditorStage() {
                    @Override public void show(@NonNull DockLayoutKind kind, boolean typing, int page) { }
                    @Override public void clear() { }
                    @NonNull @Override public Geometry geometry() { return geometry; }
                    @Override public void setListener(@Nullable Listener l) { }
                };
            }
            @NonNull @Override public DockLayouts layouts() { return stored; }
            @NonNull @Override public DockLayouts shipped() { return DockLayoutDefaults.shipped(false, false, false); }
            @NonNull @Override public DockEditSession.Sink sink() {
                return new DockEditSession.Sink() {
                    @Override public boolean save(@NonNull DockLayouts layouts) { stored = layouts; return true; }
                    @NonNull @Override public DockLayouts live() { return stored; }
                };
            }
            @NonNull @Override public List<String> launcherActions() { return Collections.emptyList(); }
            @NonNull @Override public DockLayoutKind frontKind() { return DockLayoutKind.TERMINAL; }
            @Override public boolean typing() { return false; }
            @Override public void copyText(@NonNull String text) { }
            @Override public void readExtraKeys(@NonNull java.util.function.Consumer<DockExtraKeysSource.Pages> answer) {
                answer.accept(null);
            }
            @Override public boolean oldStripShown() { return false; }
            @Override public boolean dockIsRail() { return false; }
            @Nullable @Override public String extraKeysAnswered() { return null; }
            @Override public void rememberExtraKeys(@Nullable String fingerprint) { }
            @NonNull @Override public DockEditorImportNotice.Phrases importPhrases() {
                return new DockEditorImportNotice.Phrases() {
                    @NonNull @Override public String added(int count) { return ""; }
                    @NonNull @Override public String leftOut(@NonNull String keys) { return ""; }
                    @NonNull @Override public String noRoom() { return ""; }
                    @NonNull @Override public String nothing() { return ""; }
                };
            }
            @NonNull @Override public DockEditorController.Screen createScreen(@NonNull DockEditorController c) {
                view = new DockEditorView(activity, c, new DockEditorApps() {
                    @Nullable @Override public android.graphics.drawable.Drawable iconOf(@NonNull App app) { return null; }
                    @NonNull @Override public List<App> pinnedApps() { return Collections.emptyList(); }
                    @NonNull @Override public List<App> allApps() { return Collections.emptyList(); }
                    @Override public void onSystemImeRequested() { }
                    @Override public boolean systemImeOwned() { return imeOwned; }
                    @Override public int dockInk() { return 0xFFFFFFFF; }
                    @Nullable @Override public com.termux.app.surfaces.EditSurfaceLook.Glass sheetGlass() {
                        return glass;
                    }
                });
                return view;
            }
        });
        controller.open();
        layout();
    }

    @Test
    public void closedSheetReleasesGlass() {
        open();
        View card = view.sheet().card();
        assertFalse("before open", worn.contains(card));
        controller.openSheet();
        layout();
        assertTrue("open", worn.contains(card));
        view.sheet().closeImmediate();
        assertFalse("after close", worn.contains(card));
        controller.openSheet();
        layout();
        int wearing = 0;
        for (View v : worn) if (v == card) wearing++;
        assertEquals("reopened", 1, wearing);
    }

    @Test
    public void groupPillUsesStroke() {
        open();
        android.graphics.drawable.Drawable pill = view.pill().getBackground();
        assertTrue(pill instanceof android.graphics.drawable.GradientDrawable);
        // A stroke has no fill; a raised pill is filled with the Physical surface.
        assertNull(((android.graphics.drawable.GradientDrawable) pill).getColor());
    }

    private void layout() {
        view.refresh();
        view.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, W, H);
    }

    private static boolean inside(View inner, View outer) {
        return inner.getTop() >= 0 && inner.getBottom() <= outer.getHeight()
            && inner.getLeft() >= 0 && inner.getRight() <= outer.getWidth();
    }

    private void checkPill() {
        View pill = view.pill();
        float dp = activity.getResources().getDisplayMetrics().density;
        assertEquals(View.VISIBLE, pill.getVisibility());
        assertTrue("pill " + pill.getHeight(), pill.getHeight() >= 36 * dp);
        assertTrue(inside(pill, view.contextRow()));
        for (View glyph : new View[] {view.bin(), view.gear()}) {
            if (glyph.getVisibility() != View.VISIBLE) continue;
            assertEquals(Math.round(36 * dp), glyph.getWidth());
            assertEquals(Math.round(36 * dp), glyph.getHeight());
            assertTrue(inside(glyph, pill));
        }
    }

    @Test
    public void thePillKeepsItsHeightWithOneItemAndWithThreeSelected() {
        open();
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        layout();
        checkPill();
        controller.select(Selection.items(Arrays.asList(DockEdit.Spot.of(0, 0, 0), DockEdit.Spot.of(0, 0, 1),
            DockEdit.Spot.of(0, 0, 2))));
        layout();
        checkPill();
    }

    private boolean touch(float x, float y) {
        long now = SystemClock.uptimeMillis();
        boolean down = view.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0));
        boolean up = view.dispatchTouchEvent(MotionEvent.obtain(now, now + 20, MotionEvent.ACTION_UP, x, y, 0));
        return down && up;
    }

    @Test
    public void nothingBehindTheEditorTakesATouchAndATapThereClearsTheSelection() {
        open();
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        layout();
        assertTrue(touch(100f, 40f));
        assertTrue(controller.selection().isEmpty());
        // With nothing selected it is still consumed.
        assertTrue(touch(100f, 40f));
    }

    @Test
    public void outsideSwipeIsConsumedWithoutClearingSelection() {
        open();
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        layout();
        long now = SystemClock.uptimeMillis();
        assertTrue(view.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 100f, 40f, 0)));
        assertTrue(view.dispatchTouchEvent(MotionEvent.obtain(now, now + 10, MotionEvent.ACTION_MOVE, 100f, 400f, 0)));
        assertTrue(view.dispatchTouchEvent(MotionEvent.obtain(now, now + 20, MotionEvent.ACTION_UP, 100f, 400f, 0)));
        assertTrue(!controller.selection().isEmpty());
    }

    private static void collect(View root, Class<?> type, List<View> out) {
        if (type.isInstance(root)) out.add(root);
        if (root instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), type, out);
        }
    }

    @Test
    public void aSearchThatMatchesOnlyAnIdStillShowsItsChip() {
        open();
        controller.openSheet();
        layout();
        List<View> fields = new ArrayList<>();
        collect(view, android.widget.EditText.class, fields);
        assertEquals(1, fields.size());
        ((android.widget.EditText) fields.get(0)).setText("mod:ctrl");
        List<View> chips = new ArrayList<>();
        collect(view, com.google.android.material.chip.Chip.class, chips);
        assertTrue("chips " + chips.size(), chips.size() >= 1);
    }

    @Test
    public void segmentsStayOnOneLineAndShrinkAtNarrowWidthAndLargeFont() {
        android.content.res.Configuration config = new android.content.res.Configuration(
            activity.getResources().getConfiguration());
        config.fontScale = 1.3f;
        config.screenWidthDp = 360;
        android.content.Context narrow = activity.createConfigurationContext(config);
        android.widget.LinearLayout card = new android.widget.LinearLayout(narrow);
        card.setOrientation(android.widget.LinearLayout.VERTICAL);
        android.widget.LinearLayout shows = DockEditorLook.row(narrow, card, "Shows", true);
        DockEditorLook.chip(narrow, shows, "Always", true, v -> { });
        DockEditorLook.chip(narrow, shows, "Keyboard down", false, v -> { });
        DockEditorLook.chip(narrow, shows, "While typing", false, v -> { });
        int width = Math.round(360 * narrow.getResources().getDisplayMetrics().density) - 2 * DockEditorLook.dp(narrow, 24);
        card.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        card.layout(0, 0, width, card.getMeasuredHeight());
        int each = -1;
        for (int i = 0; i < shows.getChildCount(); i++) {
            android.widget.TextView chip = (android.widget.TextView) shows.getChildAt(i);
            assertEquals(1, chip.getMaxLines());
            assertTrue(chip.getEllipsize() == null);
            if (each < 0) each = chip.getWidth();
            assertTrue("equal shares " + each + " " + chip.getWidth(), Math.abs(each - chip.getWidth()) <= 1);
            float room = chip.getWidth() - chip.getPaddingLeft() - chip.getPaddingRight();
            assertTrue(chip.getText() + " wants " + chip.getPaint().measureText(chip.getText().toString())
                + " of " + room, chip.getPaint().measureText(chip.getText().toString()) <= room);
        }
    }

    @Test
    public void theRingOfAnItemInTheLastCellStaysInsideTheCard() {
        List<DockEditorStage.Box> cells = new ArrayList<>();
        List<DockEditorStage.Item> items = new ArrayList<>();
        for (int i = 0; i < 6; i++) cells.add(new DockEditorStage.Box(20 + i * 60, 520, 80 + i * 60, 580));
        DockEditorStage.Box last = cells.get(5);
        items.add(new DockEditorStage.Item(DockEdit.Spot.of(0, 0, 5), last, 1));
        DockEditorStage.Row row = new DockEditorStage.Row(0, new DockEditorStage.Box(20, 520, 380, 580), 0, 1, cells, items);
        geometry = new DockEditorStage.Geometry(new DockEditorStage.Box(16, 500, 380, 600), Collections.singletonList(row));
        open();
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 5)));
        layout();
        List<RectF> rings = view.overlay().rings();
        assertEquals(1, rings.size());
        assertTrue("ring " + rings.get(0), rings.get(0).right <= geometry.card.right);
        assertTrue(rings.get(0).left >= geometry.card.left);
    }

    @Test
    public void doneSavesFocusedLabel() {
        open();
        activity.setContentView(view);
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        controller.openCard(DockEditorController.Card.BUTTON);
        layout();
        List<View> fields = new ArrayList<>();
        collect(view, android.widget.EditText.class, fields);
        android.widget.EditText field = null;
        for (View candidate : fields) {
            boolean inSheet = false;
            for (android.view.ViewParent up = candidate.getParent(); up != null; up = up.getParent()) {
                if (up instanceof DockEditorSheet) inSheet = true;
            }
            if (!inSheet) field = (android.widget.EditText) candidate;
        }
        assertTrue("label field", field != null);
        field.setFocusableInTouchMode(true);
        assertTrue(field.requestFocus());
        field.setText("typed");
        controller.close();
        assertEquals("typed", stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).get(0).button().label());
    }

    @Test
    public void thePageLineShowsOnlyAddPageWithOnePage() {
        List<DockEditorStage.Box> cells = new ArrayList<>();
        for (int i = 0; i < 6; i++) cells.add(new DockEditorStage.Box(20 + i * 60, 520, 80 + i * 60, 580));
        DockEditorStage.Row row = new DockEditorStage.Row(0, new DockEditorStage.Box(20, 520, 380, 580), 0, 1, cells,
            new ArrayList<>());
        geometry = new DockEditorStage.Geometry(new DockEditorStage.Box(16, 500, 380, 600), Collections.singletonList(row));
        open();
        layout();
        assertEquals(1, controller.pageCount());
        assertTrue(view.overlay().getContentDescription() == null);
        controller.addPage();
        layout();
        assertEquals(2, controller.pageCount());
        assertTrue(String.valueOf(view.overlay().getContentDescription()).contains("2"));
    }

    private void everyPageRows(int rows) {
        List<DockRow> list = new ArrayList<>();
        for (int r = 0; r < rows; r++) {
            List<DockItem> items = new ArrayList<>();
            items.add(DockItem.button(DockButton.of(DockAct.key("esc")), 0));
            list.add(DockRow.of(DockRow.Show.ALWAYS, true, items));
        }
        stored = DockLayouts.linked(DockLayoutDefaults.shipped(false, false, false).of(DockLayoutKind.HOME),
            DockLayout.of(list));
        List<DockEditorStage.Row> shown = new ArrayList<>();
        for (int r = 0; r < rows; r++) {
            shown.add(DockEditorGesturesTest.row(r, 110 + r * 55, 160 + r * 55,
                DockEditorGesturesTest.item(r, 0, 1, 110 + r * 55, 160 + r * 55)));
        }
        geometry = new DockEditorStage.Geometry(new DockEditorStage.Box(0, 100, 440, 110 + rows * 55 + 28), shown);
    }

    @Test
    public void theAddPageLineShowsWithOnePageWhateverTheRows() {
        for (int rows = 1; rows <= 2; rows++) {
            everyPageRows(rows);
            open();
            layout();
            assertEquals(1, controller.pageCount());
            assertTrue("rows " + rows, view.overlay().pageLineShown());
            assertEquals("+ Add page", view.overlay().addPageText());
            RectF at = view.overlay().addPageRect();
            assertTrue("rect " + at, at.width() > 0 && at.height() > 0);
            assertTrue("rect " + at, at.bottom <= geometry.card.bottom && at.right <= geometry.card.right);
            assertTrue("rect " + at, at.top >= geometry.rows.get(rows - 1).bounds.bottom - 1);
        }
    }

    @Test
    public void aTapOnAnotherItemSelectsItWhereTheFirstOnesHandleReaches() {
        List<DockEditorStage.Row> rows = new ArrayList<>();
        rows.add(DockEditorGesturesTest.row(0, 110, 160, DockEditorGesturesTest.item(0, 0, 1, 110, 160),
            DockEditorGesturesTest.item(0, 1, 1, 110, 160)));
        geometry = new DockEditorStage.Geometry(new DockEditorStage.Box(0, 100, 440, 190), rows);
        open();
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        layout();
        // 10 px into the next 40 px cell: inside the first item's 48 dp handle reach (24 px each way).
        assertTrue(touch(70f, 130f));
        assertEquals(Selection.item(DockEdit.Spot.of(0, 0, 1)), controller.selection());
    }

    @Test
    public void aLongPressOnAnotherItemAddsItAndTheGroupGroupsThem() {
        List<DockEditorStage.Row> rows = new ArrayList<>();
        rows.add(DockEditorGesturesTest.row(0, 110, 160, DockEditorGesturesTest.item(0, 0, 1, 110, 160),
            DockEditorGesturesTest.item(0, 1, 1, 110, 160)));
        geometry = new DockEditorStage.Geometry(new DockEditorStage.Box(0, 100, 440, 190), rows);
        open();
        activity.setContentView(view);
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        layout();
        long now = SystemClock.uptimeMillis();
        assertTrue(view.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 90f, 130f, 0)));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertTrue(view.dispatchTouchEvent(MotionEvent.obtain(now, now + 700, MotionEvent.ACTION_UP, 90f, 130f, 0)));
        assertEquals(2, controller.selection().items.size());
        assertTrue(controller.selection().contains(DockEdit.Spot.of(0, 0, 0)));
        assertTrue(controller.selection().contains(DockEdit.Spot.of(0, 0, 1)));
        controller.groupOrUngroup();
        assertTrue(controller.selectionIsOnePill());
    }

    @Test
    public void everyActionTheSheetOffersHasANameOrAnIconAndNoRestartIsAmongThem() {
        List<String> offered = LauncherDockEditorHost.withFace(activity,
            com.termux.app.controlbar.dock.DockNames.INSTANCE.actionIds());
        assertTrue(!offered.isEmpty());
        for (String id : offered) {
            assertTrue(id, com.termux.app.controlbar.ControlBar.actionName(activity, id) != null
                || com.termux.app.controlbar.ControlBar.toolGlyph(activity, DockAct.action(id)) != null);
        }
        for (com.termux.app.controlbar.dock.edit.DockPickerCatalogue.Entry entry
            : com.termux.app.controlbar.dock.edit.DockPickerCatalogue.entries(null, offered)) {
            assertTrue(entry.id, !entry.id.startsWith("action:device."));
        }
    }

    @Test
    public void theSearchHintShowsWhenEmptyAndNeverFloatsOverTheText() {
        open();
        controller.openSheet();
        layout();
        List<View> layouts = new ArrayList<>();
        collect(view, com.google.android.material.textfield.TextInputLayout.class, layouts);
        com.google.android.material.textfield.TextInputLayout search =
            (com.google.android.material.textfield.TextInputLayout) layouts.get(0);
        android.widget.EditText field = search.getEditText();
        assertTrue(!search.isHintEnabled());
        CharSequence hint = field.getHint();
        assertTrue(hint != null && hint.length() > 0);
        field.setText("es");
        // The field's own hint is drawn only while empty; the layout draws no label of its own.
        assertEquals(hint.toString(), String.valueOf(field.getHint()));
        assertTrue(field.length() > 0 && !search.isHintEnabled());
        field.setText("");
        assertEquals(hint.toString(), String.valueOf(field.getHint()));
        assertEquals(0, field.length());
    }

    private void dispatchIme(boolean visible, int bottomPx) {
        android.view.WindowInsets insets = new android.view.WindowInsets.Builder()
            .setInsets(android.view.WindowInsets.Type.ime(), android.graphics.Insets.of(0, 0, 0, visible ? bottomPx : 0))
            .setVisible(android.view.WindowInsets.Type.ime(), visible).build();
        view.dispatchApplyWindowInsets(insets);
        layout();
    }

    private int cardBottom() {
        View card = view.sheet().card();
        return Math.round(view.sheet().getTop() + card.getBottom() + card.getTranslationY());
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    public void theSheetCardStandsAboveTheKeyboardAndComesBack() {
        assertEquals(0, DockEditorSheet.imeOverlapPx(false, 900, 2400, 2400));
        assertEquals(900, DockEditorSheet.imeOverlapPx(true, 900, 2400, 2400));
        // A window already resized for the keyboard: nothing to lift.
        assertEquals(0, DockEditorSheet.imeOverlapPx(true, 900, 2400, 1500));
        open();
        controller.openSheet();
        layout();
        int restBottom = cardBottom();
        assertEquals(H, restBottom);
        int imePx = 300;
        dispatchIme(true, imePx);
        assertEquals(imePx, view.sheet().imeOverlap());
        assertEquals("card bottom is the keyboard's top", H - imePx, cardBottom());
        View card = view.sheet().card();
        int restHeight = card.getHeight();
        // The keyboard comes up on the search field: the card takes the room above it, rows showing.
        android.widget.EditText search = view.sheet().search();
        search.setFocusableInTouchMode(true);
        assertTrue(search.requestFocus());
        layout();
        float dp = activity.getResources().getDisplayMetrics().density;
        assertEquals("card fills the room above the keyboard", H - imePx, card.getHeight());
        View results = ((android.view.ViewGroup) card).getChildAt(((android.view.ViewGroup) card).getChildCount() - 1);
        assertTrue("room for 3 result rows: " + results.getHeight(), results.getHeight() >= 3 * 48 * dp);
        search.clearFocus();
        layout();
        assertEquals("no focus, resting height", restHeight, card.getHeight());
        search.requestFocus();
        layout();
        dispatchIme(false, imePx);
        assertEquals(0, view.sheet().imeOverlap());
        assertEquals(restBottom, cardBottom());
        assertEquals("keyboard gone, resting height", restHeight, card.getHeight());
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    public void theButtonCardWithTheLabelFieldStandsAboveTheKeyboardToo() {
        open();
        activity.setContentView(view);
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        controller.openCard(DockEditorController.Card.BUTTON);
        layout();
        View holder = (View) view.pill().getParent().getParent();
        View foot = holder;
        while (foot.getParent() != view) foot = (View) foot.getParent();
        int restBottom = foot.getBottom();
        int imePx = 300;
        dispatchIme(true, imePx);
        assertTrue("card bottom " + foot.getBottom() + " is above the keyboard top " + (H - imePx),
            foot.getBottom() <= H - imePx);
        dispatchIme(false, imePx);
        assertEquals(restBottom, foot.getBottom());
    }

    @Test
    public void aLabelShowsOnTheDockAsItIsTypedAndIsOneStepForUndo() {
        open();
        activity.setContentView(view);
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        controller.openCard(DockEditorController.Card.BUTTON);
        layout();
        List<View> fields = new ArrayList<>();
        collect(view, android.widget.EditText.class, fields);
        android.widget.EditText field = null;
        for (View candidate : fields) {
            boolean inSheet = false;
            for (android.view.ViewParent up = candidate.getParent(); up != null; up = up.getParent()) {
                if (up instanceof DockEditorSheet) inSheet = true;
            }
            if (!inSheet) field = (android.widget.EditText) candidate;
        }
        assertTrue("label field", field != null);
        field.setFocusableInTouchMode(true);
        field.requestFocus();
        field.setText("a");
        assertEquals("a", stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).get(0).button().label());
        field.setText("a\uF120");
        layout();
        assertEquals("a\uF120", stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).get(0).button().label());
        // The card was not built again under the field, which still holds focus.
        assertTrue(field.isAttachedToWindow() && field.hasFocus());
        assertEquals(1, controller.changes());
        controller.undo();
        assertNull(stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).get(0).button().label());
    }

    @Test
    public void aLabelCarriesTheSymbolsFaceAndItsHelpLinksToTheCheatSheet() {
        android.widget.EditText field = DockEditorLook.field(activity, "\uF120", null);
        android.text.Editable text = field.getText();
        assertEquals(1, text.getSpans(0, text.length(), android.text.style.MetricAffectingSpan.class).length);
        field.setText("a\uF120");
        assertEquals(1, field.getText().getSpans(0, field.length(), android.text.style.MetricAffectingSpan.class).length);
        android.widget.TextView help = DockEditorCards.labelHelp(activity);
        android.text.style.URLSpan[] links = ((android.text.Spanned) help.getText())
            .getSpans(0, help.length(), android.text.style.URLSpan.class);
        assertEquals(1, links.length);
        assertEquals("https://www.nerdfonts.com/cheat-sheet", links[0].getURL());
    }

    private android.widget.EditText labelField() {
        List<View> fields = new ArrayList<>();
        collect(view, android.widget.EditText.class, fields);
        android.widget.EditText field = null;
        for (View candidate : fields) {
            boolean inSheet = false;
            for (android.view.ViewParent up = candidate.getParent(); up != null; up = up.getParent()) {
                if (up instanceof DockEditorSheet) inSheet = true;
            }
            if (!inSheet) field = (android.widget.EditText) candidate;
        }
        assertTrue("label field", field != null);
        return field;
    }

    @Test
    public void reopeningTheButtonCardDoesNotInterruptTypingTheLabel() {
        open();
        activity.setContentView(view);
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        controller.openCard(DockEditorController.Card.BUTTON);
        layout();
        android.widget.EditText first = labelField();
        first.setFocusableInTouchMode(true);
        first.requestFocus();
        first.setText("ab");
        layout();
        controller.closeCard();
        layout();
        controller.openCard(DockEditorController.Card.BUTTON);
        layout();
        android.widget.EditText field = labelField();
        field.setFocusableInTouchMode(true);
        assertTrue(field.requestFocus());
        String typed = "ab";
        for (char c : "cdef".toCharArray()) {
            typed += c;
            field.setText(typed);
            layout();
            assertTrue("the field stays attached after " + typed, field.isAttachedToWindow());
            assertTrue("and focused after " + typed, field.hasFocus());
            assertEquals(typed, stored.of(DockLayoutKind.TERMINAL).itemsOf(0, 0).get(0).button().label());
        }
    }

    @Test
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    public void theFootLiftsForTheKeyboardOnlyWhileTheLauncherOwnsIt() {
        imeOwned = false;
        open();
        activity.setContentView(view);
        controller.select(Selection.item(DockEdit.Spot.of(0, 0, 0)));
        controller.openCard(DockEditorController.Card.BUTTON);
        layout();
        View foot = (View) view.pill().getParent().getParent();
        while (foot.getParent() != view) foot = (View) foot.getParent();
        int restBottom = foot.getBottom();
        int imePx = 300;
        dispatchIme(true, imePx);
        assertEquals("a keyboard the launcher did not ask for leaves the foot put", restBottom, foot.getBottom());
        assertEquals(0, view.sheet().imeOverlap());
        imeOwned = true;
        dispatchIme(true, imePx);
        assertTrue("owned: the foot is above the keyboard", foot.getBottom() <= H - imePx);
    }
}
