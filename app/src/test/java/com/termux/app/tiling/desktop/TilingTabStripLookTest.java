package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import com.termux.app.tiling.TilingStack;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
// Real text widths: the bar's name is cut to what fits.
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TilingTabStripLookTest {

    private static TilingTabStrip strip() {
        View host = new View(ApplicationProvider.getApplicationContext());
        return new TilingTabStrip(host, new TilingTabStrip.Listener() {
            @Override public void onTabPressed(long paneId) { }
            @Override public void onTabHeld(long paneId, float rawX, float rawY) { }
            @Override public void onGripHeld(long shownId, float rawX, float rawY) { }
            @Override public void onButton(long shownId, @NonNull TilingTabStrip.Button button,
                                           @NonNull Rect anchor) { }
            @Override public void onTabMove(long paneId, int step) { }
            @Override public void onTabDetach(long paneId) { }
        }, 0xFFFFFFFF, 0xFF3366CC);
    }

    @Test public void thePinMarkIsResolvedWhenThePinStateChangesNotOnTheFirstDraw() {
        TilingTabStrip strip = laidOut(600);
        strip.set(tabs("vim"), 1, false);
        assertFalse(strip.pinMarkReady());
        assertTrue(strip.setPinned(true));
        assertTrue("ready before any draw", strip.pinMarkReady());
        assertTrue(strip.setPinned(false));
        assertFalse(strip.pinMarkReady());
    }

    /** A pane that grows or narrows on the screen before it is laid out has its bar to its edge, the pill there. */
    @Test public void theBarRunsToTheEdgeAPaneIsShownAt() {
        TilingTabStrip strip = laidOut(600);
        strip.setLook(0f, 100, 0xFF202020);
        strip.set(tabs("vim"), 1, false);
        strip.prepare();
        TitleBar.Box pill = strip.pillBox();
        int y = Math.round(pill.centerY());
        int pillAt = Math.round((pill.left + pill.right) / 2f);
        android.graphics.Bitmap rest = drawn(strip, 0f);
        int pillColour = rest.getPixel(pillAt, y);
        int barColour = rest.getPixel(pillAt - 100, y);
        assertFalse("the pill stands out", pillColour == barColour);

        android.graphics.Bitmap wide = drawn(strip, 200f);
        assertEquals("the pill at the new edge", pillColour, wide.getPixel(pillAt + 200, y));
        assertEquals("the bar where it stood", barColour, wide.getPixel(pillAt, y));
        assertEquals("and past it", barColour, wide.getPixel(Math.round(pill.right) + 200 + 4, y));
        assertEquals("narrower", pillColour, drawn(strip, -200f).getPixel(pillAt - 200, y));
    }

    /** A group's tabs share the width a pane gains or loses on the screen, as they will once it is laid out. */
    @Test public void aGroupsTabsShareTheWidthAPaneIsShownAt() {
        int y = 4;
        for (int grown : new int[] {200, -200}) {
            TilingTabStrip strip = laidOut(600);
            strip.setLook(0f, 100, 0xFF202020);
            strip.set(tabs("vim", "top"), 2, false);
            strip.prepare();
            TilingTabStrip after = laidOut(600 + grown);
            after.setLook(0f, 100, 0xFF202020);
            after.set(tabs("vim", "top"), 2, false);
            after.prepare();
            android.graphics.Bitmap shown = drawn(strip, grown);
            android.graphics.Bitmap laid = drawn(after, 0f);
            for (int x = 2; x < 598 + grown; x += 2) {
                assertEquals("at " + x + " of " + (600 + grown), laid.getPixel(x, y), shown.getPixel(x, y));
            }
        }
    }

    private static android.graphics.Bitmap drawn(@NonNull TilingTabStrip strip, float grownPx) {
        android.graphics.Bitmap out = android.graphics.Bitmap.createBitmap(900, 200,
            android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(out);
        strip.draw(canvas, grownPx);
        assertTrue("what is drawn after it stands where it should", canvas.getMatrix().isIdentity());
        return out;
    }

    @Test public void drawAndHitTestsOnlyReadTheLayoutPreparedWhenInputsChange() {
        TilingTabStrip strip = laidOut(600);
        strip.set(tabs("one", "two", "three"), 2, false);
        strip.prepare();
        int laid = strip.layoutCount();
        assertTrue("the inputs' change laid it out", laid > 0);
        android.graphics.Canvas canvas = new android.graphics.Canvas(
            android.graphics.Bitmap.createBitmap(600, 200, android.graphics.Bitmap.Config.ARGB_8888));

        strip.draw(canvas);
        strip.takesTouch(10f, 10f);
        strip.touchRects(600f, new float[4], 0);
        strip.insertionAt(100f);

        assertEquals("draw and hit tests laid nothing out", laid, strip.layoutCount());
        strip.set(tabs("one", "two"), 1, false);
        strip.draw(canvas);
        assertEquals("a change not yet prepared is not laid out by drawing", laid, strip.layoutCount());
        strip.prepare();
        assertEquals(laid + 1, strip.layoutCount());
    }

    @Test public void aNewCornerOpacityOrTintChangesTheLook() {
        TilingTabStrip strip = strip();
        strip.setLook(24f, 60, 0xFF101010);
        assertTrue(strip.setLook(12f, 60, 0xFF101010));
        assertTrue(strip.setLook(12f, 90, 0xFF101010));
        assertTrue(strip.setLook(12f, 90, 0xFF203040));
        assertFalse(strip.setLook(12f, 90, 0xFF203040));
    }

    @Test public void theBarWearsThePanesTintAStepStronger() {
        TilingTabStrip strip = strip();
        strip.setLook(12f, 40, 0xFF203040);
        int colour = strip.barColour();
        assertEquals(0x203040, colour & 0xFFFFFF);
        assertEquals(PaneLook.glassAlpha(40) + TilingTabStrip.BAR_TINT_STEP, colour >>> 24);
        assertEquals("never past opaque", 255, TilingTabStrip.barAlpha(100));
    }

    private static TilingTabStrip laidOut(int width) {
        TilingTabStrip strip = strip();
        hostOf(strip).layout(0, 0, width, 200);
        return strip;
    }

    private static View hostOf(TilingTabStrip strip) {
        try {
            java.lang.reflect.Field f = TilingTabStrip.class.getDeclaredField("mHost");
            f.setAccessible(true);
            return (View) f.get(strip);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static java.util.List<TilingTabStrip.Tab> tabs(String... names) {
        java.util.List<TilingTabStrip.Tab> out = new java.util.ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            out.add(new TilingTabStrip.Tab(i + 1, com.termux.app.tiling.PaneKind.SHELL, names[i], null, null));
        }
        return out;
    }

    @Test public void aSolePaneShowsItsNameFocusedOrNot() {
        TilingTabStrip strip = laidOut(600);
        strip.set(tabs("vim"), 1, false);
        assertEquals("vim", strip.barName());
        strip.setFocused(true);
        assertEquals("vim", strip.barName());
    }

    @Test public void aLongNameEndsInAnEllipsisBeforeThePill() {
        TilingTabStrip strip = laidOut(160);
        strip.set(tabs("a-very-long-program-title-that-cannot-fit-in-a-narrow-window"), 1, false);
        String shown = strip.barName();
        assertTrue(shown != null && shown.endsWith(TabLabels.ELLIPSIS));
    }

    @Test public void aTabGroupShowsTabsNotAName() {
        TilingTabStrip strip = laidOut(600);
        strip.set(tabs("vim", "htop"), 1, false);
        assertTrue(strip.barName() == null);
        assertEquals(2, strip.tabCount());
    }

    @Test public void theBarIsTheTopBandAndMovesToTheBottomWhenAsked() {
        TilingTabStrip strip = laidOut(600);
        strip.set(tabs("vim"), 1, false);
        strip.prepare();
        float bar = strip.heightPx();
        assertTrue(strip.takesTouch(10f, 1f));
        assertFalse("the content is the window's", strip.takesTouch(10f, bar + 1f));
        assertTrue(strip.setAtBottom(true));
        assertTrue(strip.atBottom());
        strip.prepare();
        assertFalse(strip.takesTouch(10f, 1f));
        assertTrue(strip.takesTouch(10f, 199f));
        assertEquals(200f - bar, strip.barBox().top, 0.5f);
    }

    @Test public void thePillTakesTheBarsRightEnd() {
        TilingTabStrip strip = laidOut(600);
        strip.set(tabs("vim"), 1, false);
        TitleBar.Box pill = strip.pillBox();
        assertTrue(pill.right < 600f);
        assertEquals(TabStripLayout.ON_GRIP, strip.partAt(pill.centerX()));
        assertEquals("a hold on the pill lifts the window", 1L, strip.holdTargetAt(pill.centerX()));
    }

    @Test public void aHoldOnATabLiftsThatTab() {
        TilingTabStrip strip = laidOut(600);
        strip.set(tabs("vim", "htop"), 1, false);
        Rect second = new Rect();
        strip.tabBounds(1, second);
        assertEquals(TabStripLayout.ON_TAB, strip.partAt(second.exactCenterX()));
        assertEquals(2L, strip.holdTargetAt(second.exactCenterX()));
        assertTrue(strip.holdTargetAt(-50f) != TilingStack.NO_PANE);
    }

    @Test public void theScreenReaderFindsThePillsFourButtons() {
        TilingTabStrip strip = laidOut(600);
        strip.set(tabs("vim"), 1, false);
        assertEquals(4, strip.controlCount());
        assertEquals(TilingTabStrip.Button.MINIMISE, strip.control(0));
        assertEquals(TilingTabStrip.Button.MAXIMISE, strip.control(1));
        assertEquals(TilingTabStrip.Button.FLOAT, strip.control(2));
        assertEquals(TilingTabStrip.Button.CLOSE, strip.control(3));
        Rect slot = new Rect();
        strip.controlBounds(3, slot);
        assertEquals(600, slot.right);
    }

    @Test public void aTilesPillLeadsWithSwipesWhileItsProgramReadsTheMouse() {
        Boolean[] toProgram = {null};
        View host = new View(ApplicationProvider.getApplicationContext());
        TilingTabStrip strip = new TilingTabStrip(host, new TilingTabStrip.Listener() {
            @Override public void onTabPressed(long paneId) { }
            @Override public void onTabHeld(long paneId, float rawX, float rawY) { }
            @Override public void onGripHeld(long shownId, float rawX, float rawY) { }
            @Override public void onButton(long shownId, @NonNull TilingTabStrip.Button button,
                                           @NonNull Rect anchor) { }
            @Override public void onTabMove(long paneId, int step) { }
            @Override public void onTabDetach(long paneId) { }
            @Override public Boolean swipesToProgram(long paneId) { return toProgram[0]; }
        }, 0xFFFFFFFF, 0xFF3366CC);
        host.layout(0, 0, 600, 200);
        strip.set(tabs("vim"), 1, false);
        assertEquals("nothing to choose", 4, strip.controlCount());
        toProgram[0] = false;
        assertEquals(5, strip.controlCount());
        assertEquals(TilingTabStrip.Button.SWIPES, strip.control(0));
        assertEquals("Close stays at the end", TilingTabStrip.Button.CLOSE, strip.control(4));
        strip.setActions(true, false);
        assertEquals("a Float keeps its own swipes", TilingTabStrip.Button.MINIMISE, strip.control(0));
    }

    @Test public void aLinuxAppWindowsPillLeadsWithSettingsATerminalsDoesNot() {
        TilingTabStrip strip = laidOut(600);
        java.util.List<TilingTabStrip.Tab> app = new java.util.ArrayList<>();
        app.add(new TilingTabStrip.Tab(1, com.termux.app.tiling.PaneKind.LINUX_APP, "Firefox", null, null));
        strip.set(app, 1, false);
        assertEquals(5, strip.controlCount());
        assertEquals(TilingTabStrip.Button.SETTINGS, strip.control(0));
        assertEquals(TilingTabStrip.Button.CLOSE, strip.control(4));
        strip.setActions(true, true);
        assertEquals("a Home Float's pill keeps it too", TilingTabStrip.Button.SETTINGS, strip.control(0));
        assertEquals(3, strip.controlCount());
        strip.setActions(false, false);
        strip.set(tabs("vim"), 1, false);
        assertEquals(4, strip.controlCount());
        assertEquals(TilingTabStrip.Button.MINIMISE, strip.control(0));
    }

    @Test public void onlyLinuxAppsAndTheDisplayHaveSettings() {
        assertTrue(TilingTabStrip.hasSettings(com.termux.app.tiling.PaneKind.LINUX_APP));
        assertTrue(TilingTabStrip.hasSettings(com.termux.app.tiling.PaneKind.DISPLAY));
        assertFalse(TilingTabStrip.hasSettings(com.termux.app.tiling.PaneKind.SHELL));
        assertFalse(TilingTabStrip.hasSettings(com.termux.app.tiling.PaneKind.ASSISTANT));
        assertFalse(TilingTabStrip.hasSettings(null));
    }

    private static TilingTabStrip recording(java.util.List<Long> pressed, java.util.List<Long> torn) {
        View host = new View(ApplicationProvider.getApplicationContext());
        TilingTabStrip strip = new TilingTabStrip(host, new TilingTabStrip.Listener() {
            @Override public void onTabPressed(long paneId) { pressed.add(paneId); }
            @Override public void onTabHeld(long paneId, float rawX, float rawY) { torn.add(paneId); }
            @Override public void onGripHeld(long shownId, float rawX, float rawY) { }
            @Override public void onButton(long shownId, @NonNull TilingTabStrip.Button button,
                                           @NonNull Rect anchor) { }
            @Override public void onTabMove(long paneId, int step) { }
            @Override public void onTabDetach(long paneId) { }
        }, 0xFFFFFFFF, 0xFF3366CC);
        host.layout(0, 0, 400, 200);
        return strip;
    }

    private static boolean touch(TilingTabStrip strip, int action, float x, float y) {
        android.view.MotionEvent ev = android.view.MotionEvent.obtain(0L, 0L, action, x, y, 0);
        try {
            return strip.onTouch(ev);
        } finally {
            ev.recycle();
        }
    }

    /** Developer, 12-23: a swipe on the title bar moves the screen; picking the pane up takes a press first. */
    @Test public void aSwipeOnTheBarMovesTheScreenAndAPressedDragPicksUp() {
        java.util.List<String> heard = new java.util.ArrayList<>();
        View host = new View(ApplicationProvider.getApplicationContext());
        com.termux.app.tiling.ScreenDrag screen = screen(heard);
        TilingTabStrip strip = new TilingTabStrip(host, new TilingTabStrip.Listener() {
            @Override public com.termux.app.tiling.ScreenDrag screenDrag() { return screen; }
            @Override public void onTabPressed(long paneId) { heard.add("pressed"); }
            @Override public void onTabHeld(long paneId, float rawX, float rawY) { heard.add("tab"); }
            @Override public void onGripHeld(long shownId, float rawX, float rawY) { heard.add("pane"); }
            @Override public void onButton(long shownId, @NonNull TilingTabStrip.Button button,
                                           @NonNull Rect anchor) { }
            @Override public void onTabMove(long paneId, int step) { }
            @Override public void onTabDetach(long paneId) { }
        }, 0xFFFFFFFF, 0xFF3366CC);
        host.layout(0, 0, 400, 200);
        strip.set(tabs("vim"), 1, false);
        float y = strip.barBox().centerY();

        touchAt(strip, android.view.MotionEvent.ACTION_DOWN, 60f, y, 0L);
        touchAt(strip, android.view.MotionEvent.ACTION_MOVE, 62f, y + 60f, 40L);
        touchAt(strip, android.view.MotionEvent.ACTION_UP, 62f, y + 90f, 60L);
        assertEquals(java.util.Collections.singletonList("screen upright -1"), heard);

        heard.clear();
        touchAt(strip, android.view.MotionEvent.ACTION_DOWN, 60f, y, 0L);
        touchAt(strip, android.view.MotionEvent.ACTION_MOVE, 61f, y, 100L);
        touchAt(strip, android.view.MotionEvent.ACTION_MOVE, 62f, y + 60f, TitleBarIntent.LIFT_MS + 20L);
        assertEquals(java.util.Collections.singletonList("pane"), heard);
    }

    /** A long press on the name renames only as the finger lets go, so a slow press still picks the pane up. */
    @Test public void aLongPressRenamesOnReleaseAndStillPicksUp() {
        java.util.List<String> heard = new java.util.ArrayList<>();
        android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        View host = new View(activity);
        activity.setContentView(host);
        com.termux.app.tiling.ScreenDrag screen = screen(heard);
        TilingTabStrip strip = new TilingTabStrip(host, new TilingTabStrip.Listener() {
            @Override public com.termux.app.tiling.ScreenDrag screenDrag() { return screen; }
            @Override public void onTabPressed(long paneId) { }
            @Override public void onTabHeld(long paneId, float rawX, float rawY) { }
            @Override public void onGripHeld(long shownId, float rawX, float rawY) { heard.add("pane"); }
            @Override public void onButton(long shownId, @NonNull TilingTabStrip.Button button,
                                           @NonNull Rect anchor) { heard.add(button.name()); }
            @Override public void onTabMove(long paneId, int step) { }
            @Override public void onTabDetach(long paneId) { }
        }, 0xFFFFFFFF, 0xFF3366CC);
        host.layout(0, 0, 400, 200);
        strip.set(tabs("vim"), 1, false);
        float y = strip.barBox().centerY();
        long held = android.view.ViewConfiguration.getLongPressTimeout() + 50L;

        touchAt(strip, android.view.MotionEvent.ACTION_DOWN, 60f, y, 0L);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(held));
        assertTrue("nothing covers the bar while the finger is down", heard.isEmpty());
        touchAt(strip, android.view.MotionEvent.ACTION_UP, 60f, y, held);
        assertEquals(java.util.Collections.singletonList("RENAME"), heard);

        heard.clear();
        touchAt(strip, android.view.MotionEvent.ACTION_DOWN, 60f, y, 0L);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(held));
        touchAt(strip, android.view.MotionEvent.ACTION_MOVE, 62f, y + 60f, held + 20L);
        touchAt(strip, android.view.MotionEvent.ACTION_UP, 62f, y + 60f, held + 40L);
        assertEquals(java.util.Collections.singletonList("pane"), heard);

        heard.clear();
        float rolled = android.view.ViewConfiguration.get(activity).getScaledTouchSlop() * 0.8f;
        touchAt(strip, android.view.MotionEvent.ACTION_DOWN, 60f, y, 0L);
        touchAt(strip, android.view.MotionEvent.ACTION_MOVE, 60f + rolled, y, 40L);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(held));
        touchAt(strip, android.view.MotionEvent.ACTION_MOVE, 62f, y + 60f, held + 20L);
        assertEquals("a thumb that rolled as it landed", java.util.Collections.singletonList("pane"), heard);
    }

    /** A screen a swipe moves, saying which way it set off. */
    private static com.termux.app.tiling.ScreenDrag screen(java.util.List<String> heard) {
        return new com.termux.app.tiling.ScreenDrag() {
            @Override public boolean begin(boolean sideways, int step) {
                heard.add("screen " + (sideways ? "sideways " : "upright ") + step);
                return true;
            }
            @Override public boolean canStep(int step) { return true; }
            @Override public float commitPx() { return 100f; }
            @Override public void follow(float travelPx, float commitPx) { }
            @Override public int end(float travelPx, float velocityPx, float commitPx) { return 0; }
            @Override public void cancel() { }
        };
    }

    private static void touchAt(TilingTabStrip strip, int action, float x, float y, long at) {
        android.view.MotionEvent ev = android.view.MotionEvent.obtain(0L, at, action, x, y, 0);
        strip.onTouch(ev);
        ev.recycle();
    }

    @Test public void tabRemovedDuringSlideCancelsGesture() {
        java.util.List<Long> pressed = new java.util.ArrayList<>();
        java.util.List<Long> torn = new java.util.ArrayList<>();
        TilingTabStrip strip = recording(pressed, torn);
        strip.set(tabs("a", "b", "c"), 1, false);
        Rect last = new Rect();
        strip.tabBounds(2, last);
        float y = strip.barBox().centerY();
        touch(strip, android.view.MotionEvent.ACTION_DOWN, last.exactCenterX(), y);
        touch(strip, android.view.MotionEvent.ACTION_MOVE, last.exactCenterX() - 30f, y);
        // The dragged tab's pane closes under the finger.
        strip.set(tabs("a", "b"), 1, false);
        touch(strip, android.view.MotionEvent.ACTION_MOVE, last.exactCenterX() - 30f, y + 60f);
        touch(strip, android.view.MotionEvent.ACTION_UP, last.exactCenterX() - 30f, y + 60f);
        assertTrue("nothing is carried", torn.isEmpty());
        assertTrue("nothing is pressed", pressed.isEmpty());
    }

    /** Each listed pane's tab, in order, as a tab row ({@link #tabs} names pane i+1 "names[i]"). */
    private static java.util.List<TilingTabStrip.Tab> tabsOf(long... ids) {
        java.util.List<TilingTabStrip.Tab> out = new java.util.ArrayList<>();
        for (long id : ids) out.add(new TilingTabStrip.Tab(id, com.termux.app.tiling.PaneKind.SHELL, "w" + id, null, null));
        return out;
    }

    private static boolean overlaps(android.graphics.RectF a, android.graphics.RectF b) {
        return a.left < b.right - 0.5f && b.left < a.right - 0.5f;
    }

    @Test public void landingSlotPartsTabs() {
        // A join: pane 9 goes in at slot 1 of three tabs and is shown after.
        TilingTabStrip strip = laidOut(600);
        strip.set(tabsOf(1, 2, 3), 1, false);
        strip.prepare();
        android.graphics.RectF[] before = new android.graphics.RectF[3];
        for (int i = 0; i < 3; i++) strip.drawnTabBox(i, before[i] = new android.graphics.RectF());
        assertTrue(strip.setLanding(1, 1, 4, 1, 9));
        android.graphics.RectF shape = new android.graphics.RectF();
        assertTrue(strip.tabShape(shape));
        android.graphics.RectF box = new android.graphics.RectF();
        for (int i = 0; i < 3; i++) {
            strip.drawnTabBox(i, box);
            assertFalse("tab " + i + " parts for the landing tab", overlaps(box, shape));
        }
        assertTrue("cancelling puts the row back", strip.clearLanding());
        for (int i = 0; i < 3; i++) {
            strip.drawnTabBox(i, box);
            assertEquals(before[i], box);
        }

        // A reorder: tab 3 moves before the first; the shown tab stays shown.
        assertTrue(strip.setLanding(0, 1, 3, 1, 3));
        assertTrue(strip.tabShape(shape));
        strip.drawnTabBox(2, box);
        assertTrue("the carried tab left its place", box.isEmpty());
        for (int i = 0; i < 2; i++) {
            strip.drawnTabBox(i, box);
            assertFalse("tab " + i + " parts for the landing tab", overlaps(box, shape));
        }
        // Drawing a parted row lays nothing out.
        int laid = strip.layoutCount();
        strip.draw(new android.graphics.Canvas(
            android.graphics.Bitmap.createBitmap(600, 200, android.graphics.Bitmap.Config.ARGB_8888)));
        assertEquals(laid, strip.layoutCount());
        assertTrue(strip.clearLanding());
        for (int i = 0; i < 3; i++) {
            strip.drawnTabBox(i, box);
            assertEquals(before[i], box);
        }
    }

    @Test public void landingTabMatchesScrolledCommittedRow() {
        // An overflowing row: a tab appended at its end, shown after, is where the row scrolls to.
        long[] ids = new long[14];
        for (int i = 0; i < ids.length; i++) ids[i] = i + 1;
        TilingTabStrip strip = laidOut(600);
        strip.set(tabsOf(ids), 1, false);
        strip.prepare();
        assertTrue(strip.setLanding(14, 1, 15, 14, 99));
        android.graphics.RectF shape = new android.graphics.RectF();
        assertTrue("the appended tab is in view", strip.tabShape(shape));
        long[] after = java.util.Arrays.copyOf(ids, 15);
        after[14] = 99;
        strip.set(tabsOf(after), 99, false);
        strip.prepare();
        android.graphics.RectF committed = new android.graphics.RectF();
        strip.drawnTabBox(14, committed);
        assertEquals(committed.left, shape.left, 0.5f);
        assertEquals(Math.min(600f, committed.right), shape.right, 0.5f);

        // An inactive tab reordered: the shown tab keeps its width, the moved tab gets its own.
        TilingTabStrip row = laidOut(600);
        row.set(tabsOf(1, 2, 3), 2, false);
        row.prepare();
        assertTrue(row.setLanding(0, 1, 3, 2, 3));
        assertTrue(row.tabShape(shape));
        row.set(tabsOf(3, 1, 2), 2, false);
        row.prepare();
        row.drawnTabBox(0, committed);
        assertEquals(committed.left, shape.left, 0.5f);
        assertEquals(committed.right, shape.right, 0.5f);
    }

    @Test public void overflowTabCanBeReachedByTouch() {
        java.util.List<Long> pressed = new java.util.ArrayList<>();
        java.util.List<Long> torn = new java.util.ArrayList<>();
        TilingTabStrip strip = recording(pressed, torn);
        String[] names = new String[14];
        for (int i = 0; i < names.length; i++) names[i] = "t" + i;
        strip.set(tabs(names), 1, false);
        Rect last = new Rect();
        strip.tabBounds(13, last);
        assertTrue("the last tab is off the row at first", last.isEmpty() || last.width() < 4);
        float y = strip.barBox().centerY();
        Rect first = new Rect();
        strip.tabBounds(0, first);
        touch(strip, android.view.MotionEvent.ACTION_DOWN, first.exactCenterX(), y);
        touch(strip, android.view.MotionEvent.ACTION_MOVE, 395f, y);
        for (int i = 0; i < 400; i++) touch(strip, android.view.MotionEvent.ACTION_MOVE, 395f + (i % 2), y);
        touch(strip, android.view.MotionEvent.ACTION_CANCEL, 395f, y);
        assertTrue("the row scrolled", strip.scrollPx() > 0f);
        strip.tabBounds(13, last);
        assertFalse("the last tab is in view", last.isEmpty());
        // The pill sits at the last tab's end: its own part of the tab is the left of it.
        touch(strip, android.view.MotionEvent.ACTION_DOWN, last.left + 4f, y);
        touch(strip, android.view.MotionEvent.ACTION_UP, last.left + 4f, y);
        assertEquals(java.util.Collections.singletonList(14L), pressed);
    }

    @Test public void scrolledTabsCannotBeHitOutsideTheirClip() {
        java.util.List<Long> pressed = new java.util.ArrayList<>();
        java.util.List<Long> torn = new java.util.ArrayList<>();
        TilingTabStrip strip = recording(pressed, torn);
        String[] names = new String[14];
        for (int i = 0; i < names.length; i++) names[i] = "t" + i;
        strip.set(tabs(names), 1, false);
        float y = strip.barBox().centerY();
        Rect first = new Rect();
        strip.tabBounds(0, first);
        touch(strip, android.view.MotionEvent.ACTION_DOWN, first.exactCenterX(), y);
        touch(strip, android.view.MotionEvent.ACTION_MOVE, 395f, y);
        for (int i = 0; i < 400; i++) touch(strip, android.view.MotionEvent.ACTION_MOVE, 395f + (i % 2), y);
        touch(strip, android.view.MotionEvent.ACTION_CANCEL, 395f, y);
        assertTrue("the row scrolled", strip.scrollPx() > 0f);
        Rect shown = new Rect();
        // The row runs flush from the pane's left edge: a tab is there, no lead-in blank.
        assertEquals(TabStripLayout.ON_TAB, strip.partAt(0.5f));
        strip.tabBounds(13, shown);
        assertEquals(TabStripLayout.ON_TAB, strip.partAt(shown.left + 4f));
        // The pill is inside the last tab, at its end, and is the grip over whatever tab is scrolled under it.
        assertEquals(TabStripLayout.ON_GRIP, strip.partAt(strip.pillBox().centerX()));
    }

    @Test public void floatTitleBarOnlyEnablesSupportedActions() {
        TilingTabStrip.Button[] tile = TilingTabStrip.actionsFor(false, false);
        assertEquals(4, tile.length);
        TilingTabStrip.Button[] floating = TilingTabStrip.actionsFor(true, false);
        assertEquals(java.util.Arrays.asList(TilingTabStrip.Button.MINIMISE, TilingTabStrip.Button.TILE,
            TilingTabStrip.Button.CLOSE), java.util.Arrays.asList(floating));
        TilingTabStrip.Button[] home = TilingTabStrip.actionsFor(true, true);
        assertEquals(java.util.Arrays.asList(TilingTabStrip.Button.MINIMISE, TilingTabStrip.Button.CLOSE),
            java.util.Arrays.asList(home));
        assertEquals("a Float says it goes back to tiles", com.termux.R.string.tiling_header_tile,
            PaneButtons.nameOf(TilingTabStrip.Button.TILE, false, false));

        TilingTabStrip strip = laidOut(600);
        strip.set(tabs("vim"), 1, false);
        assertTrue(strip.setActions(true, false));
        assertFalse(strip.setActions(true, false));
        assertEquals(3, strip.controlCount());
        for (int k = 0; k < strip.controlCount(); k++) {
            assertTrue(strip.control(k) != TilingTabStrip.Button.MAXIMISE);
        }
        assertTrue(strip.setActions(true, true));
        assertEquals(2, strip.controlCount());
        assertTrue("fewer buttons, the slab shrinks",
            TitleBar.buttonsWidthPx(2f, 2) < TitleBar.buttonsWidthPx(2f, 3)
                && TitleBar.buttonsWidthPx(2f, 3) < TitleBar.buttonsWidthPx(2f, 4));
    }

    @Test public void pinnedFloatTitleBarShowsPinState() {
        TilingTabStrip strip = laidOut(600);
        strip.set(tabs("vim"), 1, false);
        assertTrue(strip.pinBox() == null);
        assertTrue(strip.setPinned(true));
        assertFalse(strip.setPinned(true));
        TitleBar.Box pin = strip.pinBox();
        assertTrue("a pin follows the name", pin != null && pin.width() > 0f);
        assertTrue("inside the bar, clear of the pill", pin.right <= strip.pillBox().left);
        assertEquals("vim", strip.barName());
        // Unpinning an existing Float takes the mark off again.
        assertTrue(strip.setPinned(false));
        assertTrue(strip.pinBox() == null);
    }

    @Test public void popupDismissRestoresUnfocusedPill() {
        int[] drawn = {0};
        View host = new View(ApplicationProvider.getApplicationContext()) {
            @Override public void invalidate() {
                drawn[0]++;
                super.invalidate();
            }
        };
        TilingTabStrip strip = new TilingTabStrip(host, new TilingTabStrip.Listener() {
            @Override public void onTabPressed(long paneId) { }
            @Override public void onTabHeld(long paneId, float rawX, float rawY) { }
            @Override public void onGripHeld(long shownId, float rawX, float rawY) { }
            @Override public void onButton(long shownId, @NonNull TilingTabStrip.Button button,
                                           @NonNull Rect anchor) { }
            @Override public void onTabMove(long paneId, int step) { }
            @Override public void onTabDetach(long paneId) { }
        }, 0xFFFFFFFF, 0xFF3366CC);
        host.layout(0, 0, 400, 200);
        strip.set(tabs("vim"), 1, false);
        strip.showButtons();
        assertTrue(strip.buttonsShowing());
        drawn[0] = 0;
        strip.dismissButtons();
        assertFalse(strip.buttonsShowing());
        assertTrue("the bar draws again, the pill dim", drawn[0] > 0);
    }

    @Test public void theBarMeetsTheBodyWithNoSeam() {
        TilingTabStrip strip = laidOut(600);
        strip.setLook(0f, 60, 0xFF203040);
        strip.set(tabs("vim"), 1, false);
        strip.prepare();
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(600, 200,
            android.graphics.Bitmap.Config.ARGB_8888);
        strip.draw(new android.graphics.Canvas(bitmap));
        TitleBar.Box bar = strip.barBox();
        TitleBar.Box fade = strip.seamBox();
        int x = 300;
        int barAlpha = strip.barColour() >>> 24;
        assertEquals("whole tint above the fade", barAlpha, bitmap.getPixel(x, Math.round(fade.top) - 2) >>> 24, 2);
        int lastRow = Math.round(bar.bottom) - 1;
        assertTrue("next to nothing at the bar's edge", (bitmap.getPixel(x, lastRow) >>> 24) < barAlpha / 4);
        assertEquals("no line past it", 0, bitmap.getPixel(x, lastRow + 1) >>> 24);
        int previous = 256;
        for (int y = Math.round(fade.top); y <= lastRow; y++) {
            int a = bitmap.getPixel(x, y) >>> 24;
            assertTrue("eases out, never a darker line: row " + y, a <= previous);
            previous = a;
        }
    }

    private static java.util.List<TilingTabStrip.Tab> tabOfKind(com.termux.app.tiling.PaneKind kind) {
        java.util.List<TilingTabStrip.Tab> out = new java.util.ArrayList<>();
        out.add(new TilingTabStrip.Tab(1, kind, "w", null, null));
        return out;
    }

    private static android.graphics.Bitmap drawn(TilingTabStrip strip) {
        strip.prepare();
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(600, 200,
            android.graphics.Bitmap.Config.ARGB_8888);
        strip.draw(new android.graphics.Canvas(bitmap));
        return bitmap;
    }

    @Test public void aShellBarWearsASolidRowsColourWithNoFade() {
        TilingTabStrip strip = laidOut(600);
        strip.setLook(0f, 60, 0xFF203040);
        strip.set(tabs("vim"), 1, false);
        assertTrue(strip.fades());
        assertTrue(strip.setTopRow(0xFF112233));
        assertFalse("no fade", strip.fades());
        assertEquals(0xFF112233, strip.barColour());
        android.graphics.Bitmap bitmap = drawn(strip);
        int last = Math.round(strip.barBox().bottom) - 1;
        assertEquals("the bar's last row is the row's colour", 0xFF112233, bitmap.getPixel(20, last));
        assertEquals(0xFF112233, bitmap.getPixel(20, 0));
        assertFalse("asking again changes nothing", strip.setTopRow(0xFF112233));
    }

    @Test public void aShellBarWithoutASolidRowIsAsItWas() {
        TilingTabStrip strip = laidOut(600);
        strip.setLook(0f, 60, 0xFF203040);
        strip.set(tabs("vim"), 1, false);
        int tint = strip.barColour();
        strip.setTopRow(0xFF112233);
        assertTrue(strip.setTopRow(0));
        assertTrue(strip.fades());
        assertEquals(tint, strip.barColour());
    }

    @Test public void theBarFollowsTheLookWhileItWearsARow() {
        TilingTabStrip strip = laidOut(600);
        strip.set(tabs("vim"), 1, false);
        strip.setTopRow(0xFF112233);
        strip.setLook(0f, 30, 0xFF203040);
        assertEquals("the row's colour holds under a new opacity", 0xFF112233, strip.barColour());
        strip.setTopRow(0);
        assertEquals(TilingTabStrip.barAlpha(30), strip.barColour() >>> 24);
    }

    @Test public void aLinuxWindowWithNoRowEndsTheBarStraightOnItsTint() {
        TilingTabStrip strip = laidOut(600);
        strip.setLook(0f, 60, 0xFF203040);
        strip.set(tabOfKind(com.termux.app.tiling.PaneKind.LINUX_APP), 1, false);
        int tint = strip.barColour();
        assertFalse("no fade", strip.fades());
        android.graphics.Bitmap bitmap = drawn(strip);
        int last = Math.round(strip.barBox().bottom) - 1;
        assertEquals("whole tint to the edge", tint >>> 24, bitmap.getPixel(20, last) >>> 24, 2);
        assertEquals("nothing past it", 0, bitmap.getPixel(20, last + 1) >>> 24);
    }

    @Test public void aLinuxWindowWithASolidRowWearsItWithNoFade() {
        TilingTabStrip strip = laidOut(600);
        strip.setLook(0f, 60, 0xFF203040);
        strip.set(tabOfKind(com.termux.app.tiling.PaneKind.LINUX_APP), 1, false);
        int tint = strip.barColour();
        assertTrue(strip.setTopRow(0xFF112233));
        assertEquals(0xFF112233, strip.barColour());
        assertFalse(strip.fades());
        android.graphics.Bitmap bitmap = drawn(strip);
        int last = Math.round(strip.barBox().bottom) - 1;
        assertEquals("the bar's last row is the row's colour", 0xFF112233, bitmap.getPixel(20, last));
        assertEquals(0xFF112233, bitmap.getPixel(20, 0));
        assertFalse("asking again changes nothing", strip.setTopRow(0xFF112233));
        assertTrue("the row going away is a change", strip.setTopRow(0));
        assertEquals("and the tint is back", tint, strip.barColour());
    }

    @Test public void aLinuxRowIsWornAtTheLinuxOpacity() {
        TilingTabStrip strip = laidOut(600);
        strip.set(tabOfKind(com.termux.app.tiling.PaneKind.LINUX_APP), 1, false);
        strip.setTopRow(0xFF112233);
        assertTrue(strip.setLinuxOpacity(50));
        assertEquals(Math.round(255 * 0.5f), strip.barColour() >>> 24);
        assertFalse(strip.setLinuxOpacity(50));
    }

    @Test public void aTintChangeUnderAWornRowDrawsNothingNew() {
        TilingTabStrip strip = laidOut(600);
        strip.set(tabOfKind(com.termux.app.tiling.PaneKind.SHELL), 1, false);
        strip.setTopRow(0xFF112233);
        assertFalse("the drawn colour is the row's still", strip.setLook(0f, 30, 0xFF203040));
        assertTrue("a corner is drawn", strip.setLook(8f, 30, 0xFF203040));
    }

    @Test public void switchingFromAShellToALinuxTabNeverShowsTheShellsRow() {
        TilingTabStrip strip = laidOut(600);
        java.util.List<TilingTabStrip.Tab> both = new java.util.ArrayList<>();
        both.add(new TilingTabStrip.Tab(1, com.termux.app.tiling.PaneKind.SHELL, "sh", null, null));
        both.add(new TilingTabStrip.Tab(2, com.termux.app.tiling.PaneKind.LINUX_APP, "app", null, null));
        strip.set(both, 1, false);
        strip.setTopRow(0xFF112233);
        assertEquals(0xFF112233, strip.barColour());
        strip.set(both, 2, false);
        assertFalse("the shell's row is not the app's", strip.barColour() == 0xFF112233);
        assertEquals("the app's own row is read afresh", 0xFF445566, wornAfter(strip, 0xFF445566));
    }

    private static int wornAfter(TilingTabStrip strip, int row) {
        strip.setTopRow(row);
        return strip.barColour();
    }

    @Test public void aDisplayEndsTheBarStraightWhateverRowItIsGiven() {
        TilingTabStrip strip = laidOut(600);
        strip.setLook(0f, 60, 0xFF203040);
        strip.set(tabOfKind(com.termux.app.tiling.PaneKind.DISPLAY), 1, false);
        int tint = strip.barColour();
        assertFalse("no fade", strip.fades());
        assertFalse("a row means nothing to it", strip.setTopRow(0xFF112233));
        assertEquals(tint, strip.barColour());
        android.graphics.Bitmap bitmap = drawn(strip);
        int last = Math.round(strip.barBox().bottom) - 1;
        assertEquals("whole tint to the edge", tint >>> 24, bitmap.getPixel(20, last) >>> 24, 2);
        assertEquals("nothing past it", 0, bitmap.getPixel(20, last + 1) >>> 24);
    }

    @Test public void aBackgroundTabClosingKeepsTheScroll() {
        TilingTabStrip strip = recording(new java.util.ArrayList<>(), new java.util.ArrayList<>());
        long[] ids = new long[14];
        for (int i = 0; i < ids.length; i++) ids[i] = i + 1;
        strip.set(tabsOf(ids), 1, false);
        float y = strip.barBox().centerY();
        Rect first = new Rect();
        strip.tabBounds(0, first);
        touch(strip, android.view.MotionEvent.ACTION_DOWN, first.exactCenterX(), y);
        touch(strip, android.view.MotionEvent.ACTION_MOVE, 395f, y);
        for (int i = 0; i < 400; i++) touch(strip, android.view.MotionEvent.ACTION_MOVE, 395f + (i % 2), y);
        touch(strip, android.view.MotionEvent.ACTION_CANCEL, 395f, y);
        float scrolled = strip.scrollPx();
        assertTrue("the row scrolled", scrolled > 0f);
        long[] fewer = new long[13];
        System.arraycopy(ids, 0, fewer, 0, 12);
        fewer[12] = ids[13];
        strip.set(tabsOf(fewer), 1, false);
        strip.prepare();
        assertTrue("a tab left behind the shown one: the row stays under the finger", strip.scrollPx() > 0f);
    }
    @Test public void theShownTabWearsThePillsRestingGlass() {
        assertEquals(0x4D3366CC, TilingTabStrip.restingGlass(true, 0xFF3366CC, 0xFFFFFFFF));
        assertEquals(0x33FFFFFF, TilingTabStrip.restingGlass(false, 0xFF3366CC, 0xFFFFFFFF));
    }

    /** Emulator, 12-24: a light theme's title line on a dark card: only the pill's lit top edge showed. */
    @Test public void aThemeColourLostOnTheCardGivesWayToItsInk() {
        assertEquals("a dark accent on a dark card", 0x4DFFFFFF,
            TilingTabStrip.restingGlass(true, 0xFF006A6A, 0xFFFFFFFF));
        assertEquals("the same one on a light card", 0x4D006A6A,
            TilingTabStrip.restingGlass(true, 0xFF006A6A, 0xFF101418));
        assertEquals("a pale accent on a light card", 0x4D101418,
            TilingTabStrip.restingGlass(true, 0xFF80D5D4, 0xFF101418));
    }

    /** A Home Float's pill wears the colour it has above the Dock once minimised, on any glass. */
    @Test public void aPillWithAColourOfItsOwnKeepsItOnAnyGlass() {
        for (int hue : new int[] {0xFFCD0000, 0xFFA6E3A1}) {
            for (int ink : new int[] {0xFFFFFFFF, 0xFF101418}) {
                for (boolean focused : new boolean[] {true, false})
                    assertEquals(hue & 0xFFFFFF, TilingTabStrip.restingPill(hue, focused, 0xFF006A6A, ink) & 0xFFFFFF);
            }
        }
        assertEquals("one with none wears the theme's", TilingTabStrip.restingGlass(true, 0xFF3366CC, 0xFFFFFFFF),
            TilingTabStrip.restingPill(TilingTabStrip.NO_HUE, true, 0xFF3366CC, 0xFFFFFFFF));
    }

    @Test public void theShownTabFollowsFocusAndAWornRowsInk() {
        TilingTabStrip strip = laidOut(600);
        strip.set(tabs("one", "two"), 1, false);
        strip.setTopRow(0xFFF5F5F5);
        strip.prepare();
        int bar = groundAt(strip, 1);
        int unfocused = groundAt(strip, 0);
        assertTrue("a light row's dark ink darkens the shown tab",
            android.graphics.Color.red(unfocused) < android.graphics.Color.red(bar));
        strip.setFocused(true);
        int focused = groundAt(strip, 0);
        assertTrue("the focused window's shown tab wears the accent",
            android.graphics.Color.blue(focused) > android.graphics.Color.red(focused));
    }

    /** The colour drawn at tab {@code i}'s left end, clear of its label. */
    private static int groundAt(TilingTabStrip strip, int i) {
        android.graphics.Bitmap bitmap =
            android.graphics.Bitmap.createBitmap(600, 200, android.graphics.Bitmap.Config.ARGB_8888);
        strip.draw(new android.graphics.Canvas(bitmap));
        android.graphics.RectF box = new android.graphics.RectF();
        strip.drawnTabBox(i, box);
        return bitmap.getPixel(Math.round(box.left) + 3, Math.round(strip.barBox().top) + 2);
    }

    @Test public void aTabLandsWhereItsShapeStoodPastACameraAtTheBarsStart() {
        TilingTabStrip strip = laidOut(600);
        strip.setCameraGap(0f, 80f);
        strip.set(tabsOf(1, 2), 1, false);
        strip.prepare();
        assertTrue(strip.setLanding(0, 1, 3, 0, 9));
        android.graphics.RectF shape = new android.graphics.RectF();
        assertTrue(strip.tabShape(shape));
        strip.set(tabsOf(9, 1, 2), 9, false);
        strip.prepare();
        android.graphics.RectF committed = new android.graphics.RectF();
        strip.drawnTabBox(0, committed);
        assertEquals("past the camera", 80f, committed.left, 0.5f);
        assertEquals(committed.left, shape.left, 0.5f);
        assertEquals(committed.right, shape.right, 0.5f);
    }

    @Test public void aCameraAtTheBarsEndMovesThePillOffIt() {
        TilingTabStrip strip = laidOut(600);
        strip.set(tabs("vim"), 1, false);
        assertTrue(strip.pillBox().right > 520f);
        strip.setCameraGap(520f, TopClear.END);
        assertTrue("before the camera", strip.pillBox().right <= 520f);
    }

    @Test public void aLongNameEndsBeforeTheCamera() {
        TilingTabStrip strip = laidOut(600);
        strip.set(tabs("a very long name of a program that runs in this pane"), 1, false);
        String whole = strip.barName();
        assertTrue(strip.setCameraGap(250f, 350f));
        String cut = strip.barName();
        assertTrue("shorter beside the camera: " + cut, cut != null && cut.length() < whole.length());
        assertTrue(strip.setCameraGap(0f, 0f));
        assertEquals(whole, strip.barName());
    }
}
