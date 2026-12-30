package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.termux.R;
import com.termux.app.launcher.popup.LayerPopupWindow;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, qualifiers = "w411dp-h891dp-xxhdpi", application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class PaneButtonsTest {

    @Test
    public void popupStaysAnchoredInRtl() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        root.setId(R.id.window_layers_root);
        FrameLayout sheets = new FrameLayout(activity);
        sheets.setId(R.id.window_layer_sheets);
        View owner = new View(activity);
        owner.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(500, 200);
        at.leftMargin = 100;
        at.topMargin = 300;
        sheets.addView(owner, at);
        root.addView(sheets, new FrameLayout.LayoutParams(720, 1280));
        activity.setContentView(root, new ViewGroup.LayoutParams(720, 1280));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();

        float density = activity.getResources().getDisplayMetrics().density;
        TitleBar.Box bar = new TitleBar.Box(0f, 0f, 500f, 24f * density);
        TitleBar.Box pill = new TitleBar.Box(400f, 2f, 490f, 22f * density);
        TitleBar.Box box = TitleBar.buttons(500f, bar, pill, density, false, 4);
        int w = Math.round(box.width());

        assertEquals("a physical left, not START", Gravity.LEFT,
            Gravity.getAbsoluteGravity(PaneButtons.POPUP_GRAVITY, View.LAYOUT_DIRECTION_RTL)
                & Gravity.HORIZONTAL_GRAVITY_MASK);

        int[] origin = new int[2];
        owner.getLocationInWindow(origin);
        int x = origin[0] + Math.round(box.left);
        View content = new View(activity);
        LayerPopupWindow popup = new LayerPopupWindow(owner, content, w, Math.round(box.height()));
        popup.setAnimationStyle(0);
        popup.showAtLocation(owner, PaneButtons.POPUP_GRAVITY, x, origin[1] + Math.round(box.top));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();

        int[] sheetsAt = new int[2];
        sheets.getLocationInWindow(sheetsAt);
        View slab = (View) content.getParent();
        assertEquals("the slab stands at the computed x", x - sheetsAt[0], slab.getTranslationX(), 0.5f);
        float left = slab.getTranslationX() + sheetsAt[0];
        assertTrue("every action inside the viewport", left >= 0f && left + w <= 720f);
    }

    @Test
    public void externalDismissClearsPopupContent() throws Exception {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        View owner = new View(activity);
        root.addView(owner, new FrameLayout.LayoutParams(500, 200));
        activity.setContentView(root, new ViewGroup.LayoutParams(720, 1280));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        float density = activity.getResources().getDisplayMetrics().density;
        TitleBar.Box bar = new TitleBar.Box(0f, 0f, 500f, 24f * density);
        TitleBar.Box pill = new TitleBar.Box(400f, 2f, 490f, 22f * density);
        TitleBar.Box box = TitleBar.buttons(500f, bar, pill, density, false, 4);
        PaneButtons buttons = new PaneButtons(owner);
        buttons.show(box, pill, new TilingTabStrip.Button[] {TilingTabStrip.Button.CLOSE}, false, false, b -> { }, null);
        assertTrue(buttons.holdsContent());
        java.lang.reflect.Field f = PaneButtons.class.getDeclaredField("mPopup");
        f.setAccessible(true);
        android.widget.PopupWindow popup = (android.widget.PopupWindow) f.get(buttons);

        popup.dismiss();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();

        org.junit.Assert.assertFalse("Back or an outside tap released the slab, row and grow", buttons.holdsContent());
    }

    private Activity activity;
    private FrameLayout sheets;
    private View owner;

    private void layered(int ownerLeft, int ownerTop) {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        androidx.test.core.app.ApplicationProvider.getApplicationContext();
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(activity, false)
            .getSharedPreferences().edit().putBoolean(
                com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.KEY_TRMX_DESKTOP,
                true).commit();
        FrameLayout root = new FrameLayout(activity);
        root.setId(R.id.window_layers_root);
        sheets = new FrameLayout(activity);
        sheets.setId(R.id.window_layer_sheets);
        owner = new View(activity);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(500, 200);
        at.leftMargin = ownerLeft;
        at.topMargin = ownerTop;
        sheets.addView(owner, at);
        root.addView(sheets, new FrameLayout.LayoutParams(720, 1280));
        activity.setContentView(root, new ViewGroup.LayoutParams(720, 1280));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
    }

    private static void tap(View target, float x, float y) {
        long t = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        target.dispatchTouchEvent(down);
        android.view.MotionEvent up = android.view.MotionEvent.obtain(t, t + 40, android.view.MotionEvent.ACTION_UP, x, y, 0);
        target.dispatchTouchEvent(up);
        down.recycle();
        up.recycle();
    }

    private LayerPopupWindow popupOf(PaneButtons buttons) throws Exception {
        java.lang.reflect.Field f = PaneButtons.class.getDeclaredField("mPopup");
        f.setAccessible(true);
        return (LayerPopupWindow) f.get(buttons);
    }

    @Test
    public void tapInsideTabClosePillClosesTheTab() throws Exception {
        layered(100, 300);
        float density = activity.getResources().getDisplayMetrics().density;
        TitleBar.Box bar = new TitleBar.Box(0f, 0f, 500f, 24f * density);
        TitleBar.Box tab = new TitleBar.Box(100f, 0f, 300f, 24f * density);
        TitleBar.Box box = TitleBar.closePill(100f, 300f, 500f, bar, density, false);
        PaneButtons buttons = new PaneButtons(owner);
        final int[] pressed = {0};
        buttons.show(box, tab, new TilingTabStrip.Button[] {TilingTabStrip.Button.CLOSE_TAB}, false, false,
            b -> pressed[0]++, null);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertTrue(buttons.isShowing());
        View slot = (View) popupOf(buttons).getContentView().getParent();
        tap(sheets, slot.getX() + slot.getWidth() / 2f, slot.getY() + slot.getHeight() / 2f);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertEquals("the tap reached the Close button", 1, pressed[0]);
    }

    @Test
    public void popupBackgroundIsNotTheThemesSquare() throws Exception {
        layered(100, 300);
        float density = activity.getResources().getDisplayMetrics().density;
        TitleBar.Box bar = new TitleBar.Box(0f, 0f, 500f, 24f * density);
        TitleBar.Box box = TitleBar.closePill(100f, 300f, 500f, bar, density, false);
        PaneButtons buttons = new PaneButtons(owner);
        buttons.show(box, bar, new TilingTabStrip.Button[] {TilingTabStrip.Button.CLOSE_TAB}, false, false, b -> { }, null);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        LayerPopupWindow popup = popupOf(buttons);
        org.junit.Assert.assertNull("only the rounded glass draws", popup.getBackground());
        org.junit.Assert.assertNull("no square under the glass", ((View) popup.getContentView().getParent()).getBackground());
    }

    @Test
    public void rowFitsPopupAtFractionalDensity() {
        // 30dp and 2dp at 2.25x: 67.5 and 4.5 px round to 68 and 5 each, so four buttons need 287.
        assertEquals(287, PaneButtons.rowWidthPx(2.25f, 4));
        assertEquals(68, PaneButtons.rowWidthPx(2.25f, 1));
    }

    @Test
    public void titlebarButtonsFitOnPartiallyVisibleTile() throws Exception {
        // The tile's window is scrolled 300 px off the left edge: the slab still stands inside the pane.
        layered(-300, 300);
        float density = activity.getResources().getDisplayMetrics().density;
        TitleBar.Box bar = new TitleBar.Box(0f, 0f, 500f, 24f * density);
        TitleBar.Box pill = new TitleBar.Box(100f, 2f, 190f, 22f * density);
        TitleBar.Box box = TitleBar.buttons(500f, bar, pill, density, false, 4);
        PaneButtons buttons = new PaneButtons(owner);
        buttons.show(box, pill, new TilingTabStrip.Button[] {TilingTabStrip.Button.MINIMISE,
            TilingTabStrip.Button.MAXIMISE, TilingTabStrip.Button.FLOAT, TilingTabStrip.Button.CLOSE},
            false, false, b -> { }, null);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        View slot = (View) popupOf(buttons).getContentView().getParent();
        int[] at = new int[2];
        sheets.getLocationInWindow(at);
        float left = slot.getX() + at[0];
        assertTrue("left edge on screen: " + left, left >= 0f);
        assertTrue("right edge on screen", left + slot.getWidth() <= 720f);
        assertEquals(0, PaneButtons.fitLeft(-40, 40, 0, 720));
        assertEquals(680, PaneButtons.fitLeft(700, 40, 0, 720));
        assertEquals("a host that starts right of zero", 100, PaneButtons.fitLeft(20, 40, 100, 500));
    }

    @Test
    public void swipesIsLitWhileTheProgramGetsThemAndItsGlyphKeepsItsSize() throws Exception {
        layered(100, 300);
        float density = activity.getResources().getDisplayMetrics().density;
        TitleBar.Box bar = new TitleBar.Box(0f, 0f, 500f, 24f * density);
        TitleBar.Box pill = new TitleBar.Box(400f, 2f, 490f, 22f * density);
        TitleBar.Box box = TitleBar.buttons(500f, bar, pill, density, false, 2);
        PaneButtons buttons = new PaneButtons(owner);
        for (boolean toProgram : new boolean[] {false, true}) {
            buttons.show(box, pill, new TilingTabStrip.Button[] {TilingTabStrip.Button.SWIPES,
                TilingTabStrip.Button.CLOSE}, false, toProgram, b -> { }, null);
            java.lang.reflect.Field f = PaneButtons.class.getDeclaredField("mRow");
            f.setAccessible(true);
            ViewGroup row = (ViewGroup) f.get(buttons);
            android.widget.ImageView swipes = (android.widget.ImageView) row.getChildAt(0);
            android.widget.ImageView close = (android.widget.ImageView) row.getChildAt(1);
            assertEquals("lit: " + toProgram, toProgram,
                swipes.getBackground() instanceof android.graphics.drawable.InsetDrawable);
            assertEquals("its glyph is the size of the others", close.getPaddingLeft(), swipes.getPaddingLeft());
            assertEquals(close.getPaddingTop(), swipes.getPaddingTop());
            buttons.dismiss();
        }
    }

    @Test
    public void growStartsFromTheBoxTheSlabReallyFills() throws Exception {
        layered(-300, 300);
        float density = activity.getResources().getDisplayMetrics().density;
        TitleBar.Box bar = new TitleBar.Box(0f, 0f, 500f, 24f * density);
        TitleBar.Box pill = new TitleBar.Box(100f, 2f, 190f, 22f * density);
        TitleBar.Box box = TitleBar.buttons(500f, bar, pill, density, false, 4);
        PaneButtons buttons = new PaneButtons(owner);
        buttons.show(box, pill, new TilingTabStrip.Button[] {TilingTabStrip.Button.MINIMISE,
            TilingTabStrip.Button.MAXIMISE, TilingTabStrip.Button.FLOAT, TilingTabStrip.Button.CLOSE},
            false, false, b -> { }, null);
        java.lang.reflect.Field f = PaneButtons.class.getDeclaredField("mGrow");
        f.setAccessible(true);
        float[] grow = (float[]) f.get(buttons);
        View slot = (View) popupOf(buttons).getContentView().getParent();
        // The slab's left in the owner's coordinates (the owner stands at -300, the sheets at 0).
        float left = slot.getTranslationX() + 300f;
        float[] expected = TitleBar.growFrom(pill, new TitleBar.Box(left, box.top,
            left + PaneButtons.rowWidthPx(density, 4), box.top + box.height()));
        assertEquals(expected[0], grow[0], 0.01f);
        assertEquals(expected[2], grow[2], 1.5f);
    }

    @Test
    public void plainPopupStillShowsAndDismissesWithoutTrmx() throws Exception {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        View plainOwner = new View(activity);
        root.addView(plainOwner, new FrameLayout.LayoutParams(500, 200));
        activity.setContentView(root, new ViewGroup.LayoutParams(720, 1280));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        float density = activity.getResources().getDisplayMetrics().density;
        TitleBar.Box bar = new TitleBar.Box(0f, 0f, 500f, 24f * density);
        TitleBar.Box box = TitleBar.closePill(100f, 300f, 500f, bar, density, false);
        PaneButtons buttons = new PaneButtons(plainOwner);
        buttons.show(box, bar, new TilingTabStrip.Button[] {TilingTabStrip.Button.CLOSE_TAB}, false, false, b -> { }, null);
        assertTrue(buttons.isShowing());
        buttons.dismiss();
        org.junit.Assert.assertFalse(buttons.isShowing());
        org.junit.Assert.assertFalse(buttons.holdsContent());
    }

    @org.junit.Test
    public void moveAndRenameHaveTheirOwnGlyphsAndNames() {
        org.junit.Assert.assertEquals(com.termux.R.drawable.ic_drag_indicator_24,
            PaneButtons.glyphOf(TilingTabStrip.Button.MOVE));
        org.junit.Assert.assertEquals(com.termux.R.drawable.ic_rl_edit,
            PaneButtons.glyphOf(TilingTabStrip.Button.RENAME));
        org.junit.Assert.assertEquals(com.termux.R.string.tiling_header_move,
            PaneButtons.nameOf(TilingTabStrip.Button.MOVE, false, false));
        org.junit.Assert.assertEquals(com.termux.R.string.tiling_header_rename,
            PaneButtons.nameOf(TilingTabStrip.Button.RENAME, false, false));
    }

    private static android.view.MotionEvent multi(int action, int index, float[] xs, int[] ids) {
        android.view.MotionEvent.PointerProperties[] props = new android.view.MotionEvent.PointerProperties[xs.length];
        android.view.MotionEvent.PointerCoords[] coords = new android.view.MotionEvent.PointerCoords[xs.length];
        for (int i = 0; i < xs.length; i++) {
            props[i] = new android.view.MotionEvent.PointerProperties();
            props[i].id = ids[i];
            coords[i] = new android.view.MotionEvent.PointerCoords();
            coords[i].x = xs[i];
            coords[i].y = 10f;
        }
        int act = action | (index << android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT);
        return android.view.MotionEvent.obtain(0L, 0L, act, xs.length, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0);
    }

    @org.junit.Test
    public void secondPointerCannotCommitMove() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        View owner = new View(activity);
        PaneButtons buttons = new PaneButtons(owner);
        java.util.List<Integer> seen = new java.util.ArrayList<>();
        int[] began = {0};
        PaneButtons.MoveTouch touch = buttons.new MoveTouch(new PaneButtons.Drag() {
            @Override public void begin(float rawX, float rawY) { began[0]++; }
            @Override public void touch(android.view.MotionEvent ev) { seen.add(ev.getActionMasked()); }
        }, 4);
        View glyph = new View(activity);
        int[] one = {0};
        int[] two = {0, 1};
        touch.onTouch(glyph, multi(android.view.MotionEvent.ACTION_DOWN, 0, new float[] {10f}, one));
        touch.onTouch(glyph, multi(android.view.MotionEvent.ACTION_MOVE, 0, new float[] {60f}, one));
        assertEquals(1, began[0]);
        // A second finger comes and goes: it neither steers nor lifts the drop.
        touch.onTouch(glyph, multi(android.view.MotionEvent.ACTION_POINTER_DOWN, 1, new float[] {60f, 200f}, two));
        touch.onTouch(glyph, multi(android.view.MotionEvent.ACTION_POINTER_UP, 1, new float[] {60f, 200f}, two));
        assertEquals(java.util.Collections.singletonList(android.view.MotionEvent.ACTION_MOVE), seen);
        // The first finger leaving while another stays cancels the carry; nothing is dropped.
        touch.onTouch(glyph, multi(android.view.MotionEvent.ACTION_POINTER_DOWN, 1, new float[] {60f, 200f}, two));
        touch.onTouch(glyph, multi(android.view.MotionEvent.ACTION_POINTER_UP, 0, new float[] {60f, 200f}, two));
        assertEquals(android.view.MotionEvent.ACTION_CANCEL, (int) seen.get(seen.size() - 1));
        assertFalse(seen.contains(android.view.MotionEvent.ACTION_UP));
        // Whatever the remaining finger does afterwards is ignored.
        int before = seen.size();
        touch.onTouch(glyph, multi(android.view.MotionEvent.ACTION_MOVE, 0, new float[] {300f}, new int[] {1}));
        touch.onTouch(glyph, multi(android.view.MotionEvent.ACTION_UP, 0, new float[] {300f}, new int[] {1}));
        assertEquals(before, seen.size());
    }

    // Review 12-06: a popup dismissed mid-drag (Back, a touch outside) sent no UP and left the carry stuck.
    @Test
    public void abandoningALiveMoveCancelsItsCarry() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        PaneButtons buttons = new PaneButtons(new View(activity));
        java.util.List<Integer> seen = new java.util.ArrayList<>();
        PaneButtons.MoveTouch touch = buttons.new MoveTouch(new PaneButtons.Drag() {
            @Override public void begin(float rawX, float rawY) { }
            @Override public void touch(android.view.MotionEvent ev) { seen.add(ev.getActionMasked()); }
        }, 4);
        View glyph = new View(activity);
        int[] one = {0};
        touch.onTouch(glyph, multi(android.view.MotionEvent.ACTION_DOWN, 0, new float[] {10f}, one));
        touch.onTouch(glyph, multi(android.view.MotionEvent.ACTION_MOVE, 0, new float[] {60f}, one));
        touch.abandon();
        assertEquals(android.view.MotionEvent.ACTION_CANCEL, (int) seen.get(seen.size() - 1));
        // Abandoned once: a later abandon or a stray UP sends nothing more.
        int before = seen.size();
        touch.abandon();
        touch.onTouch(glyph, multi(android.view.MotionEvent.ACTION_UP, 0, new float[] {60f}, one));
        assertEquals(before, seen.size());
    }
}
