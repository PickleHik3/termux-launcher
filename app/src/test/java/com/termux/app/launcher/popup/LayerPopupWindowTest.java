package com.termux.app.launcher.popup;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.PopupWindow;

import com.termux.R;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * A popup in the sheets layer answers what its callers ask of a {@code PopupWindow}: it stands in
 * the layer, moves by translation, passes outside touches on as a window did, and leaves no card
 * behind on any dismissal path.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, qualifiers = "w411dp-h891dp-xxhdpi", application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class LayerPopupWindowTest {

    private ActivityController<Activity> controller;
    private Activity activity;
    private FrameLayout sheets;
    private View owner;

    @Before
    public void setUp() {
        controller = Robolectric.buildActivity(Activity.class).setup();
        activity = controller.get();
        FrameLayout root = new FrameLayout(activity);
        root.setId(R.id.window_layers_root);
        sheets = new FrameLayout(activity);
        sheets.setId(R.id.window_layer_sheets);
        owner = new View(activity);
        sheets.addView(owner, new FrameLayout.LayoutParams(100, 100));
        root.addView(sheets, new FrameLayout.LayoutParams(720, 1280));
        activity.setContentView(root, new ViewGroup.LayoutParams(720, 1280));
        idle();
    }

    @After
    public void tearDown() {
        if (controller != null) controller.close();
    }

    /** A card with a field in it: the launcher's own keyboard beneath types into it, and any other press closes it. */
    @Test
    public void aPressOnWhatItLeavesBeneathGoesThereAndTheCardStays() {
        LayerPopupWindow popup = new LayerPopupWindow(owner, new View(activity), 200, 120);
        popup.setAnimationStyle(0);
        popup.setFocusable(true);
        popup.setBeneath((rawX, rawY) -> rawY > 900);
        popup.showAtLocation(owner, Gravity.TOP | Gravity.LEFT, 40, 300);
        idle();
        long now = SystemClock.uptimeMillis();
        for (float y : new float[] {1000, 200}) {
            MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 500, y, 0);
            boolean taken = sheets.dispatchTouchEvent(down);
            down.recycle();
            assertEquals("at " + y, y < 900, taken);
            MotionEvent up = MotionEvent.obtain(now, now + 10, MotionEvent.ACTION_UP, 500, y, 0);
            sheets.dispatchTouchEvent(up);
            up.recycle();
            idle();
            assertEquals("at " + y, y > 900, popup.isShowing());
        }
    }

    /** A card with a page of its own in it, such as all chats being selected: Back leaves that first. */
    @Test
    public void backIsAStepInTheCardAsLongAsItHasOne() {
        LayerPopupWindow popup = new LayerPopupWindow(owner, new View(activity), 200, 120);
        popup.setAnimationStyle(0);
        popup.showAtLocation(owner, Gravity.TOP | Gravity.LEFT, 40, 300);
        idle();
        int[] steps = {1};
        popup.setOnBack(() -> steps[0]-- > 0);
        popup.back();
        idle();
        assertTrue(popup.isShowing());
        popup.back();
        idle();
        assertFalse(popup.isShowing());
    }

    @Test
    public void itStandsInTheSheetsLayerAtTheWindowsCoordinates() {
        View content = new View(activity);
        LayerPopupWindow popup = new LayerPopupWindow(owner, content, 200, 120);
        popup.setAnimationStyle(0);
        popup.showAtLocation(owner, Gravity.TOP | Gravity.LEFT, 40, 300);
        idle();

        assertTrue(popup.isShowing());
        assertEquals("the frame joins the sheets host", 2, sheets.getChildCount());
        View slot = popup.slotForTest();
        assertSame(slot, content.getParent());
        int[] at = new int[2];
        sheets.getLocationInWindow(at);
        assertEquals(40f - at[0], slot.getTranslationX(), 0f);
        assertEquals(300f - at[1], slot.getTranslationY(), 0f);
        assertEquals(200, slot.getWidth());
        assertEquals(120, slot.getHeight());
    }

    @Test
    public void aPopupStandsAboveASheetAddedAfterTheRenameChip() {
        View chip = new View(activity);
        chip.setId(R.id.terminal_rename_chip_host);
        sheets.addView(chip);
        // Overview joins the sheets layer at runtime, after the chip.
        View overview = new View(activity);
        sheets.addView(overview, new FrameLayout.LayoutParams(720, 1280));

        LayerPopupWindow popup = shown(200, 120);

        View frame = (View) popup.slotForTest().getParent();
        assertSame("on top of everything there", frame, sheets.getChildAt(sheets.getChildCount() - 1));
        assertTrue(sheets.indexOfChild(frame) > sheets.indexOfChild(overview));
    }

    @Test
    public void theOrderIsFixedWhenThePopupShows() {
        LayerPopupWindow popup = shown(200, 120);
        View later = new View(activity);
        sheets.addView(later, new FrameLayout.LayoutParams(720, 1280));

        View frame = (View) popup.slotForTest().getParent();
        assertTrue("a view added after the show stands over the popup",
            sheets.indexOfChild(later) > sheets.indexOfChild(frame));
    }

    @Test
    public void theRenameChipStaysOverAPopupWhenItIsLast() {
        View chip = new View(activity);
        chip.setId(R.id.terminal_rename_chip_host);
        sheets.addView(chip);

        LayerPopupWindow popup = shown(200, 120);

        View frame = (View) popup.slotForTest().getParent();
        assertTrue(sheets.indexOfChild(frame) < sheets.indexOfChild(chip));
    }

    @Test
    public void anUpdateMovesTheCardWithoutALayout() {
        LayerPopupWindow popup = shown(200, 120);
        View slot = popup.slotForTest();
        assertFalse(slot.isLayoutRequested());

        popup.update(80, 500, -1, -1);

        int[] at = new int[2];
        sheets.getLocationInWindow(at);
        assertEquals(80f - at[0], slot.getTranslationX(), 0f);
        assertEquals(500f - at[1], slot.getTranslationY(), 0f);
        assertFalse("a move is a translation", slot.isLayoutRequested());
    }

    @Test
    public void anOutsideTouchIsToldAsOutsideAndPassesOn() {
        LayerPopupWindow popup = shown(200, 120);
        // As a window: only an outside-touchable popup watches touches outside it.
        popup.setOutsideTouchable(true);
        List<Integer> told = new ArrayList<>();
        popup.setTouchInterceptor((v, event) -> {
            told.add(event.getActionMasked());
            return true;   // the guard keeps it open
        });

        boolean taken = touch(popup, 600f, 1200f);

        assertFalse("the touch goes on to what is beneath", taken);
        assertEquals(1, told.size());
        assertEquals(MotionEvent.ACTION_OUTSIDE, (int) told.get(0));
        assertTrue(popup.isShowing());
    }

    @Test
    public void anOutsideTouchDismissesAnOutsideTouchablePopup() {
        LayerPopupWindow popup = shown(200, 120);
        popup.setOutsideTouchable(true);
        int[] dismissed = new int[1];
        popup.setOnDismissListener(() -> dismissed[0]++);

        touch(popup, 600f, 1200f);
        idle();

        assertFalse(popup.isShowing());
        assertEquals(1, dismissed[0]);
        assertEquals("the card left the layer", 1, sheets.getChildCount());
    }

    @Test
    public void aTouchOnTheCardIsTheCards() {
        LayerPopupWindow popup = shown(200, 120);
        popup.setOutsideTouchable(true);
        int[] at = new int[2];
        sheets.getLocationInWindow(at);
        boolean taken = touch(popup, 40f - at[0] + 10f, 300f - at[1] + 10f);
        assertTrue(taken);
        assertTrue(popup.isShowing());
    }

    @Test
    public void pausingTheActivityTakesTheCardAway() {
        LayerPopupWindow popup = shown(200, 120);
        controller.pause();
        idle();
        assertFalse(popup.isShowing());
        assertEquals(1, sheets.getChildCount());
    }

    @Test
    public void theHostGoingAwayTellsTheListenerAndLeavesNoCard() {
        LayerPopupWindow popup = shown(200, 120);
        int[] dismissed = new int[1];
        popup.setOnDismissListener(() -> dismissed[0]++);
        ((ViewGroup) sheets.getParent()).removeView(sheets);
        idle();
        assertFalse(popup.isShowing());
        assertEquals(1, dismissed[0]);
        assertEquals(1, sheets.getChildCount());
    }

    @Test
    public void aDismissedPopupShowsAgain() {
        LayerPopupWindow popup = shown(200, 120);
        popup.dismiss();
        idle();
        popup.showAtLocation(owner, Gravity.TOP | Gravity.LEFT, 0, 0);
        idle();
        assertTrue(popup.isShowing());
        assertEquals(2, sheets.getChildCount());
    }

    @Test
    public void aPopupThatIsNotFocusableKeepsFocusOutOfTheCard() {
        View content = new View(activity);
        content.setFocusable(true);
        content.setFocusableInTouchMode(true);
        LayerPopupWindow popup = new LayerPopupWindow(owner, content, 200, 120);
        popup.setAnimationStyle(0);
        popup.showAtLocation(owner, Gravity.TOP | Gravity.LEFT, 0, 0);
        idle();
        assertFalse(content.requestFocus());

        popup.setFocusable(true);
        popup.update();
        assertTrue(content.requestFocus());
        popup.dismiss();
        assertFalse(content.isFocused());
    }

    @Test
    public void theGlassIsSolidWithoutALivePicture() {
        PopupGlass.Look look = new PopupGlass.Look(60, 12, 0, 24f, 0x00336699);
        // Off glass, so the Look's opacity is worn as it is.
        PopupGlass glass = new PopupGlass(activity, new View(activity), look, false);
        assertFalse(glass.isLive());
        assertEquals(0xFF336699, glass.fillColorForTest());
        glass.setLiveForTest(true);
        assertEquals(0x99336699, glass.fillColorForTest());
        glass.setLiveForTest(false);
        assertEquals(0xFF336699, glass.fillColorForTest());
    }

    @Test
    public void aSlabThatAsksForLiveWithNoRecorderIsTheSolidCard() {
        PopupGlass.Look look = new PopupGlass.Look(60, 12, 0, 24f, 0x00336699);
        PopupGlass glass = new PopupGlass(activity, owner, look, true);
        LayerPopupWindow popup = new LayerPopupWindow(owner, glass.root(), 200, 120);
        popup.setAnimationStyle(0);
        popup.showAtLocation(owner, Gravity.TOP | Gravity.LEFT, 0, 0);
        idle();
        assertFalse(glass.isLive());
        assertEquals(0xFF336699, glass.fillColorForTest());
        assertNotEquals(0, glass.root().getChildCount());
        popup.dismiss();
        idle();
        assertFalse("its picture and entry go with it", glass.root().isAttachedToWindow());
    }

    /**
     * A slab left to wrap (the status popover) is as big as what is in it: its Live picture is a
     * whole window's, and once stretched the card down to the Dock (2026-12-17).
     */
    @Test
    public void aWrappingSlabTakesItsContentsSizeNotItsPictures() {
        PopupGlass.Look look = new PopupGlass.Look(60, 12, 0, 24f, 0x00336699);
        PopupGlass glass = new PopupGlass(activity, owner, look, PopupGlassPolicy.Kind.LIVE);
        android.widget.ImageView picture = (android.widget.ImageView) glass.root().getChildAt(0);
        picture.setImageBitmap(android.graphics.Bitmap.createBitmap(720, 1280,
            android.graphics.Bitmap.Config.ALPHA_8));
        View content = new View(activity);
        glass.root().addView(content, new FrameLayout.LayoutParams(300, 140));

        glass.root().measure(View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));

        assertEquals(140, glass.root().getMeasuredHeight());
        assertEquals("the picture fills the card it stands in", 140, picture.getMeasuredHeight());
    }

    @Test
    public void theWindowGivesAPressOnTheCardToThePopupsWhole() {
        LayerPopupWindow popup = shown(200, 120);
        int[] at = new int[2];
        popup.slotForTest().getLocationInWindow(at);
        LayerPopups.Stream stream = new LayerPopups.Stream();
        View window = owner.getRootView();

        assertTrue(stream.claims(window, event(MotionEvent.ACTION_DOWN, at[0] + 5f, at[1] + 5f)));
        assertTrue("the whole stream", stream.claims(window,
            event(MotionEvent.ACTION_MOVE, 2000f, 2000f)));
        assertTrue(stream.claims(window, event(MotionEvent.ACTION_UP, 2000f, 2000f)));
        assertFalse("the next stream is asked again", stream.claims(window,
            event(MotionEvent.ACTION_MOVE, at[0] + 5f, at[1] + 5f)));
    }

    @Test
    public void aPressTheWindowKeepsIsToldAsOutsideOnce() {
        LayerPopupWindow popup = shown(200, 120);
        popup.setOutsideTouchable(true);
        List<Integer> told = new ArrayList<>();
        popup.setTouchInterceptor((v, e) -> {
            told.add(e.getActionMasked());
            return true;
        });
        MotionEvent down = event(MotionEvent.ACTION_DOWN, 700f, 1250f);
        assertFalse(new LayerPopups.Stream().claims(owner.getRootView(), down));
        // The same press reaching the frame afterwards is not told twice.
        View frame = (View) popup.slotForTest().getParent();
        frame.dispatchTouchEvent(down);
        assertEquals(1, told.size());
        assertEquals(MotionEvent.ACTION_OUTSIDE, (int) told.get(0));
    }

    @Test
    public void aDismissAfterTheOwnerWasDetachedLeavesNoPopupInTheWindowsRegistry() {
        LayerPopupWindow popup = shown(200, 120);
        LayerPopups popups = LayerPopups.of(owner);
        assertEquals(1, popups.showingCountForTest());

        ((ViewGroup) sheets.getParent()).removeView(sheets);
        popup.dismiss();

        assertEquals("removed from the registry it joined", 0, popups.showingCountForTest());
    }

    @Test
    public void aModalPopupTakesEveryPressAndTheFocusAndBackClosesIt() {
        View field = new View(activity);
        field.setFocusable(true);
        field.setFocusableInTouchMode(true);
        owner.setFocusable(true);
        owner.setFocusableInTouchMode(true);
        owner.requestFocus();
        LayerPopupWindow popup = new LayerPopupWindow(owner, field, 200, 120);
        popup.setAnimationStyle(0);
        popup.setFocusable(true);
        popup.showAtLocation(owner, Gravity.TOP | Gravity.LEFT, 40, 300);
        idle();
        LayerPopups popups = LayerPopups.of(owner);

        assertTrue("the card holds the focus, so keys and Back reach it", field.isFocused());
        assertTrue(popups.anyFocusableOpen());
        assertTrue(new LayerPopups.Stream().claims(owner.getRootView(),
            event(MotionEvent.ACTION_DOWN, 700f, 1250f)));
        assertTrue(popups.blocksPress(700f, 1250f));

        assertTrue(popups.onBack());
        assertFalse(popup.isShowing());
        assertFalse(popups.anyFocusableOpen());
        assertTrue("the focus goes back", owner.isFocused());
        assertFalse(popups.onBack());
    }

    @Test
    public void backClosesTheNewestMenuCardEvenWhenItLeavesTheKeysToThePage() {
        LayerPopupWindow menu = new LayerPopupWindow(owner, new View(activity), 200, 120);
        menu.setAnimationStyle(0);
        menu.setOutsideTouchable(true);
        menu.showAtLocation(owner, Gravity.TOP | Gravity.LEFT, 40, 300);
        LayerPopupWindow beside = new LayerPopupWindow(owner, new View(activity), 200, 120);
        beside.setAnimationStyle(0);
        beside.setOutsideTouchable(true);
        beside.showAtLocation(owner, Gravity.TOP | Gravity.LEFT, 260, 300);
        idle();
        LayerPopups popups = LayerPopups.of(owner);

        assertFalse("a menu card leaves the keys to the page", popups.anyFocusableOpen());
        assertTrue(popups.onBack());
        assertFalse("the newest goes first", beside.isShowing());
        assertTrue(menu.isShowing());
        assertTrue(popups.onBack());
        assertFalse(menu.isShowing());
        assertFalse("nothing left for Back", popups.onBack());
    }

    @Test
    public void aModalPopupNamesItselfToAScreenReader() {
        LayerPopupWindow popup = new LayerPopupWindow(owner, new View(activity), 200, 120);
        popup.setAnimationStyle(0);
        popup.setFocusable(true);
        popup.showAtLocation(owner, Gravity.TOP | Gravity.LEFT, 0, 0);
        idle();
        View frame = (View) popup.slotForTest().getParent();
        assertEquals(activity.getString(R.string.layer_popup_a11y_pane),
            androidx.core.view.ViewCompat.getAccessibilityPaneTitle(frame));
    }

    @Test
    public void untouchableMidStreamTheCardIsCancelled() {
        List<Integer> seen = new ArrayList<>();
        View content = new View(activity) {
            @Override public boolean dispatchTouchEvent(MotionEvent e) {
                seen.add(e.getActionMasked());
                return true;
            }
        };
        LayerPopupWindow popup = new LayerPopupWindow(owner, content, 200, 120);
        popup.setAnimationStyle(0);
        popup.showAtLocation(owner, Gravity.TOP | Gravity.LEFT, 40, 300);
        idle();
        int[] at = new int[2];
        popup.slotForTest().getLocationInWindow(at);
        int[] frameAt = new int[2];
        ((View) popup.slotForTest().getParent()).getLocationInWindow(frameAt);
        touch(popup, at[0] - frameAt[0] + 5f, at[1] - frameAt[1] + 5f);

        popup.setTouchable(false);
        popup.update();

        assertEquals(MotionEvent.ACTION_CANCEL, (int) seen.get(seen.size() - 1));
    }

    @Test
    public void theKeyboardMovingPlacesTheOpenPopupsAgain() {
        LayerPopupWindow popup = shown(200, 120);
        int[] runs = new int[1];
        popup.setOnImeMoved(() -> runs[0]++);
        LayerPopups popups = LayerPopups.of(owner);
        popups.onImeMoved(800, 2400);
        assertEquals(1, runs[0]);
        assertEquals(1600, popups.imeTopInWindow());
        assertEquals(1600, LayerPopups.imeTopInWindow(owner));
        popups.onImeMoved(0, 2400);
        assertEquals(Integer.MAX_VALUE, popups.imeTopInWindow());
        popup.dismiss();
        popups.onImeMoved(800, 2400);
        assertEquals("a dismissed popup is not asked", 2, runs[0]);
    }

    @Test
    public void aCardStandsAboveTheKeyboardOnlyWhenItWouldReachUnderIt() {
        assertEquals(300, LayerPopups.topAboveIme(300, 200, Integer.MAX_VALUE, 0));
        assertEquals(300, LayerPopups.topAboveIme(300, 200, 500, 0));
        assertEquals(1400, LayerPopups.topAboveIme(1500, 200, 1600, 0));
        assertEquals("never above the top", 50, LayerPopups.topAboveIme(1500, 2000, 1600, 50));
    }

    @Test
    public void aPopupOverAWindowIsAFillAndOverTheWallpaperWearsTheLook() {
        // A window's glass in the pages; the menu opens from a view in the pages beside it.
        FrameLayout root = (FrameLayout) sheets.getParent();
        FrameLayout pages = new FrameLayout(activity);
        pages.setId(R.id.activity_termux_root_relative_layout);
        root.addView(pages, 0, new FrameLayout.LayoutParams(720, 1280));
        View pane = new View(activity);
        pages.addView(pane, new FrameLayout.LayoutParams(720, 600));
        View anchor = new View(activity);
        pages.addView(anchor, new FrameLayout.LayoutParams(10, 10, Gravity.BOTTOM));
        com.termux.app.glass.GlassService glass = new com.termux.app.glass.GlassService(null);
        com.termux.app.glass.GlassService.install(activity.getWindow().getDecorView(), glass);
        glass.declare("pane", java.util.Collections.singletonList(new com.termux.app.glass.GlassEntry(
            "pane", pane, com.termux.app.glass.GlassKind.LIVE, 1)), false);
        // A view registered over the whole page that shows glass only in a tab elsewhere (the
        // pane controls): over the rest of it is the wallpaper.
        View tabbed = new TabbedGlass(activity);
        pages.addView(tabbed, new FrameLayout.LayoutParams(720, 1280));
        glass.declare("tabbed", java.util.Collections.singletonList(new com.termux.app.glass.GlassEntry(
            "tabbed", tabbed, com.termux.app.glass.GlassKind.WALLPAPER, 1)), false);
        idle();

        assertEquals("over the window: 85%", Math.round(255 * 0.85f), fillAlphaOfPopupAt(anchor, 100));
        assertEquals("over the wallpaper: the Look's 20%", Math.round(255 * 0.2f),
            fillAlphaOfPopupAt(anchor, 900));
    }

    // ------------------------------------------------------------------ helpers

    private static MotionEvent event(int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        return MotionEvent.obtain(now, now, action, x, y, 0);
    }

    /** A view whose glass is a tab in its top 40 px. */
    private static final class TabbedGlass extends View implements com.termux.app.glass.GlassService.Shape {
        TabbedGlass(android.content.Context context) {
            super(context);
        }

        @Override
        public boolean showsGlassAt(float x, float y) {
            return y < 40;
        }
    }

    /** The fill alpha of a Prism-thin (20%) popup opened from {@code anchor} and placed at {@code y}. */
    private int fillAlphaOfPopupAt(View anchor, int y) {
        PopupGlass glass = new PopupGlass(activity, anchor,
            new PopupGlass.Look(20, 0, 0, 24f, 0x00336699), PopupGlassPolicy.Kind.CLEAR);
        LayerPopupWindow popup = new LayerPopupWindow(anchor, glass.root(), 200, 120);
        popup.setAnimationStyle(0);
        popup.showAtLocation(anchor, Gravity.TOP | Gravity.LEFT, 40, y);
        idle();
        int alpha = glass.fillColorForTest() >>> 24;
        popup.dismiss();
        idle();
        return alpha;
    }

    private LayerPopupWindow shown(int width, int height) {
        LayerPopupWindow popup = new LayerPopupWindow(owner, new View(activity), width, height);
        popup.setAnimationStyle(0);
        popup.showAtLocation(owner, Gravity.TOP | Gravity.LEFT, 40, 300);
        idle();
        return popup;
    }

    /** A press at {@code (x, y)} of the layer frame, as the host hands it on. */
    private boolean touch(PopupWindow popup, float x, float y) {
        View frame = (View) ((LayerPopupWindow) popup).slotForTest().getParent();
        long now = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0);
        boolean taken = frame.dispatchTouchEvent(down);
        down.recycle();
        return taken;
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void aClearSlabWearsTheLooksOpacityAndTakesNoPicture() {
        PopupGlass.Look look = new PopupGlass.Look(4, 0, 0, 24f, 0x00336699);
        PopupGlass glass = new PopupGlass(activity, new View(activity), look, PopupGlassPolicy.Kind.CLEAR);
        assertFalse(glass.isLive());
        assertEquals("Prism's 4%", 0x0A336699, glass.fillColorForTest());
        glass.setLiveForTest(false);
        assertEquals("a detach keeps it clear", 0x0A336699, glass.fillColorForTest());
    }
}
