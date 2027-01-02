package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;

import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.page.PaneKind;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Home's App deck: its pages, their swipe among the bar's gestures, and what TalkBack hears. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarDeckTest {

    private static final int WIDTH = 360;
    private static final int HEIGHT = 120;
    private final List<String> heard = new ArrayList<>();
    private ControlBarView view;
    private long t;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        view = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) { heard.add("mark " + index); }
            @Override public void onTool(@NonNull ControlBarTool tool) { heard.add("tool " + tool); }
            @Override public void onPinnedApp(int index) { heard.add("app " + index); }
            @Override public void onPinnedAppHeld(int index, @NonNull android.graphics.Rect cell) {
                heard.add("held " + index);
            }
            @Override public boolean onThumbFlick(@NonNull JoystickSteps.Dir dir) {
                heard.add("flick " + dir);
                return true;
            }
            @Override public com.termux.app.touch.ScreenDrag screenDrag() { return screen; }
            @Override public boolean onQuickReplyClaims(java.util.Set<String> dotted, String start) { return true; }
            @Override public boolean onQuickReplyOpen(java.util.Set<String> dotted, String start) {
                heard.add("reply");
                return true;
            }
        });
        List<ControlBarView.PinnedApp> apps = new ArrayList<>();
        for (int i = 0; i < 12; i++) apps.add(new ControlBarView.PinnedApp(null, "App " + i, "app" + i));
        view.setPinnedApps(apps);
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 0)));
        view.setOverviewTapEnabled(true);
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, HEIGHT);
        t = SystemClock.uptimeMillis();
    }

    private AppDeckLayout.Geometry deck() {
        return view.deckGeometry();
    }

    private float iconX(int slot) {
        return deck().slotLeft(slot) + deck().targetPx / 2f;
    }

    private void touch(int action, float x, float y, long at) {
        view.onTouchEvent(MotionEvent.obtain(t, t + at, action, x, y, 0));
    }

    private void swipe(float fromX, float toX, float y) {
        touch(MotionEvent.ACTION_DOWN, fromX, y, 0);
        float step = (toX - fromX) / 6f;
        for (int i = 1; i <= 6; i++) touch(MotionEvent.ACTION_MOVE, fromX + step * i, y, 20L * i);
        touch(MotionEvent.ACTION_UP, toX, y, 140L);
    }

    private void tap(float x, float y) {
        touch(MotionEvent.ACTION_DOWN, x, y, 0);
        touch(MotionEvent.ACTION_UP, x, y, 50L);
    }

    @Test public void aSidewaysSwipeOnTheDeckFlipsAppPagesAndATapLaunchesThatPagesApp() {
        float y = deck().iconCentreY;
        swipe(iconX(3), iconX(0), y);
        assertEquals(1, view.appPage());
        assertTrue("a swipe is no tap", heard.isEmpty());
        tap(iconX(0), y);
        assertEquals(Arrays.asList("app 6"), heard);
        swipe(iconX(0), iconX(3), y);
        assertEquals(0, view.appPage());
    }

    /** Edit mode opened from a keyboard, say, while the finger turns a page: the lift still turns it. */
    @Test public void editModeOpeningUnderASwipeLeavesThePageToTheFinger() {
        float y = deck().iconCentreY;
        touch(MotionEvent.ACTION_DOWN, iconX(3), y, 0);
        for (int i = 1; i <= 6; i++) touch(MotionEvent.ACTION_MOVE, iconX(3) + (iconX(0) - iconX(3)) * i / 6f, y, 20L * i);
        view.setEditing(true);
        touch(MotionEvent.ACTION_UP, iconX(0), y, 140L);
        assertEquals(1, view.appPage());
    }

    /** A second press with no lift before it: the deck goes back to its page, and the new finger is its own. */
    @Test public void aFingerWhoseLiftNeverCameLeavesNothingToTheNext() {
        float y = deck().iconCentreY;
        touch(MotionEvent.ACTION_DOWN, iconX(3), y, 0);
        for (int i = 1; i <= 6; i++) touch(MotionEvent.ACTION_MOVE, iconX(3) + (iconX(0) - iconX(3)) * i / 6f, y, 20L * i);
        tap(iconX(0), y);
        assertEquals(0, view.appPage());
        assertEquals(Arrays.asList("app 0"), heard);
    }

    /** The page line is lit under the finger and for a moment after, then dims; it fades both ways. */
    @Test public void thePageLineIsLitWhileThePagesTurnAndDimsAfter() {
        attach();
        assertEquals("dim before anything turned", PageLineLight.REST, view.pageLineLevel(), 0f);
        float y = deck().iconCentreY;
        touch(MotionEvent.ACTION_DOWN, iconX(3), y, 0);
        touch(MotionEvent.ACTION_MOVE, iconX(1), y, 20L);
        assertTrue("no jump", view.pageLineLevel() < 1f);
        idle(PageLineLight.HOLD_MS + PageLineLight.FALL_MS + 200L);
        assertEquals("lit as long as the finger is there", 1f, view.pageLineLevel(), 0f);

        touch(MotionEvent.ACTION_UP, iconX(1), y, 40L);
        idle(PageLineLight.HOLD_MS - 100L);
        assertEquals("and for a moment after", 1f, view.pageLineLevel(), 0f);
        int between = 0;
        for (long ms = 0; ms < PageLineLight.FALL_MS + 300L; ms += 16L) {
            idle(0L);
            float level = view.pageLineLevel();
            if (level < 1f && level > PageLineLight.REST) between++;
        }
        assertTrue("dims by steps, not at once: " + between, between > 1);
        assertEquals(PageLineLight.REST, view.pageLineLevel(), 0f);
    }

    /** A swipe the system takes back leaves no line lit. */
    @Test public void aCancelledSwipeDimsThePageLineToo() {
        attach();
        float y = deck().iconCentreY;
        touch(MotionEvent.ACTION_DOWN, iconX(3), y, 0);
        touch(MotionEvent.ACTION_MOVE, iconX(1), y, 20L);
        touch(MotionEvent.ACTION_CANCEL, iconX(1), y, 40L);
        idle(PageLineLight.HOLD_MS + PageLineLight.FALL_MS + 200L);
        assertEquals(PageLineLight.REST, view.pageLineLevel(), 0f);
    }

    /** Into a window, where what the view posts runs. */
    private void attach() {
        // Animations run frame by frame, not straight to their end.
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));
        ((Activity) view.getContext()).setContentView(view);
        idle(0L);
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, HEIGHT);
    }

    private static void idle(long ms) {
        // A frame at a time, as a phone draws them.
        for (long at = 0; at <= ms; at += 16L) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(16L, java.util.concurrent.TimeUnit.MILLISECONDS);
        }
    }

    /**
     * Developer, 12-11: with "Swipe on the Dock to move" on, the empty room after the last pin
     * moves between places, but on a deck of pages a sideways flick there, however fast, is still
     * the deck's page flip; up from it moves.
     */
    @Test public void aFastSidewaysFlickInTheDecksEmptyRoomFlipsPages() {
        List<ControlBarView.PinnedApp> apps = new ArrayList<>();
        for (int i = 0; i < 8; i++) apps.add(new ControlBarView.PinnedApp(null, "App " + i, "app" + i));
        view.setPinnedApps(apps);
        view.setSwipeNavigates(true);
        view.layout(0, 0, WIDTH, HEIGHT);
        float y = deck().iconCentreY;
        swipe(iconX(3), iconX(0), y);
        assertEquals(1, view.appPage());
        // Page two holds two apps: slot 4 is empty room.
        float room = iconX(4);
        // A fast flick: its first move is already past where a swipe between places fires.
        touch(MotionEvent.ACTION_DOWN, room, y, 0);
        touch(MotionEvent.ACTION_MOVE, room + 60f, y, 8L);
        touch(MotionEvent.ACTION_MOVE, room + 120f, y, 16L);
        touch(MotionEvent.ACTION_MOVE, room + 180f, y, 24L);
        touch(MotionEvent.ACTION_UP, room + 180f, y, 32L);
        assertEquals("flipped back, not moved", 0, view.appPage());
        assertTrue(heard.toString(), heard.isEmpty());
        swipe(iconX(3), iconX(0), y);
        touch(MotionEvent.ACTION_DOWN, room, y, 0);
        touch(MotionEvent.ACTION_MOVE, room, y - 160f, 16L);
        touch(MotionEvent.ACTION_UP, room, y - 160f, 32L);
        // A swipe up follows the finger: the place below comes.
        assertEquals(Arrays.asList("flick DOWN"), heard);
    }

    /** The screen under the finger, as the Dock drives it; null steps instead. */
    private com.termux.app.touch.ScreenDrag screen;

    /** Notes what the Dock asks of the screen. */
    private final class Screen implements com.termux.app.touch.ScreenDrag {
        @Override public boolean begin(boolean sideways, int step) {
            heard.add("begin " + (sideways ? "sideways " : "upright ") + step);
            return true;
        }
        @Override public boolean canStep(int step) { return true; }
        @Override public float commitPx() { return 100f; }
        @Override public void follow(float travelPx, float commitPx) { travel = travelPx; }
        @Override public int end(float travelPx, float velocityPx, float commitPx) {
            heard.add("end");
            return 0;
        }
        @Override public void cancel() { heard.add("cancel"); }
    }

    private float travel;

    /** Developer, 12-23: a swipe up moves the screen with the finger, on an app icon as anywhere on the Dock. */
    @Test public void aSwipeUpOnAnAppMovesTheScreenWithTheFinger() {
        screen = new Screen();
        view.setSwipeNavigates(true);
        float x = iconX(1);
        float y = deck().iconCentreY;
        touch(MotionEvent.ACTION_DOWN, x, y, 0);
        touch(MotionEvent.ACTION_MOVE, x + 1f, y - 20f, 16L);
        assertEquals(Arrays.asList("begin upright 1"), heard);
        touch(MotionEvent.ACTION_MOVE, x + 3f, y - 64f, 32L);
        assertEquals("one to one", -64f, travel, 0.01f);
        touch(MotionEvent.ACTION_MOVE, x + 60f, y - 40f, 48L);
        assertEquals("back again, on its own line", -40f, travel, 0.01f);
        touch(MotionEvent.ACTION_UP, x, y - 40f, 64L);
        assertEquals("no app opens", Arrays.asList("begin upright 1", "end"), heard);
    }

    /** Sideways the apps' own pages turn; up, an app with a dot keeps its reply. */
    @Test public void theAppsKeepTheirPagesAndADotItsReply() {
        screen = new Screen();
        view.setSwipeNavigates(true);
        float y = deck().iconCentreY;
        swipe(iconX(3), iconX(0), y);
        assertEquals(1, view.appPage());
        swipe(iconX(0), iconX(3), y);
        assertEquals("nothing moved", java.util.Collections.emptyList(), heard);

        view.setQuickReplyEnabled(true);
        view.setDotPackages(java.util.Collections.singleton("app1"));
        touch(MotionEvent.ACTION_DOWN, iconX(1), y, 0);
        touch(MotionEvent.ACTION_MOVE, iconX(1), y - 20f, 16L);
        touch(MotionEvent.ACTION_MOVE, iconX(1), y - 90f, 32L);
        touch(MotionEvent.ACTION_UP, iconX(1), y - 90f, 48L);
        assertEquals(Arrays.asList("reply"), heard);
    }

    /** A second finger puts the screen back, and neither finger does anything more. */
    @Test public void aSecondFingerPutsTheScreenBack() {
        screen = new Screen();
        view.setSwipeNavigates(true);
        float x = iconX(1);
        float y = deck().iconCentreY;
        touch(MotionEvent.ACTION_DOWN, x, y, 0);
        touch(MotionEvent.ACTION_MOVE, x, y - 40f, 16L);
        touch(MotionEvent.ACTION_POINTER_DOWN, x, y - 40f, 32L);
        touch(MotionEvent.ACTION_MOVE, x, y - 120f, 48L);
        touch(MotionEvent.ACTION_UP, x, y - 120f, 64L);
        assertEquals(Arrays.asList("begin upright 1", "cancel"), heard);
    }

    /** Two fingers down before either moves: whose travel it is cannot be told, so the screen stays. */
    @Test public void twoFingersFromTheStartMoveNothing() {
        screen = new Screen();
        view.setSwipeNavigates(true);
        float x = iconX(1);
        float y = deck().iconCentreY;
        touch(MotionEvent.ACTION_DOWN, x, y, 0);
        touchTwo(MotionEvent.ACTION_POINTER_DOWN | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT, x, y, y, 16L);
        touchTwo(MotionEvent.ACTION_MOVE, x, y - 60f, y, 32L);
        touchTwo(MotionEvent.ACTION_POINTER_UP, x, y - 60f, y, 48L);
        touch(MotionEvent.ACTION_MOVE, x + 300f, y, 64L);
        touch(MotionEvent.ACTION_UP, x + 300f, y, 80L);
        assertEquals(java.util.Collections.emptyList(), heard);
    }

    private void touchTwo(int action, float x, float y, float otherY, long at) {
        MotionEvent.PointerProperties[] who = new MotionEvent.PointerProperties[2];
        MotionEvent.PointerCoords[] where = new MotionEvent.PointerCoords[2];
        for (int i = 0; i < 2; i++) {
            who[i] = new MotionEvent.PointerProperties();
            who[i].id = i;
            where[i] = new MotionEvent.PointerCoords();
            where[i].x = i == 0 ? x : x + 300f;
            where[i].y = i == 0 ? y : otherY;
        }
        view.onTouchEvent(MotionEvent.obtain(t, t + at, action, 2, who, where, 0, 0, 1f, 1f, 0, 0, 0, 0));
    }

    /** A finger that slid off an app slantwise and lifted meant neither the app nor a way to go. */
    @Test public void aSlantedSlideOffAnAppOpensNothing() {
        screen = new Screen();
        view.setSwipeNavigates(true);
        float x = iconX(1);
        float y = deck().iconCentreY;
        float off = android.view.ViewConfiguration.get(view.getContext()).getScaledTouchSlop() * 0.9f;
        touch(MotionEvent.ACTION_DOWN, x, y, 0);
        touch(MotionEvent.ACTION_MOVE, x + off, y - off, 16L);
        touch(MotionEvent.ACTION_UP, x + off, y - off, 32L);
        assertEquals(java.util.Collections.emptyList(), heard);
    }

    @Test public void aSwipeOffTheDeckLeavesTheAppPage() {
        // From the tools pill's Search across the deck: it began off the deck.
        android.graphics.RectF search = view.zoneBounds(ControlBarRows.Zone.SEARCH);
        swipe(search.centerX(), search.centerX() - 120f, search.centerY());
        assertEquals(0, view.appPage());
        assertTrue(heard.isEmpty());
    }

    /** A slide up raises nothing (the Switcher lives on the four-arrow button), nor flips pages. */
    @Test public void aSlideUpFromTheDeckRaisesNothing() {
        float y = deck().iconCentreY;
        touch(MotionEvent.ACTION_DOWN, iconX(1), y, 0);
        touch(MotionEvent.ACTION_MOVE, iconX(1), y - 40f, 40L);
        assertTrue(heard.isEmpty());
        assertEquals(0, view.appPage());
    }

    @Test public void aPressedIconSinksAndComesBack() {
        float y = deck().iconCentreY;
        touch(MotionEvent.ACTION_DOWN, iconX(2), y, 0);
        assertEquals(AppDeckLayout.PRESS_SCALE, view.pressScale(), 1e-3f);
        touch(MotionEvent.ACTION_UP, iconX(2), y, 50L);
        assertEquals(1f, view.pressScale(), 1e-3f);
        assertEquals(Arrays.asList("app 2"), heard);
    }

    @Test public void theDeckIsSpokenByItsPageAndScrolledByTalkBack() {
        assertEquals("App page 1 of 2", view.labelOf(ControlBarView.DECK_NODE).toString());
        AccessibilityNodeInfoCompat node = AccessibilityNodeInfoCompat.obtain();
        view.populateMarkNodeForTest(ControlBarView.DECK_NODE, node);
        assertTrue(node.isScrollable());
        assertFalse(node.isClickable());
        assertTrue(view.performMarkActionForTest(ControlBarView.DECK_NODE,
            AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD));
        assertEquals("App page 2 of 2", view.labelOf(ControlBarView.DECK_NODE).toString());
        assertEquals("App 6", view.labelOf(ControlBarView.APP_BASE).toString());
        assertTrue(view.performMarkActionForTest(ControlBarView.DECK_NODE,
            AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD));
        assertEquals(0, view.appPage());
        assertFalse("nothing before the first page", view.performMarkActionForTest(
            ControlBarView.DECK_NODE, AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD));
    }

    @Test public void aHomePressGoesBackToTheFirstAppPageAndAnyOtherReturnKeepsIt() {
        view.setAppPage(1, false);
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL, Arrays.asList(
            new ControlBarFront.Pane(1, PaneKind.SHELL)), 1)));
        view.setButtonRows(DockButtonRows.of(com.termux.app.controlbar.dock.DockLayoutDefaults.terminalOnlyRow(),
            ControlBarPlacement.Place.WORKSPACE));
        assertFalse("a Workspace with no apps in its layout has no deck", view.deckShown());
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 0)));
        assertEquals("back on Home, the page left", 1, view.appPage());
        view.resetAppPage();
        assertEquals(0, view.appPage());
    }

    @Test public void theKeyboardUpRowKeepsTheDeckAndTheRailHasNone() {
        // Calm bar, "Keyboard up": the top row folds away and the app row does not change.
        boolean reflections = view.reflectionsShown();
        view.setForm(ControlBarForm.ONE_ROW);
        assertTrue(view.deckShown());
        assertEquals(reflections, view.reflectionsShown());
        view.setForm(ControlBarForm.RAIL);
        assertFalse(view.deckShown());
    }

    @Test public void oneAppPageHasNoRailNodeAndNoPageSwipe() {
        view.setPinnedApps(Arrays.asList(new ControlBarView.PinnedApp(null, "Camera", "cam"),
            new ControlBarView.PinnedApp(null, "Phone", "phone")));
        assertEquals(1, view.appPageCount());
        assertNull(view.labelOf(ControlBarView.DECK_NODE));
        float y = deck().iconCentreY;
        swipe(iconX(1), iconX(0) - 30f, y);
        assertEquals(0, view.appPage());
        assertTrue(heard.isEmpty());
    }

    @Test public void fewerAppsKeepThePageAndTheyStayAtTheFirstPagesPlaces() {
        view.setAppPage(1, false);
        view.setPinnedApps(Arrays.asList(new ControlBarView.PinnedApp(null, "Camera", "cam")));
        assertEquals(0, view.appPage());
        tap(iconX(0), deck().iconCentreY);
        assertEquals(Arrays.asList("app 0"), heard);
    }

}
