package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertEquals;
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
                    @Override public int dockInk() { return 0xFFFFFFFF; }
                });
                return view;
            }
        });
        controller.open();
        layout();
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
}
